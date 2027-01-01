// SPDX-License-Identifier: GPL-3.0-only

package com.flowlolo.keyboard.latin

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import com.flowlolo.keyboard.keyboard.KeyboardTypeface
import com.flowlolo.keyboard.compat.ClipboardManagerCompat
import com.flowlolo.keyboard.event.Event
import com.flowlolo.keyboard.event.HapticEvent
import com.flowlolo.keyboard.keyboard.internal.KeyboardIconsSet
import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import com.flowlolo.keyboard.latin.common.ColorType
import com.flowlolo.keyboard.latin.common.Constants
import com.flowlolo.keyboard.latin.common.isValidNumber
import com.flowlolo.keyboard.latin.database.ClipboardDao
import com.flowlolo.keyboard.latin.databinding.ClipboardSuggestionBinding
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.InputTypeUtils
import com.flowlolo.keyboard.latin.utils.Log
import com.flowlolo.keyboard.latin.utils.ToolbarKey
import com.flowlolo.keyboard.latin.utils.prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ClipboardHistoryManager(
        private val latinIME: LatinIME
) : ClipboardManager.OnPrimaryClipChangedListener {

    private lateinit var clipboardManager: ClipboardManager
    private var clipboardSuggestionView: View? = null
    private var clipboardDao: ClipboardDao? = null
    private var pendingListener: ClipboardDao.Listener? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tempPrimaryClip = false

    private fun getOrInitDao(): ClipboardDao? {
        if (com.flowlolo.keyboard.compat.isUserLocked(latinIME)) return null
        clipboardDao?.let { return it }
        val dao = ClipboardDao.getInstance(latinIME) ?: return null
        clipboardDao = dao
        pendingListener?.let { dao.listener = it }
        return dao
    }

    fun onCreate() {
        clipboardManager = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        runCatching { clipboardManager.addPrimaryClipChangedListener(this) }
        scope.launch {
            val dao = withContext(Dispatchers.IO) { getOrInitDao() }
            if (dao != null && runCatching { latinIME.mSettings.current.mClipboardHistoryEnabled }.getOrDefault(true)) {
                fetchPrimaryClip()
            }
        }
    }

    fun onDestroy() {
        runCatching { clipboardManager.removePrimaryClipChangedListener(this) }
        scope.cancel()
    }

    override fun onPrimaryClipChanged() {
        // Make sure we read clipboard content only if history settings is set
        if (runCatching { latinIME.mSettings.current.mClipboardHistoryEnabled }.getOrDefault(false)) {
            fetchPrimaryClip()
            dontShowCurrentSuggestion = false
        }
    }

    private fun readPrimaryClipSafe(): ClipData? {
        if (!::clipboardManager.isInitialized) return null
        return runCatching { clipboardManager.primaryClip }.onFailure {
            Log.w(TAG, "could not read primaryClip", it)
        }.getOrNull()
    }

    fun hasPrimaryClip(): Boolean {
        val clip = readPrimaryClipSafe() ?: return false
        return clip.itemCount > 0
    }

    private fun fetchPrimaryClip() {
        if (tempPrimaryClip) return // avoid updating history
        if (com.flowlolo.keyboard.compat.isUserLocked(latinIME) || com.flowlolo.keyboard.compat.isDeviceLocked(latinIME)) {
            return
        }
        val currentSettings = runCatching { Settings.getValues() }.getOrNull()
        val editorClass = com.flowlolo.keyboard.flowlolo.EditorClassifier.fromEditorInfo(
            runCatching { latinIME.currentInputEditorInfo }.getOrNull(),
            currentSettings?.mIncognitoModeEnabled == true
        )
        if (currentSettings?.mIncognitoModeEnabled == true ||
            editorClass.isPasswordOrRestricted ||
            editorClass.isIncognito
        ) {
            return
        }
        val clipData = readPrimaryClipSafe() ?: return
        if (clipData.itemCount == 0) return
        val clipItem = clipData.getItemAt(0) ?: return
        val description = clipData.description ?: return
        if (ClipboardManagerCompat.getClipSensitivity(description) == true) return
        val timeStamp = ClipboardManagerCompat.getClipTimestamp(clipData)

        val dao = getOrInitDao() ?: return
        if (description.hasMimeType("text/*") || (!clipItem.text.isNullOrEmpty() && clipItem.uri == null)) {
            val content = runCatching { clipItem.coerceToText(latinIME) }.getOrNull()
            if (TextUtils.isEmpty(content)) return
            dao.addClip(timeStamp, false, content.toString())
        } else if (maySaveFromUri(clipItem.uri, latinIME)) {
            dao.addClipUri(timeStamp, false, clipItem.uri, description, latinIME)
        }
    }

    fun getPrimaryClipIfText(): String? {
        if (tempPrimaryClip) return null // avoid updating history
        if (com.flowlolo.keyboard.compat.isUserLocked(latinIME)) return null
        val clipData = readPrimaryClipSafe() ?: return null
        if (clipData.itemCount == 0) return null
        val clipItem = clipData.getItemAt(0) ?: return null
        val desc = clipData.description
        val isTextMime = desc?.hasMimeType("text/*") == true
        val hasDirectText = !clipItem.text.isNullOrEmpty()
        val hasNoUri = clipItem.uri == null
        if (!isTextMime && !hasDirectText && !hasNoUri) return null
        return runCatching { clipItem.coerceToText(latinIME)?.toString() }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    fun getLatestTextClip(): String? {
        getPrimaryClipIfText()?.let { return it }
        if (tempPrimaryClip || com.flowlolo.keyboard.compat.isUserLocked(latinIME)) return null
        val entries = getOrInitDao()?.getAll().orEmpty()
        return entries
            .filter { it.filename == null && !it.text.isNullOrEmpty() }
            .maxByOrNull { it.timeStamp }
            ?.text
    }

    // fallback method because in some apps there is no supported mime type and commitContend does nothing,
    // but KeyEvent.KEYCODE_PASTE for pasting from primary clip works fine
    // (actually we do change the primary clip, but (try to) revert immediately)
    fun pasteWithoutChangingClips(content: InputContentInfoCompat?) {
        if (content == null || !::clipboardManager.isInitialized) return
        Log.d(TAG, "trying fallback pasting with system clipboard")
        val primaryClip = readPrimaryClipSafe()
        val tempClip = ClipData(content.description, ClipData.Item(content.contentUri))
        tempPrimaryClip = true
        runCatching {
            clipboardManager.setPrimaryClip(tempClip)
        }.onFailure {
            tempPrimaryClip = false
            return
        }
        latinIME.onEvent(Event.createSoftwareKeypressEvent(KeyCode.CLIPBOARD_PASTE, 0,
            Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
        tempPrimaryClip = false
        if (primaryClip == null)
            return
        // we need to wait a little before switching back to the original primary clip
        scope.launch {
            delay(500)
            try {
                clipboardManager.setPrimaryClip(primaryClip)
            } catch (e: Exception) {
                Log.i(TAG, "could not go back to old primary clip", e)
                val clip = clipboardDao?.getAll()?.firstOrNull { it.timeStamp == ClipboardManagerCompat.getClipTimestamp(primaryClip) }
                runCatching {
                    if (clip?.filename != null) {
                        val uri = clip.getContentUri(latinIME)
                        if (uri != null) {
                            clipboardManager.setPrimaryClip(ClipData(
                                ClipDescription(clip.text ?: "", clip.mimeTypes?.toTypedArray() ?: arrayOf("*/*")),
                                ClipData.Item(uri)
                            ))
                        }
                    } else {
                        val clipText = clip?.text
                        if (!clipText.isNullOrEmpty()) {
                            clipboardManager.setPrimaryClip(ClipData(
                                ClipDescription("", arrayOf("text/*")),
                                ClipData.Item(clipText.take(ClipboardDao.MAX_STORED_CLIP_TEXT_CHARS))
                            ))
                        }
                    }
                }
            }
        }
    }

    fun toggleClipPinned(id: Long) {
        getOrInitDao()?.togglePinned(id)
    }

    fun clearHistory() {
        getOrInitDao()?.clearNonPinned()
        if (::clipboardManager.isInitialized) {
            runCatching { ClipboardManagerCompat.clearPrimaryClip(clipboardManager) }
        }
        removeClipboardSuggestion()
    }

    fun canRemove(index: Int) = getOrInitDao()?.isPinned(index) == false

    fun canRemoveById(id: Long) = getOrInitDao()?.get(id)?.isPinned == false

    fun removeEntry(index: Int) {
        if (canRemove(index))
            getOrInitDao()?.deleteClipAt(index)
    }

    fun removeEntryById(id: Long) {
        getOrInitDao()?.deleteClipById(id)
    }

    fun sortHistoryEntries() {
        getOrInitDao()?.sort()
    }

    // We do not want to update history while user is visualizing it, so we check retention only
    // when history is about to be shown
    fun prepareClipboardHistory() = getOrInitDao()?.clearOldClips(true)

    fun getHistorySize() = getOrInitDao()?.count() ?: 0

    fun getAllHistoryEntries(): List<ClipboardHistoryEntry> = getOrInitDao()?.getAll() ?: emptyList()

    fun getHistoryEntry(position: Int) = getOrInitDao()?.getAt(position)

    fun getHistoryEntryContent(id: Long) = getOrInitDao()?.get(id)

    fun setHistoryChangeListener(listener: ClipboardDao.Listener?) {
        pendingListener = listener
        clipboardDao?.listener = listener
    }

    private fun isClipSensitive(inputType: Int): Boolean {
        val desc = readPrimaryClipSafe()?.description
        ClipboardManagerCompat.getClipSensitivity(desc)?.let { return it }
        return InputTypeUtils.isPasswordInputType(inputType)
    }

    fun getClipboardSuggestionView(editorInfo: EditorInfo?, parent: ViewGroup?): View? {
        clipboardSuggestionView = null
        if (com.flowlolo.keyboard.compat.isUserLocked(latinIME) || com.flowlolo.keyboard.compat.isDeviceLocked(latinIME)) {
            return null
        }

        // get the content, or return null
        if (!runCatching { latinIME.mSettings.current.mSuggestClipboardContent }.getOrDefault(false)) return null
        if (dontShowCurrentSuggestion) return null
        if (parent == null) return null
        val clipData = readPrimaryClipSafe() ?: return null
        if (clipData.itemCount == 0) return null
        val clipItem = clipData.getItemAt(0) ?: return null
        val hasText = clipData.description?.hasMimeType("text/*") == true
        val hasImage = clipData.description?.hasMimeType("image/*") == true && clipItem.uri != null
        if (!hasText && !hasImage) return null
        val timeStamp = ClipboardManagerCompat.getClipTimestamp(clipData)
        if (System.currentTimeMillis() - timeStamp > RECENT_TIME_MILLIS) return null
        val content = runCatching { clipItem.coerceToText(latinIME) }.getOrNull() ?: ""

        // create the view
        val binding = runCatching { ClipboardSuggestionBinding.inflate(LayoutInflater.from(latinIME), parent, false) }.getOrNull()
            ?: return null
        val textView = binding.clipboardSuggestionText
        val clipIcon = KeyboardIconsSet.instance.getIconDrawable(ToolbarKey.PASTE.name.lowercase())
        clipIcon?.setBounds(0, 0, textView.lineHeight, textView.lineHeight) // scale the icon to the text
        textView.setCompoundDrawablesRelative(clipIcon, null, null, null)
        val inputType = editorInfo?.inputType ?: InputType.TYPE_NULL
        if (hasText) {
            if (TextUtils.isEmpty(content)) return null
            if (InputTypeUtils.isNumberInputType(inputType) && !content.isValidNumber()) return null
            val shortenedContent = content.take(200) // for display only
            KeyboardTypeface.applyToTextView(textView)
            textView.text = (if (isClipSensitive(inputType)) "*".repeat(shortenedContent.length) else shortenedContent)
        }
        val onClickListener = View.OnClickListener {
            dontShowCurrentSuggestion = true
            if (hasText) latinIME.onTextInput(content.toString())
            else latinIME.onEvent(Event.createSoftwareKeypressEvent(KeyCode.CLIPBOARD_PASTE, 0,
                Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            binding.root.isGone = true
        }
        textView.setOnClickListener(onClickListener)

        if (hasImage) {
            if (InputTypeUtils.isNumberInputType(inputType)) return null
            val imageView = binding.clipboardSuggestionImage
            imageView.isVisible = true
            try {
                imageView.setImageURI(clipItem.uri)
            } catch (t: Throwable) {
                Log.w(TAG, "error setting clipboard image", t) // happens with SecurityException / bad URI
                return null
            }
            imageView.setOnClickListener(onClickListener)
        }

        val closeButton = binding.clipboardSuggestionClose
        closeButton.setImageDrawable(KeyboardIconsSet.instance.getIconDrawable(ToolbarKey.CLOSE_HISTORY.name.lowercase()))
        closeButton.scaleX = 0.8f
        closeButton.scaleY = 0.8f
        closeButton.setOnClickListener { removeClipboardSuggestion() }

        val colors = latinIME.mSettings.current.mColors
        textView.setTextColor(colors.get(ColorType.KEY_TEXT))
        clipIcon?.let { colors.setColor(it, ColorType.CLIPBOARD_SUGGESTION_ICON) }
        colors.setColor(closeButton, ColorType.REMOVE_SUGGESTION_ICON)
        colors.setBackground(binding.root, ColorType.CLIPBOARD_SUGGESTION_BACKGROUND)

        clipboardSuggestionView = binding.root
        return clipboardSuggestionView
    }

    private fun removeClipboardSuggestion() {
        dontShowCurrentSuggestion = true
        val csv = clipboardSuggestionView ?: return
        if (csv.parent != null && !csv.isGone) {
            // clipboard view is shown ->
            latinIME.setNeutralSuggestionStrip()
            latinIME.mHandler.postResumeSuggestions(false)
        }
        csv.isGone = true
    }

    companion object {
        private val TAG = "ClipboardHistoryManager"

        // avoid showing the current suggestion because it has been dismissed or pasted
        private var dontShowCurrentSuggestion: Boolean = false

        const val RECENT_TIME_MILLIS = 3 * 60 * 1000L // 3 minutes (for clipboard suggestions)

        private fun maySaveFromUri(uri: Uri?, context: Context): Boolean {
            val maxSize = context.prefs().getInt(Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT, Defaults.PREF_CLIPBOARD_FILES_SIZE_LIMIT)
            val saveUriData = context.prefs().getBoolean(Settings.PREF_CLIPBOARD_USE_FILES, Defaults.PREF_CLIPBOARD_USE_FILES)
            if (uri == null || !saveUriData) return false
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null).use {
                    if (it?.moveToFirst() != true) return false
                    val size = it.getLong(0)
                    return size <= maxSize * 1000000 // maxSize is megabytes
                }
            } catch (e: Exception) {
                Log.w(TAG, "error checking clip size", e) // happens with SecurityException: Permission Denial
                return false
            }
        }
    }
}
