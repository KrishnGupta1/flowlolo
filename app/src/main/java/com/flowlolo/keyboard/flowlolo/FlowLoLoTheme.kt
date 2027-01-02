package com.flowlolo.keyboard.flowlolo

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * FlowLoLo Design Tokens — Gen-Z Clean Light + Obsidian Deep Indigo Dark.
 */
object FlowLoLoColors {
    val Indigo = Color(FlowLoLoConfig.COLOR_INDIGO)
    val Violet = Color(FlowLoLoConfig.COLOR_VIOLET)
    val Lavender = Color(FlowLoLoConfig.COLOR_LAVENDER)
    val Mint = Color(FlowLoLoConfig.COLOR_MINT)
    val Green = Color(FlowLoLoConfig.COLOR_HIGHLIGHT_GREEN)
    val Red = Color(FlowLoLoConfig.COLOR_LISTENING_RED)
}

@Composable
fun mintContainer(): Color = MaterialTheme.colorScheme.secondaryContainer

@Composable
fun readyColor(): Color = FlowLoLoColors.Green

@Composable
fun isDarkUiSurface(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

fun chipContainerColor(selected: Boolean, isDark: Boolean): Color = when {
    selected -> Color(0xFF7C3AED)
    isDark -> Color(0xFF1E2438)
    else -> Color(0xFFEEF2F6)
}

fun chipTextColor(selected: Boolean, isDark: Boolean): Color = when {
    selected -> Color.White
    isDark -> Color(0xFFCBD5E1)
    else -> Color(0xFF334155)
}

fun chipBorderColor(selected: Boolean, isDark: Boolean): Color = when {
    selected -> Color.Transparent
    isDark -> Color(0xFF334155)
    else -> Color(0xFFCBD5E1)
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF7C3AED),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = Color(0xFF16A34A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDF3E6),
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = Color(0xFF0284C7),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF1F5F9),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = Color(0xFFE2E8F0),
    outlineVariant = Color(0xFFCBD5E1)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7C3AED),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2E235C),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF022C22),
    secondaryContainer = Color(0xFF1E3A32),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = Color(0xFF38BDF8),
    background = Color(0xFF0B0F1A),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF13182B),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1E2438),
    onSurfaceVariant = Color(0xFFCBD5E1),
    surfaceContainerLowest = Color(0xFF0B0F1A),
    surfaceContainerLow = Color(0xFF0F1424),
    surfaceContainer = Color(0xFF13182B),
    surfaceContainerHigh = Color(0xFF1E2438),
    surfaceContainerHighest = Color(0xFF283049),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF2B354D)
)

@Composable
fun FlowLoLoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
