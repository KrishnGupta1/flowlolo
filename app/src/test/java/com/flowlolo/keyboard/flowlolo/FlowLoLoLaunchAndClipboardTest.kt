package com.flowlolo.keyboard.flowlolo

import android.content.Context
import androidx.core.content.edit
import com.flowlolo.keyboard.latin.BuildConfig
import com.flowlolo.keyboard.latin.InputAttributes
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.checkVersionUpgrade
import com.flowlolo.keyboard.latin.database.ClipboardDao
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.DeviceProtectedUtils
import com.flowlolo.keyboard.latin.utils.prefs
import com.flowlolo.keyboard.latin.utils.upgradeToolbarPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.concurrent.Callable
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
class FlowLoLoLaunchAndClipboardTest {

    @Test
    fun deviceProtectedPrefs_threadSafe_underParallelAccess() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val pool = Executors.newFixedThreadPool(6)
        try {
            val futures = (1..12).map {
                pool.submit(Callable { DeviceProtectedUtils.getSharedPreferences(ctx) })
            }
            val first = futures.first().get()
            assertNotNull(first)
            futures.forEach { assertSame(first, it.get()) }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun homeActivity_launchesSafelyToResumed() {
        val controller = Robolectric.buildActivity(FlowLoLoHomeActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertFalse(activity.isFinishing)
        assertFalse(activity.isDestroyed)
        controller.pause().stop().destroy()
    }

    @Test
    fun appUpgrade_fromOlderVersionToV230_safeAndEnablesPersistentClipboard() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val p = ctx.prefs()
        p.edit {
            putInt(Settings.PREF_VERSION_CODE, 4400)
            putBoolean("flowlolo_clipboard_v23_upgraded", false)
            putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 10)
        }

        checkVersionUpgrade(ctx)
        upgradeToolbarPrefs(p)

        assertEquals(BuildConfig.VERSION_CODE, p.getInt(Settings.PREF_VERSION_CODE, 0))
        assertTrue(p.getBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, false))
        assertTrue(p.getBoolean(Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST, false))
        assertEquals(121, p.getInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, -1))
    }

    @Test
    fun clipboardDao_retainsClipsPastTenMinutes_andSupportsPinAndDeleteById() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        ctx.prefs().edit(commit = true) {
            putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, true)
            putInt(Settings.PREF_CLIPBOARD_HISTORY_RETENTION_TIME, 121)
            putBoolean(Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST, true)
        }
        Settings.getInstance().loadSettings(
            ctx,
            ctx.resources.configuration.locales[0],
            InputAttributes(null, false, ctx.packageName)
        )

        val dao = ClipboardDao.getInstance(ctx)
        assertNotNull(dao)
        dao!!.clear()

        val now = System.currentTimeMillis()
        dao.addClip(now - 25 * 60_000L, false, "Older clip one")
        dao.addClip(now - 12 * 60_000L, false, "Older clip two")
        dao.addClip(now, false, "Newest clip three")

        // With retention == 121 (> 120), clearOldClips must keep all entries instead of dropping >10m clips
        dao.clearOldClips(now = true)
        assertEquals(3, dao.count())

        val firstId = dao.getAll().first { it.text == "Older clip one" }.id
        val secondId = dao.getAll().first { it.text == "Older clip two" }.id

        dao.togglePinned(firstId)
        assertTrue(dao.get(firstId).isPinned)

        dao.deleteClipById(secondId)
        assertEquals(2, dao.count())
        assertTrue(dao.getAll().none { it.id == secondId })

        dao.clear()
    }

    @Test
    fun buildMetadataAndDefaults_matchV240() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        assertEquals(4700, BuildConfig.VERSION_CODE)
        assertEquals("2.4.0-flowlolo", BuildConfig.VERSION_NAME)
        assertEquals(121, Defaults.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)
        assertEquals("FlowLoLo", Defaults.PREF_SPACE_BAR_TEXT)
        assertTrue(Defaults.PREF_SHOW_EMOJI_KEY)
        assertTrue(Defaults.PREF_ACCENT_SHIFTED_ICON)
        assertTrue(Defaults.PREF_SHOW_POPUP_HINTS)
        assertEquals(3, ctx.resources.getInteger(R.integer.config_clipboard_keyboard_col_count))
    }

    @Test
    fun appUpgrade_fromV230ToV240_appliesSwiftKeyFlowLoLoUiDefaults() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val p = ctx.prefs()
        p.edit(commit = true) {
            putInt(Settings.PREF_VERSION_CODE, 4600)
            putBoolean("flowlolo_ui_v24_upgraded", false)
            putBoolean(Settings.PREF_SHOW_EMOJI_KEY, false)
            putString(Settings.PREF_SPACE_BAR_TEXT, "")
        }

        checkVersionUpgrade(ctx)

        assertTrue(p.getBoolean("flowlolo_ui_v24_upgraded", false))
        assertTrue(p.getBoolean(Settings.PREF_SHOW_EMOJI_KEY, false))
        assertTrue(p.getBoolean(Settings.PREF_SHOW_POPUP_HINTS, false))
        assertTrue(p.getBoolean(Settings.PREF_ACCENT_SHIFTED_ICON, false))
        assertEquals("FlowLoLo", p.getString(Settings.PREF_SPACE_BAR_TEXT, ""))
    }

    @Test
    fun emoticonsAsset_hasIntactKaomojiWithoutBrokenFragments() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val lines = ctx.assets.open("emoji/EMOTICONS.txt").bufferedReader().use { it.readLines() }
            .filter { it.isNotBlank() }
        assertTrue(lines.size >= 30)
        assertTrue(lines.contains("¯\\_(ツ)_/¯"))
        assertTrue(lines.contains("(╯°□°)╯︵┻━┻"))
        assertFalse(lines.contains("(╯°"))
        assertFalse(lines.contains("¯\\_"))
    }

    @Test
    fun functionalKeysBottomRow_placesEmojiBeforeComma() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val json = ctx.assets.open("layouts/functional/functional_keys.json").bufferedReader().use { it.readText() }
        val emojiIdx = json.indexOf("\"label\": \"emoji\"")
        val commaIdx = json.indexOf("\"label\": \"comma\"")
        assertTrue(emojiIdx in 1 until commaIdx)
    }

    @Test
    fun keyboardState_shiftTap_cyclesSwiftKeyOrder() {
        var lastShiftMode = com.flowlolo.keyboard.keyboard.internal.ShiftMode.UNSHIFT
        val noopActions = object : com.flowlolo.keyboard.keyboard.internal.KeyboardState.SwitchActions {
            override fun setAlphabetKeyboard(shiftMode: com.flowlolo.keyboard.keyboard.internal.ShiftMode) {
                lastShiftMode = shiftMode
            }
            override fun setEmojiKeyboard() {}
            override fun setClipboardKeyboard() {}
            override fun setNumpadKeyboard() {}
            override fun setDpadKeyboard() {}
            override fun setSymbolsKeyboard() {}
            override fun setSymbolsShiftedKeyboard() {}
            override fun startDoubleTapShiftKeyTimer() {}
            override fun popDoubleTapShiftKeyTimer(): Boolean = false
            override fun cancelDoubleTapShiftKeyTimer() {}
            override fun setOneHandedModeEnabled(enabled: Boolean) {}
            override fun switchOneHandedMode() {}
            override fun setFloatingKeyboardEnabled(enabled: Boolean) {}
        }
        val state = com.flowlolo.keyboard.keyboard.internal.KeyboardState(noopActions)
        val capFlag = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        state.onLoadKeyboard(capFlag, com.flowlolo.keyboard.latin.utils.RecapitalizeMode.NONE, false)
        assertEquals(com.flowlolo.keyboard.keyboard.internal.ShiftMode.AUTOMATIC, lastShiftMode)

        val shiftCode = com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.SHIFT
        // Sentence start: Abc (AUTOMATIC) -> tap1 abc -> tap2 Abc -> tap3 ABC -> tap4 abc
        state.onPressKey(shiftCode, 1, capFlag, com.flowlolo.keyboard.latin.utils.RecapitalizeMode.NONE)
        state.onReleaseKey(shiftCode, false, capFlag, com.flowlolo.keyboard.latin.utils.RecapitalizeMode.NONE)
        assertEquals(com.flowlolo.keyboard.keyboard.internal.ShiftMode.UNSHIFT, lastShiftMode)

        state.onPressKey(shiftCode, 1, capFlag, com.flowlolo.keyboard.latin.utils.RecapitalizeMode.NONE)
        state.onReleaseKey(shiftCode, false, capFlag, com.flowlolo.keyboard.latin.utils.RecapitalizeMode.NONE)
        assertEquals(com.flowlolo.keyboard.keyboard.internal.ShiftMode.MANUAL, lastShiftMode)

        state.onPressKey(shiftCode, 1, capFlag, com.flowlolo.keyboard.latin.utils.RecapitalizeMode.NONE)
        state.onReleaseKey(shiftCode, false, capFlag, com.flowlolo.keyboard.latin.utils.RecapitalizeMode.NONE)
        assertEquals(com.flowlolo.keyboard.keyboard.internal.ShiftMode.LOCKED, lastShiftMode)

        state.onPressKey(shiftCode, 1, capFlag, com.flowlolo.keyboard.latin.utils.RecapitalizeMode.NONE)
        state.onReleaseKey(shiftCode, false, capFlag, com.flowlolo.keyboard.latin.utils.RecapitalizeMode.NONE)
        assertEquals(com.flowlolo.keyboard.keyboard.internal.ShiftMode.UNSHIFT, lastShiftMode)
    }

    @Test
    fun runtimeAndSystemStt_safeWithoutPermissionOrApiKeys() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        val controller = AndroidSystemSttController(ctx)
        var gotError: String? = null
        controller.startListening(
            languageTag = "en-IN",
            onPartial = {},
            onFinal = {},
            onError = { gotError = it }
        )
        assertNotNull(gotError)

        val runtime = FlowLoLoEngineRuntime.getInstance(ctx)
        runtime.toggleWebSearch()
        assertTrue(runtime.searchUiState.value.visible)
        runtime.closeWebSearch()
        assertFalse(runtime.searchUiState.value.visible)
    }
}
