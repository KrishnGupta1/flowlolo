package com.flowlolo.keyboard.flowlolo

import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.latin.LatinIME
import com.flowlolo.keyboard.latin.R
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Clean Java-callable bridge connecting LatinIME (Java) & KeyboardSwitcher (Kotlin)
 * to FlowLoLoEngineRuntime and FlowLoLoImeOverlay Compose host.
 */
object FlowLoLoImeBridge {

    private var lifecycleOwner: ImeComposeLifecycleOwner? = null
    val isEmojiPanelOpen = MutableStateFlow(false)

    @JvmStatic
    fun setEmojiPanelOpen(open: Boolean) {
        isEmojiPanelOpen.value = open
    }

    @JvmStatic
    fun attachOverlay(ime: LatinIME, rootView: View) {
        if ("robolectric".equals(Build.FINGERPRINT, ignoreCase = true)) return
        val composeView = rootView.findViewById<ComposeView>(R.id.flowlolo_compose_overlay) ?: return
        val owner = ImeComposeLifecycleOwner()
        lifecycleOwner?.onDestroy()
        lifecycleOwner = owner

        val decorView = ime.window?.window?.decorView
        owner.attachTo(decorView, composeView)

        val runtime = FlowLoLoEngineRuntime.getInstance(ime)
        val isDark = (ime.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val themePreset = FlowLoLoPrefs.snapshot.value.themePreset
        val useDarkSurface = when (themePreset) {
            FlowLoLoConfig.KeyboardThemePreset.MINT_GLASS -> false
            FlowLoLoConfig.KeyboardThemePreset.DEEP_INDIGO -> true
            FlowLoLoConfig.KeyboardThemePreset.AUTO -> isDark
        }

        composeView.setContent {
            val showingEmoji by isEmojiPanelOpen.collectAsState()
            FlowLoLoImeOverlay(
                runtime = runtime,
                isDarkSurface = useDarkSurface,
                isShowingEmojiView = showingEmoji,
                onInsertEmoji = { emoji -> ime.onTextInput(emoji) },
                onSwitchVoiceOnlyUi = { voiceOnly ->
                    KeyboardSwitcher.getInstance().setVoiceOnlyKeyboardHidden(voiceOnly)
                }
            )
        }
    }

    @JvmStatic
    fun onStartInputView(ime: LatinIME, editorInfo: EditorInfo?, isIncognito: Boolean) {
        val runtime = FlowLoLoEngineRuntime.getInstance(ime)
        runtime.attachEditor(
            editorInfo = editorInfo,
            globalIncognito = isIncognito,
            icProvider = { ime.currentInputConnection },
            editorInfoProvider = { ime.currentInputEditorInfo }
        )
        val isVoiceOnly = FlowLoLoPrefs.snapshot.value.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY
        KeyboardSwitcher.getInstance().setVoiceOnlyKeyboardHidden(isVoiceOnly)
    }

    @JvmStatic
    fun onWindowShown(ime: LatinIME) {
        lifecycleOwner?.onWindowShown()
    }

    @JvmStatic
    fun onWindowHidden(ime: LatinIME) {
        lifecycleOwner?.onWindowHidden()
        FlowLoLoEngineRuntime.getInstance(ime).onKeyboardWindowHidden()
    }

    @JvmStatic
    fun onVoiceKeyTapped(ime: LatinIME) {
        FlowLoLoEngineRuntime.getInstance(ime).onMicTapped()
    }

    @JvmStatic
    fun onSelectionUpdated(ime: LatinIME) {
        FlowLoLoEngineRuntime.getInstance(ime).onSelectionUpdated(ime.currentInputConnection)
    }

    @JvmStatic
    fun onTrimMemory(ime: LatinIME) {
        FlowLoLoEngineRuntime.getInstance(ime).onTrimMemory()
    }

    @JvmStatic
    fun onDestroy(ime: LatinIME) {
        FlowLoLoEngineRuntime.getInstance(ime).cancelActiveWork()
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
    }
}
