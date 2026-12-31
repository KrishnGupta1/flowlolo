package com.flowlolo.keyboard.flowlolo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

data class DynamicModelSnapshot(
    val groqStt: List<ModelOption> = AiCatalog.GROQ_STT_MODELS,
    val groqLlm: List<ModelOption> = AiCatalog.GROQ_LLM_MODELS,
    val openRouterLlm: List<ModelOption> = AiCatalog.OPENROUTER_LLM_MODELS,
    val openRouterAudio: List<ModelOption> = AiCatalog.OPENROUTER_AUDIO_MODELS,
    val geminiStt: List<ModelOption> = AiCatalog.GEMINI_STT_MODELS,
    val geminiLive: List<ModelOption> = AiCatalog.GEMINI_LIVE_MODELS,
    val geminiLlm: List<ModelOption> = AiCatalog.GEMINI_LLM_MODELS,
    val geminiTts: List<ModelOption> = AiCatalog.GEMINI_TTS_MODELS,
    val lastRefreshedMs: Long = 0L,
    val statusNote: String = "Dec 2026 Verified Catalog"
)

/**
 * Fetches live free & active models from Groq, OpenRouter (public, no key needed), and Gemini APIs
 * so users always get up-to-date dropdown choices categorized cleanly by role (Voice / Live / Text / TTS).
 */
object LiveModelRegistry {

    private val jsonParser = Json { ignoreUnknownKeys = true }
    private val _catalog = MutableStateFlow(DynamicModelSnapshot())
    val catalog: StateFlow<DynamicModelSnapshot> = _catalog.asStateFlow()

    suspend fun refreshAll(
        groqKey: String?,
        geminiKey: String?,
        openRouterKey: String?
    ): DynamicModelSnapshot = withContext(Dispatchers.IO) {
        val prev = _catalog.value
        var groqStt = prev.groqStt
        var groqLlm = prev.groqLlm
        var orLlm = prev.openRouterLlm
        var orAudio = prev.openRouterAudio
        var gemStt = prev.geminiStt
        var gemLive = prev.geminiLive
        var gemLlm = prev.geminiLlm
        var gemTts = prev.geminiTts
        val updatedSources = mutableListOf<String>()

        // 1. OpenRouter public model directory (works even without an API key!)
        runCatching {
            val reqBuilder = Request.Builder().url("https://openrouter.ai/api/v1/models").get()
            if (!openRouterKey.isNullOrBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $openRouterKey")
            }
            SharedHttpClients.apiClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val parsed = parseOpenRouterModelsJson(body)
                    if (parsed.first.isNotEmpty()) {
                        orLlm = mergeUnique(AiCatalog.OPENROUTER_LLM_MODELS, parsed.first)
                    }
                    if (parsed.second.isNotEmpty()) {
                        orAudio = mergeUnique(AiCatalog.OPENROUTER_AUDIO_MODELS, parsed.second)
                    }
                    updatedSources += "OpenRouter"
                }
            }
        }

        // 2. Groq live models (when Groq key is saved)
        if (!groqKey.isNullOrBlank()) {
            runCatching {
                val req = Request.Builder()
                    .url("https://api.groq.com/openai/v1/models")
                    .addHeader("Authorization", "Bearer $groqKey")
                    .get()
                    .build()
                SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val parsed = parseGroqModelsJson(resp.body?.string().orEmpty())
                        if (parsed.first.isNotEmpty()) groqStt = mergeUnique(AiCatalog.GROQ_STT_MODELS, parsed.first)
                        if (parsed.second.isNotEmpty()) groqLlm = mergeUnique(AiCatalog.GROQ_LLM_MODELS, parsed.second)
                        updatedSources += "Groq"
                    }
                }
            }
        }

        // 3. Google Gemini live models (when Gemini key is saved)
        if (!geminiKey.isNullOrBlank()) {
            runCatching {
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models")
                    .header("x-goog-api-key", geminiKey)
                    .get()
                    .build()
                SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val parsed = parseGeminiModelsJson(resp.body?.string().orEmpty())
                        if (parsed.stt.isNotEmpty()) gemStt = mergeUnique(AiCatalog.GEMINI_STT_MODELS, parsed.stt)
                        if (parsed.live.isNotEmpty()) gemLive = mergeUnique(AiCatalog.GEMINI_LIVE_MODELS, parsed.live)
                        if (parsed.llm.isNotEmpty()) gemLlm = mergeUnique(AiCatalog.GEMINI_LLM_MODELS, parsed.llm)
                        if (parsed.tts.isNotEmpty()) gemTts = mergeUnique(AiCatalog.GEMINI_TTS_MODELS, parsed.tts)
                        updatedSources += "Gemini"
                    }
                }
            }
        }

        val note = if (updatedSources.isEmpty()) {
            "Offline/Verified Dec 2026 catalog active"
        } else {
            "Updated live from ${updatedSources.joinToString(" + ")}"
        }
        val next = DynamicModelSnapshot(
            groqStt = groqStt,
            groqLlm = groqLlm,
            openRouterLlm = orLlm,
            openRouterAudio = orAudio,
            geminiStt = gemStt,
            geminiLive = gemLive,
            geminiLlm = gemLlm,
            geminiTts = gemTts,
            lastRefreshedMs = System.currentTimeMillis(),
            statusNote = note
        )
        _catalog.value = next
        next
    }

    /** Returns Pair(llmModels, audioCapableModels). */
    fun parseOpenRouterModelsJson(rawJson: String): Pair<List<ModelOption>, List<ModelOption>> {
        if (rawJson.isBlank()) return emptyList<ModelOption>() to emptyList()
        val data = runCatching {
            jsonParser.parseToJsonElement(rawJson).jsonObject["data"]?.jsonArray
        }.getOrNull() ?: return emptyList<ModelOption>() to emptyList()

        val llms = mutableListOf<ModelOption>()
        val audios = mutableListOf<ModelOption>()

        for (el in data) {
            val obj = el.jsonObject
            val id = obj["id"]?.jsonPrimitive?.content.orEmpty()
            if (id.isBlank()) continue
            val isFree = id == "openrouter/free" || id.endsWith(":free")
            if (!isFree) continue

            val name = obj["name"]?.jsonPrimitive?.content?.take(42) ?: id
            val inputModalities = runCatching {
                obj["architecture"]?.jsonObject?.get("input_modalities")?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.content }
            }.getOrNull().orEmpty()
            val hasAudio = inputModalities.any { it.equals("audio", ignoreCase = true) } ||
                id.contains("omni", ignoreCase = true)

            if (hasAudio) {
                audios += ModelOption(id, name, "LIVE FREE · AUDIO", "Audio-capable free OpenRouter model.")
            } else {
                llms += ModelOption(id, name, "LIVE FREE", "Live zero-cost text model from OpenRouter.")
            }
        }
        return llms.take(25) to audios.take(12)
    }

    /** Returns Pair(sttModels, llmModels). */
    fun parseGroqModelsJson(rawJson: String): Pair<List<ModelOption>, List<ModelOption>> {
        if (rawJson.isBlank()) return emptyList<ModelOption>() to emptyList()
        val data = runCatching {
            jsonParser.parseToJsonElement(rawJson).jsonObject["data"]?.jsonArray
        }.getOrNull() ?: return emptyList<ModelOption>() to emptyList()

        val stts = mutableListOf<ModelOption>()
        val llms = mutableListOf<ModelOption>()

        for (el in data) {
            val obj = el.jsonObject
            val id = obj["id"]?.jsonPrimitive?.content.orEmpty()
            val active = obj["active"]?.jsonPrimitive?.content != "false"
            if (id.isBlank() || !active) continue
            val lower = id.lowercase()
            when {
                lower.contains("whisper") ->
                    stts += ModelOption(id, id, "LIVE · STT", "Active Groq Whisper speech model.")
                lower.contains("orpheus") || lower.contains("tts") || lower.contains("guard") -> Unit
                // Omit retired llama-3 free-tier broken defaults unless explicitly present & needed
                lower == "llama-3.1-8b-instant" || lower == "llama-3.3-70b-versatile" -> Unit
                else ->
                    llms += ModelOption(id, friendlyLabel(id), "LIVE GROQ", "Active Groq text model.")
            }
        }
        return stts to llms.take(20)
    }

    data class GeminiParsedGroups(
        val stt: List<ModelOption> = emptyList(),
        val live: List<ModelOption> = emptyList(),
        val llm: List<ModelOption> = emptyList(),
        val tts: List<ModelOption> = emptyList()
    )

    fun parseGeminiModelsJson(rawJson: String): GeminiParsedGroups {
        if (rawJson.isBlank()) return GeminiParsedGroups()
        val models = runCatching {
            jsonParser.parseToJsonElement(rawJson).jsonObject["models"]?.jsonArray
        }.getOrNull() ?: return GeminiParsedGroups()

        val stts = mutableListOf<ModelOption>()
        val lives = mutableListOf<ModelOption>()
        val llms = mutableListOf<ModelOption>()
        val ttss = mutableListOf<ModelOption>()

        for (el in models) {
            val obj = el.jsonObject
            val rawName = obj["name"]?.jsonPrimitive?.content.orEmpty()
            val id = rawName.removePrefix("models/")
            if (id.isBlank()) continue
            val lower = id.lowercase()
            // Skip retired/ancient generations
            if (lower.contains("1.0") || lower.contains("1.5") || lower.contains("2.0") || lower.contains("2.5") ||
                lower.contains("embedding") || lower.contains("imagen") || lower.contains("veo")
            ) continue

            val label = obj["displayName"]?.jsonPrimitive?.content?.take(42) ?: friendlyLabel(id)
            val methods = runCatching {
                obj["supportedGenerationMethods"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }
            }.getOrNull().orEmpty()

            when {
                lower.contains("tts") ->
                    ttss += ModelOption(id, label, "LIVE TTS", "Live Gemini voice synthesis model.")
                lower.contains("live") || methods.any { it.contains("bidi", ignoreCase = true) } ->
                    lives += ModelOption(id, label, "LIVE WS", "Realtime WebSocket streaming Gemini model.")
                lower.contains("transcribe") ->
                    stts += ModelOption(id, label, "LIVE STT", "Dedicated Gemini speech transcription model.")
                methods.contains("generateContent") && (lower.contains("gemini") || lower.contains("gemma")) -> {
                    llms += ModelOption(id, label, "LIVE GEMINI", "Active Gemini multimodal & text model.")
                    stts += ModelOption(id, label, "MULTIMODAL STT", "Also supports REST audio transcription.")
                }
            }
        }
        return GeminiParsedGroups(
            stt = stts.take(15),
            live = lives.take(12),
            llm = llms.take(20),
            tts = ttss.take(10)
        )
    }

    private fun mergeUnique(curated: List<ModelOption>, live: List<ModelOption>): List<ModelOption> {
        val seen = LinkedHashMap<String, ModelOption>(curated.size + live.size)
        for (c in curated) seen[c.id] = c
        for (l in live) {
            if (!seen.containsKey(l.id)) seen[l.id] = l
        }
        return seen.values.toList()
    }

    private fun friendlyLabel(id: String): String {
        return id.substringAfter('/')
            .split('-', '_')
            .joinToString(" ") { part ->
                part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
            .take(42)
    }
}
