// SPDX-License-Identifier: GPL-3.0-only
package com.flowlolo.keyboard.latin.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings.Global
import androidx.core.content.edit
import com.flowlolo.keyboard.latin.utils.prefs
import kotlinx.serialization.json.Json

fun customIconNames(prefs: SharedPreferences) = runCatching {
    Json.decodeFromString<Map<String, String>>(prefs.getString(Settings.PREF_CUSTOM_ICON_NAMES, Defaults.PREF_CUSTOM_ICON_NAMES)!!)
}.getOrElse { emptyMap() }

@SuppressLint("DiscouragedApi")
fun customIconIds(context: Context, prefs: SharedPreferences) = customIconNames(prefs)
    .mapNotNull { entry ->
        val id = runCatching { context.resources.getIdentifier(entry.value, "drawable", context.packageName) }.getOrNull()
        id?.let { entry.key to it }
    }

/** Derive an index from a number of boolean [settingValues], used to access the matching default value in a defaults arraY */
fun findIndexOfDefaultSetting(vararg settingValues: Boolean): Int {
    var i = -1
    return settingValues.sumOf { i++; if (it) 1.shl(i) else 0 }
}

/** Create pref key that is derived from a [number] of boolean conditions. The [index] is as created by [findIndexOfDefaultSetting]. */
fun createPrefKeyForBooleanSettings(prefix: String, index: Int, number: Int): String =
    "${prefix}_${Array(number) { index.shr(it) % 2 == 1 }.joinToString("_")}"

fun getTransitionAnimationScale(context: Context) =
    Global.getFloat(context.contentResolver, Global.TRANSITION_ANIMATION_SCALE, 1f)

fun isFloatingKeyboardEnabled(context: Context) =
    context.prefs().getBoolean(Settings.PREF_FLOATING_ENABLED_PREFIX + context.resources.displayMetrics.widthPixels, false)

fun setFloatingKeyboardEnabled(context: Context, enabled: Boolean) =
    context.prefs().edit { putBoolean(Settings.PREF_FLOATING_ENABLED_PREFIX + context.resources.displayMetrics.widthPixels, enabled) }

private fun floatingConfigSuffix(context: Context): String {
    val dm = context.resources.displayMetrics
    return "${dm.widthPixels.coerceAtLeast(1)}x${dm.heightPixels.coerceAtLeast(1)}"
}

private fun readFloatingInt(context: Context, prefix: String, defaultValue: Int): Int {
    val prefs = context.prefs()
    val key = prefix + floatingConfigSuffix(context)
    if (prefs.contains(key)) {
        return prefs.getInt(key, defaultValue)
    }
    val legacyKey = prefix + context.resources.displayMetrics.widthPixels
    if (prefs.contains(legacyKey)) {
        return prefs.getInt(legacyKey, defaultValue)
    }
    return defaultValue
}

internal fun maxFloatingWidthPx(
    context: Context,
    availableWidth: Int = context.resources.displayMetrics.widthPixels
): Int = (availableWidth.coerceAtLeast(1) * 0.92f).toInt().coerceAtLeast(1)

internal fun minFloatingWidthPx(context: Context, maxWidth: Int): Int {
    val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    return (220f * density).toInt().coerceAtMost(maxWidth.coerceAtLeast(1))
}

internal fun maxFloatingHeightPx(
    context: Context,
    availableHeight: Int = context.resources.displayMetrics.heightPixels
): Int = (availableHeight.coerceAtLeast(1) * 0.85f).toInt().coerceAtLeast(1)

internal fun minFloatingHeightPx(context: Context, maxHeight: Int): Int {
    val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    val screenCap = (context.resources.displayMetrics.heightPixels.coerceAtLeast(1) * 0.55f).toInt().coerceAtLeast(1)
    return (170f * density).toInt().coerceAtMost(screenCap).coerceAtMost(maxHeight.coerceAtLeast(1))
}

internal fun defaultFloatingWidthPx(context: Context): Int {
    val dm = context.resources.displayMetrics
    val screenWidth = dm.widthPixels.coerceAtLeast(1)
    val density = dm.density.coerceAtLeast(1f)
    val maxWidth = maxFloatingWidthPx(context, screenWidth)
    val minWidth = minFloatingWidthPx(context, maxWidth)
    val targetWidth = minOf((340f * density).toInt(), (screenWidth * 0.78f).toInt())
    return targetWidth.coerceIn(minWidth, maxWidth)
}

internal fun defaultFloatingHeightPx(context: Context): Int {
    val dm = context.resources.displayMetrics
    val screenHeight = dm.heightPixels.coerceAtLeast(1)
    val density = dm.density.coerceAtLeast(1f)
    val maxHeight = maxFloatingHeightPx(context, screenHeight)
    val minHeight = minFloatingHeightPx(context, maxHeight)
    val targetHeight = minOf((240f * density).toInt(), (screenHeight * 0.34f).toInt())
    return targetHeight.coerceIn(minHeight, maxHeight)
}

fun readFloatingHeight(context: Context): Int {
    val maxHeight = maxFloatingHeightPx(context)
    val minHeight = minFloatingHeightPx(context, maxHeight)
    val defaultHeight = defaultFloatingHeightPx(context)
    return readFloatingInt(context, Settings.PREF_FLOATING_HEIGHT_PREFIX, defaultHeight)
        .coerceIn(minHeight, maxHeight)
}

fun readFloatingWidth(context: Context): Int {
    val maxWidth = maxFloatingWidthPx(context)
    val minWidth = minFloatingWidthPx(context, maxWidth)
    val defaultWidth = defaultFloatingWidthPx(context)
    return readFloatingInt(context, Settings.PREF_FLOATING_WIDTH_PREFIX, defaultWidth)
        .coerceIn(minWidth, maxWidth)
}

fun setFloatingSize(context: Context, width: Int, height: Int) {
    val maxWidth = maxFloatingWidthPx(context)
    val minWidth = minFloatingWidthPx(context, maxWidth)
    val maxHeight = maxFloatingHeightPx(context)
    val minHeight = minFloatingHeightPx(context, maxHeight)
    val suffix = floatingConfigSuffix(context)
    context.prefs().edit {
        putInt(Settings.PREF_FLOATING_WIDTH_PREFIX + suffix, width.coerceIn(minWidth, maxWidth))
        putInt(Settings.PREF_FLOATING_HEIGHT_PREFIX + suffix, height.coerceIn(minHeight, maxHeight))
    }
}

fun readFloatingX(context: Context): Int {
    val screenWidth = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
    val floatingWidth = readFloatingWidth(context)
    val maxX = (screenWidth - floatingWidth).coerceAtLeast(0)
    val defaultX = (maxX / 2).coerceAtLeast(0)
    return readFloatingInt(context, Settings.PREF_FLOATING_POS_X_PREFIX, defaultX).coerceIn(0, maxX)
}

fun readFloatingY(context: Context): Int {
    val screenHeight = context.resources.displayMetrics.heightPixels.coerceAtLeast(1)
    val floatingHeight = readFloatingHeight(context)
    val maxY = (screenHeight - floatingHeight).coerceAtLeast(0)
    val defaultY = (maxY * 2 / 3).coerceAtLeast(0)
    return readFloatingInt(context, Settings.PREF_FLOATING_POS_Y_PREFIX, defaultY).coerceIn(0, maxY)
}

fun setFloatingPosition(context: Context, x: Int, y: Int) {
    val dm = context.resources.displayMetrics
    val maxX = (dm.widthPixels.coerceAtLeast(1) - readFloatingWidth(context)).coerceAtLeast(0)
    val maxY = (dm.heightPixels.coerceAtLeast(1) - readFloatingHeight(context)).coerceAtLeast(0)
    val suffix = floatingConfigSuffix(context)
    context.prefs().edit {
        putInt(Settings.PREF_FLOATING_POS_X_PREFIX + suffix, x.coerceIn(0, maxX))
        putInt(Settings.PREF_FLOATING_POS_Y_PREFIX + suffix, y.coerceIn(0, maxY))
    }
}

fun resetFloatingBounds(context: Context) {
    val suffix = floatingConfigSuffix(context)
    val legacySuffix = context.resources.displayMetrics.widthPixels.toString()
    context.prefs().edit {
        remove(Settings.PREF_FLOATING_WIDTH_PREFIX + suffix)
        remove(Settings.PREF_FLOATING_HEIGHT_PREFIX + suffix)
        remove(Settings.PREF_FLOATING_POS_X_PREFIX + suffix)
        remove(Settings.PREF_FLOATING_POS_Y_PREFIX + suffix)
        remove(Settings.PREF_FLOATING_WIDTH_PREFIX + legacySuffix)
        remove(Settings.PREF_FLOATING_HEIGHT_PREFIX + legacySuffix)
        remove(Settings.PREF_FLOATING_POS_X_PREFIX + legacySuffix)
        remove(Settings.PREF_FLOATING_POS_Y_PREFIX + legacySuffix)
    }
}
