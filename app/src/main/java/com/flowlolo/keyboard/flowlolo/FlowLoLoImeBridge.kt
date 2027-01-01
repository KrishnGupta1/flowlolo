package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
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
    val isClipboardPanelOpen = MutableStateFlow(false)

    @JvmStatic
    fun setEmojiPanelOpen(open: Boolean) {
        isEmojiPanelOpen.value = open
        if (!open) {
            FlowLoLoEngineRuntime.peekInstance()?.let { rt ->
                if (rt.uiState.value.inlineSearchTarget == InlineSearchTarget.EMOJI_GIF) {
                    rt.setInlineSearchCapturing(false, InlineSearchTarget.NONE)
                }
            }
        }
    }

    @JvmStatic
    fun setClipboardPanelOpen(open: Boolean) {
        isClipboardPanelOpen.value = open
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
            val showingClipboard by isClipboardPanelOpen.collectAsState()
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
                isShowingClipboardView = showingClipboard,
                onInsertEmoji = { emoji -> runCatching { ime.onTextInput(emoji) } },
                onInsertMediaUri = { uri, label, mime, textFallback ->
                    commitMediaContent(ime, uri, label, mime, textFallback)
                },
                onSwitchVoiceOnlyUi = { voiceOnly ->
                    runCatching { KeyboardSwitcher.getInstance().setVoiceOnlyKeyboardHidden(voiceOnly) }
                },
                onRestoreFullKeyboard = {
                    runCatching { KeyboardSwitcher.getInstance().restoreMainKeyboard() }
                },
                onOpenClipboard = {
                    runCatching {
                        KeyboardSwitcher.getInstance().setVoiceOnlyKeyboardHidden(false)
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
                        KeyboardSwitcher.getInstance().setVoiceOnlyKeyboardHidden(false)
                        ime.onCodeInput(
                            com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.EMOJI,
                            com.flowlolo.keyboard.latin.common.Constants.NOT_A_COORDINATE,
                            com.flowlolo.keyboard.latin.common.Constants.NOT_A_COORDINATE,
                            false
                        )
                    }
                },
                onSwitchToAlpha = {
                    runCatching {
                        KeyboardSwitcher.getInstance().setVoiceOnlyKeyboardHidden(false)
                        ime.onCodeInput(
                            com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.ALPHA,
                            com.flowlolo.keyboard.latin.common.Constants.NOT_A_COORDINATE,
                            com.flowlolo.keyboard.latin.common.Constants.NOT_A_COORDINATE,
                            false
                        )
                    }
                }
            )
        }
    }

    private fun commitMediaContent(
        ime: LatinIME,
        uri: Uri,
        label: String,
        mimeType: String,
        textFallback: String?
    ) {
        val ic = ime.currentInputConnection
        val editorInfo = ime.currentInputEditorInfo
        val acceptedMimes = if (editorInfo != null) EditorInfoCompat.getContentMimeTypes(editorInfo) else emptyArray()
        val supportsImage = acceptedMimes.any {
            ClipDescription.compareMimeTypes(mimeType, it) || it == "image/*" || it == "*/*"
        }

        if (ic != null && editorInfo != null && supportsImage) {
            val content = InputContentInfoCompat(
                uri,
                ClipDescription(label, arrayOf(mimeType)),
                null
            )
            val ok = runCatching {
                InputConnectionCompat.commitContent(
                    ic,
                    editorInfo,
                    content,
                    InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                    null
                )
            }.getOrDefault(false)
            if (ok) return
        }

        if (!textFallback.isNullOrBlank()) {
            runCatching { ime.onTextInput(textFallback) }
            return
        }

        runCatching {
            val cm = ime.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData(ClipDescription(label.take(120), arrayOf(mimeType)), ClipData.Item(uri)))
        }
        val launched = runCatching {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ime.startActivity(Intent.createChooser(share, label).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!launched) {
            Toast.makeText(ime, "Copied image to clipboard", Toast.LENGTH_SHORT).show()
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
