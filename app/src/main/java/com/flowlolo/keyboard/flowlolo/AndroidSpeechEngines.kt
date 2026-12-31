package com.flowlolo.keyboard.flowlolo

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

internal object SpeechTextNormalizer {
    private val urlRegex = Regex("""https?://\S+""")
    private val markdownRegex = Regex("""[*_`#~|>]+""")
    private val multiSpaceRegex = Regex("""\s+""")

    fun normalizeForSpeech(raw: String): String {
        val noUrls = urlRegex.replace(raw, " link ")
        val noMd = markdownRegex.replace(noUrls, " ")
        return noMd
            .replace("\n", ". ")
            .replace("•", ", ")
            .replace("—", ", ")
            .let { multiSpaceRegex.replace(it, " ").trim() }
    }

    fun splitForStreaming(raw: String, maxChunkChars: Int = 130): List<String> {
        val normalized = normalizeForSpeech(raw).take(1800)
        if (normalized.isBlank()) return emptyList()
        val parts = normalized.split(Regex("""(?<=[.!?।])\s+"""))
        val out = mutableListOf<String>()
        val buf = StringBuilder()
        for (p in parts) {
            val trimmed = p.trim()
            if (trimmed.isEmpty()) continue
            if (buf.isNotEmpty() && buf.length + 1 + trimmed.length > maxChunkChars) {
                out.add(buf.toString())
                buf.clear()
            }
            if (trimmed.length > maxChunkChars) {
                if (buf.isNotEmpty()) {
                    out.add(buf.toString())
                    buf.clear()
                }
                var idx = 0
                while (idx < trimmed.length) {
                    val end = (idx + maxChunkChars).coerceAtMost(trimmed.length)
                    val cut = if (end < trimmed.length) {
                        trimmed.lastIndexOf(' ', end).takeIf { it > idx + 30 } ?: end
                    } else end
                    out.add(trimmed.substring(idx, cut).trim())
                    idx = cut
                }
            } else {
                if (buf.isNotEmpty()) buf.append(' ')
                buf.append(trimmed)
            }
        }
        if (buf.isNotEmpty()) out.add(buf.toString())
        return out
    }
}

/**
 * Native Android TextToSpeech wrapper supporting Hindi (`hi-IN`) & Indian English (`en-IN` / `en-US`)
 * with pre-warming, best Female/Male voice matching, and normalized pronunciation.
 */
class AndroidSystemTtsEngine(
    context: Context,
    private val settingsProvider: () -> FlowLoLoSettings
) : TtsEngine {

    private val appContext = context.applicationContext
    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var readyDeferred: CompletableDeferred<Boolean>? = null

    override val kind: EngineKind = EngineKind.OFFLINE
    override val name: String = "Android System TTS"

    fun warmUp() {
        if (tts != null) return
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (tts == null && readyDeferred == null) {
                val deferred = CompletableDeferred<Boolean>()
                readyDeferred = deferred
                runCatching {
                    tts = TextToSpeech(appContext) { status ->
                        deferred.complete(status == TextToSpeech.SUCCESS)
                    }
                }.onFailure {
                    deferred.complete(false)
                }
            }
        }
    }

    private suspend fun ensureTtsReady(): Boolean = withContext(Dispatchers.Main) {
        readyDeferred?.let { def ->
            if (def.isCompleted) {
                if (def.await() && tts != null) return@withContext true
            } else {
                return@withContext withTimeoutOrNull(4000L) { def.await() } ?: false
            }
        }
        val deferred = CompletableDeferred<Boolean>()
        readyDeferred = deferred
        tts = TextToSpeech(appContext) { status ->
            deferred.complete(status == TextToSpeech.SUCCESS)
        }
        withTimeoutOrNull(4500L) { deferred.await() } ?: false
    }

    private fun selectBestVoice(
        engine: TextToSpeech,
        targetLocale: Locale,
        gender: FlowLoLoConfig.TtsVoiceGender
    ): Voice? {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        if (voices.isEmpty()) return null
        val wantFemale = gender == FlowLoLoConfig.TtsVoiceGender.FEMALE
        val langPrefix = targetLocale.language.lowercase(Locale.ROOT)
        val matching = voices.filter { v ->
            v.locale?.language?.equals(langPrefix, ignoreCase = true) == true
        }.ifEmpty {
            voices.filter { it.locale?.language?.equals("en", ignoreCase = true) == true }
        }
        if (matching.isEmpty()) return null

        val femaleHints = listOf("female", "woman", "-hia", "-hic", "-ene", "-ena", "-sfb", "-sfg", "-sf")
        val maleHints = listOf("male", "-hib", "-hid", "-hie", "-enb", "-end", "-iom", "-srm")

        return matching.maxByOrNull { v ->
            val lower = v.name.lowercase(Locale.ROOT)
            var score = v.quality
            if (!v.isNetworkConnectionRequired) score += 220
            if (v.locale == targetLocale) score += 160
            val matchesFemale = femaleHints.any { lower.contains(it) }
            val matchesMale = maleHints.any { lower.contains(it) && !lower.contains("female") }
            if (wantFemale && matchesFemale) score += 450
            if (!wantFemale && matchesMale) score += 450
            if (wantFemale && matchesMale) score -= 200
            if (!wantFemale && matchesFemale) score -= 200
            score
        }
    }

    override suspend fun speak(text: String, language: String): EngineResult<Unit> {
        val clean = SpeechTextNormalizer.normalizeForSpeech(text)
        if (clean.isEmpty()) return EngineResult.Success(Unit)
        if (!ensureTtsReady()) {
            return EngineResult.Failure("System Text-to-Speech unavailable on this device.")
        }
        val engine = tts ?: return EngineResult.Failure("System TTS not initialized")
        val settings = settingsProvider()

        val hasDevanagari = clean.any { it in '\u0900'..'\u097F' }
        val isHinglish = !hasDevanagari && (
            language.startsWith("hi") ||
                settings.writeAs == FlowLoLoConfig.WriteAs.HINGLISH_ROMAN ||
                TranscriptGuards.isPredominantlyHinglish(clean)
            )
        val spokenText = if (isHinglish) TranscriptGuards.hinglishToDevanagariForTts(clean) else clean
        val targetLocale = when {
            hasDevanagari || isHinglish || language.startsWith("hi") -> Locale.forLanguageTag("hi-IN")
            else -> Locale.forLanguageTag("en-IN")
        }
        val langRes = engine.setLanguage(targetLocale)
        if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }
        val chosenVoice = selectBestVoice(engine, targetLocale, settings.ttsVoiceGender)
        var usedExplicitGenderVoice = false
        if (chosenVoice != null) {
            runCatching { engine.voice = chosenVoice }
            val vLower = chosenVoice.name.lowercase(Locale.ROOT)
            usedExplicitGenderVoice = if (settings.ttsVoiceGender == FlowLoLoConfig.TtsVoiceGender.FEMALE) {
                listOf("female", "-hia", "-hic", "-ene", "-ena", "-sfb", "-sfg").any { vLower.contains(it) }
            } else {
                listOf("-hib", "-hid", "-hie", "-enb", "-end", "-iom").any { vLower.contains(it) } ||
                    (vLower.contains("male") && !vLower.contains("female"))
            }
        }
        runCatching {
            engine.setSpeechRate(1.0f)
            engine.setPitch(
                if (usedExplicitGenderVoice) 1.0f
                else if (settings.ttsVoiceGender == FlowLoLoConfig.TtsVoiceGender.MALE) 0.88f else 1.04f
            )
        }

        val volume = settings.ambientVolumeLimit.coerceIn(0.1f, 1.0f)
        val chunks = SpeechTextNormalizer.splitForStreaming(spokenText, maxChunkChars = 140)
            .ifEmpty { listOf(spokenText.take(2500)) }
        val finalUtteranceId = UUID.randomUUID().toString()

        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(uid: String?) {}
                    override fun onDone(uid: String?) {
                        if (uid == finalUtteranceId && cont.isActive) {
                            cont.resume(EngineResult.Success(Unit))
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(uid: String?) {
                        if (cont.isActive) {
                            cont.resume(EngineResult.Failure("System TTS playback failed"))
                        }
                    }
                })
                val params = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume)
                }
                var started = false
                for (i in chunks.indices) {
                    val uid = if (i == chunks.lastIndex) finalUtteranceId else "chunk_${i}_${UUID.randomUUID()}"
                    val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                    val rc = engine.speak(chunks[i], mode, params, uid)
                    if (i == 0) started = (rc == TextToSpeech.SUCCESS)
                }
                if (!started && cont.isActive) {
                    cont.resume(EngineResult.Failure("Unable to start system TTS playback"))
                }
                cont.invokeOnCancellation { runCatching { engine.stop() } }
            }
        }
    }

    override fun stop() {
        runCatching { tts?.stop() }
    }

    fun release() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        readyDeferred = null
    }
}

class MuteTtsEngine : TtsEngine {
    override val kind: EngineKind = EngineKind.OFFLINE
    override val name: String = "Mute / Off"
    override suspend fun speak(text: String, language: String): EngineResult<Unit> = EngineResult.Success(Unit)
    override fun stop() = Unit
}

/**
 * No-download Android live continuous SpeechRecognizer with explicit OEM service discovery
 * and clean error signaling so live dictation works smoothly across Android 11-16 devices.
 */
class AndroidSystemSttController(private val context: Context) {
    @Volatile
    private var recognizer: SpeechRecognizer? = null
    @Volatile
    private var userStopped = true
    @Volatile
    private var continuousEnabled = false
    @Volatile
    private var currentLangTag = "auto"

    private var partialCallback: ((String) -> Unit)? = null
    private var finalCallback: ((String) -> Unit)? = null
    private var errorCallback: ((String) -> Unit)? = null
    private var levelCallback: ((Float) -> Unit)? = null
    private var consecutiveRetries: Int = 0

    fun resolveRecognitionService(): ComponentName? {
        return runCatching {
            val intent = Intent(RecognitionService.SERVICE_INTERFACE)
            val infos = context.packageManager.queryIntentServices(intent, 0)
            val preferred = infos.firstOrNull {
                it.serviceInfo.packageName.contains("google")
            } ?: infos.firstOrNull()
            preferred?.serviceInfo?.let { ComponentName(it.packageName, it.name) }
        }.getOrNull()
    }

    fun isAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context) || resolveRecognitionService() != null

    fun startListening(
        languageTag: String,
        continuous: Boolean = false,
        onLevel: ((Float) -> Unit)? = null,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            onError("Allow Microphone permission to use Voice Typing.")
            return
        }
        if (!isAvailable()) {
            onError("Built-in live speech service not installed on this ROM.")
            return
        }
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                startListening(languageTag, continuous, onLevel, onPartial, onFinal, onError)
            }
            return
        }
        destroyNow()
        userStopped = false
        continuousEnabled = continuous
        consecutiveRetries = 0
        currentLangTag = languageTag
        levelCallback = onLevel
        partialCallback = onPartial
        finalCallback = onFinal
        errorCallback = onError
        bindAndStart(languageTag)
    }

    private fun bindAndStart(languageTag: String) {
        if (userStopped) return
        val sr = runCatching {
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                SpeechRecognizer.createSpeechRecognizer(context)
            } else {
                val cn = resolveRecognitionService()
                    ?: throw IllegalStateException("No RecognitionService found")
                SpeechRecognizer.createSpeechRecognizer(context, cn)
            }
        }.getOrElse { error ->
            recognizer = null
            userStopped = true
            errorCallback?.invoke("Live speech unavailable (${error.message ?: "error"}). Switching to capture.")
            return
        }
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                consecutiveRetries = 0
            }
            override fun onBeginningOfSpeech() {
                consecutiveRetries = 0
            }
            override fun onRmsChanged(rmsdB: Float) {
                if (!userStopped) {
                    val normalized = ((rmsdB + 2f) / 10f).coerceIn(0.06f, 1f)
                    levelCallback?.invoke(normalized)
                }
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                if (userStopped) return
                val recoverable = error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_NO_MATCH ||
                    (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && consecutiveRetries < 3)
                if (continuousEnabled && recoverable) {
                    consecutiveRetries++
                    destroyNowKeepCallbacks()
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        if (!userStopped) bindAndStart(currentLangTag)
                    }, 150L)
                    return
                }
                userStopped = true
                errorCallback?.invoke("Android Speech error ($error)")
                destroyNow()
            }

            override fun onResults(results: Bundle?) {
                consecutiveRetries = 0
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = matches?.firstOrNull().orEmpty().trim()
                if (best.isNotBlank()) {
                    finalCallback?.invoke(best)
                }
                if (continuousEnabled && !userStopped) {
                    destroyNowKeepCallbacks()
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        if (!userStopped) bindAndStart(currentLangTag)
                    }, 140L)
                } else {
                    userStopped = true
                    destroyNow()
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                consecutiveRetries = 0
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (partial.isNotBlank()) partialCallback?.invoke(partial)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            if (languageTag != "auto" && languageTag.isNotBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            }
        }
        runCatching {
            sr.startListening(intent)
        }.onFailure { error ->
            userStopped = true
            destroyNow()
            errorCallback?.invoke("Live speech unavailable (${error.message ?: "error"}). Switching to capture.")
        }
    }

    fun finishListeningGracefully() {
        continuousEnabled = false
        userStopped = true
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { recognizer?.stopListening() }
        }
    }

    private fun destroyNowKeepCallbacks() {
        val target = recognizer ?: return
        recognizer = null
        val cleanup = {
            runCatching {
                target.cancel()
                target.destroy()
            }
            Unit
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            cleanup()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post { cleanup() }
        }
    }

    fun destroyNow() {
        userStopped = true
        continuousEnabled = false
        levelCallback = null
        partialCallback = null
        finalCallback = null
        errorCallback = null
        destroyNowKeepCallbacks()
    }

    fun stop() {
        destroyNow()
    }
}
