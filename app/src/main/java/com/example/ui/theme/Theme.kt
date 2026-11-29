package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ComicMangaColorScheme = darkColorScheme(
    primary = CoolWhite,           // Ink black (CoolWhite is configured as 0xFF101115)
    onPrimary = Color.White,       // Contrast
    secondary = CoolWhite,
    onSecondary = Color.White,
    tertiary = CoolWhite,
    onTertiary = Color.White,
    background = SpaceBlack,       // Page gutter deep black
    onBackground = Color.White,    // Contrast text on page margins
    surface = GraphiteMetal,       // Bright paper white
    onSurface = CoolWhite,         // Dark ink body, high contrast
    surfaceVariant = CharcoalGray, // Screen-tone light panel
    onSurfaceVariant = MutedMetal, // Intermediate pencil
    error = DangerRed,
    onError = Color.White
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ComicMangaColorScheme,
        typography = Typography,
        content = content
    )
}
