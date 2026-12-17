package com.example.fishid.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NilaLightColorScheme = lightColorScheme(
    primary = NilaBluePrimary,
    onPrimary = Color.White,
    primaryContainer = NilaBlueContainer,
    onPrimaryContainer = NilaOnBlueContainer,
    secondary = NilaGreenSecondary,
    onSecondary = Color.White,
    secondaryContainer = NilaGreenContainer,
    onSecondaryContainer = NilaOnGreenContainer,
    tertiary = NilaTealTertiary,
    onTertiary = Color.White,
    tertiaryContainer = NilaTealContainer,
    onTertiaryContainer = NilaOnBlueContainer,
    background = NilaBackground,
    onBackground = NilaTextPrimary,
    surface = NilaSurface,
    onSurface = NilaTextPrimary,
    surfaceVariant = NilaSurfaceVariant,
    onSurfaceVariant = NilaTextSecondary,
    outline = NilaOutline,
    outlineVariant = NilaOutline,
    error = NilaError,
    onError = Color.White,
    errorContainer = NilaErrorContainer,
    onErrorContainer = NilaError
)

private val NilaDarkColorScheme = darkColorScheme(
    primary = NilaBlueDark,
    onPrimary = Color(0xFF003549),
    primaryContainer = NilaBlueDarkVariant,
    onPrimaryContainer = NilaBlueContainer,
    secondary = NilaGreenDark,
    onSecondary = Color(0xFF003821),
    secondaryContainer = NilaGreenDarkVariant,
    onSecondaryContainer = NilaGreenContainer,
    tertiary = NilaTealTertiary,
    onTertiary = Color.White,
    background = NilaDarkBackground,
    onBackground = Color(0xFFE2E8F0),
    surface = NilaDarkSurface,
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = NilaDarkSurfaceVariant,
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = Color(0xFFFCA5A5),
    onError = Color(0xFF450A0A)
)

@Composable
fun FishIdTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) NilaDarkColorScheme else NilaLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
