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
 * 100% On-Device Sherpa-ONNX v2.0.4 Piper TTS engine (Hindi Priyamvada/Rohan & English Cori/Lessac High + Kristin).
 * Streams sentence-by-sentence so playback starts quickly with natural pronunciation and Female/Male voice matching.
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
    private var loadedGender: FlowLoLoConfig.TtsVoiceGender? = null
    private var offlineTts: OfflineTts? = null
    private var idleUnloadJob: Job? = null
    @Volatile
    private var cancelledFlag = false

    override val kind: EngineKind = EngineKind.OFFLINE
    override val name: String = "Offline Piper TTS"

    override suspend fun speak(text: String, language: String): EngineResult<Unit> = withContext(Dispatchers.IO) {
        cancelledFlag = false
        val settings = settingsProvider()
        val isHindiTarget = text.any { it in '\u0900'..'\u097F' } || language.startsWith("hi")
        val chosenId = pickBestInstalledPiperId(
            preferredId = settings.offlinePiperId,
            language = if (isHindiTarget) "hi" else language,
            gender = settings.ttsVoiceGender
        ) ?: return@withContext EngineResult.Failure(
            "No offline voice downloaded yet. Download Hindi/English Female or Male voice (~21 MB)."
        )

        val resolved = ModelCatalog.resolvePiper(appContext, chosenId)
            ?: return@withContext EngineResult.Failure("Piper voice files missing for $chosenId.")

        val ttsInstance = mutex.withLock {
            scheduleIdleUnload()
            if (!phonemizerInitialized) {
                piperPhonemizeInitialize(appContext)
                phonemizerInitialized = true
            }
            val existing = offlineTts
            val modelFileValid = File(resolved.modelPath).let { it.exists() && it.length() > 1024L }
            if (!modelFileValid) {
                runCatching { existing?.release() }
                offlineTts = null
                loadedModelId = null
                loadedGender = null
                return@withLock null
            }
            if (existing != null && loadedModelId == chosenId && loadedGender == settings.ttsVoiceGender) {
                existing
            } else {
                runCatching { existing?.release() }
                val cfg = getOfflineTtsConfig(
                    modelDir = resolved.dirPath,
                    modelName = resolved.modelName,
                    voices = "",
                    lexicon = ""
                )
                OfflineTts(assetManager = null, config = cfg).also { created ->
                    offlineTts = created
                    loadedModelId = chosenId
                    loadedGender = settings.ttsVoiceGender
                }
            }
        } ?: return@withContext EngineResult.Failure("Offline voice binary corrupt or deleted ($chosenId). Re-download in Voice tab.")

        val chunks = SpeechTextNormalizer.splitForStreaming(text, maxChunkChars = 125)
        if (chunks.isEmpty()) return@withContext EngineResult.Success(Unit)

        return@withContext runCatching {
            val langTag = ttsInstance.lang().takeIf { it.isNotBlank() }
                ?: if (chosenId.contains("_hi_")) "hi" else "en-us"
            for (chunk in chunks) {
                if (cancelledFlag) break
                val result = piperPhonemizeText(chunk, langTag)
                    ?: throw IllegalStateException("Phonemization returned null")
                val phonemes = try {
                    Array(result.numSentences) { idx -> result.getPhonemes(idx) }
                } finally {
                    result.close()
                }
                if (cancelledFlag) break
                val gen = mutex.withLock {
                    ttsInstance.generateWithConfig(
                        text = "",
                        config = GenerationConfig(
                            speed = 1.02f,
                            sid = 0,
                            phonemeCodepoints = phonemes
                        )
                    )
                }
                if (cancelledFlag) break
                AudioPlaybackHelper.playFloatPcm(
                    samples = gen.samples,
                    sampleRate = gen.sampleRate,
                    volumeLimit = settings.ambientVolumeLimit
                )
            }
            EngineResult.Success(Unit)
        }.getOrElse { err ->
            Log.e(TAG, "Piper TTS playback failed", err)
            EngineResult.Failure("Offline voice playback error: ${err.message ?: "failed"}")
        }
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
        val femaleHi = listOf("piper_hi_priyamvada")
        val maleHi = listOf("piper_hi_rohan", "piper_hi_pratham")
        val femaleEn = listOf("piper_en_cori_high", "piper_en_kristin", "piper_en_amy")
        val maleEn = listOf("piper_en_lessac_high", "piper_en_lessac")

        val isWantFemale = gender == FlowLoLoConfig.TtsVoiceGender.FEMALE
        val preferredMatchesGender = when {
            isWantFemale && preferredId in (femaleHi + femaleEn) -> true
            !isWantFemale && preferredId in (maleHi + maleEn) -> true
            else -> false
        }
        val preferredMatchesLang = when {
            language.startsWith("hi") -> preferredId.contains("_hi_")
            language.startsWith("en") -> preferredId.contains("_en_")
            else -> true
        }
        if (preferredMatchesGender && preferredMatchesLang && ModelCatalog.isInstalled(appContext, preferredId)) {
            return preferredId
        }

        val orderedCandidates = when {
            language.startsWith("hi") && isWantFemale -> femaleHi + maleHi + femaleEn + maleEn
            language.startsWith("hi") -> maleHi + femaleHi + maleEn + femaleEn
            isWantFemale -> femaleEn + maleEn + femaleHi + maleHi
            else -> maleEn + femaleEn + maleHi + femaleHi
        }
        orderedCandidates.firstOrNull { ModelCatalog.isInstalled(appContext, it) }?.let { return it }

        if (ModelCatalog.isInstalled(appContext, preferredId)) return preferredId
        return ModelCatalog.TTS_MODELS.firstOrNull { ModelCatalog.isInstalled(appContext, it.id) }?.id
    }

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            delay(90_000L)
            mutex.withLock {
                runCatching { offlineTts?.release() }
                offlineTts = null
                loadedModelId = null
                loadedGender = null
            }
        }
    }

    fun unloadMemory() {
        scope.launch {
            mutex.withLock {
                idleUnloadJob?.cancel()
                runCatching { offlineTts?.release() }
                offlineTts = null
                loadedModelId = null
                loadedGender = null
            }
        }
    }

    fun invalidateModel(modelId: String) {
        scope.launch {
            mutex.withLock {
                if (loadedModelId == modelId) {
                    idleUnloadJob?.cancel()
                    runCatching { offlineTts?.release() }
                    offlineTts = null
                    loadedModelId = null
                    loadedGender = null
                }
            }
        }
    }

    companion object {
        private const val TAG = "OfflinePiperTts"
    }
}
