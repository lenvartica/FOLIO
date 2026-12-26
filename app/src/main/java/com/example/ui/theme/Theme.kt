package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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
    tertiary = GraphiteMuted,
    onTertiary = PureWhite,
    tertiaryContainer = Color(0xFFE4E4E7),
    onTertiaryContainer = GraphiteInk,
    background = SoftPaper,
    onBackground = GraphiteInk,
    surface = PureWhite,
    onSurface = GraphiteInk,
    surfaceVariant = SubtleSlate,
    onSurfaceVariant = GraphiteSecondary,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = Color(0xFFFAFAFB),
    surfaceContainer = Color(0xFFF3F4F6),
    surfaceContainerHigh = Color(0xFFECEEF1),
    surfaceContainerHighest = Color(0xFFE4E7EB),
    outline = CrispDivider,
    outlineVariant = CrispDivider,
    error = PdfRed,
    onError = PureWhite,
    errorContainer = Color(0xFFFEE4E2),
    onErrorContainer = Color(0xFF7A271A)
)

private val FolioDarkColorScheme = darkColorScheme(
    primary = ElectricBlueLight,
    onPrimary = DeepGraphite,
    primaryContainer = Color(0xFF2B2E35),
    onPrimaryContainer = LightInk,
    secondary = MutedInk,
    onSecondary = DeepGraphite,
    secondaryContainer = ElevatedGraphite,
    onSecondaryContainer = LightInk,
    tertiary = Color(0xFFD4D4D8),
    onTertiary = DeepGraphite,
    tertiaryContainer = Color(0xFF2E3138),
    onTertiaryContainer = LightInk,
    background = DeepGraphite,
    onBackground = LightInk,
    surface = SurfaceGraphite,
    onSurface = LightInk,
    surfaceVariant = ElevatedGraphite,
    onSurfaceVariant = MutedInk,
    surfaceContainerLowest = Color(0xFF0C0D0F),
    surfaceContainerLow = Color(0xFF151619),
    surfaceContainer = Color(0xFF1C1E22),
    surfaceContainerHigh = Color(0xFF24272C),
    surfaceContainerHighest = Color(0xFF2E3138),
    outline = BorderGraphite,
    outlineVariant = BorderGraphite,
    error = Color(0xFFF87171),
    onError = DeepGraphite,
    errorContainer = Color(0xFF3F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

private val FolioHighContrastColorScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF27272A),
    onPrimaryContainer = PureWhite,
    secondary = Color(0xFFE4E4E7),
    onSecondary = Color(0xFF000000),
    background = Color(0xFF000000),
    onBackground = PureWhite,
    surface = Color(0xFF0A0A0A),
    onSurface = PureWhite,
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFFE5E7EB),
    outline = PureWhite,
    outlineVariant = Color(0xFFA1A1AA),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF000000)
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
            labelMedium = FolioTypography.labelMedium.copy(fontFamily = LexendFont),
            labelSmall = FolioTypography.labelSmall.copy(fontFamily = LexendFont)
        )
    } else FolioTypography

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = FolioShapes,
        content = content
    )
}
