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
    var fallbackTts: TtsEngine? = null,
    var fallbackLlm: LlmEngine? = null
) {
    fun canUseOnline(): Boolean = !offlineOnly

    suspend fun transcribe(audioPath: String, language: String): EngineResult<String> {
        val backup = fallbackStt
        val primary = stt ?: return if (autoFallback && backup != null) {
            backup.transcribe(audioPath, language)
        } else EngineResult.NotConfigured

        if (primary.kind == EngineKind.ONLINE && offlineOnly) {
            return if (backup != null && backup.kind == EngineKind.OFFLINE && autoFallback) {
                backup.transcribe(audioPath, language)
            } else EngineResult.OfflineOnly
        }
        val res = primary.transcribe(audioPath, language)
        if (res is EngineResult.Failure && autoFallback && backup != null && backup !== primary) {
            val backupRes = backup.transcribe(audioPath, language)
            if (backupRes is EngineResult.Success) return backupRes
        }
        return res
    }

    suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int = 512): EngineResult<String> =
        executeLlmWithFallback { engine -> engine.complete(systemPrompt, userText, maxTokens) }

    suspend fun fixGrammar(text: String, style: FlowLoLoConfig.VoiceStyle): EngineResult<String> =
        executeLlmWithFallback { engine -> engine.fixGrammar(text, style) }

    suspend fun translate(text: String, targetLanguage: String): EngineResult<String> =
        executeLlmWithFallback { engine -> engine.translate(text, targetLanguage) }

    private suspend fun executeLlmWithFallback(
        call: suspend (LlmEngine) -> EngineResult<String>
    ): EngineResult<String> {
        val backup = fallbackLlm
        val primary = llm ?: return when {
            backup != null && backup.kind == EngineKind.ONLINE && !offlineOnly -> call(backup)
            backup != null && backup.kind == EngineKind.OFFLINE && autoFallback -> call(backup)
            else -> EngineResult.NotConfigured
        }
        if (primary.kind == EngineKind.ONLINE && offlineOnly) {
            return if (backup != null && backup.kind == EngineKind.OFFLINE && autoFallback) {
                call(backup)
            } else EngineResult.OfflineOnly
        }
        val res = call(primary)
        if ((res is EngineResult.Failure || res is EngineResult.NotConfigured) &&
            backup != null && backup !== primary
        ) {
            val canTryBackup = (backup.kind == EngineKind.ONLINE && !offlineOnly) ||
                (backup.kind == EngineKind.OFFLINE && autoFallback)
            if (canTryBackup) {
                val backupRes = call(backup)
                if (backupRes is EngineResult.Success) return backupRes
                if (res is EngineResult.NotConfigured && backupRes is EngineResult.Failure) return backupRes
            }
        }
        return res
    }

    suspend fun speak(text: String, language: String): EngineResult<Unit> {
        val backup = fallbackTts
        val primary = tts ?: return EngineResult.NotConfigured
        if (primary.kind == EngineKind.ONLINE && offlineOnly) {
            return if (backup != null && backup.kind == EngineKind.OFFLINE && autoFallback) {
                backup.speak(text, language)
            } else EngineResult.OfflineOnly
        }
        val res = primary.speak(text, language)
        if (res is EngineResult.Failure && autoFallback && backup != null && backup !== primary) {
            val backupRes = backup.speak(text, language)
            if (backupRes is EngineResult.Success) return backupRes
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
        val slotId = securePrefs.getActiveVoiceCustomSlot()
        val slotUrl = securePrefs.getEndpointForSlot(slotId)
        val useLegacyMirror = slotUrl.isNullOrBlank()
        val baseUrl = (if (useLegacyMirror) securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_STT) else slotUrl).orEmpty()
        if (baseUrl.isBlank()) return EngineResult.NotConfigured

        val key = (if (useLegacyMirror) securePrefs.getApiKey(SecurePrefs.PROVIDER_CUSTOM_STT) else securePrefs.getApiKeyForSlot(slotId)).orEmpty()
        val builtin = AiCatalog.findCustomPresetById(slotId)
        val explicitSttModel = if (useLegacyMirror) null else securePrefs.getSttModelForSlot(slotId)
        val rawModel = if (useLegacyMirror) securePrefs.getModel(SecurePrefs.PROVIDER_CUSTOM_STT) else securePrefs.getModelForSlot(slotId)
        val model = explicitSttModel
            ?: rawModel?.takeIf {
                val lower = it.lowercase()
                lower.contains("whisper") || lower.contains("saarika") || lower.contains("stt") || lower.contains("audio") || lower.contains("omni")
            }
            ?: builtin?.sttModel?.takeIf { it.isNotBlank() && !useLegacyMirror }
            ?: rawModel
            ?: "whisper-1"
        val headerLine = if (useLegacyMirror) securePrefs.getCustomHeader(SecurePrefs.PROVIDER_CUSTOM_STT) else securePrefs.getCustomHeaderForSlot(slotId)
        val label = (if (useLegacyMirror) securePrefs.getProviderName(SecurePrefs.PROVIDER_CUSTOM_STT) else securePrefs.getProviderNameForSlot(slotId))
            ?: builtin?.name
            ?: "Custom STT"
        val headers = OpenAiCompatClient.parseCustomHeaderMap(headerLine)
        return OpenAiCompatClient.transcribeMultipart(
            baseUrl = baseUrl,
            apiKey = key,
            providerName = label,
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
        val slotId = securePrefs.getActiveTextCustomSlot()
        val slotUrl = securePrefs.getEndpointForSlot(slotId)
        val useLegacyMirror = slotUrl.isNullOrBlank()
        val baseUrl = (if (useLegacyMirror) securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM) else slotUrl).orEmpty()
        if (baseUrl.isBlank()) return EngineResult.NotConfigured

        val key = (if (useLegacyMirror) securePrefs.getApiKey(SecurePrefs.PROVIDER_CUSTOM_LLM) else securePrefs.getApiKeyForSlot(slotId)).orEmpty()
        val builtin = AiCatalog.findCustomPresetById(slotId)
        val model = (if (useLegacyMirror) securePrefs.getModel(SecurePrefs.PROVIDER_CUSTOM_LLM) else securePrefs.getModelForSlot(slotId))
            ?: builtin?.model?.takeIf { !useLegacyMirror }
            ?: "gpt-4o-mini"
        val headerLine = if (useLegacyMirror) securePrefs.getCustomHeader(SecurePrefs.PROVIDER_CUSTOM_LLM) else securePrefs.getCustomHeaderForSlot(slotId)
        val label = (if (useLegacyMirror) securePrefs.getProviderName(SecurePrefs.PROVIDER_CUSTOM_LLM) else securePrefs.getProviderNameForSlot(slotId))
            ?: builtin?.name
            ?: "Custom LLM"
        val headers = OpenAiCompatClient.parseCustomHeaderMap(headerLine)
        return OpenAiCompatClient.completeChat(
            baseUrl = baseUrl,
            apiKey = key,
            providerName = label,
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

/**
 * Tries a prioritized chain of fallback LLM engines cleanly before surfacing the final error.
 */
class FallbackLlmChainEngine(
    private val candidates: List<LlmEngine>
) : LlmEngine {
    override val kind: EngineKind
        get() = if (candidates.any { it.kind == EngineKind.ONLINE }) EngineKind.ONLINE else EngineKind.OFFLINE
    override val name: String
        get() = candidates.firstOrNull()?.name ?: "Fallback LLM"

    override suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int): EngineResult<String> =
        runChain { it.complete(systemPrompt, userText, maxTokens) }

    override suspend fun fixGrammar(text: String, style: FlowLoLoConfig.VoiceStyle): EngineResult<String> =
        runChain { it.fixGrammar(text, style) }

    override suspend fun translate(text: String, targetLanguage: String): EngineResult<String> =
        runChain { it.translate(text, targetLanguage) }

    private suspend fun runChain(call: suspend (LlmEngine) -> EngineResult<String>): EngineResult<String> {
        var firstFailure: EngineResult.Failure? = null
        var sawOfflineOnly = false
        for (engine in candidates) {
            when (val res = call(engine)) {
                is EngineResult.Success -> return res
                is EngineResult.Failure -> if (firstFailure == null) firstFailure = res
                EngineResult.OfflineOnly -> sawOfflineOnly = true
                EngineResult.NotConfigured -> Unit
            }
        }
        return firstFailure ?: if (sawOfflineOnly) EngineResult.OfflineOnly else EngineResult.NotConfigured
    }
}

/**
 * Stateless role-isolated multi-provider resolver for wiring Voice Input, Text AI, TTS, and
 * cross-provider LLM failover in FlowLoLoEngineRuntime without cross-slot collisions.
 */
object MultiProviderResolver {

    fun isCustomSlotReady(
        securePrefs: SecurePrefs,
        slotId: String,
        forVoice: Boolean
    ): Boolean {
        val slotUrl = securePrefs.getEndpointForSlot(slotId)
        val mirrorKey = if (forVoice) SecurePrefs.PROVIDER_CUSTOM_STT else SecurePrefs.PROVIDER_CUSTOM_LLM
        val effectiveUrl = slotUrl ?: securePrefs.getEndpoint(mirrorKey)
        if (effectiveUrl.isNullOrBlank()) return false
        val isLocal = slotId == SecurePrefs.SLOT_CUSTOM_OLLAMA ||
            effectiveUrl.contains("127.0.0.1") ||
            effectiveUrl.contains("localhost") ||
            effectiveUrl.contains("10.0.2.2")
        if (isLocal && !forVoice) return true
        val effectiveKey = if (!slotUrl.isNullOrBlank()) {
            securePrefs.getApiKeyForSlot(slotId)
        } else {
            securePrefs.getApiKey(mirrorKey)
        }
        return !effectiveKey.isNullOrBlank() || (isLocal && !forVoice)
    }

    fun resolveVoiceProvider(
        context: Context,
        settings: FlowLoLoSettings,
        securePrefs: SecurePrefs,
        hasSystemSpeech: Boolean = false
    ): FlowLoLoConfig.SpeechProvider {
        val hasGroq = securePrefs.hasApiKey(SecurePrefs.PROVIDER_GROQ)
        val hasGemini = securePrefs.hasApiKey(SecurePrefs.PROVIDER_GEMINI)
        val hasOpenRouter = securePrefs.hasApiKey(SecurePrefs.PROVIDER_OPENROUTER)
        val voiceSlot = securePrefs.getActiveVoiceCustomSlot()
        val hasCustomStt = isCustomSlotReady(securePrefs, voiceSlot, forVoice = true)
        val hasOfflineStt = ModelCatalog.isInstalled(context, settings.offlineWhisperId) ||
            ModelCatalog.STT_MODELS.any { ModelCatalog.isInstalled(context, it.id) }

        val chosenReady = when (settings.speechProvider) {
            FlowLoLoConfig.SpeechProvider.GROQ -> !settings.offlineOnly && hasGroq
            FlowLoLoConfig.SpeechProvider.GEMINI_LIVE,
            FlowLoLoConfig.SpeechProvider.GEMINI_REST -> !settings.offlineOnly && hasGemini
            FlowLoLoConfig.SpeechProvider.OPENROUTER_OMNI -> !settings.offlineOnly && hasOpenRouter
            FlowLoLoConfig.SpeechProvider.CUSTOM_OPENAI -> !settings.offlineOnly && hasCustomStt
            FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER -> hasOfflineStt
            FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM -> hasSystemSpeech
        }
        if (chosenReady) return settings.speechProvider

        if (!settings.offlineOnly) {
            if (hasGroq) return FlowLoLoConfig.SpeechProvider.GROQ
            if (hasGemini) return FlowLoLoConfig.SpeechProvider.GEMINI_LIVE
            if (hasOpenRouter) return FlowLoLoConfig.SpeechProvider.OPENROUTER_OMNI
            if (hasCustomStt) return FlowLoLoConfig.SpeechProvider.CUSTOM_OPENAI
        }
        if (hasOfflineStt) return FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER
        if (hasSystemSpeech) return FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM
        return if (settings.offlineOnly && settings.speechProvider.isOnline) {
            FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER
        } else {
            settings.speechProvider
        }
    }

    fun resolveTextProvider(
        settings: FlowLoLoSettings,
        securePrefs: SecurePrefs
    ): FlowLoLoConfig.LlmProvider {
        if (settings.offlineOnly) return FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH
        val hasGroq = securePrefs.hasApiKey(SecurePrefs.PROVIDER_GROQ)
        val hasGemini = securePrefs.hasApiKey(SecurePrefs.PROVIDER_GEMINI)
        val hasOpenRouter = securePrefs.hasApiKey(SecurePrefs.PROVIDER_OPENROUTER)
        val textSlot = securePrefs.getActiveTextCustomSlot()
        val hasCustomLlm = isCustomSlotReady(securePrefs, textSlot, forVoice = false)

        val chosenReady = when (settings.llmProvider) {
            FlowLoLoConfig.LlmProvider.GROQ -> hasGroq
            FlowLoLoConfig.LlmProvider.GEMINI -> hasGemini
            FlowLoLoConfig.LlmProvider.OPENROUTER -> hasOpenRouter
            FlowLoLoConfig.LlmProvider.CUSTOM_OPENAI -> hasCustomLlm
            FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH -> true
        }
        if (chosenReady) return settings.llmProvider
        if (hasGroq) return FlowLoLoConfig.LlmProvider.GROQ
        if (hasOpenRouter) return FlowLoLoConfig.LlmProvider.OPENROUTER
        if (hasGemini) return FlowLoLoConfig.LlmProvider.GEMINI
        if (hasCustomLlm) return FlowLoLoConfig.LlmProvider.CUSTOM_OPENAI
        return FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH
    }

    fun resolveTtsProvider(
        context: Context,
        settings: FlowLoLoSettings,
        securePrefs: SecurePrefs
    ): FlowLoLoConfig.TtsProvider {
        if (settings.ttsProvider == FlowLoLoConfig.TtsProvider.MUTE) return FlowLoLoConfig.TtsProvider.MUTE
        val hasOfflineTts = ModelCatalog.TTS_MODELS.any { ModelCatalog.isInstalled(context, it.id) }
        if (settings.offlineOnly) {
            return if (hasOfflineTts) FlowLoLoConfig.TtsProvider.OFFLINE_PIPER else FlowLoLoConfig.TtsProvider.ANDROID_SYSTEM
        }
        val hasGroq = securePrefs.hasApiKey(SecurePrefs.PROVIDER_GROQ)
        val hasGemini = securePrefs.hasApiKey(SecurePrefs.PROVIDER_GEMINI)
        val hasOpenRouter = securePrefs.hasApiKey(SecurePrefs.PROVIDER_OPENROUTER)
        val chosenReady = when (settings.ttsProvider) {
            FlowLoLoConfig.TtsProvider.GROQ_ORPHEUS -> hasGroq
            FlowLoLoConfig.TtsProvider.GEMINI_TTS -> hasGemini
            FlowLoLoConfig.TtsProvider.OPENROUTER_TTS -> hasOpenRouter
            FlowLoLoConfig.TtsProvider.OFFLINE_PIPER -> hasOfflineTts
            FlowLoLoConfig.TtsProvider.ANDROID_SYSTEM -> true
            FlowLoLoConfig.TtsProvider.MUTE -> true
        }
        if (chosenReady) return settings.ttsProvider
        if (hasOfflineTts) return FlowLoLoConfig.TtsProvider.OFFLINE_PIPER
        return FlowLoLoConfig.TtsProvider.ANDROID_SYSTEM
    }

    fun buildFallbackLlm(
        settings: FlowLoLoSettings,
        primaryProvider: FlowLoLoConfig.LlmProvider,
        securePrefs: SecurePrefs,
        groqLlm: LlmEngine,
        openRouterLlm: LlmEngine,
        geminiLlm: LlmEngine,
        customLlm: LlmEngine,
        localLlm: LlmEngine? = null
    ): LlmEngine? {
        val candidates = mutableListOf<LlmEngine>()
        if (!settings.offlineOnly) {
            val order = listOf(
                FlowLoLoConfig.LlmProvider.GROQ,
                FlowLoLoConfig.LlmProvider.OPENROUTER,
                FlowLoLoConfig.LlmProvider.GEMINI,
                FlowLoLoConfig.LlmProvider.CUSTOM_OPENAI
            )
            val textSlot = securePrefs.getActiveTextCustomSlot()
            for (provider in order) {
                if (provider == primaryProvider) continue
                when (provider) {
                    FlowLoLoConfig.LlmProvider.GROQ ->
                        if (securePrefs.hasApiKey(SecurePrefs.PROVIDER_GROQ)) candidates += groqLlm
                    FlowLoLoConfig.LlmProvider.OPENROUTER ->
                        if (securePrefs.hasApiKey(SecurePrefs.PROVIDER_OPENROUTER)) candidates += openRouterLlm
                    FlowLoLoConfig.LlmProvider.GEMINI ->
                        if (securePrefs.hasApiKey(SecurePrefs.PROVIDER_GEMINI)) candidates += geminiLlm
                    FlowLoLoConfig.LlmProvider.CUSTOM_OPENAI ->
                        if (isCustomSlotReady(securePrefs, textSlot, forVoice = false)) candidates += customLlm
                    FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH -> Unit
                }
            }
        }
        if (settings.autoFallbackToOffline && localLlm != null && primaryProvider != FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH) {
            candidates += localLlm
        }
        return when {
            candidates.isEmpty() -> null
            candidates.size == 1 -> candidates.first()
            else -> FallbackLlmChainEngine(candidates)
        }
    }

    fun buildFallbackLlm(
        settings: FlowLoLoSettings,
        primaryProvider: FlowLoLoConfig.LlmProvider,
        securePrefs: SecurePrefs,
        cooldowns: CooldownManager,
        includeLocalFallback: Boolean = settings.autoFallbackToOffline
    ): LlmEngine? = buildFallbackLlm(
        settings = settings,
        primaryProvider = primaryProvider,
        securePrefs = securePrefs,
        groqLlm = GroqLlmEngine(securePrefs, { settings }, cooldowns),
        openRouterLlm = OpenRouterLlmEngine(securePrefs, { settings }, cooldowns),
        geminiLlm = GeminiLlmEngine(securePrefs, { settings }, cooldowns),
        customLlm = CustomOpenAiLlmEngine(securePrefs, cooldowns),
        localLlm = if (includeLocalFallback) LocalPassthroughLlmEngine() else null
    )
}
