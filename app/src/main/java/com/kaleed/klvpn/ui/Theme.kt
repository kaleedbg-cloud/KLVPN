package com.kaleed.klvpn.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF0B1020)
val SurfaceColor = Color(0xFF141B2D)
val SurfaceVariantColor = Color(0xFF1E2740)
val Accent = Color(0xFF3DDC97)
val TextMain = Color(0xFFE6EAF2)
val TextDim = Color(0xFF9AA6BF)

private val scheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF00210F),
    background = Bg,
    onBackground = TextMain,
    surface = SurfaceColor,
    onSurface = TextMain,
    surfaceVariant = SurfaceVariantColor,
    onSurfaceVariant = TextDim,
)

@Composable
fun KLVpnTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
