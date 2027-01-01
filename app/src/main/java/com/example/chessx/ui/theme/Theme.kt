package com.example.chessx.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = AtlasBrassGold,
    onPrimary = AtlasObsidian,
    primaryContainer = AtlasBrassDark,
    onPrimaryContainer = AtlasIvoryText,
    secondary = AtlasEmerald,
    onSecondary = AtlasObsidian,
    tertiary = AtlasSapphire,
    onTertiary = Color.White,
    background = AtlasObsidian,
    onBackground = AtlasIvoryText,
    surface = AtlasSlateSurface,
    onSurface = AtlasIvoryText,
    surfaceVariant = AtlasElevatedSurface,
    onSurfaceVariant = AtlasMutedText,
    error = AtlasCrimson,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = ParchmentBrass,
    onPrimary = Color.White,
    primaryContainer = ParchmentElevated,
    onPrimaryContainer = ParchmentInk,
    secondary = AtlasEmerald,
    onSecondary = Color.White,
    tertiary = AtlasSapphire,
    onTertiary = Color.White,
    background = ParchmentCanvas,
    onBackground = ParchmentInk,
    surface = ParchmentSurface,
    onSurface = ParchmentInk,
    surfaceVariant = ParchmentElevated,
    onSurfaceVariant = ParchmentMuted,
    error = AtlasCrimson,
    onError = Color.White
)

@Composable
fun ChessXTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
