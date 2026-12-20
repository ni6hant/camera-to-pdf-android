package com.ni6hant.camera_to_pdf.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Green = Color(0xFF1B5E4B)
private val GreenLight = Color(0xFF7FD4B6)
private val Sand = Color(0xFFF3EFE7)

private val LightColors = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7E4D3),
    onPrimaryContainer = Color(0xFF00251B),
    secondary = Color(0xFF4F6359),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD2E8DC),
    onSecondaryContainer = Color(0xFF0C1F16),
    tertiary = Color(0xFFB0501E),
    background = Sand,
    onBackground = Color(0xFF191C1A),
    surface = Color(0xFFFFFDF8),
    onSurface = Color(0xFF191C1A),
    surfaceVariant = Color(0xFFDCE5DE),
    onSurfaceVariant = Color(0xFF404943),
    error = Color(0xFFBA1A1A)
)

private val DarkColors = darkColorScheme(
    primary = GreenLight,
    onPrimary = Color(0xFF003829),
    primaryContainer = Color(0xFF00513D),
    onPrimaryContainer = Color(0xFFB7E4D3),
    secondary = Color(0xFFB6CCBF),
    onSecondary = Color(0xFF22352B),
    secondaryContainer = Color(0xFF384C41),
    onSecondaryContainer = Color(0xFFD2E8DC),
    tertiary = Color(0xFFFFB68C),
    background = Color(0xFF101412),
    onBackground = Color(0xFFE1E3DF),
    surface = Color(0xFF161A18),
    onSurface = Color(0xFFE1E3DF),
    surfaceVariant = Color(0xFF404943),
    onSurfaceVariant = Color(0xFFC0C9C2)
)

@Composable
fun CameraToPdfTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
