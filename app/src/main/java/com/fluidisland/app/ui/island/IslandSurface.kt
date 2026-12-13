package com.fluidisland.app.ui.island

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.IslandStyle
import com.fluidisland.app.core.PerfProfile
import com.fluidisland.app.ui.fx.LiquidGlassShader
import com.fluidisland.app.ui.fx.TouchFxState
import com.fluidisland.app.ui.fx.drawGlassFallback
import com.fluidisland.app.ui.fx.rememberFrameTime
import kotlin.math.sin

private val DarkGlass = Color(0xFF0A0A0C)

/** Two hues for the liquid glass colour field: the accent and a neighbour 45° around the wheel. */
private fun glassColors(accent: Color): Pair<Color, Color> {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
    val a = floatArrayOf(hsv[0], (hsv[1] * 0.9f + 0.1f).coerceAtMost(1f), 0.85f)
    val b = floatArrayOf((hsv[0] + 45f) % 360f, (hsv[1] * 0.8f).coerceAtMost(1f), 0.55f)
    return Pair(Color(android.graphics.Color.HSVToColor(a)), Color(android.graphics.Color.HSVToColor(b)))
}

private fun DrawScope.drawRim(radiusPx: Float, alpha: Float) {
    val w = 1.dp.toPx()
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = alpha * 1.6f), Color.White.copy(alpha = alpha * 0.4f))
        ),
        topLeft = Offset(w / 2f, w / 2f),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius((radiusPx - w / 2f).coerceAtLeast(0f)),
        style = Stroke(width = w)
    )
}

@Composable
fun IslandSurface(
    style: IslandStyle,
    settings: IslandSettings,
    perf: PerfProfile,
    accent: Color,
    radiusPx: () -> Float,
    glassMix: () -> Float,
    touch: TouchFxState,
    modifier: Modifier = Modifier
) {
    val useShader = style == IslandStyle.LIQUID_GLASS && perf.shaders && Build.VERSION.SDK_INT >= 33
    val time = rememberFrameTime(active = useShader || style == IslandStyle.NEON, fps30 = perf.fps30)
    val glass = remember { if (Build.VERSION.SDK_INT >= 33) LiquidGlassShader() else null }
    val colors = remember(accent) { glassColors(accent) }
    val soft = (1.5f - settings.blurRadiusDp / 36f).coerceIn(0.4f, 1.5f)

    Canvas(modifier) {
        val r = radiusPx()
        val mix = glassMix()
        val corner = CornerRadius(r)
        when (style) {
            IslandStyle.OLED -> {
                drawRoundRect(Color.Black, cornerRadius = corner)
                drawRim(r, 0.08f)
            }
            IslandStyle.FROSTED -> {
                drawRoundRect(DarkGlass.copy(alpha = 0.85f), cornerRadius = corner)
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                        endY = size.height * 0.65f
                    ),
                    cornerRadius = corner
                )
                drawRim(r, 0.16f)
            }
            IslandStyle.LIQUID_GLASS -> {
                val g = glass
                if (useShader && g != null && Build.VERSION.SDK_INT >= 33) {
                    val tp = touch.pos
                    val tOn = settings.touchGlow && tp.isSpecified
                    drawRoundRect(
                        brush = g.brush(
                            w = size.width, h = size.height, radiusPx = r,
                            time = time.floatValue,
                            refraction = settings.refraction, distortion = settings.distortion,
                            chroma = settings.chromatic, specular = settings.specular,
                            tint = settings.tintOpacity, glassMix = mix,
                            colorA = colors.first, colorB = colors.second,
                            touch = if (tOn) tp else Offset(-1000f, -1000f),
                            touchStrength = if (tOn) touch.glow.value else 0f,
                            soft = soft
                        ),
                        cornerRadius = corner,
                        size = size
                    )
                } else {
                    drawGlassFallback(r, accent, settings.tintOpacity, settings.specular, mix)
                }
            }
            IslandStyle.NEON -> {
                drawRoundRect(Color.Black.copy(alpha = 0.92f), cornerRadius = corner)
                val pulse = 0.65f + 0.35f * sin(time.floatValue * 2.2f)
                val neon = lerp(Color.White, accent, 0.75f)
                for (k in 3 downTo 1) {
                    val sw = (k * 2.6f + 1f).dp.toPx()
                    drawRoundRect(
                        color = neon.copy(alpha = 0.10f * pulse * (4 - k)),
                        topLeft = Offset(sw / 2f, sw / 2f),
                        size = Size(size.width - sw, size.height - sw),
                        cornerRadius = CornerRadius((r - sw / 2f).coerceAtLeast(0f)),
                        style = Stroke(width = sw)
                    )
                }
                val w = 1.6.dp.toPx()
                drawRoundRect(
                    brush = Brush.linearGradient(listOf(neon, Color.White.copy(alpha = 0.9f), neon)),
                    topLeft = Offset(w / 2f, w / 2f),
                    size = Size(size.width - w, size.height - w),
                    cornerRadius = CornerRadius((r - w / 2f).coerceAtLeast(0f)),
                    style = Stroke(width = w)
                )
            }
            IslandStyle.ADAPTIVE -> {
                val c1 = lerp(DarkGlass, lerp(accent, DarkGlass, 0.35f), mix)
                val c2 = lerp(DarkGlass, lerp(accent, DarkGlass, 0.78f), mix)
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(c1.copy(alpha = 0.97f), c2.copy(alpha = 0.97f)),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    ),
                    cornerRadius = corner
                )
                if (mix > 0.02f) {
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.16f * mix), Color.Transparent),
                            center = Offset(size.width * 0.2f, 0f),
                            radius = size.maxDimension * 0.8f
                        ),
                        cornerRadius = corner
                    )
                }
                drawRim(r, 0.20f)
            }
            IslandStyle.OUTLINE -> {
                drawRoundRect(Color.Black.copy(alpha = 0.72f), cornerRadius = corner)
                val w = 1.2.dp.toPx()
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.55f),
                    topLeft = Offset(w / 2f, w / 2f),
                    size = Size(size.width - w, size.height - w),
                    cornerRadius = CornerRadius((r - w / 2f).coerceAtLeast(0f)),
                    style = Stroke(width = w)
                )
            }
        }
    }
}
