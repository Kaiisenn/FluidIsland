package com.fluidisland.app.service

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.TrafficStats
import android.os.PowerManager
import android.os.SystemClock
import com.fluidisland.app.core.ActivityAction
import com.fluidisland.app.core.ActivityKind
import com.fluidisland.app.core.HapticKind
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.IslandState
import com.fluidisland.app.core.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Bonus modules beyond the OS events: quick clipboard pill and live network speed. */
class ExtraMonitors(
    private val ctx: Context,
    private val scope: CoroutineScope,
    private val controller: IslandController
) {
    companion object {
        const val CLIP_ID = "clip"
        const val NET_ID = "net"
    }

    private val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    private val power = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager

    private var started = false
    private var netWatcher: Job? = null
    private var netLoop: Job? = null

    private var lastClip = ""
    private var lastClipAt = 0L
    private var selfCopyUntil = 0L

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClip() }

    fun start() {
        if (started) return
        started = true
        try {
            clipboard.addPrimaryClipChangedListener(clipListener)
        } catch (e: Exception) {
            // ignore
        }
        netWatcher = scope.launch {
            SettingsRepository.flow.map { it.modNetSpeed && it.masterEnabled }.distinctUntilChanged().collect { on ->
                netLoop?.cancel()
                netLoop = null
                if (on) netLoop = launch { runNetLoop() } else controller.remove(NET_ID)
            }
        }
    }

    fun stop() {
        if (!started) return
        started = false
        try {
            clipboard.removePrimaryClipChangedListener(clipListener)
        } catch (e: Exception) {
            // ignore
        }
        netWatcher?.cancel()
        netLoop?.cancel()
        controller.remove(NET_ID)
        controller.remove(CLIP_ID)
    }

    // ------------------------------------------------------------------ clipboard

    private fun onClip() {
        val s = SettingsRepository.current
        if (!s.modClipboard || !s.masterEnabled) return
        val now = SystemClock.elapsedRealtime()
        if (now < selfCopyUntil) return

        // Android 10+ only hands the clip to the focused app, so this is best effort and can be null.
        val text: String? = try {
            val clip = clipboard.primaryClip
            if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(ctx)?.toString() else null
        } catch (e: Exception) {
            null
        }
        if (text != null && text == lastClip && now - lastClipAt < 2000L) return
        lastClip = text.orEmpty()
        lastClipAt = now

        if (text.isNullOrBlank()) {
            controller.post(
                IslandActivity(
                    id = CLIP_ID,
                    kind = ActivityKind.CLIPBOARD,
                    title = "Disalin ke clipboard",
                    expansion = IslandState.HORIZONTAL_EXPANSION,
                    holdMs = 2500L,
                    expiresAtMs = now + 3000L
                )
            )
            return
        }

        val trimmed = text.trim()
        val isUrl = trimmed.startsWith("http://") || trimmed.startsWith("https://")
        val actions = ArrayList<ActivityAction>()
        if (isUrl) {
            actions.add(ActivityAction("Buka", 1) {
                try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    // ignore
                }
            })
        }
        actions.add(ActivityAction("Bagikan", 0) {
            try {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, trimmed)
                ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                // ignore
            }
        })
        actions.add(ActivityAction("Salin", 0) {
            selfCopyUntil = SystemClock.elapsedRealtime() + 1500L
            try {
                clipboard.setPrimaryClip(ClipData.newPlainText("fluid", trimmed))
            } catch (e: Exception) {
                // ignore
            }
        })
        controller.post(
            IslandActivity(
                id = CLIP_ID,
                kind = ActivityKind.CLIPBOARD,
                title = trimmed.take(60),
                body = trimmed.take(200),
                expansion = IslandState.HORIZONTAL_EXPANSION,
                holdMs = 4500L,
                expiresAtMs = now + 5200L,
                actions = actions
            )
        )
    }

    // ------------------------------------------------------------------ network speed

    private suspend fun runNetLoop() {
        var lastRx = TrafficStats.getTotalRxBytes()
        var lastTx = TrafficStats.getTotalTxBytes()
        var lastT = SystemClock.elapsedRealtime()
        while (true) {
            delay(1000L)
            val t = SystemClock.elapsedRealtime()
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            if (!power.isInteractive || rx == TrafficStats.UNSUPPORTED.toLong()) {
                controller.remove(NET_ID)
                lastRx = rx
                lastTx = tx
                lastT = t
                continue
            }
            val dt = ((t - lastT).coerceAtLeast(1L)) / 1000f
            val down = ((rx - lastRx).coerceAtLeast(0L)) / dt
            val up = ((tx - lastTx).coerceAtLeast(0L)) / dt
            lastRx = rx
            lastTx = tx
            lastT = t
            controller.post(
                IslandActivity(
                    id = NET_ID,
                    kind = ActivityKind.NETWORK,
                    title = fmtSpeed(down),
                    subtitle = fmtSpeed(up),
                    announce = false
                )
            )
        }
    }

    private fun fmtSpeed(bps: Float): String = when {
        bps >= 1024f * 1024f -> "%.1f MB/s".format(bps / (1024f * 1024f))
        else -> "${(bps / 1024f).roundToInt()} KB/s"
    }
}

/** Focus timer: 25 min focus → 5 min break, shown as a normal TIMER live activity with pause / stop buttons. */
object PomodoroEngine {
    private const val ID = "pomodoro"

    enum class Phase(val label: String, val minutes: Int, val accent: Int) {
        FOCUS("Fokus", 25, 0xFF00E5FF.toInt()),
        BREAK("Istirahat", 5, 0xFF34C759.toInt())
    }

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private var job: Job? = null
    private var phase = Phase.FOCUS
    private var endAt = 0L
    private var paused = false
    private var remaining = 0L

    private fun now() = SystemClock.elapsedRealtime()

    fun start(p: Phase = Phase.FOCUS, announce: Boolean = true) {
        phase = p
        paused = false
        endAt = now() + p.minutes * 60_000L
        _running.value = true
        post(announce)
        arm(endAt - now())
    }

    fun toggle() {
        if (!_running.value) return
        if (paused) resume() else pause()
    }

    fun pause() {
        if (!_running.value || paused) return
        remaining = (endAt - now()).coerceAtLeast(0L)
        paused = true
        job?.cancel()
        post(false)
    }

    fun resume() {
        if (!_running.value || !paused) return
        paused = false
        endAt = now() + remaining
        arm(remaining)
        post(false)
    }

    fun stop() {
        job?.cancel()
        job = null
        paused = false
        _running.value = false
        IslandEngine.controller.remove(ID)
    }

    private fun arm(ms: Long) {
        job?.cancel()
        job = IslandEngine.scope.launch {
            delay(ms)
            finish()
        }
    }

    private fun finish() {
        val done = phase
        val c = IslandEngine.controller
        c.remove(ID)
        c.haptic(HapticKind.HEAVY)
        c.post(
            IslandActivity(
                id = "pomodoro_done",
                kind = ActivityKind.ALERT,
                title = if (done == Phase.FOCUS) "Sesi fokus selesai" else "Istirahat selesai",
                subtitle = if (done == Phase.FOCUS) "Istirahat 5 menit dimulai" else "Siap lanjut fokus?",
                glyph = "timer",
                accent = if (done == Phase.FOCUS) 0xFF34C759.toInt() else 0xFF00E5FF.toInt(),
                expansion = IslandState.HORIZONTAL_EXPANSION,
                holdMs = 4000L,
                expiresAtMs = now() + 4600L
            ),
            force = true
        )
        if (done == Phase.FOCUS) start(Phase.BREAK, announce = false) else stop()
    }

    private fun post(announce: Boolean) {
        IslandEngine.controller.post(
            IslandActivity(
                id = ID,
                kind = ActivityKind.TIMER,
                title = "Pomodoro · ${phase.label}",
                glyph = "timer",
                accent = phase.accent,
                timerBaseMs = endAt,
                timerCountDown = true,
                timerPaused = paused,
                timerFrozenMs = if (paused) remaining else 0L,
                announce = announce,
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 3000L,
                actions = listOf(
                    ActivityAction(if (paused) "Lanjut" else "Jeda", 0, if (paused) "play" else "pause") { toggle() },
                    ActivityAction("Stop", 2, "close") { stop() }
                )
            ),
            force = true
        )
    }
}
