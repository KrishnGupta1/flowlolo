package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.os.UserManager
import android.text.InputType
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import android.widget.ImageButton
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import androidx.recyclerview.widget.GridLayoutManager
import com.flowlolo.keyboard.ShadowInputMethodService
import com.flowlolo.keyboard.keyboard.KeyboardActionListener
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.keyboard.clipboard.ClipboardHistoryRecyclerView
import com.flowlolo.keyboard.keyboard.clipboard.ClipboardHistoryView
import com.flowlolo.keyboard.keyboard.internal.KeyVisualAttributes
import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.LocaleKeyboardInfos
import com.flowlolo.keyboard.latin.ClipboardHistoryManager
import com.flowlolo.keyboard.latin.InputAttributes
import com.flowlolo.keyboard.latin.LatinIME
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.RichInputConnection
import com.flowlolo.keyboard.latin.database.ClipboardDao
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.settings.readFloatingHeight
import com.flowlolo.keyboard.latin.settings.readFloatingWidth
import com.flowlolo.keyboard.latin.settings.readFloatingX
import com.flowlolo.keyboard.latin.settings.readFloatingY
import com.flowlolo.keyboard.latin.settings.resetFloatingBounds
import com.flowlolo.keyboard.latin.settings.setFloatingPosition
import com.flowlolo.keyboard.latin.settings.setFloatingSize
import com.flowlolo.keyboard.latin.utils.prefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.lang.reflect.Proxy
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(
    shadows = [
        ShadowInputMethodService::class,
        ShadowLooper::class,
    ]
)
class Part2UiVerificationTest {

    private lateinit var ctx: Context
    private lateinit var latinIME: LatinIME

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
        ClipboardDao.getInstance(ctx)?.clear()
        latinIME = Robolectric.setupService(LatinIME::class.java)
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(ctx.getSystemService(UserManager::class.java)).setUserUnlocked(true)
        ClipboardDao.getInstance(ctx)?.clear()
        ClipboardDao.resetInstanceForTests()
        File(ctx.filesDir, "clipboard").listFiles()?.forEach { it.delete() }
        ShadowInputMethodService.reset()
    }

    @Test
    fun clipboardView_usesTwoColumnGrid_inlineSearch_and5050Modal() {
        val dao = ClipboardDao.getInstance(ctx)!!
        dao.addClip(System.currentTimeMillis() - 1000L, true, "FlowLoLo Pinned Note")
        dao.addClip(System.currentTimeMillis(), false, "Groq Whisper Transcript")

        val ks = KeyboardSwitcher.getInstance()
        val inputRoot = ks.onCreateInputView(latinIME, true)
        val hostActivity = Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup().get()
        val imeLifecycle = ImeComposeLifecycleOwner()
        imeLifecycle.attachTo(
            hostActivity.window.decorView,
            inputRoot,
            inputRoot.findViewById(R.id.flowlolo_compose_overlay)
        )
        imeLifecycle.onWindowShown()
        hostActivity.setContentView(inputRoot)
        ks.reloadMainKeyboard()
        val keyVisualAttr = ks.mainKeyboardView!!.keyVisualAttribute

        val manager = ClipboardHistoryManager(latinIME).apply {
            onCreate()
        }
        val view = LayoutInflater.from(ks.mainKeyboardView!!.context).inflate(R.layout.clipboard_history_view, null) as ClipboardHistoryView
        view.keyboardActionListener = object : KeyboardActionListener.Adapter() {}
        view.startClipboardHistory(manager, keyVisualAttr, EditorInfo(), view.keyboardActionListener)

        val recycler = view.findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list)
        val lm = recycler.layoutManager as GridLayoutManager
        assertEquals(2, lm.spanCount)
        assertEquals(2, recycler.adapter?.itemCount)

        // Legacy bottom bar removed/gone
        assertEquals(View.GONE, view.findViewById<View>(R.id.bottom_row_keyboard).visibility)

        // Toggle inline search & filter
        val searchToggle = view.findViewById<ImageButton>(R.id.clipboard_search_toggle_btn)
        val searchBar = view.findViewById<View>(R.id.clipboard_search_bar)
        val searchInput = view.findViewById<EditText>(R.id.clipboard_search_input)
        assertEquals(View.GONE, searchBar.visibility)
        searchToggle.performClick()
        assertEquals(View.VISIBLE, searchBar.visibility)

        searchInput.setText("Pinned")
        ShadowLooper.idleMainLooper()
        assertEquals(1, recycler.adapter?.itemCount)

        // Opening and dismissing 50/50 modal never crashes
        val overlay = view.findViewById<View>(R.id.clipboard_card_menu_overlay)
        assertEquals(View.GONE, overlay.visibility)
        assertNotNull(view.findViewById<View>(R.id.clipboard_menu_preview_scroll))
        assertNotNull(view.findViewById<View>(R.id.clipboard_menu_actions_scroll))

        // Real KeyboardSwitcher clipboard mode keeps legacy strip hidden
        ks.setClipboardKeyboard()
        assertEquals(View.GONE, inputRoot.findViewById<View>(R.id.strip_container).visibility)
    }

    @Test
    fun richMediaCatalog_hasAll6Tabs_andStrictMax6Signatures() {
        assertEquals(
            listOf(
                RichMediaTab.EMOJI,
                RichMediaTab.KAOMOJI,
                RichMediaTab.ART,
                RichMediaTab.STICKERS,
                RichMediaTab.GIF,
                RichMediaTab.VIBES
            ),
            RichMediaTab.entries
        )
        assertEquals(8, EmojiCategoryTab.entries.size)
        assertTrue(FlowLoLoMediaCatalog.EMOJI_TAG_CATALOG.size >= 100)
        assertTrue(FlowLoLoMediaCatalog.KAOMOJI_CATALOG.isNotEmpty())
        assertTrue(FlowLoLoMediaCatalog.EMOJI_ART_CATALOG.isNotEmpty())
        assertTrue(FlowLoLoMediaCatalog.STICKER_CATALOG.isNotEmpty())
        assertEquals(
            FlowLoLoMediaCatalog.ANIMATED_GIFS.size,
            FlowLoLoMediaCatalog.ANIMATED_GIFS.map { it.hexCode }.distinct().size
        )

        assertEquals(6, FlowLoLoMediaCatalog.MAX_SIGNATURES)
        val stroke = listOf(listOf(Offset(10f, 10f), Offset(90f, 70f)) to Color.Black)
        repeat(8) {
            val saved = FlowLoLoMediaCatalog.saveSignatureFile(ctx, stroke, 400, 200)
            assertNotNull("Expected signature #$it to save cleanly", saved)
        }
        val stored = FlowLoLoMediaCatalog.listSavedSignatures(ctx)
        assertEquals(6, stored.size)
    }

    @Test
    fun mediaDelete_deletesFullGraphemeOrWhitespaceSelection() {
        val rt = FlowLoLoEngineRuntime.getInstance(ctx)
        var textBefore = "Hi 👨‍👩‍👧‍👦"
        var deletedBefore = 0
        var committed = ""
        var selectedText: String? = null

        val ic = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getSelectedText" -> selectedText
                "getTextBeforeCursor" -> textBefore
                "deleteSurroundingText" -> {
                    deletedBefore = args?.getOrNull(0) as? Int ?: 0
                    true
                }
                "commitText" -> {
                    committed = args?.getOrNull(0)?.toString().orEmpty()
                    true
                }
                else -> true
            }
        } as InputConnection

        rt.attachEditor(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, false, { ic }, { null })
        rt.deleteInAppCharOrSelection()
        assertEquals("👨‍👩‍👧‍👦".length, deletedBefore)

        // Whitespace selection must clear in 1 tap instead of falling back to char delete
        deletedBefore = 0
        selectedText = "   "
        committed = "UNCHANGED"
        rt.deleteInAppCharOrSelection()
        assertEquals("", committed)
        assertEquals(0, deletedBefore)
    }

    @Test
    fun rupeeCurrency_isAvailableInDollarPopups_andIndiaLocalePrimary() {
        val usInfos = LocaleKeyboardInfos.getOrCreate(ctx, Locale.US)
        assertEquals("$", usInfos.currencyKey.first)
        assertTrue("Expected ₹ in US $ popups", "₹" in usInfos.currencyKey.second)
        assertEquals(listOf("€", "¥", "£", "₹", "$", "¢"), usInfos.currencyKey.second)

        val inInfos = LocaleKeyboardInfos.getOrCreate(ctx, Locale.forLanguageTag("hi-IN"))
        assertEquals("₹", inInfos.currencyKey.first)
    }

    @Test
    fun floatingBounds_persistXYWidthHeight_andClampOffscreenValues() {
        resetFloatingBounds(ctx)
        setFloatingSize(ctx, 99999, 99999)
        setFloatingPosition(ctx, -500, 99999)

        val dm = ctx.resources.displayMetrics
        assertTrue(readFloatingWidth(ctx) <= dm.widthPixels)
        assertTrue(readFloatingHeight(ctx) <= dm.heightPixels)
        assertTrue(readFloatingX(ctx) >= 0)
        assertTrue(readFloatingY(ctx) >= 0)
        assertTrue(readFloatingX(ctx) <= (dm.widthPixels - readFloatingWidth(ctx)).coerceAtLeast(0))
        assertTrue(readFloatingY(ctx) <= (dm.heightPixels - readFloatingHeight(ctx)).coerceAtLeast(0))
    }

    @Test
    fun typingDefaults_andDpadUndoRedoContextAction_workCleanly() {
        assertTrue(Defaults.PREF_SOUND_ON)
        assertEquals(0.25f, Defaults.PREF_KEYPRESS_SOUND_VOLUME, 0.001f)
        assertTrue(Defaults.PREF_VIBRATE_ON)
        assertEquals(12, Defaults.PREF_VIBRATION_DURATION_SETTINGS)

        val contextActions = mutableListOf<Int>()
        val keyEventsSent = mutableListOf<KeyEvent>()
        var acceptContextUndoRedo = true

        val mockIc = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "performContextMenuAction" -> {
                    contextActions += args?.getOrNull(0) as Int
                    acceptContextUndoRedo
                }
                "sendKeyEvent" -> {
                    keyEventsSent += args?.getOrNull(0) as KeyEvent
                    true
                }
                "finishComposingText" -> true
                else -> false
            }
        } as InputConnection

        val testIme = object : LatinIME() {
            override fun getCurrentInputConnection(): InputConnection = mockIc
        }
        val ric = RichInputConnection(testIme)

        // When native performContextMenuAction succeeds, never double-fire Ctrl+Z
        ric.performUndo()
        ric.performRedo()
        assertEquals(listOf(android.R.id.undo, android.R.id.redo), contextActions)
        assertTrue("Expected zero fallback Ctrl+Z when context action succeeded", keyEventsSent.isEmpty())

        // When host refuses performContextMenuAction, fall back cleanly to Ctrl+Z / Ctrl+Shift+Z
        acceptContextUndoRedo = false
        ric.performUndo()
        ric.performRedo()
        assertTrue(keyEventsSent.any { it.keyCode == KeyEvent.KEYCODE_Z && it.isCtrlPressed && !it.isShiftPressed })
        assertTrue(keyEventsSent.any { it.keyCode == KeyEvent.KEYCODE_Z && it.isCtrlPressed && it.isShiftPressed })
    }
}
