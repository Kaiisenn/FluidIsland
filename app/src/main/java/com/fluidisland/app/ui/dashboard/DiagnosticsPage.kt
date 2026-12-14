package com.fluidisland.app.ui.dashboard

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fluidisland.app.BuildConfig
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.PermId
import com.fluidisland.app.core.Permissions
import com.fluidisland.app.core.SettingsRepository
import com.fluidisland.app.service.IslandNotificationListener
import com.fluidisland.app.service.IslandService
import com.fluidisland.app.shizuku.ShizukuStatusBarController
import com.fluidisland.app.ui.common.ActionButton
import com.fluidisland.app.ui.common.Badge
import com.fluidisland.app.ui.common.GlassCard
import com.fluidisland.app.ui.common.Hairline
import com.fluidisland.app.ui.common.SectionLabel
import com.fluidisland.app.ui.theme.FluidColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

private const val MAX_BACKUP_BYTES = 1_000_000

private fun safeStart(ctx: Context, intent: Intent) {
    try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        // this device has no such settings screen
    } catch (e: SecurityException) {
        // blocked by the OEM
    }
}

private fun readCapped(stream: InputStream): String {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0
    while (true) {
        val n = stream.read(buf)
        if (n < 0) break
        total += n
        if (total > MAX_BACKUP_BYTES) throw IllegalStateException("File terlalu besar untuk sebuah backup pengaturan")
        out.write(buf, 0, n)
    }
    return out.toString(Charsets.UTF_8.name())
}

private fun ageText(beat: Long, now: Long): String {
    if (beat <= 0L) return "belum ada aktivitas"
    val s = ((now - beat) / 1000L).coerceAtLeast(0L)
    return if (s < 120L) "$s dtk lalu" else "${s / 60L} mnt lalu"
}

/** Permission health, service heartbeat, Shizuku tools, JSON backup / restore. */
@Composable
fun DiagnosticsPage(settings: IslandSettings) {
    PageColumn {
        SectionLabel("Kesehatan izin")
        PermissionCard()

        SectionLabel("Layanan")
        ServiceCard()

        SectionLabel("Shizuku")
        ShizukuToolsCard()

        SectionLabel("Backup & restore pengaturan")
        BackupCard()

        SectionLabel("Lainnya")
        MiscCard()
    }
}

// ============================================================================================ permissions

private class PermInfo(val id: PermId, val title: String, val desc: String, val level: Int) // 0 required, 1 recommended, 2 optional

private val permInfos = listOf(
    PermInfo(PermId.ACCESSIBILITY, "Accessibility Service", "Menggambar island di atas status bar & layar kunci (bisa disentuh), mendeteksi aplikasi di depan, membuka panel notifikasi.", 0),
    PermInfo(PermId.NOTIFICATION_ACCESS, "Notification Access", "Membaca notifikasi, panggilan, dan sesi musik.", 0),
    PermInfo(PermId.OVERLAY, "Display Over Other Apps", "Cadangan bila aksesibilitas mati: island jadi overlay biasa (tidak bisa disentuh di area status bar).", 2),
    PermInfo(PermId.POST_NOTIFICATIONS, "Post Notifications", "Notifikasi layanan latar (Android 13+).", 1),
    PermInfo(PermId.BLUETOOTH, "Bluetooth Connect", "Popup earbuds / TWS saat terhubung.", 1),
    PermInfo(PermId.BATTERY, "Ignore Battery Optimizations", "Agar island tidak dimatikan sistem di latar.", 1),
    PermInfo(PermId.SHIZUKU, "Shizuku Authorization", "Opsional: sembunyikan ikon status bar saat island melebar.", 2)
)

@Composable
private fun PermissionCard() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            tick++
        }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    fun open(id: PermId) {
        when (id) {
            PermId.OVERLAY -> safeStart(ctx, Permissions.overlayIntent(ctx))
            PermId.NOTIFICATION_ACCESS -> safeStart(ctx, Permissions.notificationAccessIntent())
            PermId.ACCESSIBILITY -> safeStart(ctx, Permissions.accessibilityIntent())
            PermId.POST_NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            PermId.BLUETOOTH -> if (Build.VERSION.SDK_INT >= 31) btLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            PermId.BATTERY -> safeStart(ctx, Permissions.batteryIntent(ctx))
            PermId.SHIZUKU -> {
                if (Permissions.shizukuBinder()) ShizukuStatusBarController.requestPermission()
                else Permissions.shizukuAppIntent(ctx)?.let { safeStart(ctx, it) }
            }
        }
    }

    GlassCard {
        var first = true
        for (p in permInfos) {
            if (!first) Hairline(Modifier.padding(vertical = 8.dp))
            first = false
            val ok = remember(tick, p.id) { Permissions.granted(ctx, p.id) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(p.desc, color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, lineHeight = 15.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    when {
                        ok -> Badge("Granted", FluidColors.ActiveGreen)
                        p.level == 0 -> Badge("Required", FluidColors.AlertRed)
                        p.level == 1 -> Badge("Disarankan", FluidColors.AlertAmber)
                        else -> Badge("Opsional", Color.White.copy(alpha = 0.6f))
                    }
                    if (!ok) {
                        Text(
                            "Buka ›",
                            color = FluidColors.AccentCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable { open(p.id) }
                                .padding(top = 6.dp)
                        )
                    }
                }
            }
        }
        Hairline(Modifier.padding(vertical = 10.dp))
        Text(
            "Akses Notifikasi / Aksesibilitas abu-abu atau ditolak? Aplikasi di luar Play Store diblokir ‘setelan terbatas’. " +
                "Buka Info aplikasi → menu ⋮ → ‘Izinkan setelan terbatas’, lalu ulangi.",
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 12.sp
        )
        ActionButton("Buka info aplikasi", Modifier.padding(top = 8.dp)) {
            safeStart(ctx, Permissions.appDetailsIntent(ctx))
        }
    }
}

// ============================================================================================ services

@Composable
private fun ServiceCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val running by IslandEngine.serviceRunning.collectAsState()
    val listener by IslandEngine.listenerConnected.collectAsState()
    val access by IslandEngine.accessibilityConnected.collectAsState()
    val lBeat by IslandEngine.listenerBeat.collectAsState()
    val aBeat by IslandEngine.accessibilityBeat.collectAsState()
    val fg by IslandEngine.foregroundPackage.collectAsState()
    val now by produceState(SystemClock.elapsedRealtime()) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }

    GlassCard {
        HealthRow("Overlay island", running, if (running) "berjalan" else "tidak berjalan")
        Hairline(Modifier.padding(vertical = 6.dp))
        HealthRow("Notification listener", listener, if (listener) "tersambung · ${ageText(lBeat, now)}" else "terputus")
        Hairline(Modifier.padding(vertical = 6.dp))
        HealthRow("Accessibility service", access, if (access) "tersambung · ${ageText(aBeat, now)}" else "terputus")
        if (fg.isNotEmpty()) {
            Text("Aplikasi di depan: $fg", color = Color.White.copy(alpha = 0.4f), fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Mulai ulang layanan", Modifier.weight(1f)) {
                scope.launch {
                    IslandService.stop(ctx)
                    delay(450)
                    IslandService.start(ctx)
                }
            }
            ActionButton("Sambung ulang listener", Modifier.weight(1f)) {
                try {
                    NotificationListenerService.requestRebind(ComponentName(ctx, IslandNotificationListener::class.java))
                } catch (e: Exception) {
                    // not enabled yet
                }
            }
        }
    }
}

@Composable
private fun HealthRow(label: String, ok: Boolean, detail: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(detail, color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
        }
        Badge(if (ok) "OK" else "MATI", if (ok) FluidColors.ActiveGreen else FluidColors.AlertAmber)
    }
}

// ============================================================================================ shizuku tools

@Composable
private fun ShizukuToolsCard() {
    val scope = rememberCoroutineScope()
    val info by ShizukuStatusBarController.info.collectAsState()
    var message by remember { mutableStateOf("") }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { ShizukuStatusBarController.refresh() }

    GlassCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Badge(if (info.running) "Berjalan" else "Mati", if (info.running) FluidColors.ActiveGreen else FluidColors.AlertAmber)
            Badge(if (info.granted) "Izin ✓" else "Izin belum", if (info.granted) FluidColors.ActiveGreen else FluidColors.AlertAmber)
            Badge(if (info.connected) "Service ✓" else "Service —", if (info.connected) FluidColors.ActiveGreen else Color.White.copy(alpha = 0.6f))
        }
        if (info.hiddenNow) {
            Text(
                "Status bar sedang disembunyikan oleh island.",
                color = FluidColors.AlertAmber,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Minta izin", Modifier.weight(1f)) { ShizukuStatusBarController.requestPermission() }
            ActionButton("Tes koneksi", Modifier.weight(1f)) {
                scope.launch {
                    message = "Menguji…"
                    message = ShizukuStatusBarController.testConnection()
                }
            }
        }
        ActionButton("Restore Status Bar", Modifier.fillMaxWidth().padding(top = 8.dp), tone = 2) {
            scope.launch {
                message = "Memulihkan…"
                message = ShizukuStatusBarController.emergencyRestore()
            }
        }
        if (message.isNotEmpty()) {
            Text(message, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        }
        Text(
            "Tombol merah memaksa status bar kembali normal kapan pun, walau island sedang tidak aktif.",
            color = Color.White.copy(alpha = 0.4f),
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

// ============================================================================================ backup

@Composable
private fun BackupCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                message = try {
                    withContext(Dispatchers.IO) {
                        ctx.contentResolver.openOutputStream(uri, "wt")?.use {
                            it.write(SettingsRepository.exportJson().toByteArray(Charsets.UTF_8))
                        } ?: throw IllegalStateException("Tidak bisa menulis ke lokasi itu")
                    }
                    "Backup tersimpan."
                } catch (e: Exception) {
                    "Gagal menyimpan: ${e.message}"
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                message = try {
                    val text = withContext(Dispatchers.IO) {
                        ctx.contentResolver.openInputStream(uri)?.use { readCapped(it) }
                            ?: throw IllegalStateException("Tidak bisa membaca file itu")
                    }
                    SettingsRepository.importJson(text)?.let { "Gagal memulihkan: $it" } ?: "Pengaturan dipulihkan."
                } catch (e: Exception) {
                    "Gagal membaca: ${e.message}"
                }
            }
        }
    }

    GlassCard {
        Text(
            "Semua pengaturan disimpan sebagai satu berkas JSON.",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Ekspor ke file", Modifier.weight(1f), tone = 1) {
                exportLauncher.launch("fluid-island-backup.json")
            }
            ActionButton("Impor dari file", Modifier.weight(1f)) {
                importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Salin JSON", Modifier.weight(1f)) {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Fluid Island backup", SettingsRepository.exportJson()))
                message = "JSON disalin ke clipboard."
            }
            ActionButton("Bagikan", Modifier.weight(1f)) {
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, SettingsRepository.exportJson())
                safeStart(ctx, Intent.createChooser(send, "Bagikan backup"))
            }
        }
        ActionButton("Tempel JSON dari clipboard", Modifier.fillMaxWidth().padding(top = 8.dp)) {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
            message = if (text.isBlank()) {
                "Clipboard kosong."
            } else if (text.length > MAX_BACKUP_BYTES) {
                "Teks di clipboard terlalu besar."
            } else {
                SettingsRepository.importJson(text)?.let { "Gagal memulihkan: $it" } ?: "Pengaturan dipulihkan."
            }
        }
        if (message.isNotEmpty()) {
            Text(message, color = FluidColors.AccentCyan, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

// ============================================================================================ misc

@Composable
private fun MiscCard() {
    var confirmReset by remember { mutableStateOf(false) }
    LaunchedEffect(confirmReset) {
        if (confirmReset) {
            delay(4000)
            confirmReset = false
        }
    }

    GlassCard {
        ActionButton("Ulangi onboarding (animasi Hello)", Modifier.fillMaxWidth()) {
            updateSettings { it.copy(onboardingDone = false) }
        }
        ActionButton(
            if (confirmReset) "Yakin? Ketuk sekali lagi untuk reset" else "Reset semua pengaturan",
            Modifier.fillMaxWidth().padding(top = 8.dp),
            tone = 2
        ) {
            if (confirmReset) {
                SettingsRepository.resetAll()
                confirmReset = false
            } else {
                confirmReset = true
            }
        }
        Hairline(Modifier.padding(vertical = 12.dp))
        Text(
            "Fluid Island ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}",
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 11.sp
        )
    }
}
