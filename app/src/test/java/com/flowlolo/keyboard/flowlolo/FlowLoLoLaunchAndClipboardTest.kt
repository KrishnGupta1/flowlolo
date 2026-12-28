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
    fun buildMetadataAndClipboardDefaults_matchV230() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        assertEquals(4600, BuildConfig.VERSION_CODE)
        assertEquals("2.3.0-flowlolo", BuildConfig.VERSION_NAME)
        assertEquals(121, Defaults.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)
        assertEquals(3, ctx.resources.getInteger(R.integer.config_clipboard_keyboard_col_count))
    }
}
