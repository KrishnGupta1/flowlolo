package com.flowlolo.keyboard.flowlolo

import android.text.InputType
import android.view.inputmethod.EditorInfo
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorClassifierAndRouterTest {

    @Test
    fun passwordFieldsStrictlyLockVoiceAndLearning() {
        val pwd = EditorClassifier.classify(
            packageName = "com.example.bank",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            imeOptions = 0,
            privateImeOptions = null,
            globalIncognito = false
        )
        assertTrue(pwd.isPasswordOrRestricted)
        assertTrue(pwd.noMicAllowed)
        assertTrue(pwd.isIncognito)
    }

    @Test
    fun appCategoriesDetectedCleanlyAcrossApps() {
        val wa = EditorClassifier.classify("com.whatsapp", InputType.TYPE_CLASS_TEXT, 0, null, false)
        assertEquals(EditorCategory.MESSAGING, wa.category)
        assertFalse(wa.noMicAllowed)

        val gmail = EditorClassifier.classify("com.google.android.gm", InputType.TYPE_CLASS_TEXT, 0, null, false)
        assertEquals(EditorCategory.EMAIL_WORK, gmail.category)

        val chrome = EditorClassifier.classify("com.android.chrome", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT, 0, null, false)
        assertEquals(EditorCategory.BROWSER_SEARCH, chrome.category)
        assertTrue(chrome.isWebViewOrBrowser)

        val ytSearch = EditorClassifier.classify(
            packageName = "com.google.android.youtube",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH,
            privateImeOptions = "custom_flag=nm_search",
            globalIncognito = false
        )
        assertFalse(ytSearch.noMicAllowed)
        assertEquals(EditorCategory.BROWSER_SEARCH, ytSearch.category)

        val launcherSearch = EditorClassifier.classify(
            packageName = "com.android.launcher3",
            inputType = InputType.TYPE_NULL,
            imeOptions = 0,
            privateImeOptions = null,
            globalIncognito = false
        )
        assertFalse(launcherSearch.noMicAllowed)
    }

    @Test
    fun engineRouterFallsBackOnFailureWhenEnabled() = runTest {
        val failingOnline = object : SttEngine {
            override val kind = EngineKind.ONLINE
            override val name = "Cloud"
            override suspend fun transcribe(audioPath: String, language: String) = EngineResult.Failure("timeout", 504)
        }
        val offlineBackup = object : SttEngine {
            override val kind = EngineKind.OFFLINE
            override val name = "Offline"
            override suspend fun transcribe(audioPath: String, language: String) = EngineResult.Success("namaste offline")
        }

        val routerNoFallback = EngineRouter(stt = failingOnline, fallbackStt = offlineBackup, autoFallback = false)
        assertTrue(routerNoFallback.transcribe("/tmp/a.wav", "hi") is EngineResult.Failure)

        val routerWithFallback = EngineRouter(stt = failingOnline, fallbackStt = offlineBackup, autoFallback = true)
        val ok = routerWithFallback.transcribe("/tmp/a.wav", "hi")
        assertEquals(EngineResult.Success("namaste offline"), ok)
    }

    @Test
    fun verboseJsonDropsNoSpeechHallucinationSegments() {
        val json = """
            {
              "text": "Hello world Thank you for watching.",
              "segments": [
                {"text": "Hello world", "no_speech_prob": 0.05, "avg_logprob": -0.2},
                {"text": "Thank you for watching.", "no_speech_prob": 0.85, "avg_logprob": -1.5}
              ]
            }
        """.trimIndent()
        assertEquals("Hello world", OpenAiCompatClient.extractVerboseWhisperText(json))
    }

    @Test
    fun completeChatRetriesAutomaticallyWithoutSystemRoleOn400() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(400)
                .setBody("""{"error":{"message":"Developer instruction is not enabled for this model"}}""")
        )
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"choices":[{"message":{"content":"<think>check</think>Clean sentence."}}]}""")
        )
        server.start()
        try {
            val cooldowns = CooldownManager()
            val res = OpenAiCompatClient.completeChat(
                baseUrl = server.url("/v1").toString(),
                apiKey = "test-key",
                providerName = "OpenRouter",
                model = "google/gemma-4-26b-a4b-it:free",
                systemPrompt = "Clean text",
                userText = "clean sentence",
                maxTokens = 64,
                cooldowns = cooldowns
            )
            assertEquals(EngineResult.Success("Clean sentence."), res)
            assertTrue(cooldowns.isUnsupportedFeature("OpenRouter", "google/gemma-4-26b-a4b-it:free", "system_role"))
            assertEquals(2, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
