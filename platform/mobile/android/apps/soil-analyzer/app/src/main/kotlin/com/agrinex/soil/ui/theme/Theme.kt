package com.agrinex.soil.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Leaf = Color(0xFF1B5E3A)
private val LeafLight = Color(0xFF7FD3A2)
private val Amber = Color(0xFF8A5A00)
private val AmberLight = Color(0xFFFFD27A)
private val Clay = Color(0xFF6E4B35)
private val Sand = Color(0xFFF7F2E8)
private val Charcoal = Color(0xFF171C18)
private val Moss = Color(0xFF24402E)

private val LightScheme = lightColorScheme(
    primary = Leaf,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7F2DF),
    onPrimaryContainer = Color(0xFF06240F),
    secondary = Clay,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF0E0D2),
    onSecondaryContainer = Color(0xFF29160B),
    tertiary = Amber,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE7B2),
    onTertiaryContainer = Color(0xFF2A1A00),
    background = Sand,
    onBackground = Charcoal,
    surface = Color(0xFFFFFBF3),
    onSurface = Charcoal,
    surfaceVariant = Color(0xFFE8E2D5),
    onSurfaceVariant = Color(0xFF48473E),
    outline = Color(0xFF7A766A),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

private val DarkScheme = darkColorScheme(
    primary = LeafLight,
    onPrimary = Color(0xFF00391C),
    primaryContainer = Color(0xFF0B4A2A),
    onPrimaryContainer = Color(0xFFD7F2DF),
    secondary = Color(0xFFD8BFA9),
    onSecondary = Color(0xFF3D2A1B),
    secondaryContainer = Color(0xFF4F3828),
    onSecondaryContainer = Color(0xFFF0E0D2),
    tertiary = AmberLight,
    onTertiary = Color(0xFF422C00),
    tertiaryContainer = Color(0xFF654200),
    onTertiaryContainer = Color(0xFFFFE7B2),
    background = Charcoal,
    onBackground = Color(0xFFE4E3DA),
    surface = Color(0xFF1E2420),
    onSurface = Color(0xFFE4E3DA),
    surfaceVariant = Moss,
    onSurfaceVariant = Color(0xFFC7C7BC),
    outline = Color(0xFF918F84),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

@Composable
fun AgriNexTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkScheme else LightScheme,
        content = content,
    )
}
