package com.fluidisland.app.ui.dashboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fluidisland.app.core.AnimPreset
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.PerfMode
import com.fluidisland.app.core.dampingRatio
import com.fluidisland.app.core.perfProfile
import com.fluidisland.app.core.stiffness
import com.fluidisland.app.ui.common.Badge
import com.fluidisland.app.ui.common.ChipSelector
import com.fluidisland.app.ui.common.GlassCard
import com.fluidisland.app.ui.common.Hairline
import com.fluidisland.app.ui.common.SectionLabel
import com.fluidisland.app.ui.common.SliderRow
import com.fluidisland.app.ui.common.SwitchRow
import com.fluidisland.app.ui.theme.FluidColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Switch to CUSTOM the moment a slider is touched, seeding the custom values from the preset that was active,
 * so tuning always starts from what the user was looking at.
 */
private fun IslandSettings.tune(block: IslandSettings.() -> IslandSettings): IslandSettings {
    val base = if (preset == AnimPreset.CUSTOM) this else copy(
        preset = AnimPreset.CUSTOM,
        customDamping = preset.damping,
        customStiffness = preset.stiffness,
        customOvershoot = 0f,
        customSpeed = 1f
    )
    return base.block()
}

@Composable
fun PhysicsPage(preview: IslandController, settings: IslandSettings) {
    val ctx = LocalContext.current
    val perf = remember(settings) { settings.perfProfile(ctx) }
    val custom = settings.preset == AnimPreset.CUSTOM
    val damping = settings.dampingRatio()
    val stiff = settings.stiffness()
    val response = (2.0 * PI / sqrt(stiff.toDouble())).toFloat()

    Column(Modifier.fillMaxWidth()) {
        PinnedPreview(preview, settings)
        PageColumn {
            // ------------------------------------------------------------------ presets
            SectionLabel("Preset animasi")
            GlassCard {
                ChipSelector(
                    options = AnimPreset.entries.map { it to it.label },
                    selected = settings.preset,
                    onSelect = { p -> updateSettings { it.copy(preset = p) } }
                )
                Text(
                    "Damping ${f2(damping)} · Stiffness ${stiff.roundToInt()} · Respons ≈ ${f2(response)} dtk",
                    color = FluidColors.AccentCyan,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
                )
                SpringPreview(damping, stiff)
            }

            SectionLabel("Fine-tuning")
            GlassCard {
                Text(
                    if (custom) "Mode Custom aktif." else "Geser slider mana pun untuk beralih ke Custom (mulai dari preset saat ini).",
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                SliderRow(
                    "Damping ratio",
                    if (custom) settings.customDamping else settings.preset.damping,
                    0.25f..1.2f,
                    f2(if (custom) settings.customDamping else settings.preset.damping),
                    { v -> updateSettings { s -> s.tune { copy(customDamping = v) } } }
                )
                SliderRow(
                    "Stiffness",
                    if (custom) settings.customStiffness else settings.preset.stiffness,
                    120f..1800f,
                    (if (custom) settings.customStiffness else settings.preset.stiffness).roundToInt().toString(),
                    { v -> updateSettings { s -> s.tune { copy(customStiffness = v) } } }
                )
                SliderRow(
                    "Overshoot",
                    if (custom) settings.customOvershoot else 0f,
                    0f..1f,
                    f2(if (custom) settings.customOvershoot else 0f),
                    { v -> updateSettings { s -> s.tune { copy(customOvershoot = v) } } }
                )
                SliderRow(
                    "Kecepatan transisi",
                    if (custom) settings.customSpeed else 1f,
                    0.5f..2f,
                    "${f2(if (custom) settings.customSpeed else 1f)}×",
                    { v -> updateSettings { s -> s.tune { copy(customSpeed = v) } } }
                )
            }

            // ------------------------------------------------------------------ motion blur
            SectionLabel("Motion blur")
            GlassCard {
                SwitchRow(
                    title = "Motion blur dinamis",
                    checked = settings.motionBlur,
                    onChange = { on -> updateSettings { it.copy(motionBlur = on) } },
                    subtitle = "Blur searah yang mengikuti kecepatan morph, swipe, dan pergantian aktivitas (Android 12+)."
                )
                SliderRow(
                    "Intensitas",
                    settings.motionBlurIntensity,
                    0f..1f,
                    "${(settings.motionBlurIntensity * 100f).roundToInt()}%",
                    { v -> updateSettings { s -> s.copy(motionBlurIntensity = v) } },
                    enabled = settings.motionBlur
                )
            }

            // ------------------------------------------------------------------ low-end optimizer
            SectionLabel("Low-End Optimizer")
            GlassCard {
                ChipSelector(
                    options = PerfMode.entries.map { it to it.label },
                    selected = settings.perfMode,
                    onSelect = { m -> updateSettings { it.copy(perfMode = m) } }
                )
                Box(Modifier.padding(top = 6.dp)) {
                    if (perf.low) Badge("MODE HEMAT AKTIF", FluidColors.AlertAmber) else Badge("PERFORMA PENUH", FluidColors.ActiveGreen)
                }
                Hairline(Modifier.padding(vertical = 8.dp))
                Text(
                    "Berlaku hanya saat mode hemat aktif (otomatis bila RAM < 4 GB / low-RAM, atau dipaksa di atas):",
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 12.sp
                )
                SwitchRow(
                    title = "Ganti refraksi AGSL dengan gradasi",
                    checked = settings.perfNoShader,
                    onChange = { on -> updateSettings { it.copy(perfNoShader = on) } },
                    subtitle = "Alpha-gradient pra-render, jauh lebih ringan di GPU."
                )
                SwitchRow(
                    title = "Matikan motion blur real-time",
                    checked = settings.perfNoMotionBlur,
                    onChange = { on -> updateSettings { it.copy(perfNoMotionBlur = on) } }
                )
                SwitchRow(
                    title = "Matikan partikel",
                    checked = settings.perfNoParticles,
                    onChange = { on -> updateSettings { it.copy(perfNoParticles = on) } }
                )
                SwitchRow(
                    title = "Visualizer & efek 30 FPS",
                    checked = settings.perfFps30,
                    onChange = { on -> updateSettings { it.copy(perfFps30 = on) } },
                    subtitle = "Morph spring tetap tajam; hanya animasi dekoratif yang diturunkan."
                )
            }
        }
    }
}

/**
 * Left: the step response of the effective spring (target = dashed line, so overshoot is visible at a glance).
 * Bottom: a ball driven by the real `spring()` spec that shuttles back and forth, so you can *feel* the preset.
 */
@Composable
private fun SpringPreview(damping: Float, stiffness: Float) {
    val ball = remember { Animatable(0f) }
    LaunchedEffect(damping, stiffness) {
        val spec = spring<Float>(dampingRatio = damping, stiffness = stiffness)
        while (true) {
            ball.animateTo(1f, spec)
            delay(450)
            ball.animateTo(0f, spec)
            delay(450)
        }
    }

    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.05f))
        ) {
            val pad = 10.dp.toPx()
            val w = size.width - 2 * pad
            val h = size.height - 2 * pad
            // simulate x'' = -k (x - 1) - c x'   (unit mass, semi-implicit Euler)
            val k = stiffness
            val c = 2f * damping * sqrt(k)
            val dt = 1f / 480f
            val tMax = 1.1f
            val steps = (tMax / dt).toInt()
            var x = 0f
            var v = 0f
            var peak = 1f
            val xs = FloatArray(steps + 1)
            for (i in 0..steps) {
                xs[i] = x
                peak = max(peak, x)
                val a = -k * (x - 1f) - c * v
                v += a * dt
                x += v * dt
            }
            val top = peak.coerceAtLeast(1f)
            fun yOf(value: Float) = pad + h * (1f - value / top)

            // target line
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(pad, yOf(1f)),
                end = Offset(pad + w, yOf(1f)),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )
            val path = Path()
            for (i in 0..steps) {
                val px = pad + w * (i / steps.toFloat())
                val py = yOf(xs[i])
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(path, FluidColors.AccentCyan, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .height(30.dp)
        ) {
            val r = 9.dp.toPx()
            val y = size.height / 2f
            drawLine(
                Color.White.copy(alpha = 0.14f),
                Offset(r, y),
                Offset(size.width - r, y),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round
            )
            val x = r + (size.width - 2 * r) * ball.value
            drawCircle(FluidColors.AccentCyan, radius = r, center = Offset(x, y))
        }
    }
}
