package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Native Android TextToSpeech wrapper supporting Hindi (`hi-IN`) & Indian English (`en-IN` / `en-US`)
 * out of the box without downloading extra files.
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

    private suspend fun ensureTtsReady(): Boolean = withContext(Dispatchers.Main) {
        readyDeferred?.let { def ->
            if (def.isCompleted) return@withContext def.await()
        }
        val deferred = CompletableDeferred<Boolean>()
        readyDeferred = deferred
        tts = TextToSpeech(appContext) { status ->
            deferred.complete(status == TextToSpeech.SUCCESS)
        }
        withTimeoutOrNull(5000L) { deferred.await() } ?: false
    }

    override suspend fun speak(text: String, language: String): EngineResult<Unit> {
        val clean = text.trim()
        if (clean.isEmpty()) return EngineResult.Success(Unit)
        if (!ensureTtsReady()) {
            return EngineResult.Failure("System Text-to-Speech unavailable on this device.")
        }
        val engine = tts ?: return EngineResult.Failure("System TTS not initialized")

        val hasDevanagari = clean.any { it in '\u0900'..'\u097F' }
        val targetLocale = when {
            hasDevanagari || language.startsWith("hi") -> Locale.forLanguageTag("hi-IN")
            else -> Locale.forLanguageTag("en-IN")
        }
        val langRes = engine.setLanguage(targetLocale)
        if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }

        val volume = settingsProvider().ambientVolumeLimit.coerceIn(0.1f, 1.0f)
        val utteranceId = UUID.randomUUID().toString()

        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(uid: String?) {}
                    override fun onDone(uid: String?) {
                        if (uid == utteranceId && cont.isActive) {
                            cont.resume(EngineResult.Success(Unit))
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(uid: String?) {
                        if (uid == utteranceId && cont.isActive) {
                            cont.resume(EngineResult.Failure("System TTS playback failed"))
                        }
                    }
                })
                val params = Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume)
                }
                val rc = engine.speak(clean.take(2500), TextToSpeech.QUEUE_FLUSH, params, utteranceId)
                if (rc != TextToSpeech.SUCCESS && cont.isActive) {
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
 * Fallback live Android SpeechRecognizer when user picks built-in OS speech instead of Whisper/Groq.
 */
class AndroidSystemSttController(private val context: Context) {
    @Volatile
    private var recognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        languageTag: String,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!isAvailable()) {
            onError("Built-in Android Speech service unavailable. Pick Offline Whisper or Groq.")
            return
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            onError("Allow Microphone permission to use Voice Typing.")
            return
        }
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                startListening(languageTag, onPartial, onFinal, onError)
            }
            return
        }
        stop()
        val sr = runCatching {
            SpeechRecognizer.createSpeechRecognizer(context)
        }.getOrElse { error ->
            recognizer = null
            onError("Android Speech unavailable (${error.message ?: "error"}). Switch to Offline Whisper or Groq.")
            return
        }
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                onError("Android Speech error ($error)")
                stop()
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = matches?.firstOrNull().orEmpty().trim()
                onFinal(best)
                stop()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (partial.isNotBlank()) onPartial(partial)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (languageTag != "auto" && languageTag.isNotBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            }
        }
        runCatching {
            sr.startListening(intent)
        }.onFailure { error ->
            destroyNow()
            onError("Voice service unavailable (${error.message ?: "error"}). Pick Offline Whisper or Groq.")
        }
    }

    fun finishListeningGracefully() {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { recognizer?.stopListening() }
        }
    }

    fun destroyNow() {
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

    fun stop() {
        destroyNow()
    }
}
