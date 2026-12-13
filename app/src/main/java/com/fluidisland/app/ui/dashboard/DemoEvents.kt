package com.fluidisland.app.ui.dashboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import androidx.core.graphics.ColorUtils
import com.fluidisland.app.core.ActivityAction
import com.fluidisland.app.core.ActivityKind
import com.fluidisland.app.core.BiometricMode
import com.fluidisland.app.core.ColorExtractor
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.IslandState
import com.fluidisland.app.core.IslandStyle
import com.fluidisland.app.core.LrcLine
import com.fluidisland.app.core.LyricsStatus
import com.fluidisland.app.core.MediaHub
import com.fluidisland.app.core.MediaTransport
import com.fluidisland.app.core.MediaUi
import com.fluidisland.app.core.ParticleEffect
import com.fluidisland.app.core.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Everything the "test trigger" buttons can fire. [label] is the full name, [chip] the short one for tight rows. */
enum class DemoKind(val label: String, val chip: String) {
    CALL("Test Call", "Call"),
    MUSIC("Test Music + Lyrics", "Musik"),
    CHARGING("Test Charging", "Charging"),
    FACE("Test Face Unlock", "Face Unlock"),
    GLASS("Test Liquid Glass", "Liquid Glass"),
    SNOW("Test Snow Effect", "Salju"),
    NOTIF("Notifikasi", "Notifikasi"),
    NAV("Navigasi", "Navigasi"),
    BUDS("Earbuds TWS", "Earbuds"),
    TIMER("Timer", "Timer"),
    VOLUME("Volume HUD", "Volume"),
    PRIVACY("Titik privasi", "Privasi"),
    LOWBAT("Baterai lemah", "Baterai"),
    MULTI("Multitasking (3 aktivitas)", "Multitask"),
    CLEAR("Bersihkan", "Bersihkan")
}

/**
 * Synthetic activities for the playground. They go to the in-app preview island and (optionally) to the real
 * overlay. Every demo activity carries `expiresAtMs`, so a test can never get stuck on the real island, and they
 * are flagged `demo = true` so "Bersihkan" only ever removes demos, never real notifications or real music.
 */
object DemoEvents {
    private const val GREEN = 0xFF34C759.toInt()
    private const val CYAN = 0xFF00E5FF.toInt()
    private const val AMBER = 0xFFFF9500.toInt()
    private const val BLUE = 0xFF4C8DFF.toInt()
    private const val PINK = 0xFFFF4D9D.toInt()

    private const val MEDIA_ID = "demo:media"
    private const val MEDIA_DURATION_MS = 184_000L
    private const val MEDIA_LIFETIME_MS = 120_000L

    private fun now(): Long = SystemClock.elapsedRealtime()

    // ------------------------------------------------------------------------------------------ entry point

    fun run(kind: DemoKind, preview: IslandController, sendToReal: Boolean, showLyrics: Boolean = true) {
        val real: IslandController? =
            if (sendToReal && IslandEngine.serviceRunning.value && SettingsRepository.current.masterEnabled) {
                IslandEngine.controller
            } else {
                null
            }

        when (kind) {
            DemoKind.CLEAR -> {
                preview.clearAll()
                endMedia(preview)
                if (real != null) {
                    clearDemos(real)
                    endMedia(real)
                }
                return
            }
            DemoKind.GLASS -> SettingsRepository.update {
                if (it.style == IslandStyle.LIQUID_GLASS) it else it.copy(style = IslandStyle.LIQUID_GLASS)
            }
            DemoKind.SNOW -> Unit
            else -> Unit
        }

        // SNOW toggles a setting once, then both islands show the confirmation card.
        val snowOn = if (kind == DemoKind.SNOW) SettingsRepository.current.particle != ParticleEffect.SNOW else false
        if (kind == DemoKind.SNOW) {
            SettingsRepository.update {
                it.copy(particle = if (snowOn) ParticleEffect.SNOW else ParticleEffect.NONE)
            }
        }

        val targets = if (real != null) listOf(preview, real) else listOf(preview)
        for (c in targets) {
            val isReal = c !== preview
            when (kind) {
                DemoKind.CALL -> callOn(c)
                DemoKind.MUSIC -> musicOn(c, isReal, announce = true, lyrics = showLyrics)
                DemoKind.CHARGING -> chargingOn(c)
                DemoKind.FACE -> faceOn(c)
                DemoKind.GLASS -> notifOn(
                    c, full = true, title = "Liquid Glass",
                    subtitle = "Pratinjau · sekarang",
                    body = "Refraksi, aberasi kromatik dan highlight tepi aktif. Sentuh dan geser island untuk melihat efeknya."
                )
                DemoKind.SNOW -> effectOn(c, snowOn)
                DemoKind.NOTIF -> notifOn(
                    c, full = false, title = "Aira",
                    subtitle = "Pesan · sekarang",
                    body = "Jangan lupa cek island barunya, kerennn banget"
                )
                DemoKind.NAV -> navOn(c)
                DemoKind.BUDS -> budsOn(c)
                DemoKind.TIMER -> timerOn(c)
                DemoKind.VOLUME -> volumeOn(c)
                DemoKind.PRIVACY -> privacyOn(c)
                DemoKind.LOWBAT -> lowBatteryOn(c)
                DemoKind.MULTI -> multiOn(c, isReal)
                DemoKind.CLEAR -> Unit
            }
        }
    }

    private fun clearDemos(c: IslandController) {
        c.activities.value.filter { it.demo }.forEach { c.remove(it.id) }
    }

    // ------------------------------------------------------------------------------------------ activities

    private fun callOn(c: IslandController) {
        val id = "demo:call"
        val icon = avatar("R", GREEN)

        fun ongoing() {
            val t = now()
            c.post(
                IslandActivity(
                    id = id,
                    kind = ActivityKind.CALL,
                    title = "Rafi Pratama",
                    subtitle = "Sedang berbicara",
                    icon = icon,
                    accent = GREEN,
                    timerBaseMs = t,
                    expansion = IslandState.COMPACT_EXPANDED,
                    holdMs = 4000L,
                    expiresAtMs = t + 60_000L,
                    demo = true,
                    actions = listOf(ActivityAction("Akhiri", 2, "call_end") { c.remove(id) })
                ),
                force = true
            )
        }

        val t = now()
        c.post(
            IslandActivity(
                id = id,
                kind = ActivityKind.CALL,
                title = "Rafi Pratama",
                subtitle = "Panggilan masuk",
                icon = icon,
                accent = GREEN,
                expansion = IslandState.HORIZONTAL_EXPANSION,
                holdMs = 20_000L,
                expiresAtMs = t + 30_000L,
                demo = true,
                actions = listOf(
                    ActivityAction("Tolak", 2, "call_end") { c.remove(id) },
                    ActivityAction("Jawab", 1, "call") { ongoing() }
                )
            ),
            force = true
        )
    }

    private fun chargingOn(c: IslandController) {
        val t = now()
        c.post(
            IslandActivity(
                id = "demo:charging",
                kind = ActivityKind.CHARGING,
                title = "Mengisi daya",
                glyph = "bolt",
                accent = GREEN,
                value = 0.62f,
                valueText = "Super cepat · 67 W",
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 5000L,
                expiresAtMs = t + 6500L,
                demo = true
            ),
            force = true
        )
    }

    private fun faceOn(c: IslandController) {
        val fingerprint = SettingsRepository.current.biometricMode == BiometricMode.FINGERPRINT
        val t = now()
        val scanning = IslandActivity(
            id = "demo:bio",
            kind = ActivityKind.BIOMETRIC,
            title = if (fingerprint) "Sidik jari" else "Face unlock",
            glyph = if (fingerprint) "fingerprint" else "face",
            accent = CYAN,
            flag = false,
            expansion = IslandState.HORIZONTAL_EXPANSION,
            holdMs = 3200L,
            expiresAtMs = t + 3800L,
            demo = true
        )
        c.post(scanning, force = true)
        IslandEngine.scope.launch {
            delay(1500)
            // user may have pressed "Bersihkan" in the meantime
            if (c.activities.value.any { it.id == scanning.id }) {
                c.post(
                    scanning.copy(flag = true, announce = false, accent = GREEN, expiresAtMs = now() + 1700L),
                    force = true
                )
            }
        }
    }

    private fun notifOn(c: IslandController, full: Boolean, title: String, subtitle: String, body: String) {
        val t = now()
        c.post(
            IslandActivity(
                id = "demo:notif",
                kind = ActivityKind.NOTIFICATION,
                title = title,
                subtitle = subtitle,
                body = body,
                icon = avatar(title.take(1).uppercase(), PINK),
                accent = PINK,
                expansion = if (full) IslandState.FULL_INTERACTIVE_EXPANSION else IslandState.HORIZONTAL_EXPANSION,
                holdMs = if (full) 9000L else 4500L,
                expiresAtMs = t + 12_000L,
                demo = true,
                actions = listOf(
                    ActivityAction("Balas", 0) { },
                    ActivityAction("Tandai", 0) { }
                )
            ),
            force = true
        )
    }

    private fun effectOn(c: IslandController, on: Boolean) {
        val t = now()
        c.post(
            IslandActivity(
                id = "demo:fx",
                kind = ActivityKind.ALERT,
                title = if (on) "Efek salju aktif" else "Efek salju dimatikan",
                subtitle = if (on) "Atur kepadatan di tab Tampilan" else "Ketuk lagi untuk menyalakan",
                glyph = "check",
                accent = CYAN,
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 6000L,
                expiresAtMs = t + 7500L,
                demo = true
            ),
            force = true
        )
    }

    private fun navOn(c: IslandController) {
        val t = now()
        c.post(
            IslandActivity(
                id = "demo:nav",
                kind = ActivityKind.NAVIGATION,
                title = "300 m",
                subtitle = "Belok kanan ke Jl. Sudirman",
                glyph = "nav",
                accent = BLUE,
                valueText = "300 m",
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 6000L,
                expiresAtMs = t + 25_000L,
                demo = true
            ),
            force = true
        )
    }

    private fun budsOn(c: IslandController) {
        val t = now()
        c.post(
            IslandActivity(
                id = "demo:buds",
                kind = ActivityKind.BLUETOOTH,
                title = "Pova Buds Pro",
                glyph = "headphones",
                accent = CYAN,
                valueText = "82%",
                levels = listOf(82, 79, 94),
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 5000L,
                expiresAtMs = t + 8000L,
                demo = true
            ),
            force = true
        )
    }

    private fun timerOn(c: IslandController, announce: Boolean = true) {
        val t = now()
        val id = "demo:timer"
        c.post(
            IslandActivity(
                id = id,
                kind = ActivityKind.TIMER,
                title = "Timer masak",
                glyph = "timer",
                accent = AMBER,
                timerBaseMs = t + 90_000L,
                timerCountDown = true,
                announce = announce,
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 4500L,
                expiresAtMs = t + 91_000L,
                demo = true,
                actions = listOf(ActivityAction("Stop", 2, "close") { c.remove(id) })
            ),
            force = true
        )
    }

    private fun volumeOn(c: IslandController) {
        IslandEngine.scope.launch {
            for (v in listOf(0.25f, 0.45f, 0.65f, 0.8f)) {
                val t = now()
                c.post(
                    IslandActivity(
                        id = "demo:volume",
                        kind = ActivityKind.HUD,
                        title = "Volume",
                        glyph = "volume",
                        accent = Color.WHITE,
                        value = v,
                        valueText = "${(v * 100).roundToInt()}%",
                        expansion = IslandState.HORIZONTAL_EXPANSION,
                        holdMs = 1800L,
                        expiresAtMs = t + 2400L,
                        demo = true
                    ),
                    force = true
                )
                delay(260)
            }
        }
    }

    private fun privacyOn(c: IslandController) {
        val t = now()
        c.post(
            IslandActivity(
                id = "demo:privacy",
                kind = ActivityKind.PRIVACY,
                title = "Mikrofon & kamera",
                glyph = "both",
                accent = GREEN,
                announce = false,
                expansion = IslandState.COMPACT_IDLE,
                expiresAtMs = t + 7000L,
                demo = true
            ),
            force = true
        )
    }

    private fun lowBatteryOn(c: IslandController) {
        val t = now()
        val id = "demo:lowbat"
        c.post(
            IslandActivity(
                id = id,
                kind = ActivityKind.ALERT,
                title = "Baterai lemah",
                subtitle = "15% tersisa",
                glyph = "battery_low",
                accent = AMBER,
                expansion = IslandState.HORIZONTAL_EXPANSION,
                holdMs = 4500L,
                expiresAtMs = t + 6000L,
                demo = true,
                actions = listOf(ActivityAction("Hemat daya", 1) { c.remove(id) })
            ),
            force = true
        )
    }

    private fun multiOn(c: IslandController, isReal: Boolean) {
        val t = now()
        musicOn(c, isReal, announce = false, lyrics = false)
        timerOn(c, announce = false)
        c.post(
            IslandActivity(
                id = "demo:nav",
                kind = ActivityKind.NAVIGATION,
                title = "300 m",
                subtitle = "Belok kanan ke Jl. Sudirman",
                glyph = "nav",
                accent = BLUE,
                valueText = "300 m",
                announce = false,
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 6000L,
                expiresAtMs = t + 90_000L,
                demo = true
            ),
            force = true
        )
    }

    // ------------------------------------------------------------------------------------------ music + lyrics

    private val savedTransport = HashMap<MediaHub, MediaTransport?>()
    private val mediaCleanup = HashMap<MediaHub, Job>()

    private val demoLyrics: List<LrcLine> = listOf(
        LrcLine(0L, "♪"),
        LrcLine(4_000L, "Lampu kota menyala pelan"),
        LrcLine(9_000L, "Layar kaca memantulkan wajahmu"),
        LrcLine(14_000L, "Aku mengalir seperti cairan"),
        LrcLine(19_000L, "Di antara pulau-pulau cahaya"),
        LrcLine(24_000L, "Tekan sebentar, dunia melebar"),
        LrcLine(29_000L, "Lepaskan, ia kembali menyempit"),
        LrcLine(34_000L, "Setiap denyut punya gelombangnya"),
        LrcLine(39_000L, "Setiap sentuhan meninggalkan riak"),
        LrcLine(44_000L, "Jangan buru-buru, biarkan pegas bekerja"),
        LrcLine(50_000L, "Pelan, lalu tiba tepat waktu"),
        LrcLine(56_000L, "Kita bergerak seperti air"),
        LrcLine(62_000L, "Dan semuanya terasa lentur"),
        LrcLine(70_000L, "♪")
    )

    private fun musicOn(c: IslandController, isReal: Boolean, announce: Boolean, lyrics: Boolean) {
        val hub = c.media
        val live = hub.state.value
        // never trample real playback on the real island
        if (isReal && live.active && !live.demo) return

        if (!live.demo) savedTransport[hub] = hub.transport
        hub.transport = DemoTransport(hub)
        val t = now()
        hub.set(
            MediaUi(
                active = true,
                pkg = "demo",
                title = "Neon Skyline",
                artist = "Fluid Island Demo",
                album = "Playground",
                art = art,
                accent = artAccent,
                playing = true,
                durationMs = MEDIA_DURATION_MS,
                positionMs = 0L,
                positionAtElapsed = t,
                output = "Speaker",
                outputKind = 0,
                lyrics = demoLyrics,
                lyricsStatus = LyricsStatus.FOUND,
                demo = true
            )
        )
        c.post(
            IslandActivity(
                id = MEDIA_ID,
                kind = ActivityKind.MEDIA,
                title = "Neon Skyline",
                subtitle = "Fluid Island Demo",
                icon = art,
                accent = artAccent,
                flag = true,
                announce = announce,
                expansion = IslandState.FULL_INTERACTIVE_EXPANSION,
                holdMs = 25_000L,
                expiresAtMs = t + MEDIA_LIFETIME_MS,
                demo = true
            ),
            force = true
        )
        if (announce && lyrics) c.setLyricsOpen(true)

        mediaCleanup.remove(hub)?.cancel()
        mediaCleanup[hub] = IslandEngine.scope.launch {
            delay(MEDIA_LIFETIME_MS + 500L)
            endMedia(c)
        }
    }

    private fun endMedia(c: IslandController) {
        val hub = c.media
        mediaCleanup.remove(hub)?.cancel()
        c.remove(MEDIA_ID)
        if (hub.state.value.demo) {
            hub.set(MediaUi())
            hub.transport = savedTransport.remove(hub)
        }
    }

    /** Fake transport so play / pause / seek / output switcher all work in the playground. */
    private class DemoTransport(private val hub: MediaHub) : MediaTransport {
        override fun play() {
            hub.update { it.copy(positionAtElapsed = SystemClock.elapsedRealtime(), playing = true) }
        }

        override fun pause() {
            val n = SystemClock.elapsedRealtime()
            hub.update { it.copy(positionMs = it.livePosition(n), positionAtElapsed = n, playing = false) }
        }

        override fun next() = restart()
        override fun previous() = restart()

        override fun seekTo(positionMs: Long) {
            hub.update { it.copy(positionMs = positionMs, positionAtElapsed = SystemClock.elapsedRealtime()) }
        }

        override fun openApp() {}

        override fun openOutputSwitcher() {
            hub.update {
                if (it.outputKind == 0) it.copy(output = "Pova Buds Pro", outputKind = 1)
                else it.copy(output = "Speaker", outputKind = 0)
            }
        }

        private fun restart() {
            hub.update { it.copy(positionMs = 0L, positionAtElapsed = SystemClock.elapsedRealtime()) }
        }
    }

    // ------------------------------------------------------------------------------------------ generated artwork

    private val avatarCache = HashMap<String, Bitmap>()

    private fun avatar(letter: String, color: Int): Bitmap = avatarCache.getOrPut(letter + "#" + color) {
        val s = 96
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, s.toFloat(), s.toFloat(),
            ColorUtils.blendARGB(color, Color.WHITE, 0.35f), color, Shader.TileMode.CLAMP
        )
        cv.drawCircle(s / 2f, s / 2f, s / 2f, p)
        p.shader = null
        p.color = Color.WHITE
        p.textSize = s * 0.5f
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        val baseline = s / 2f - (p.descent() + p.ascent()) / 2f
        cv.drawText(letter, s / 2f, baseline, p)
        bmp
    }

    private val art: Bitmap by lazy {
        val s = 256
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, s.toFloat(), s.toFloat(),
            intArrayOf(PINK, 0xFF7C4DFF.toInt(), CYAN),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        cv.drawRect(0f, 0f, s.toFloat(), s.toFloat(), p)
        p.shader = RadialGradient(s * 0.3f, s * 0.3f, s * 0.55f, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        cv.drawCircle(s * 0.3f, s * 0.3f, s * 0.55f, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f
        p.color = 0x55FFFFFF
        for (r in floatArrayOf(40f, 62f, 84f)) cv.drawCircle(s * 0.62f, s * 0.66f, r, p)
        bmp
    }

    private val artAccent: Int by lazy { ColorExtractor.accentOf(art, PINK) }
}
