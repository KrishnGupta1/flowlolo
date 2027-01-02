// SPDX-License-Identifier: GPL-3.0-only

package com.flowlolo.keyboard.latin

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ImageButton
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.flowlolo.keyboard.keyboard.KeyboardActionListener
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.keyboard.internal.KeyboardIconsSet
import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import com.flowlolo.keyboard.latin.common.ColorType
import com.flowlolo.keyboard.latin.common.Constants
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.settings.SettingsValues
import com.flowlolo.keyboard.latin.settings.createPrefKeyForBooleanSettings
import com.flowlolo.keyboard.latin.settings.findIndexOfDefaultSetting
import com.flowlolo.keyboard.latin.utils.FoldableUtils
import com.flowlolo.keyboard.latin.utils.prefs
import kotlin.math.abs
import kotlin.math.roundToInt

class KeyboardWrapperView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyle: Int = 0
) : FrameLayout(context, attrs, defStyle), View.OnClickListener {

    var keyboardActionListener: KeyboardActionListener? = null

    private lateinit var stopOneHandedModeBtn: ImageButton
    private lateinit var switchOneHandedModeBtn: ImageButton
    private lateinit var moveOneHandedModeBtn: ImageButton
    private lateinit var resizeOneHandedModeBtn: ImageButton
    private lateinit var resetOneHandedModeBtn: ImageButton

    private var verticalOffsetPx = 0
    private var dragPreviewOffsetX = 0f
    private var isAdjustingOneHanded = false

    private val bracketPath = Path()
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val frameBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    var oneHandedModeEnabled = false
        set(enabled) {
            field = enabled
            if (enabled) {
                verticalOffsetPx = readVerticalOffsetPx()
            } else {
                dragPreviewOffsetX = 0f
                isAdjustingOneHanded = false
            }
            updateViewsVisibility()
            requestLayout()
            invalidate()
        }

    var oneHandedGravity = Gravity.NO_GRAVITY
        set(value) {
            field = value
            updateSwitchButtonSide()
            requestLayout()
            invalidate()
        }

    @SuppressLint("ClickableViewAccessibility")
    override fun onFinishInflate() {
        super.onFinishInflate()
        val keyboardIconsSet = KeyboardIconsSet.instance
        keyboardIconsSet.loadIcons(context)

        stopOneHandedModeBtn = findViewById(R.id.btn_stop_one_handed_mode)
        stopOneHandedModeBtn.setImageDrawable(
            keyboardIconsSet.getNewDrawable(KeyboardIconsSet.NAME_STOP_ONEHANDED_KEY, context)
                ?: ContextCompat.getDrawable(context, R.drawable.sym_keyboard_stop_onehanded_rounded)
        )
        switchOneHandedModeBtn = findViewById(R.id.btn_switch_one_handed_mode)
        switchOneHandedModeBtn.setImageDrawable(
            keyboardIconsSet.getNewDrawable(KeyboardIconsSet.NAME_SWITCH_ONEHANDED_KEY, context)
                ?: ContextCompat.getDrawable(context, R.drawable.ic_arrow_left_rounded)
        )
        moveOneHandedModeBtn = findViewById(R.id.move_one_handed_mode)
        moveOneHandedModeBtn.setImageDrawable(
            ContextCompat.getDrawable(context, R.drawable.ic_dpad_rounded)?.mutate()
        )
        resizeOneHandedModeBtn = findViewById(R.id.btn_resize_one_handed_mode)
        resizeOneHandedModeBtn.setImageDrawable(
            keyboardIconsSet.getNewDrawable(KeyboardIconsSet.NAME_RESIZE_ONEHANDED_KEY, context)
                ?: ContextCompat.getDrawable(context, R.drawable.ic_arrow_horizontal_rounded)
        )
        resetOneHandedModeBtn = findViewById(R.id.btn_reset_one_handed_mode)
        resetOneHandedModeBtn.setImageDrawable(
            ContextCompat.getDrawable(context, R.drawable.ic_undo_rounded)?.mutate()
        )

        val padPx = (5f * resources.displayMetrics.density).roundToInt()
        val movePadPx = (6f * resources.displayMetrics.density).roundToInt()
        stopOneHandedModeBtn.setPadding(padPx, padPx, padPx, padPx)
        switchOneHandedModeBtn.setPadding(padPx, padPx, padPx, padPx)
        moveOneHandedModeBtn.setPadding(movePadPx, movePadPx, movePadPx, movePadPx)
        resizeOneHandedModeBtn.setPadding(padPx, padPx, padPx, padPx)
        resetOneHandedModeBtn.setPadding(padPx, padPx, padPx, padPx)

        updateViewsVisibility()

        stopOneHandedModeBtn.setOnClickListener(this)
        switchOneHandedModeBtn.setOnClickListener(this)
        resetOneHandedModeBtn.setOnClickListener(this)

        var x = 0f
        resizeOneHandedModeBtn.setOnTouchListener { _, motionEvent ->
            when (motionEvent.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x = motionEvent.rawX
                    isAdjustingOneHanded = true
                    invalidate()
                }
                MotionEvent.ACTION_MOVE -> {
                    // performance is not great because settings are reloaded and keyboard is redrawn
                    // on every move, but it's good enough
                    val sign = if (oneHandedGravity == Gravity.LEFT) 1f else -1f
                    val density = resources.displayMetrics.density.coerceAtLeast(1f)
                    val changePercent = 2f * sign * (x - motionEvent.rawX) / density
                    if (abs(changePercent) < 1f) return@setOnTouchListener true
                    x = motionEvent.rawX
                    val sv: SettingsValues? = Settings.getValues()
                    val landscape = (sv?.mDisplayOrientation ?: resources.configuration.orientation) == Configuration.ORIENTATION_LANDSCAPE
                    val split = sv?.mIsSplitKeyboardEnabled ?: false
                    val oldScale = Settings.readOneHandedModeScale(context.prefs(), landscape, split, FoldableUtils.isFolded)
                    val newScale = (oldScale + changePercent / 100f).coerceIn(0.5f, 2.5f)
                    if (newScale == oldScale) return@setOnTouchListener true
                    runCatching {
                        Settings.getInstance().writeOneHandedModeScale(newScale)
                        KeyboardSwitcher.getInstance().setOneHandedModeEnabled(true, true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    x = 0f
                    isAdjustingOneHanded = false
                    invalidate()
                }
            }
            true
        }

        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startBottomOffset = 0
        moveOneHandedModeBtn.setOnTouchListener { _, motionEvent ->
            when (motionEvent.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = motionEvent.rawX
                    downRawY = motionEvent.rawY
                    startBottomOffset = verticalOffsetPx
                    dragPreviewOffsetX = 0f
                    isAdjustingOneHanded = true
                    invalidate()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val totalDx = motionEvent.rawX - downRawX
                    val totalDy = motionEvent.rawY - downRawY
                    if (abs(totalDx) >= touchSlop || abs(totalDy) >= touchSlop) {
                        val kbH = getActiveKeyboardContentView()?.measuredHeight ?: 0
                        val maxLift = computeMaxBottomOffsetPx(kbH)
                        verticalOffsetPx = (startBottomOffset - totalDy.roundToInt()).coerceIn(0, maxLift)
                        val spareWidth = computeSpareWidth()
                        val isLeft = oneHandedGravity == Gravity.LEFT
                        dragPreviewOffsetX = if (isLeft) {
                            totalDx.coerceIn(0f, spareWidth.toFloat())
                        } else {
                            totalDx.coerceIn(-spareWidth.toFloat(), 0f)
                        }
                        requestLayout()
                        invalidate()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val spareWidth = computeSpareWidth()
                    val density = resources.displayMetrics.density.coerceAtLeast(1f)
                    val switchThreshold = (spareWidth * 0.35f).coerceIn(12f * density, 24f * density)
                    val shouldFlip = spareWidth > 0 && abs(dragPreviewOffsetX) >= switchThreshold
                    dragPreviewOffsetX = 0f
                    isAdjustingOneHanded = false
                    writeVerticalOffsetPx(verticalOffsetPx)
                    if (shouldFlip && motionEvent.actionMasked == MotionEvent.ACTION_UP) {
                        val listener = keyboardActionListener
                        if (listener != null) {
                            listener.onCodeInput(
                                KeyCode.SWITCH_ONE_HANDED_MODE,
                                Constants.NOT_A_COORDINATE,
                                Constants.NOT_A_COORDINATE,
                                false /* isKeyRepeat */
                            )
                        } else {
                            switchOneHandedModeSide()
                        }
                    }
                    requestLayout()
                    invalidate()
                    true
                }
                else -> false
            }
        }

        applyOneHandedButtonStyles()
    }

    private fun applyOneHandedButtonStyles() {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val colors = Settings.getValues()?.mColors
        val iconFallbackColor = colors?.get(ColorType.KEY_TEXT) ?: 0xFF1E293B.toInt()
        val circleBgColor = colors?.get(ColorType.FUNCTIONAL_KEY_BACKGROUND) ?: 0xFFE2E8F0.toInt()
        val strokeColor = ColorUtils.setAlphaComponent(iconFallbackColor, 45)
        val strokePx = (1f * density).roundToInt().coerceAtLeast(1)

        fun styleUtilityButton(btn: ImageButton) {
            btn.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(circleBgColor)
                setStroke(strokePx, strokeColor)
            }
            if (colors != null) {
                colors.setColor(btn, ColorType.ONE_HANDED_MODE_BUTTON)
            } else {
                btn.setColorFilter(iconFallbackColor)
            }
        }

        styleUtilityButton(stopOneHandedModeBtn)
        styleUtilityButton(switchOneHandedModeBtn)
        styleUtilityButton(resizeOneHandedModeBtn)
        styleUtilityButton(resetOneHandedModeBtn)

        moveOneHandedModeBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(COLOR_BLUE_PRIMARY)
            setStroke((1.5f * density).roundToInt().coerceAtLeast(1), COLOR_BLUE_RING)
        }
        moveOneHandedModeBtn.setColorFilter(Color.WHITE)
    }

    @SuppressLint("RtlHardcoded")
    fun switchOneHandedModeSide() {
        oneHandedGravity = if (oneHandedGravity == Gravity.LEFT) Gravity.RIGHT else Gravity.LEFT
    }

    private fun updateViewsVisibility() {
        val vis = if (oneHandedModeEnabled) VISIBLE else GONE
        stopOneHandedModeBtn.visibility = vis
        switchOneHandedModeBtn.visibility = vis
        moveOneHandedModeBtn.visibility = vis
        resizeOneHandedModeBtn.visibility = vis
        resetOneHandedModeBtn.visibility = vis
    }

    @SuppressLint("RtlHardcoded")
    private fun updateSwitchButtonSide() {
        switchOneHandedModeBtn.scaleX = if (oneHandedGravity == Gravity.LEFT) -1f else 1f
    }

    override fun onClick(view: View) {
        when {
            view === stopOneHandedModeBtn -> {
                val listener = keyboardActionListener
                if (listener != null) {
                    listener.onCodeInput(
                        KeyCode.TOGGLE_ONE_HANDED_MODE,
                        Constants.NOT_A_COORDINATE,
                        Constants.NOT_A_COORDINATE,
                        false /* isKeyRepeat */
                    )
                } else {
                    oneHandedModeEnabled = false
                }
            }
            view === switchOneHandedModeBtn -> {
                val listener = keyboardActionListener
                if (listener != null) {
                    listener.onCodeInput(
                        KeyCode.SWITCH_ONE_HANDED_MODE,
                        Constants.NOT_A_COORDINATE,
                        Constants.NOT_A_COORDINATE,
                        false /* isKeyRepeat */
                    )
                } else {
                    switchOneHandedModeSide()
                }
            }
            view === resetOneHandedModeBtn -> {
                resetOneHandedAdjustments()
            }
        }
    }

    private fun resetOneHandedAdjustments() {
        verticalOffsetPx = 0
        dragPreviewOffsetX = 0f
        isAdjustingOneHanded = false
        writeVerticalOffsetPx(0)
        runCatching {
            if (Settings.getInstance().current != null) {
                Settings.getInstance().writeOneHandedModeScale(Defaults.PREF_ONE_HANDED_SCALE)
                KeyboardSwitcher.getInstance().setOneHandedModeEnabled(true, true)
            }
        }
        requestLayout()
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (oneHandedModeEnabled) {
            return true
        }
        return super.onTouchEvent(event)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (!oneHandedModeEnabled) return
        val keyboardView = getActiveKeyboardContentView() ?: return
        val kbH = keyboardView.measuredHeight
        if (kbH <= 0) return
        val maxLift = computeMaxBottomOffsetPx(kbH)
        val clampedLift = verticalOffsetPx.coerceIn(0, maxLift)
        verticalOffsetPx = clampedLift
        val desiredH = kbH + clampedLift
        val specMode = MeasureSpec.getMode(heightMeasureSpec)
        val specSize = MeasureSpec.getSize(heightMeasureSpec)
        val finalH = if (specMode == MeasureSpec.AT_MOST && specSize > 0) desiredH.coerceAtMost(specSize) else desiredH
        setMeasuredDimension(measuredWidth, finalH)
    }

    @SuppressLint("RtlHardcoded")
    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        if (!oneHandedModeEnabled) {
            super.onLayout(changed, left, top, right, bottom)
            return
        }

        val isLeftGravity = oneHandedGravity == Gravity.LEFT
        val width = right - left
        val height = bottom - top
        val keyboardView = getActiveKeyboardContentView() ?: run {
            super.onLayout(changed, left, top, right, bottom)
            return
        }
        val kbW = keyboardView.measuredWidth
        val kbH = keyboardView.measuredHeight
        val spareWidth = (width - kbW).coerceAtLeast(0)
        val dockedKeyboardLeft = if (isLeftGravity) 0 else spareWidth
        val keyboardLeft = (dockedKeyboardLeft + dragPreviewOffsetX.roundToInt()).coerceIn(0, spareWidth)
        val maxLift = (height - kbH).coerceAtLeast(0)
        val clampedLift = verticalOffsetPx.coerceIn(0, maxLift)
        val keyboardTop = (height - kbH - clampedLift).coerceAtLeast(0)

        keyboardView.layout(
            keyboardLeft,
            keyboardTop,
            keyboardLeft + kbW,
            keyboardTop + kbH
        )

        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val buttonsLeft = if (isLeftGravity) kbW else 0
        val stripCenterX = buttonsLeft + spareWidth / 2
        val horizontalMargin = (3f * density).toInt()
        val maxControlWidth = (spareWidth - horizontalMargin * 2).coerceAtLeast(0)
        val slotHeight = if (kbH > 0) kbH / 5 else 0
        val maxControlHeight = (slotHeight * 0.86f).toInt().coerceAtLeast(0)
        val standardSize = minOf((36f * density).toInt(), maxControlWidth, maxControlHeight).coerceAtLeast(0)
        val moveSize = minOf((42f * density).toInt(), maxControlWidth, maxControlHeight).coerceAtLeast(0)

        fun View.layoutCenteredAt(yFraction: Float, size: Int) {
            val cy = keyboardTop + (kbH * yFraction).toInt()
            val half = size / 2
            val l = stripCenterX - half
            val t = cy - half
            layout(l, t, l + size, t + size)
        }

        stopOneHandedModeBtn.layoutCenteredAt(0.10f, standardSize)
        switchOneHandedModeBtn.layoutCenteredAt(0.30f, standardSize)
        moveOneHandedModeBtn.layoutCenteredAt(0.50f, moveSize)
        resizeOneHandedModeBtn.layoutCenteredAt(0.70f, standardSize)
        resetOneHandedModeBtn.layoutCenteredAt(0.90f, standardSize)

        findViewById<View?>(R.id.backgroundGatheringIndicator)?.let { indicator ->
            if (indicator.visibility != GONE) {
                indicator.layout(
                    keyboardLeft,
                    keyboardTop,
                    keyboardLeft + indicator.measuredWidth,
                    keyboardTop + indicator.measuredHeight
                )
            }
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!oneHandedModeEnabled) return
        val keyboardView = getActiveKeyboardContentView() ?: return
        if (keyboardView.visibility != VISIBLE || keyboardView.width <= 0 || keyboardView.height <= 0) return

        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val strokeWidth = (if (isAdjustingOneHanded) 3.2f else 2.5f) * density
        val inset = strokeWidth / 2f + 1f * density
        val l = keyboardView.left + inset
        val t = keyboardView.top + inset
        val r = keyboardView.right - inset
        val b = keyboardView.bottom - inset
        if (r <= l || b <= t) return

        frameBorderPaint.color = if (isAdjustingOneHanded) COLOR_FRAME_BORDER_ACTIVE else COLOR_FRAME_BORDER_REST
        frameBorderPaint.strokeWidth = 1f * density
        canvas.drawRect(l, t, r, b, frameBorderPaint)

        bracketPaint.color = if (isAdjustingOneHanded) COLOR_BLUE_PRIMARY else COLOR_BLUE_REST
        bracketPaint.strokeWidth = strokeWidth
        val arm = minOf(16f * density, (r - l) * 0.14f, (b - t) * 0.16f)

        bracketPath.reset()
        // Top-left bracket
        bracketPath.moveTo(l, t + arm)
        bracketPath.lineTo(l, t)
        bracketPath.lineTo(l + arm, t)
        // Top-right bracket
        bracketPath.moveTo(r - arm, t)
        bracketPath.lineTo(r, t)
        bracketPath.lineTo(r, t + arm)
        // Bottom-left bracket
        bracketPath.moveTo(l, b - arm)
        bracketPath.lineTo(l, b)
        bracketPath.lineTo(l + arm, b)
        // Bottom-right bracket
        bracketPath.moveTo(r - arm, b)
        bracketPath.lineTo(r, b)
        bracketPath.lineTo(r, b - arm)

        canvas.drawPath(bracketPath, bracketPaint)
    }

    private fun getActiveKeyboardContentView(): View? {
        KeyboardSwitcher.getInstance().visibleKeyboardView?.takeIf {
            it.parent === this && it.visibility != GONE
        }?.let { return it }
        return findViewById<View?>(R.id.keyboard_view)?.takeIf { it.visibility != GONE }
    }

    private fun computeSpareWidth(): Int {
        val kbW = getActiveKeyboardContentView()?.measuredWidth ?: return 0
        return (width - kbW).coerceAtLeast(0)
    }

    private fun computeMaxBottomOffsetPx(kbHeight: Int): Int {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val screenH = resources.displayMetrics.heightPixels
        val hardCap = (120f * density).toInt()
        if (screenH <= 0) return hardCap
        val percentCap = (screenH * 0.25f).toInt()
        val headroomCap = (screenH - kbHeight - (140f * density).toInt()).coerceAtLeast(0)
        return minOf(hardCap, percentCap, headroomCap).coerceAtLeast(0)
    }

    private fun verticalOffsetPrefKey(): String {
        val sv: SettingsValues? = Settings.getValues()
        val landscape = (sv?.mDisplayOrientation ?: resources.configuration.orientation) == Configuration.ORIENTATION_LANDSCAPE
        val split = sv?.mIsSplitKeyboardEnabled ?: false
        val index = findIndexOfDefaultSetting(landscape, split, FoldableUtils.isFolded)
        return createPrefKeyForBooleanSettings(PREF_ONE_HANDED_VERTICAL_OFFSET_PREFIX, index, 3)
    }

    private fun readVerticalOffsetPx(): Int =
        context.prefs().getInt(verticalOffsetPrefKey(), 0).coerceAtLeast(0)

    private fun writeVerticalOffsetPx(offsetPx: Int) {
        context.prefs().edit().putInt(verticalOffsetPrefKey(), offsetPx.coerceAtLeast(0)).apply()
    }

    companion object {
        private const val PREF_ONE_HANDED_VERTICAL_OFFSET_PREFIX = "one_handed_mode_vertical_offset"
        private const val COLOR_BLUE_REST = 0xFF3B82F6.toInt()
        private const val COLOR_BLUE_PRIMARY = 0xFF2563EB.toInt()
        private const val COLOR_BLUE_RING = 0xFF93C5FD.toInt()
        private const val COLOR_FRAME_BORDER_REST = 0x453B82F6
        private const val COLOR_FRAME_BORDER_ACTIVE = 0x752563EB
    }
}
