package com.fluidisland.app.core

import android.app.PendingIntent
import android.graphics.Bitmap

/** The five morphing states of the island (see design system sheet). */
enum class IslandState {
    COMPACT_IDLE,
    HORIZONTAL_EXPANSION,
    COMPACT_EXPANDED,
    FULL_INTERACTIVE_EXPANSION,
    ACTION_DISMISSAL
}

enum class ActivityKind(val priority: Int, val label: String, val dismissible: Boolean) {
    CALL(100, "Panggilan", false),
    BLUETOOTH(92, "Bluetooth", true),
    BIOMETRIC(90, "Buka kunci", true),
    ALERT(88, "Peringatan", true),
    CHARGING(86, "Pengisian", true),
    HUD(84, "HUD", true),
    NAVIGATION(70, "Navigasi", false),
    TIMER(66, "Timer", false),
    LIVE(62, "Live Activity", true),
    NOTIFICATION(58, "Notifikasi", true),
    MEDIA(50, "Musik", false),
    STATUS(46, "Status", false),
    PRIVACY(45, "Privasi", false),
    CLIPBOARD(40, "Clipboard", true),
    NETWORK(20, "Kecepatan jaringan", false)
}

enum class HapticKind { TICK, SOFT, HEAVY }

class ActivityAction(
    val label: String,
    /** 0 = neutral, 1 = positive (green), 2 = negative (red) */
    val tone: Int = 0,
    val glyph: String = "",
    val run: () -> Unit
)

data class IslandActivity(
    val id: String,
    val kind: ActivityKind,
    val title: String,
    val subtitle: String = "",
    val body: String = "",
    val icon: Bitmap? = null,
    val accent: Int = 0xFF00E5FF.toInt(),
    val packageName: String? = null,
    /** 0..1, or -1 when there is no progress */
    val progress: Float = -1f,
    /** generic numeric value, e.g. battery level 0..1 or volume 0..1 */
    val value: Float = 0f,
    val valueText: String = "",
    val glyph: String = "",
    val flag: Boolean = false,
    val levels: List<Int> = emptyList(),
    // timer support: elapsedRealtime based
    val timerBaseMs: Long = 0L,
    val timerCountDown: Boolean = false,
    val timerPaused: Boolean = false,
    val timerFrozenMs: Long = 0L,
    // life cycle
    val expiresAtMs: Long = 0L,
    val announce: Boolean = true,
    val expansion: IslandState = IslandState.HORIZONTAL_EXPANSION,
    val holdMs: Long = 4000L,
    val actions: List<ActivityAction> = emptyList(),
    val contentIntent: PendingIntent? = null,
    val notificationKey: String? = null,
    val demo: Boolean = false
)

enum class LyricsStatus { IDLE, LOADING, FOUND, NOT_FOUND }

data class LrcLine(val timeMs: Long, val text: String)

interface MediaTransport {
    fun play()
    fun pause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun openApp()
    fun openOutputSwitcher()
}

data class MediaUi(
    val active: Boolean = false,
    val pkg: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val art: Bitmap? = null,
    val accent: Int = 0xFF00E5FF.toInt(),
    val playing: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val positionAtElapsed: Long = 0L,
    val speed: Float = 1f,
    val output: String = "Speaker",
    val outputKind: Int = 0, // 0 speaker, 1 bluetooth, 2 wired
    val lyrics: List<LrcLine> = emptyList(),
    val lyricsStatus: LyricsStatus = LyricsStatus.IDLE,
    val demo: Boolean = false
) {
    fun livePosition(nowElapsed: Long): Long {
        val p = if (playing) positionMs + ((nowElapsed - positionAtElapsed) * speed).toLong() else positionMs
        return if (durationMs > 0) p.coerceIn(0L, durationMs) else p.coerceAtLeast(0L)
    }
}
