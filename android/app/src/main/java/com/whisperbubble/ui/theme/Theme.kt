package com.whisperbubble.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val MacGreenBright = Color(0xFF6BF178)
val MacGreenCore = Color(0xFF28C840)
val MacGreenDeep = Color(0xFF149E2A)

private val DarkColors = darkColorScheme(
    primary = MacGreenCore,
    onPrimary = Color(0xFF041C08),
    primaryContainer = Color(0xFF14351B),
    onPrimaryContainer = Color(0xFFC8FAD0),
    secondary = MacGreenBright,
    onSecondary = Color(0xFF06210B),
    background = Color(0xFF0A0E0C),
    onBackground = Color(0xFFF1F5F2),
    surface = Color(0xFF111814),
    onSurface = Color(0xFFF1F5F2),
    surfaceVariant = Color(0xFF1A251F),
    onSurfaceVariant = Color(0xFF94A89B),
    error = Color(0xFFF87171)
)

@Composable
fun WhisperBubbleTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content
    )
}
