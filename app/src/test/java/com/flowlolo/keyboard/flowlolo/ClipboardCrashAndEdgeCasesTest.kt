package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.os.UserManager
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.edit
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.flowlolo.keyboard.ShadowInputMethodService
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.keyboard.clipboard.ClipboardAdapter
import com.flowlolo.keyboard.keyboard.clipboard.ClipboardHistoryView
import com.flowlolo.keyboard.keyboard.clipboard.ClipboardLayoutParams
import com.flowlolo.keyboard.keyboard.clipboard.OnKeyEventListener
import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import com.flowlolo.keyboard.latin.ClipboardHistoryEntry
import com.flowlolo.keyboard.latin.InputAttributes
import com.flowlolo.keyboard.latin.LatinIME
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.checkVersionUpgrade
import com.flowlolo.keyboard.latin.common.Constants
import com.flowlolo.keyboard.latin.database.ClipboardDao
import com.flowlolo.keyboard.latin.database.Database
import com.flowlolo.keyboard.latin.define.DebugFlags
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.prefs
import com.flowlolo.keyboard.latin.utils.upgradeToolbarPrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(
    shadows = [
        ShadowInputMethodService::class,
        ShadowLooper::class,
    ]
)
class ClipboardCrashAndEdgeCasesTest {

    private lateinit var ctx: Context
    private lateinit var latinIME: LatinIME
    private lateinit var keyboardSwitcher: KeyboardSwitcher

    private var hostActivity: android.app.Activity? = null

    @Before
    fun setUp() {
        org.robolectric.shadows.ShadowLog.setupLogging()
        org.robolectric.shadows.ShadowLog.stream = System.out
        ctx = RuntimeEnvironment.getApplication()
        ShadowInputMethodService.reset()
        Shadows.shadowOf(ctx.getSystemService(UserManager::class.java)).setUserUnlocked(true)
        ClipboardDao.resetInstanceForTests()
        ctx.prefs().edit(commit = true) {
            putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, true)
            putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 121)
            putBoolean(Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST, true)
            putBoolean(Settings.PREF_CLIPBOARD_USE_FILES, true)
            putInt(Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT, Defaults.PREF_CLIPBOARD_FILES_SIZE_LIMIT)
        }
        Settings.getInstance().loadSettings(
            ctx,
            ctx.resources.configuration.locales[0],
            InputAttributes(null, false, ctx.packageName)
        )
        ClipboardDao.getInstance(ctx)?.clear()

        latinIME = Robolectric.setupService(LatinIME::class.java)
        keyboardSwitcher = KeyboardSwitcher.getInstance()
        val inputRoot = keyboardSwitcher.onCreateInputView(latinIME, true)
        hostActivity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get().apply {
            setContentView(inputRoot)
        }
        keyboardSwitcher.reloadMainKeyboard()
    }

    @After
    fun tearDown() {
        hostActivity = null
        Shadows.shadowOf(ctx.getSystemService(UserManager::class.java)).setUserUnlocked(true)
        ClipboardDao.getInstance(ctx)?.clear()
        ClipboardDao.resetInstanceForTests()
        ShadowInputMethodService.reset()
    }

    @Test
    fun allKeyboardThemes_inflateClipboardViews_withoutAppCompatAttrCrash() {
        val themes = listOf(
            R.style.KeyboardTheme_HoloBase,
            R.style.KeyboardTheme_LXX_Base,
            R.style.KeyboardTheme_LXX_Base_Border,
            R.style.KeyboardTheme_Rounded_Base,
            R.style.KeyboardTheme_Rounded_Base_Border
        )
        themes.forEach { styleId ->
            val themedCtx = ContextThemeWrapper(latinIME, styleId)
            val inflater = LayoutInflater.from(themedCtx)
            val clipView = inflater.inflate(R.layout.clipboard_history_view, null) as ClipboardHistoryView
            assertNotNull("Expected ClipboardHistoryView to inflate for theme $styleId", clipView)

            val recycler = RecyclerView(themedCtx).apply {
                layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
            }
            val itemView = inflater.inflate(R.layout.clipboard_entry_key, recycler, false)
            assertNotNull("Expected clipboard_entry_key to inflate cleanly for theme $styleId", itemView)
        }
    }

    @Test
    fun emptyHistory_openClipboardPasteAndClose_doesNotCrash() {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        runCatching { cm.clearPrimaryClip() }
        latinIME.clipboardHistoryManager.clearHistory()
        assertEquals(0, latinIME.clipboardHistoryManager.getHistorySize())

        // Tap Clipboard icon -> switches to ClipboardHistoryView cleanly
        latinIME.onCodeInput(KeyCode.CLIPBOARD, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        assertTrue(
            "Expected clipboard showing (state=${keyboardSwitcher.keyboardSwitchState}, " +
                "utility=${keyboardSwitcher.isInUtilityEditingMode()}, " +
                "mainVisible=${keyboardSwitcher.mainKeyboardView?.visibility})",
            keyboardSwitcher.isShowingClipboardHistory
        )

        // Tap Paste when both system clipboard and history DB are empty -> safe no-op
        ShadowInputMethodService.text = "keep"
        ShadowInputMethodService.selectionStart = 4
        ShadowInputMethodService.selectionEnd = 4
        latinIME.onCodeInput(KeyCode.CLIPBOARD_PASTE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        assertEquals("keep", ShadowInputMethodService.text)

        // Return to alpha keyboard safely
        latinIME.onCodeInput(KeyCode.ALPHA, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        assertFalse(keyboardSwitcher.isShowingClipboardHistory)
    }

    @Test
    fun veryLongText_oversizedDbRowAndChunkedPaste_survivesWithoutCrash() {
        // 1) Simulate a pre-existing poisoned 2.5MB row inside SQLite that previously crashed CursorWindow
        val db = Database.getInstance(ctx).writableDatabase
        val giantDbString = "Z".repeat(2_500_000)
        db.execSQL(
            "INSERT INTO CLIPBOARD (TIMESTAMP, PINNED, TEXT, FILE, MIME_TYPE) VALUES (?, 0, ?, NULL, NULL)",
            arrayOf<Any>(System.currentTimeMillis(), giantDbString)
        )
        ClipboardDao.resetInstanceForTests()

        val recoveredDao = ClipboardDao.getInstance(ctx)
        assertNotNull(recoveredDao)
        assertTrue(recoveredDao!!.count() >= 1)
        val loaded = recoveredDao.getAll().first()
        assertNotNull(loaded.text)
        assertTrue(loaded.text!!.length <= ClipboardDao.MAX_STORED_CLIP_TEXT_CHARS)

        // 2) Add a 150K clip and bind inside ClipboardAdapter cleanly
        val hugeText = "FlowLoLo-" + "A".repeat(150_000)
        recoveredDao.addClip(System.currentTimeMillis(), false, hugeText)
        val adapter = ClipboardAdapter(ClipboardLayoutParams(latinIME), object : OnKeyEventListener {
            override fun onKeyDown(clipId: Long) {}
            override fun onKeyUp(clipId: Long) {}
        })
        val recycler = RecyclerView(ContextThemeWrapper(latinIME, R.style.KeyboardTheme_LXX_Base)).apply {
            layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
        }
        val holder = adapter.onCreateViewHolder(recycler, 0)
        holder.setContent(recoveredDao.getAll().first())
        val cardText = holder.itemView.findViewById<TextView>(R.id.clipboard_entry_text_content).text.toString()
        assertTrue(cardText.length <= 1001)
        assertTrue(cardText.endsWith("…"))

        // 3) Paste a 12,000-char string via InputLogic chunked paste while mid-word composing
        val pastePayload = "B".repeat(12_000)
        val cm = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("long", pastePayload))
        ShadowInputMethodService.text = "hi "
        ShadowInputMethodService.selectionStart = 3
        ShadowInputMethodService.selectionEnd = 3
        latinIME.onCodeInput(KeyCode.CLIPBOARD_PASTE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        assertEquals("hi $pastePayload", ShadowInputMethodService.text)
    }

    @Test
    fun imageAndUriClips_emptyMimeListMissingFileAndBitmapDecode_neverThrows() {
        val dir = ClipboardDao.resolveClipFilesDir(ctx)
        val imgFile = File(dir, "clip_test_image.png")
        val bmp = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888)
        FileOutputStream(imgFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val validImgEntry = ClipboardHistoryEntry(
            id = 101L,
            timeStamp = System.currentTimeMillis(),
            isPinned = false,
            text = "screenshot",
            filename = imgFile.name,
            mimeTypes = listOf("image/png")
        )
        val iv = ImageView(ctx)
        val tv = TextView(ctx)
        validImgEntry.setImageAndDescription(iv, tv)
        assertNotNull(iv.drawable)

        // Broken DB row: filename non-null (missing on disk) AND emptyList() mimeTypes (old crash!)
        val emptyMimeMissingFileEntry = ClipboardHistoryEntry(
            id = 102L,
            timeStamp = System.currentTimeMillis(),
            isPinned = false,
            text = "missing file",
            filename = "does_not_exist_12345.bin",
            mimeTypes = emptyList()
        )
        emptyMimeMissingFileEntry.setImageAndDescription(iv, tv)
        assertTrue(tv.text.isNotEmpty())
        val contentInfo = emptyMimeMissingFileEntry.getContentInfo(ctx)
        // FileProvider resolves even if file missing or returns null safely without NPE/IndexOutOfBounds
        if (contentInfo != null) {
            assertTrue(contentInfo.description.mimeTypeCount >= 1)
        }

        // Non-existent URI insertion must ignore safely without throwing
        val dao = ClipboardDao.getInstance(ctx)!!
        val before = dao.count()
        dao.addClipUri(
            System.currentTimeMillis(),
            false,
            Uri.parse("content://com.example.nonexistent/bad/1"),
            ClipDescription("bad", arrayOf("image/png")),
            ctx
        )
        assertEquals(before, dao.count())
        imgFile.delete()
    }

    @Test
    fun manyItems_andPinnedItems_pruneOnlyUnpinnedPast30AndBindAll() {
        val dao = ClipboardDao.getInstance(ctx)!!
        val now = System.currentTimeMillis()
        repeat(4) { i ->
            dao.addClip(now - 200_000L + i, pinned = true, text = "Pin #$i")
        }
        repeat(55) { i ->
            dao.addClip(now + i, pinned = false, text = "Clip #$i")
        }
        val all = dao.getAll()
        val pinned = all.filter { it.isPinned }
        val unpinned = all.filter { !it.isPinned }

        assertEquals(4, pinned.size)
        assertEquals(ClipboardDao.MAX_UNPINNED_CLIPS, unpinned.size)
        assertEquals(34, all.size)

        // Open real Clipboard view & switch All <-> Pinned filters cleanly
        latinIME.onCodeInput(KeyCode.CLIPBOARD, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        assertTrue(keyboardSwitcher.isShowingClipboardHistory)
        val clipHistoryView = keyboardSwitcher.visibleKeyboardView as ClipboardHistoryView
        clipHistoryView.findViewById<TextView>(R.id.clipboard_filter_pinned).performClick()
        clipHistoryView.findViewById<TextView>(R.id.clipboard_filter_all).performClick()

        // Clear unpinned leaves pinned items completely untouched
        dao.clearNonPinned()
        assertEquals(4, dao.count())
        assertTrue(dao.getAll().all { it.isPinned })
    }

    @Test
    fun lockedScreen_directBootBlocksDbSafelyAndRecoversOnUnlock() {
        val userManager = ctx.getSystemService(UserManager::class.java)
        Shadows.shadowOf(userManager).setUserUnlocked(false)
        ClipboardDao.resetInstanceForTests()

        // When locked, ClipboardDao must safely return null instead of crashing CE storage
        assertNull(ClipboardDao.getInstance(ctx))

        // Manager & UI calls under lock must never crash
        val cm = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("locked", "while locked"))
        latinIME.clipboardHistoryManager.onPrimaryClipChanged()
        assertNull(latinIME.clipboardHistoryManager.getPrimaryClipIfText())
        assertNull(latinIME.clipboardHistoryManager.getClipboardSuggestionView(EditorInfoWithText(), latinIME.keyboardActionListenerContainerOrNull()))

        // Opening Clipboard while locked must show Clipboard panel gracefully without crashing
        latinIME.onCodeInput(KeyCode.CLIPBOARD, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        assertTrue(keyboardSwitcher.isShowingClipboardHistory)

        // Unlock -> ClipboardDao lazily recovers cleanly
        Shadows.shadowOf(userManager).setUserUnlocked(true)
        latinIME.clipboardHistoryManager.onPrimaryClipChanged()
        val recovered = latinIME.clipboardHistoryManager.getAllHistoryEntries()
        assertTrue(recovered.any { it.text == "while locked" })
    }

    @Test
    fun passwordField_andSensitiveClips_neverRecordToClipboardHistory() {
        val dao = ClipboardDao.getInstance(ctx)!!
        dao.clear()

        // 1) Password field active
        ShadowInputMethodService.currentInputType =
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val cm = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("pwd", "SuperSecret123!"))
        latinIME.clipboardHistoryManager.onPrimaryClipChanged()
        assertEquals(0, dao.count())

        // 2) Sensitive clip flag on normal field (Android 13+ EXTRA_IS_SENSITIVE)
        ShadowInputMethodService.currentInputType = InputType.TYPE_CLASS_TEXT
        val sensitiveDesc = ClipDescription("otp", arrayOf("text/plain")).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            cm.setPrimaryClip(ClipData(sensitiveDesc, ClipData.Item("998877")))
            latinIME.clipboardHistoryManager.onPrimaryClipChanged()
            assertEquals(0, dao.count())
        }

        // Opening Clipboard panel even inside a password field must NOT crash
        ShadowInputMethodService.currentInputType =
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        latinIME.onCodeInput(KeyCode.CLIPBOARD, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        assertTrue(keyboardSwitcher.isShowingClipboardHistory)
    }

    @Test
    fun firstRunAfterUpdate_preservesDbAndToolbarAndReadsCrashReports() {
        val p = ctx.prefs()
        p.edit(commit = true) {
            putInt(Settings.PREF_VERSION_CODE, 4802)
            putBoolean("flowlolo_clipboard_v23_upgraded", false)
            putBoolean("flowlolo_toolbar_v252_pinned", false)
        }
        checkVersionUpgrade(ctx)
        upgradeToolbarPrefs(p)

        assertEquals(4910, p.getInt(Settings.PREF_VERSION_CODE, 0))
        assertTrue(p.getBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, false))
        val pinnedPref = p.getString(Settings.PREF_PINNED_TOOLBAR_KEYS, "").orEmpty()
        assertTrue(pinnedPref.contains("CLIPBOARD:true"))
        assertTrue(pinnedPref.contains("COPY:true"))
        assertTrue(pinnedPref.contains("PASTE:true"))

        // Verify crash report discovery helper reads fresh crash files cleanly for ON_RESUME surfacing
        val crashDir = ctx.getExternalFilesDir(null)
        assertNotNull(crashDir)
        val fakeCrash = File(crashDir!!, "crash_report_test_item40.txt")
        fakeCrash.writeText("java.lang.RuntimeException: simulated clipboard crash")
        try {
            val summary = DebugFlags.readLatestCrashSummary(ctx)
            assertNotNull(summary)
            assertTrue(summary!!.contains("simulated clipboard crash"))
        } finally {
            fakeCrash.delete()
        }
    }

    private fun EditorInfoWithText() = android.view.inputmethod.EditorInfo().apply {
        inputType = InputType.TYPE_CLASS_TEXT
    }

    private fun LatinIME.keyboardActionListenerContainerOrNull() =
        KeyboardSwitcher.getInstance().stripContainer
}
