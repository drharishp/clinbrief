package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorOutlineSubtle = HairlineBorder.copy(alpha = 0.65f)

private val LightColorScheme = lightColorScheme(
    primary = ForestTeal,
    onPrimary = PaperWhite,
    primaryContainer = SageSurface,
    onPrimaryContainer = ForestTealDark,
    secondary = OchreGold,
    onSecondary = PaperWhite,
    secondaryContainer = OchreContainer,
    onSecondaryContainer = OchreInk,
    tertiary = EmeraldPaid,
    onTertiary = PaperWhite,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = DeepInk,
    background = WarmAlabaster,
    onBackground = DeepInk,
    surface = PaperWhite,
    onSurface = DeepInk,
    surfaceVariant = SageSurface,
    onSurfaceVariant = MutedSlate,
    outline = HairlineBorder,
    outlineVariant = ColorOutlineSubtle,
    error = ClinicalCrimson,
    onError = PaperWhite,
    errorContainer = CrimsonContainer,
    onErrorContainer = ClinicalCrimson
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkTealPrimary,
    onPrimary = DarkTealOnPrimary,
    primaryContainer = DarkTealContainer,
    onPrimaryContainer = DarkOnSurface,
    secondary = DarkOchre,
    onSecondary = OchreInk,
    secondaryContainer = DarkOchreContainer,
    onSecondaryContainer = DarkOchre,
    tertiary = EmeraldPaid,
    onTertiary = PaperWhite,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkMuted,
    outline = DarkBorder,
    outlineVariant = DarkBorder.copy(alpha = 0.6f),
    error = ClinicalCrimson,
    onError = PaperWhite
)

private val ClinBriefShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ClinBriefTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = ClinBriefShapes,
        content = content
    )
}
