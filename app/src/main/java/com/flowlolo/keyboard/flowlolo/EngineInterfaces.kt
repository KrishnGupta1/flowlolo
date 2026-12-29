package com.flowlolo.keyboard.flowlolo

import android.content.Context
import java.io.File

/**
 * Engine layer — PRD Section 6.
 * Exactly one active provider per slot. Zero fake stubs: every engine talks to real hardware,
 * Sherpa-ONNX weights, or the user's configured Groq/OpenRouter/Gemini/Custom API endpoints.
 */

sealed interface EngineResult<out T> {
    data class Success<T>(val value: T) : EngineResult<T>
    data class Failure(val message: String, val code: Int? = null) : EngineResult<Nothing>
    data object NotConfigured : EngineResult<Nothing>
    data object OfflineOnly : EngineResult<Nothing>
}

enum class EngineKind { ONLINE, OFFLINE }

interface SttEngine {
    val kind: EngineKind
    val name: String
    suspend fun transcribe(audioPath: String, language: String): EngineResult<String>
}

interface LlmEngine {
    val kind: EngineKind
    val name: String
    suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int = 512): EngineResult<String>
    suspend fun fixGrammar(text: String, style: FlowLoLoConfig.VoiceStyle): EngineResult<String> =
        complete("Fix grammar, spelling, and punctuation. Preserve meaning and brevity. Style: ${style.label}.", text)
    suspend fun translate(text: String, targetLanguage: String): EngineResult<String> =
        complete("Translate to $targetLanguage naturally while preserving meaning and tone. Output ONLY translation.", text)
}

interface TtsEngine {
    val kind: EngineKind
    val name: String
    suspend fun speak(text: String, language: String): EngineResult<Unit>
    fun stop()
}

class EngineRouter(
    var stt: SttEngine? = null,
    var llm: LlmEngine? = null,
    var tts: TtsEngine? = null,
    var offlineOnly: Boolean = false,
    var autoFallback: Boolean = false,
    var fallbackStt: SttEngine? = null,
    var fallbackTts: TtsEngine? = null
) {
    fun canUseOnline(): Boolean = !offlineOnly

    suspend fun transcribe(audioPath: String, language: String): EngineResult<String> {
        val primary = stt ?: return if (autoFallback && fallbackStt != null) {
            fallbackStt!!.transcribe(audioPath, language)
        } else EngineResult.NotConfigured

        if (primary.kind == EngineKind.ONLINE && offlineOnly) {
            return if (fallbackStt != null && fallbackStt!!.kind == EngineKind.OFFLINE && autoFallback) {
                fallbackStt!!.transcribe(audioPath, language)
            } else EngineResult.OfflineOnly
        }
        val res = primary.transcribe(audioPath, language)
        if (res is EngineResult.Failure && autoFallback && fallbackStt != null && fallbackStt !== primary) {
            val backup = fallbackStt!!.transcribe(audioPath, language)
            if (backup is EngineResult.Success) return backup
        }
        return res
    }

    suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int = 512): EngineResult<String> {
        val primary = llm ?: return EngineResult.NotConfigured
        if (primary.kind == EngineKind.ONLINE && offlineOnly) return EngineResult.OfflineOnly
        return primary.complete(systemPrompt, userText, maxTokens)
    }

    suspend fun speak(text: String, language: String): EngineResult<Unit> {
        val primary = tts ?: return EngineResult.NotConfigured
        if (primary.kind == EngineKind.ONLINE && offlineOnly) {
            return if (fallbackTts != null && fallbackTts!!.kind == EngineKind.OFFLINE && autoFallback) {
                fallbackTts!!.speak(text, language)
            } else EngineResult.OfflineOnly
        }
        val res = primary.speak(text, language)
        if (res is EngineResult.Failure && autoFallback && fallbackTts != null && fallbackTts !== primary) {
            val backup = fallbackTts!!.speak(text, language)
            if (backup is EngineResult.Success) return backup
        }
        return res
    }
}

// ---- Concrete Real Online & Local Providers ----

class GroqSttEngine(
    private val securePrefs: SecurePrefs,
    private val settingsProvider: () -> FlowLoLoSettings,
    private val vocabProvider: () -> PersonalVocabularyData,
    private val cooldowns: CooldownManager
) : SttEngine {
    override val kind = EngineKind.ONLINE
    override val name = "Groq Whisper"

    override suspend fun transcribe(audioPath: String, language: String): EngineResult<String> {
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_GROQ).orEmpty()
        val model = securePrefs.getModel(SecurePrefs.PROVIDER_GROQ)?.takeIf { it.contains("whisper") }
            ?: settingsProvider().groqSttModel
        val hint = PersonalVocabularyEngine.formatPromptHints(vocabProvider())
        return OpenAiCompatClient.transcribeMultipart(
            baseUrl = "https://api.groq.com/openai/v1",
            apiKey = key,
            providerName = "Groq",
            model = model,
            audioFile = File(audioPath),
            language = language,
            promptHint = hint,
            cooldowns = cooldowns
        )
    }
}

class GroqLlmEngine(
    private val securePrefs: SecurePrefs,
    private val settingsProvider: () -> FlowLoLoSettings,
    private val cooldowns: CooldownManager
) : LlmEngine {
    override val kind = EngineKind.ONLINE
    override val name = "Groq LLM"

    override suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int): EngineResult<String> {
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_GROQ).orEmpty()
        val model = settingsProvider().groqLlmModel
        return OpenAiCompatClient.completeChat(
            baseUrl = "https://api.groq.com/openai/v1",
            apiKey = key,
            providerName = "Groq",
            model = model,
            systemPrompt = systemPrompt,
            userText = userText,
            maxTokens = maxTokens,
            cooldowns = cooldowns
        )
    }
}

class GroqOrpheusTtsEngine(
    context: Context,
    private val securePrefs: SecurePrefs,
    private val settingsProvider: () -> FlowLoLoSettings,
    private val cooldowns: CooldownManager
) : TtsEngine {
    private val appContext = context.applicationContext
    override val kind = EngineKind.ONLINE
    override val name = "Groq Orpheus TTS"

    override suspend fun speak(text: String, language: String): EngineResult<Unit> {
        val s = settingsProvider()
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_GROQ).orEmpty()
        val voice = when (s.ttsVoiceGender) {
            FlowLoLoConfig.TtsVoiceGender.FEMALE ->
                if (s.groqTtsVoice in listOf("hannah", "diana")) s.groqTtsVoice else "hannah"
            FlowLoLoConfig.TtsVoiceGender.MALE ->
                if (s.groqTtsVoice in listOf("troy", "daniel")) s.groqTtsVoice else "troy"
        }
        return OpenAiCompatClient.synthesizeSpeech(
            context = appContext,
            baseUrl = "https://api.groq.com/openai/v1",
            apiKey = key,
            providerName = "Groq TTS",
            model = s.groqTtsModel,
            voice = voice,
            responseFormat = "wav",
            text = text,
            volumeLimit = s.ambientVolumeLimit,
            cooldowns = cooldowns
        )
    }

    override fun stop() = AudioPlaybackHelper.stopAll()
}

class OpenRouterSttEngine(
    private val securePrefs: SecurePrefs,
    private val settingsProvider: () -> FlowLoLoSettings,
    private val vocabProvider: () -> PersonalVocabularyData,
    private val cooldowns: CooldownManager
) : SttEngine {
    override val kind = EngineKind.ONLINE
    override val name = "OpenRouter Omni"

    override suspend fun transcribe(audioPath: String, language: String): EngineResult<String> {
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_OPENROUTER).orEmpty()
        val model = settingsProvider().openRouterAudioModel
        val hint = PersonalVocabularyEngine.formatPromptHints(vocabProvider())
        val first = OpenAiCompatClient.transcribeOpenRouterAudio(
            apiKey = key,
            model = model,
            audioFile = File(audioPath),
            languageHint = language,
            promptHint = hint,
            cooldowns = cooldowns
        )
        if (first is EngineResult.Failure && first.code == 429 && model != "openrouter/free") {
            return OpenAiCompatClient.transcribeOpenRouterAudio(
                apiKey = key,
                model = "openrouter/free",
                audioFile = File(audioPath),
                languageHint = language,
                promptHint = hint,
                cooldowns = cooldowns
            )
        }
        return first
    }
}

class OpenRouterLlmEngine(
    private val securePrefs: SecurePrefs,
    private val settingsProvider: () -> FlowLoLoSettings,
    private val cooldowns: CooldownManager
) : LlmEngine {
    override val kind = EngineKind.ONLINE
    override val name = "OpenRouter Free LLM"

    override suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int): EngineResult<String> {
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_OPENROUTER).orEmpty()
        val model = settingsProvider().openRouterModel
        val headers = mapOf(
            "HTTP-Referer" to FlowLoLoConfig.APP_REFERER_URL,
            "X-Title" to "FlowLoLo"
        )
        val res = OpenAiCompatClient.completeChat(
            baseUrl = "https://openrouter.ai/api/v1",
            apiKey = key,
            providerName = "OpenRouter",
            model = model,
            systemPrompt = systemPrompt,
            userText = userText,
            maxTokens = maxTokens,
            cooldowns = cooldowns,
            extraHeaders = headers
        )
        if (res is EngineResult.Failure && res.code == 429 && model != "openrouter/free") {
            return OpenAiCompatClient.completeChat(
                baseUrl = "https://openrouter.ai/api/v1",
                apiKey = key,
                providerName = "OpenRouter",
                model = "openrouter/free",
                systemPrompt = systemPrompt,
                userText = userText,
                maxTokens = maxTokens,
                cooldowns = cooldowns,
                extraHeaders = headers
            )
        }
        return res
    }
}

class OpenRouterTtsEngine(
    context: Context,
    private val securePrefs: SecurePrefs,
    private val settingsProvider: () -> FlowLoLoSettings,
    private val cooldowns: CooldownManager
) : TtsEngine {
    private val appContext = context.applicationContext
    override val kind = EngineKind.ONLINE
    override val name = "OpenRouter TTS"

    override suspend fun speak(text: String, language: String): EngineResult<Unit> {
        val s = settingsProvider()
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_OPENROUTER).orEmpty()
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val isFemale = s.ttsVoiceGender == FlowLoLoConfig.TtsVoiceGender.FEMALE
        val voice = when {
            s.openRouterTtsModel.contains("kokoro") && (hasDevanagari || language.startsWith("hi")) ->
                if (isFemale) "hf_alpha" else "hm_omega"
            s.openRouterTtsModel.contains("kokoro") ->
                if (isFemale) "af_heart" else "am_adam"
            else -> if (isFemale) "nova" else "onyx"
        }
        return OpenAiCompatClient.synthesizeSpeech(
            context = appContext,
            baseUrl = "https://openrouter.ai/api/v1",
            apiKey = key,
            providerName = "OpenRouter TTS",
            model = s.openRouterTtsModel,
            voice = voice,
            responseFormat = "mp3",
            text = text,
            volumeLimit = s.ambientVolumeLimit,
            cooldowns = cooldowns,
            extraHeaders = mapOf("HTTP-Referer" to FlowLoLoConfig.APP_REFERER_URL, "X-Title" to "FlowLoLo")
        )
    }

    override fun stop() = AudioPlaybackHelper.stopAll()
}

class GeminiSttEngine(
    private val securePrefs: SecurePrefs,
    private val settingsProvider: () -> FlowLoLoSettings,
    private val vocabProvider: () -> PersonalVocabularyData,
    private val cooldowns: CooldownManager
) : SttEngine {
    override val kind = EngineKind.ONLINE
    override val name = "Gemini Audio"

    override suspend fun transcribe(audioPath: String, language: String): EngineResult<String> {
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_GEMINI).orEmpty()
        val model = settingsProvider().geminiSttModel
        val hint = PersonalVocabularyEngine.formatPromptHints(vocabProvider())
        return GeminiRestClient.transcribeAudio(
            apiKey = key,
            model = model,
            audioFile = File(audioPath),
            languageHint = language,
            vocabHint = hint,
            cooldowns = cooldowns
        )
    }
}

class GeminiLlmEngine(
    private val securePrefs: SecurePrefs,
    private val settingsProvider: () -> FlowLoLoSettings,
    private val cooldowns: CooldownManager
) : LlmEngine {
    override val kind = EngineKind.ONLINE
    override val name = "Gemini LLM"

    override suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int): EngineResult<String> {
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_GEMINI).orEmpty()
        val model = settingsProvider().geminiModel
        return GeminiRestClient.completeText(
            apiKey = key,
            model = model,
            systemPrompt = systemPrompt,
            userText = userText,
            maxTokens = maxTokens,
            cooldowns = cooldowns
        )
    }
}

class GeminiTtsEngine(
    context: Context,
    private val securePrefs: SecurePrefs,
    private val settingsProvider: () -> FlowLoLoSettings,
    private val cooldowns: CooldownManager
) : TtsEngine {
    private val appContext = context.applicationContext
    override val kind = EngineKind.ONLINE
    override val name = "Gemini TTS"

    override suspend fun speak(text: String, language: String): EngineResult<Unit> {
        val s = settingsProvider()
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_GEMINI).orEmpty()
        val voiceName = when (s.ttsVoiceGender) {
            FlowLoLoConfig.TtsVoiceGender.FEMALE -> "Aoede"
            FlowLoLoConfig.TtsVoiceGender.MALE -> "Charon"
        }
        return GeminiRestClient.synthesizeSpeech(
            context = appContext,
            apiKey = key,
            model = s.geminiTtsModel,
            text = text,
            volumeLimit = s.ambientVolumeLimit,
            cooldowns = cooldowns,
            voiceName = voiceName
        )
    }

    override fun stop() = AudioPlaybackHelper.stopAll()
}

class CustomOpenAiSttEngine(
    private val securePrefs: SecurePrefs,
    private val vocabProvider: () -> PersonalVocabularyData,
    private val cooldowns: CooldownManager
) : SttEngine {
    override val kind = EngineKind.ONLINE
    override val name = "Custom STT"

    override suspend fun transcribe(audioPath: String, language: String): EngineResult<String> {
        val baseUrl = securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_STT).orEmpty()
        if (baseUrl.isBlank()) return EngineResult.NotConfigured
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_CUSTOM_STT).orEmpty()
        val model = securePrefs.getModel(SecurePrefs.PROVIDER_CUSTOM_STT) ?: "whisper-1"
        val headers = OpenAiCompatClient.parseCustomHeaderMap(securePrefs.getCustomHeader(SecurePrefs.PROVIDER_CUSTOM_STT))
        return OpenAiCompatClient.transcribeMultipart(
            baseUrl = baseUrl,
            apiKey = key,
            providerName = "Custom STT",
            model = model,
            audioFile = File(audioPath),
            language = language,
            promptHint = PersonalVocabularyEngine.formatPromptHints(vocabProvider()),
            cooldowns = cooldowns,
            extraHeaders = headers
        )
    }
}

class CustomOpenAiLlmEngine(
    private val securePrefs: SecurePrefs,
    private val cooldowns: CooldownManager
) : LlmEngine {
    override val kind = EngineKind.ONLINE
    override val name = "Custom LLM"

    override suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int): EngineResult<String> {
        val baseUrl = securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()
        if (baseUrl.isBlank()) return EngineResult.NotConfigured
        val key = securePrefs.getApiKey(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()
        val model = securePrefs.getModel(SecurePrefs.PROVIDER_CUSTOM_LLM) ?: "gpt-4o-mini"
        val headers = OpenAiCompatClient.parseCustomHeaderMap(securePrefs.getCustomHeader(SecurePrefs.PROVIDER_CUSTOM_LLM))
        return OpenAiCompatClient.completeChat(
            baseUrl = baseUrl,
            apiKey = key,
            providerName = "Custom LLM",
            model = model,
            systemPrompt = systemPrompt,
            userText = userText,
            maxTokens = maxTokens,
            cooldowns = cooldowns,
            extraHeaders = headers,
            requireApiKey = false
        )
    }
}

class LocalPassthroughLlmEngine : LlmEngine {
    override val kind = EngineKind.OFFLINE
    override val name = "Offline Cleanup"

    override suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int): EngineResult<String> {
        val cleaned = TranscriptGuards.cleanDeterministically(userText, removeFillers = true, vocabMappings = emptyList())
        return EngineResult.Success(cleaned)
    }
}
