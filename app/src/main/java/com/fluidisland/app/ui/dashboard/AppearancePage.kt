package com.fluidisland.app.ui.dashboard

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.IslandStyle
import com.fluidisland.app.core.ParticleEffect
import com.fluidisland.app.ui.common.ChipSelector
import com.fluidisland.app.ui.common.GlassCard
import com.fluidisland.app.ui.common.Hairline
import com.fluidisland.app.ui.common.SectionLabel
import com.fluidisland.app.ui.common.SliderRow
import com.fluidisland.app.ui.common.SwitchRow
import com.fluidisland.app.ui.theme.FluidColors
import kotlin.math.roundToInt

private fun pct(x: Float) = "${(x * 100f).roundToInt()}%"

/** Position, size, split mode, style picker + Liquid Glass lab, touch FX, particle studio. */
@Composable
fun AppearancePage(preview: IslandController, settings: IslandSettings) {
    Column(Modifier.fillMaxWidth()) {
        PinnedPreview(preview, settings)
        PageColumn {
            // ------------------------------------------------------------------ geometry
            SectionLabel("Posisi & ukuran")
            GlassCard {
                SliderRow("Geser horizontal (X)", settings.offsetXDp, -120f..120f, dpText(settings.offsetXDp), {
                    updateSettings { s -> s.copy(offsetXDp = it) }
                })
                SliderRow("Geser vertikal (Y)", settings.offsetYDp, -20f..80f, dpText(settings.offsetYDp), {
                    updateSettings { s -> s.copy(offsetYDp = it) }
                })
                SliderRow("Lebar pill", settings.compactWidthDp, 100f..260f, dpText(settings.compactWidthDp), {
                    updateSettings { s -> s.copy(compactWidthDp = it) }
                })
                SliderRow("Tinggi pill", settings.compactHeightDp, 26f..48f, dpText(settings.compactHeightDp), {
                    updateSettings { s -> s.copy(compactHeightDp = it) }
                })
                SliderRow("Radius sudut kartu (morph)", settings.expandedRadiusDp, 20f..50f, dpText(settings.expandedRadiusDp), {
                    updateSettings { s -> s.copy(expandedRadiusDp = it) }
                })
            }

            SectionLabel("Mode pill")
            GlassCard {
                SwitchRow(
                    title = "Split Dual-Pill",
                    checked = settings.splitMode,
                    onChange = { on -> updateSettings { it.copy(splitMode = on) } },
                    subtitle = "Aktivitas kedua muncul sebagai gelembung terpisah yang menyatu seperti metaball. Ketuk gelembung untuk menukar."
                )
                Hairline(Modifier.padding(vertical = 4.dp))
                SwitchRow(
                    title = "Tampilkan saat idle",
                    checked = settings.showWhenIdle,
                    onChange = { on -> updateSettings { it.copy(showWhenIdle = on) } },
                    subtitle = "Mati (disarankan): island hanya muncul ketika ada aktivitas."
                )
            }

            // ------------------------------------------------------------------ style
            SectionLabel("Gaya island")
            GlassCard {
                ChipSelector(
                    options = IslandStyle.entries.map { it to it.label },
                    selected = settings.style,
                    onSelect = { st -> updateSettings { it.copy(style = st) } }
                )
                Text(
                    styleHint(settings.style),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            val glass = settings.style == IslandStyle.LIQUID_GLASS
            SectionLabel("Liquid Glass lab")
            GlassCard {
                if (!glass) {
                    Text(
                        "Pilih gaya ‘Liquid Glass’ untuk mengubah parameter optik di bawah.",
                        color = FluidColors.AlertAmber,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                } else if (Build.VERSION.SDK_INT < 33) {
                    Text(
                        "Android < 13: refraksi AGSL diganti gradasi + highlight (tampilan tetap mirip).",
                        color = FluidColors.AlertAmber,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                SliderRow("Indeks refraksi", settings.refraction, 0f..1f, pct(settings.refraction), {
                    updateSettings { s -> s.copy(refraction = it) }
                }, enabled = glass)
                SliderRow("Kekuatan distorsi", settings.distortion, 0f..1f, pct(settings.distortion), {
                    updateSettings { s -> s.copy(distortion = it) }
                }, enabled = glass)
                SliderRow("Aberasi kromatik", settings.chromatic, 0f..1f, pct(settings.chromatic), {
                    updateSettings { s -> s.copy(chromatic = it) }
                }, enabled = glass)
                SliderRow("Highlight tepi (specular)", settings.specular, 0f..1f, pct(settings.specular), {
                    updateSettings { s -> s.copy(specular = it) }
                }, enabled = glass)
                SliderRow("Radius blur", settings.blurRadiusDp, 0f..40f, dpText(settings.blurRadiusDp), {
                    updateSettings { s -> s.copy(blurRadiusDp = it) }
                }, enabled = glass)
                SliderRow("Opasitas tint kaca", settings.tintOpacity, 0.1f..1f, pct(settings.tintOpacity), {
                    updateSettings { s -> s.copy(tintOpacity = it) }
                }, enabled = glass)
                Hairline(Modifier.padding(vertical = 4.dp))
                SwitchRow(
                    title = "Blur latar sungguhan",
                    checked = settings.realBlur,
                    onChange = { on -> updateSettings { it.copy(realBlur = on) } },
                    subtitle = "Mengaburkan konten di belakang island (Android 12+). Lebih berat; otomatis dimatikan di mode hemat.",
                    enabled = Build.VERSION.SDK_INT >= 31
                )
            }

            // ------------------------------------------------------------------ touch
            SectionLabel("Efek sentuhan")
            GlassCard {
                SwitchRow("Radial touch glow", settings.touchGlow, { on -> updateSettings { it.copy(touchGlow = on) } })
                SwitchRow("Liquid ripple", settings.touchRipple, { on -> updateSettings { it.copy(touchRipple = on) } })
                SwitchRow(
                    title = "Magnetic 3D tilt",
                    checked = settings.touchTilt,
                    onChange = { on -> updateSettings { it.copy(touchTilt = on) } },
                    subtitle = "Island miring sedikit ke arah jari."
                )
                SliderRow("Kekuatan tilt", settings.tiltStrength, 0f..1f, pct(settings.tiltStrength), {
                    updateSettings { s -> s.copy(tiltStrength = it) }
                }, enabled = settings.touchTilt)
            }

            // ------------------------------------------------------------------ particles
            SectionLabel("Efek partikel & ambient")
            GlassCard {
                ChipSelector(
                    options = ParticleEffect.entries.map { it to it.label },
                    selected = settings.particle,
                    onSelect = { p -> updateSettings { it.copy(particle = p) } }
                )
                val on = settings.particle != ParticleEffect.NONE
                SliderRow("Kepadatan", settings.particleDensity, 0f..1f, pct(settings.particleDensity), {
                    updateSettings { s -> s.copy(particleDensity = it) }
                }, enabled = on)
                SliderRow("Kecepatan", settings.particleSpeed, 0f..1f, pct(settings.particleSpeed), {
                    updateSettings { s -> s.copy(particleSpeed = it) }
                }, enabled = on)
                Text("Warna", color = Color.White.copy(alpha = if (on) 0.92f else 0.45f), fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                ColorSwatches(selected = settings.particleColor, enabled = on) { c ->
                    updateSettings { it.copy(particleColor = c) }
                }
                Text(
                    "Partikel hanya digambar di dalam batas island. Di mode hemat, partikel dibatasi atau dimatikan.",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

private fun styleHint(s: IslandStyle): String = when (s) {
    IslandStyle.OLED -> "Hitam pekat murni, menyatu dengan layar AMOLED dan lubang kamera."
    IslandStyle.FROSTED -> "Kaca gelap buram #0A0A0C 85% dengan rim tipis."
    IslandStyle.LIQUID_GLASS -> "Kaca cair ala iOS 26/27: refraksi, aberasi kromatik, highlight tepi."
    IslandStyle.NEON -> "Hitam dengan cincin cahaya neon mengikuti warna aksen."
    IslandStyle.ADAPTIVE -> "Gradasi mengikuti warna dominan cover album / ikon notifikasi."
    IslandStyle.OUTLINE -> "Transparan ringan dengan garis tepi minimal."
}

/** 0 = auto (follows the island accent), then a handful of presets. */
@Composable
internal fun ColorSwatches(selected: Int, enabled: Boolean, onPick: (Int) -> Unit) {
    val presets = listOf(
        0 to "Auto",
        0xFF00E5FF.toInt() to "Cyan",
        0xFFFF9500.toInt() to "Amber",
        0xFF34C759.toInt() to "Hijau",
        0xFFFF4D9D.toInt() to "Pink",
        0xFFB388FF.toInt() to "Ungu",
        0xFFFFFFFF.toInt() to "Putih"
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for ((c, _) in presets) {
            val on = c == selected
            val fill: Modifier = if (c == 0) {
                Modifier.background(Brush.sweepGradient(listOf(Color.Cyan, Color.Magenta, Color.Yellow, Color.Cyan)))
            } else {
                Modifier.background(Color(c))
            }
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .then(fill)
                    .border(if (on) 2.5.dp else 1.dp, if (on) Color.White else Color.White.copy(alpha = 0.25f), CircleShape)
                    .clickable(enabled = enabled) { onPick(c) }
            )
        }
    }
}
