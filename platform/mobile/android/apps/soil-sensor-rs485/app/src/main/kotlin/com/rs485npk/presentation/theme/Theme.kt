package com.rs485npk.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.rs485npk.domain.model.ThemeType

private val ModernLightColorScheme = lightColorScheme(
    primary = ModernColors.Primary,
    onPrimary = ModernColors.OnPrimary,
    primaryContainer = ModernColors.PrimaryVariant,
    secondary = ModernColors.Secondary,
    onSecondary = ModernColors.OnSecondary,
    background = ModernColors.Background,
    onBackground = ModernColors.OnBackground,
    surface = ModernColors.Surface,
    onSurface = ModernColors.OnSurface,
    error = ModernColors.Error,
    onError = ModernColors.OnError,
    surfaceVariant = ModernColors.CardBackground,
    outline = ModernColors.CardBorder
)

private val IndustrialDarkColorScheme = darkColorScheme(
    primary = IndustrialColors.Primary,
    onPrimary = IndustrialColors.OnPrimary,
    primaryContainer = IndustrialColors.PrimaryVariant,
    secondary = IndustrialColors.Secondary,
    onSecondary = IndustrialColors.OnSecondary,
    background = IndustrialColors.Background,
    onBackground = IndustrialColors.OnBackground,
    surface = IndustrialColors.Surface,
    onSurface = IndustrialColors.OnSurface,
    error = IndustrialColors.Error,
    onError = IndustrialColors.OnError,
    surfaceVariant = IndustrialColors.CardBackground,
    outline = IndustrialColors.CardBorder
)

data class AppColors(
    val nitrogen: androidx.compose.ui.graphics.Color,
    val phosphorus: androidx.compose.ui.graphics.Color,
    val potassium: androidx.compose.ui.graphics.Color,
    val moisture: androidx.compose.ui.graphics.Color,
    val temperature: androidx.compose.ui.graphics.Color,
    val conductivity: androidx.compose.ui.graphics.Color,
    val ph: androidx.compose.ui.graphics.Color,
    val salinity: androidx.compose.ui.graphics.Color,
    val tds: androidx.compose.ui.graphics.Color,
    val cardBackground: androidx.compose.ui.graphics.Color,
    val cardBorder: androidx.compose.ui.graphics.Color
)

val LocalAppColors = staticCompositionLocalOf {
    AppColors(
        nitrogen = ModernColors.NitrogenColor,
        phosphorus = ModernColors.PhosphorusColor,
        potassium = ModernColors.PotassiumColor,
        moisture = ModernColors.MoistureColor,
        temperature = ModernColors.TemperatureColor,
        conductivity = ModernColors.ConductivityColor,
        ph = ModernColors.PhColor,
        salinity = ModernColors.SalinityColor,
        tds = ModernColors.TdsColor,
        cardBackground = ModernColors.CardBackground,
        cardBorder = ModernColors.CardBorder
    )
}

@Composable
fun AppTheme(
    themeType: ThemeType = ThemeType.MODERN,
    content: @Composable () -> Unit
) {
    val colorScheme = when (themeType) {
        ThemeType.MODERN -> ModernLightColorScheme
        ThemeType.INDUSTRIAL -> IndustrialDarkColorScheme
    }

    val appColors = when (themeType) {
        ThemeType.MODERN -> AppColors(
            nitrogen = ModernColors.NitrogenColor,
            phosphorus = ModernColors.PhosphorusColor,
            potassium = ModernColors.PotassiumColor,
            moisture = ModernColors.MoistureColor,
            temperature = ModernColors.TemperatureColor,
            conductivity = ModernColors.ConductivityColor,
            ph = ModernColors.PhColor,
            salinity = ModernColors.SalinityColor,
            tds = ModernColors.TdsColor,
            cardBackground = ModernColors.CardBackground,
            cardBorder = ModernColors.CardBorder
        )
        ThemeType.INDUSTRIAL -> AppColors(
            nitrogen = IndustrialColors.NitrogenColor,
            phosphorus = IndustrialColors.PhosphorusColor,
            potassium = IndustrialColors.PotassiumColor,
            moisture = IndustrialColors.MoistureColor,
            temperature = IndustrialColors.TemperatureColor,
            conductivity = IndustrialColors.ConductivityColor,
            ph = IndustrialColors.PhColor,
            salinity = IndustrialColors.SalinityColor,
            tds = IndustrialColors.TdsColor,
            cardBackground = IndustrialColors.CardBackground,
            cardBorder = IndustrialColors.CardBorder
        )
    }

    CompositionLocalProvider(LocalAppColors provides appColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}

object AppThemeHelper {
    @Composable
    fun getAppColors(): AppColors = LocalAppColors.current
}
