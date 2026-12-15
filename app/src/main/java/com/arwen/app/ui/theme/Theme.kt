package com.arwen.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF1B2A41),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E2F3),
    onPrimaryContainer = Color(0xFF0E1B2E),
    secondary = Color(0xFFB86B21),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE5CA),
    onSecondaryContainer = Color(0xFF3B1E00),
    tertiary = Color(0xFF3E6B5C),
    background = Color(0xFFFBF8F1),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFBF8F1),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFEEE8DC),
    onSurfaceVariant = Color(0xFF4B463D),
    error = Color(0xFFB3261E),
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFB6C9E8),
    onPrimary = Color(0xFF0E1B2E),
    primaryContainer = Color(0xFF283D5C),
    onPrimaryContainer = Color(0xFFE3ECFA),
    secondary = Color(0xFFF2B576),
    onSecondary = Color(0xFF3F2100),
    secondaryContainer = Color(0xFF5A3408),
    onSecondaryContainer = Color(0xFFFFE5CA),
    tertiary = Color(0xFF9CD1BE),
    background = Color(0xFF111317),
    onBackground = Color(0xFFE7E2D8),
    surface = Color(0xFF171A20),
    onSurface = Color(0xFFE7E2D8),
    surfaceVariant = Color(0xFF252A33),
    onSurfaceVariant = Color(0xFFC9C2B6),
    error = Color(0xFFF2B8B5),
)

@Composable
fun ArwenTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        content = content,
    )
}
