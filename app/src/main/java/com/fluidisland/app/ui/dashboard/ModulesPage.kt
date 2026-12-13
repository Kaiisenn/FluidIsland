package com.fluidisland.app.ui.dashboard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fluidisland.app.core.AppRule
import com.fluidisland.app.core.BiometricMode
import com.fluidisland.app.core.Bitmaps
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.Permissions
import com.fluidisland.app.core.TapAction
import com.fluidisland.app.core.allowsPackage
import com.fluidisland.app.service.PomodoroEngine
import com.fluidisland.app.shizuku.ShizukuStatusBarController
import com.fluidisland.app.ui.common.ActionButton
import com.fluidisland.app.ui.common.Badge
import com.fluidisland.app.ui.common.ChipSelector
import com.fluidisland.app.ui.common.GlassCard
import com.fluidisland.app.ui.common.Hairline
import com.fluidisland.app.ui.common.SectionLabel
import com.fluidisland.app.ui.common.SliderRow
import com.fluidisland.app.ui.common.SwitchRow
import com.fluidisland.app.ui.theme.FluidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Every module / trigger toggle, behaviour, Shizuku status-bar hider, helper tools and per-app rules. */
@Composable
fun ModulesPage(settings: IslandSettings) {
    PageColumn {
        // ------------------------------------------------------------------ sources
        SectionLabel("Sumber aktivitas")
        GlassCard {
            SwitchRow("Notifikasi", settings.modNotifications, { on -> updateSettings { it.copy(modNotifications = on) } },
                subtitle = "Pesan & aplikasi biasa. Otomatis hilang dari island setelah beberapa detik.")
            SwitchRow("Musik (media player)", settings.modMedia, { on -> updateSettings { it.copy(modMedia = on) } },
                subtitle = "Cover, kontrol, seekbar, output audio.")
            SwitchRow("Lirik sinkron (live lyrics)", settings.modLyrics, { on -> updateSettings { it.copy(modLyrics = on) } },
                subtitle = "Diambil dari LRCLIB saat lagu berganti. Perlu internet.", enabled = settings.modMedia)
            SwitchRow("Panggilan", settings.modCalls, { on -> updateSettings { it.copy(modCalls = on) } })
            SwitchRow("Navigasi", settings.modNavigation, { on -> updateSettings { it.copy(modNavigation = on) } })
            SwitchRow("Live Activity & timer", settings.modLive, { on -> updateSettings { it.copy(modLive = on) } },
                subtitle = "Ojek / pesan-antar, timer, stopwatch.")
            SwitchRow("Pengisian daya", settings.modCharging, { on -> updateSettings { it.copy(modCharging = on) } })
            SwitchRow("Peringatan baterai lemah", settings.modLowBattery, { on -> updateSettings { it.copy(modLowBattery = on) } })
            SwitchRow("Buka kunci (Face / Fingerprint)", settings.modBiometric, { on -> updateSettings { it.copy(modBiometric = on) } })
            Text("Animasi buka kunci", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            ChipSelector(
                options = BiometricMode.entries.map { it to it.label },
                selected = settings.biometricMode,
                onSelect = { m -> updateSettings { it.copy(biometricMode = m) } }
            )
            SwitchRow("Bluetooth / TWS earbuds", settings.modBluetooth, { on -> updateSettings { it.copy(modBluetooth = on) } },
                subtitle = "Baterai L/R/Case hanya tampil bila perangkat melaporkannya ke Android.")
            SwitchRow("Volume, kecerahan, senyap & DND", settings.modVolume, { on -> updateSettings { it.copy(modVolume = on) } })
            SwitchRow("Titik privasi (mikrofon / kamera)", settings.modPrivacy, { on -> updateSettings { it.copy(modPrivacy = on) } },
                subtitle = "Heuristik: Android tidak memberi tahu aplikasi mana yang merekam. Matikan bila terasa salah deteksi.")
            SwitchRow("Status: hotspot, VPN, rekam layar, senter", settings.modStatus, { on -> updateSettings { it.copy(modStatus = on) } })
            SwitchRow("Clipboard pill", settings.modClipboard, { on -> updateSettings { it.copy(modClipboard = on) } },
                subtitle = "Salin / bagikan / buka teks & tautan yang baru disalin. Android 10+ membatasi pembacaan clipboard di latar.")
            SwitchRow("Meter kecepatan jaringan", settings.modNetSpeed, { on -> updateSettings { it.copy(modNetSpeed = on) } })
        }

        // ------------------------------------------------------------------ landscape
        SectionLabel("Landscape & layar penuh")
        GlassCard {
            SwitchRow("Mode landscape", settings.modLandscape, { on -> updateSettings { it.copy(modLandscape = on) } },
                subtitle = "Island menjadi kapsul vertikal di dekat punch-hole saat layar diputar.")
            SwitchRow("Sembunyi otomatis di video / game layar penuh", settings.autoHideFullscreen,
                { on -> updateSettings { it.copy(autoHideFullscreen = on) } },
                subtitle = "Garis kecil di tepi atas bisa diketuk untuk memunculkan island 6 detik.")
        }

        // ------------------------------------------------------------------ behaviour
        SectionLabel("Perilaku")
        GlassCard {
            Text("Ketuk pill", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            ChipSelector(
                options = TapAction.entries.map { it to it.label },
                selected = settings.tapAction,
                onSelect = { a -> updateSettings { it.copy(tapAction = a) } }
            )
            SwitchRow("Haptic feedback", settings.haptics, { on -> updateSettings { it.copy(haptics = on) } })
            SliderRow("Lama notifikasi tampil", settings.notifLingerSec.toFloat(), 4f..30f, "${settings.notifLingerSec} dtk", { v ->
                updateSettings { s -> s.copy(notifLingerSec = v.roundToInt()) }
            })
            SwitchRow("Intip island saat musik mulai", settings.mediaPeek, { on -> updateSettings { it.copy(mediaPeek = on) } })
            SliderRow("Tahan island setelah musik dijeda", settings.pauseLingerSec.toFloat(), 0f..120f, "${settings.pauseLingerSec} dtk", { v ->
                updateSettings { s -> s.copy(pauseLingerSec = v.roundToInt()) }
            })
        }

        // ------------------------------------------------------------------ shizuku
        SectionLabel("Status bar (Shizuku)")
        ShizukuCard(settings)

        // ------------------------------------------------------------------ tools
        SectionLabel("Alat bantu island")
        PomodoroCard()

        // ------------------------------------------------------------------ per-app
        SectionLabel("Aturan per aplikasi")
        PerAppRules(settings)
    }
}

// ============================================================================================ Shizuku

@Composable
private fun ShizukuCard(settings: IslandSettings) {
    val info by ShizukuStatusBarController.info.collectAsState()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ShizukuStatusBarController.refresh() }

    GlassCard {
        SwitchRow(
            title = "Geser / sembunyikan ikon status bar",
            checked = settings.shizukuStatusBar,
            onChange = { on ->
                updateSettings { it.copy(shizukuStatusBar = on) }
                if (on) {
                    ShizukuStatusBarController.refresh()
                    if (!Permissions.shizuku()) ShizukuStatusBarController.requestPermission()
                }
            },
            subtitle = "Saat island melebar, jam & ikon sistem disembunyikan agar tidak bertabrakan, lalu dipulihkan seketika island menyusut."
        )
        SwitchRow("Sembunyikan jam", settings.statusHideClock, { on -> updateSettings { it.copy(statusHideClock = on) } },
            enabled = settings.shizukuStatusBar)
        SwitchRow("Sembunyikan ikon sistem & notifikasi", settings.statusHideIcons, { on -> updateSettings { it.copy(statusHideIcons = on) } },
            enabled = settings.shizukuStatusBar)
        Hairline(Modifier.padding(vertical = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Badge(if (info.running) "Shizuku jalan" else "Shizuku mati", if (info.running) FluidColors.ActiveGreen else FluidColors.AlertAmber)
            Badge(if (info.granted) "Izin ✓" else "Izin belum", if (info.granted) FluidColors.ActiveGreen else FluidColors.AlertAmber)
        }
        Text(
            "Pemulihan otomatis dijamin: saat island menutup, layanan berhenti, aplikasi crash, atau dibuka lagi setelah dipaksa tutup. " +
                "Tombol darurat ada di tab Diagnosa.",
            color = Color.White.copy(alpha = 0.5f),
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

// ============================================================================================ Pomodoro

@Composable
private fun PomodoroCard() {
    val running by PomodoroEngine.running.collectAsState()
    val serviceRunning by IslandEngine.serviceRunning.collectAsState()
    GlassCard {
        Text("Pomodoro / Focus Timer", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "25 menit fokus lalu 5 menit istirahat, tampil sebagai Live Activity di island dengan tombol jeda / stop.",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (!running) {
                ActionButton("Mulai fokus 25 mnt", Modifier.weight(1f), tone = 1) { PomodoroEngine.start() }
                ActionButton("Mulai istirahat", Modifier.weight(1f)) { PomodoroEngine.start(PomodoroEngine.Phase.BREAK) }
            } else {
                ActionButton("Jeda / lanjut", Modifier.weight(1f)) { PomodoroEngine.toggle() }
                ActionButton("Stop", Modifier.weight(1f), tone = 2) { PomodoroEngine.stop() }
            }
        }
        if (!serviceRunning) {
            Text(
                "Overlay belum berjalan, timer baru terlihat setelah layanan aktif.",
                color = FluidColors.AlertAmber,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

// ============================================================================================ per-app rules

private data class AppEntry(val pkg: String, val label: String)

private fun loadLaunchableApps(ctx: Context): List<AppEntry> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val infos = try {
        if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
    } catch (e: Exception) {
        emptyList()
    }
    val own = ctx.packageName
    return infos.mapNotNull { ri ->
        val pkg = ri.activityInfo?.packageName
        if (pkg == null || pkg == own) null else AppEntry(pkg, ri.loadLabel(pm).toString())
    }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
}

/** Writes (or removes) one rule so the map never accumulates entries that equal the default behaviour. */
private fun withRule(s: IslandSettings, pkg: String, rule: AppRule?): IslandSettings =
    s.copy(appRules = if (rule == null) s.appRules - pkg else s.appRules + (pkg to rule))

private fun setAppEnabled(s: IslandSettings, pkg: String, on: Boolean): IslandSettings {
    val accent = s.appRules[pkg]?.accent ?: 0
    val default = !s.whitelistMode
    val rule = if (on == default && accent == 0) null else AppRule(on, accent)
    return withRule(s, pkg, rule)
}

private fun setAppAccent(s: IslandSettings, pkg: String, accent: Int): IslandSettings {
    val enabled = s.appRules[pkg]?.enabled ?: !s.whitelistMode
    val rule = if (accent == 0 && enabled == !s.whitelistMode) null else AppRule(enabled, accent)
    return withRule(s, pkg, rule)
}

@Composable
private fun PerAppRules(settings: IslandSettings) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadLaunchableApps(ctx) }
    }

    GlassCard {
        SwitchRow(
            title = "Mode whitelist",
            checked = settings.whitelistMode,
            onChange = { on -> updateSettings { it.copy(whitelistMode = on) } },
            subtitle = if (settings.whitelistMode) "Hanya aplikasi yang dicentang yang boleh tampil di island."
            else "Semua aplikasi boleh tampil, kecuali yang kamu matikan (blacklist)."
        )
        Text(
            "Ketuk sebuah aplikasi untuk memilih warna aksen khusus.",
            color = Color.White.copy(alpha = 0.5f),
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
        )

        // search box
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            if (query.isEmpty()) {
                Text("Cari aplikasi…", color = Color.White.copy(alpha = 0.4f), fontSize = 14.sp)
            }
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp),
                cursorBrush = SolidColor(FluidColors.AccentCyan),
                modifier = Modifier.fillMaxWidth()
            )
        }

        val list = apps
        if (list == null) {
            Text("Memuat daftar aplikasi…", color = Color.White.copy(alpha = 0.5f), fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
        } else {
            val q = query.trim().lowercase()
            val shown = remember(list, q, settings.appRules) {
                list.filter { q.isEmpty() || it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q) }
                    .sortedByDescending { if (settings.appRules.containsKey(it.pkg)) 1 else 0 }
                    .take(40)
            }
            Column(Modifier.padding(top = 8.dp)) {
                for (app in shown) {
                    AppRuleRow(
                        app = app,
                        settings = settings,
                        expanded = open == app.pkg,
                        onToggleExpand = { open = if (open == app.pkg) null else app.pkg }
                    )
                }
                if (shown.isEmpty()) {
                    Text("Tidak ada aplikasi yang cocok.", color = Color.White.copy(alpha = 0.5f), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                } else if (shown.size == 40) {
                    Text("Menampilkan 40 pertama. Gunakan pencarian untuk yang lain.", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun AppRuleRow(app: AppEntry, settings: IslandSettings, expanded: Boolean, onToggleExpand: () -> Unit) {
    val ctx = LocalContext.current
    val icon = remember(app.pkg) { Bitmaps.appIcon(ctx, app.pkg) }
    val allowed = settings.allowsPackage(app.pkg)
    val accent = settings.appRules[app.pkg]?.accent ?: 0

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggleExpand)
                .padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Image(icon.asImageBitmap(), contentDescription = null, modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)))
            } else {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.12f)))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    app.pkg,
                    color = Color.White.copy(alpha = 0.4f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (accent != 0) {
                Box(Modifier.padding(end = 10.dp).size(12.dp).clip(CircleShape).background(Color(accent)))
            }
            Switch(
                checked = allowed,
                onCheckedChange = { on -> updateSettings { s -> setAppEnabled(s, app.pkg, on) } },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = FluidColors.AccentCyan,
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = Color.White.copy(alpha = 0.8f),
                    uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
        if (expanded) {
            Column(Modifier.padding(start = 46.dp, bottom = 8.dp)) {
                Text("Warna aksen island untuk aplikasi ini", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))
                ColorSwatches(selected = accent, enabled = true) { c ->
                    updateSettings { s -> setAppAccent(s, app.pkg, c) }
                }
            }
        }
    }
}
