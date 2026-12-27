package com.flowlolo.keyboard.flowlolo

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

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
    primary = Color(0xFF7C3AED),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF5F3FF),
    onPrimaryContainer = Color(0xFF3B0764),
    secondary = Color(0xFF46745D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5EEE6),
    onSecondaryContainer = Color(0xFF143625),
    background = Color(0xFFF7FAF7),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE5EEE6),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFD0DDD3),
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA78BFA),
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF3B0764),
    onPrimaryContainer = Color(0xFFF5F3FF),
    secondary = Color(0xFF6EE7B7),
    onSecondary = Color(0xFF064E3B),
    secondaryContainer = Color(0xFF28245E),
    onSecondaryContainer = Color(0xFFE5EEE6),
    background = Color(0xFF121030),
    onBackground = Color(0xFFF5F3FF),
    surface = Color(0xFF1E1B4B),
    onSurface = Color(0xFFF5F3FF),
    surfaceVariant = Color(0xFF28245E),
    onSurfaceVariant = Color(0xFFC4B5FD),
    outline = Color(0xFF443D92),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

@Composable
fun FlowLoLoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(
            headlineSmall = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp
            ),
            titleMedium = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold
            )
        ),
        content = content
    )
}
