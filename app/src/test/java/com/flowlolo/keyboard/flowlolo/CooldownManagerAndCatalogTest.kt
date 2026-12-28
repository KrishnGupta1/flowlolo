package com.flowlolo.keyboard.flowlolo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CooldownManagerAndCatalogTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun cooldownTracksRateLimitAndExpiresCorrectly() {
        var now = 1_000_000L
        val mgr = CooldownManager { now }

        assertFalse(mgr.isCoolingDown("groq", "whisper-large-v3-turbo"))
        val waitSec = mgr.markRateLimited("groq", "whisper-large-v3-turbo", retryAfterSeconds = 45L)
        assertEquals(45L, waitSec)
        assertTrue(mgr.isCoolingDown("groq", "whisper-large-v3-turbo"))
        assertEquals(45L, mgr.remainingSeconds("groq", "whisper-large-v3-turbo"))

        now += 46_000L
        assertFalse(mgr.isCoolingDown("groq", "whisper-large-v3-turbo"))
    }

    @Test
    fun capabilityCacheHonorsSevenDayWindow() {
        var now = 10_000L
        val mgr = CooldownManager { now }
        mgr.markUnsupportedFeature("openrouter", "gemma:free", "system_role", ttlDays = 7)
        assertTrue(mgr.isUnsupportedFeature("openrouter", "gemma:free", "system_role"))

        now += 8L * 86_400_000L
        assertFalse(mgr.isUnsupportedFeature("openrouter", "gemma:free", "system_role"))
    }

    @Test
    fun modelCatalogValidatesWhisperPiperAndVadDirectories() {
        val whisperSpec = ModelCatalog.findById("whisper_tiny")!!
        val wDir = tempFolder.newFolder("whisper_tiny")
        assertFalse(ModelCatalog.isDirectoryValid(whisperSpec, wDir))

        File(wDir, "tiny-encoder.int8.onnx").writeBytes(ByteArray(1024))
        File(wDir, "tiny-decoder.int8.onnx").writeBytes(ByteArray(1024))
        File(wDir, "tiny-tokens.txt").writeText("0 <blank>\n")
        File(wDir, ModelCatalog.VERIFIED_MARKER).writeText("verified=1\n")

        assertTrue(ModelCatalog.isDirectoryValid(whisperSpec, wDir))
        val resolvedW = ModelCatalog.resolveWhisperFromDir(wDir)
        assertNotNull(resolvedW)
        assertTrue(resolvedW!!.encoderPath.endsWith("tiny-encoder.int8.onnx"))

        val piperSpec = ModelCatalog.findById("piper_hi_rohan")!!
        val pDir = tempFolder.newFolder("piper_hi_rohan")
        File(pDir, "hi_IN-rohan-medium.onnx").writeBytes(ByteArray(512))
        File(pDir, "tokens.txt").writeText("a 1\n")
        File(pDir, ModelCatalog.VERIFIED_MARKER).writeText("verified=1\n")
        assertTrue(ModelCatalog.isDirectoryValid(piperSpec, pDir))
    }

    @Test
    fun aiCatalogUsesLatestDec2026ModelsOnly() {
        val allGeminiIds = (
            AiCatalog.GEMINI_STT_MODELS +
                AiCatalog.GEMINI_LLM_MODELS +
                AiCatalog.GEMINI_LIVE_MODELS +
                AiCatalog.GEMINI_TTS_MODELS
            ).map { it.id }
        assertFalse(allGeminiIds.any { it.contains("2.5") })
        assertTrue(AiCatalog.GEMINI_STT_MODELS.any { it.id == "gemini-transcribe-1" })
        assertTrue(AiCatalog.GEMINI_LIVE_MODELS.any { it.id == "gemini-live-duplex-1" })

        val groqLlmIds = AiCatalog.GROQ_LLM_MODELS.map { it.id }
        assertFalse(groqLlmIds.any { it.contains("llama-3.1") || it.contains("llama-3.3") })
        assertTrue(groqLlmIds.contains("openai/gpt-oss-20b"))
        assertTrue(groqLlmIds.contains("qwen/qwen3.8-27b"))

        assertTrue(AiCatalog.GROQ_STT_MODELS.any { it.id == "whisper-large-v3-turbo" })
        assertTrue(AiCatalog.OPENROUTER_LLM_MODELS.any { it.id == "openrouter/free" })
        assertTrue(AiCatalog.OPENROUTER_AUDIO_MODELS.any { it.id.contains("nemotron-3-nano-omni") })
    }

    @Test
    fun modelCatalogConfiguresDirectHuggingFaceCdnForWhisper() {
        val tiny = ModelCatalog.findById("whisper_tiny")!!
        assertEquals(ArchiveFormat.MULTI_FILE, tiny.format)
        assertEquals(3, tiny.directFiles.size)
        assertTrue(tiny.directFiles.all { it.url.startsWith("https://huggingface.co/") })
        assertTrue(tiny.fallbackUrl?.contains("github.com") == true)
    }

    @Test
    fun liveModelRegistryCategorizesFreeOpenRouterGroqAndGeminiModels() {
        val orJson = """
            {"data":[
              {"id":"openrouter/free","name":"Auto Free","architecture":{"input_modalities":["text"]}},
              {"id":"nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free","name":"Nemotron Omni","architecture":{"input_modalities":["audio","text"]}},
              {"id":"anthropic/claude-paid","name":"Paid","architecture":{"input_modalities":["text"]}}
            ]}
        """.trimIndent()
        val (orLlm, orAudio) = LiveModelRegistry.parseOpenRouterModelsJson(orJson)
        assertEquals(1, orLlm.size)
        assertEquals(1, orAudio.size)

        val groqJson = """
            {"data":[
              {"id":"whisper-large-v3-turbo","active":true},
              {"id":"llama-3.1-8b-instant","active":true},
              {"id":"openai/gpt-oss-20b","active":true}
            ]}
        """.trimIndent()
        val (groqStt, groqLlm) = LiveModelRegistry.parseGroqModelsJson(groqJson)
        assertTrue(groqStt.any { it.id == "whisper-large-v3-turbo" })
        assertTrue(groqLlm.any { it.id == "openai/gpt-oss-20b" })
        assertFalse(groqLlm.any { it.id.contains("llama-3.1") })

        val gemJson = """
            {"models":[
              {"name":"models/gemini-live-1","displayName":"Gemini Live 1","supportedGenerationMethods":["bidiGenerateContent"]},
              {"name":"models/gemini-transcribe-1","displayName":"Gemini Transcribe 1","supportedGenerationMethods":["generateContent"]},
              {"name":"models/gemini-2.5-flash","displayName":"Old Flash","supportedGenerationMethods":["generateContent"]},
              {"name":"models/gemini-3.8-flash-lite-tts","displayName":"Flash TTS","supportedGenerationMethods":["generateContent"]}
            ]}
        """.trimIndent()
        val gem = LiveModelRegistry.parseGeminiModelsJson(gemJson)
        assertTrue(gem.live.any { it.id == "gemini-live-1" })
        assertTrue(gem.stt.any { it.id == "gemini-transcribe-1" })
        assertTrue(gem.tts.any { it.id == "gemini-3.8-flash-lite-tts" })
        assertFalse(gem.llm.any { it.id.contains("2.5") })
    }
}
