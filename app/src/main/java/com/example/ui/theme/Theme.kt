package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorHexHigh = androidx.compose.ui.graphics.Color(0xFFE7ECF5)

private val AbhiLightColorScheme = lightColorScheme(
    primary = BrandViolet,
    onPrimary = CanvasWhite,
    primaryContainer = BrandVioletSoft,
    onPrimaryContainer = BrandVioletDeep,
    secondary = BrandBlue,
    onSecondary = CanvasWhite,
    secondaryContainer = BrandBlueSoft,
    onSecondaryContainer = BrandBlueDeep,
    tertiary = EmeraldSuccess,
    onTertiary = CanvasWhite,
    tertiaryContainer = EmeraldSoft,
    onTertiaryContainer = InkPrimary,
    background = CanvasWhite,
    onBackground = InkPrimary,
    surface = CanvasWhite,
    onSurface = InkPrimary,
    surfaceVariant = SurfacePearl,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = CanvasWhite,
    surfaceContainerLow = SurfacePearl,
    surfaceContainer = SurfaceMuted,
    surfaceContainerHigh = ColorHexHigh,
    outline = BorderStrong,
    outlineVariant = BorderHairline,
    error = RoseError,
    onError = CanvasWhite,
    errorContainer = RoseSoft,
    onErrorContainer = InkPrimary
)

val AbhiShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AbhiAiBuilderTheme(
    content: @Composable () -> Unit
) {
    // Intentionally light-mode first per ABHI AI BUILDER design system.
    MaterialTheme(
        colorScheme = AbhiLightColorScheme,
        typography = AppTypography,
        shapes = AbhiShapes,
        content = content
    )
}
