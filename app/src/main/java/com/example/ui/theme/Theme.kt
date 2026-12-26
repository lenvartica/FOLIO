package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val FolioLightColorScheme = lightColorScheme(
    primary = ElectricBlue,
    onPrimary = PureWhite,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = OnElectricBlueContainer,
    secondary = GraphiteSecondary,
    onSecondary = PureWhite,
    secondaryContainer = SubtleSlate,
    onSecondaryContainer = GraphiteInk,
    tertiary = ArchiveTeal,
    onTertiary = PureWhite,
    background = SoftPaper,
    onBackground = GraphiteInk,
    surface = PureWhite,
    onSurface = GraphiteInk,
    surfaceVariant = SubtleSlate,
    onSurfaceVariant = GraphiteSecondary,
    outline = CrispDivider,
    outlineVariant = CrispDivider,
    error = PdfRed,
    onError = PureWhite
)

private val ColorTokensDarkContainer = androidx.compose.ui.graphics.Color(0xFF172554)
private val ColorTokensDarkError = androidx.compose.ui.graphics.Color(0xFFF87171)

private val FolioDarkColorScheme = darkColorScheme(
    primary = ElectricBlueLight,
    onPrimary = DeepGraphite,
    primaryContainer = ColorTokensDarkContainer,
    onPrimaryContainer = ElectricBlueContainer,
    secondary = MutedInk,
    onSecondary = DeepGraphite,
    secondaryContainer = ElevatedGraphite,
    onSecondaryContainer = LightInk,
    tertiary = ArchiveTeal,
    onTertiary = DeepGraphite,
    background = DeepGraphite,
    onBackground = LightInk,
    surface = SurfaceGraphite,
    onSurface = LightInk,
    surfaceVariant = ElevatedGraphite,
    onSurfaceVariant = MutedInk,
    outline = BorderGraphite,
    outlineVariant = BorderGraphite,
    error = ColorTokensDarkError,
    onError = DeepGraphite
)

private val FolioHighContrastColorScheme = darkColorScheme(
    primary = androidx.compose.ui.graphics.Color(0xFF93C5FD),
    onPrimary = androidx.compose.ui.graphics.Color(0xFF000000),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF1E3A8A),
    onPrimaryContainer = PureWhite,
    secondary = androidx.compose.ui.graphics.Color(0xFFFDE047),
    onSecondary = androidx.compose.ui.graphics.Color(0xFF000000),
    background = androidx.compose.ui.graphics.Color(0xFF000000),
    onBackground = PureWhite,
    surface = androidx.compose.ui.graphics.Color(0xFF0A0A0A),
    onSurface = PureWhite,
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFF171717),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFE5E7EB),
    outline = PureWhite,
    outlineVariant = androidx.compose.ui.graphics.Color(0xFF9CA3AF),
    error = androidx.compose.ui.graphics.Color(0xFFFF6B6B),
    onError = androidx.compose.ui.graphics.Color(0xFF000000)
)

val FolioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FolioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    highContrast: Boolean = false,
    dyslexiaFont: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        highContrast -> FolioHighContrastColorScheme
        darkTheme -> FolioDarkColorScheme
        else -> FolioLightColorScheme
    }
    val typography = if (dyslexiaFont) {
        FolioTypography.copy(
            displaySmall = FolioTypography.displaySmall.copy(fontFamily = LexendFont),
            headlineMedium = FolioTypography.headlineMedium.copy(fontFamily = LexendFont),
            headlineSmall = FolioTypography.headlineSmall.copy(fontFamily = LexendFont),
            titleLarge = FolioTypography.titleLarge.copy(fontFamily = LexendFont),
            titleMedium = FolioTypography.titleMedium.copy(fontFamily = LexendFont),
            titleSmall = FolioTypography.titleSmall.copy(fontFamily = LexendFont),
            bodyLarge = FolioTypography.bodyLarge.copy(fontFamily = LexendFont),
            bodyMedium = FolioTypography.bodyMedium.copy(fontFamily = LexendFont),
            bodySmall = FolioTypography.bodySmall.copy(fontFamily = LexendFont),
            labelLarge = FolioTypography.labelLarge.copy(fontFamily = LexendFont),
            labelMedium = FolioTypography.labelMedium.copy(fontFamily = LexendFont)
        )
    } else FolioTypography

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = FolioShapes,
        content = content
    )
}
