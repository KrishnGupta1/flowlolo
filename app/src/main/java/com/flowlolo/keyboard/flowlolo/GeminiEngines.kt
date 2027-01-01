package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.util.Base64
import com.flowlolo.keyboard.latin.utils.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.File

/**
 * Google Gemini REST client (STT Multimodal, Text/Chat LLM, Native TTS) using header x-goog-api-key.
 */
object GeminiRestClient {

    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models"
    private val jsonParser = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun transcribeAudio(
        apiKey: String,
        model: String,
        audioFile: File,
        languageHint: String,
        vocabHint: String,
        cooldowns: CooldownManager
    ): EngineResult<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext EngineResult.NotConfigured
        if (!AudioCaptureController.isValidPcm16MonoWav(audioFile)) {
            return@withContext EngineResult.Failure("Audio recording invalid or empty — please speak again.")
        }
        if (cooldowns.isCoolingDown("gemini_stt", model)) {
            return@withContext EngineResult.Failure("Gemini cooling down (${cooldowns.remainingSeconds("gemini_stt", model)}s)", 429)
        }

        val audioB64 = Base64.encodeToString(audioFile.readBytes(), Base64.NO_WRAP)
        val langRule = if (languageHint.isBlank() || languageHint == "auto") {
            "Transcribe accurately in natural Hindi, Hinglish, or English as spoken."
        } else {
            "Transcribe in language code '$languageHint'."
        }

        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("text", JsonPrimitive("$langRule $vocabHint Output ONLY the exact spoken transcript."))
                        })
                        add(buildJsonObject {
                            put("inlineData", buildJsonObject {
                                put("mimeType", JsonPrimitive("audio/wav"))
                                put("data", JsonPrimitive(audioB64))
                            })
                        })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", JsonPrimitive(0.0))
                put("maxOutputTokens", JsonPrimitive(512))
            })
        }.toString()

        val req = Request.Builder()
            .url("$BASE/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(payload.toRequestBody(jsonMedia))
            .build()

        return@withContext runCatching {
            SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    if (resp.code == 429) cooldowns.markRateLimited("gemini_stt", model)
                    EngineResult.Failure(extractError(resp.code, raw), resp.code)
                } else {
                    cooldowns.markSuccess("gemini_stt", model)
                    val out = TranscriptGuards.stripReasoningBlocks(extractText(raw)).trim()
                    if (TranscriptGuards.isLikelyWhisperHallucination(out)) {
                        EngineResult.Failure("No clear speech detected.")
                    } else {
                        EngineResult.Success(out)
                    }
                }
            }
        }.getOrElse { err ->
            EngineResult.Failure("Gemini network error: ${err.message ?: "connection failed"}")
        }
    }

    suspend fun completeText(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userText: String,
        maxTokens: Int,
        cooldowns: CooldownManager
    ): EngineResult<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext EngineResult.NotConfigured
        if (cooldowns.isCoolingDown("gemini", model)) {
            return@withContext EngineResult.Failure("Gemini cooling down (${cooldowns.remainingSeconds("gemini", model)}s)", 429)
        }

        val payload = buildJsonObject {
            if (systemPrompt.isNotBlank()) {
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", JsonPrimitive(systemPrompt)) })
                    })
                })
            }
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", JsonPrimitive("user"))
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", JsonPrimitive(userText)) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", JsonPrimitive(0.2))
                put("maxOutputTokens", JsonPrimitive(maxTokens))
            })
        }.toString()

        val req = Request.Builder()
            .url("$BASE/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(payload.toRequestBody(jsonMedia))
            .build()

        return@withContext runCatching {
            SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    if (resp.code == 429) cooldowns.markRateLimited("gemini", model)
                    EngineResult.Failure(extractError(resp.code, raw), resp.code)
                } else {
                    cooldowns.markSuccess("gemini", model)
                    val out = TranscriptGuards.stripReasoningBlocks(extractText(raw)).trim()
                    if (out.isBlank()) EngineResult.Failure("Gemini returned empty response")
                    else EngineResult.Success(out)
                }
            }
        }.getOrElse { err ->
            EngineResult.Failure("Gemini connection failed: ${err.message ?: "offline"}")
        }
    }

    suspend fun synthesizeSpeech(
        context: Context,
        apiKey: String,
        model: String,
        text: String,
        volumeLimit: Float,
        cooldowns: CooldownManager,
        voiceName: String = "Aoede"
    ): EngineResult<Unit> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext EngineResult.NotConfigured
        if (cooldowns.isCoolingDown("gemini_tts", model)) {
            return@withContext EngineResult.Failure("Gemini TTS cooling down", 429)
        }

        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("text", JsonPrimitive("Read aloud naturally with clear pronunciation and human pacing: ${text.take(1600)}"))
                        })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("responseModalities", buildJsonArray { add(JsonPrimitive("AUDIO")) })
                put("speechConfig", buildJsonObject {
                    put("voiceConfig", buildJsonObject {
                        put("prebuiltVoiceConfig", buildJsonObject {
                            put("voiceName", JsonPrimitive(voiceName))
                        })
                    })
                })
            })
        }.toString()

        val req = Request.Builder()
            .url("$BASE/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(payload.toRequestBody(jsonMedia))
            .build()

        return@withContext runCatching {
            SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    if (resp.code == 429) cooldowns.markRateLimited("gemini_tts", model)
                    EngineResult.Failure(extractError(resp.code, raw), resp.code)
                } else {
                    val audioB64 = extractInlineAudioBase64(raw)
                        ?: return@use EngineResult.Failure("Gemini TTS returned no audio payload")
                    cooldowns.markSuccess("gemini_tts", model)
                    val bytes = Base64.decode(audioB64, Base64.DEFAULT)
                    // Gemini TTS returns 24kHz signed 16-bit PCM (or RIFF WAV if wrapped)
                    if (bytes.size >= 4 && bytes[0] == 'R'.code.toByte()) {
                        AudioPlaybackHelper.playEncodedAudioBytes(context, bytes, volumeLimit)
                    } else {
                        AudioPlaybackHelper.playPcm16Bytes(bytes, sampleRate = 24000, volume = volumeLimit)
                    }
                    EngineResult.Success(Unit)
                }
            }
        }.getOrElse { err ->
            EngineResult.Failure("Gemini TTS failed: ${err.message ?: "network error"}")
        }
    }

    suspend fun testConnection(apiKey: String, model: String): EngineResult<Long> {
        val start = System.currentTimeMillis()
        val res = completeText(apiKey, model, "", "Reply OK", 12, CooldownManager())
        return when (res) {
            is EngineResult.Success -> EngineResult.Success(System.currentTimeMillis() - start)
            is EngineResult.Failure -> res
            EngineResult.NotConfigured -> EngineResult.NotConfigured
            EngineResult.OfflineOnly -> EngineResult.OfflineOnly
        }
    }

    private fun extractText(rawJson: String): String {
        val root = runCatching { jsonParser.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return ""
        val candidates = root["candidates"] as? JsonArray ?: return ""
        val first = candidates.firstOrNull() as? JsonObject ?: return ""
        val parts = (first["content"] as? JsonObject)?.get("parts") as? JsonArray ?: return ""
        return parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }.joinToString("")
    }

    private fun extractInlineAudioBase64(rawJson: String): String? {
        val root = runCatching { jsonParser.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        val candidates = root["candidates"] as? JsonArray ?: return null
        val first = candidates.firstOrNull() as? JsonObject ?: return null
        val parts = (first["content"] as? JsonObject)?.get("parts") as? JsonArray ?: return null
        for (partEl in parts) {
            val inline = partEl.jsonObject["inlineData"]?.jsonObject ?: continue
            val data = inline["data"]?.jsonPrimitive?.content
            if (!data.isNullOrBlank()) return data
        }
        return null
    }

    private fun extractError(code: Int, rawJson: String): String {
        val msg = runCatching {
            jsonParser.parseToJsonElement(rawJson).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull()
        return msg ?: "Gemini API error (HTTP $code)"
    }
}

/**
 * Real-time Bidirectional WebSocket client for Gemini Live (`BidiGenerateContent`:
 * `gemini-live-1`, `gemini-live-duplex-1`, `gemini-4-live-translate`, `gemini-transcribe-live-1`).
 * Streams 16kHz PCM audio frames in 100ms chunks with a bounded pre-setup queue so opening words
 * are never lost before `setupComplete`.
 */
class GeminiLiveSession(
    private val apiKey: String,
    private val model: String,
    private val systemPrompt: String,
    private val transcribeOnly: Boolean,
    private val onTranscriptUpdate: (String) -> Unit,
    private val onAssistantReplyText: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val languageHint: String = "auto",
    private val vocabHints: List<String> = emptyList()
) {
    private val jsonParser = Json { ignoreUnknownKeys = true }
    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var setupComplete = false
    @Volatile
    private var closed = false

    private val committedBuffer = StringBuilder()
    @Volatile
    private var interimSegment = ""
    private val assistantBuffer = StringBuilder()
    private val preSetupQueue = java.util.ArrayDeque<ByteArray>()
    private val pcmAccumulator = java.io.ByteArrayOutputStream()
    private val lock = Any()
    private val completionDeferred = kotlinx.coroutines.CompletableDeferred<String>()

    fun connect(): Boolean {
        if (apiKey.isBlank()) {
            onError("Gemini API key missing for Live session")
            return false
        }
        val url = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        val req = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .build()
        setupComplete = false
        closed = false
        synchronized(committedBuffer) { committedBuffer.setLength(0) }
        interimSegment = ""
        synchronized(assistantBuffer) { assistantBuffer.setLength(0) }

        webSocket = SharedHttpClients.wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                val modelResource = if (model.startsWith("models/")) model else "models/$model"
                val setupJson = buildJsonObject {
                    put("setup", buildJsonObject {
                        put("model", JsonPrimitive(modelResource))
                        put("generationConfig", buildJsonObject {
                            put("responseModalities", buildJsonArray { add(JsonPrimitive("TEXT")) })
                        })
                        put("inputAudioTranscription", buildJsonObject {
                            if (languageHint != "auto" && languageHint.isNotBlank()) {
                                put("languageCode", JsonPrimitive(languageHint))
                            }
                            if (model.contains("transcribe-live") && vocabHints.isNotEmpty()) {
                                put("customVocabulary", buildJsonArray {
                                    vocabHints.take(40).forEach { add(JsonPrimitive(it)) }
                                })
                            }
                        })
                        val effectiveSysPrompt = when {
                            !transcribeOnly && systemPrompt.isNotBlank() -> systemPrompt
                            transcribeOnly -> "Transcribe spoken audio accurately in Hindi, Hinglish (Roman script for everyday spoken Hinglish unless Devanagari explicitly spoken), or English."
                            else -> ""
                        }
                        if (effectiveSysPrompt.isNotBlank()) {
                            put("systemInstruction", buildJsonObject {
                                put("parts", buildJsonArray {
                                    add(buildJsonObject { put("text", JsonPrimitive(effectiveSysPrompt)) })
                                })
                            })
                        }
                    })
                }.toString()
                ws.send(setupJson)
            }

            override fun onMessage(ws: WebSocket, text: String) {
                val root = runCatching { jsonParser.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                if (root.containsKey("setupComplete")) {
                    val pending = mutableListOf<ByteArray>()
                    synchronized(lock) {
                        setupComplete = true
                        while (preSetupQueue.isNotEmpty()) {
                            pending += preSetupQueue.removeFirst()
                        }
                    }
                    for (chunk in pending) {
                        sendPcmChunkInternal(ws, chunk)
                    }
                }
                val sc = root["serverContent"] as? JsonObject ?: return

                val interim = (sc["interimInputTranscription"] as? JsonObject)?.get("text")?.jsonPrimitive?.content
                if (!interim.isNullOrBlank()) {
                    interimSegment = interim
                    onTranscriptUpdate(currentTranscript())
                }

                val inTrans = (sc["inputTranscription"] as? JsonObject)?.get("text")?.jsonPrimitive?.content
                if (!inTrans.isNullOrBlank()) {
                    synchronized(committedBuffer) {
                        if (committedBuffer.isNotEmpty() && !committedBuffer.endsWith(" ")) {
                            committedBuffer.append(' ')
                        }
                        committedBuffer.append(inTrans.trim())
                    }
                    interimSegment = ""
                    onTranscriptUpdate(currentTranscript())
                }

                val outTrans = (sc["outputTranscription"] as? JsonObject)?.get("text")?.jsonPrimitive?.content
                if (!outTrans.isNullOrBlank() && transcribeOnly) {
                    synchronized(committedBuffer) {
                        if (committedBuffer.isNotEmpty() && !committedBuffer.endsWith(" ")) {
                            committedBuffer.append(' ')
                        }
                        committedBuffer.append(outTrans.trim())
                    }
                    onTranscriptUpdate(currentTranscript())
                }

                val modelParts = (sc["modelTurn"] as? JsonObject)?.get("parts") as? JsonArray
                if (modelParts != null && !transcribeOnly) {
                    val reply = modelParts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }.joinToString("")
                    if (reply.isNotBlank()) {
                        synchronized(assistantBuffer) { assistantBuffer.append(reply) }
                        onAssistantReplyText(synchronized(assistantBuffer) { assistantBuffer.toString().trim() })
                    }
                }

                val done = (sc["turnComplete"]?.jsonPrimitive?.content == "true") ||
                    (sc["generationComplete"]?.jsonPrimitive?.content == "true")
                if (done) {
                    val snap = currentTranscript()
                    if (snap.isNotBlank() && !completionDeferred.isCompleted) {
                        completionDeferred.complete(snap)
                    }
                }
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                Log.w("GeminiLive", "WebSocket error: ${t.message}")
                if (!closed) onError(t.message ?: "Gemini Live WebSocket closed")
                if (!completionDeferred.isCompleted) completionDeferred.complete(currentTranscript())
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (!completionDeferred.isCompleted) completionDeferred.complete(currentTranscript())
            }
        })
        return true
    }

    /** Accumulates raw 16kHz PCM16LE frames and dispatches crisp ~100ms (3200-byte) chunks. */
    fun sendPcmChunk(pcm16Le: ByteArray) {
        if (closed || pcm16Le.isEmpty()) return
        var batch: ByteArray? = null
        synchronized(lock) {
            pcmAccumulator.write(pcm16Le)
            if (pcmAccumulator.size() >= 3200) {
                batch = pcmAccumulator.toByteArray()
                pcmAccumulator.reset()
            }
        }
        val ready = batch ?: return
        dispatchOrQueueChunk(ready)
    }

    private fun dispatchOrQueueChunk(chunk: ByteArray) {
        val activeWs = webSocket
        val canSendNow: Boolean
        synchronized(lock) {
            canSendNow = setupComplete && activeWs != null && !closed
            if (!canSendNow) {
                if (preSetupQueue.size >= 40) preSetupQueue.removeFirst()
                preSetupQueue.addLast(chunk)
                return
            }
        }
        if (activeWs != null) {
            sendPcmChunkInternal(activeWs, chunk)
        }
    }

    private fun sendPcmChunkInternal(ws: WebSocket, pcm16Le: ByteArray) {
        val b64 = Base64.encodeToString(pcm16Le, Base64.NO_WRAP)
        val msg = buildJsonObject {
            put("realtimeInput", buildJsonObject {
                put("mediaChunks", buildJsonArray {
                    add(buildJsonObject {
                        put("mimeType", JsonPrimitive("audio/pcm;rate=16000"))
                        put("data", JsonPrimitive(b64))
                    })
                })
            })
        }.toString()
        ws.send(msg)
    }

    fun currentTranscript(): String {
        val committed = synchronized(committedBuffer) { committedBuffer.toString().trim() }
        val interim = interimSegment.trim()
        return listOf(committed, interim).filter { it.isNotBlank() }.joinToString(" ").trim()
    }

    suspend fun finishAndAwaitTranscript(timeoutMs: Long = 900L): String {
        if (closed) return currentTranscript()
        var tail: ByteArray? = null
        synchronized(lock) {
            if (pcmAccumulator.size() > 0) {
                tail = pcmAccumulator.toByteArray()
                pcmAccumulator.reset()
            }
        }
        tail?.let { dispatchOrQueueChunk(it) }
        val ws = webSocket
        if (ws != null && setupComplete) {
            runCatching { ws.send("""{"realtimeInput":{"audioStreamEnd":true}}""") }
            kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
                completionDeferred.await()
            }
        }
        finishAndClose()
        return currentTranscript()
    }

    fun finishAndClose() {
        closed = true
        runCatching {
            webSocket?.close(1000, "capture_done")
        }
        webSocket = null
        setupComplete = false
        if (!completionDeferred.isCompleted) {
            completionDeferred.complete(currentTranscript())
        }
    }
}
