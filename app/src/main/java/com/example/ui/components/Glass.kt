package com.example.ui.components

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.example.ui.theme.DarkSurface

/** Blurs whatever is behind the current dialog window (Android 12+; does nothing on older versions). */
@Composable
fun GlassBlur(radiusPx: Int = 40) {
    val view = LocalView.current
    SideEffect {
        if (Build.VERSION.SDK_INT >= 31) {
            (view.parent as? DialogWindowProvider)?.window?.apply {
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attributes = attributes.apply { blurBehindRadius = radiusPx }
            }
        }
    }
}

/** Translucent "frosted glass" panel background with a thin edge highlight. */
@Composable
fun Modifier.glass(shape: Shape, alwaysDark: Boolean = false): Modifier {
    val base = if (alwaysDark) Color(0xFF161922) else DarkSurface
    // Without a real blur behind it, the panel must be more opaque to stay readable.
    val alpha = if (Build.VERSION.SDK_INT >= 31) 0.85f else 0.95f
    return this
        .clip(shape)
        .background(base.copy(alpha = alpha))
        .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
}
