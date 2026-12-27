package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ThemeState

/** Highlight behind the selected row; matches the selected tab of the bottom bar. */
fun glassSelectedColor(alwaysDark: Boolean = false): Color =
    if (ThemeState.isLight && !alwaysDark) Color(0xFFEBEBEB) else Color(0xFF3A3A3C)

/** Translucent "frosted glass" panel background with a thin edge highlight. */
@Composable
fun Modifier.glass(shape: Shape, alwaysDark: Boolean = false): Modifier {
    // Same colours as the floating bottom navigation bar.
    val base = if (ThemeState.isLight && !alwaysDark) Color.White else Color(0xFF1C1C1E)
    // See-through enough for the video to show, with a light sheen and edge like a pane of glass.
    return this
        .clip(shape)
        .background(base.copy(alpha = 0.72f))
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent)))
        .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
}
