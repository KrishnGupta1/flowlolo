package com.flowlolo.keyboard.flowlolo

import android.content.Context
import com.flowlolo.keyboard.latin.utils.Log
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineDolphinModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.k2fsa.sherpa.onnx.getOfflineTtsConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 100% On-Device Sherpa-ONNX v2.0.4 STT engine (Silero VAD + Whisper Tiny/Base/Turbo / Moonshine / Dolphin).
 * Features:
 * - Lazy initialization guarded by Mutex & RAM safety check
 * - Silero VAD trims dead air before running Whisper -> faster + prevents silence hallucinations
 * - Auto-releases native ONNX memory after 90 seconds of inactivity or low-memory trim
 */
class OfflineSherpaSttEngine(
    context: Context,
    private val settingsProvider: () -> FlowLoLoSettings
) : SttEngine {

    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var loadedModelId: String? = null
    private var loadedLang: String? = null
    private var recognizer: OfflineRecognizer? = null
    private var vad: Vad? = null
    private var idleUnloadJob: Job? = null

    override val kind: EngineKind = EngineKind.OFFLINE
    override val name: String = "Offline Sherpa"

    override suspend fun transcribe(audioPath: String, language: String): EngineResult<String> = withContext(Dispatchers.IO) {
        val settings = settingsProvider()
        val requestedId = settings.offlineWhisperId
        val modelId = if (ModelCatalog.isInstalled(appContext, requestedId)) {
            requestedId
        } else {
            ModelCatalog.STT_MODELS.firstOrNull { ModelCatalog.isInstalled(appContext, it.id) }?.id ?: requestedId
        }
        val spec = ModelCatalog.findById(modelId)
            ?: return@withContext EngineResult.Failure("Unknown offline model: $modelId")

        if (!ModelCatalog.isInstalled(appContext, modelId)) {
            return@withContext EngineResult.Failure(
                "Offline model '${spec.displayName}' is not downloaded yet. Open Voice tab to download (~${spec.sizeMb} MB)."
            )
        }

        val ramMb = ModelCatalog.deviceRamMb(appContext)
        if (ramMb < spec.minDeviceRamMb) {
            return@withContext EngineResult.Failure(
                "${spec.displayName} needs ~${spec.minDeviceRamMb} MB RAM (device has $ramMb MB). Switch to Whisper Tiny or Moonshine Tiny."
            )
        }

        val file = File(audioPath)
        if (!AudioCaptureController.isValidPcm16MonoWav(file)) {
            return@withContext EngineResult.Failure("Audio recording invalid or empty — please speak cleanly again.")
        }

        val allSamples = readWavAsFloatArray(file)
        if (allSamples.isEmpty()) return@withContext EngineResult.Failure("Audio buffer empty")

        mutex.withLock {
            try {
                scheduleIdleUnload()
                val rec = ensureRecognizer(spec, language, settings)
                val vadInstance = ensureVad(settings.vadSensitivity)

                val segments: List<FloatArray> = if (vadInstance != null && allSamples.size > 16000) {
                    vadInstance.reset()
                    val windowSize = 512
                    var idx = 0
                    while (idx + windowSize <= allSamples.size) {
                        vadInstance.acceptWaveform(allSamples.copyOfRange(idx, idx + windowSize))
                        idx += windowSize
                    }
                    vadInstance.flush()
                    val voiced = mutableListOf<FloatArray>()
                    while (!vadInstance.empty()) {
                        val seg = vadInstance.front()
                        if (seg.samples.isNotEmpty()) voiced.add(seg.samples)
                        vadInstance.pop()
                    }
                    if (voiced.isEmpty()) listOf(allSamples) else voiced
                } else {
                    listOf(allSamples)
                }

                val transcripts = mutableListOf<String>()
                for (chunk in segments) {
                    val stream = rec.createStream()
                    try {
                        stream.acceptWaveform(chunk, 16000)
                        rec.decode(stream)
                        val text = rec.getResult(stream).text.trim()
                        if (text.isNotBlank() && !TranscriptGuards.isLikelyWhisperHallucination(text)) {
                            transcripts += text
                        }
                    } finally {
                        stream.release()
                    }
                }

                val combined = transcripts.joinToString(" ").trim()
                if (combined.isBlank()) {
                    EngineResult.Failure("No recognizable speech found offline.")
                } else {
                    EngineResult.Success(combined)
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Offline Sherpa transcribe failure", e)
                releaseLocked()
                EngineResult.Failure("Offline speech error: ${e.message ?: "model init failed"}")
            }
        }
    }

    private fun ensureRecognizer(spec: SpeechModelSpec, language: String, settings: FlowLoLoSettings): OfflineRecognizer {
        val whisperLang = when (language.lowercase()) {
            "hi", "hindi" -> "hi"
            "en", "english" -> "en"
            else -> if (settings.speakIn == FlowLoLoConfig.SpeakIn.HINDI) "hi" else ""
        }
        val current = recognizer
        if (current != null && loadedModelId == spec.id && loadedLang == whisperLang) {
            return current
        }

        current?.release()
        recognizer = null

        val ramMb = ModelCatalog.deviceRamMb(appContext)
        val threads = when {
            ramMb <= 3300 -> 1
            ramMb <= 4500 -> 2
            else -> (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        }
        val modelConfig = when (spec.kind) {
            ModelKind.STT_WHISPER -> {
                val paths = ModelCatalog.resolveWhisper(appContext, spec.id)
                    ?: error("Whisper files missing")
                OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(
                        encoder = paths.encoderPath,
                        decoder = paths.decoderPath,
                        language = whisperLang,
                        task = if (settings.writeAs == FlowLoLoConfig.WriteAs.ENGLISH_TRANSLATE) "translate" else "transcribe"
                    ),
                    tokens = paths.tokensPath,
                    numThreads = threads,
                    modelType = "whisper"
                )
            }
            ModelKind.STT_MOONSHINE -> {
                val paths = ModelCatalog.resolveMoonshine(appContext, spec.id)
                    ?: error("Moonshine files missing")
                OfflineModelConfig(
                    moonshine = OfflineMoonshineModelConfig(
                        preprocessor = paths.preprocessorPath,
                        encoder = paths.encoderPath,
                        uncachedDecoder = paths.uncachedDecoderPath,
                        cachedDecoder = paths.cachedDecoderPath,
                        mergedDecoder = paths.mergedDecoderPath
                    ),
                    tokens = paths.tokensPath,
                    numThreads = threads
                )
            }
            ModelKind.STT_DOLPHIN -> {
                val paths = ModelCatalog.resolveDolphin(appContext, spec.id)
                    ?: error("Dolphin files missing")
                OfflineModelConfig(
                    dolphin = OfflineDolphinModelConfig(model = paths.modelPath),
                    tokens = paths.tokensPath,
                    numThreads = threads
                )
            }
            else -> error("Unsupported STT model kind: ${spec.kind}")
        }

        val recConfig = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search"
        )
        val built = OfflineRecognizer(assetManager = null, config = recConfig)
        recognizer = built
        loadedModelId = spec.id
        loadedLang = whisperLang
        return built
    }

    private fun ensureVad(sensitivity: Float): Vad? {
        vad?.let { return it }
        val vadPath = ModelCatalog.resolveVadPath(appContext) ?: return null
        val threshold = (0.85f - sensitivity).coerceIn(0.25f, 0.70f)
        return runCatching {
            Vad(
                assetManager = null,
                config = VadModelConfig(
                    sileroVadModelConfig = SileroVadModelConfig(
                        model = vadPath,
                        threshold = threshold,
                        minSilenceDuration = 0.25f,
                        minSpeechDuration = 0.20f,
                        windowSize = 512,
                        maxSpeechDuration = 12.0f
                    ),
                    sampleRate = 16000,
                    numThreads = 1
                )
            ).also { vad = it }
        }.getOrNull()
    }

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            delay(90_000L)
            mutex.withLock { releaseLocked() }
        }
    }

    fun unloadMemory() {
        scope.launch { mutex.withLock { releaseLocked() } }
    }

    fun invalidateModel(modelId: String) {
        scope.launch {
            mutex.withLock {
                if (loadedModelId == modelId) releaseLocked()
            }
        }
    }

    private fun releaseLocked() {
        idleUnloadJob?.cancel()
        runCatching { recognizer?.release() }
        runCatching { vad?.release() }
        recognizer = null
        vad = null
        loadedModelId = null
        loadedLang = null
    }

    private fun readWavAsFloatArray(wavFile: File): FloatArray {
        val bytes = wavFile.readBytes()
        if (bytes.size <= 44) return FloatArray(0)
        val pcmCount = (bytes.size - 44) / 2
        val shorts = ShortArray(pcmCount)
        ByteBuffer.wrap(bytes, 44, pcmCount * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
        return FloatArray(pcmCount) { i -> shorts[i] / 32768.0f }
    }

    companion object {
        private const val TAG = "OfflineSherpaStt"
    }
}

/**
 * 100% On-Device Sherpa-ONNX v2.0.4 Studio & Compact TTS engine.
 * Auto-detects installed voice packs:
 * - Kokoro 82M Multi-Lang / EN (`voices.bin`, multi-speaker Female/Male + `piper-phonemize` / optional lexicon fallback)
 * - Kitten Nano EN (`isKitten = true`, `voices.bin`, multi-speaker Female/Male)
 * - Supertonic TTS (`isSupertonic = true`, direct text input without phonemizer, multi-speaker styles)
 * - Piper / VITS (compact 21–35 MB single-speaker Hindi/English voices)
 */
class OfflinePiperTtsEngine(
    context: Context,
    private val settingsProvider: () -> FlowLoLoSettings
) : TtsEngine {

    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var phonemizerInitialized = false
    private var loadedModelId: String? = null
    private var loadedKind: ModelKind? = null
    private var loadedUsedLexiconFallback: Boolean = false
    private var offlineTts: OfflineTts? = null
    private var idleUnloadJob: Job? = null
    @Volatile
    private var cancelledFlag = false

    override val kind: EngineKind = EngineKind.OFFLINE
    override val name: String = "Offline Studio TTS"

    override suspend fun speak(text: String, language: String): EngineResult<Unit> = withContext(Dispatchers.IO) {
        cancelledFlag = false
        val settings = settingsProvider()
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val isHindiTarget = hasDevanagari || language.startsWith("hi")
        val isFemale = settings.ttsVoiceGender == FlowLoLoConfig.TtsVoiceGender.FEMALE

        val chosenId = pickBestInstalledPiperId(
            preferredId = settings.offlinePiperId,
            language = if (isHindiTarget) "hi" else language,
            gender = settings.ttsVoiceGender
        ) ?: return@withContext EngineResult.Failure(
            "No offline voice downloaded yet. Download a Studio (Kokoro / Supertonic / Kitten) or Piper voice in Voice tab."
        )

        val spec = ModelCatalog.findById(chosenId)
        val resolved = ModelCatalog.resolveTts(appContext, chosenId)
            ?: return@withContext EngineResult.Failure("Offline voice files missing for $chosenId.")

        val useLexiconOnly = false
        val ttsInstance = loadOrReuseTts(chosenId, resolved, forceLexicon = useLexiconOnly)
            ?: return@withContext EngineResult.Failure(
                "Offline voice binary corrupt or deleted ($chosenId). Re-download in Voice tab."
            )

        val chunks = SpeechTextNormalizer.splitForStreaming(text, maxChunkChars = 125)
        if (chunks.isEmpty()) return@withContext EngineResult.Success(Unit)

        val ramSpeakers = runCatching { ttsInstance.numSpeakers() }.getOrDefault(1)
        val sid = resolveSpeakerId(
            specId = spec?.id ?: chosenId,
            kind = resolved.kind,
            isHindi = isHindiTarget,
            isFemale = isFemale,
            numSpeakers = ramSpeakers
        )

        return@withContext runCatching {
            when (resolved.kind) {
                ModelKind.TTS_SUPERTONIC -> {
                    val supertonicLang = if (isHindiTarget) "hi" else "en"
                    for (chunk in chunks) {
                        if (cancelledFlag) break
                        var gen = mutex.withLock {
                            ttsInstance.generateWithConfig(
                                text = chunk,
                                config = GenerationConfig(
                                    speed = 1.05f,
                                    sid = sid,
                                    numSteps = 5,
                                    extra = mapOf("lang" to supertonicLang)
                                )
                            )
                        }
                        if (gen.samples.isEmpty() && supertonicLang != "en" && !cancelledFlag) {
                            gen = mutex.withLock {
                                ttsInstance.generateWithConfig(
                                    text = chunk,
                                    config = GenerationConfig(
                                        speed = 1.05f,
                                        sid = sid,
                                        numSteps = 5,
                                        extra = mapOf("lang" to "en")
                                    )
                                )
                            }
                        }
                        if (cancelledFlag) break
                        if (gen.samples.isNotEmpty()) {
                            AudioPlaybackHelper.playFloatPcm(
                                samples = gen.samples,
                                sampleRate = gen.sampleRate,
                                volumeLimit = settings.ambientVolumeLimit
                            )
                        }
                    }
                }
                ModelKind.TTS_KOKORO, ModelKind.TTS_KITTEN, ModelKind.TTS_PIPER -> {
                    val langTag = resolvePhonemizerLangTag(
                        specId = spec?.id ?: chosenId,
                        kind = resolved.kind,
                        ttsLang = runCatching { ttsInstance.lang() }.getOrDefault(""),
                        isHindiTarget = isHindiTarget,
                        hasDevanagari = hasDevanagari
                    )
                    var activeTts = ttsInstance
                    for (chunk in chunks) {
                        if (cancelledFlag) break
                        val phonemes = tryPhonemize(chunk, langTag)
                        val gen = if (phonemes != null) {
                            mutex.withLock {
                                activeTts.generateWithConfig(
                                    text = "",
                                    config = GenerationConfig(
                                        speed = if (resolved.kind == ModelKind.TTS_PIPER) 1.02f else 1.0f,
                                        sid = sid,
                                        phonemeCodepoints = phonemes
                                    )
                                )
                            }
                        } else if (resolved.kind == ModelKind.TTS_KOKORO && resolved.lexiconCsv.isNotBlank()) {
                            val lexTts = loadOrReuseTts(chosenId, resolved, forceLexicon = true) ?: activeTts
                            activeTts = lexTts
                            mutex.withLock {
                                activeTts.generateWithConfig(
                                    text = chunk,
                                    config = GenerationConfig(speed = 1.0f, sid = sid)
                                )
                            }
                        } else {
                            throw IllegalStateException("Phonemization returned null for $langTag")
                        }
                        if (cancelledFlag) break
                        if (gen.samples.isNotEmpty()) {
                            AudioPlaybackHelper.playFloatPcm(
                                samples = gen.samples,
                                sampleRate = gen.sampleRate,
                                volumeLimit = settings.ambientVolumeLimit
                            )
                        }
                    }
                }
                else -> throw IllegalStateException("Unsupported TTS model kind: ${resolved.kind}")
            }
            EngineResult.Success(Unit)
        }.getOrElse { err ->
            Log.e(TAG, "Offline TTS playback failed ($chosenId/${resolved.kind})", err)
            EngineResult.Failure("Offline voice playback error: ${err.message ?: "failed"}")
        }
    }

    private suspend fun loadOrReuseTts(
        modelId: String,
        resolved: ResolvedTtsFiles,
        forceLexicon: Boolean
    ): OfflineTts? = mutex.withLock {
        scheduleIdleUnload()
        if (!allRequiredFilesValid(resolved)) {
            runCatching { offlineTts?.release() }
            offlineTts = null
            loadedModelId = null
            loadedKind = null
            loadedUsedLexiconFallback = false
            return@withLock null
        }

        if (resolved.kind != ModelKind.TTS_SUPERTONIC && !forceLexicon && !phonemizerInitialized) {
            runCatching {
                piperPhonemizeInitialize(appContext)
                phonemizerInitialized = true
            }
        }

        val existing = offlineTts
        if (existing != null &&
            loadedModelId == modelId &&
            loadedKind == resolved.kind &&
            loadedUsedLexiconFallback == forceLexicon
        ) {
            return@withLock existing
        }

        runCatching { existing?.release() }
        val ramMb = ModelCatalog.deviceRamMb(appContext)
        val threads = when {
            ramMb <= 3300 -> 1
            ramMb <= 4500 -> 2
            else -> (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        }
        val lexiconToUse = if (forceLexicon) resolved.lexiconCsv else ""
        val cfg = when (resolved.kind) {
            ModelKind.TTS_SUPERTONIC -> getOfflineTtsConfig(
                modelDir = resolved.dirPath,
                isSupertonic = true,
                durationPredictor = resolved.durationPredictorName,
                textEncoder = resolved.textEncoderName,
                vectorEstimator = resolved.vectorEstimatorName,
                supertonicVocoder = resolved.vocoderName,
                ttsJson = resolved.ttsJsonName,
                unicodeIndexer = resolved.unicodeIndexerName,
                voiceStyle = resolved.voiceStyleName,
                numThreads = threads
            )
            ModelKind.TTS_KITTEN -> getOfflineTtsConfig(
                modelDir = resolved.dirPath,
                modelName = resolved.modelName,
                voices = resolved.voicesFileName,
                lexicon = lexiconToUse,
                isKitten = true,
                numThreads = threads
            )
            ModelKind.TTS_KOKORO -> getOfflineTtsConfig(
                modelDir = resolved.dirPath,
                modelName = resolved.modelName,
                voices = resolved.voicesFileName,
                lexicon = lexiconToUse,
                numThreads = threads
            )
            else -> getOfflineTtsConfig(
                modelDir = resolved.dirPath,
                modelName = resolved.modelName,
                voices = "",
                lexicon = "",
                numThreads = threads
            )
        }
        OfflineTts(assetManager = null, config = cfg).also { created ->
            offlineTts = created
            loadedModelId = modelId
            loadedKind = resolved.kind
            loadedUsedLexiconFallback = forceLexicon
        }
    }

    private fun allRequiredFilesValid(resolved: ResolvedTtsFiles): Boolean {
        val dir = File(resolved.dirPath)
        if (!dir.exists() || !dir.isDirectory) return false
        return when (resolved.kind) {
            ModelKind.TTS_SUPERTONIC -> listOf(
                File(dir, resolved.durationPredictorName),
                File(dir, resolved.textEncoderName),
                File(dir, resolved.vectorEstimatorName),
                File(dir, resolved.vocoderName),
                File(dir, resolved.ttsJsonName),
                File(dir, resolved.unicodeIndexerName),
                File(dir, resolved.voiceStyleName)
            ).all { it.exists() && it.length() > 64L }
            ModelKind.TTS_KOKORO, ModelKind.TTS_KITTEN -> {
                File(resolved.modelPath).let { it.exists() && it.length() > 1024L } &&
                    File(dir, resolved.voicesFileName).let { it.exists() && it.length() > 256L } &&
                    File(resolved.tokensPath).let { it.exists() && it.length() > 0L }
            }
            else -> File(resolved.modelPath).let { it.exists() && it.length() > 1024L }
        }
    }

    private fun tryPhonemize(chunk: String, langTag: String): Array<IntArray>? {
        if (!phonemizerInitialized) return null
        val result = runCatching { piperPhonemizeText(chunk, langTag) }.getOrNull() ?: return null
        return try {
            Array(result.numSentences) { idx -> result.getPhonemes(idx) }
        } finally {
            result.close()
        }
    }

    private fun resolvePhonemizerLangTag(
        specId: String,
        kind: ModelKind,
        ttsLang: String,
        isHindiTarget: Boolean,
        hasDevanagari: Boolean
    ): String {
        if (kind == ModelKind.TTS_KOKORO && specId == "kokoro_multi_lang_v1_0") {
            return if (hasDevanagari || isHindiTarget) "hi" else "en-us"
        }
        if (kind == ModelKind.TTS_KITTEN || specId == "kokoro_en_v0_19") {
            return "en-us"
        }
        return ttsLang.takeIf { it.isNotBlank() }
            ?: if (specId.contains("_hi_")) "hi" else "en-us"
    }

    override fun stop() {
        cancelledFlag = true
        AudioPlaybackHelper.stopAll()
    }

    private fun pickBestInstalledPiperId(
        preferredId: String,
        language: String,
        gender: FlowLoLoConfig.TtsVoiceGender
    ): String? {
        val isWantHindi = language.startsWith("hi")
        val isWantFemale = gender == FlowLoLoConfig.TtsVoiceGender.FEMALE

        val multiLangStudio = listOf("kokoro_multi_lang_v1_0")
        val enStudio = listOf("kokoro_en_v0_19", "supertonic_en_int8", "kitten_nano_en_v0_8")
        val femaleHiPiper = listOf("piper_hi_priyamvada")
        val maleHiPiper = listOf("piper_hi_rohan", "piper_hi_pratham")
        val femaleEnPiper = listOf("piper_en_cori_high", "piper_en_kristin", "piper_en_amy")
        val maleEnPiper = listOf("piper_en_lessac_high", "piper_en_lessac")

        val preferredSupportsLang = when {
            preferredId in multiLangStudio -> true
            isWantHindi -> preferredId.contains("_hi_")
            else -> !preferredId.contains("_hi_")
        }
        val preferredSupportsGender = when {
            preferredId in multiLangStudio || preferredId in enStudio -> true
            isWantFemale -> preferredId in (femaleHiPiper + femaleEnPiper)
            else -> preferredId in (maleHiPiper + maleEnPiper)
        }
        if (preferredSupportsLang && preferredSupportsGender && ModelCatalog.isInstalled(appContext, preferredId)) {
            return preferredId
        }

        val orderedCandidates = when {
            isWantHindi && isWantFemale -> multiLangStudio + femaleHiPiper + maleHiPiper + enStudio + femaleEnPiper + maleEnPiper
            isWantHindi -> multiLangStudio + maleHiPiper + femaleHiPiper + enStudio + maleEnPiper + femaleEnPiper
            isWantFemale -> enStudio + multiLangStudio + femaleEnPiper + maleEnPiper + femaleHiPiper + maleHiPiper
            else -> enStudio + multiLangStudio + maleEnPiper + femaleEnPiper + maleHiPiper + femaleHiPiper
        }
        orderedCandidates.firstOrNull { ModelCatalog.isInstalled(appContext, it) }?.let { return it }

        if (ModelCatalog.isInstalled(appContext, preferredId)) return preferredId
        return ModelCatalog.TTS_MODELS.firstOrNull { ModelCatalog.isInstalled(appContext, it.id) }?.id
    }

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            delay(90_000L)
            mutex.withLock { releaseLocked() }
        }
    }

    fun unloadMemory() {
        scope.launch { mutex.withLock { releaseLocked() } }
    }

    fun invalidateModel(modelId: String) {
        scope.launch {
            mutex.withLock {
                if (loadedModelId == modelId) releaseLocked()
            }
        }
    }

    private fun releaseLocked() {
        idleUnloadJob?.cancel()
        runCatching { offlineTts?.release() }
        offlineTts = null
        loadedModelId = null
        loadedKind = null
        loadedUsedLexiconFallback = false
    }

    companion object {
        private const val TAG = "OfflineStudioTts"

        /**
         * Resolves gender- and language-matched speaker IDs across Kokoro v1.0, Kokoro v0.19,
         * Kitten v0.8, Supertonic, and single-speaker Piper models, safely clamped to `0 until numSpeakers`.
         */
        internal fun resolveSpeakerId(
            specId: String,
            kind: ModelKind,
            isHindi: Boolean,
            isFemale: Boolean,
            numSpeakers: Int
        ): Int {
            val rawSid = when {
                kind == ModelKind.TTS_KOKORO && specId == "kokoro_multi_lang_v1_0" -> when {
                    isHindi && isFemale -> 31  // hf_alpha
                    isHindi -> 33              // hm_omega
                    isFemale -> 3              // af_heart
                    else -> 11                 // am_adam
                }
                kind == ModelKind.TTS_KOKORO && specId == "kokoro_en_v0_19" ->
                    if (isFemale) 1 else 5     // af_bella / am_adam
                kind == ModelKind.TTS_KITTEN ->
                    if (isFemale) 1 else 0     // expr-voice-2-f / expr-voice-2-m
                kind == ModelKind.TTS_SUPERTONIC -> when {
                    isFemale -> 0              // F1
                    numSpeakers >= 10 -> 5     // M1 in [F1..F5, M1..M5]
                    numSpeakers >= 2 -> 1
                    else -> 0
                }
                else -> 0
            }
            val maxSid = (numSpeakers - 1).coerceAtLeast(0)
            return rawSid.coerceIn(0, maxSid)
        }
    }
}
