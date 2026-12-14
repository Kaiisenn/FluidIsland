package com.fluidisland.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.fluidisland.app.MainActivity
import com.fluidisland.app.R
import com.fluidisland.app.core.ActivityKind
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.IslandGeometry
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.IslandState
import com.fluidisland.app.core.IslandStyle
import com.fluidisland.app.core.Launch
import com.fluidisland.app.core.SettingsRepository
import com.fluidisland.app.core.perfProfile
import com.fluidisland.app.shizuku.ShizukuStatusBarController
import com.fluidisland.app.ui.island.IslandRoot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Hosts the island: a foreground LifecycleService that owns the WindowManager overlay with a ComposeView in it
 * (it is also the SavedStateRegistryOwner / ViewModelStoreOwner that Compose needs outside of an Activity),
 * keeps the window exactly as big as the island needs, and runs the media / system / extra monitors.
 */
class IslandService : LifecycleService(), SavedStateRegistryOwner, ViewModelStoreOwner {

    companion object {
        @Volatile var instance: IslandService? = null
            private set

        private const val NOTIF_ID = 1701
        private const val CHANNEL = "fluid_island_fgs"
        private const val SHRINK_DELAY_MS = 650L
        private const val PEEK_MS = 6000L

        private val FULLSCREEN_VIDEO = setOf(
            "com.google.android.youtube", "com.netflix.mediaclient", "org.videolan.vlc", "com.mxtech.videoplayer.ad",
            "com.mxtech.videoplayer.pro", "tv.twitch.android.app", "com.amazon.avod.thirdpartyclient",
            "com.disney.disneyplus", "com.google.android.apps.photos", "app.revanced.android.youtube"
        )

        fun start(ctx: Context) {
            if (!SettingsRepository.current.masterEnabled) return
            // the island is hosted by the accessibility service (preferred) or, as a fallback, an app overlay
            if (!IslandEngine.accessibilityConnected.value && !Settings.canDrawOverlays(ctx)) return
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, IslandService::class.java))
            } catch (e: Exception) {
                // background start refused; the next listener/accessibility connect or app launch retries
            }
        }

        fun stop(ctx: Context) {
            try {
                ctx.stopService(Intent(ctx, IslandService::class.java))
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    // ---- owners required by Compose outside an Activity ----
    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()

    // ---- window ----
    private lateinit var wm: WindowManager          // app-overlay fallback
    private var hostWm: WindowManager? = null       // the window manager the island is currently attached to
    private var hostIsA11y = false
    private var attachEpoch = 0
    private val kick = MutableStateFlow(0)
    private lateinit var dm: DisplayManager
    private var composeView: ComposeView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var lastAnchor = 0
    private var lastAnchorY = 0

    private val controller get() = IslandEngine.controller

    private var media: MediaMonitor? = null
    private var events: SystemEventsMonitor? = null
    private var extras: ExtraMonitors? = null
    private var monitorsOn = false

    private data class Env(
        val width: Int,
        val height: Int,
        val density: Float,
        val landscape: Boolean,
        val atEnd: Boolean,
        val cx: Int,
        val cy: Int
    ) {
        val screenWdp: Float get() = width / density
    }

    private data class Spec(
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
        val anchor: Int,
        val anchorY: Int,
        val touchable: Boolean,
        val blurPx: Int
    )

    private val env = MutableStateFlow(Env(1080, 2400, 3f, false, false, 540, 60))
    private val autoHidden = MutableStateFlow(false)
    private val peekUntil = MutableStateFlow(0L)
    private val peekEpoch = MutableStateFlow(0)

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refreshEnv()
        override fun onDisplayRemoved(displayId: Int) = refreshEnv()
        override fun onDisplayChanged(displayId: Int) = refreshEnv()
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate() {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        super.onCreate()
        instance = this
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        dm = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager

        startInForeground()
        IslandEngine.setServiceRunning(true)
        refreshEnv()
        attachOverlay()
        try {
            dm.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            // ignore
        }
        observe()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        startInForeground()
        return START_STICKY
    }

    override fun onDestroy() {
        stopMonitors()
        ShizukuStatusBarController.restoreNow()
        detachOverlay()
        try {
            dm.unregisterDisplayListener(displayListener)
        } catch (e: Exception) {
            // ignore
        }
        IslandEngine.setServiceRunning(false)
        instance = null
        viewModelStore.clear()
        super.onDestroy()
    }

    /** Called by the notification listener once it is bound: media sessions only become readable at that point. */
    fun onListenerConnected() {
        media?.connect()
    }

    // ------------------------------------------------------------------ foreground notification

    private fun startInForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) == null) {
            val ch = NotificationChannel(CHANNEL, getString(R.string.fgs_channel_name), NotificationManager.IMPORTANCE_MIN)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_island)
            .setContentTitle(getString(R.string.fgs_title))
            .setContentText(getString(R.string.fgs_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(open)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Exception) {
            // refused (background start limits); the overlay still works while the process is alive
        }
    }

    // ------------------------------------------------------------------ overlay window

    /**
     * Attaches the ComposeView. Preferred host: the accessibility service (TYPE_ACCESSIBILITY_OVERLAY: above the
     * status bar and lock screen, and it really receives touches up there). Fallback: a plain app overlay when
     * only "display over other apps" is granted. With neither, nothing is shown until one of them appears.
     */
    private fun attachOverlay() {
        detachOverlay()
        val a11y = IslandAccessibilityService.instance
        val useA11y = a11y != null
        if (!useA11y && !Settings.canDrawOverlays(this)) return
        val manager: WindowManager = if (useA11y) a11y!!.overlayWindowManager else wm

        val v = ComposeView(this)
        v.setViewTreeLifecycleOwner(this)
        v.setViewTreeViewModelStoreOwner(this)
        v.setViewTreeSavedStateRegistryOwner(this)
        v.setContent { OverlayContent() }

        val params = WindowManager.LayoutParams(
            1, 1,
            if (useA11y) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = 0
        params.y = 0
        params.title = "FluidIsland"
        if (Build.VERSION.SDK_INT >= 30) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        try {
            manager.addView(v, params)
        } catch (e: Exception) {
            return
        }
        lp = params
        composeView = v
        hostWm = manager
        hostIsA11y = useA11y
        attachEpoch++
        kick.value = kick.value + 1
    }

    private fun detachOverlay() {
        val v = composeView
        if (v != null) {
            try {
                hostWm?.removeView(v)
            } catch (e: Exception) {
                // window already gone (accessibility service died, or shutting down)
            }
        }
        composeView = null
        lp = null
        hostWm = null
    }

    /** Accessibility service connected / disconnected: move the island to the best available window host. */
    fun onHostChanged() {
        val wantA11y = IslandAccessibilityService.instance != null
        if (composeView == null || hostIsA11y != wantA11y) attachOverlay()
    }

    @Composable
    private fun OverlayContent() {
        val settings by SettingsRepository.flow.collectAsState()
        val e by env.collectAsState()
        val hidden by autoHidden.collectAsState()
        val perf = remember(settings) { settings.perfProfile(applicationContext) }
        IslandRoot(
            controller = controller,
            settings = settings,
            perf = perf,
            screenWidthDp = e.screenWdp,
            landscape = e.landscape,
            landscapeAtEnd = e.atEnd,
            autoHidden = hidden,
            onOpen = { a -> openActivity(a) },
            onShade = { openShade() },
            onEdgePeek = { peek() }
        )
    }

    // ------------------------------------------------------------------ environment (rotation, cut-out)

    private fun refreshEnv() {
        try {
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return
            val m = DisplayMetrics()
            @Suppress("DEPRECATION")
            display.getRealMetrics(m)
            val w = m.widthPixels
            val h = m.heightPixels
            val land = w > h
            var rect: Rect? = null
            if (Build.VERSION.SDK_INT >= 29) {
                val rects = display.cutout?.boundingRects.orEmpty()
                rect = if (!land) {
                    rects.filter { it.top < h / 5 }.minByOrNull { abs(it.centerX() - w / 2) }
                } else {
                    rects.filter { it.left < w / 5 || it.right > w - w / 5 }.minByOrNull { min(it.left, w - it.right) }
                }
            }
            val d = m.density
            val atEnd = land && rect != null && rect.centerX() > w / 2
            val cx = if (!land) (rect?.centerX() ?: (w / 2)) else (rect?.centerX() ?: 0)
            val cy = if (!land) {
                min(rect?.centerY() ?: (20f * d).roundToInt(), (26f * d).roundToInt())
            } else {
                rect?.centerY() ?: (h / 2)
            }
            env.value = Env(w, h, d, land, atEnd, cx, cy)
        } catch (e: Exception) {
            // keep the previous environment
        }
    }

    // ------------------------------------------------------------------ reactive wiring

    private fun observe() {
        // master switch → monitors on/off
        lifecycleScope.launch {
            SettingsRepository.flow.map { it.masterEnabled }.distinctUntilChanged().collect { on ->
                if (on) startMonitors() else {
                    stopMonitors()
                    controller.clearAll()
                    ShizukuStatusBarController.restore()
                }
            }
        }

        // auto-hide in fullscreen video / games (+ landscape module switch)
        lifecycleScope.launch {
            combine(
                IslandEngine.foregroundPackage,
                env,
                SettingsRepository.flow,
                peekUntil,
                peekEpoch
            ) { pkg, e, s, until, _ ->
                shouldAutoHide(pkg, e, s) && SystemClock.elapsedRealtime() >= until
            }.distinctUntilChanged().collect { autoHidden.value = it }
        }

        // window size / position (grow instantly, shrink after the morph finished)
        lifecycleScope.launch {
            val triggers: List<Flow<Unit>> = listOf(
                controller.state.map { },
                controller.current.map { },
                controller.activities.map { },
                controller.lyricsOpen.map { },
                SettingsRepository.flow.map { },
                env.map { },
                autoHidden.map { },
                kick.map { }
            )
            // Only a REAL geometry change may restart the window update: frequent unrelated emissions (network
            // speed, media position) used to cancel the pending shrink again and again, leaving a big transparent
            // window that swallowed touches and left the island looking stuck.
            triggers.merge()
                .map { computeSpec() to attachEpoch }
                .distinctUntilChanged()
                .collectLatest { (spec, _) -> applySpec(spec) }
        }

        // Shizuku: status bar icons step aside while the island is wider than the cut-out
        lifecycleScope.launch {
            combine(controller.state, SettingsRepository.flow, env) { st, s, e ->
                val expanded = st != IslandState.COMPACT_IDLE && st != IslandState.ACTION_DISMISSAL
                if (s.masterEnabled && s.shizukuStatusBar && expanded && !e.landscape && (s.statusHideClock || s.statusHideIcons)) {
                    Pair(s.statusHideClock, s.statusHideIcons)
                } else {
                    null
                }
            }.distinctUntilChanged().collect { spec ->
                if (spec != null) ShizukuStatusBarController.hide(spec.first, spec.second)
                else ShizukuStatusBarController.restore()
            }
        }
    }

    private fun startMonitors() {
        if (monitorsOn) return
        monitorsOn = true
        val m = media ?: MediaMonitor(applicationContext, IslandEngine.scope, controller).also { media = it }
        val ev = events ?: SystemEventsMonitor(applicationContext, controller).also { events = it }
        val ex = extras ?: ExtraMonitors(applicationContext, IslandEngine.scope, controller).also { extras = it }
        m.start()
        ev.start()
        ex.start()
    }

    private fun stopMonitors() {
        if (!monitorsOn) return
        monitorsOn = false
        media?.stop()
        events?.stop()
        extras?.stop()
    }

    private fun shouldAutoHide(pkg: String, e: Env, s: IslandSettings): Boolean {
        if (!s.masterEnabled) return false
        if (e.landscape && !s.modLandscape) return true
        if (!s.autoHideFullscreen || pkg.isEmpty()) return false
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            @Suppress("DEPRECATION")
            val isGame = info.category == ApplicationInfo.CATEGORY_GAME || (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            val isVideo = info.category == ApplicationInfo.CATEGORY_VIDEO || pkg in FULLSCREEN_VIDEO
            isGame || (isVideo && e.landscape)
        } catch (ex: Exception) {
            false
        }
    }

    private fun peek() {
        peekUntil.value = SystemClock.elapsedRealtime() + PEEK_MS
        lifecycleScope.launch {
            delay(PEEK_MS + 100L)
            peekEpoch.value = peekEpoch.value + 1
        }
    }

    // ------------------------------------------------------------------ window spec

    private fun computeSpec(): Spec {
        val s = SettingsRepository.current
        val e = env.value
        val cur = controller.current.value
        val st = controller.state.value
        val d = e.density
        val visible = s.masterEnabled && (cur != null || s.showWhenIdle)
        if (!visible || (autoHidden.value && cur == null)) {
            return Spec(0, 0, 1, 1, lastAnchor, lastAnchorY, false, 0)
        }

        if (autoHidden.value) {
            // only the small edge handle stays
            val w = (60f * d).roundToInt()
            val h = (20f * d).roundToInt()
            return place(e, s, w, h, true, 0)
        }

        val lyrics = controller.lyricsOpen.value
        val hasSecondary = st == IslandState.COMPACT_IDLE && s.splitMode && !e.landscape && controller.activities.value.size >= 2
        val (wDp, hDp) = IslandGeometry.windowSize(st, cur, s, e.screenWdp, e.landscape, lyrics, hasSecondary)
        val w = (wDp * d).roundToInt().coerceAtMost(e.width).coerceAtLeast(1)
        val h = (hDp * d).roundToInt().coerceAtLeast(1)

        var blur = 0
        if (Build.VERSION.SDK_INT >= 31 && s.realBlur && st != IslandState.COMPACT_IDLE &&
            (s.style == IslandStyle.LIQUID_GLASS || s.style == IslandStyle.FROSTED) &&
            hostWm?.isCrossWindowBlurEnabled == true
        ) {
            blur = (s.blurRadiusDp * d).roundToInt()
        }
        return place(e, s, w, h, true, blur)
    }

    private fun place(e: Env, s: IslandSettings, w: Int, h: Int, touchable: Boolean, blur: Int): Spec {
        val d = e.density
        return if (!e.landscape) {
            val cx = e.cx + (s.offsetXDp * d).roundToInt()
            val x = (cx - w / 2).coerceIn(0, max(0, e.width - w))
            val pillTop = e.cy - (s.compactHeightDp * d / 2f).roundToInt() + (s.offsetYDp * d).roundToInt()
            val y = pillTop.coerceAtLeast(0)
            Spec(x, y, w, h, cx, y, touchable, blur)
        } else {
            val x = if (e.atEnd) max(0, e.width - w) else 0
            val cy = e.cy + (s.offsetXDp * d).roundToInt()
            val y = (cy - h / 2).coerceIn(0, max(0, e.height - h))
            Spec(x, y, w, h, if (e.atEnd) e.width else 0, cy, touchable, blur)
        }
    }

    private suspend fun applySpec(spec: Spec) {
        val v = composeView ?: return
        val p = lp ?: return
        val grows = spec.w > p.width || spec.h > p.height
        val sameAnchor = spec.anchor == lastAnchor && abs(spec.anchorY - lastAnchorY) <= 1
        if (!grows && sameAnchor && (spec.w != p.width || spec.h != p.height)) {
            // let the spring finish inside the old, bigger window before cutting it down
            delay(SHRINK_DELAY_MS)
        }
        val touch = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        var flags = p.flags
        flags = if (spec.touchable) flags and touch.inv() else flags or touch
        if (Build.VERSION.SDK_INT >= 31) {
            if (spec.blurPx > 0) {
                flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                p.blurBehindRadius = spec.blurPx
            } else {
                flags = flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
                p.blurBehindRadius = 0
            }
        }
        val unchanged = p.x == spec.x && p.y == spec.y && p.width == spec.w && p.height == spec.h && p.flags == flags
        p.x = spec.x
        p.y = spec.y
        p.width = spec.w
        p.height = spec.h
        p.flags = flags
        lastAnchor = spec.anchor
        lastAnchorY = spec.anchorY
        if (unchanged) return
        try {
            hostWm?.updateViewLayout(v, p)
        } catch (e: Exception) {
            // view detached while shutting down
        }
    }

    // ------------------------------------------------------------------ callbacks from the island UI

    private fun openActivity(a: IslandActivity) {
        if (a.kind == ActivityKind.MEDIA) {
            val t = controller.media.transport
            if (t != null) t.openApp() else Launch.openActivity(this, a)
        } else {
            Launch.openActivity(this, a)
        }
        if (a.kind == ActivityKind.NOTIFICATION) controller.remove(a.id)
        controller.collapse()
    }

    private fun openShade() {
        val f = IslandEngine.openShade
        if (f != null) {
            f()
            return
        }
        try {
            val sb = getSystemService("statusbar")
            sb?.javaClass?.getMethod("expandNotificationsPanel")?.invoke(sb)
        } catch (t: Throwable) {
            // needs the accessibility service on newer Android versions
        }
    }
}
