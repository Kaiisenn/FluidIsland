package com.fluidisland.app.ui.dashboard

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.PermId
import com.fluidisland.app.core.Permissions
import com.fluidisland.app.core.perfProfile
import com.fluidisland.app.service.IslandService
import com.fluidisland.app.ui.common.ActionButton
import com.fluidisland.app.ui.common.ChipSelector
import com.fluidisland.app.ui.common.GlassCard
import com.fluidisland.app.ui.common.Hairline
import com.fluidisland.app.ui.common.SectionLabel
import com.fluidisland.app.ui.common.SwitchRow
import com.fluidisland.app.ui.theme.FluidColors

/** Home: live preview island, master switch, status, and the test-trigger playground. */
@Composable
fun HomePage(preview: IslandController, settings: IslandSettings) {
    val ctx = LocalContext.current
    var landscape by rememberSaveable { mutableStateOf(false) }
    var sendReal by rememberSaveable { mutableStateOf(true) }
    var lastTap by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }

    val running by IslandEngine.serviceRunning.collectAsState()
    val listener by IslandEngine.listenerConnected.collectAsState()
    val missing = remember(tick, running, listener) { Permissions.essentialMissing(ctx) }
    val perf = remember(settings) { settings.perfProfile(ctx) }

    PageColumn {
        PreviewPanel(
            controller = preview,
            settings = settings,
            height = if (landscape) 230.dp else 330.dp,
            landscape = landscape,
            onOpen = { lastTap = "Tap → buka ${it.title.ifEmpty { it.kind.label }} (disimulasikan di preview)" }
        )
        ChipSelector(
            options = listOf(false to "Potret", true to "Lanskap"),
            selected = landscape,
            onSelect = { landscape = it }
        )
        if (lastTap.isNotEmpty()) {
            Text(lastTap, color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
        } else {
            Text(
                "Ketuk, tekan lama, atau geser pill di atas — sama persis dengan island sungguhan.",
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 6.dp)
            )
        }

        // ---- master switch + status
        GlassCard {
            SwitchRow(
                title = "Aktifkan Fluid Island",
                checked = settings.masterEnabled,
                onChange = { on ->
                    updateSettings { it.copy(masterEnabled = on) }
                    if (on) IslandService.start(ctx)
                },
                subtitle = when {
                    !settings.masterEnabled -> "Island dimatikan. Layanan tetap siaga, tidak menampilkan apa pun."
                    running -> "Overlay berjalan."
                    missing.isNotEmpty() -> "Overlay belum bisa jalan: izin penting belum lengkap."
                    else -> "Overlay belum berjalan. Ketuk ‘Mulai ulang layanan’ di tab Diagnosa."
                }
            )
            Hairline(Modifier.padding(vertical = 6.dp))
            StatusLine("Layanan overlay", running)
            StatusLine("Akses notifikasi", listener)
        }

        if (missing.isNotEmpty()) {
            GlassCard {
                Text("Izin belum lengkap", color = FluidColors.AlertAmber, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    missing.joinToString(" · ") { if (it == PermId.OVERLAY) "Tampil di atas aplikasi lain" else "Akses notifikasi" },
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
                )
                ActionButton("Buka panduan setup", Modifier.fillMaxWidth(), tone = 1) {
                    updateSettings { it.copy(onboardingDone = false) }
                }
            }
        }

        // ---- test triggers
        SectionLabel("Test trigger")
        GlassCard {
            SwitchRow(
                title = "Kirim juga ke island sungguhan",
                checked = sendReal,
                onChange = { sendReal = it },
                subtitle = "Mati = hanya preview di atas. Semua tes otomatis hilang sendiri."
            )
            Hairline(Modifier.padding(vertical = 6.dp))

            val main = listOf(
                DemoKind.CALL, DemoKind.MUSIC,
                DemoKind.CHARGING, DemoKind.FACE,
                DemoKind.GLASS, DemoKind.SNOW
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (pair in main.chunked(2)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (k in pair) {
                            TestButton(k.label, Modifier.weight(1f)) { DemoEvents.run(k, preview, sendReal) }
                        }
                    }
                }
            }

            Text(
                "Lainnya",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val extra = listOf(
                    DemoKind.NOTIF, DemoKind.NAV, DemoKind.BUDS, DemoKind.TIMER, DemoKind.VOLUME,
                    DemoKind.PRIVACY, DemoKind.LOWBAT, DemoKind.MULTI, DemoKind.CLEAR
                )
                for (k in extra) {
                    QuickChip(k.label) { DemoEvents.run(k, preview, sendReal) }
                }
            }
        }

        // ---- device tier note
        GlassCard {
            Text(
                if (perf.low) "Perangkat terdeteksi hemat (${ramText(ctx)})" else "Perangkat performa penuh (${ramText(ctx)})",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                if (perf.low) {
                    "Refraksi AGSL & motion blur diganti gradasi ringan, partikel dibatasi. Atur di tab Fisika."
                } else {
                    "Liquid Glass AGSL, motion blur, dan partikel aktif penuh. Bisa dihemat manual di tab Fisika."
                },
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

private fun ramText(ctx: Context): String {
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val mi = ActivityManager.MemoryInfo()
    am.getMemoryInfo(mi)
    val gb = mi.totalMem / (1024.0 * 1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "RAM %.1f GB", gb)
}

@Composable
private fun StatusLine(label: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .padding(end = 10.dp)
                .clip(RoundedCornerShape(50))
                .background(if (ok) FluidColors.ActiveGreen else FluidColors.AlertAmber)
                .padding(4.dp)
        )
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(
            if (ok) "Tersambung" else "Belum",
            color = if (ok) FluidColors.ActiveGreen else FluidColors.AlertAmber,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun TestButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(50.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.11f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            lineHeight = 16.sp
        )
    }
}
