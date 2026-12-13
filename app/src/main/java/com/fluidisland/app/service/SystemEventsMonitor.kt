package com.fluidisland.app.service

import android.app.KeyguardManager
import android.app.NotificationManager
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.fluidisland.app.core.ActivityAction
import com.fluidisland.app.core.ActivityKind
import com.fluidisland.app.core.BiometricMode
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.IslandState
import com.fluidisland.app.core.Permissions
import com.fluidisland.app.core.SettingsRepository
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Everything that comes from the OS rather than from notifications: charging, unlock, Bluetooth audio devices,
 * volume / brightness / ringer / DND HUDs, torch, VPN, hotspot, low battery and the mic / camera privacy dots.
 * All callbacks are delivered on the main thread.
 */
class SystemEventsMonitor(
    private val ctx: Context,
    private val controller: IslandController
) {
    companion object {
        const val CHARGING_ID = "charging"
        const val BIO_ID = "bio"
        const val PRIVACY_ID = "privacy"
        const val LOWBAT_ID = "lowbat"
        const val TORCH_ID = "torch"
        const val VPN_ID = "vpn"
        const val HOTSPOT_ID = "hotspot"

        private const val GREEN = 0xFF34C759.toInt()
        private const val AMBER = 0xFFFF9500.toInt()
        private const val CYAN = 0xFF00E5FF.toInt()
        private const val BT_BATTERY_ACTION = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        private const val BT_BATTERY_EXTRA = "android.bluetooth.device.extra.BATTERY_LEVEL"
        private const val VOLUME_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        private const val VOLUME_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val VOLUME_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        private const val AP_ACTION = "android.net.wifi.WIFI_AP_STATE_CHANGED"
        private const val TETHER_ACTION = "android.net.conn.TETHER_STATE_CHANGED"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val cam = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val conn = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val pwr = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val bat = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    private val s: IslandSettings get() = SettingsRepository.current

    private var started = false
    private var startedAt = 0L

    private fun now() = SystemClock.elapsedRealtime()

    // ---------------------------------------------------------------- lifecycle

    fun start() {
        if (started) return
        started = true
        startedAt = now()
        screenOnAt = now()

        val f = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BT_BATTERY_ACTION)
            addAction(VOLUME_ACTION)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(AP_ACTION)
            addAction(TETHER_ACTION)
        }
        try {
            ContextCompat.registerReceiver(ctx, receiver, f, ContextCompat.RECEIVER_EXPORTED)
        } catch (e: Exception) {
            // keep going; the other sources still work
        }

        try {
            val cr = ctx.contentResolver
            cr.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, brightnessObserver)
            cr.registerContentObserver(Settings.System.getUriFor("screen_brightness_float"), false, brightnessObserver)
            cr.registerContentObserver(Settings.System.getUriFor("screen_auto_brightness_adj"), false, brightnessObserver)
        } catch (e: Exception) {
            // ignore
        }

        try {
            cam.registerTorchCallback(torchCallback, handler)
        } catch (e: Exception) {
            // ignore
        }
        try {
            cam.registerAvailabilityCallback(cameraCallback, handler)
        } catch (e: Exception) {
            // ignore
        }
        try {
            am.registerAudioRecordingCallback(recordingCallback, handler)
        } catch (e: Exception) {
            // ignore
        }
        try {
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            conn.registerNetworkCallback(req, vpnCallback, handler)
        } catch (e: Exception) {
            // ignore
        }
    }

    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacksAndMessages(null)
        try {
            ctx.unregisterReceiver(receiver)
        } catch (e: Exception) {
            // ignore
        }
        try {
            ctx.contentResolver.unregisterContentObserver(brightnessObserver)
        } catch (e: Exception) {
            // ignore
        }
        try {
            cam.unregisterTorchCallback(torchCallback)
        } catch (e: Exception) {
            // ignore
        }
        try {
            cam.unregisterAvailabilityCallback(cameraCallback)
        } catch (e: Exception) {
            // ignore
        }
        try {
            am.unregisterAudioRecordingCallback(recordingCallback)
        } catch (e: Exception) {
            // ignore
        }
        try {
            conn.unregisterNetworkCallback(vpnCallback)
        } catch (e: Exception) {
            // ignore
        }
        for (id in listOf(CHARGING_ID, BIO_ID, PRIVACY_ID, LOWBAT_ID, TORCH_ID, VPN_ID, HOTSPOT_ID, "hud:volume", "hud:brightness", "hud:ringer", "hud:dnd")) {
            controller.remove(id)
        }
        btIds.toList().forEach { controller.remove(it) }
        btIds.clear()
    }

    // ---------------------------------------------------------------- receiver

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            try {
                when (intent.action) {
                    Intent.ACTION_BATTERY_CHANGED -> onBattery(intent)
                    Intent.ACTION_SCREEN_ON -> onScreenOn()
                    Intent.ACTION_SCREEN_OFF -> onScreenOff()
                    Intent.ACTION_USER_PRESENT -> onUserPresent()
                    BluetoothDevice.ACTION_ACL_CONNECTED -> onBtConnected(intent)
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> onBtDisconnected(intent)
                    BT_BATTERY_ACTION -> onBtBattery(intent)
                    VOLUME_ACTION -> onVolume(intent)
                    AudioManager.RINGER_MODE_CHANGED_ACTION -> onRinger()
                    NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> onDnd()
                    AP_ACTION -> {
                        val st = intent.getIntExtra("wifi_state", 0)
                        if (st % 10 == 3) setHotspot(true) else if (st % 10 == 1) setHotspot(false)
                    }
                    TETHER_ACTION -> {
                        val l = intent.getStringArrayListExtra("tetherArray") ?: intent.getStringArrayListExtra("activeArray")
                        setHotspot(!l.isNullOrEmpty())
                    }
                }
            } catch (e: Exception) {
                // a broken OEM broadcast must never take the service down
            }
        }
    }

    // ---------------------------------------------------------------- battery / charging

    private var batterySeen = false
    private var lastPlugged = false
    private var fullShown = false
    private var lowStage = 0
    private var lastFrac = 0f
    private var lastPlugType = 0
    private var lastVoltage = 0

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        if (level < 0 || scale <= 0) return
        val frac = level / scale.toFloat()
        val pct = (frac * 100f).roundToInt()
        val charging = plugged != 0
        lastFrac = frac
        lastPlugType = plugged
        lastVoltage = voltage

        if (!batterySeen) {
            // sticky delivery at registration time: only remember the state, never announce it
            batterySeen = true
            lastPlugged = charging
            lowStage = stageOf(pct)
            fullShown = charging && pct >= 100
            return
        }

        if (charging && !lastPlugged) {
            lowStage = 0
            fullShown = pct >= 100
            postCharging(frac, plugged, voltage, announce = true)
            handler.postDelayed({ refreshCharging() }, 1500L)
        } else if (!charging && lastPlugged) {
            controller.remove(CHARGING_ID)
            fullShown = false
        } else if (charging && status == BatteryManager.BATTERY_STATUS_FULL && !fullShown) {
            fullShown = true
            postCharging(1f, plugged, voltage, announce = true, full = true)
        }
        if (!charging) checkLow(pct)
        lastPlugged = charging
    }

    private fun stageOf(pct: Int) = when {
        pct <= 10 -> 2
        pct <= 20 -> 1
        else -> 0
    }

    private fun checkLow(pct: Int) {
        val stage = stageOf(pct)
        if (stage > lowStage && s.modLowBattery) {
            controller.post(
                IslandActivity(
                    id = LOWBAT_ID,
                    kind = ActivityKind.ALERT,
                    title = if (stage == 2) "Baterai kritis" else "Baterai lemah",
                    subtitle = "$pct% tersisa",
                    glyph = "battery_low",
                    accent = AMBER,
                    expansion = IslandState.HORIZONTAL_EXPANSION,
                    holdMs = 3800L,
                    expiresAtMs = now() + 4600L,
                    actions = listOf(ActivityAction("Hemat daya", 0) {
                        try {
                            ctx.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Exception) {
                            // ignore
                        }
                    })
                )
            )
        }
        lowStage = stage
    }

    private fun postCharging(frac: Float, plugged: Int, voltageMv: Int, announce: Boolean, full: Boolean = false) {
        val label = if (full) "Terisi penuh" else chargeLabel(plugged, watts(voltageMv))
        controller.post(
            IslandActivity(
                id = CHARGING_ID,
                kind = ActivityKind.CHARGING,
                title = "Mengisi daya",
                value = frac,
                valueText = label,
                glyph = "bolt",
                accent = GREEN,
                flag = !full,
                announce = announce,
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 4000L,
                expiresAtMs = now() + 4800L
            )
        )
    }

    /** The current is usually not stable in the first instant after plugging, so it is read again shortly after. */
    private fun refreshCharging() {
        if (!lastPlugged) return
        if (controller.activities.value.none { it.id == CHARGING_ID }) return
        postCharging(lastFrac, lastPlugType, lastVoltage, announce = false)
    }

    private fun watts(voltageMv: Int): Float {
        return try {
            val cur = bat.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            if (cur == Int.MIN_VALUE || cur == 0) return 0f
            var ua = abs(cur.toLong())
            if (ua < 20_000L) ua *= 1000L // a few vendors report mA instead of µA
            val v = if (voltageMv > 0) voltageMv else 4000
            (ua * v / 1_000_000_000.0).toFloat()
        } catch (e: Exception) {
            0f
        }
    }

    private fun chargeLabel(plugged: Int, w: Float): String {
        val kind = when {
            plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Nirkabel"
            w >= 33f -> "Super cepat"
            w >= 15f -> "Cepat"
            plugged == BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            else -> "Standar"
        }
        return if (w >= 1f) "$kind · ${w.roundToInt()} W" else kind
    }

    // ---------------------------------------------------------------- screen / unlock

    private var screenOnAt = 0L
    private var unlockAt = 0L
    private val bioTimeout = Runnable { controller.remove(BIO_ID) }

    private fun bioGlyph(): String = when (s.biometricMode) {
        BiometricMode.FACE -> "face"
        BiometricMode.FINGERPRINT -> "fingerprint"
        BiometricMode.AUTO -> {
            val pm = ctx.packageManager
            when {
                pm.hasSystemFeature(PackageManager.FEATURE_FACE) -> "face"
                pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) -> "fingerprint"
                else -> "face"
            }
        }
    }

    private fun postBio(unlocked: Boolean) {
        controller.post(
            IslandActivity(
                id = BIO_ID,
                kind = ActivityKind.BIOMETRIC,
                title = if (unlocked) "Terbuka" else "Memindai",
                glyph = bioGlyph(),
                flag = unlocked,
                accent = if (unlocked) GREEN else CYAN,
                expansion = IslandState.HORIZONTAL_EXPANSION,
                holdMs = if (unlocked) 1300L else 9000L,
                expiresAtMs = now() + (if (unlocked) 1500L else 9500L)
            )
        )
    }

    private fun onScreenOn() {
        screenOnAt = now()
        val locked = km.isKeyguardLocked
        IslandEngine.setKeyguardLocked(locked)
        if (locked && s.modBiometric) {
            postBio(false)
            handler.removeCallbacks(bioTimeout)
            handler.postDelayed(bioTimeout, 9500L)
        }
        evalPrivacy()
    }

    private fun onScreenOff() {
        IslandEngine.setKeyguardLocked(true)
        handler.removeCallbacks(bioTimeout)
        controller.remove(BIO_ID)
        evalPrivacy()
    }

    private fun onUserPresent() {
        unlockAt = now()
        IslandEngine.setKeyguardLocked(false)
        handler.removeCallbacks(bioTimeout)
        if (s.modBiometric) postBio(true)
        evalPrivacy()
    }

    // ---------------------------------------------------------------- bluetooth

    private val btIds = HashSet<String>()
    private val btLastSeen = HashMap<String, Long>()

    private fun btDevice(intent: Intent): BluetoothDevice? =
        IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)

    private fun onBtConnected(intent: Intent) {
        if (!s.modBluetooth || !Permissions.bluetooth(ctx)) return
        val dev = btDevice(intent) ?: return
        val major = try {
            dev.bluetoothClass?.majorDeviceClass
        } catch (e: SecurityException) {
            null
        }
        if (major != BluetoothClass.Device.Major.AUDIO_VIDEO) return
        val addr = dev.address ?: return
        val t = now()
        val last = btLastSeen[addr] ?: 0L
        btLastSeen[addr] = t
        if (t - last < 3000L && controller.activities.value.any { it.id == "bt:$addr" }) return

        val name = try {
            dev.name
        } catch (e: SecurityException) {
            null
        } ?: "Perangkat audio"
        val lvl = batteryOf(dev)
        val id = "bt:$addr"
        btIds.add(id)
        controller.post(
            IslandActivity(
                id = id,
                kind = ActivityKind.BLUETOOTH,
                title = name,
                valueText = if (lvl >= 0) "$lvl%" else "",
                levels = if (lvl >= 0) listOf(lvl) else emptyList(),
                glyph = "headphones",
                accent = CYAN,
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 4500L,
                expiresAtMs = now() + 5500L
            )
        )
    }

    private fun onBtDisconnected(intent: Intent) {
        val dev = btDevice(intent) ?: return
        val addr = dev.address ?: return
        val id = "bt:$addr"
        btIds.remove(id)
        controller.remove(id)
    }

    private fun onBtBattery(intent: Intent) {
        val dev = btDevice(intent) ?: return
        val lvl = intent.getIntExtra(BT_BATTERY_EXTRA, -1)
        if (lvl !in 0..100) return
        val a = controller.activities.value.firstOrNull { it.id == "bt:${dev.address}" } ?: return
        controller.post(a.copy(levels = listOf(lvl), valueText = "$lvl%", announce = false), force = true)
    }

    /** There is no public API for earbud battery; some builds expose a hidden getter, so try it and ignore failures. */
    private fun batteryOf(dev: BluetoothDevice): Int {
        return try {
            val m = BluetoothDevice::class.java.getMethod("getBatteryLevel")
            (m.invoke(dev) as? Int)?.takeIf { it in 0..100 } ?: -1
        } catch (t: Throwable) {
            -1
        }
    }

    // ---------------------------------------------------------------- HUDs

    private fun hud(id: String, glyph: String, value: Float, text: String, flag: Boolean = false) {
        controller.post(
            IslandActivity(
                id = id,
                kind = ActivityKind.HUD,
                title = glyph,
                glyph = glyph,
                value = value.coerceIn(0f, 1f),
                valueText = text,
                flag = flag,
                expansion = IslandState.HORIZONTAL_EXPANSION,
                holdMs = 1600L,
                expiresAtMs = now() + 2100L
            )
        )
    }

    private fun quiet() = now() - startedAt < 1500L

    private fun onVolume(intent: Intent) {
        if (!s.modVolume || quiet()) return
        val type = intent.getIntExtra(VOLUME_TYPE, -1)
        if (type != AudioManager.STREAM_MUSIC && type != AudioManager.STREAM_RING && type != AudioManager.STREAM_ALARM) return
        val v = intent.getIntExtra(VOLUME_VALUE, -1)
        if (v < 0) return
        val max = am.getStreamMaxVolume(type).coerceAtLeast(1)
        val frac = v / max.toFloat()
        hud("hud:volume", if (v == 0) "volume_off" else "volume", frac, "${(frac * 100f).roundToInt()}%")
    }

    private var lastRinger = -1

    private fun onRinger() {
        val mode = am.ringerMode
        if (lastRinger == -1) {
            lastRinger = mode
            return
        }
        if (mode == lastRinger) return
        lastRinger = mode
        if (!s.modVolume || quiet()) return
        when (mode) {
            AudioManager.RINGER_MODE_SILENT -> hud("hud:ringer", "ringer_silent", 0f, "Senyap")
            AudioManager.RINGER_MODE_VIBRATE -> hud("hud:ringer", "ringer_vibrate", 0.5f, "Getar")
            else -> hud("hud:ringer", "ringer_normal", 1f, "Dering")
        }
    }

    private var lastFilter = -1

    private fun onDnd() {
        val f = try {
            nm.currentInterruptionFilter
        } catch (e: Exception) {
            return
        }
        if (lastFilter == -1) {
            lastFilter = f
            return
        }
        if (f == lastFilter) return
        lastFilter = f
        if (!s.modVolume || quiet()) return
        val on = f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        hud("hud:dnd", "dnd", if (on) 1f else 0f, if (on) "Jangan ganggu" else "DND mati", flag = on)
    }

    private val brightnessObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            onBrightness()
        }
    }

    private fun onBrightness() {
        if (!s.modVolume || quiet() || now() - screenOnAt < 1500L) return
        try {
            val cr = ctx.contentResolver
            val f = Settings.System.getFloat(cr, "screen_brightness_float", -1f)
            val frac = if (f >= 0f) f else Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
            hud("hud:brightness", "brightness", frac, "${(frac.coerceIn(0f, 1f) * 100f).roundToInt()}%")
        } catch (e: Exception) {
            // ignore
        }
    }

    // ---------------------------------------------------------------- torch

    private var torchId: String? = null
    private var torchOn = false
    private var torchOffAt = 0L

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (enabled) {
                torchId = cameraId
                torchOn = true
                postTorch()
            } else if (cameraId == torchId || torchId == null) {
                torchOn = false
                torchOffAt = now()
                controller.remove(TORCH_ID)
            }
            evalPrivacy()
        }
    }

    private fun postTorch() {
        val id = torchId ?: return
        controller.post(
            IslandActivity(
                id = TORCH_ID,
                kind = ActivityKind.STATUS,
                title = "Senter",
                subtitle = "Menyala",
                glyph = "flashlight",
                accent = AMBER,
                announce = !quiet(),
                expansion = IslandState.HORIZONTAL_EXPANSION,
                holdMs = 2600L,
                actions = listOf(ActivityAction("Matikan", 2) {
                    try {
                        cam.setTorchMode(id, false)
                    } catch (e: Exception) {
                        // ignore
                    }
                })
            )
        )
    }

    // ---------------------------------------------------------------- VPN / hotspot

    private val vpnNets = HashSet<Network>()

    private val vpnCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val first = vpnNets.isEmpty()
            vpnNets.add(network)
            if (first && !quiet()) {
                controller.post(
                    IslandActivity(
                        id = VPN_ID,
                        kind = ActivityKind.STATUS,
                        title = "VPN aktif",
                        subtitle = "Terhubung",
                        glyph = "vpn",
                        accent = GREEN,
                        expansion = IslandState.HORIZONTAL_EXPANSION,
                        holdMs = 2600L,
                        expiresAtMs = now() + 3200L
                    )
                )
            }
        }

        override fun onLost(network: Network) {
            vpnNets.remove(network)
            if (vpnNets.isEmpty()) controller.remove(VPN_ID)
        }
    }

    private var hotspotOn = false

    private fun setHotspot(on: Boolean) {
        if (on == hotspotOn) return
        hotspotOn = on
        if (on && !quiet()) {
            controller.post(
                IslandActivity(
                    id = HOTSPOT_ID,
                    kind = ActivityKind.STATUS,
                    title = "Hotspot aktif",
                    subtitle = "Berbagi internet",
                    glyph = "hotspot",
                    accent = CYAN,
                    expansion = IslandState.HORIZONTAL_EXPANSION,
                    holdMs = 2600L,
                    expiresAtMs = now() + 3200L
                )
            )
        } else if (!on) {
            controller.remove(HOTSPOT_ID)
        }
    }

    // ---------------------------------------------------------------- privacy (mic / camera)

    private var micRaw = false
    private var camRaw = false
    private var micShown = false
    private var camShown = false
    private val camBusy = HashSet<String>()

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            micRaw = configs.orEmpty().any { isRealRecording(it) }
            evalPrivacy()
        }
    }

    /** Wake-word listeners and echo/submix taps are not "somebody is recording you". */
    private fun isRealRecording(c: AudioRecordingConfiguration): Boolean {
        val src = try {
            c.clientAudioSource
        } catch (e: Throwable) {
            return true
        }
        if (src >= 1997 || src == 8) return false
        if (Build.VERSION.SDK_INT >= 29 && c.isClientSilenced) return false
        return true
    }

    private val cameraCallback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraAvailable(cameraId: String) {
            camBusy.remove(cameraId)
            camRaw = camBusy.isNotEmpty()
            evalPrivacy()
        }

        override fun onCameraUnavailable(cameraId: String) {
            camBusy.add(cameraId)
            camRaw = camBusy.isNotEmpty()
            evalPrivacy()
        }
    }

    private val privacyApply = Runnable { applyPrivacy() }

    private fun privacySuppressed(): Boolean {
        val t = now()
        return !s.modPrivacy ||
            !pwr.isInteractive ||
            km.isKeyguardLocked ||
            t - screenOnAt < 5000L ||
            t - unlockAt < 4000L ||
            IslandEngine.foregroundPackage.value == "com.android.systemui"
    }

    private fun evalPrivacy() {
        handler.removeCallbacks(privacyApply)
        val wantAny = (micRaw || camRaw) && !privacySuppressed()
        // appear only after the signal was stable for a while, disappear a bit faster
        handler.postDelayed(privacyApply, if (wantAny) 1200L else 600L)
    }

    private fun applyPrivacy() {
        val sup = privacySuppressed()
        val torchBusy = torchOn || now() - torchOffAt < 2500L
        val mic = micRaw && !sup
        val camOn = camRaw && !sup && !torchBusy
        if (mic == micShown && camOn == camShown) return
        micShown = mic
        camShown = camOn
        if (!mic && !camOn) {
            controller.remove(PRIVACY_ID)
            return
        }
        controller.post(
            IslandActivity(
                id = PRIVACY_ID,
                kind = ActivityKind.PRIVACY,
                title = if (mic && camOn) "Mikrofon & kamera" else if (mic) "Mikrofon" else "Kamera",
                glyph = if (mic && camOn) "both" else if (mic) "mic" else "camera",
                accent = if (mic) AMBER else GREEN,
                announce = false
            )
        )
    }
}
