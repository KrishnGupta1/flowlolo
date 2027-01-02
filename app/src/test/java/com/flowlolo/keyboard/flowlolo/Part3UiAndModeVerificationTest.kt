package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.os.UserManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.flowlolo.keyboard.latin.common.Links
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import kotlin.math.max
import kotlin.math.min

/**
 * Verifies FlowLoLo v2.6.0 Part 3 UI/UX, Speed formatting, Recent Dictations delete,
 * Custom Folders & Templates + Active AI Mode prompt injection, Custom OpenAI API presets,
 * WCAG dark/light chip contrast ratios, and safe GitHub/License constants.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Part3UiAndModeVerificationTest {

    private lateinit var ctx: Context

    @Before
    fun setUp() {
        ctx = RuntimeEnvironment.getApplication()
        val um = ctx.getSystemService(UserManager::class.java)
        if (um != null) {
            Shadows.shadowOf(um).setUserUnlocked(true)
        }
        runBlocking { FlowLoLoPrefs.current(ctx) }
    }

    @After
    fun tearDown() = runBlocking {
        RunLogRepository(ctx).clearAll()
        TemplatesRepository(ctx).apply {
            state.value.folders.map { it.id }.forEach { deleteFolder(it) }
            restoreDefaultRkFolder()
            setActiveFolder(null)
        }
        FlowLoLoPrefs.update(ctx) {
            it.copy(
                activeTemplateFolderId = null,
                voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT
            )
        }
        Unit
    }

    @Test
    fun speedFormatter_preventsWrapAndFormatsMsAndSecondsCleanly() {
        assertEquals("--", formatSpeedLabel(0L))
        assertEquals("--", formatSpeedLabel(-42L))
        assertEquals("640ms", formatSpeedLabel(640L))
        assertEquals("999ms", formatSpeedLabel(999L))
        assertEquals("1.0s", formatSpeedLabel(1000L))
        assertEquals("8.1s", formatSpeedLabel(8140L))
    }

    @Test
    fun runLogRepository_deleteById_updatesFlowAndPersistsAcrossReload() = runBlocking {
        FlowLoLoPrefs.update(ctx) { it.copy(saveRunHistory = true) }
        val repo = RunLogRepository(ctx)
        repo.clearAll()

        val first = RunLogEntry(
            id = "run_1",
            mode = "VOICE_TO_TEXT",
            sttEngine = "Groq Whisper",
            finalOutput = "First voice dictation test",
            latencyMs = 900L,
            wordCount = 4
        )
        val second = RunLogEntry(
            id = "run_2",
            mode = "VOICE_TO_TEXT",
            sttEngine = "Offline Whisper",
            finalOutput = "Second voice dictation test",
            latencyMs = 8140L,
            wordCount = 4
        )
        repo.record(first)
        repo.record(second)
        assertEquals(2, repo.entries.value.size)

        repo.deleteById("run_1")
        assertEquals(listOf("run_2"), repo.entries.value.map { it.id })

        val reloaded = RunLogRepository(ctx)
        assertEquals(listOf("run_2"), reloaded.entries.value.map { it.id })
        assertEquals("8.1s", formatSpeedLabel(reloaded.computeStats().avgLatencyMs))

        reloaded.deleteById("run_2")
        val reloadedAfterEmpty = RunLogRepository(ctx)
        assertTrue(reloadedAfterEmpty.entries.value.isEmpty())
    }

    @Test
    fun templatesRepository_customFoldersAndTemplatesCrud_persistsAndMatchesActiveMode() = runBlocking {
        val repo = TemplatesRepository(ctx)
        val seededRk = repo.getFolderById(TemplatesRepository.RK_FOLDER_ID)
        assertNotNull(seededRk)
        assertEquals(RkTemplatesData.ALL.size, seededRk!!.templates.size)

        val createdFolder = repo.createFolder(
            name = "Client Outreach",
            toneRule = "Short confident Hinglish founder tone.",
            systemRules = listOf("Never double-text after 10 PM", "Include clear CTA")
        )
        assertNotNull(createdFolder)

        val createdTpl = repo.addTemplate(
            folderId = createdFolder!!.id,
            title = "Podcast Invite",
            trigger = "podcast invite",
            body = "Namaste! Wanted to invite you onto our creator podcast this week."
        )
        assertNotNull(createdTpl)

        repo.setActiveFolder(createdFolder.id)
        FlowLoLoPrefs.update(ctx) { it.copy(activeTemplateFolderId = createdFolder.id) }

        val updated = repo.updateTemplate(
            folderId = createdFolder.id,
            templateId = createdTpl!!.id,
            title = "Podcast Collab Invite",
            trigger = "podcast collab",
            body = "Namaste! Let us lock our podcast collab episode this Friday."
        )
        assertTrue(updated)

        // Reload fresh repository instance from CE JSON storage
        val reloaded = TemplatesRepository(ctx)
        val persistedFolder = reloaded.getFolderById(createdFolder.id)
        assertNotNull(persistedFolder)
        assertEquals("Client Outreach", persistedFolder!!.name)
        assertEquals("Short confident Hinglish founder tone.", persistedFolder.toneRule)
        assertEquals(2, persistedFolder.systemRules.size)
        assertEquals(createdFolder.id, reloaded.getActiveFolder()?.id)

        val matched = reloaded.matchSpokenTrigger(
            spoken = "bro please send podcast collab draft",
            preferredFolderId = reloaded.getActiveFolder()?.id
        )
        assertNotNull(matched)
        assertEquals(createdFolder.id, matched!!.first.id)
        assertEquals("Podcast Collab Invite", matched.second.title)

        // Deleting active folder clears activeFolderId cleanly
        assertTrue(reloaded.deleteFolder(createdFolder.id))
        assertNull(reloaded.getActiveFolder())

        // Restoring default RK folder preserves 10 templates even if edited or removed
        assertTrue(reloaded.deleteFolder(TemplatesRepository.RK_FOLDER_ID))
        assertNull(reloaded.getFolderById(TemplatesRepository.RK_FOLDER_ID))
        val restoredRk = reloaded.restoreDefaultRkFolder()
        assertEquals(TemplatesRepository.RK_FOLDER_ID, restoredRk.id)
        assertEquals(RkTemplatesData.ALL.size, restoredRk.templates.size)
    }

    @Test
    fun promptCatalog_activeFolderInjectionRespectsExactMode() {
        val customFolder = TemplateFolder(
            id = "founder_notes",
            name = "Founder Notes",
            toneRule = "Concise bullet-ready executive Hinglish",
            systemRules = listOf("Never include filler greetings")
        )
        val folderContext = TemplatesRepository.buildPromptContextForFolder(customFolder)
        assertTrue(folderContext.contains("Founder Notes"))
        assertTrue(folderContext.contains("Concise bullet-ready executive Hinglish"))
        assertTrue(folderContext.contains("Never include filler greetings"))

        // Exact mode (fixGrammar = false) MUST NOT rewrite speech using folder persona/rules
        val exactPrompt = PromptCatalog.cleanupSystemPrompt(
            style = FlowLoLoConfig.VoiceStyle.NEUTRAL,
            writeAs = FlowLoLoConfig.WriteAs.EXACTLY_AS_SPOKEN,
            speakIn = FlowLoLoConfig.SpeakIn.AUTO,
            appContextHint = "WhatsApp",
            vocabHints = "",
            businessProfile = null,
            fixGrammar = false,
            extraFolderContext = folderContext
        )
        assertFalse(exactPrompt.contains("Founder Notes"))
        assertTrue(exactPrompt.contains("Mode: EXACT"))

        // Natural / Grammar-fix / Translate / Ask AI / Voice Edit / Assistant inject active folder context
        val naturalPrompt = PromptCatalog.cleanupSystemPrompt(
            style = FlowLoLoConfig.VoiceStyle.NEUTRAL,
            writeAs = FlowLoLoConfig.WriteAs.HINGLISH_ROMAN,
            speakIn = FlowLoLoConfig.SpeakIn.AUTO,
            appContextHint = "Gmail",
            vocabHints = "",
            businessProfile = null,
            fixGrammar = true,
            extraFolderContext = folderContext
        )
        val fixPrompt = PromptCatalog.fixGrammarPrompt(FlowLoLoConfig.VoiceStyle.FORMAL, folderContext)
        val translatePrompt = PromptCatalog.translatePrompt("Hindi", folderContext)
        val askPrompt = PromptCatalog.askAiPrompt(folderContext)
        val editPrompt = PromptCatalog.voiceEditPrompt("Hello world", "Make crisp", folderContext)
        val assistantPrompt = PromptCatalog.assistantPrompt("Chat", "Draft:", null, folderContext)

        listOf(naturalPrompt, fixPrompt, translatePrompt, askPrompt, editPrompt, assistantPrompt).forEach { prompt ->
            assertTrue("Expected active folder context in prompt:\n$prompt", prompt.contains("Founder Notes"))
            assertTrue("Expected folder rule in prompt:\n$prompt", prompt.contains("Never include filler greetings"))
        }
    }

    @Test
    fun securePrefs_customPresetsCrudAndOpenAiCompatTestEndpoint() = runBlocking {
        val rawPrefs = ctx.getSharedPreferences("test_secure_custom_presets", Context.MODE_PRIVATE)
        rawPrefs.edit().clear().commit()
        val securePrefs = SecurePrefs.createForTest(ctx, rawPrefs)

        val saved = securePrefs.saveCustomEndpointPreset(
            name = "Sarvam Prod",
            baseUrl = "https://api.sarvam.ai/v1",
            apiKey = "sk-test-secret",
            model = "sarvam-m",
            headerLine = "X-Env: prod"
        )
        assertNotNull(saved)
        assertEquals(1, securePrefs.listCustomEndpointPresets().size)
        assertEquals("Sarvam Prod", securePrefs.getProviderName(SecurePrefs.PROVIDER_CUSTOM_LLM))
        assertEquals("Sarvam Prod", securePrefs.getProviderName(SecurePrefs.PROVIDER_CUSTOM_STT))
        assertEquals("https://api.sarvam.ai/v1", securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM))
        assertEquals("sarvam-m", securePrefs.getModel(SecurePrefs.PROVIDER_CUSTOM_STT))
        assertEquals("X-Env: prod", securePrefs.getCustomHeader(SecurePrefs.PROVIDER_CUSTOM_LLM))

        assertTrue(securePrefs.deleteCustomEndpointPreset(saved!!.id))
        assertTrue(securePrefs.listCustomEndpointPresets().isEmpty())

        // Verify live testEndpoint round-trip via MockWebServer (success + custom header + 401 failure)
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"choices":[{"message":{"content":"OK"}}]}""")
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(401)
                    .setBody("""{"error":{"message":"Invalid API key"}}""")
            )

            val endpointUrl = server.url("/v1").toString().trimEnd('/')
            val okRes = OpenAiCompatClient.testEndpoint(
                baseUrl = endpointUrl,
                apiKey = "sk-test-secret",
                model = "sarvam-m",
                extraHeaders = OpenAiCompatClient.parseCustomHeaderMap("X-Env: prod"),
                requireApiKey = true
            )
            assertTrue("Expected Success, got $okRes", okRes is EngineResult.Success)
            val recordedReq = server.takeRequest()
            assertEquals("POST", recordedReq.method)
            assertEquals("/v1/chat/completions", recordedReq.path)
            assertEquals("Bearer sk-test-secret", recordedReq.getHeader("Authorization"))
            assertEquals("prod", recordedReq.getHeader("X-Env"))

            val errRes = OpenAiCompatClient.testEndpoint(
                baseUrl = endpointUrl,
                apiKey = "bad-key",
                model = "sarvam-m",
                requireApiKey = true
            )
            assertTrue(errRes is EngineResult.Failure)
            val failure = errRes as EngineResult.Failure
            assertEquals(401, failure.code)
            assertTrue(failure.message.contains("Invalid API key"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun wcagDarkChipContrast_andRepoConstantsIntact() {
        val darkSelectedContrast = wcagContrastRatio(
            chipTextColor(selected = true, isDark = true),
            chipContainerColor(selected = true, isDark = true)
        )
        val darkUnselectedContrast = wcagContrastRatio(
            chipTextColor(selected = false, isDark = true),
            chipContainerColor(selected = false, isDark = true)
        )
        val lightUnselectedContrast = wcagContrastRatio(
            chipTextColor(selected = false, isDark = false),
            chipContainerColor(selected = false, isDark = false)
        )
        assertTrue("Selected chip contrast must meet WCAG AA (>=4.5), was $darkSelectedContrast", darkSelectedContrast >= 4.5)
        assertTrue("Dark unselected chip contrast must meet WCAG AAA (>=7.0), was $darkUnselectedContrast", darkUnselectedContrast >= 7.0)
        assertTrue("Light unselected chip contrast must meet WCAG AAA (>=7.0), was $lightUnselectedContrast", lightUnselectedContrast >= 7.0)

        // Upstream links stay untouched for XLinkTest; FlowLoLo links point cleanly to live KrishnGupta1/flowlolo
        assertEquals("https://github.com/HeliBorg/HeliBoard", Links.GITHUB)
        assertEquals("https://github.com/HeliBorg/HeliBoard/blob/main/LICENSE", Links.LICENSE)
        assertEquals("https://github.com/KrishnGupta1/flowlolo", Links.FLOWLOLO_GITHUB)
        assertEquals("https://github.com/KrishnGupta1/flowlolo/blob/main/LICENSE", Links.FLOWLOLO_LICENSE)
        assertEquals("https://github.com/KrishnGupta1/flowlolo/blob/main/LICENSE-Apache-2.0", Links.FLOWLOLO_APACHE_LICENSE)
        assertEquals("https://github.com/KrishnGupta1/flowlolo/blob/main/LICENSE-CC-BY-SA-4.0", Links.FLOWLOLO_CC_BY_SA_LICENSE)
    }

    private fun wcagContrastRatio(fg: Color, bg: Color): Double {
        val l1 = fg.luminance().toDouble()
        val l2 = bg.luminance().toDouble()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }
}
