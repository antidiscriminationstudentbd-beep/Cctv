package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = RiskCriticalDark,
    errorContainer = RiskCriticalBgDark,
    onErrorContainer = RiskCriticalDark
)

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = RiskCriticalLight,
    errorContainer = RiskCriticalBgLight,
    onErrorContainer = RiskCriticalLight
)

@Immutable
data class AuditSemanticColors(
    val safe: Color,
    val safeBg: Color,
    val low: Color,
    val lowBg: Color,
    val medium: Color,
    val mediumBg: Color,
    val high: Color,
    val highBg: Color,
    val critical: Color,
    val criticalBg: Color,
    val heroBannerBg: Color,
    val heroBannerAccent: Color
)

private val LightAuditColors = AuditSemanticColors(
    safe = RiskSafeLight,
    safeBg = RiskSafeBgLight,
    low = RiskLowLight,
    lowBg = RiskLowBgLight,
    medium = RiskMediumLight,
    mediumBg = RiskMediumBgLight,
    high = RiskHighLight,
    highBg = RiskHighBgLight,
    critical = RiskCriticalLight,
    criticalBg = RiskCriticalBgLight,
    heroBannerBg = BannerDarkSurface,
    heroBannerAccent = BannerGlowAccent
)

private val DarkAuditColors = AuditSemanticColors(
    safe = RiskSafeDark,
    safeBg = RiskSafeBgDark,
    low = RiskLowDark,
    lowBg = RiskLowBgDark,
    medium = RiskMediumDark,
    mediumBg = RiskMediumBgDark,
    high = RiskHighDark,
    highBg = RiskHighBgDark,
    critical = RiskCriticalDark,
    criticalBg = RiskCriticalBgDark,
    heroBannerBg = BannerDarkSurface,
    heroBannerAccent = BannerGlowAccent
)

val LocalAuditColors = staticCompositionLocalOf { LightAuditColors }

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ClipAuditTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val semanticColors = if (darkTheme) DarkAuditColors else LightAuditColors

    CompositionLocalProvider(LocalAuditColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
