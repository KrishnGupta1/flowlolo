package com.flowlolo.keyboard.latin.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import com.flowlolo.keyboard.latin.KeyboardWrapperView
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.common.ColorType
import com.flowlolo.keyboard.latin.common.Constants
import com.flowlolo.keyboard.latin.define.DebugFlags
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.settings.SettingsValues
import com.flowlolo.keyboard.latin.settings.maxFloatingHeightPx
import com.flowlolo.keyboard.latin.settings.maxFloatingWidthPx
import com.flowlolo.keyboard.latin.settings.minFloatingHeightPx
import com.flowlolo.keyboard.latin.settings.minFloatingWidthPx
import com.flowlolo.keyboard.latin.settings.readFloatingHeight
import com.flowlolo.keyboard.latin.settings.readFloatingWidth
import com.flowlolo.keyboard.latin.settings.readFloatingX
import com.flowlolo.keyboard.latin.settings.readFloatingY
import com.flowlolo.keyboard.latin.settings.resetFloatingBounds
import com.flowlolo.keyboard.latin.settings.setFloatingKeyboardEnabled
import com.flowlolo.keyboard.latin.settings.setFloatingPosition
import com.flowlolo.keyboard.latin.settings.setFloatingSize

object FloatingKeyboardUtils {
    private val TAG = this::class.java.simpleName
    private val windowFrame = Rect()
    private var extraHeight = 0f
    private var isAdjustingBounds = false

    @JvmStatic
    fun setFloating(view: View?) {
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val context = view.context
        val bounds = updateVisibleBounds(view)
        val availableWidth = bounds.width().coerceAtLeast(1)
        val availableHeight = bounds.height().coerceAtLeast(1)

        view.findViewById<View>(R.id.floating_top_bar)?.isVisible = true
        view.findViewById<View>(R.id.float_handle_container)?.isVisible = true
        styleFloatingControls(view)

        extraHeight = computeExtraHeight(view)

        val sv: SettingsValues? = Settings.getValues()
        val showToolbarOnly = runCatching { Settings.getInstance().readShowToolbarOnly() }.getOrDefault(false)
        val maxW = maxFloatingWidthPx(context, availableWidth)
        val minW = minFloatingWidthPx(context, maxW)
        val maxH = minOf(
            maxFloatingHeightPx(context, availableHeight),
            (availableHeight - extraHeight.toInt()).coerceAtLeast(1)
        ).coerceAtLeast(1)
        val minH = minFloatingHeightPx(context, maxH)

        val rawW = sv?.mFloatingWidth ?: readFloatingWidth(context)
        val rawH = if (showToolbarOnly) 0 else (sv?.mFloatingHeight ?: readFloatingHeight(context))
        val clampedW = rawW.coerceIn(minW, maxW)
        val clampedH = if (showToolbarOnly) 0 else rawH.coerceIn(minH, maxH)

        if (!isAdjustingBounds && sv != null && !showToolbarOnly && (clampedW != sv.mFloatingWidth || clampedH != sv.mFloatingHeight)) {
            isAdjustingBounds = true
            try {
                setFloatingSize(context, clampedW, clampedH)
                runCatching { KeyboardSwitcher.getInstance().reloadKeyboard() }
            } finally {
                isAdjustingBounds = false
            }
        }

        val maxX = (availableWidth - clampedW).coerceAtLeast(0)
        val maxY = (availableHeight - extraHeight.toInt() - clampedH).coerceAtLeast(0)
        val savedX = readFloatingX(context)
        val savedY = readFloatingY(context)
        val (x, y) = readPosition(context, maxX, maxY)
        if (bounds.width() > 0 && bounds.height() > 0 && (savedX != x || savedY != y)) {
            setFloatingPosition(context, x, y)
        }

        val layoutChanged = lp.leftMargin != x ||
            lp.topMargin != y ||
            lp.width != clampedW ||
            lp.height != ViewGroup.LayoutParams.WRAP_CONTENT
        if (layoutChanged) {
            if (DebugFlags.DEBUG_ENABLED)
                Log.d(TAG, "place floating view at $x, $y, width $clampedW, height $clampedH")
            ViewLayoutUtils.placeViewAt(view, x, y, clampedW, ViewGroup.LayoutParams.WRAP_CONTENT)
            view.requestLayout()
        }

        val dragHandle = view.findViewById<View>(R.id.drag_handle)
        if (dragHandle != null && dragHandle.getTag(R.id.drag_handle) != true) {
            dragHandle.setTag(R.id.drag_handle, true)
            dragHandle.setDragListener(view)
        }
        val resizeHandle = view.findViewById<View>(R.id.resize_handle)
        if (resizeHandle != null && resizeHandle.getTag(R.id.resize_handle) != true) {
            resizeHandle.setTag(R.id.resize_handle, true)
            resizeHandle.setResizeListener(view)
        }
        val dockBtn = view.findViewById<View>(R.id.btn_dock_floating)
        if (dockBtn != null && dockBtn.getTag(R.id.btn_dock_floating) != true) {
            dockBtn.setTag(R.id.btn_dock_floating, true)
            dockBtn.setOnClickListener {
                val wrapper = view.findViewById<KeyboardWrapperView>(R.id.keyboard_view_wrapper)
                val listener = wrapper?.keyboardActionListener
                if (listener != null) {
                    listener.onCodeInput(
                        KeyCode.TOGGLE_FLOATING_WINDOW,
                        Constants.NOT_A_COORDINATE,
                        Constants.NOT_A_COORDINATE,
                        false
                    )
                } else {
                    setFloatingKeyboardEnabled(view.context, false)
                    disableFloating(view)
                }
            }
        }
        val resetBtn = view.findViewById<View>(R.id.btn_reset_floating)
        if (resetBtn != null && resetBtn.getTag(R.id.btn_reset_floating) != true) {
            resetBtn.setTag(R.id.btn_reset_floating, true)
            resetBtn.setOnClickListener {
                resetFloatingBounds(view.context)
                runCatching { KeyboardSwitcher.getInstance().reloadKeyboard() }
                setFloating(view)
            }
        }
        @Suppress("UNUSED_VARIABLE")
        val unused = lp
    }

    @JvmStatic
    fun disableFloating(view: View?) {
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        view.findViewById<View>(R.id.floating_top_bar)?.isGone = true
        view.findViewById<View>(R.id.float_handle_container)?.isGone = true
        if (lp.width == ViewGroup.LayoutParams.MATCH_PARENT && lp.leftMargin == 0 && lp.topMargin == 0) return
        if (DebugFlags.DEBUG_ENABLED)
            Log.d(TAG, "disable floating view")
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT
        lp.leftMargin = 0
        lp.topMargin = 0
        view.layoutParams = lp
        view.requestLayout()
    }

    @JvmStatic
    fun getFloatingHandleHeight(resources: Resources) = resources.getDimension(R.dimen.config_floating_handle_height)

    @JvmStatic
    fun readPosition(context: Context, maxX: Int, maxY: Int): Pair<Int, Int> {
        // got a crash report where max was < 0 -> probably some crap like visibleDisplayFrame size 0
        val clampedMaxX = maxX.coerceAtLeast(0)
        val clampedMaxY = maxY.coerceAtLeast(0)
        val x = readFloatingX(context)
        val y = readFloatingY(context)
        return x.coerceIn(0, clampedMaxX) to y.coerceIn(0, clampedMaxY)
    }

    private fun updateVisibleBounds(view: View): Rect {
        val dm = view.resources.displayMetrics
        val fallbackW = dm.widthPixels.coerceAtLeast(1)
        val fallbackH = dm.heightPixels.coerceAtLeast(1)
        view.getWindowVisibleDisplayFrame(windowFrame)
        if (windowFrame.width() <= 0 || windowFrame.height() <= 0) {
            windowFrame.set(0, 0, fallbackW, fallbackH)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            // On Android 15+ (edge-to-edge) getWindowVisibleDisplayFrame can include the area behind the navbar
            val navBarBottom = ViewCompat.getRootWindowInsets(view)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            if (navBarBottom in 1 until windowFrame.height()) {
                windowFrame.bottom -= navBarBottom
            }
        }
        return windowFrame
    }

    private fun computeExtraHeight(view: View): Float {
        val res = view.resources
        val density = res.displayMetrics.density.coerceAtLeast(1f)
        val topBar = view.findViewById<View>(R.id.floating_top_bar)
        val composeOverlay = view.findViewById<View>(R.id.flowlolo_compose_overlay)
        val stripContainer = view.findViewById<View>(R.id.strip_container)
        val bottomHandles = view.findViewById<View>(R.id.float_handle_container)

        val topBarH = if (topBar?.visibility == View.VISIBLE) {
            if (topBar.height > 0) topBar.height.toFloat() else 28f * density
        } else 0f
        val overlayH = if (composeOverlay?.visibility == View.VISIBLE) composeOverlay.height.toFloat() else 0f
        val sv: SettingsValues? = Settings.getValues()
        val stripH = if (sv?.mToolbarMode == ToolbarMode.HIDDEN) 0f
        else if (stripContainer != null && stripContainer.visibility != View.VISIBLE) 0f
        else if (stripContainer != null && stripContainer.height > 0) stripContainer.height.toFloat()
        else getSuggestionStripHeight(res).toFloat()
        val bottomH = if (bottomHandles?.visibility == View.VISIBLE && bottomHandles.height > 0) {
            bottomHandles.height.toFloat()
        } else getFloatingHandleHeight(res)

        return topBarH + overlayH + stripH + bottomH
    }

    private fun styleFloatingControls(view: View) {
        val density = view.resources.displayMetrics.density.coerceAtLeast(1f)
        val colors = Settings.getValues()?.mColors
        val keyTextColor = colors?.get(ColorType.KEY_TEXT) ?: 0xFF334155.toInt()
        val topBar = view.findViewById<View>(R.id.floating_top_bar)
        if (topBar != null && topBar.getTag(R.id.floating_top_bar) == keyTextColor) return
        topBar?.setTag(R.id.floating_top_bar, keyTextColor)

        view.findViewById<ImageView>(R.id.drag_handle)?.let { dragHandle ->
            val capsuleBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(ColorUtils.setAlphaComponent(keyTextColor, 26))
                setStroke((1f * density).toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(keyTextColor, 46))
            }
            val pillBar = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(ColorUtils.setAlphaComponent(keyTextColor, 175))
            }
            val pillDrawable = LayerDrawable(arrayOf(capsuleBg, pillBar)).apply {
                setLayerSize(0, (88f * density).toInt(), (16f * density).toInt())
                setLayerGravity(0, Gravity.CENTER)
                setLayerSize(1, (44f * density).toInt(), (4f * density).toInt().coerceAtLeast(2))
                setLayerGravity(1, Gravity.CENTER)
            }
            dragHandle.clearColorFilter()
            dragHandle.rotation = 0f
            dragHandle.scaleType = ImageView.ScaleType.CENTER
            dragHandle.setImageDrawable(pillDrawable)
        }

        val controlBgColor = ColorUtils.setAlphaComponent(keyTextColor, 22)
        val cornerRadius = 8f * density

        fun styleActionView(actionView: ImageView?) {
            if (actionView == null) return
            actionView.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                this.cornerRadius = cornerRadius
                setColor(controlBgColor)
            }
            if (colors != null) {
                colors.setColor(actionView, ColorType.KEY_ICON)
            } else {
                actionView.setColorFilter(keyTextColor)
            }
        }

        styleActionView(view.findViewById<ImageButton>(R.id.btn_dock_floating))
        styleActionView(view.findViewById<ImageButton>(R.id.btn_reset_floating))
        view.findViewById<ImageView>(R.id.resize_handle)?.let { resizeHandle ->
            resizeHandle.rotation = 45f
            styleActionView(resizeHandle)
        }
    }

    private fun getSuggestionStripHeight(resources: Resources): Int {
        val sv: SettingsValues? = Settings.getValues()
        return if (sv?.mToolbarMode == ToolbarMode.HIDDEN) 0
        else resources.getDimension(R.dimen.config_suggestions_strip_height).toInt()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.setDragListener(rootView: View) {
        var startX = 0f
        var startY = 0f
        var positionX = 0f
        var positionY = 0f
        setOnTouchListener { _, event ->
            val lp = rootView.layoutParams as? ViewGroup.MarginLayoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    updateVisibleBounds(rootView)
                    extraHeight = computeExtraHeight(rootView)
                    positionX = lp.leftMargin.toFloat()
                    positionY = lp.topMargin.toFloat()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    startX = event.rawX
                    startY = event.rawY
                    val sv: SettingsValues? = Settings.getValues()
                    val availableWidth = windowFrame.width().coerceAtLeast(1)
                    val availableHeight = windowFrame.height().coerceAtLeast(1)
                    val currentW = (sv?.mFloatingWidth ?: readFloatingWidth(context)).coerceAtMost(availableWidth)
                    val currentH = actualFloatingHeight(context).coerceAtMost(availableHeight)
                    val maxX = (availableWidth - currentW).coerceAtLeast(0).toFloat()
                    val maxY = (availableHeight - extraHeight - currentH).coerceAtLeast(0f)
                    positionX = (positionX + dx).coerceIn(0f, maxX)
                    positionY = (positionY + dy).coerceIn(0f, maxY)
                    lp.leftMargin = positionX.toInt()
                    lp.topMargin = positionY.toInt()
                    setFloatingPosition(context, lp.leftMargin, lp.topMargin)
                    rootView.layoutParams = lp
                    rootView.requestLayout()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    setFloatingPosition(context, lp.leftMargin, lp.topMargin)
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.setResizeListener(rootView: View) {
        var startX = 0f
        var startY = 0f
        var currentWidth = 0f
        var currentHeight = 0f
        var lastAppliedW = 0
        var lastAppliedH = 0
        setOnTouchListener { _, event ->
            val lp = rootView.layoutParams as? ViewGroup.MarginLayoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    updateVisibleBounds(rootView)
                    extraHeight = computeExtraHeight(rootView)
                    val sv: SettingsValues? = Settings.getValues()
                    val showToolbarOnly = runCatching { Settings.getInstance().readShowToolbarOnly() }.getOrDefault(false)
                    currentWidth = (sv?.mFloatingWidth ?: readFloatingWidth(context)).toFloat()
                    currentHeight = if (showToolbarOnly) 0f else (sv?.mFloatingHeight ?: readFloatingHeight(context)).toFloat()
                    lastAppliedW = currentWidth.toInt()
                    lastAppliedH = currentHeight.toInt()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    startX = event.rawX
                    startY = event.rawY
                    val availableWidth = windowFrame.width().coerceAtLeast(1)
                    val availableHeight = windowFrame.height().coerceAtLeast(1)
                    val maxWidth = minOf(
                        maxFloatingWidthPx(context, availableWidth),
                        (availableWidth - lp.leftMargin).coerceAtLeast(1)
                    ).coerceAtLeast(1)
                    val minWidth = minFloatingWidthPx(context, maxWidth)
                    val maxHeight = minOf(
                        maxFloatingHeightPx(context, availableHeight),
                        (availableHeight - extraHeight.toInt() - lp.topMargin).coerceAtLeast(1)
                    ).coerceAtLeast(1)
                    val minHeight = minFloatingHeightPx(context, maxHeight)
                    val showToolbarOnly = runCatching { Settings.getInstance().readShowToolbarOnly() }.getOrDefault(false)
                    currentWidth = (currentWidth + dx).coerceIn(minWidth.toFloat(), maxWidth.toFloat())
                    currentHeight = if (showToolbarOnly) 0f else (currentHeight + dy).coerceIn(minHeight.toFloat(), maxHeight.toFloat())
                    val newWidth = currentWidth.toInt()
                    val newHeight = if (showToolbarOnly) readFloatingHeight(context) else currentHeight.toInt()
                    if (newWidth != lastAppliedW || (!showToolbarOnly && newHeight != lastAppliedH)) {
                        lastAppliedW = newWidth
                        lastAppliedH = newHeight
                        setFloatingSize(context, newWidth, newHeight)
                        lp.width = newWidth
                        rootView.layoutParams = lp
                        runCatching { KeyboardSwitcher.getInstance().reloadKeyboard() }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
    }

    // mFloatingHeight does not consider whether everything or only the toolbar is shown
    private fun actualFloatingHeight(context: Context): Int {
        val showToolbarOnly = runCatching { Settings.getInstance().readShowToolbarOnly() }.getOrDefault(false)
        if (showToolbarOnly) return 0
        return Settings.getValues()?.mFloatingHeight ?: readFloatingHeight(context)
    }
}
