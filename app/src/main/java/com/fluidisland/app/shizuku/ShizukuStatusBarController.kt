package com.fluidisland.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.fluidisland.app.BuildConfig
import com.fluidisland.app.core.Permissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

data class ShizukuInfo(
    val running: Boolean = false,
    val granted: Boolean = false,
    val connected: Boolean = false,
    val hiddenNow: Boolean = false
)

/**
 * Hides / restores the system status bar icons through a Shizuku user service so they do not collide with the
 * expanded island. Every path that can end the island (collapse, service stop, app crash, Shizuku restart,
 * next app launch after a hard kill) ends in a restore.
 */
object ShizukuStatusBarController {
    private const val PREFS = "fluid_runtime"
    private const val KEY_HIDDEN = "statusbar_hidden"
    private const val REQUEST_CODE = 4242

    private val _info = MutableStateFlow(ShizukuInfo())
    val info: StateFlow<ShizukuInfo> = _info.asStateFlow()

    private lateinit var appCtx: Context
    private var attached = false
    private var bound = false

    @Volatile private var service: IStatusBarService? = null
    @Volatile private var desired: Pair<Boolean, Boolean>? = null
    @Volatile private var forceRestore = false
    @Volatile private var applied = false

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "fluid-shizuku").apply { isDaemon = true }
    }

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(appCtx.packageName, StatusBarUserService::class.java.name))
            .daemon(false)
            .processNameSuffix("statusbar")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || !binder.pingBinder()) return
            service = IStatusBarService.Stub.asInterface(binder)
            refresh()
            executor.execute { apply() }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            bound = false
            refresh()
        }
    }

    // ------------------------------------------------------------------ setup

    fun attach(context: Context) {
        if (attached) return
        attached = true
        appCtx = context.applicationContext
        try {
            Shizuku.addBinderReceivedListenerSticky {
                refresh()
                // A previous run may have been killed while the bar was hidden: clean that up as soon as we can.
                if (wasHiddenLastRun()) restore(force = true)
                else if (desired != null) executor.execute { apply() }
            }
            Shizuku.addBinderDeadListener {
                service = null
                bound = false
                refresh()
            }
            Shizuku.addRequestPermissionResultListener { _, _ ->
                refresh()
                executor.execute { apply() }
            }
        } catch (t: Throwable) {
            // Shizuku classes unavailable: feature simply stays off
        }
        refresh()
    }

    fun requestPermission() {
        try {
            if (Shizuku.isPreV11()) return
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refresh()
                return
            }
            Shizuku.requestPermission(REQUEST_CODE)
        } catch (t: Throwable) {
            // Shizuku not running
        }
    }

    fun refresh() {
        val running = Permissions.shizukuBinder()
        _info.value = ShizukuInfo(
            running = running,
            granted = running && Permissions.shizuku(),
            connected = service != null,
            hiddenNow = applied
        )
    }

    // ------------------------------------------------------------------ public actions

    /** Called by the overlay service the moment the island leaves COMPACT_IDLE. */
    fun hide(clock: Boolean, icons: Boolean) {
        desired = Pair(clock, icons)
        executor.execute { apply() }
    }

    /** Called the moment the island collapses or goes away. */
    fun restore(force: Boolean = false) {
        desired = null
        if (force) forceRestore = true
        executor.execute { apply() }
    }

    /** Synchronous restore for onDestroy / uncaught-exception handlers. */
    fun restoreNow() {
        desired = null
        val svc = service
        try {
            svc?.restoreStatusBar()
        } catch (t: Throwable) {
            // service already gone; its own shutdown hook handles it
        }
        if (svc != null) {
            applied = false
            markHidden(false)
        }
    }

    /** Settings → "Restore Status Bar". Returns a message for the UI. */
    suspend fun emergencyRestore(): String = withContext(Dispatchers.IO) {
        desired = null
        forceRestore = true
        if (!Permissions.shizukuBinder()) {
            return@withContext "Shizuku tidak berjalan. Start Shizuku lalu coba lagi, atau jalankan:\nadb shell cmd statusbar send-disable-flag none\n(atau restart HP)."
        }
        if (!Permissions.shizuku()) {
            return@withContext "Izin Shizuku belum diberikan untuk aplikasi ini."
        }
        bind()
        var waited = 0
        while (service == null && waited < 4000) {
            delay(100)
            waited += 100
        }
        val svc = service ?: return@withContext "User service belum tersambung, coba lagi sebentar lagi."
        try {
            svc.restoreStatusBar()
            applied = false
            forceRestore = false
            markHidden(false)
            refresh()
            "Status bar dipulihkan."
        } catch (t: Throwable) {
            "Gagal memulihkan: ${t.message}"
        }
    }

    /** Settings → "Test koneksi". */
    suspend fun testConnection(): String = withContext(Dispatchers.IO) {
        if (!Permissions.shizukuBinder()) return@withContext "Shizuku belum berjalan. Buka aplikasi Shizuku lalu Start."
        if (!Permissions.shizuku()) return@withContext "Izin Shizuku belum diberikan."
        bind()
        var waited = 0
        while (service == null && waited < 4000) {
            delay(100)
            waited += 100
        }
        val svc = service ?: return@withContext "User service belum tersambung (coba lagi)."
        try {
            val id = svc.exec("id")?.trim().orEmpty()
            refresh()
            "Terhubung ✓  " + id.take(90)
        } catch (t: Throwable) {
            "Gagal: ${t.message}"
        }
    }

    // ------------------------------------------------------------------ internals (executor thread)

    private fun apply() {
        val d = desired
        val svc = service
        if (svc == null) {
            if (d != null || forceRestore) bind()
            return
        }
        try {
            if (d == null) {
                if (applied || forceRestore) {
                    svc.restoreStatusBar()
                    applied = false
                    forceRestore = false
                    markHidden(false)
                }
            } else {
                svc.hideStatusBar(d.first, d.second)
                if (!applied) markHidden(true)
                applied = true
            }
        } catch (t: Throwable) {
            service = null
            bound = false
        }
        refresh()
    }

    private fun bind() {
        if (bound) return
        if (!Permissions.shizuku()) return
        try {
            Shizuku.bindUserService(userServiceArgs, connection)
            bound = true
        } catch (t: Throwable) {
            bound = false
        }
    }

    // ------------------------------------------------------------------ "was hidden when we died" marker

    private fun markHidden(v: Boolean) {
        try {
            appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_HIDDEN, v).apply()
        } catch (t: Throwable) {
            // ignore
        }
    }

    private fun wasHiddenLastRun(): Boolean = try {
        appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HIDDEN, false)
    } catch (t: Throwable) {
        false
    }
}
