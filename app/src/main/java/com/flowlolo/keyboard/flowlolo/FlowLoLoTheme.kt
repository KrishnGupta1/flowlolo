package com.flowlolo.keyboard.flowlolo

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * FlowLoLo Design Tokens — Modern 2026 Material 3 Frosted Mint + Obsidian Indigo Palette.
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

private val LightColors = lightColorScheme(
    primary = FlowLoLoColors.Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = Color(0xFF16A34A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDF3E6),
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = Color(0xFF0284C7),
    background = Color(0xFFF3F7F4),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE5EEE8),
    onSurfaceVariant = Color(0xFF334155),
    outline = Color(0xFFCDE0D4)
)

private val DarkColors = darkColorScheme(
    primary = FlowLoLoColors.Lavender,
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF3B2F80),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF022C22),
    secondaryContainer = Color(0xFF1E3A32),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = Color(0xFF38BDF8),
    background = Color(0xFF0E1120),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF171B30),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF222744),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF333B63)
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
