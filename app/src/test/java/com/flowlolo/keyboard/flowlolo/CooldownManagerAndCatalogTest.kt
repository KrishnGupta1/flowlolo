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
        val allGeminiIds = (AiCatalog.GEMINI_LLM_MODELS + AiCatalog.GEMINI_LIVE_MODELS + AiCatalog.GEMINI_TTS_MODELS)
            .map { it.id }
        assertFalse(allGeminiIds.any { it.contains("2.5") })
        assertTrue(AiCatalog.GROQ_STT_MODELS.any { it.id == "whisper-large-v3-turbo" })
        assertTrue(AiCatalog.OPENROUTER_LLM_MODELS.any { it.id == "openrouter/free" })
        assertTrue(AiCatalog.OPENROUTER_AUDIO_MODELS.any { it.id.contains("nemotron-3-nano-omni") })
    }
}
