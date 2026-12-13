package com.fluidisland.app.ui.fx

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.fluidisland.app.core.ParticleEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

// =====================================================================================
// Touch reactive layer: radial glow, liquid ripples, magnetic tilt targets
// =====================================================================================

class Ripple(val center: Offset) {
    val progress = Animatable(0f)
}

class TouchFxState {
    var pos by mutableStateOf(Offset.Unspecified)
    var down by mutableStateOf(false)
    val glow = Animatable(0f)
    val ripples = mutableStateListOf<Ripple>()

    /** -1..1 target the island tilts toward (consumed through a spring in the composable) */
    var tiltX by mutableFloatStateOf(0f)
    var tiltY by mutableFloatStateOf(0f)

    fun onTouch(p: Offset?, scope: CoroutineScope, w: Float, h: Float, spawnRipple: Boolean) {
        if (p != null) {
            val wasDown = down
            down = true
            pos = p
            if (w > 1f && h > 1f) {
                tiltX = ((p.x / w) * 2f - 1f).coerceIn(-1f, 1f)
                tiltY = ((p.y / h) * 2f - 1f).coerceIn(-1f, 1f)
            }
            if (!wasDown) {
                scope.launch { glow.animateTo(1f, tween(140)) }
                if (spawnRipple) {
                    val r = Ripple(p)
                    ripples.add(r)
                    if (ripples.size > 4) ripples.removeAt(0)
                    scope.launch {
                        r.progress.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
                        ripples.remove(r)
                    }
                }
            }
        } else if (down) {
            down = false
            tiltX = 0f
            tiltY = 0f
            scope.launch { glow.animateTo(0f, tween(420)) }
        }
    }
}

/** Observes pointers in the Initial pass and never consumes, so taps/drags keep working. */
fun Modifier.trackTouch(onMove: (Offset?) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val ch = event.changes.firstOrNull()
            if (ch != null && ch.pressed) onMove(ch.position) else onMove(null)
        }
    }
}

@Composable
fun TouchFxLayer(
    state: TouchFxState,
    color: Color,
    glowEnabled: Boolean,
    rippleEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        val g = state.glow.value
        val p = state.pos
        if (glowEnabled && g > 0.01f && p.isSpecified) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = 0.50f * g), color.copy(alpha = 0.12f * g), Color.Transparent),
                    center = p,
                    radius = size.height * 1.25f + 24.dp.toPx()
                ),
                radius = size.height * 1.25f + 24.dp.toPx(),
                center = p
            )
        }
        if (rippleEnabled) {
            for (r in state.ripples) {
                val t = r.progress.value
                val rad = t * size.maxDimension * 0.65f
                drawCircle(
                    color = Color.White.copy(alpha = (1f - t) * 0.42f),
                    radius = rad,
                    center = r.center,
                    style = Stroke(width = (3.2f * (1f - t) + 0.8f).dp.toPx())
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, color.copy(alpha = (1f - t) * 0.22f)),
                        center = r.center,
                        radius = rad.coerceAtLeast(1f)
                    ),
                    radius = rad,
                    center = r.center
                )
            }
        }
    }
}

// =====================================================================================
// Ambient particles / shader effects. Positions are analytic functions of time, so a frame allocates nothing.
// =====================================================================================

@Composable
fun rememberFrameTime(active: Boolean, fps30: Boolean): FloatState {
    val t = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, fps30) {
        if (!active) return@LaunchedEffect
        var base = -1L
        var last = 0L
        val minStep = if (fps30) 33_000_000L else 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (base < 0L) base = now
                if (now - last >= minStep) {
                    last = now
                    t.floatValue = (now - base) / 1_000_000_000f
                }
            }
        }
    }
    return t
}

@Composable
fun ParticleLayer(
    effect: ParticleEffect,
    density: Float,
    speed: Float,
    tint: Color,
    playing: Boolean,
    fps30: Boolean,
    modifier: Modifier = Modifier
) {
    if (effect == ParticleEffect.NONE) return
    val count = when (effect) {
        ParticleEffect.SNOW -> (8 + 52 * density).toInt()
        ParticleEffect.RAIN -> (10 + 60 * density).toInt()
        ParticleEffect.STARS -> (6 + 28 * density).toInt()
        else -> 1
    }
    // x, y, size, speed per particle
    val seeds = remember(effect, count) {
        val rnd = Random(effect.ordinal * 977 + count)
        FloatArray(count * 4) { rnd.nextFloat() }
    }
    val time = rememberFrameTime(active = true, fps30 = fps30)
    val sp = 0.25f + speed * 1.75f
    val path = remember { Path() }

    Canvas(modifier) {
        val t = time.floatValue * sp
        val w = size.width
        val h = size.height
        when (effect) {
            ParticleEffect.SNOW -> {
                for (i in 0 until count) {
                    val sx = seeds[i * 4]
                    val sy = seeds[i * 4 + 1]
                    val sz = seeds[i * 4 + 2]
                    val vs = seeds[i * 4 + 3]
                    val y = ((sy + t * 0.07f * (0.5f + vs)) % 1f) * h
                    val xRaw = sx + sin(t * 0.6f + sy * 6.2831f) * 0.03f
                    val x = (((xRaw % 1f) + 1f) % 1f) * w
                    drawCircle(
                        color = Color.White.copy(alpha = 0.55f + 0.4f * sz),
                        radius = (0.7f + sz * 1.7f).dp.toPx(),
                        center = Offset(x, y)
                    )
                }
            }
            ParticleEffect.RAIN -> {
                for (i in 0 until count) {
                    val sx = seeds[i * 4]
                    val sy = seeds[i * 4 + 1]
                    val sz = seeds[i * 4 + 2]
                    val vs = seeds[i * 4 + 3]
                    val y = ((sy + t * (0.8f + vs * 0.7f)) % 1f) * (h + 12.dp.toPx()) - 6.dp.toPx()
                    val x = sx * w
                    drawLine(
                        color = tint.copy(alpha = 0.30f + 0.35f * sz),
                        start = Offset(x, y),
                        end = Offset(x - 1.6.dp.toPx(), y + (5f + sz * 7f).dp.toPx()),
                        strokeWidth = 1.1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
            ParticleEffect.STARS -> {
                for (i in 0 until count) {
                    val sx = seeds[i * 4]
                    val sy = seeds[i * 4 + 1]
                    val sz = seeds[i * 4 + 2]
                    val vs = seeds[i * 4 + 3]
                    val tw = 0.25f + 0.75f * abs(sin(t * (0.7f + vs * 1.8f) + sz * 10f))
                    val c = Offset(sx * w, sy * h)
                    val r = (1.2f + sz * 2.6f).dp.toPx() * (0.6f + 0.6f * tw)
                    val col = Color.White.copy(alpha = tw)
                    drawLine(col, Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(col, Offset(c.x, c.y - r), Offset(c.x, c.y + r), strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(col, radius = r * 0.28f, center = c)
                }
            }
            ParticleEffect.AURORA -> drawAurora(path, t, tint)
            ParticleEffect.AUDIO_PULSE -> drawAudioPulse(t, tint, playing)
            ParticleEffect.CYBER_GRID -> drawCyberGrid(t, tint)
            ParticleEffect.NONE -> Unit
        }
    }
}

private fun DrawScope.drawAurora(path: Path, t: Float, tint: Color) {
    val w = size.width
    val h = size.height
    val cols = listOf(
        Color(0xFF00E5FF), Color(0xFF34C759), Color(0xFF8E7CFF)
    )
    for (k in 0 until 3) {
        path.rewind()
        val steps = 14
        val base = h * (0.30f + 0.18f * k)
        val amp = h * 0.22f
        path.moveTo(0f, base)
        for (i in 0..steps) {
            val x = w * i / steps
            val y = base + sin(x / w * 5.2f + t * (0.55f + 0.2f * k) + k * 1.7f) * amp
            path.lineTo(x, y)
        }
        for (i in steps downTo 0) {
            val x = w * i / steps
            val y = base + h * 0.55f + sin(x / w * 3.6f - t * 0.5f + k) * amp * 0.8f
            path.lineTo(x, y)
        }
        path.close()
        val c = if (tint == Color.Unspecified) cols[k] else Color(
            red = (cols[k].red * 0.5f + tint.red * 0.5f),
            green = (cols[k].green * 0.5f + tint.green * 0.5f),
            blue = (cols[k].blue * 0.5f + tint.blue * 0.5f)
        )
        drawPath(
            path = path,
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, c.copy(alpha = 0.34f), c.copy(alpha = 0.22f), Color.Transparent)
            )
        )
    }
}

private fun DrawScope.drawAudioPulse(t: Float, tint: Color, playing: Boolean) {
    val energy = if (playing) 0.55f + 0.45f * abs(sin(t * 5.3f) * sin(t * 2.1f + 0.7f)) else 0.18f
    val rad = size.height / 2f
    for (k in 0 until 3) {
        val phase = ((t * 0.7f + k / 3f) % 1f)
        val inset = phase * size.height * 0.45f
        drawRoundRect(
            color = tint.copy(alpha = (1f - phase) * 0.40f * energy),
            topLeft = Offset(inset, inset),
            size = Size((size.width - inset * 2f).coerceAtLeast(1f), (size.height - inset * 2f).coerceAtLeast(1f)),
            cornerRadius = CornerRadius((rad - inset).coerceAtLeast(1f)),
            style = Stroke(width = 2.dp.toPx() * (1f - phase) + 0.5f)
        )
    }
}

private fun DrawScope.drawCyberGrid(t: Float, tint: Color) {
    val w = size.width
    val h = size.height
    val horizon = h * 0.38f
    val col = tint.copy(alpha = 0.32f)
    val vCount = 12
    for (i in 0..vCount) {
        val fx = i / vCount.toFloat()
        val xb = (fx - 0.5f) * w * 3.2f + w * 0.5f
        drawLine(col, Offset(w * 0.5f + (fx - 0.5f) * w * 0.25f, horizon), Offset(xb, h), strokeWidth = 1f)
    }
    val hCount = 6
    for (i in 0 until hCount) {
        val f = ((i + (t * 0.45f) % 1f) / hCount)
        val y = horizon + (h - horizon) * f * f
        drawLine(col.copy(alpha = 0.10f + 0.32f * f), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
    }
    drawLine(tint.copy(alpha = 0.5f), Offset(0f, horizon), Offset(w, horizon), strokeWidth = 1.2f)
    @Suppress("UNUSED_VARIABLE") val pi = PI
}
