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
    private val voiceCacheLock = Any()
    private val cachedVoices = HashMap<String, Voice>()

    override val kind: EngineKind = EngineKind.OFFLINE
    override val name: String = "Android System TTS"

    private fun resolvePreferredTtsEngine(): String? = runCatching {
        val pm = appContext.packageManager
        val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
        val services = pm.queryIntentServices(intent, 0)
        services.firstOrNull { it.serviceInfo?.packageName == GOOGLE_TTS_PKG }?.serviceInfo?.packageName
    }.getOrNull()

    private fun createTtsInstance(listener: TextToSpeech.OnInitListener): TextToSpeech {
        val googlePkg = resolvePreferredTtsEngine()
        return if (!googlePkg.isNullOrBlank()) {
            TextToSpeech(appContext, listener, googlePkg)
        } else {
            TextToSpeech(appContext, listener)
        }
    }

    private fun warmGenderVoiceCacheLocked(engine: TextToSpeech) {
        cachedVoices.clear()
        val hiLocale = Locale.forLanguageTag("hi-IN")
        val enLocale = Locale.forLanguageTag("en-IN")
        selectBestVoice(engine, hiLocale, FlowLoLoConfig.TtsVoiceGender.FEMALE)?.let { cachedVoices["hi_FEMALE"] = it }
        selectBestVoice(engine, hiLocale, FlowLoLoConfig.TtsVoiceGender.MALE)?.let { cachedVoices["hi_MALE"] = it }
        selectBestVoice(engine, enLocale, FlowLoLoConfig.TtsVoiceGender.FEMALE)?.let { cachedVoices["en_FEMALE"] = it }
        selectBestVoice(engine, enLocale, FlowLoLoConfig.TtsVoiceGender.MALE)?.let { cachedVoices["en_MALE"] = it }
    }

    fun warmUp() {
        if (tts != null) return
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (tts == null && readyDeferred == null) {
                val deferred = CompletableDeferred<Boolean>()
                readyDeferred = deferred
                runCatching {
                    tts = createTtsInstance { status ->
                        val ok = status == TextToSpeech.SUCCESS
                        if (ok) {
                            tts?.let { engine -> synchronized(voiceCacheLock) { warmGenderVoiceCacheLocked(engine) } }
                        }
                        deferred.complete(ok)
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
                val ok = withTimeoutOrNull(4000L) { def.await() } ?: false
                if (ok && tts != null) return@withContext true
            }
        }
        val deferred = CompletableDeferred<Boolean>()
        readyDeferred = deferred
        runCatching {
            tts = createTtsInstance { status ->
                val ok = status == TextToSpeech.SUCCESS
                if (ok) {
                    tts?.let { engine -> synchronized(voiceCacheLock) { warmGenderVoiceCacheLocked(engine) } }
                }
                deferred.complete(ok)
            }
        }.onFailure {
            deferred.complete(false)
        }
        withTimeoutOrNull(4500L) { deferred.await() } ?: false
    }

    private fun voiceMatchesGender(voice: Voice, wantFemale: Boolean): Boolean {
        val lower = voice.name.lowercase(Locale.ROOT)
        val featStr = runCatching { voice.features?.joinToString(" ")?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        val combined = "$lower $featStr"
        val femaleHints = listOf("female", "#female", "-hia", "-hic", "-hie", "-ena", "-enc", "-ene", "-sfb", "-sfg", "-sf")
        val maleHints = listOf("#male", "-hib", "-hid", "-enb", "-end", "-iom", "-srm")
        val hasMaleWord = Regex("\\bmale\\b").containsMatchIn(combined) && !combined.contains("female")
        return if (wantFemale) {
            femaleHints.any { combined.contains(it) }
        } else {
            hasMaleWord || maleHints.any { combined.contains(it) }
        }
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

        return matching.maxByOrNull { v ->
            var score = v.quality
            if (!v.isNetworkConnectionRequired) score += 240
            if (v.locale == targetLocale) score += 180
            if (v.locale?.country.equals("IN", ignoreCase = true)) score += 90
            val matchesWanted = voiceMatchesGender(v, wantFemale)
            val matchesOpposite = voiceMatchesGender(v, !wantFemale)
            if (matchesWanted) score += 700
            if (matchesOpposite) score -= 500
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
        val isHindiTarget = hasDevanagari || isHinglish || language.startsWith("hi")
        val targetLocale = if (isHindiTarget) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")
        val langKey = "${if (isHindiTarget) "hi" else "en"}_${settings.ttsVoiceGender.name}"

        // Set fallback language FIRST, then apply verified Voice BEFORE every speak() (since setLanguage resets engine.voice)
        val chosenVoice = synchronized(voiceCacheLock) {
            cachedVoices[langKey] ?: selectBestVoice(engine, targetLocale, settings.ttsVoiceGender)?.also {
                cachedVoices[langKey] = it
            }
        }
        if (chosenVoice == null) {
            val langRes = engine.setLanguage(targetLocale)
            if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            }
        }

        val usedExplicitGenderVoice = if (chosenVoice != null) {
            runCatching {
                chosenVoice.locale?.let { engine.setLanguage(it) }
                engine.voice = chosenVoice
            }
            voiceMatchesGender(chosenVoice, settings.ttsVoiceGender == FlowLoLoConfig.TtsVoiceGender.FEMALE)
        } else {
            false
        }

        runCatching {
            engine.setSpeechRate(1.0f)
            engine.setPitch(
                if (usedExplicitGenderVoice) 1.0f
                else if (settings.ttsVoiceGender == FlowLoLoConfig.TtsVoiceGender.MALE) 0.85f else 1.06f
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
                    // Re-apply explicit gender voice before every queued utterance
                    chosenVoice?.let { v -> runCatching { if (engine.voice?.name != v.name) engine.voice = v } }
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
        synchronized(voiceCacheLock) { cachedVoices.clear() }
        tts = null
        readyDeferred = null
    }

    companion object {
        private const val GOOGLE_TTS_PKG = "com.google.android.tts"
    }
}

class MuteTtsEngine : TtsEngine {
    override val kind: EngineKind = EngineKind.OFFLINE
    override val name: String = "Mute / Off"
    override suspend fun speak(text: String, language: String): EngineResult<Unit> = EngineResult.Success(Unit)
    override fun stop() = Unit
}

/**
 * No-download Android live continuous SpeechRecognizer with explicit OEM service discovery,
 * silence-timeout slider wiring, and DND-safe restart beep suppression.
 */
class AndroidSystemSttController(private val context: Context) {
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile
    private var recognizer: SpeechRecognizer? = null
    @Volatile
    private var userStopped = true
    @Volatile
    private var continuousEnabled = false
    @Volatile
    private var currentLangTag = "auto"
    @Volatile
    private var silenceTimeoutMs = 9_000L

    private var partialCallback: ((String) -> Unit)? = null
    private var finalCallback: ((String) -> Unit)? = null
    private var errorCallback: ((String) -> Unit)? = null
    private var levelCallback: ((Float) -> Unit)? = null
    private var consecutiveRetries: Int = 0
    private val beepMutedFlag = java.util.concurrent.atomic.AtomicBoolean(false)
    private val restoreBeepRunnable = Runnable { restoreBeepStreams() }

    private fun isDndBlockingAudioControl(): Boolean {
        return runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
            nm != null && nm.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        }.getOrDefault(true)
    }

    private fun suppressBeepTemporarily() {
        if (isDndBlockingAudioControl()) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return
        runCatching {
            mainHandler.removeCallbacks(restoreBeepRunnable)
            if (beepMutedFlag.compareAndSet(false, true)) {
                am.adjustStreamVolume(android.media.AudioManager.STREAM_SYSTEM, android.media.AudioManager.ADJUST_MUTE, 0)
                am.adjustStreamVolume(android.media.AudioManager.STREAM_NOTIFICATION, android.media.AudioManager.ADJUST_MUTE, 0)
            }
            mainHandler.postDelayed(restoreBeepRunnable, 420L)
        }.onFailure {
            beepMutedFlag.set(false)
        }
    }

    private fun restoreBeepStreams() {
        mainHandler.removeCallbacks(restoreBeepRunnable)
        if (!beepMutedFlag.compareAndSet(true, false)) return
        if (isDndBlockingAudioControl()) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return
        runCatching {
            am.adjustStreamVolume(android.media.AudioManager.STREAM_SYSTEM, android.media.AudioManager.ADJUST_UNMUTE, 0)
            am.adjustStreamVolume(android.media.AudioManager.STREAM_NOTIFICATION, android.media.AudioManager.ADJUST_UNMUTE, 0)
        }
    }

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
        silenceMs: Long = 9_000L,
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
            mainHandler.post {
                startListening(languageTag, continuous, silenceMs, onLevel, onPartial, onFinal, onError)
            }
            return
        }
        destroyNow()
        userStopped = false
        continuousEnabled = continuous
        consecutiveRetries = 0
        currentLangTag = languageTag
        silenceTimeoutMs = silenceMs.coerceIn(5_000L, 12_000L)
        levelCallback = onLevel
        partialCallback = onPartial
        finalCallback = onFinal
        errorCallback = onError
        bindAndStart(languageTag, isRestart = false)
    }

    private fun bindAndStart(languageTag: String, isRestart: Boolean) {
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
            restoreBeepStreams()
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
                    mainHandler.postDelayed({
                        if (!userStopped) bindAndStart(currentLangTag, isRestart = true)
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
                    mainHandler.postDelayed({
                        if (!userStopped) bindAndStart(currentLangTag, isRestart = true)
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
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceTimeoutMs)
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                (silenceTimeoutMs * 85L / 100L).coerceAtLeast(6_000L)
            )
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2_500L)
            if (languageTag != "auto" && languageTag.isNotBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            }
        }
        if (isRestart) {
            suppressBeepTemporarily()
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
        mainHandler.post {
            runCatching { recognizer?.stopListening() }
            restoreBeepStreams()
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
            mainHandler.post { cleanup() }
        }
    }

    fun destroyNow() {
        userStopped = true
        continuousEnabled = false
        levelCallback = null
        partialCallback = null
        finalCallback = null
        errorCallback = null
        restoreBeepStreams()
        destroyNowKeepCallbacks()
    }

    fun stop() {
        destroyNow()
    }
}
