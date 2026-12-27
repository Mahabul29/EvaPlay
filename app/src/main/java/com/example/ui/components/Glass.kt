package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.example.ui.theme.ThemeState

/** Highlight behind the selected row; matches the selected tab of the bottom bar. */
fun glassSelectedColor(alwaysDark: Boolean = false): Color =
    if (ThemeState.isLight && !alwaysDark) Color(0xFFEBEBEB) else Color(0xFF3A3A3C)

/** Plain solid panel background (no glass effect). */
@Composable
fun Modifier.glass(shape: Shape, alwaysDark: Boolean = false): Modifier {
    // Same colours as the floating bottom navigation bar.
    val base = if (ThemeState.isLight && !alwaysDark) Color.White else Color(0xFF1C1C1E)
    return this
        .clip(shape)
        .background(base)
}
