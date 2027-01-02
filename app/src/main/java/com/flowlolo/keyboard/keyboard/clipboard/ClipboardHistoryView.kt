// SPDX-License-Identifier: GPL-3.0-only

package com.flowlolo.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.SimpleItemAnimator
import com.flowlolo.keyboard.event.HapticEvent
import com.flowlolo.keyboard.flowlolo.FlowLoLoHomeActivity
import com.flowlolo.keyboard.keyboard.KeyboardActionListener
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.keyboard.KeyboardTypeface
import com.flowlolo.keyboard.keyboard.internal.KeyDrawParams
import com.flowlolo.keyboard.keyboard.internal.KeyVisualAttributes
import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import com.flowlolo.keyboard.latin.ClipboardHistoryEntry
import com.flowlolo.keyboard.latin.ClipboardHistoryManager
import com.flowlolo.keyboard.latin.LatinIME
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.common.ColorType
import com.flowlolo.keyboard.latin.common.Constants
import com.flowlolo.keyboard.latin.database.ClipboardDao
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.ResourceUtils
import com.flowlolo.keyboard.latin.utils.ToolbarKey
import com.flowlolo.keyboard.latin.utils.prefs
import java.io.File

@SuppressLint("CustomViewStyleable")
class ClipboardHistoryView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet?,
        defStyle: Int = R.attr.clipboardHistoryViewStyle
) : LinearLayout(context, attrs, defStyle),
    ClipboardDao.Listener, OnKeyEventListener,
    SharedPreferences.OnSharedPreferenceChangeListener {

    private val clipboardLayoutParams = ClipboardLayoutParams(context)
    private val pinIconId: Int
    private val keyBackgroundId: Int

    private lateinit var clipboardRecyclerView: ClipboardHistoryRecyclerView
    private lateinit var placeholderView: TextView
    private lateinit var headerTitleView: TextView
    private lateinit var backIconView: ImageView
    private lateinit var filterAllView: TextView
    private lateinit var filterPinnedView: TextView
    private lateinit var searchToggleButton: ImageButton
    private lateinit var settingsButton: ImageButton
    private lateinit var clearUnpinnedButton: ImageButton
    private lateinit var searchBarView: View
    private lateinit var searchIconView: ImageView
    private lateinit var searchInputView: EditText
    private lateinit var searchClearButton: ImageButton
    private lateinit var cardMenuOverlay: View
    private lateinit var cardMenuSurface: View
    private lateinit var menuPreviewScrollView: ScrollView
    private lateinit var menuActionsScrollView: ScrollView
    private lateinit var menuPreviewImageView: ImageView
    private lateinit var menuPreviewView: TextView
    private lateinit var menuPasteView: TextView
    private lateinit var menuPinView: TextView
    private lateinit var menuSearchView: TextView
    private lateinit var menuDeleteView: TextView
    private var activeMenuEntry: ClipboardHistoryEntry? = null
    private var isSearchBarVisible: Boolean = false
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
        val sv = runCatching { Settings.getValues() }.getOrNull()
        if (sv == null) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val res = context.resources
        // The clipboard panel matches the exact secondary keyboard dimensions.
        val width = ResourceUtils.getKeyboardWidth(context, sv) + paddingLeft + paddingRight
        val height = ResourceUtils.getSecondaryKeyboardHeight(res, sv) + paddingTop + paddingBottom
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(width, height)
    }

    private fun roundedBg(color: Int, cornerDp: Float, strokeColor: Int = 0): GradientDrawable {
        val density = resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerDp * density
            setColor(color)
            if (strokeColor != 0) {
                setStroke((1f * density).toInt().coerceAtLeast(1), strokeColor)
            }
        }
    }

    private fun darkMenuRowBg(): RippleDrawable {
        val density = resources.displayMetrics.density
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 8f * density
            setColor(Color.WHITE)
        }
        return RippleDrawable(
            ColorStateList.valueOf(Color.argb(56, 255, 255, 255)),
            null,
            mask
        )
    }

    private fun applyMenuRowStyle(view: TextView, iconRes: Int, iconSizePx: Int) {
        view.setTextColor(Color.WHITE)
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        view.background = darkMenuRowBg()
        val drawable = ContextCompat.getDrawable(context, iconRes)?.mutate()?.apply {
            setBounds(0, 0, iconSizePx, iconSizePx)
            setTint(Color.WHITE)
        }
        view.setCompoundDrawablesRelative(drawable, null, null, null)
        view.compoundDrawablePadding = (10f * resources.displayMetrics.density).toInt()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initialize() {
        if (this::clipboardAdapter.isInitialized) return
        clipboardAdapter = ClipboardAdapter(clipboardLayoutParams, this).apply {
            itemBackgroundId = keyBackgroundId
            pinnedIconResId = pinIconId
            onMenuClicked = { entry -> showCardMenu(entry) }
            onItemsChanged = { updateEmptyHint() }
        }
        placeholderView = findViewById(R.id.clipboard_empty_view)
        headerTitleView = findViewById(R.id.clipboard_header_title)
        backIconView = findViewById(R.id.clipboard_back_icon)
        filterAllView = findViewById(R.id.clipboard_filter_all)
        filterPinnedView = findViewById(R.id.clipboard_filter_pinned)
        searchToggleButton = findViewById(R.id.clipboard_search_toggle_btn)
        settingsButton = findViewById(R.id.clipboard_settings_btn)
        clearUnpinnedButton = findViewById(R.id.clipboard_clear_unpinned_btn)
        searchBarView = findViewById(R.id.clipboard_search_bar)
        searchIconView = findViewById(R.id.clipboard_search_icon)
        searchInputView = findViewById(R.id.clipboard_search_input)
        searchClearButton = findViewById(R.id.clipboard_search_clear_btn)
        cardMenuOverlay = findViewById(R.id.clipboard_card_menu_overlay)
        cardMenuSurface = findViewById(R.id.clipboard_card_menu_surface)
        menuPreviewScrollView = findViewById(R.id.clipboard_menu_preview_scroll)
        menuActionsScrollView = findViewById(R.id.clipboard_menu_actions_scroll)
        menuPreviewImageView = findViewById(R.id.clipboard_menu_preview_image)
        menuPreviewView = findViewById(R.id.clipboard_menu_preview)
        menuPasteView = findViewById(R.id.clipboard_menu_paste)
        menuPinView = findViewById(R.id.clipboard_menu_pin)
        menuSearchView = findViewById(R.id.clipboard_menu_search)
        menuDeleteView = findViewById(R.id.clipboard_menu_delete)

        findViewById<View?>(R.id.bottom_row_keyboard)?.visibility = GONE

        findViewById<View>(R.id.clipboard_back_btn).setOnClickListener {
            if (isCardMenuOpen()) {
                closeCardMenu()
                return@setOnClickListener
            }
            setSearchBarVisible(false)
            if (this::keyboardActionListener.isInitialized) {
                runCatching {
                    keyboardActionListener.onCodeInput(
                        KeyCode.ALPHA,
                        Constants.NOT_A_COORDINATE,
                        Constants.NOT_A_COORDINATE,
                        false
                    )
                }
            }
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
        searchToggleButton.setOnClickListener {
            closeCardMenu()
            setSearchBarVisible(!isSearchBarVisible)
        }
        settingsButton.setOnClickListener {
            closeCardMenu()
            setSearchBarVisible(false)
            val settingsIntent = Intent(context, FlowLoLoHomeActivity::class.java).apply {
                putExtra("tab", "settings")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            runCatching { context.startActivity(settingsIntent) }.onFailure {
                KeyboardSwitcher.getInstance().showToast("Unable to open settings", true)
            }
        }
        searchClearButton.setOnClickListener {
            searchInputView.setText("")
            searchInputView.requestFocus()
        }
        searchInputView.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty()
                searchClearButton.visibility = if (query.isEmpty()) GONE else VISIBLE
                if (this@ClipboardHistoryView::clipboardAdapter.isInitialized && clipboardAdapter.searchQuery != query) {
                    clipboardAdapter.searchQuery = query
                    syncAdapter(scrollToTop = true)
                }
            }
        })
        searchInputView.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                searchInputView.clearFocus()
                true
            } else {
                false
            }
        }
        clearUnpinnedButton.setOnClickListener {
            closeCardMenu()
            if (!this::clipboardHistoryManager.isInitialized) return@setOnClickListener
            val entries = runCatching { clipboardHistoryManager.getAllHistoryEntries() }.getOrDefault(emptyList())
            if (entries.isEmpty()) {
                KeyboardSwitcher.getInstance().showToast("Clipboard is empty", true)
                return@setOnClickListener
            }
            if (entries.none { !it.isPinned }) {
                KeyboardSwitcher.getInstance().showToast("No unpinned items", true)
                return@setOnClickListener
            }
            runCatching { clipboardHistoryManager.clearHistory() }
            syncAdapter()
            KeyboardSwitcher.getInstance().showToast("Cleared unpinned items", true)
        }
        cardMenuOverlay.setOnClickListener { closeCardMenu() }
        cardMenuSurface.setOnClickListener { /* consume inside card tap */ }
        menuPasteView.setOnClickListener {
            val entry = activeMenuEntry ?: return@setOnClickListener
            closeCardMenu()
            onKeyUp(entry.id)
        }
        menuPinView.setOnClickListener {
            val entry = activeMenuEntry ?: return@setOnClickListener
            closeCardMenu()
            if (this::clipboardHistoryManager.isInitialized) {
                runCatching { clipboardHistoryManager.toggleClipPinned(entry.id) }
            }
            syncAdapter()
        }
        menuSearchView.setOnClickListener {
            val entry = activeMenuEntry ?: return@setOnClickListener
            val q = entry.text?.trim().orEmpty()
            closeCardMenu()
            if (q.isEmpty()) {
                KeyboardSwitcher.getInstance().showToast("Select a text clip to search", true)
                return@setOnClickListener
            }
            val searchIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/search?q=" + Uri.encode(q.take(300)))
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(searchIntent) }.onFailure {
                KeyboardSwitcher.getInstance().showToast("No browser found to search", true)
            }
        }
        menuDeleteView.setOnClickListener {
            val entry = activeMenuEntry ?: return@setOnClickListener
            closeCardMenu()
            if (this::clipboardHistoryManager.isInitialized) {
                runCatching { clipboardHistoryManager.removeEntryById(entry.id) }
            }
            syncAdapter()
        }

        clipboardRecyclerView = findViewById<ClipboardHistoryRecyclerView>(R.id.clipboard_list).apply {
            layoutManager = GridLayoutManager(context, 2)
            (itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
            @Suppress("deprecation")
            persistentDrawingCache = PERSISTENT_NO_CACHE
            clipboardLayoutParams.setListProperties(this)
            placeholderView = this@ClipboardHistoryView.placeholderView
        }
        hideLegacyClipboardStrip()
        updateHeaderAndFilterStyles()
        updateEmptyHint()
    }

    private fun hideLegacyClipboardStrip() {
        val clipboardStrip = KeyboardSwitcher.getInstance().clipboardStrip ?: return
        for (i in clipboardStrip.childCount - 1 downTo 0) {
            val child = clipboardStrip.getChildAt(i)
            if (child is ImageButton && child.tag is ToolbarKey) {
                clipboardStrip.removeViewAt(i)
            }
        }
        clipboardStrip.visibility = GONE
        (clipboardStrip.parent as? View)?.visibility = GONE
    }

    private fun setSearchBarVisible(visible: Boolean) {
        isSearchBarVisible = visible
        if (!this::searchBarView.isInitialized) return
        if (visible) {
            searchBarView.visibility = VISIBLE
            searchClearButton.visibility = if (searchInputView.text.isNullOrEmpty()) GONE else VISIBLE
            searchInputView.requestFocus()
        } else {
            if (!searchInputView.text.isNullOrEmpty()) {
                searchInputView.setText("")
            }
            searchInputView.clearFocus()
            searchClearButton.visibility = GONE
            searchBarView.visibility = GONE
            if (this::clipboardAdapter.isInitialized && clipboardAdapter.searchQuery.isNotEmpty()) {
                clipboardAdapter.searchQuery = ""
                syncAdapter(scrollToTop = true)
            }
        }
        updateHeaderAndFilterStyles()
    }

    private fun updateEmptyHint() {
        if (!this::placeholderView.isInitialized) return
        val locked = com.flowlolo.keyboard.compat.isUserLocked(context) ||
            com.flowlolo.keyboard.compat.isDeviceLocked(context)
        val query = if (this::clipboardAdapter.isInitialized) clipboardAdapter.searchQuery.trim() else ""
        val pinnedOnly = this::clipboardAdapter.isInitialized && clipboardAdapter.pinnedOnlyFilter
        when {
            locked -> placeholderView.text = "Unlock your screen to view clipboard history."
            query.isNotEmpty() -> {
                val safeQuery = query.take(32)
                placeholderView.text = if (pinnedOnly) {
                    "No pinned clips match \"$safeQuery\"."
                } else {
                    "No clips match \"$safeQuery\"."
                }
            }
            pinnedOnly ->
                placeholderView.text = "No pinned clips yet.\nTap the pin icon on any clip to keep it."
            else -> placeholderView.setText(R.string.clipboard_empty_hint)
        }
        if (this::clipboardRecyclerView.isInitialized) {
            clipboardRecyclerView.updateEmptyState()
        }
    }

    private fun updateHeaderAndFilterStyles() {
        val colors = runCatching { Settings.getValues().mColors }.getOrNull() ?: return
        val keyText = colors.get(ColorType.KEY_TEXT)
        val keyBg = colors.get(ColorType.KEY_BACKGROUND)
        val actionBg = colors.get(ColorType.ACTION_KEY_BACKGROUND)
        val actionFg = if (ColorUtils.calculateLuminance(actionBg) > 0.6) {
            Color.DKGRAY
        } else {
            colors.get(ColorType.ACTION_KEY_ICON)
        }
        val funcBg = colors.get(ColorType.FUNCTIONAL_KEY_BACKGROUND)
        val popupBg = colors.get(ColorType.POPUP_KEYS_BACKGROUND)
        val popupText = colors.get(ColorType.POPUP_KEY_TEXT)
        val isDarkSurface = ColorUtils.calculateLuminance(popupBg) < 0.5

        headerTitleView.setTextColor(keyText)
        backIconView.setColorFilter(keyText)
        settingsButton.setColorFilter(keyText)
        clearUnpinnedButton.setColorFilter(keyText)

        if (isSearchBarVisible) {
            searchToggleButton.background = roundedBg(actionBg, 10f)
            searchToggleButton.setColorFilter(actionFg)
        } else {
            searchToggleButton.setBackgroundResource(R.drawable.bg_clipboard_ripple_borderless)
            searchToggleButton.setColorFilter(keyText)
        }

        val searchStroke = ColorUtils.setAlphaComponent(keyText, 44)
        searchBarView.background = roundedBg(keyBg, 10f, searchStroke)
        searchIconView.setColorFilter(ColorUtils.setAlphaComponent(keyText, 165))
        searchInputView.setTextColor(keyText)
        searchInputView.setHintTextColor(ColorUtils.setAlphaComponent(keyText, 135))
        searchClearButton.setColorFilter(ColorUtils.setAlphaComponent(keyText, 180))

        val pinnedOnly = clipboardAdapter.pinnedOnlyFilter
        filterAllView.background = roundedBg(if (!pinnedOnly) actionBg else funcBg, 16f)
        filterAllView.setTextColor(if (!pinnedOnly) actionFg else keyText)
        filterPinnedView.background = roundedBg(if (pinnedOnly) actionBg else funcBg, 16f)
        filterPinnedView.setTextColor(if (pinnedOnly) actionFg else keyText)

        cardMenuSurface.background = null
        val previewCardBg = if (isDarkSurface) {
            ColorUtils.blendARGB(popupBg, Color.WHITE, 0.06f)
        } else {
            ColorUtils.blendARGB(popupBg, Color.WHITE, 0.55f)
        }
        menuPreviewScrollView.background = roundedBg(previewCardBg, 12f, ColorUtils.setAlphaComponent(popupText, 30))
        menuPreviewView.setTextColor(popupText)
        menuPreviewView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)

        val darkMenuBg = if (isDarkSurface) Color.rgb(0x23, 0x29, 0x3D) else Color.rgb(0x26, 0x2B, 0x38)
        val darkMenuBorder = Color.argb(42, 255, 255, 255)
        menuActionsScrollView.background = roundedBg(darkMenuBg, 12f, darkMenuBorder)

        val iconSizePx = (18f * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        applyMenuRowStyle(menuPasteView, R.drawable.sym_keyboard_paste_rounded, iconSizePx)
        applyMenuRowStyle(menuPinView, R.drawable.ic_clipboard_pin_rounded, iconSizePx)
        applyMenuRowStyle(menuSearchView, R.drawable.sym_keyboard_search_rounded, iconSizePx)
        applyMenuRowStyle(menuDeleteView, R.drawable.ic_bin_rounded, iconSizePx)
    }

    private fun isCardMenuOpen(): Boolean =
        this::cardMenuOverlay.isInitialized && cardMenuOverlay.visibility == VISIBLE

    private fun showCardMenu(entry: ClipboardHistoryEntry) {
        activeMenuEntry = entry
        menuPreviewScrollView.scrollTo(0, 0)
        menuActionsScrollView.scrollTo(0, 0)
        if (entry.filename != null) {
            val safeName = entry.filename.takeIf { it.isNotBlank() }?.let { File(it).name }
            val clipFile = safeName?.let { File(ClipboardDao.resolveClipFilesDir(context), it) }
            if (clipFile != null && clipFile.isFile) {
                menuPreviewImageView.visibility = VISIBLE
                runCatching {
                    entry.setImageAndDescription(menuPreviewImageView, menuPreviewView)
                }.onFailure {
                    menuPreviewImageView.setImageDrawable(null)
                    menuPreviewImageView.visibility = GONE
                    menuPreviewView.text = entry.text?.takeIf { t -> t.isNotBlank() }?.take(10_000)
                        ?: "Clip file unavailable"
                }
            } else {
                menuPreviewImageView.setImageDrawable(null)
                menuPreviewImageView.visibility = GONE
                val desc = entry.text?.trim().orEmpty()
                menuPreviewView.text = if (desc.isNotEmpty()) {
                    "Clip file unavailable\n${desc.take(2_000)}"
                } else {
                    "Clip file unavailable"
                }
            }
            menuPreviewView.visibility = if (menuPreviewView.text.isNullOrEmpty()) GONE else VISIBLE
        } else {
            menuPreviewImageView.setImageDrawable(null)
            menuPreviewImageView.visibility = GONE
            val raw = entry.text.orEmpty()
            menuPreviewView.text = when {
                raw.isEmpty() -> "Empty clip"
                raw.length > 10_000 -> raw.take(10_000) + "…"
                else -> raw
            }
            menuPreviewView.visibility = VISIBLE
        }
        menuPinView.text = context.getString(
            if (entry.isPinned) R.string.clipboard_action_unpin else R.string.clipboard_action_pin
        )
        menuSearchView.visibility = if (entry.text.isNullOrBlank()) GONE else VISIBLE
        updateHeaderAndFilterStyles()
        cardMenuOverlay.visibility = VISIBLE
        cardMenuOverlay.bringToFront()
    }

    private fun closeCardMenu() {
        activeMenuEntry = null
        if (this::menuPreviewImageView.isInitialized) {
            menuPreviewImageView.setImageDrawable(null)
        }
        if (this::cardMenuOverlay.isInitialized) {
            cardMenuOverlay.visibility = GONE
        }
    }

    private fun runSafeRecyclerUpdate(block: () -> Unit) {
        if (!this::clipboardRecyclerView.isInitialized || !this::clipboardAdapter.isInitialized) return
        if (Looper.myLooper() != Looper.getMainLooper() || clipboardRecyclerView.isComputingLayout) {
            clipboardRecyclerView.post {
                if (this::clipboardRecyclerView.isInitialized && this::clipboardAdapter.isInitialized) {
                    runCatching { block() }
                }
            }
        } else {
            runCatching { block() }
        }
    }

    private fun syncAdapter(scrollToTop: Boolean = false) {
        runSafeRecyclerUpdate {
            clipboardAdapter.syncFromManager()
            clipboardRecyclerView.updateEmptyState()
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
        this.keyboardActionListener = keyboardActionListener
        clipboardHistoryManager = historyManager
        initialize()
        closeCardMenu()
        setSearchBarVisible(false)
        hideLegacyClipboardStrip()
        findViewById<View?>(R.id.bottom_row_keyboard)?.visibility = GONE

        runCatching { historyManager.prepareClipboardHistory() }
        historyManager.setHistoryChangeListener(this)
        clipboardAdapter.clipboardHistoryManager = historyManager

        val params = KeyDrawParams()
        params.updateParams(clipboardLayoutParams.bottomRowKeyboardHeight, keyVisualAttr)
        val settings = Settings.getInstance()
        KeyboardTypeface.customTypeface()?.let { params.mTypeface = it }
        setupClipKey(params)
        KeyboardTypeface.applyToTextView(searchInputView)
        updateHeaderAndFilterStyles()

        placeholderView.apply {
            KeyboardTypeface.applyToTextView(this)
            setTextColor(params.mTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        updateEmptyHint()
        clipboardRecyclerView.apply {
            adapter = clipboardAdapter
            val keyboardWidth = ResourceUtils.getKeyboardWidth(context, settings.current)
            layoutParams.width = keyboardWidth
            clipboardLayoutParams.setListProperties(this)

            val keyboardAttr = context.obtainStyledAttributes(
                null, R.styleable.Keyboard, R.attr.keyboardStyle, R.style.Keyboard)
            try {
                val leftPadding = (keyboardAttr.getFraction(R.styleable.Keyboard_keyboardLeftPadding,
                    keyboardWidth, keyboardWidth, 0f)
                        * settings.current.mSidePaddingScale).toInt()
                val rightPadding = (keyboardAttr.getFraction(R.styleable.Keyboard_keyboardRightPadding,
                    keyboardWidth, keyboardWidth, 0f)
                        * settings.current.mSidePaddingScale).toInt()
                val minSidePad = (4f * resources.displayMetrics.density).toInt()
                setPadding(maxOf(minSidePad, leftPadding), paddingTop, maxOf(minSidePad, rightPadding), paddingBottom)
            } finally {
                keyboardAttr.recycle()
            }
        }
        syncAdapter()

        // Ensure legacy toolbar strip container does not leave an empty dead bar above clipboard header
        post {
            if (!isAttachedToWindow || visibility != VISIBLE) return@post
            if (!KeyboardSwitcher.getInstance().isShowingClipboardHistory) return@post
            hideLegacyClipboardStrip()
            val container = KeyboardSwitcher.getInstance().stripContainer ?: return@post
            val emojiVisible = container.findViewById<View?>(R.id.emoji_tab_strip)?.visibility == VISIBLE
            val suggestionVisible = container.findViewById<View?>(R.id.suggestion_strip_view)?.visibility == VISIBLE
            if (!emojiVisible && !suggestionVisible) {
                container.visibility = GONE
            }
        }
    }

    fun stopClipboardHistory() {
        closeCardMenu()
        setSearchBarVisible(false)
        if (!this::clipboardAdapter.isInitialized) return
        clipboardRecyclerView.adapter = null
        if (this::clipboardHistoryManager.isInitialized) {
            clipboardHistoryManager.setHistoryChangeListener(null)
        }
        clipboardAdapter.clipboardHistoryManager = null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (isCardMenuOpen()) {
                if (event.action == KeyEvent.ACTION_UP) {
                    closeCardMenu()
                }
                return true
            }
            if (isSearchBarVisible) {
                if (event.action == KeyEvent.ACTION_UP) {
                    setSearchBarVisible(false)
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (changedView === this && visibility != VISIBLE) {
            closeCardMenu()
        }
    }

    override fun onKeyDown(clipId: Long) {
        if (this::keyboardActionListener.isInitialized) {
            runCatching {
                keyboardActionListener.onPressKey(KeyCode.NOT_SPECIFIED, 0, 1, HapticEvent.KEY_PRESS)
            }
        }
    }

    private tailrec fun findLatinIme(ctx: Context?): LatinIME? = when (ctx) {
        is LatinIME -> ctx
        is ContextWrapper -> findLatinIme(ctx.baseContext)
        else -> null
    }

    override fun onKeyUp(clipId: Long) {
        val clipContent = if (this::clipboardHistoryManager.isInitialized) {
            runCatching { clipboardHistoryManager.getHistoryEntryContent(clipId) }.getOrNull()
        } else null
        if (clipContent == null) {
            KeyboardSwitcher.getInstance().showToast("Clip unavailable", true)
            if (this::keyboardActionListener.isInitialized) {
                runCatching { keyboardActionListener.onReleaseKey(KeyCode.NOT_SPECIFIED, false) }
            }
            return
        }

        val ime = findLatinIme(context)
        val ic = ime?.currentInputConnection
        var pasted = false
        if (clipContent.filename != null) {
            val safeName = clipContent.filename.takeIf { it.isNotBlank() }?.let { File(it).name }
            val clipFile = safeName?.let { File(ClipboardDao.resolveClipFilesDir(context), it) }
            if (clipFile == null || !clipFile.isFile) {
                KeyboardSwitcher.getInstance().showToast("Clip file unavailable", true)
            } else {
                val info = clipContent.getContentInfo(context)
                if (info == null) {
                    KeyboardSwitcher.getInstance().showToast("Clip file unavailable", true)
                } else if (ime != null && ic == null) {
                    KeyboardSwitcher.getInstance().showToast("Edit box rejected paste", true)
                } else {
                    val editorInfo = ime?.currentInputEditorInfo
                    val editorMimes = if (editorInfo != null) {
                        EditorInfoCompat.getContentMimeTypes(editorInfo)
                    } else {
                        emptyArray()
                    }
                    if (editorMimes.isNotEmpty() && editorMimes.none { info.description.hasMimeType(it) }) {
                        KeyboardSwitcher.getInstance().showToast("This field doesn't support pasting this file", true)
                    } else if (this::keyboardActionListener.isInitialized) {
                        pasted = runCatching { keyboardActionListener.onContent(info) }.isSuccess
                        KeyboardSwitcher.getInstance().showToast(
                            if (pasted) "Pasted" else "Edit box rejected paste",
                            true
                        )
                    }
                }
            }
        } else if (!clipContent.text.isNullOrEmpty()) {
            if (ime != null && ic == null) {
                KeyboardSwitcher.getInstance().showToast("Edit box rejected paste", true)
            } else if (this::keyboardActionListener.isInitialized) {
                pasted = runCatching { keyboardActionListener.onTextInput(clipContent.text) }.isSuccess
                KeyboardSwitcher.getInstance().showToast(
                    if (pasted) "Pasted" else "Edit box rejected paste",
                    true
                )
            }
        } else {
            KeyboardSwitcher.getInstance().showToast("Clip unavailable", true)
        }

        if (this::keyboardActionListener.isInitialized) {
            runCatching { keyboardActionListener.onReleaseKey(KeyCode.NOT_SPECIFIED, false) }
            if (pasted && runCatching { Settings.getValues().mAlphaAfterClipHistoryEntry }.getOrDefault(false)) {
                runCatching {
                    keyboardActionListener.onCodeInput(
                        KeyCode.ALPHA,
                        Constants.NOT_A_COORDINATE,
                        Constants.NOT_A_COORDINATE,
                        false
                    )
                }
            }
        }
    }

    override fun onClipInserted(position: Int) {
        runSafeRecyclerUpdate {
            clipboardAdapter.syncFromManager()
            clipboardRecyclerView.updateEmptyState()
            if (clipboardAdapter.itemCount > 0) {
                val target = position.coerceIn(0, clipboardAdapter.itemCount - 1)
                clipboardRecyclerView.smoothScrollToPosition(target)
            }
        }
    }

    override fun onClipsRemoved(position: Int, count: Int) {
        runSafeRecyclerUpdate {
            val active = activeMenuEntry
            if (active != null && this::clipboardHistoryManager.isInitialized &&
                clipboardHistoryManager.getHistoryEntryContent(active.id) == null
            ) {
                closeCardMenu()
            }
            clipboardAdapter.syncFromManager()
            clipboardRecyclerView.updateEmptyState()
        }
    }

    override fun onClipMoved(oldPosition: Int, newPosition: Int) {
        runSafeRecyclerUpdate {
            clipboardAdapter.syncFromManager()
            clipboardRecyclerView.updateEmptyState()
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
        if (::clipboardHistoryManager.isInitialized && key == Settings.PREF_CLIPBOARD_HISTORY_PINNED_FIRST) {
            Settings.getInstance().onSharedPreferenceChanged(prefs, key)
            clipboardHistoryManager.sortHistoryEntries()
            syncAdapter()
        }
    }
}
