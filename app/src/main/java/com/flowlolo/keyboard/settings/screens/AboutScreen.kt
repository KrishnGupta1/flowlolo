// SPDX-License-Identifier: GPL-3.0-only
package com.flowlolo.keyboard.settings.screens

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.text.method.LinkMovementMethod
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.net.toUri
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig
import com.flowlolo.keyboard.latin.BuildConfig
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.common.Links
import com.flowlolo.keyboard.latin.settings.DebugSettings
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.utils.Log
import com.flowlolo.keyboard.latin.utils.SpannableStringUtils
import com.flowlolo.keyboard.latin.utils.getActivity
import com.flowlolo.keyboard.latin.utils.prefs
import com.flowlolo.keyboard.settings.SettingsContainer
import com.flowlolo.keyboard.settings.SettingsWithoutKey
import com.flowlolo.keyboard.settings.Setting
import com.flowlolo.keyboard.settings.preferences.Preference
import com.flowlolo.keyboard.settings.SearchSettingsScreen
import com.flowlolo.keyboard.settings.SettingsActivity
import com.flowlolo.keyboard.latin.utils.Theme
import com.flowlolo.keyboard.latin.utils.previewDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import androidx.core.content.edit
import com.flowlolo.keyboard.latin.utils.IntentUtils
import java.util.Locale

@Composable
fun AboutScreen(
    onClickBack: () -> Unit,
) {
    val items = listOf(
        SettingsWithoutKey.APP,
        SettingsWithoutKey.VERSION,
        SettingsWithoutKey.LICENSE,
        SettingsWithoutKey.HIDDEN_FEATURES,
        SettingsWithoutKey.GITHUB_WIKI,
        SettingsWithoutKey.COMMUNITY_LINKS,
        SettingsWithoutKey.GITHUB,
        SettingsWithoutKey.SAVE_LOG,
    )
    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_about),
        settings = items
    )
}

fun createAboutSettings(context: Context) = listOf(
    Setting(context, SettingsWithoutKey.APP, R.string.english_ime_name, R.string.app_slogan) {
        Preference(
            name = it.title,
            description = "Privacy-first Hindi, Hinglish & English AI keyboard built on HeliBoard, Sherpa-ONNX, Piper TTS & Noto Emoji",
            onClick = { },
            icon = R.mipmap.ic_launcher_round
        )
    },
    Setting(context, SettingsWithoutKey.VERSION, R.string.version) {
        var count by rememberSaveable { mutableIntStateOf(0) }
        val ctx = LocalContext.current
        val prefs = ctx.prefs()
        Preference(
            name = it.title,
            description = stringResource(R.string.version_text, BuildConfig.VERSION_NAME),
            onClick = {
                if (prefs.getBoolean(DebugSettings.PREF_SHOW_DEBUG_SETTINGS, Defaults.PREF_SHOW_DEBUG_SETTINGS) || BuildConfig.DEBUG)
                    return@Preference
                count++
                if (count < 5) return@Preference
                prefs.edit { putBoolean(DebugSettings.PREF_SHOW_DEBUG_SETTINGS, true) }
                Toast.makeText(ctx, R.string.prefs_debug_settings_enabled, Toast.LENGTH_LONG).show()
            },
            icon = R.drawable.ic_settings_about_version
        )
    },
    Setting(context, SettingsWithoutKey.LICENSE, R.string.license, R.string.gnu_gpl) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = "GNU GPL v3.0 · Apache 2.0 · CC-BY-SA-4.0",
            onClick = {
                val html = buildString {
                    append("FlowLoLo includes open-source code and assets under three root license files:<br/><br/>")
                    append("• <a href=\"${Links.FLOWLOLO_LICENSE}\">GNU GPL v3.0 (LICENSE)</a><br/>")
                    append("• <a href=\"${Links.FLOWLOLO_APACHE_LICENSE}\">Apache License 2.0 (LICENSE-Apache-2.0)</a><br/>")
                    append("• <a href=\"${Links.FLOWLOLO_CC_BY_SA_LICENSE}\">CC-BY-SA-4.0 (LICENSE-CC-BY-SA-4.0)</a><br/><br/>")
                    append("Attributions:<br/>")
                    append("• <b>HeliBoard</b> (AOSP / OpenBoard fork, GPL-3.0-only)<br/>")
                    append("• <b>Sherpa-ONNX</b> (Apache-2.0)<br/>")
                    append("• <b>Piper TTS</b> (MIT)<br/>")
                    append("• <b>Noto Emoji</b> (Apache-2.0 / CC-BY-4.0)<br/><br/>")
                    append("Repository: <a href=\"${Links.FLOWLOLO_GITHUB}\">${Links.FLOWLOLO_GITHUB}</a>")
                }
                val dialog = AlertDialog.Builder(ctx)
                    .setIcon(R.drawable.ic_settings_about_license)
                    .setTitle(R.string.license)
                    .setMessage(SpannableStringUtils.fromHtml(html))
                    .setPositiveButton(R.string.dialog_close, null)
                    .setNeutralButton(R.string.gnu_gpl) { _, _ ->
                        val intent = Intent(Intent.ACTION_VIEW, Links.FLOWLOLO_LICENSE.toUri())
                        runCatching { ctx.startActivity(intent) }
                    }
                    .create()
                dialog.show()
                (dialog.findViewById<View>(android.R.id.message) as? TextView)?.movementMethod =
                    LinkMovementMethod.getInstance()
            },
            icon = R.drawable.ic_settings_about_license
        )
    },
    Setting(context, SettingsWithoutKey.HIDDEN_FEATURES, R.string.hidden_features_title, R.string.hidden_features_summary) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = it.description,
            onClick = {
                // Compose dialogs are in a rather sad state. They don't understand HTML, and don't scroll without customization.
                // this should be re-done in compose, but... bah
                val link = ("<a href=\"https://developer.android.com/reference/android/content/Context#createDeviceProtectedStorageContext()\">"
                        + ctx.getString(R.string.hidden_features_text) + "</a>")
                val message = ctx.getString(R.string.hidden_features_message, link)
                val dialogMessage = SpannableStringUtils.fromHtml(message)
                val builder = AlertDialog.Builder(ctx)
                    .setIcon(R.drawable.ic_settings_about_hidden_features)
                    .setTitle(R.string.hidden_features_title)
                    .setMessage(dialogMessage)
                    .setPositiveButton(R.string.dialog_close, null)
                    .create()
                builder.show()
                (builder.findViewById<View>(android.R.id.message) as TextView).movementMethod = LinkMovementMethod.getInstance()
            },
            icon = R.drawable.ic_settings_about_hidden_features
        )
    },
    Setting(context, SettingsWithoutKey.GITHUB_WIKI, R.string.about_wiki_link, R.string.about_wiki_link_description) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = it.description,
            onClick = {
                val intent = Intent()
                intent.data = Links.WIKI_URL.toUri()
                intent.action = Intent.ACTION_VIEW
                runCatching { ctx.startActivity(intent) }
            },
            icon = R.drawable.ic_settings_about_wiki
        )
    },
    Setting(context, SettingsWithoutKey.COMMUNITY_LINKS, R.string.about_community_links, R.string.about_community_links_description) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = "FlowLoLo WhatsApp Community Group",
            onClick = {
                val intent = Intent()
                intent.data = FlowLoLoConfig.RK_WHATSAPP_GROUP_URL.toUri()
                intent.action = Intent.ACTION_VIEW
                runCatching { ctx.startActivity(intent) }
            },
            icon = R.drawable.ic_settings_about_community
        )
     },
    Setting(context, SettingsWithoutKey.GITHUB, R.string.about_github_link) {
        val ctx = LocalContext.current
        Preference(
            name = it.title,
            description = Links.FLOWLOLO_GITHUB,
            onClick = {
                val intent = Intent()
                intent.data = Links.FLOWLOLO_GITHUB.toUri()
                intent.action = Intent.ACTION_VIEW
                runCatching { ctx.startActivity(intent) }
            },
            icon = R.drawable.ic_settings_about_github
        )
    },
    Setting(context, SettingsWithoutKey.SAVE_LOG, R.string.save_log) { setting ->
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
            val uri = result.data?.data ?: return@rememberLauncherForActivityResult
            scope.launch(Dispatchers.IO) {
                ctx.getActivity()?.contentResolver?.openOutputStream(uri)?.use { os ->
                    os.writer().use { writer ->
                        val logcat = Runtime.getRuntime().exec("logcat -d -b all *:W").inputStream.use { it.reader().readText() }
                        val internal = Log.getLog().joinToString("\n")
                        writer.write(logcat + "\n\n" + internal)
                    }
                }
            }
        }
        Preference(
            name = setting.title,
            description = setting.description,
            onClick = {
                val date = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Calendar.getInstance().time)
                val intent = IntentUtils.getResolvableTypeIntent(ctx, "text/plain")
                    .setAction(Intent.ACTION_CREATE_DOCUMENT)
                    .putExtra(
                        Intent.EXTRA_TITLE,
                        ctx.getString(R.string.english_ime_name)
                            .replace(" ", "_") + "_log_$date.txt"
                    )
                launcher.launch(intent)
            },
            icon = R.drawable.ic_settings_about_log
        )
    },
)

@Preview
@Composable
private fun Preview() {
    SettingsActivity.settingsContainer = SettingsContainer(LocalContext.current)
    Theme(previewDark) {
        Surface {
            AboutScreen {  }
        }
    }
}
