package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.content.pm.ApplicationInfo
import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.flowlolo.keyboard.latin.database.ClipboardDao
import com.flowlolo.keyboard.latin.define.DebugFlags
import com.flowlolo.keyboard.latin.utils.DeviceProtectedUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
class Phase2To5ReliabilityAndSecurityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun transcriptGuards_collapseRepetitionLoopsAndImproveHinglishTts() {
        val repeated = "haan ji haan ji haan ji aaj kaam karna hai"
        val collapsed = TranscriptGuards.collapseRepetitionLoops(repeated)
        assertTrue("Expected repetition collapse in: $collapsed", collapsed.length < repeated.length)
        assertTrue(collapsed.contains("aaj kaam karna hai"))

        val hinglish = "bhai aaj meeting kaise karein aur report bhejo"
        assertTrue(TranscriptGuards.isPredominantlyHinglish(hinglish))
        val devanagariTts = TranscriptGuards.hinglishToDevanagariForTts(hinglish)
        assertTrue("Expected phonetic Devanagari tokens in: $devanagariTts", devanagariTts.any { it in '\u0900'..'\u097F' })

        val pureEnglish = "Please deploy the release build to production tonight"
        assertFalse(TranscriptGuards.isPredominantlyHinglish(pureEnglish))
    }

    @Test
    fun editorClassifier_flagsNumericPhoneAndNoPersonalizedLearning() {
        val numberCls = EditorClassifier.classify(
            packageName = "com.example.otp",
            inputType = InputType.TYPE_CLASS_NUMBER,
            imeOptions = 0,
            privateImeOptions = null,
            globalIncognito = false
        )
        assertTrue(numberCls.isNumericOrPhoneField)
        assertFalse(numberCls.noMicAllowed)

        val phoneCls = EditorClassifier.classify(
            packageName = "com.example.dialer",
            inputType = InputType.TYPE_CLASS_PHONE,
            imeOptions = 0,
            privateImeOptions = null,
            globalIncognito = false
        )
        assertTrue(phoneCls.isNumericOrPhoneField)

        val noLearnCls = EditorClassifier.classify(
            packageName = "com.example.private",
            inputType = InputType.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,
            privateImeOptions = null,
            globalIncognito = false
        )
        assertTrue(noLearnCls.isIncognito)
    }

    @Test
    fun keyboardHeightPresets_matchConfiguredHeightScaleOptions() {
        assertEquals(listOf(240, 270, 320), FlowLoLoConfig.KeyboardHeightPreset.entries.map { it.heightDp })
        assertEquals(270, FlowLoLoConfig.HEIGHT_NORMAL_DP)
    }

    @Test
    fun modelCatalog_rejectsHtmlCorruptionTinyStubsAndMismatchedSha() {
        val tinySpec = ModelCatalog.findById("whisper_tiny")!!
        val badHtmlDir = tempFolder.newFolder("bad_html")
        File(badHtmlDir, "tiny-encoder.int8.onnx").writeText("<!DOCTYPE html><html><body>502 Bad Gateway</body></html>")
        File(badHtmlDir, "tiny-decoder.int8.onnx").writeBytes(ByteArray(1024))
        File(badHtmlDir, "tiny-tokens.txt").writeText("0 <blank>\n")
        File(badHtmlDir, ModelCatalog.VERIFIED_MARKER).writeText("id=${tinySpec.id}\nsha256=${"a".repeat(64)}\n")

        assertTrue(ModelCatalog.looksLikeHtmlError(File(badHtmlDir, "tiny-encoder.int8.onnx")))
        assertFalse(ModelCatalog.isDirectoryValid(tinySpec, badHtmlDir))

        val tinyStubDir = tempFolder.newFolder("bad_stub")
        File(tinyStubDir, "tiny-encoder.int8.onnx").writeBytes(ByteArray(64))
        File(tinyStubDir, "tiny-decoder.int8.onnx").writeBytes(ByteArray(64))
        File(tinyStubDir, "tiny-tokens.txt").writeText("0 <blank>\n")
        File(tinyStubDir, ModelCatalog.VERIFIED_MARKER).writeText("id=${tinySpec.id}\nsha256=${"b".repeat(64)}\n")
        assertFalse(ModelCatalog.isDirectoryValid(tinySpec, tinyStubDir))

        val pinnedShaSpec = tinySpec.copy(expectedSha256 = "f".repeat(64))
        val wrongShaDir = tempFolder.newFolder("wrong_sha")
        File(wrongShaDir, "tiny-encoder.int8.onnx").writeBytes(ByteArray(1024))
        File(wrongShaDir, "tiny-decoder.int8.onnx").writeBytes(ByteArray(1024))
        File(wrongShaDir, "tiny-tokens.txt").writeText("0 <blank>\n")
        File(wrongShaDir, ModelCatalog.VERIFIED_MARKER).writeText("id=${tinySpec.id}\nsha256=${"0".repeat(64)}\n")
        assertFalse(ModelCatalog.isDirectoryValid(pinnedShaSpec, wrongShaDir))
    }

    @Test
    fun audioCaptureController_generatesValid44ByteWavHeader() {
        val header = AudioCaptureController.wavHeader(
            pcmByteCount = 32_000,
            sampleRate = 16_000,
            channels = 1,
            bitsPerSample = 16
        )
        assertEquals(44, header.size)
        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
        val chunkSize = ByteBuffer.wrap(header, 40, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertEquals(32_000, chunkSize)
    }

    @Test
    fun clipboardDao_boundsSafeAndClearResetsCountAccurately() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val dao = ClipboardDao.getInstance(ctx)!!
        dao.clear()
        assertEquals(0, dao.count())
        assertNull(dao.getAt(0))
        assertNull(dao.getAt(-1))
        assertFalse(dao.isPinned(5))

        val now = System.currentTimeMillis()
        dao.addClip(now, false, "Clip A")
        dao.addClip(now + 10L, false, "Clip B")
        assertEquals(2, dao.count())

        dao.clear()
        assertEquals(0, dao.count())
        assertTrue(dao.getAll().isEmpty())
    }

    @Test
    fun publicVocabularyDefaultsAndManifestSecurityHardened() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val vocabDefaults = PersonalVocabularyData()
        assertEquals(listOf("FlowLoLo"), vocabDefaults.boostWords)
        assertFalse(vocabDefaults.boostWords.any { it.contains("RK", ignoreCase = true) || it == "Krishn" || it == "Riya" })
        assertFalse(vocabDefaults.mappings.any { it.heard.contains("rk", ignoreCase = true) || it.heard.contains("krishna", ignoreCase = true) })

        // Verify allowBackup=false and network_security_config presence in merged manifest/resources
        assertEquals(0, ctx.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        assertTrue(ctx.resources.getIdentifier("network_security_config", "xml", ctx.packageName) != 0)

        assertNull(DebugFlags.findLatestCrashReport(ctx))
        val crashFile = File(DeviceProtectedUtils.getFilesDir(ctx), "crash_report_test_251.txt").apply {
            writeText("java.lang.IllegalStateException: Sample test trace")
        }
        try {
            assertEquals(crashFile.name, DebugFlags.findLatestCrashReport(ctx)?.name)
            assertTrue(DebugFlags.readLatestCrashSummary(ctx)?.contains("Sample test trace") == true)
        } finally {
            crashFile.delete()
        }
    }
}
