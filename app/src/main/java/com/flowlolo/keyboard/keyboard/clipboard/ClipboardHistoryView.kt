// SPDX-License-Identifier: GPL-3.0-only

package com.flowlolo.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.flowlolo.keyboard.event.HapticEvent
import com.flowlolo.keyboard.keyboard.KeyboardActionListener
import com.flowlolo.keyboard.keyboard.KeyboardElement
import com.flowlolo.keyboard.keyboard.KeyboardLayoutSet
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.keyboard.KeyboardTypeface
import com.flowlolo.keyboard.keyboard.MainKeyboardView
import com.flowlolo.keyboard.keyboard.PointerTracker
import com.flowlolo.keyboard.keyboard.internal.KeyDrawParams
import com.flowlolo.keyboard.keyboard.internal.KeyVisualAttributes
import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import com.flowlolo.keyboard.latin.ClipboardHistoryEntry
import com.flowlolo.keyboard.latin.ClipboardHistoryManager
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.common.ColorType
import com.flowlolo.keyboard.latin.common.Constants
import com.flowlolo.keyboard.latin.database.ClipboardDao
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.ResourceUtils
import com.flowlolo.keyboard.latin.utils.ToolbarKey
import com.flowlolo.keyboard.latin.utils.createToolbarKey
import com.flowlolo.keyboard.latin.utils.getEnabledClipboardToolbarKeys
import com.flowlolo.keyboard.latin.utils.onClickToolbarKey
import com.flowlolo.keyboard.latin.utils.onLongClickToolbarKey
import com.flowlolo.keyboard.latin.utils.prefs
import com.flowlolo.keyboard.latin.utils.setToolbarButtonsActivatedStateOnPrefChange

@SuppressLint("CustomViewStyleable")
class ClipboardHistoryView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet?,
        defStyle: Int = R.attr.clipboardHistoryViewStyle
) : LinearLayout(context, attrs, defStyle), View.OnClickListener,
    ClipboardDao.Listener, OnKeyEventListener,
    View.OnLongClickListener, SharedPreferences.OnSharedPreferenceChangeListener {

    private val clipboardLayoutParams = ClipboardLayoutParams(context)
    private val pinIconId: Int
    private val keyBackgroundId: Int

    private lateinit var clipboardRecyclerView: ClipboardHistoryRecyclerView
    private lateinit var placeholderView: TextView
    private lateinit var headerTitleView: TextView
    private lateinit var backIconView: ImageView
    private lateinit var filterAllView: TextView
    private lateinit var filterPinnedView: TextView
    private lateinit var clearUnpinnedButton: ImageButton
    private lateinit var cardMenuOverlay: View
    private lateinit var cardMenuSurface: View
    private lateinit var menuPreviewView: TextView
    private lateinit var menuPasteView: TextView
    private lateinit var menuPinView: TextView
    private lateinit var menuSearchView: TextView
    private lateinit var menuDeleteView: TextView
    private lateinit var menuCloseButton: ImageButton
    private var activeMenuEntry: ClipboardHistoryEntry? = null
    private val toolbarKeys = mutableListOf<ImageButton>()
    private lateinit var clipboardAdapter: ClipboardAdapter

    lateinit var keyboardActionListener: KeyboardActionListener
    private lateinit var clipboardHistoryManager: ClipboardHistoryManager

    init {
        val clipboardViewAttr = context.obtainStyledAttributes(attrs,
                R.styleable.ClipboardHistoryView, defStyle, R.style.ClipboardHistoryView)
        pinIconId = clipboardViewAttr.getResourceId(R.styleable.ClipboardHistoryView_iconPinnedClip, 0)
        clipboardViewAttr.recycle()
        @SuppressLint("UseKtx") // suggestion does not work
        val keyboardViewAttr = context.obtainStyledAttributes(attrs, R.styleable.KeyboardView, defStyle, R.style.KeyboardView)
        keyBackgroundId = keyboardViewAttr.getResourceId(R.styleable.KeyboardView_keyBackground, 0)
        keyboardViewAttr.recycle()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val res = context.resources
        // The main keyboard expands to the entire this {@link KeyboardView}.
        val width = ResourceUtils.getKeyboardWidth(context, Settings.getValues()) + paddingLeft + paddingRight
        val height = ResourceUtils.getSecondaryKeyboardHeight(res, Settings.getValues()) + paddingTop + paddingBottom
        setMeasuredDimension(width, height)
    }

    private fun roundedBg(color: Int, cornerDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerDp * resources.displayMetrics.density
            setColor(color)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initialize() { // needs to be delayed for access to ClipboardStrip, which is not a child of this view
        if (this::clipboardAdapter.isInitialized) return
        val colors = Settings.getValues().mColors
        clipboardAdapter = ClipboardAdapter(clipboardLayoutParams, this).apply {
            itemBackgroundId = keyBackgroundId
            pinnedIconResId = pinIconId
            onMenuClicked = { entry -> showCardMenu(entry) }
        }
        placeholderView = findViewById(R.id.clipboard_empty_view)
        headerTitleView = findViewById(R.id.clipboard_header_title)
        backIconView = findViewById(R.id.clipboard_back_icon)
        filterAllView = findViewById(R.id.clipboard_filter_all)
        filterPinnedView = findViewById(R.id.clipboard_filter_pinned)
        clearUnpinnedButton = findViewById(R.id.clipboard_clear_unpinned_btn)
        cardMenuOverlay = findViewById(R.id.clipboard_card_menu_overlay)
        cardMenuSurface = findViewById(R.id.clipboard_card_menu_surface)
        menuPreviewView = findViewById(R.id.clipboard_menu_preview)
        menuPasteView = findViewById(R.id.clipboard_menu_paste)
        menuPinView = findViewById(R.id.clipboard_menu_pin)
        menuSearchView = findViewById(R.id.clipboard_menu_search)
        menuDeleteView = findViewById(R.id.clipboard_menu_delete)
        menuCloseButton = findViewById(R.id.clipboard_menu_close)

        findViewById<View>(R.id.clipboard_back_btn).setOnClickListener {
            closeCardMenu()
            keyboardActionListener.onCodeInput(KeyCode.ALPHA, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        }
        filterAllView.setOnClickListener {
            closeCardMenu()
            clipboardAdapter.pinnedOnlyFilter = false
            updateHeaderAndFilterStyles()
            syncAdapter(scrollToTop = true)
        }
        filterPinnedView.setOnClickListener {
            closeCardMenu()
            clipboardAdapter.pinnedOnlyFilter = true
            updateHeaderAndFilterStyles()
            syncAdapter(scrollToTop = true)
        }
        clearUnpinnedButton.setOnClickListener {
            closeCardMenu()
            clipboardHistoryManager.clearHistory()
            syncAdapter()
        }
        cardMenuOverlay.setOnClickListener { closeCardMenu() }
        cardMenuSurface.setOnClickListener { /* consume inside card tap */ }
        menuCloseButton.setOnClickListener { closeCardMenu() }
        menuPasteView.setOnClickListener {
            val entry = activeMenuEntry ?: return@setOnClickListener
            closeCardMenu()
            onKeyUp(entry.id)
        }
        menuPinView.setOnClickListener {
            val entry = activeMenuEntry ?: return@setOnClickListener
            closeCardMenu()
            clipboardHistoryManager.toggleClipPinned(entry.id)
            syncAdapter()
        }
        menuSearchView.setOnClickListener {
            val entry = activeMenuEntry ?: return@setOnClickListener
            val q = entry.text?.trim().orEmpty()
            closeCardMenu()
            if (q.isEmpty()) {
                Toast.makeText(context, "Select a text clip to search", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val searchIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/search?q=" + Uri.encode(q.take(300)))
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(searchIntent) }.onFailure {
                Toast.makeText(context, "No browser found to search", Toast.LENGTH_SHORT).show()
            }
        }
        menuDeleteView.setOnClickListener {
            val entry = activeMenuEntry ?: return@setOnClickListener
            closeCardMenu()
            clipboardHistoryManager.removeEntryById(entry.id)
        }

        clipboardRecyclerView = findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list).apply {
            val colCount = resources.getInteger(R.integer.config_clipboard_keyboard_col_count)
            layoutManager = StaggeredGridLayoutManager(colCount, StaggeredGridLayoutManager.VERTICAL)
            @Suppress("deprecation") // "no cache" should be fine according to warning in https://developer.android.com/reference/android/view/ViewGroup#setPersistentDrawingCache(int)
            persistentDrawingCache = PERSISTENT_NO_CACHE
            clipboardLayoutParams.setListProperties(this)
            placeholderView = this@ClipboardHistoryView.placeholderView
        }
        val clipboardStrip = KeyboardSwitcher.getInstance().clipboardStrip
        if (clipboardStrip != null) getEnabledClipboardToolbarKeys(context.prefs()).forEach {
            val key = createToolbarKey(context, it)
            clipboardStrip.addView(key)
            key.setOnClickListener(this@ClipboardHistoryView)
            key.setOnLongClickListener(this@ClipboardHistoryView)
            colors.setColor(key, ColorType.TOOL_BAR_KEY)
            colors.setBackground(key, ColorType.STRIP_BACKGROUND)
            toolbarKeys.add(key)
        }
        updateHeaderAndFilterStyles()
    }

    private fun updateHeaderAndFilterStyles() {
        val colors = Settings.getValues().mColors
        val keyText = colors.get(ColorType.KEY_TEXT)
        val keyBg = colors.get(ColorType.KEY_BACKGROUND)
        val actionBg = colors.get(ColorType.ACTION_KEY_BACKGROUND)
        val actionFg = colors.get(ColorType.ACTION_KEY_ICON)
        val funcBg = colors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND)
        val popupBg = colors.get(ColorType.POPUP_KEYS_BACKGROUND)
        val popupText = colors.get(ColorType.POPUP_KEY_TEXT)

        headerTitleView.setTextColor(keyText)
        backIconView.setColorFilter(keyText)
        clearUnpinnedButton.setColorFilter(keyText)

        val pinnedOnly = clipboardAdapter.pinnedOnlyFilter
        filterAllView.background = roundedBg(if (!pinnedOnly) actionBg else funcBg, 16f)
        filterAllView.setTextColor(if (!pinnedOnly) actionFg else keyText)
        filterPinnedView.background = roundedBg(if (pinnedOnly) actionBg else funcBg, 16f)
        filterPinnedView.setTextColor(if (pinnedOnly) actionFg else keyText)

        cardMenuSurface.background = roundedBg(popupBg, 16f)
        menuPreviewView.setTextColor(popupText)
        menuCloseButton.setColorFilter(popupText)
        menuPasteView.background = roundedBg(actionBg, 12f)
        menuPasteView.setTextColor(actionFg)
        menuPinView.background = roundedBg(keyBg, 12f)
        menuPinView.setTextColor(keyText)
        menuSearchView.background = roundedBg(keyBg, 12f)
        menuSearchView.setTextColor(keyText)
        menuDeleteView.background = roundedBg(funcBg, 12f)
        menuDeleteView.setTextColor(keyText)
    }

    private fun showCardMenu(entry: ClipboardHistoryEntry) {
        activeMenuEntry = entry
        val preview = entry.text?.replace('\n', ' ')?.trim()?.takeIf { it.isNotEmpty() }
            ?: entry.filename
            ?: "Clipboard item"
        menuPreviewView.text = preview
        menuPinView.text = context.getString(
            if (entry.isPinned) R.string.clipboard_action_unpin else R.string.clipboard_action_pin
        )
        menuSearchView.visibility = if (entry.text.isNullOrBlank()) GONE else VISIBLE
        updateHeaderAndFilterStyles()
        cardMenuOverlay.visibility = VISIBLE
    }

    private fun closeCardMenu() {
        activeMenuEntry = null
        if (this::cardMenuOverlay.isInitialized) {
            cardMenuOverlay.visibility = GONE
        }
    }

    private inline fun runSafeRecyclerUpdate(crossinline block: () -> Unit) {
        if (!this::clipboardRecyclerView.isInitialized || !this::clipboardAdapter.isInitialized) return
        if (clipboardRecyclerView.isComputingLayout) {
            clipboardRecyclerView.post { runCatching { block() } }
        } else {
            runCatching { block() }
        }
    }

    private fun syncAdapter(scrollToTop: Boolean = false) {
        runSafeRecyclerUpdate {
            clipboardAdapter.syncFromManager()
            if (scrollToTop && clipboardAdapter.itemCount > 0) {
                clipboardRecyclerView.scrollToPosition(0)
            }
        }
    }

    private fun setupClipKey(params: KeyDrawParams) {
        clipboardAdapter.apply {
            itemBackgroundId = keyBackgroundId
            itemTypeFace = params.mTypeface
            itemTextColor = params.mTextColor
            itemTextSize = params.mLabelSize.toFloat()
        }
    }

    private fun setupToolbarKeys() {
        // set layout params
        val toolbarKeyLayoutParams = LayoutParams(resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width), LayoutParams.MATCH_PARENT)
        toolbarKeys.forEach { it.layoutParams = toolbarKeyLayoutParams }
    }

    private fun setupBottomRowKeyboard(editorInfo: EditorInfo, listener: KeyboardActionListener) {
        val keyboardView = findViewById<MainKeyboardView?>(R.id.bottom_row_keyboard) ?: return
        keyboardView.setKeyboardActionListener(listener)
        PointerTracker.switchTo(keyboardView)
        val kls = KeyboardLayoutSet.Builder.buildEmojiClipBottomRow(context, editorInfo)
        val keyboard = kls.getKeyboard(KeyboardElement.CLIPBOARD_BOTTOM_ROW)
        keyboardView.setKeyboard(keyboard)
    }

    fun setHardwareAcceleratedDrawingEnabled(enabled: Boolean) {
        if (!enabled) return
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun startClipboardHistory(
            historyManager: ClipboardHistoryManager,
            keyVisualAttr: KeyVisualAttributes?,
            editorInfo: EditorInfo,
            keyboardActionListener: KeyboardActionListener
    ) {
        clipboardHistoryManager = historyManager
        initialize()
        closeCardMenu()
        setupToolbarKeys()
        historyManager.prepareClipboardHistory()
        historyManager.setHistoryChangeListener(this)
        clipboardAdapter.clipboardHistoryManager = historyManager

        val params = KeyDrawParams()
        params.updateParams(clipboardLayoutParams.bottomRowKeyboardHeight, keyVisualAttr)
        val settings = Settings.getInstance()
        KeyboardTypeface.customTypeface()?.let { params.mTypeface = it }
        setupClipKey(params)
        updateHeaderAndFilterStyles()
        setupBottomRowKeyboard(editorInfo, keyboardActionListener)

        placeholderView.apply {
            KeyboardTypeface.applyToTextView(this)
            setTextColor(params.mTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, params.mLabelSize.toFloat() * 1.15f)
        }
        clipboardRecyclerView.apply {
            adapter = clipboardAdapter
            val keyboardWidth = ResourceUtils.getKeyboardWidth(context, settings.current)
            layoutParams.width = keyboardWidth
            ClipboardLayoutParams(context).setListProperties(this)

            // set side padding
            val keyboardAttr = context.obtainStyledAttributes(
                null, R.styleable.Keyboard, R.attr.keyboardStyle, R.style.Keyboard)
            val leftPadding = (keyboardAttr.getFraction(R.styleable.Keyboard_keyboardLeftPadding,
                keyboardWidth, keyboardWidth, 0f)
                    * settings.current.mSidePaddingScale).toInt()
            val rightPadding =  (keyboardAttr.getFraction(R.styleable.Keyboard_keyboardRightPadding,
                keyboardWidth, keyboardWidth, 0f)
                    * settings.current.mSidePaddingScale).toInt()
            keyboardAttr.recycle()
            setPadding(leftPadding, paddingTop, rightPadding, paddingBottom)
        }
        syncAdapter()

        // absurd workaround so Android sets the correct color from stateList (depending on "activated")
        toolbarKeys.forEach { it.isEnabled = false; it.isEnabled = true }
    }

    fun stopClipboardHistory() {
        closeCardMenu()
        if (!this::clipboardAdapter.isInitialized) return
        clipboardRecyclerView.adapter = null
        clipboardHistoryManager.setHistoryChangeListener(null)
        clipboardAdapter.clipboardHistoryManager = null
    }

    override fun onClick(view: View) {
        if (view.tag is ToolbarKey) {
            onClickToolbarKey(view) {
                keyboardActionListener.onCodeInput(it, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            }
        }
    }

    override fun onLongClick(view: View): Boolean {
        if (view.tag is ToolbarKey) {
            onLongClickToolbarKey(view) { code, isRepeat ->
                keyboardActionListener.onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, isRepeat)
            }
            return true
        }
        return false
    }

    override fun onKeyDown(clipId: Long) {
        keyboardActionListener.onPressKey(KeyCode.NOT_SPECIFIED, 0, 1, HapticEvent.KEY_PRESS)
    }

    override fun onKeyUp(clipId: Long) {
        val clipContent = clipboardHistoryManager.getHistoryEntryContent(clipId)
        if (clipContent?.filename != null) {
            keyboardActionListener.onContent(clipContent.getContentInfo(context))
        } else if (!clipContent?.text.isNullOrEmpty()) {
            keyboardActionListener.onTextInput(clipContent.text)
        }
        keyboardActionListener.onReleaseKey(KeyCode.NOT_SPECIFIED, false)
        if (Settings.getValues().mAlphaAfterClipHistoryEntry)
            keyboardActionListener.onCodeInput(KeyCode.ALPHA, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
    }

    override fun onClipInserted(position: Int) {
        runSafeRecyclerUpdate {
            clipboardAdapter.syncFromManager()
            if (clipboardAdapter.itemCount > 0) {
                val target = position.coerceIn(0, clipboardAdapter.itemCount - 1)
                clipboardRecyclerView.smoothScrollToPosition(target)
            }
        }
    }

    override fun onClipsRemoved(position: Int, count: Int) {
        syncAdapter()
    }

    override fun onClipMoved(oldPosition: Int, newPosition: Int) {
        runSafeRecyclerUpdate {
            clipboardAdapter.syncFromManager()
            if (newPosition < oldPosition && clipboardAdapter.itemCount > 0) {
                val target = newPosition.coerceIn(0, clipboardAdapter.itemCount - 1)
                clipboardRecyclerView.smoothScrollToPosition(target)
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        closeCardMenu()
        runCatching { context.prefs().unregisterOnSharedPreferenceChangeListener(this) }
        if (::clipboardHistoryManager.isInitialized) {
            clipboardHistoryManager.setHistoryChangeListener(null)
        }
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        KeyboardSwitcher.getInstance().clipboardStrip?.let { strip ->
            setToolbarButtonsActivatedStateOnPrefChange(strip, key)
        }

        if (::clipboardHistoryManager.isInitialized && key == Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST) {
            Settings.getInstance().onSharedPreferenceChanged(prefs, key)
            clipboardHistoryManager.sortHistoryEntries()
            syncAdapter()
        }
    }
}
