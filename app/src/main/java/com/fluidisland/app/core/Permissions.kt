package com.fluidisland.app.core

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.fluidisland.app.service.IslandAccessibilityService
import rikka.shizuku.Shizuku

enum class PermId { OVERLAY, NOTIFICATION_ACCESS, ACCESSIBILITY, POST_NOTIFICATIONS, BLUETOOTH, BATTERY, SHIZUKU }

object Permissions {
    fun overlay(ctx: Context) = Settings.canDrawOverlays(ctx)

    fun notificationAccess(ctx: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun accessibility(ctx: Context): Boolean {
        val expected = ComponentName(ctx, IslandAccessibilityService::class.java).flattenToString()
        val enabled = try {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        } catch (e: Exception) {
            null
        } ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    fun postNotifications(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun bluetooth(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun battery(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    fun shizukuBinder(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Throwable) {
        false
    }

    fun shizuku(): Boolean = try {
        Shizuku.pingBinder() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) {
        false
    }

    fun granted(ctx: Context, id: PermId): Boolean = when (id) {
        PermId.OVERLAY -> overlay(ctx)
        PermId.NOTIFICATION_ACCESS -> notificationAccess(ctx)
        PermId.ACCESSIBILITY -> accessibility(ctx)
        PermId.POST_NOTIFICATIONS -> postNotifications(ctx)
        PermId.BLUETOOTH -> bluetooth(ctx)
        PermId.BATTERY -> battery(ctx)
        PermId.SHIZUKU -> shizuku()
    }

    /**
     * Required ones gate the island. The island is drawn as an accessibility overlay (above the status bar, and it
     * receives touches there), so the accessibility service is essential; "display over other apps" is only a
     * fallback and Shizuku + battery are recommended extras.
     */
    fun essentialMissing(ctx: Context): List<PermId> =
        listOf(PermId.NOTIFICATION_ACCESS, PermId.ACCESSIBILITY).filter { !granted(ctx, it) }

    fun label(id: PermId): String = when (id) {
        PermId.OVERLAY -> "Tampil di atas aplikasi lain"
        PermId.NOTIFICATION_ACCESS -> "Akses notifikasi"
        PermId.ACCESSIBILITY -> "Layanan aksesibilitas"
        PermId.POST_NOTIFICATIONS -> "Kirim notifikasi"
        PermId.BLUETOOTH -> "Bluetooth"
        PermId.BATTERY -> "Optimasi baterai"
        PermId.SHIZUKU -> "Shizuku"
    }

    // ---- intents ----
    fun overlayIntent(ctx: Context) =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun notificationAccessIntent() =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun accessibilityIntent() =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun batteryIntent(ctx: Context) =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun appDetailsIntent(ctx: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun shizukuAppIntent(ctx: Context): Intent? =
        ctx.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
