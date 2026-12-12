package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class NajwaExtendedColors(
    val emerald: Color,
    val emeraldContainer: Color,
    val amber: Color,
    val amberContainer: Color,
    val sky: Color,
    val skyContainer: Color,
    val rose: Color,
    val roseContainer: Color,
    val indigo: Color,
    val mutedText: Color,
    val cardElevated: Color
)

val LocalNajwaColors = staticCompositionLocalOf {
    NajwaExtendedColors(
        emerald = EmeraldPrimaryDark,
        emeraldContainer = EmeraldContainerDark,
        amber = AmberSecondaryDark,
        amberContainer = AmberContainerDark,
        sky = SkyTertiaryDark,
        skyContainer = SkyContainerDark,
        rose = RoseErrorDark,
        roseContainer = RoseContainerDark,
        indigo = IndigoAccentDark,
        mutedText = DarkOnSurfaceMuted,
        cardElevated = DarkSurfaceElevated
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = Color(0xFF032318),
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = AmberSecondaryDark,
    onSecondary = Color(0xFF2B1700),
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = SkyTertiaryDark,
    onTertiary = Color(0xFF002538),
    tertiaryContainer = SkyContainerDark,
    onTertiaryContainer = Color(0xFFBAE6FD),
    error = RoseErrorDark,
    onError = Color(0xFFFFFFFF),
    errorContainer = RoseContainerDark,
    onErrorContainer = Color(0xFFFECDD3),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceMuted,
    outline = DarkOutline,
    outlineVariant = Color(0xFF1E293B)
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = AmberSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = AmberContainerLight,
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = SkyTertiaryLight,
    onTertiary = Color.White,
    tertiaryContainer = SkyContainerLight,
    onTertiaryContainer = Color(0xFF0C4A6E),
    error = RoseErrorLight,
    onError = Color.White,
    errorContainer = RoseContainerLight,
    onErrorContainer = Color(0xFF881337),
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceMuted,
    outline = LightOutline,
    outlineVariant = Color(0xFFE2E8F0)
)

@Composable
fun NajwaRecordTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extended = if (darkTheme) {
        NajwaExtendedColors(
            emerald = EmeraldPrimaryDark,
            emeraldContainer = EmeraldContainerDark,
            amber = AmberSecondaryDark,
            amberContainer = AmberContainerDark,
            sky = SkyTertiaryDark,
            skyContainer = SkyContainerDark,
            rose = RoseErrorDark,
            roseContainer = RoseContainerDark,
            indigo = IndigoAccentDark,
            mutedText = DarkOnSurfaceMuted,
            cardElevated = DarkSurfaceElevated
        )
    } else {
        NajwaExtendedColors(
            emerald = EmeraldPrimaryLight,
            emeraldContainer = EmeraldContainerLight,
            amber = AmberSecondaryLight,
            amberContainer = AmberContainerLight,
            sky = SkyTertiaryLight,
            skyContainer = SkyContainerLight,
            rose = RoseErrorLight,
            roseContainer = RoseContainerLight,
            indigo = IndigoAccentLight,
            mutedText = LightOnSurfaceMuted,
            cardElevated = LightSurfaceElevated
        )
    }

    CompositionLocalProvider(LocalNajwaColors provides extended) {
        MaterialTheme(
            colorScheme = scheme,
            typography = NajwaTypography,
            shapes = NajwaShapes,
            content = content
        )
    }
}
