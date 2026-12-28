package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = BrandNavyLight,
    onPrimary = Color(0xFF041D30),
    primaryContainer = BrandNavyContainerDark,
    onPrimaryContainer = BrandNavyOnContainerDark,
    secondary = BrandTealLight,
    onSecondary = Color(0xFF052E2B),
    secondaryContainer = BrandTealContainerDark,
    onSecondaryContainer = BrandTealOnContainerDark,
    tertiary = BrandAmberLight,
    onTertiary = Color(0xFF3E1C00),
    tertiaryContainer = BrandAmberContainerDark,
    onTertiaryContainer = BrandAmberOnContainerDark,
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLow = SurfaceCardDark,
    surfaceContainer = SurfaceCardDark,
    surfaceContainerHigh = SurfaceVariantDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark
)

private val LightColorScheme = lightColorScheme(
    primary = BrandNavy,
    onPrimary = Color.White,
    primaryContainer = BrandNavyContainer,
    onPrimaryContainer = BrandNavyOnContainer,
    secondary = BrandTeal,
    onSecondary = Color.White,
    secondaryContainer = BrandTealContainer,
    onSecondaryContainer = BrandTealOnContainer,
    tertiary = BrandAmber,
    onTertiary = Color.White,
    tertiaryContainer = BrandAmberContainer,
    onTertiaryContainer = BrandAmberOnContainer,
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLow = SurfaceCardLight,
    surfaceContainer = SurfaceCardLight,
    surfaceContainerHigh = SurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight
)

@Composable
fun ComplianceGuardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
