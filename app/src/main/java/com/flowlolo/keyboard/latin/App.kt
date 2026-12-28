// SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
package com.flowlolo.keyboard.latin

import android.app.Application
import android.content.Context
import android.os.Build
import com.flowlolo.keyboard.keyboard.emoji.SupportedEmojis
import com.flowlolo.keyboard.latin.define.DebugFlags
import com.flowlolo.keyboard.latin.dictionary.ExpandableDictionaryUtils
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.FoldableUtils
import com.flowlolo.keyboard.latin.utils.LayoutUtilsCustom
import com.flowlolo.keyboard.latin.utils.Log
import com.flowlolo.keyboard.latin.utils.SubtypeSettings
import com.flowlolo.keyboard.latin.utils.prefs
import com.flowlolo.keyboard.latin.utils.upgradeToolbarPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        app = this
        val ctx: Context = this
        runCatching { DebugFlags.init(this) } // needed by several other inits, so do it first

        // Deterministic sequential init prevents multi-thread SharedPreferences/Settings races on cold boot.
        // Every step is guarded so malformed prefs or OEM storage quirks never block launch.
        val sharedPrefs = runCatching { prefs() }.getOrNull()
        runCatching { Defaults.initDynamicDefaults(ctx) }
        runCatching { Settings.init(ctx) }
        runCatching { SubtypeSettings.init(ctx) }
        runCatching { RichInputMethodManager.init(ctx) }
        runCatching { checkVersionUpgrade(ctx) }
        if (sharedPrefs != null) {
            runCatching { upgradeToolbarPrefs(sharedPrefs) }
        }
        runCatching { FoldableUtils.init(ctx) }

        val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        backgroundScope.launch {
            runCatching { transferOldPinnedClips(ctx) } // legacy migration runs off UI thread
        }

        backgroundScope.launch { // do some uncritical work in background for faster startup
            runCatching {
                com.flowlolo.keyboard.flowlolo.FlowLoLoNotifications.ensureChannels(this@App)
                SupportedEmojis.load(this@App)
                ExpandableDictionaryUtils.initUpToDateDicts(this@App)
                LayoutUtilsCustom.removeMissingLayouts(this@App)
                val packageInfo = packageManager.getPackageInfo(packageName, 0)
                val lastUpdateMs = packageInfo.lastUpdateTime
                listOfNotNull(
                    getExternalFilesDir(null),
                    com.flowlolo.keyboard.latin.utils.DeviceProtectedUtils.getFilesDir(this@App)
                ).forEach { dir ->
                    dir.listFiles { f -> f.name.startsWith("crash_report") }?.forEach { file ->
                        if (file.lastModified() < lastUpdateMs) {
                            runCatching { file.delete() }
                        }
                    }
                }
                @Suppress("DEPRECATION")
                Log.i(
                    "startup", "Starting ${applicationInfo.processName} version ${packageInfo.versionName} (${
                        packageInfo.versionCode
                    }) on Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
                )
            }
        }
    }

    companion object {
        // used so JniUtils can access application once
        private var app: App? = null
        fun getApp(): App? {
            val application = app
            app = null
            return application
        }
    }
}
