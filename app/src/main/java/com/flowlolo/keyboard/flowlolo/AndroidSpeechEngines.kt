package com.flowlolo.keyboard.flowlolo

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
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
 * Deprecated in v2.6.1: SpeechRecognizer caused repeated OEM "tunuk-tunuk" restart beeps
 * and premature silence cutoffs. All live dictation now runs continuously through
 * [AudioCaptureController] (16 kHz mono PCM16 AudioRecord) until explicit Done or Cancel.
 *
 * Kept only for API/test backward compatibility.
 */
@Deprecated(
    "Deprecated in v2.6.1: use AudioCaptureController continuous 16kHz PCM capture instead of SpeechRecognizer."
)
class AndroidSystemSttController(@Suppress("UNUSED_PARAMETER") private val context: Context) {

    fun resolveRecognitionService(): ComponentName? = null

    fun isAvailable(): Boolean = false

    fun startListening(
        languageTag: String,
        continuous: Boolean = false,
        silenceMs: Long = 9_000L,
        onLevel: ((Float) -> Unit)? = null,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        onError("Built-in beep-prone SpeechRecognizer disabled. FlowLoLo uses continuous 16 kHz AudioRecord.")
    }

    fun finishListeningGracefully() = Unit

    fun destroyNow() = Unit

    fun stop() = Unit
}
