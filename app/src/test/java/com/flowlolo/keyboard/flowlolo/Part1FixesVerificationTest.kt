package com.flowlolo.keyboard.flowlolo

import android.content.ClipboardManager
import android.content.Context
import android.os.UserManager
import android.speech.tts.Voice
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.core.content.edit
import androidx.core.view.isGone
import com.flowlolo.keyboard.ShadowInputMethodService
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import com.flowlolo.keyboard.latin.InputAttributes
import com.flowlolo.keyboard.latin.LatinIME
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.common.Constants
import com.flowlolo.keyboard.latin.database.ClipboardDao
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.prefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class Part1FixesVerificationTest {

    private lateinit var ctx: Context
    private lateinit var latinIME: LatinIME
    private lateinit var keyboardSwitcher: KeyboardSwitcher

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
            ctx.resources.configuration.locales[0],
            InputAttributes(null, false, ctx.packageName)
        )
        ClipboardDao.getInstance(ctx)?.clear()

        latinIME = Robolectric.setupService(LatinIME::class.java)
        keyboardSwitcher = KeyboardSwitcher.getInstance()
        val inputRoot = keyboardSwitcher.onCreateInputView(latinIME, true)
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(inputRoot)
        keyboardSwitcher.reloadMainKeyboard()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(ctx.getSystemService(UserManager::class.java)).setUserUnlocked(true)
        ClipboardDao.getInstance(ctx)?.clear()
        ClipboardDao.resetInstanceForTests()
        ShadowInputMethodService.reset()
    }

    @Test
    fun launcherSearchTyping_commitsOnlyLettersWithoutActionOrTouchLeak() {
        val searchEditor = EditorInfo().apply {
            packageName = "com.transsion.XOSLauncher"
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        ShadowInputMethodService.currentInputType = searchEditor.inputType
        latinIME.onStartInputView(searchEditor, false)

        // Note: ShadowInputMethodService.performEditorAction throws NotImplementedError if ever invoked,
        // so typing every launcher-matching letter proves performEditorAction is never called prematurely.
        listOf('t', 'y', 'o', 's', 'f', 'g', 'c', 'q').forEach { ch ->
            latinIME.onCodeInput(ch.code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        }

        assertEquals("tyosfgcq", ShadowInputMethodService.text)

        val root = keyboardSwitcher.wrapperView?.parent?.parent as? View
        val frame = root?.findViewById<View>(R.id.main_keyboard_frame)
        if (root != null && frame != null) {
            frame.layout(0, 400, 1080, 1000)
            root.layout(0, 0, 1080, 1000)
            val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 50f, 450f, 0)
            assertTrue("Expected InputView to consume touch inside mainKeyboardFrame", root.onTouchEvent(down))
            down.recycle()
        }
    }

    @Test
    fun exitingVoiceOnlyAndRestoringKeyboard_neverCollapsesTo48dpStrip() {
        val wrapper = keyboardSwitcher.wrapperView!!
        val mainKb = keyboardSwitcher.mainKeyboardView!!

        keyboardSwitcher.setVoiceOnlyKeyboardHidden(true)
        assertTrue(wrapper.isGone)

        // Even from symbols-shifted state, exiting Voice-Only must fully restore wrapper + mainKeyboardView
        keyboardSwitcher.onToggleKeyboard(KeyboardSwitcher.KeyboardSwitchState.SYMBOLS_SHIFTED)
        keyboardSwitcher.setVoiceOnlyKeyboardHidden(false)
        assertFalse(wrapper.isGone)
        assertFalse(mainKb.isGone)

        keyboardSwitcher.setVoiceOnlyKeyboardHidden(true)
        keyboardSwitcher.restoreMainKeyboard()
        assertFalse(wrapper.isGone)
        assertFalse(mainKb.isGone)
    }

    @Test
    fun dispatchEnterOrAction_submitsSearchInSingleLineAndInsertsNewlineInMultiline() {
        val rt = FlowLoLoEngineRuntime.getInstance(ctx)
        var actionPerformed = -1
        val committed = mutableListOf<String>()
        var currentEditor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        val ic = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "performEditorAction" -> {
                    actionPerformed = args?.getOrNull(0) as? Int ?: -1
                    true
                }
                "commitText" -> {
                    committed += args?.getOrNull(0)?.toString().orEmpty()
                    true
                }
                "finishComposingText" -> true
                else -> false
            }
        } as InputConnection

        rt.attachEditor(currentEditor, false, { ic }, { currentEditor })
        rt.dispatchEnterOrAction()
        assertEquals(EditorInfo.IME_ACTION_SEARCH, actionPerformed)
        assertTrue(committed.isEmpty())

        actionPerformed = -1
        currentEditor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_ACTION_SEND
        }
        rt.attachEditor(currentEditor, false, { ic }, { currentEditor })
        rt.dispatchEnterOrAction()
        assertEquals(-1, actionPerformed)
        assertEquals(listOf("\n"), committed)
    }

    @Test
    fun androidTtsGenderHelper_picksExpectedGoogleFemaleAndMaleVoices() {
        val engine = AndroidSystemTtsEngine(ctx) { FlowLoLoPrefs.snapshot.value }
        val hiFemale = Voice("hi-in-x-hie-local", Locale.forLanguageTag("hi-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val hiMale = Voice("hi-in-x-hid-local", Locale.forLanguageTag("hi-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val enFemale = Voice("en-in-x-ene-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        val enMale = Voice("en-in-x-end-local", Locale.forLanguageTag("en-IN"), Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())

        val method = AndroidSystemTtsEngine::class.java.getDeclaredMethod("voiceMatchesGender", Voice::class.java, Boolean::class.javaPrimitiveType)
        method.isAccessible = true

        assertTrue(method.invoke(engine, hiFemale, true) as Boolean)
        assertFalse(method.invoke(engine, hiFemale, false) as Boolean)
        assertTrue(method.invoke(engine, hiMale, false) as Boolean)
        assertFalse(method.invoke(engine, hiMale, true) as Boolean)

        assertTrue(method.invoke(engine, enFemale, true) as Boolean)
        assertFalse(method.invoke(engine, enFemale, false) as Boolean)
        assertTrue(method.invoke(engine, enMale, false) as Boolean)
        assertFalse(method.invoke(engine, enMale, true) as Boolean)
    }

    @Test
    fun wavValidationAndReactiveModelDelete_workCleanly() {
        val validWav = AudioCaptureController.createWavTempFile(ctx, "test_ok", ByteArray(3200) { 1 })
        assertTrue(AudioCaptureController.isValidPcm16MonoWav(validWav))
        validWav.delete()

        val corruptWav = File(ctx.cacheDir, "bad_test.wav").apply { writeText("<html>error</html>") }
        assertFalse(AudioCaptureController.isValidPcm16MonoWav(corruptWav))
        corruptWav.delete()

        val modelId = "piper_hi_priyamvada"
        val dir = ModelCatalog.modelDir(ctx, modelId)!!
        dir.mkdirs()
        val onnx = File(dir, "hi_IN-priyamvada-medium.onnx").apply { writeBytes(ByteArray(2048) { 7 }) }
        File(dir, "hi_IN-priyamvada-medium.onnx.json").writeText("{}")
        File(dir, "tokens.txt").writeText("a 0\n")
        File(dir, ModelCatalog.VERIFIED_MARKER).writeText("id=$modelId\nsha256=abc\n")
        assertTrue(onnx.exists())

        val before = ModelCatalog.refreshInstalledModels(ctx)
        assertTrue(modelId in before)

        assertTrue(ModelCatalog.deleteModel(ctx, modelId))
        assertFalse(ModelCatalog.isInstalled(ctx, modelId))
        assertFalse(modelId in ModelCatalog.installedModelIds.value)
    }

    @Test
    fun paste_finishesComposing_fallsBackToDao_andInsertsLongTextCleanly() {
        val longText = "B".repeat(6500)
        val dao = ClipboardDao.getInstance(ctx)!!
        dao.clear()
        dao.addClip(System.currentTimeMillis(), false, longText)

        // Ensure system ClipboardManager has no primary text so paste recovers from ClipboardDao
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        runCatching { cm.clearPrimaryClip() }

        val editor = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
        latinIME.onStartInputView(editor, false)

        latinIME.onCodeInput('h'.code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        assertTrue(ShadowInputMethodService.composingStart >= 0)

        latinIME.onCodeInput(KeyCode.CLIPBOARD_PASTE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)

        assertEquals(-1, ShadowInputMethodService.composingStart)
        assertEquals("h$longText", ShadowInputMethodService.text)
    }
}
