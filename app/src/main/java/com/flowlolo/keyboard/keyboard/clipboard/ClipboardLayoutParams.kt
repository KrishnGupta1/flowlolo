// SPDX-License-Identifier: GPL-3.0-only

package com.flowlolo.keyboard.keyboard.clipboard

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.flowlolo.keyboard.keyboard.internal.KeyboardParams
import com.flowlolo.keyboard.latin.R
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.ResourceUtils
import kotlin.math.roundToInt

class ClipboardLayoutParams(ctx: Context) {

    private val cardGapPx: Int
    private val halfCardGapPx: Int
    val bottomRowKeyboardHeight: Int

    init {
        val res = ctx.resources
        val sv = Settings.getValues()
        val defaultKeyboardHeight = ResourceUtils.getSecondaryKeyboardHeight(res, sv)

        val keyVerticalGap = (res.getFraction(
            R.fraction.config_key_vertical_gap_holo,
            defaultKeyboardHeight,
            defaultKeyboardHeight
        ) * sv.mKeyGapScale).toInt()
        val bottomPadding = (res.getFraction(
            R.fraction.config_keyboard_bottom_padding_holo,
            defaultKeyboardHeight,
            defaultKeyboardHeight
        ) * sv.mBottomPaddingScale).toInt()
        val topPadding = res.getFraction(
            R.fraction.config_keyboard_top_padding_holo,
            defaultKeyboardHeight,
            defaultKeyboardHeight
        ).toInt()

        val rowCount = KeyboardParams.DEFAULT_KEYBOARD_ROWS + if (sv.mShowsNumberRow) 1 else 0
        bottomRowKeyboardHeight = (defaultKeyboardHeight - bottomPadding - topPadding) / rowCount - keyVerticalGap / 2

        val density = res.displayMetrics.density
        cardGapPx = (8f * density).roundToInt().coerceAtLeast(1)
        halfCardGapPx = (4f * density).roundToInt().coerceAtLeast(1)
    }

    fun setListProperties(recycler: RecyclerView) {
        val lp = recycler.layoutParams ?: return
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT
        recycler.layoutParams = lp
    }

    fun setItemProperties(view: View) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        lp.topMargin = halfCardGapPx
        lp.bottomMargin = halfCardGapPx
        lp.marginStart = halfCardGapPx
        lp.marginEnd = halfCardGapPx
        view.layoutParams = lp
    }
}
