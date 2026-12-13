package com.fluidisland.app.ui.fx

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs

/**
 * Velocity linked, direction aware blur. Width velocity blurs along X, height velocity along Y, and drag velocity adds
 * to X. [RenderEffect] blur needs API 31; below that this is a no-op and the spring motion carries the effect alone.
 *
 * Velocities are in px/s (Animatable.velocity of the morph springs, scaled by density).
 */
fun GraphicsLayerScope.applyMotionBlur(vxPxPerSec: Float, vyPxPerSec: Float, intensity: Float) {
    if (Build.VERSION.SDK_INT < 31) return
    val bx = (abs(vxPxPerSec) * 0.0070f * intensity).coerceAtMost(MAX_BLUR)
    val by = (abs(vyPxPerSec) * 0.0070f * intensity).coerceAtMost(MAX_BLUR)
    renderEffect = if (bx > 0.7f || by > 0.7f) {
        BlurEffect(maxOf(bx, 0.01f), maxOf(by, 0.01f), TileMode.Decal)
    } else {
        null
    }
}

/** Blur amount in px that is read lazily in the draw phase (used for content cross-fades). */
fun Modifier.blurAmount(enabled: Boolean, amountPx: () -> Float): Modifier =
    if (!enabled || Build.VERSION.SDK_INT < 31) this else this.graphicsLayer {
        val a = amountPx()
        renderEffect = if (a > 0.6f) BlurEffect(a, a, TileMode.Decal) else null
    }

private const val MAX_BLUR = 16f
