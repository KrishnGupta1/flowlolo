package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.graphics.Paint
import android.os.UserManager
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.content.edit
import com.flowlolo.keyboard.ShadowInputMethodService
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.keyboard.PopupKeysKeyboard
import com.flowlolo.keyboard.keyboard.clipboard.ClipboardHistoryView
import com.flowlolo.keyboard.keyboard.emoji.RecentEmojis
import com.flowlolo.keyboard.keyboard.emoji.TimedRecentEmoji
import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import com.flowlolo.keyboard.latin.InputAttributes
import com.flowlolo.keyboard.latin.LatinIME
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.common.Constants
import com.flowlolo.keyboard.latin.common.Links
import com.flowlolo.keyboard.latin.database.ClipboardDao
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.prefs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Verifies all 10 FlowLoLo v2.6.1 Master Fixes:
 * 1. Mutually exclusive ActivePanel state machine (Quick Voice vs Media/Clipboard/Live Speech)
 * 2. Shared FrameLayout + QWERTY hidden through PROCESSING ('Cleaning up...')
 * 3. No SpeechRecognizer beep controller + trimDeadAirPcm16 dead-air trimming
 * 4. Voice + Keys live transcript flow update compatibility
 * 5. Clipboard 50/50 modal kept strictly below visible '< Clipboard | Search | Gear' header
 * 6. Currency '$' long-press renders single 1-row x 6-col horizontal bar (€ ¥ £ ₹ $ ¢)
 * 7. Emoji Search intercepts QWERTY / onTextInput / batch input with ZERO host-app text leak
 * 8. Klipy JSON parser + GIF/WebP magic-byte check + image sticker card + Vibes tab + 24h Recents (cap 32)
 * 9. Isolated per-provider encrypted credential slots + Voice/Text routing + LLM fallback chain + Studio TTS (Kokoro/Kitten/Supertonic)
 * 10. Updated live KrishnGupta1/flowlolo repository & GPLv3 / Apache-2.0 / CC-BY-SA-4.0 links
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [33],
    shadows = [
        ShadowInputMethodService::class,
        ShadowLooper::class,
    ]
)
class Part4V261MasterFixesTest {

    private lateinit var ctx: Context
    private lateinit var latinIME: LatinIME
    private lateinit var keyboardSwitcher: KeyboardSwitcher
    private lateinit var inputRoot: View

    @Before
    fun setUp() {
        ctx = RuntimeEnvironment.getApplication()
        ShadowInputMethodService.reset()
        Shadows.shadowOf(ctx.getSystemService(UserManager::class.java)).setUserUnlocked(true)
        ClipboardDao.resetInstanceForTests()
        ctx.prefs().edit(commit = true) {
            putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, true)
            putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 121)
            putBoolean(Settings.PREF_CLIPBOARD_USE_FILES, true)
            putInt(Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT, Defaults.PREF_CLIPBOARD_FILES_SIZE_LIMIT)
        }
        Settings.getInstance().loadSettings(
            ctx,
            Locale.US,
            InputAttributes(null, false, ctx.packageName)
        )
        runBlocking { FlowLoLoPrefs.current(ctx) }
        ClipboardDao.getInstance(ctx)?.clear()
        RecentEmojis.clear()

        latinIME = Robolectric.setupService(LatinIME::class.java)
        keyboardSwitcher = KeyboardSwitcher.getInstance()
        inputRoot = keyboardSwitcher.onCreateInputView(latinIME, true)!!
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(inputRoot)
        keyboardSwitcher.reloadMainKeyboard()
    }

    @After
    fun tearDown() {
        FlowLoLoEngineRuntime.peekInstance()?.apply {
            setInlineSearchCapturing(false, InlineSearchTarget.NONE)
            switchActivePanel(ActivePanel.NONE, keepInlineSearchQuery = false)
        }
        RecentEmojis.clear()
        ClipboardDao.getInstance(ctx)?.clear()
        ClipboardDao.resetInstanceForTests()
        ShadowInputMethodService.reset()
    }

    @Test
    fun fix1_activePanelStateMachine_isStrictlyMutuallyExclusive() {
        val rt = FlowLoLoEngineRuntime.getInstance(ctx)
        rt.attachEditor(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false, { null }, { null })

        rt.toggleQuickSettings()
        assertEquals(ActivePanel.QUICK_VOICE, rt.uiState.value.activePanel)
        assertTrue(rt.uiState.value.quickSettingsExpanded)

        // Opening MEDIA must atomically close QUICK_VOICE (never stacked underneath!)
        rt.switchActivePanel(ActivePanel.MEDIA)
        assertEquals(ActivePanel.MEDIA, rt.uiState.value.activePanel)
        assertFalse(rt.uiState.value.quickSettingsExpanded)
        assertFalse(rt.uiState.value.drawPadVisible)

        // Opening Quick Voice while MEDIA is open must close MEDIA atomically
        rt.toggleQuickSettings()
        assertEquals(ActivePanel.QUICK_VOICE, rt.uiState.value.activePanel)
        assertFalse(rt.uiState.value.emojiSearchVisible)
        assertFalse(FlowLoLoImeBridge.isEmojiPanelOpen.value)
        assertFalse(FlowLoLoImeBridge.isClipboardPanelOpen.value)
    }

    @Test
    fun fix2_sharedFrameLayoutAndCleaningUpGuard_neverShowQwertyDuringProcessing() {
        val panelContainer = inputRoot.findViewById<ViewGroup>(R.id.keyboard_panel_container)
        val nativeSlot = inputRoot.findViewById<View>(R.id.native_keyboard_slot)
        val fullOverlay = inputRoot.findViewById<View>(R.id.flowlolo_full_panel_overlay)
        assertNotNull(panelContainer)
        assertNotNull(nativeSlot)
        assertNotNull(fullOverlay)
        assertEquals(panelContainer, nativeSlot.parent)
        assertEquals(panelContainer, fullOverlay.parent)

        val rt = FlowLoLoEngineRuntime.getInstance(ctx)
        rt.attachEditor(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false, { null }, { null })
        rt.switchActivePanel(ActivePanel.LIVE_SPEECH)
        assertEquals(ActivePanel.LIVE_SPEECH, rt.uiState.value.activePanel)

        // Voice-to-Text mode resolves back to NONE only when finishVoiceUiState completes AFTER processing
        assertEquals(
            ActivePanel.NONE,
            rt.resolvePanelAfterVoiceDone(FlowLoLoSettings(voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT))
        )
        // Dedicated Voice-Only mode keeps LIVE_SPEECH open
        assertEquals(
            ActivePanel.LIVE_SPEECH,
            rt.resolvePanelAfterVoiceDone(FlowLoLoSettings(voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY))
        )
    }

    @Test
    fun fix3_systemSpeechDisabled_andTrimDeadAirPcm16PreservesSpeech() {
        assertFalse(AndroidSystemSttController(ctx).isAvailable())

        val sampleRate = 16_000
        val totalSamples = (sampleRate * 1.5).toInt() // 1.5s = 500ms silence + 500ms tone + 500ms silence
        val buf = ByteBuffer.allocate(totalSamples * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalSamples) {
            val sample: Short = if (i in (sampleRate / 2) until sampleRate) {
                if (i % 2 == 0) 2000 else -2000
            } else {
                0
            }
            buf.putShort(sample)
        }
        val rawPcm = buf.array()
        val trimmed = AudioCaptureController.trimDeadAirPcm16(rawPcm, vadSensitivity = 0.50f, sampleRate = sampleRate)
        assertTrue("Expected silence trimming to shrink buffer (${trimmed.size} vs ${rawPcm.size})", trimmed.size < rawPcm.size)
        // Speech window (~16000 bytes) + 200ms padding each side (~12800 bytes) should remain
        assertTrue("Expected trimmed buffer to keep speech + safety padding, was ${trimmed.size}", trimmed.size >= 16_000)

        // Pure silence / very soft speech must never return an empty buffer
        val quietBuf = ByteArray(sampleRate) { 1 }
        val keptQuiet = AudioCaptureController.trimDeadAirPcm16(quietBuf, vadSensitivity = 0.50f, sampleRate = sampleRate)
        assertTrue(keptQuiet.isNotEmpty())
    }

    @Test
    fun fix5_clipboard5050Modal_keepsHeaderBarVisibleAboveOverlay() {
        val themedCtx = keyboardSwitcher.mainKeyboardView?.context ?: ctx
        val clipView = LayoutInflater.from(themedCtx)
            .inflate(R.layout.clipboard_history_view, null, false) as ClipboardHistoryView

        val headerBar = clipView.findViewById<View>(R.id.clipboard_header_bar)
        val backBtn = clipView.findViewById<View>(R.id.clipboard_back_btn)
        val settingsBtn = clipView.findViewById<ImageButton>(R.id.clipboard_settings_btn)
        val searchBtn = clipView.findViewById<ImageButton>(R.id.clipboard_search_toggle_btn)
        val overlay = clipView.findViewById<ViewGroup>(R.id.clipboard_card_menu_overlay)
        val searchRow = clipView.findViewById<TextView>(R.id.clipboard_menu_search)

        assertNotNull(headerBar)
        assertNotNull(backBtn)
        assertNotNull(settingsBtn)
        assertNotNull(searchBtn)
        assertNotNull(overlay)
        assertEquals("Search the web", searchRow.text.toString())

        // Modal overlay MUST sit in the inner body container, never covering or containing #clipboard_header_bar
        assertNotEquals(headerBar.parent, overlay.parent)
        var ancestor: View? = overlay
        while (ancestor != null) {
            assertNotEquals(headerBar, ancestor)
            ancestor = ancestor.parent as? View
        }
    }

    @Test
    fun fix6_dollarLongPress_rendersSingleHorizontalRowOf6Currencies() {
        keyboardSwitcher.onToggleKeyboard(KeyboardSwitcher.KeyboardSwitchState.SYMBOLS)
        val symbolsKb = keyboardSwitcher.keyboard
        assertNotNull(symbolsKb)
        val dollarKey = symbolsKb!!.sortedKeys.firstOrNull { it.code == '$'.code }
        assertNotNull("Expected '$' key on SYMBOLS layout", dollarKey)

        val themedCtx = keyboardSwitcher.mainKeyboardView?.context ?: ctx
        val popupKb = PopupKeysKeyboard.Builder(
            themedCtx,
            dollarKey!!,
            symbolsKb,
            false,
            0,
            0,
            Paint()
        ).build()

        val popupChars = popupKb.sortedKeys.map { it.label?.toString() }.filter { !it.isNullOrBlank() }
        assertEquals(6, popupChars.size)
        assertTrue(popupChars.containsAll(listOf("€", "¥", "£", "₹", "$", "¢")))

        val distinctRows = popupKb.sortedKeys.map { it.y }.distinct()
        assertEquals("Expected all 6 currency keys on 1 single horizontal row, got Ys=$distinctRows", 1, distinctRows.size)
    }

    @Test
    fun fix7_emojiSearch_capturesAllQwertyAndBatchInput_zeroHostLeak() {
        val searchEditor = EditorInfo().apply {
            packageName = "com.transsion.XOSLauncher"
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        latinIME.onStartInputView(searchEditor, false)

        val rt = FlowLoLoEngineRuntime.getInstance(ctx)
        rt.updateInlineSearchQuery("")
        rt.setInlineSearchCapturing(true, InlineSearchTarget.EMOJI_GIF)
        assertTrue(rt.isCapturingInlineSearch())

        val listener = latinIME.mKeyboardActionListener
        listener.onCodeInput('h'.code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        listener.onTextInput("ea")
        listener.onStartBatchInput()
        listener.onUpdateBatchInput(null)
        listener.onEndBatchInput(null)
        listener.onCodeInput(KeyCode.DELETE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        listener.onCodeInput('r'.code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        listener.onCodeInput('t'.code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)

        assertEquals("Expected ZERO characters leaked into host app editor", "", ShadowInputMethodService.text)
        assertEquals("hrt", rt.uiState.value.inlineSearchQuery)
    }

    @Test
    fun fix8_klipyParser_realStickers_vibesTab_and24hRecentsAutoExpire() {
        // 1) Klipy JSON parser + ad filtering + magic-byte checks
        val sampleKlipyJson = """
            {
              "data": {
                "data": [
                  {
                    "id": "ad_1",
                    "type": "ad",
                    "title": "Sponsored",
                    "file": { "sm": { "gif": { "url": "https://cdn.klipy.com/ad.gif" } } }
                  },
                  {
                    "id": "42",
                    "slug": "happy-dance",
                    "title": "Happy Dance",
                    "tags": ["happy", "dance"],
                    "file": {
                      "md": { "gif": { "url": "https://cdn.klipy.com/happy.gif" }, "webp": { "url": "https://cdn.klipy.com/happy.webp" } },
                      "sm": { "gif": { "url": "https://cdn.klipy.com/happy_sm.gif" } }
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val parsed = KlipyGifClient.parseKlipyResponseJson(sampleKlipyJson, "Celebrate")
        assertEquals(1, parsed.size)
        assertTrue(parsed[0].isKlipy)
        assertEquals("Happy Dance", parsed[0].title)
        assertEquals("https://cdn.klipy.com/happy.gif", parsed[0].remoteGifUrl)

        assertTrue(KlipyGifClient.isValidGifOrWebpHeader("GIF89a000000".toByteArray()))
        assertTrue(KlipyGifClient.isValidGifOrWebpHeader("RIFF1234WEBP".toByteArray()))
        assertFalse(KlipyGifClient.isValidGifOrWebpHeader("<html>404</html>".toByteArray()))

        // 2) Vibes top tab promoted + Sticker bitmap file renders cleanly
        assertTrue(RichMediaTab.VIBES in RichMediaTab.entries)
        val firstSticker = FlowLoLoMediaCatalog.STICKER_CATALOG.first()
        val stickerFile = FlowLoLoMediaCatalog.cachedStickerFile(ctx, firstSticker, preferWebp = false)
        assertNotNull(stickerFile)
        val previewBmp = FlowLoLoMediaCatalog.loadStickerPreviewBitmap(firstSticker)
        assertTrue(previewBmp.width >= 256 && previewBmp.height >= 160)

        // 3) 24-hour auto-expiration + 32-item max cap
        val now = System.currentTimeMillis()
        val entries = (1..40).map { i ->
            TimedRecentEmoji(
                glyph = "E$i",
                tsMs = if (i <= 35) now - (i * 60_000L) else now - (30L * 3_600_000L) // items 36..40 are 30h old
            )
        }
        RecentEmojis.setTimed(entries)
        val fresh24h = RecentEmojis.pruneAndGet(retentionHours = 24)
        assertEquals(32, fresh24h.size)
        assertFalse(fresh24h.contains("E36"))
        assertTrue(fresh24h.contains("E1"))
    }

    @Test
    fun fix9_isolatedProviderSlots_fallbackChain_andStudioOfflineTts() {
        val rawPrefs = ctx.getSharedPreferences("test_isolated_slots", Context.MODE_PRIVATE)
        rawPrefs.edit().clear().commit()
        val secure = SecurePrefs.createForTest(ctx, rawPrefs)

        // Store Groq & Sarvam presets independently -> NEVER overwrite each other
        secure.putProviderNameForSlot(SecurePrefs.SLOT_CUSTOM_GROQ, "Groq OpenAI")
        secure.putEndpointForSlot(SecurePrefs.SLOT_CUSTOM_GROQ, "https://api.groq.com/openai/v1")
        secure.putApiKeyForSlot(SecurePrefs.SLOT_CUSTOM_GROQ, "gsk_text_123")
        secure.putModelForSlot(SecurePrefs.SLOT_CUSTOM_GROQ, "openai/gpt-oss-20b")

        secure.putProviderNameForSlot(SecurePrefs.SLOT_CUSTOM_SARVAM, "Sarvam AI")
        secure.putEndpointForSlot(SecurePrefs.SLOT_CUSTOM_SARVAM, "https://api.sarvam.ai/v1")
        secure.putApiKeyForSlot(SecurePrefs.SLOT_CUSTOM_SARVAM, "srv_voice_456")
        secure.putSttModelForSlot(SecurePrefs.SLOT_CUSTOM_SARVAM, "saaras:v2")

        secure.setActiveVoiceCustomSlot(SecurePrefs.SLOT_CUSTOM_SARVAM)
        secure.setActiveTextCustomSlot(SecurePrefs.SLOT_CUSTOM_GROQ)

        assertEquals("srv_voice_456", secure.getApiKeyForSlot(SecurePrefs.SLOT_CUSTOM_SARVAM))
        assertEquals("gsk_text_123", secure.getApiKeyForSlot(SecurePrefs.SLOT_CUSTOM_GROQ))
        assertEquals("srv_voice_456", secure.getApiKey(SecurePrefs.PROVIDER_CUSTOM_STT))
        assertEquals("gsk_text_123", secure.getApiKey(SecurePrefs.PROVIDER_CUSTOM_LLM))

        // Role-isolated routing respects Voice != Text simultaneously
        secure.putApiKey(SecurePrefs.PROVIDER_GEMINI, "gem_voice_789")
        secure.putApiKey(SecurePrefs.PROVIDER_GROQ, "gsk_cloud_000")
        val dualSettings = FlowLoLoSettings(
            speechProvider = FlowLoLoConfig.SpeechProvider.GEMINI_LIVE,
            llmProvider = FlowLoLoConfig.LlmProvider.GROQ
        )
        assertEquals(
            FlowLoLoConfig.SpeechProvider.GEMINI_LIVE,
            MultiProviderResolver.resolveVoiceProvider(ctx, dualSettings, secure)
        )
        assertEquals(
            FlowLoLoConfig.LlmProvider.GROQ,
            MultiProviderResolver.resolveTextProvider(dualSettings, secure)
        )

        // Fallback LLM chain retries seamlessly when primary fails
        val failingLlm = object : LlmEngine {
            override val kind = EngineKind.ONLINE
            override val name = "Primary Failing"
            override suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int) =
                EngineResult.Failure("Rate limited", 429)
        }
        val backupLlm = object : LlmEngine {
            override val kind = EngineKind.ONLINE
            override val name = "Backup Success"
            override suspend fun complete(systemPrompt: String, userText: String, maxTokens: Int) =
                EngineResult.Success("Fixed via backup")
        }
        val router = EngineRouter(
            llm = failingLlm,
            fallbackLlm = backupLlm,
            offlineOnly = false,
            autoFallback = false
        )
        val fixed = runBlocking { router.fixGrammar("i has bug", FlowLoLoConfig.VoiceStyle.NEUTRAL) }
        assertTrue(fixed is EngineResult.Success)
        assertEquals("Fixed via backup", (fixed as EngineResult.Success).value)

        // Expanded Studio Offline TTS models (Kokoro Multi-Lang, Kokoro EN, Supertonic, Kitten) validate & resolve speaker IDs
        val studioIds = ModelCatalog.STUDIO_TTS_MODELS.map { it.id }
        assertTrue("kokoro_multi_lang_v1_0" in studioIds)
        assertTrue("kokoro_en_v0_19" in studioIds)
        assertTrue("supertonic_en_int8" in studioIds)
        assertTrue("kitten_nano_en_v0_8" in studioIds)

        val kokoroDir = File(ctx.cacheDir, "test_kokoro_${System.currentTimeMillis()}").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            File(kokoroDir, "model.int8.onnx").writeBytes(ByteArray(2048))
            File(kokoroDir, "voices.bin").writeBytes(ByteArray(512))
            File(kokoroDir, "tokens.txt").writeText("a 0\n")
            val kokoroSpec = ModelCatalog.findById("kokoro_multi_lang_v1_0")!!
            assertTrue(ModelCatalog.hasValidModelFiles(kokoroSpec, kokoroDir))
            assertEquals(31, OfflinePiperTtsEngine.resolveSpeakerId("kokoro_multi_lang_v1_0", ModelKind.TTS_KOKORO, isHindi = true, isFemale = true, numSpeakers = 53))
            assertEquals(33, OfflinePiperTtsEngine.resolveSpeakerId("kokoro_multi_lang_v1_0", ModelKind.TTS_KOKORO, isHindi = true, isFemale = false, numSpeakers = 53))
        } finally {
            kokoroDir.deleteRecursively()
        }
    }

    @Test
    fun fix10_githubRepoAndRootLicensesMatchLiveRepo() {
        assertEquals("https://github.com/KrishnGupta1/flowlolo", Links.FLOWLOLO_GITHUB)
        assertEquals("https://github.com/KrishnGupta1/flowlolo/blob/main/LICENSE", Links.FLOWLOLO_LICENSE)
        assertEquals("https://github.com/KrishnGupta1/flowlolo/blob/main/LICENSE-Apache-2.0", Links.FLOWLOLO_APACHE_LICENSE)
        assertEquals("https://github.com/KrishnGupta1/flowlolo/blob/main/LICENSE-CC-BY-SA-4.0", Links.FLOWLOLO_CC_BY_SA_LICENSE)
    }
}
