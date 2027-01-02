package com.flowlolo.keyboard.flowlolo

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import androidx.core.os.UserManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class ModelKind {
    VAD,
    STT_WHISPER,
    STT_MOONSHINE,
    STT_DOLPHIN,
    TTS_PIPER,
    TTS_KOKORO,
    TTS_KITTEN,
    TTS_SUPERTONIC
}

val ModelKind.isTts: Boolean
    get() = this == ModelKind.TTS_PIPER ||
        this == ModelKind.TTS_KOKORO ||
        this == ModelKind.TTS_KITTEN ||
        this == ModelKind.TTS_SUPERTONIC

enum class ArchiveFormat { SINGLE_FILE, TAR_BZ2, MULTI_FILE }

data class DirectModelFile(
    val fileName: String,
    val url: String,
    val sizeBytes: Long,
    val expectedSha256: String? = null
)

data class SpeechModelSpec(
    val id: String,
    val displayName: String,
    val kind: ModelKind,
    val format: ArchiveFormat,
    val downloadUrl: String,
    val expectedSizeBytes: Long,
    val description: String,
    val languages: String,
    val minDeviceRamMb: Int,
    val recommended: Boolean = false,
    val directFiles: List<DirectModelFile> = emptyList(),
    val fallbackUrl: String? = null,
    val expectedSha256: String? = null
) {
    val sizeMb: Int get() = ((expectedSizeBytes + 524_288L) / 1_048_576L).toInt().coerceAtLeast(1)
}

data class ResolvedWhisperFiles(
    val encoderPath: String,
    val decoderPath: String,
    val tokensPath: String
)

data class ResolvedMoonshineFiles(
    val preprocessorPath: String,
    val encoderPath: String,
    val uncachedDecoderPath: String,
    val cachedDecoderPath: String,
    val mergedDecoderPath: String,
    val tokensPath: String
)

data class ResolvedDolphinFiles(
    val modelPath: String,
    val tokensPath: String
)

data class ResolvedPiperFiles(
    val modelPath: String,
    val tokensPath: String,
    val dirPath: String,
    val modelName: String
)

data class ResolvedTtsFiles(
    val kind: ModelKind,
    val dirPath: String,
    val modelPath: String = "",
    val modelName: String = "",
    val tokensPath: String = "",
    val voicesFileName: String = "",
    val lexiconCsv: String = "",
    val durationPredictorName: String = "",
    val textEncoderName: String = "",
    val vectorEstimatorName: String = "",
    val vocoderName: String = "",
    val ttsJsonName: String = "",
    val unicodeIndexerName: String = "",
    val voiceStyleName: String = ""
)

/**
 * Verified catalog of real open-source Sherpa-ONNX v2.0.4 speech models (ASR + VAD + Studio/Piper TTS).
 * Stored strictly inside Credential-Encrypted private files (`filesDir/flowlolo_models`), never cacheDir.
 */
object ModelCatalog {

    const val VERIFIED_MARKER = ".flowlolo_verified"
    const val SILERO_VAD_ID = "silero_vad_int8"

    private val _installedModelIds = MutableStateFlow<Set<String>>(emptySet())
    val installedModelIds: StateFlow<Set<String>> = _installedModelIds.asStateFlow()

    fun refreshInstalledModels(context: Context): Set<String> {
        val allIds = (STT_MODELS + TTS_MODELS + VAD_MODEL)
            .filter { isInstalled(context, it.id) }
            .map { it.id }
            .toSet()
        _installedModelIds.value = allIds
        return allIds
    }

    val VAD_MODEL = SpeechModelSpec(
        id = SILERO_VAD_ID,
        displayName = "Silero VAD (Voice Detector)",
        kind = ModelKind.VAD,
        format = ArchiveFormat.SINGLE_FILE,
        downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.int8.onnx",
        expectedSizeBytes = 212_860L,
        description = "Ultra-light voice activity detector that trims silence before Whisper runs.",
        languages = "All languages",
        minDeviceRamMb = 1024,
        recommended = true
    )

    val STT_MODELS: List<SpeechModelSpec> = listOf(
        SpeechModelSpec(
            id = "whisper_tiny",
            displayName = "Whisper Tiny int8 (Hindi + English)",
            kind = ModelKind.STT_WHISPER,
            format = ArchiveFormat.MULTI_FILE,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.tar.bz2",
            expectedSizeBytes = 103_640_000L,
            description = "Fast offline Hindi, Hinglish & English dictation (direct quantized int8 download — zero unpack wait).",
            languages = "Hindi, English, Hinglish",
            minDeviceRamMb = 2048,
            recommended = true,
            directFiles = listOf(
                DirectModelFile(
                    fileName = "tiny-encoder.int8.onnx",
                    url = "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny/resolve/main/tiny-encoder.int8.onnx",
                    sizeBytes = 12_920_000L
                ),
                DirectModelFile(
                    fileName = "tiny-decoder.int8.onnx",
                    url = "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny/resolve/main/tiny-decoder.int8.onnx",
                    sizeBytes = 89_900_000L
                ),
                DirectModelFile(
                    fileName = "tiny-tokens.txt",
                    url = "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny/resolve/main/tiny-tokens.txt",
                    sizeBytes = 820_000L
                )
            ),
            fallbackUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.tar.bz2"
        ),
        SpeechModelSpec(
            id = "moonshine_tiny_en",
            displayName = "Moonshine Tiny EN (30 MB)",
            kind = ModelKind.STT_MOONSHINE,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27.tar.bz2",
            expectedSizeBytes = 29_858_559L,
            description = "Ultra-light quantized English ASR (~30 MB), near-instant on mid-range chips.",
            languages = "English",
            minDeviceRamMb = 1536
        ),
        SpeechModelSpec(
            id = "dolphin_ctc",
            displayName = "Dolphin Base Multi-Lang (80 MB)",
            kind = ModelKind.STT_DOLPHIN,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-dolphin-base-ctc-multi-lang-int8-2025-04-02.tar.bz2",
            expectedSizeBytes = 80_671_385L,
            description = "Single-pass CTC multilingual speech recognition optimised for Indic/Asian accents.",
            languages = "Hindi, English, Multilingual",
            minDeviceRamMb = 2048
        ),
        SpeechModelSpec(
            id = "whisper_base",
            displayName = "Whisper Base int8 (Higher Accuracy)",
            kind = ModelKind.STT_WHISPER,
            format = ArchiveFormat.MULTI_FILE,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.tar.bz2",
            expectedSizeBytes = 160_900_000L,
            description = "Balanced Hindi + Hinglish accuracy (direct int8 CDN files for 4 GB+ RAM phones).",
            languages = "Hindi, English, Hinglish",
            minDeviceRamMb = 3500,
            directFiles = listOf(
                DirectModelFile(
                    fileName = "base-encoder.int8.onnx",
                    url = "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base/resolve/main/base-encoder.int8.onnx",
                    sizeBytes = 29_100_000L
                ),
                DirectModelFile(
                    fileName = "base-decoder.int8.onnx",
                    url = "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base/resolve/main/base-decoder.int8.onnx",
                    sizeBytes = 131_000_000L
                ),
                DirectModelFile(
                    fileName = "base-tokens.txt",
                    url = "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base/resolve/main/base-tokens.txt",
                    sizeBytes = 820_000L
                )
            ),
            fallbackUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.tar.bz2"
        ),
        SpeechModelSpec(
            id = "whisper_turbo",
            displayName = "Whisper Large v3 Turbo (Flagship)",
            kind = ModelKind.STT_WHISPER,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-turbo.tar.bz2",
            expectedSizeBytes = 563_790_207L,
            description = "Highest on-device Whisper accuracy (~564 MB). Ideal for 6 GB+ RAM phones.",
            languages = "Hindi, English, 95+ languages",
            minDeviceRamMb = 5500
        )
    )

    val STUDIO_TTS_MODELS: List<SpeechModelSpec> = listOf(
        SpeechModelSpec(
            id = "kokoro_multi_lang_v1_0",
            displayName = "Kokoro 82M Studio (Hindi + EN)",
            kind = ModelKind.TTS_KOKORO,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2",
            expectedSizeBytes = 132_371_493L,
            description = "Human-natural 82M multi-speaker voice for Hindi (hf_alpha/hm_omega) & English (af_heart/am_adam).",
            languages = "hi-IN · en · Female & Male",
            minDeviceRamMb = 3072,
            recommended = true
        ),
        SpeechModelSpec(
            id = "kokoro_en_v0_19",
            displayName = "Kokoro 82M English Studio",
            kind = ModelKind.TTS_KOKORO,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-en-v0_19.tar.bz2",
            expectedSizeBytes = 103_248_205L,
            description = "Ultra-natural studio English Kokoro multi-speaker voice (US & UK Female/Male).",
            languages = "en-US/GB · Female & Male",
            minDeviceRamMb = 2560,
            recommended = true
        ),
        SpeechModelSpec(
            id = "supertonic_en_int8",
            displayName = "Supertonic Studio (Ultra-Fast)",
            kind = ModelKind.TTS_SUPERTONIC,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-tts-int8-2026-03-06.tar.bz2",
            expectedSizeBytes = 84_692_981L,
            description = "Ultra-fast self-contained neural TTS (no phonemizer needed) with Female & Male styles.",
            languages = "en · Multi-Speaker · Fast",
            minDeviceRamMb = 2560,
            recommended = true
        ),
        SpeechModelSpec(
            id = "kitten_nano_en_v0_8",
            displayName = "Kitten Nano EN (Natural 31 MB)",
            kind = ModelKind.TTS_KITTEN,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kitten-nano-en-v0_8-int8.tar.bz2",
            expectedSizeBytes = 31_220_690L,
            description = "Crisp lightweight natural English multi-speaker voice (Female & Male in 31 MB).",
            languages = "en-US · Female & Male",
            minDeviceRamMb = 1536,
            recommended = true
        )
    )

    val PIPER_TTS_MODELS: List<SpeechModelSpec> = listOf(
        SpeechModelSpec(
            id = "piper_hi_priyamvada",
            displayName = "Hindi Female — Priyamvada",
            kind = ModelKind.TTS_PIPER,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-hi_IN-priyamvada-medium-int8.tar.bz2",
            expectedSizeBytes = 21_097_319L,
            description = "Warm natural Indian Hindi female offline voice (21 MB).",
            languages = "hi-IN · Female",
            minDeviceRamMb = 1536,
            recommended = true
        ),
        SpeechModelSpec(
            id = "piper_hi_rohan",
            displayName = "Hindi Male — Rohan",
            kind = ModelKind.TTS_PIPER,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-hi_IN-rohan-medium-int8.tar.bz2",
            expectedSizeBytes = 21_064_499L,
            description = "Clear natural Indian Hindi male offline voice (21 MB).",
            languages = "hi-IN · Male",
            minDeviceRamMb = 1536,
            recommended = true
        ),
        SpeechModelSpec(
            id = "piper_hi_pratham",
            displayName = "Hindi Male — Pratham",
            kind = ModelKind.TTS_PIPER,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-hi_IN-pratham-medium-int8.tar.bz2",
            expectedSizeBytes = 20_987_965L,
            description = "Expressive Hindi male speaker for crisp readback (21 MB).",
            languages = "hi-IN · Male",
            minDeviceRamMb = 1536
        ),
        SpeechModelSpec(
            id = "piper_en_cori_high",
            displayName = "English Female — Cori Studio High",
            kind = ModelKind.TTS_PIPER,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_GB-cori-high-int8.tar.bz2",
            expectedSizeBytes = 35_038_210L,
            description = "Latest studio high-definition human female voice (35 MB).",
            languages = "en-GB · Female · High",
            minDeviceRamMb = 2048,
            recommended = true
        ),
        SpeechModelSpec(
            id = "piper_en_lessac_high",
            displayName = "English Male — Lessac Studio High",
            kind = ModelKind.TTS_PIPER,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-high-int8.tar.bz2",
            expectedSizeBytes = 35_022_847L,
            description = "Latest studio high-definition natural human male voice (35 MB).",
            languages = "en-US · Male · High",
            minDeviceRamMb = 2048,
            recommended = true
        ),
        SpeechModelSpec(
            id = "piper_en_kristin",
            displayName = "English Female — Kristin Smooth",
            kind = ModelKind.TTS_PIPER,
            format = ArchiveFormat.TAR_BZ2,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-kristin-medium-int8.tar.bz2",
            expectedSizeBytes = 20_882_061L,
            description = "Compact conversational English female voice (21 MB).",
            languages = "en-US · Female",
            minDeviceRamMb = 1536
        )
    )

    val TTS_MODELS: List<SpeechModelSpec> = STUDIO_TTS_MODELS + PIPER_TTS_MODELS

    val ALL_MODELS: List<SpeechModelSpec> = listOf(VAD_MODEL) + STT_MODELS + TTS_MODELS

    fun findById(id: String): SpeechModelSpec? = ALL_MODELS.firstOrNull { it.id == id }

    fun modelsRootDir(context: Context): File? {
        if (!UserManagerCompat.isUserUnlocked(context)) return null
        return File(context.filesDir, "flowlolo_models").apply { mkdirs() }
    }

    fun modelDir(context: Context, modelId: String): File? {
        val root = modelsRootDir(context) ?: return null
        return File(root, modelId)
    }

    fun isInstalled(context: Context, modelId: String): Boolean {
        val spec = findById(modelId) ?: return false
        val dir = modelDir(context, modelId) ?: return false
        return isDirectoryValid(spec, dir)
    }

    fun hasValidModelFiles(spec: SpeechModelSpec, dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        return when (spec.kind) {
            ModelKind.VAD -> File(dir, "silero_vad.int8.onnx").let { it.exists() && it.length() > 50_000L }
            ModelKind.STT_WHISPER -> resolveWhisperFromDir(dir) != null
            ModelKind.STT_MOONSHINE -> resolveMoonshineFromDir(dir) != null
            ModelKind.STT_DOLPHIN -> resolveDolphinFromDir(dir) != null
            ModelKind.TTS_PIPER -> resolvePiperFromDir(dir) != null
            ModelKind.TTS_KOKORO -> resolveKokoroFromDir(dir) != null
            ModelKind.TTS_KITTEN -> resolveKittenFromDir(dir) != null
            ModelKind.TTS_SUPERTONIC -> resolveSupertonicFromDir(dir) != null
        }
    }

    fun looksLikeHtmlError(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() == 0L) return false
        return runCatching {
            val buf = ByteArray(32)
            val n = file.inputStream().use { it.read(buf) }
            if (n <= 0) return@runCatching false
            val head = String(buf, 0, n, Charsets.UTF_8).trimStart().lowercase()
            head.startsWith("<!doc") ||
                head.startsWith("<html") ||
                head.startsWith("<head") ||
                head.startsWith("{\"error\"") ||
                head.startsWith("access denied")
        }.getOrDefault(false)
    }

    fun isDirectoryValid(spec: SpeechModelSpec, dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val marker = File(dir, VERIFIED_MARKER)
        if (!marker.exists() || marker.length() == 0L) return false
        val markerText = runCatching { marker.readText() }.getOrNull().orEmpty()
        val hasIdMarker = markerText.contains("id=${spec.id}") && markerText.contains("sha256=")
        val hasLegacyMarker = markerText.contains("verified")
        if (!hasIdMarker && !hasLegacyMarker) return false
        val expected = spec.expectedSha256?.trim()
        if (!expected.isNullOrBlank() && !markerText.contains("sha256=$expected", ignoreCase = true)) {
            return false
        }
        if (!hasValidModelFiles(spec, dir)) return false
        val dirFiles = dir.walkTopDown()
            .filter { it.isFile && !it.name.startsWith(".") }
            .toList()
        if (dirFiles.isEmpty()) return false
        if (dirFiles.any { it.length() == 0L || looksLikeHtmlError(it) }) return false
        val modelBinaries = dirFiles.filter { f ->
            val lower = f.name.lowercase()
            lower.endsWith(".onnx") || lower.endsWith(".bin") || lower.endsWith(".tflite") || lower.endsWith(".ort")
        }
        if (modelBinaries.any { it.length() < 256L }) return false
        val maxLen = (modelBinaries.maxOfOrNull { it.length() } ?: dirFiles.maxOf { it.length() })
        if (maxLen < 256L) return false
        return true
    }

    fun resolveVadPath(context: Context): String? {
        val dir = modelDir(context, SILERO_VAD_ID) ?: return null
        if (!isDirectoryValid(VAD_MODEL, dir)) return null
        return File(dir, "silero_vad.int8.onnx").absolutePath
    }

    fun resolveWhisper(context: Context, modelId: String): ResolvedWhisperFiles? {
        val dir = modelDir(context, modelId) ?: return null
        return resolveWhisperFromDir(dir)
    }

    fun resolveMoonshine(context: Context, modelId: String): ResolvedMoonshineFiles? {
        val dir = modelDir(context, modelId) ?: return null
        return resolveMoonshineFromDir(dir)
    }

    fun resolveDolphin(context: Context, modelId: String): ResolvedDolphinFiles? {
        val dir = modelDir(context, modelId) ?: return null
        return resolveDolphinFromDir(dir)
    }

    fun resolvePiper(context: Context, modelId: String): ResolvedPiperFiles? {
        val dir = modelDir(context, modelId) ?: return null
        return resolvePiperFromDir(dir)
    }

    fun resolveTts(context: Context, modelId: String): ResolvedTtsFiles? {
        val dir = modelDir(context, modelId) ?: return null
        val spec = findById(modelId)
        return resolveTtsFromDir(spec, dir)
    }

    fun resolveTtsFromDir(spec: SpeechModelSpec?, dir: File): ResolvedTtsFiles? {
        return when (spec?.kind) {
            ModelKind.TTS_SUPERTONIC -> resolveSupertonicFromDir(dir)
            ModelKind.TTS_KITTEN -> resolveKittenFromDir(dir)
            ModelKind.TTS_KOKORO -> resolveKokoroFromDir(dir)
            ModelKind.TTS_PIPER -> resolvePiperFromDir(dir)?.let {
                ResolvedTtsFiles(
                    kind = ModelKind.TTS_PIPER,
                    dirPath = it.dirPath,
                    modelPath = it.modelPath,
                    modelName = it.modelName,
                    tokensPath = it.tokensPath
                )
            }
            else -> resolveSupertonicFromDir(dir)
                ?: resolveKokoroFromDir(dir)
                ?: resolvePiperFromDir(dir)?.let {
                    ResolvedTtsFiles(
                        kind = ModelKind.TTS_PIPER,
                        dirPath = it.dirPath,
                        modelPath = it.modelPath,
                        modelName = it.modelName,
                        tokensPath = it.tokensPath
                    )
                }
        }
    }

    fun resolveWhisperFromDir(dir: File): ResolvedWhisperFiles? {
        val files = collectLeafFiles(dir)
        val encoder = files.firstOrNull { it.name.endsWith("encoder.int8.onnx") }
            ?: files.firstOrNull { it.name.endsWith("encoder.onnx") }
            ?: files.firstOrNull { it.name.contains("encoder") && it.name.endsWith(".onnx") }
            ?: return null
        val decoder = files.firstOrNull { it.name.endsWith("decoder.int8.onnx") }
            ?: files.firstOrNull { it.name.endsWith("decoder.onnx") }
            ?: files.firstOrNull { it.name.contains("decoder") && it.name.endsWith(".onnx") }
            ?: return null
        val tokens = files.firstOrNull { it.name.endsWith("tokens.txt") } ?: return null
        return ResolvedWhisperFiles(encoder.absolutePath, decoder.absolutePath, tokens.absolutePath)
    }

    fun resolveMoonshineFromDir(dir: File): ResolvedMoonshineFiles? {
        val files = collectLeafFiles(dir)
        val encoder = files.firstOrNull {
            (it.name.contains("encoder") || it.name.startsWith("encode")) && it.name.endsWith(".onnx")
        } ?: return null
        val tokens = files.firstOrNull { it.name.endsWith("tokens.txt") } ?: return null
        val merged = files.firstOrNull { it.name.contains("merged") && it.name.endsWith(".onnx") }
        val preproc = files.firstOrNull { it.name.contains("preprocess") && it.name.endsWith(".onnx") }
        val uncached = files.firstOrNull { it.name.contains("uncached") && it.name.endsWith(".onnx") }
        val cached = files.firstOrNull { it.name.contains("cached") && !it.name.contains("uncached") && it.name.endsWith(".onnx") }
        if (merged == null && (preproc == null || uncached == null || cached == null)) return null
        return ResolvedMoonshineFiles(
            preprocessorPath = preproc?.absolutePath.orEmpty(),
            encoderPath = encoder.absolutePath,
            uncachedDecoderPath = uncached?.absolutePath.orEmpty(),
            cachedDecoderPath = cached?.absolutePath.orEmpty(),
            mergedDecoderPath = merged?.absolutePath.orEmpty(),
            tokensPath = tokens.absolutePath
        )
    }

    fun resolveDolphinFromDir(dir: File): ResolvedDolphinFiles? {
        val files = collectLeafFiles(dir)
        val model = files.firstOrNull { it.name.endsWith(".int8.onnx") }
            ?: files.firstOrNull { it.name.endsWith(".onnx") }
            ?: return null
        val tokens = files.firstOrNull { it.name.endsWith("tokens.txt") } ?: return null
        return ResolvedDolphinFiles(model.absolutePath, tokens.absolutePath)
    }

    fun resolvePiperFromDir(dir: File): ResolvedPiperFiles? {
        val files = collectLeafFiles(dir)
        val model = files.firstOrNull { f ->
            f.name.endsWith(".onnx") && files.any { it.name == "${f.name}.json" }
        } ?: files.firstOrNull { it.name.endsWith(".onnx") } ?: return null
        val tokens = files.firstOrNull { it.name == "tokens.txt" }
            ?: files.firstOrNull { it.name.endsWith("tokens.txt") }
            ?: return null
        val modelDir = model.parentFile ?: dir
        return ResolvedPiperFiles(
            modelPath = model.absolutePath,
            tokensPath = tokens.absolutePath,
            dirPath = modelDir.absolutePath,
            modelName = model.name
        )
    }

    fun resolveKokoroFromDir(dir: File): ResolvedTtsFiles? =
        resolveVoicesTtsFromDir(dir, ModelKind.TTS_KOKORO)

    fun resolveKittenFromDir(dir: File): ResolvedTtsFiles? =
        resolveVoicesTtsFromDir(dir, ModelKind.TTS_KITTEN)

    private fun resolveVoicesTtsFromDir(dir: File, kind: ModelKind): ResolvedTtsFiles? {
        val files = collectLeafFiles(dir)
        val model = files.firstOrNull { it.name == "model.int8.onnx" }
            ?: files.firstOrNull { it.name == "model.onnx" }
            ?: files.firstOrNull { it.name.endsWith(".int8.onnx") }
            ?: files.firstOrNull { it.name.endsWith(".onnx") }
            ?: return null
        val modelDir = model.parentFile ?: dir
        val voices = files.firstOrNull { it.parentFile == modelDir && it.name == "voices.bin" }
            ?: files.firstOrNull { it.name == "voices.bin" }
            ?: files.firstOrNull { it.name.contains("voices") && it.name.endsWith(".bin") }
            ?: return null
        val tokens = files.firstOrNull { it.parentFile == modelDir && it.name == "tokens.txt" }
            ?: files.firstOrNull { it.name == "tokens.txt" }
            ?: return null
        if (voices.parentFile != modelDir || tokens.parentFile != modelDir) {
            return null
        }
        val lexicons = files
            .filter {
                it.parentFile == modelDir &&
                    (it.name == "lexicon.txt" || (it.name.startsWith("lexicon-") && it.name.endsWith(".txt")))
            }
            .joinToString(",") { it.name }
        return ResolvedTtsFiles(
            kind = kind,
            dirPath = modelDir.absolutePath,
            modelPath = model.absolutePath,
            modelName = model.name,
            tokensPath = tokens.absolutePath,
            voicesFileName = voices.name,
            lexiconCsv = lexicons
        )
    }

    fun resolveSupertonicFromDir(dir: File): ResolvedTtsFiles? {
        val files = collectLeafFiles(dir)
        val duration = files.firstOrNull { it.name.contains("duration_predictor") && it.name.endsWith(".onnx") }
            ?: return null
        val modelDir = duration.parentFile ?: dir
        val textEnc = files.firstOrNull { it.parentFile == modelDir && it.name.contains("text_encoder") && it.name.endsWith(".onnx") }
            ?: return null
        val vecEst = files.firstOrNull { it.parentFile == modelDir && it.name.contains("vector_estimator") && it.name.endsWith(".onnx") }
            ?: return null
        val vocoder = files.firstOrNull { it.parentFile == modelDir && it.name.contains("vocoder") && it.name.endsWith(".onnx") }
            ?: return null
        val ttsJson = files.firstOrNull { it.parentFile == modelDir && it.name == "tts.json" }
            ?: return null
        val unicodeIdx = files.firstOrNull {
            it.parentFile == modelDir && (it.name == "unicode_indexer.bin" || it.name == "unicode_index.bin")
        } ?: return null
        val voiceStyle = files.firstOrNull {
            it.parentFile == modelDir && (it.name == "voice.bin" || it.name.contains("voice") && it.name.endsWith(".bin"))
        } ?: return null
        return ResolvedTtsFiles(
            kind = ModelKind.TTS_SUPERTONIC,
            dirPath = modelDir.absolutePath,
            modelPath = vocoder.absolutePath,
            modelName = vocoder.name,
            durationPredictorName = duration.name,
            textEncoderName = textEnc.name,
            vectorEstimatorName = vecEst.name,
            vocoderName = vocoder.name,
            ttsJsonName = ttsJson.name,
            unicodeIndexerName = unicodeIdx.name,
            voiceStyleName = voiceStyle.name
        )
    }

    fun describeMissingFiles(spec: SpeechModelSpec, dir: File): String {
        val files = collectLeafFiles(dir).map { it.name }.toSet()
        val missing = mutableListOf<String>()
        when (spec.kind) {
            ModelKind.TTS_KOKORO, ModelKind.TTS_KITTEN -> {
                if (files.none { it.endsWith(".onnx") }) missing += ".onnx"
                if (files.none { it.contains("voices") && it.endsWith(".bin") }) missing += "voices.bin"
                if ("tokens.txt" !in files) missing += "tokens.txt"
            }
            ModelKind.TTS_SUPERTONIC -> {
                if (files.none { it.contains("duration_predictor") && it.endsWith(".onnx") }) missing += "duration_predictor.onnx"
                if (files.none { it.contains("text_encoder") && it.endsWith(".onnx") }) missing += "text_encoder.onnx"
                if (files.none { it.contains("vector_estimator") && it.endsWith(".onnx") }) missing += "vector_estimator.onnx"
                if (files.none { it.contains("vocoder") && it.endsWith(".onnx") }) missing += "vocoder.onnx"
                if ("tts.json" !in files) missing += "tts.json"
                if (files.none { it == "unicode_indexer.bin" || it == "unicode_index.bin" }) missing += "unicode_indexer.bin"
                if (files.none { it == "voice.bin" || (it.contains("voice") && it.endsWith(".bin")) }) missing += "voice.bin"
            }
            else -> return ""
        }
        return if (missing.isEmpty()) "" else " (missing: ${missing.joinToString(", ")})"
    }

    fun deleteModel(context: Context, modelId: String): Boolean {
        val root = modelsRootDir(context)
        val dir = modelDir(context, modelId)
        val dirDeleted = if (dir != null && dir.exists()) dir.deleteRecursively() else true
        if (root != null) {
            val tmpDir = File(root, "$modelId.tmp")
            if (tmpDir.exists()) tmpDir.deleteRecursively()
            val downloadsDir = File(root, "_downloads")
            if (downloadsDir.exists()) {
                downloadsDir.listFiles()?.forEach { file ->
                    if (file.name == "$modelId.part" ||
                        file.name == "$modelId.part.etag" ||
                        file.name.startsWith("${modelId}_")
                    ) {
                        file.deleteRecursively()
                    }
                }
            }
        }
        refreshInstalledModels(context)
        return dirDeleted && (dir == null || !dir.exists())
    }

    fun totalStorageUsedBytes(context: Context): Long {
        val root = modelsRootDir(context) ?: return 0L
        return root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun hasEnoughDiskSpace(context: Context, expectedBytes: Long): Boolean {
        val root = modelsRootDir(context) ?: return false
        return runCatching {
            val stats = StatFs(root.absolutePath)
            stats.availableBytes >= expectedBytes * 2L + 20_000_000L
        }.getOrDefault(false)
    }

    fun deviceRamMb(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 4096
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return (info.totalMem / 1_048_576L).toInt()
    }

    private fun collectLeafFiles(dir: File): List<File> {
        if (!dir.exists()) return emptyList()
        return dir.walkTopDown()
            .filter { it.isFile && it.length() > 0L && it.name != VERIFIED_MARKER }
            .sortedBy { it.name }
            .toList()
    }
}
