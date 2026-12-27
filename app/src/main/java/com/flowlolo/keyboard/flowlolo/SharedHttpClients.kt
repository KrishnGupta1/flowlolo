package com.flowlolo.keyboard.flowlolo

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared HTTP/2 connection-pooled OkHttp client + pre-warmer so keyboard voice taps
 * skip TLS cold-start latency (~120-250ms faster on first Groq/OpenRouter/Gemini call).
 * Intentionally zero logging of URLs, headers, keys, audio, or user prompts.
 */
object SharedHttpClients {

    val apiClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(6, 3, TimeUnit.MINUTES))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .writeTimeout(40, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    val wsClient: OkHttpClient by lazy {
        apiClient.newBuilder()
            .pingInterval(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    private val lastPrewarmMs = AtomicLong(0L)

    fun prewarmForActiveProviders(settings: FlowLoLoSettings) {
        if (settings.offlineOnly) return
        val now = System.currentTimeMillis()
        val prev = lastPrewarmMs.get()
        if (now - prev < 60_000L) return
        if (!lastPrewarmMs.compareAndSet(prev, now)) return

        val hosts = linkedSetOf<String>()
        if (settings.speechProvider == FlowLoLoConfig.SpeechProvider.GROQ ||
            settings.llmProvider == FlowLoLoConfig.LlmProvider.GROQ ||
            settings.ttsProvider == FlowLoLoConfig.TtsProvider.GROQ_ORPHEUS
        ) {
            hosts += "https://api.groq.com/"
        }
        if (settings.llmProvider == FlowLoLoConfig.LlmProvider.OPENROUTER ||
            settings.speechProvider == FlowLoLoConfig.SpeechProvider.OPENROUTER_OMNI ||
            settings.ttsProvider == FlowLoLoConfig.TtsProvider.OPENROUTER_TTS
        ) {
            hosts += "https://openrouter.ai/"
        }
        if (settings.speechProvider == FlowLoLoConfig.SpeechProvider.GEMINI_REST ||
            settings.speechProvider == FlowLoLoConfig.SpeechProvider.GEMINI_LIVE ||
            settings.llmProvider == FlowLoLoConfig.LlmProvider.GEMINI ||
            settings.ttsProvider == FlowLoLoConfig.TtsProvider.GEMINI_TTS
        ) {
            hosts += "https://generativelanguage.googleapis.com/"
        }

        hosts.forEach { url ->
            Thread {
                runCatching {
                    val req = Request.Builder().url(url).head().build()
                    apiClient.newCall(req).execute().close()
                }
            }.apply {
                isDaemon = true
                name = "FlowLoLo-Prewarm"
                start()
            }
        }
    }
}
