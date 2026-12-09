package com.wordlens.dict.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF2B4C7E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE6F7),
    onPrimaryContainer = Color(0xFF102442),
    secondary = Color(0xFF1F7A6E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD2EFEA),
    onSecondaryContainer = Color(0xFF0A332E),
    tertiary = Color(0xFF6B538C),
    background = Color(0xFFF7F6F2),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFECEAE2),
    onSurfaceVariant = Color(0xFF4B4E54),
    outline = Color(0xFFD0CEC5),
    error = Color(0xFFC94A4A),
    onError = Color(0xFFFFFFFF)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FB3F0),
    onPrimary = Color(0xFF0D2342),
    primaryContainer = Color(0xFF223C63),
    onPrimaryContainer = Color(0xFFDCE6F7),
    secondary = Color(0xFF6ED0C1),
    onSecondary = Color(0xFF08352F),
    secondaryContainer = Color(0xFF174F48),
    onSecondaryContainer = Color(0xFFD2EFEA),
    tertiary = Color(0xFFCBB2EC),
    background = Color(0xFF121418),
    onBackground = Color(0xFFE6E8EC),
    surface = Color(0xFF1B1F26),
    onSurface = Color(0xFFE6E8EC),
    surfaceVariant = Color(0xFF262B35),
    onSurfaceVariant = Color(0xFFAEB4BE),
    outline = Color(0xFF3A404D),
    error = Color(0xFFE57373),
    onError = Color(0xFF3E0A0A)
)

@Composable
fun WordLensTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
