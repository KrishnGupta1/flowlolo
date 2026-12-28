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
 * Crash-safe Java-callable bridge connecting LatinIME (Java) & KeyboardSwitcher (Kotlin)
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

        val owner = lifecycleOwner ?: ImeComposeLifecycleOwner().also { lifecycleOwner = it }
        val decorView = ime.window?.window?.decorView
        owner.attachTo(decorView, rootView, composeView)
        if (ime.isInputViewShown) {
            owner.onWindowShown()
        }

        val runtime = FlowLoLoEngineRuntime.getInstance(ime)

        composeView.setContent {
            val showingEmoji by isEmojiPanelOpen.collectAsState()
            val settings by FlowLoLoPrefs.snapshot.collectAsState()
            val isSystemDark = (ime.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val useDarkSurface = when (settings.themePreset) {
                FlowLoLoConfig.KeyboardThemePreset.MINT_GLASS -> false
                FlowLoLoConfig.KeyboardThemePreset.DEEP_INDIGO -> true
                FlowLoLoConfig.KeyboardThemePreset.AUTO -> isSystemDark
            }
            FlowLoLoImeOverlay(
                runtime = runtime,
                isDarkSurface = useDarkSurface,
                isShowingEmojiView = showingEmoji,
                onInsertEmoji = { emoji -> runCatching { ime.onTextInput(emoji) } },
                onSwitchVoiceOnlyUi = { voiceOnly ->
                    runCatching { KeyboardSwitcher.getInstance().setVoiceOnlyKeyboardHidden(voiceOnly) }
                },
                onOpenClipboard = {
                    runCatching {
                        ime.onCodeInput(
                            com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.CLIPBOARD,
                            com.flowlolo.keyboard.latin.common.Constants.NOT_A_COORDINATE,
                            com.flowlolo.keyboard.latin.common.Constants.NOT_A_COORDINATE,
                            false
                        )
                    }
                },
                onOpenEmoji = {
                    runCatching {
                        ime.onCodeInput(
                            com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.EMOJI,
                            com.flowlolo.keyboard.latin.common.Constants.NOT_A_COORDINATE,
                            com.flowlolo.keyboard.latin.common.Constants.NOT_A_COORDINATE,
                            false
                        )
                    }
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
        runCatching { KeyboardSwitcher.getInstance().setVoiceOnlyKeyboardHidden(isVoiceOnly) }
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
        runCatching {
            FlowLoLoEngineRuntime.getInstance(ime).onNormalMicTapped()
        }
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
