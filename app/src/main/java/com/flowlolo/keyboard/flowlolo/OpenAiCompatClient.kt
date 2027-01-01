package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

/**
 * Production HTTP client shared by Groq, OpenRouter, and Custom OpenAI-compatible endpoints.
 * Zero logging of API keys, prompts, or transcripts.
 */
object OpenAiCompatClient {

    private val jsonParser = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val wavMediaType = "audio/wav".toMediaType()

    suspend fun transcribeMultipart(
        baseUrl: String,
        apiKey: String,
        providerName: String,
        model: String,
        audioFile: File,
        language: String,
        promptHint: String,
        cooldowns: CooldownManager,
        extraHeaders: Map<String, String> = emptyMap()
    ): EngineResult<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext EngineResult.NotConfigured
        if (!AudioCaptureController.isValidPcm16MonoWav(audioFile)) {
            return@withContext EngineResult.Failure("Audio recording invalid or empty — please record again.")
        }
        if (cooldowns.isCoolingDown(providerName, model)) {
            val sec = cooldowns.remainingSeconds(providerName, model)
            return@withContext EngineResult.Failure("$providerName paused for ${sec}s after rate limit", 429)
        }

        val url = baseUrl.trimEnd('/') + "/audio/transcriptions"
        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", audioFile.name, audioFile.asRequestBody(wavMediaType))
            .addFormDataPart("model", model)
            .addFormDataPart("response_format", "verbose_json")

        if (language.isNotBlank() && language != "auto") {
            val iso = language.substringBefore("-").lowercase()
            bodyBuilder.addFormDataPart("language", iso)
        }
        if (promptHint.isNotBlank()) {
            bodyBuilder.addFormDataPart("prompt", promptHint.take(400))
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .post(bodyBuilder.build())
        extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }

        return@withContext runCatching {
            SharedHttpClients.apiClient.newCall(reqBuilder.build()).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    handleHttpFailure(providerName, model, resp.code, resp.header("Retry-After"), rawBody, cooldowns)
                } else {
                    cooldowns.markSuccess(providerName, model)
                    val parsedText = extractVerboseWhisperText(rawBody)
                    if (TranscriptGuards.isLikelyWhisperHallucination(parsedText)) {
                        EngineResult.Failure("No clear speech detected.")
                    } else {
                        EngineResult.Success(parsedText)
                    }
                }
            }
        }.getOrElse { err ->
            EngineResult.Failure("$providerName network error: ${err.message ?: "connection failed"}")
        }
    }

    /**
     * Transcribes WAV via OpenRouter Multimodal `input_audio` chat completions
     * (used cleanly with `nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free` and `:free` models).
     */
    suspend fun transcribeOpenRouterAudio(
        apiKey: String,
        model: String,
        audioFile: File,
        languageHint: String,
        promptHint: String,
        cooldowns: CooldownManager
    ): EngineResult<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext EngineResult.NotConfigured
        if (!AudioCaptureController.isValidPcm16MonoWav(audioFile)) {
            return@withContext EngineResult.Failure("Audio recording invalid or empty — please record again.")
        }
        if (cooldowns.isCoolingDown("openrouter_stt", model)) {
            val sec = cooldowns.remainingSeconds("openrouter_stt", model)
            return@withContext EngineResult.Failure("OpenRouter audio cooling down (${sec}s)", 429)
        }

        val b64 = Base64.encodeToString(audioFile.readBytes(), Base64.NO_WRAP)
        val langNote = if (languageHint == "auto" || languageHint.isBlank()) {
            "Transcribe verbatim (supports Hindi, Hinglish, and English)."
        } else {
            "Transcribe verbatim in language '$languageHint'."
        }
        val payload = buildJsonObject {
            put("model", JsonPrimitive(model))
            put("temperature", JsonPrimitive(0.0))
            put("max_tokens", JsonPrimitive(512))
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", JsonPrimitive("user"))
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", JsonPrimitive("text"))
                            put("text", JsonPrimitive("$langNote $promptHint Output ONLY the spoken transcript text."))
                        })
                        add(buildJsonObject {
                            put("type", JsonPrimitive("input_audio"))
                            put("input_audio", buildJsonObject {
                                put("data", JsonPrimitive(b64))
                                put("format", JsonPrimitive("wav"))
                            })
                        })
                    })
                })
            })
        }.toString()

        val req = Request.Builder()
            .url("https://openrouter.ai/api/v1/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("HTTP-Referer", FlowLoLoConfig.APP_REFERER_URL)
            .header("X-Title", "FlowLoLo")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        return@withContext runCatching {
            SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    handleHttpFailure("OpenRouter", model, resp.code, resp.header("Retry-After"), body, cooldowns)
                } else {
                    cooldowns.markSuccess("openrouter_stt", model)
                    val text = TranscriptGuards.stripReasoningBlocks(extractChatText(body)).trim()
                    if (TranscriptGuards.isLikelyWhisperHallucination(text)) {
                        EngineResult.Failure("No clear speech detected.")
                    } else {
                        EngineResult.Success(text)
                    }
                }
            }
        }.getOrElse { err ->
            EngineResult.Failure("OpenRouter network error: ${err.message ?: "connection failed"}")
        }
    }

    suspend fun completeChat(
        baseUrl: String,
        apiKey: String,
        providerName: String,
        model: String,
        systemPrompt: String,
        userText: String,
        maxTokens: Int,
        cooldowns: CooldownManager,
        extraHeaders: Map<String, String> = emptyMap(),
        requireApiKey: Boolean = true
    ): EngineResult<String> = withContext(Dispatchers.IO) {
        if (requireApiKey && apiKey.isBlank()) return@withContext EngineResult.NotConfigured
        if (cooldowns.isCoolingDown(providerName, model)) {
            val sec = cooldowns.remainingSeconds(providerName, model)
            return@withContext EngineResult.Failure("$providerName paused (${sec}s) due to rate limit", 429)
        }

        val url = baseUrl.trimEnd('/') + "/chat/completions"
        val skipSystemRole = cooldowns.isUnsupportedFeature(providerName, model, "system_role")
        val skipTemperature = cooldowns.isUnsupportedFeature(providerName, model, "temperature")

        suspend fun executeAttempt(mergeSystem: Boolean, omitTemp: Boolean): EngineResult<String> {
            val payload = buildJsonObject {
                put("model", JsonPrimitive(model))
                put("max_tokens", JsonPrimitive(maxTokens))
                if (!omitTemp) put("temperature", JsonPrimitive(0.2))
                put("messages", buildJsonArray {
                    if (!mergeSystem && systemPrompt.isNotBlank()) {
                        add(buildJsonObject {
                            put("role", JsonPrimitive("system"))
                            put("content", JsonPrimitive(systemPrompt))
                        })
                        add(buildJsonObject {
                            put("role", JsonPrimitive("user"))
                            put("content", JsonPrimitive(userText))
                        })
                    } else {
                        val combined = if (systemPrompt.isNotBlank()) "$systemPrompt\n\n$userText" else userText
                        add(buildJsonObject {
                            put("role", JsonPrimitive("user"))
                            put("content", JsonPrimitive(combined))
                        })
                    }
                })
            }.toString()

            val req = Request.Builder()
                .url(url)
                .apply {
                    if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey")
                    extraHeaders.forEach { (k, v) -> header(k, v) }
                }
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            return SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    handleHttpFailure(providerName, model, resp.code, resp.header("Retry-After"), raw, cooldowns)
                } else {
                    cooldowns.markSuccess(providerName, model)
                    val out = TranscriptGuards.stripReasoningBlocks(extractChatText(raw)).trim()
                    if (out.isBlank()) EngineResult.Failure("$providerName returned empty output")
                    else EngineResult.Success(out)
                }
            }
        }

        return@withContext runCatching {
            val first = executeAttempt(mergeSystem = skipSystemRole, omitTemp = skipTemperature)
            if (first is EngineResult.Failure && first.code == 400 && (!skipSystemRole || !skipTemperature)) {
                val msg = first.message.lowercase()
                if (msg.contains("system") || msg.contains("developer")) {
                    cooldowns.markUnsupportedFeature(providerName, model, "system_role")
                }
                if (msg.contains("temperature")) {
                    cooldowns.markUnsupportedFeature(providerName, model, "temperature")
                }
                executeAttempt(mergeSystem = true, omitTemp = true)
            } else {
                first
            }
        }.getOrElse { err ->
            EngineResult.Failure("$providerName connection failed: ${err.message ?: "offline"}")
        }
    }

    suspend fun synthesizeSpeech(
        context: Context,
        baseUrl: String,
        apiKey: String,
        providerName: String,
        model: String,
        voice: String,
        responseFormat: String,
        text: String,
        volumeLimit: Float,
        cooldowns: CooldownManager,
        extraHeaders: Map<String, String> = emptyMap()
    ): EngineResult<Unit> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext EngineResult.NotConfigured
        if (cooldowns.isCoolingDown(providerName, model)) {
            return@withContext EngineResult.Failure("$providerName TTS rate-limited", 429)
        }
        val url = baseUrl.trimEnd('/') + "/audio/speech"
        val body = buildJsonObject {
            put("model", JsonPrimitive(model))
            put("voice", JsonPrimitive(voice))
            put("input", JsonPrimitive(text.take(1800)))
            put("response_format", JsonPrimitive(responseFormat))
        }.toString()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .apply { extraHeaders.forEach { (k, v) -> header(k, v) } }
            .post(body.toRequestBody(jsonMediaType))
            .build()

        return@withContext runCatching {
            SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errText = resp.body?.string().orEmpty()
                    handleHttpFailure(providerName, model, resp.code, resp.header("Retry-After"), errText, cooldowns)
                } else {
                    val bytes = resp.body?.bytes() ?: return@use EngineResult.Failure("Empty audio response")
                    cooldowns.markSuccess(providerName, model)
                    AudioPlaybackHelper.playEncodedAudioBytes(context, bytes, volumeLimit)
                    EngineResult.Success(Unit)
                }
            }
        }.getOrElse { err ->
            EngineResult.Failure("$providerName TTS error: ${err.message ?: "network error"}")
        }
    }

    suspend fun testEndpoint(
        baseUrl: String,
        apiKey: String,
        model: String,
        extraHeaders: Map<String, String> = emptyMap(),
        requireApiKey: Boolean = true
    ): EngineResult<Long> = withContext(Dispatchers.IO) {
        if (requireApiKey && apiKey.isBlank()) return@withContext EngineResult.NotConfigured
        val start = System.currentTimeMillis()
        val url = baseUrl.trimEnd('/') + "/chat/completions"
        val payload = buildJsonObject {
            put("model", JsonPrimitive(model))
            put("max_tokens", JsonPrimitive(12))
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", JsonPrimitive("user"))
                    put("content", JsonPrimitive("Reply with OK"))
                })
            })
        }.toString()
        val req = Request.Builder()
            .url(url)
            .apply {
                if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey")
                extraHeaders.forEach { (k, v) -> header(k, v) }
            }
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        return@withContext runCatching {
            SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) EngineResult.Success(System.currentTimeMillis() - start)
                else EngineResult.Failure(extractApiErrorMessage(resp.code, raw), resp.code)
            }
        }.getOrElse { err ->
            EngineResult.Failure(err.message ?: "Connection failed")
        }
    }

    internal fun extractVerboseWhisperText(rawJson: String): String {
        val obj = runCatching { jsonParser.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return ""
        val segments = obj["segments"] as? JsonArray
        if (segments != null && segments.isNotEmpty()) {
            val kept = segments.mapNotNull { segEl ->
                val seg = segEl.jsonObject
                val noSpeech = seg["no_speech_prob"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val logProb = seg["avg_logprob"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val txt = seg["text"]?.jsonPrimitive?.content.orEmpty().trim()
                if (txt.isBlank()) null
                else if (noSpeech >= 0.72 && logProb <= -1.0) null
                else txt
            }
            if (kept.isNotEmpty()) return kept.joinToString(" ").trim()
        }
        return obj["text"]?.jsonPrimitive?.content.orEmpty().trim()
    }

    internal fun extractChatText(rawJson: String): String {
        val root = runCatching { jsonParser.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return ""
        val choices = root["choices"] as? JsonArray ?: return ""
        val first = choices.firstOrNull() as? JsonObject ?: return ""
        val msg = first["message"] as? JsonObject ?: return ""
        return msg["content"]?.jsonPrimitive?.content.orEmpty()
    }

    internal fun extractApiErrorMessage(code: Int, rawJson: String): String {
        val parsed = runCatching {
            jsonParser.parseToJsonElement(rawJson).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull()
        return when (code) {
            401, 403 -> parsed ?: "Invalid or unauthorized API key (HTTP $code)."
            429 -> parsed ?: "Rate limit reached (HTTP 429). Try another free model or retry shortly."
            else -> parsed ?: "API error HTTP $code"
        }
    }

    private fun handleHttpFailure(
        provider: String,
        model: String,
        code: Int,
        retryAfterHeader: String?,
        rawBody: String,
        cooldowns: CooldownManager
    ): EngineResult.Failure {
        if (code == 429) {
            val retrySec = retryAfterHeader?.trim()?.toLongOrNull()
            cooldowns.markRateLimited(provider, model, retrySec)
        }
        return EngineResult.Failure(extractApiErrorMessage(code, rawBody), code)
    }

    fun parseCustomHeaderMap(headerLine: String?): Map<String, String> {
        if (headerLine.isNullOrBlank()) return emptyMap()
        val idx = headerLine.indexOf(':')
        if (idx <= 0) return emptyMap()
        val name = headerLine.substring(0, idx).trim()
        val value = headerLine.substring(idx + 1).trim()
        return if (name.isNotEmpty() && value.isNotEmpty()) mapOf(name to value) else emptyMap()
    }
}
