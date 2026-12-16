package com.docuon.reader.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF2D4A3E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E6DD),
    onPrimaryContainer = Color(0xFF10251C),
    secondary = Color(0xFF5B4B3A),
    onSecondary = Color.White,
    background = Color(0xFFFAF8F4),
    onBackground = Color(0xFF1C1B18),
    surface = Color(0xFFFAF8F4),
    onSurface = Color(0xFF1C1B18),
    surfaceVariant = Color(0xFFECE8DF),
    onSurfaceVariant = Color(0xFF4A463E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9AC5B1),
    onPrimary = Color(0xFF0E261C),
    primaryContainer = Color(0xFF213C31),
    onPrimaryContainer = Color(0xFFD5E6DD),
    secondary = Color(0xFFD2BEAA),
    onSecondary = Color(0xFF33271B),
    background = Color(0xFF141413),
    onBackground = Color(0xFFE6E2DA),
    surface = Color(0xFF141413),
    onSurface = Color(0xFFE6E2DA),
    surfaceVariant = Color(0xFF252420),
    onSurfaceVariant = Color(0xFFC2BDB3),
)

@Composable
fun DocCuonTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
