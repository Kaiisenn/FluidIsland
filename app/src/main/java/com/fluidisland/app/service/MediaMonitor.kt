package com.fluidisland.app.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import com.fluidisland.app.core.ActivityKind
import com.fluidisland.app.core.Bitmaps
import com.fluidisland.app.core.ColorExtractor
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.IslandState
import com.fluidisland.app.core.Launch
import com.fluidisland.app.core.LyricsStatus
import com.fluidisland.app.core.MediaTransport
import com.fluidisland.app.core.MediaUi
import com.fluidisland.app.core.SettingsRepository
import com.fluidisland.app.core.allowsPackage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Follows the active MediaSession (Spotify, YouTube Music, ...), mirrors it into [IslandController.media]
 * and keeps one MEDIA activity in the island queue. Needs Notification Access (that is what Android
 * requires to list other apps' sessions).
 */
class MediaMonitor(
    private val ctx: Context,
    private val scope: CoroutineScope,
    private val controller: IslandController
) {
    companion object {
        const val ACTIVITY_ID = "media"
    }

    private val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val listenerComponent = ComponentName(ctx, IslandNotificationListener::class.java)
    private val lyrics = LyricsEngine()

    private var started = false
    private var controllers: List<MediaController> = emptyList()
    private val callbacks = HashMap<MediaController, MediaController.Callback>()
    private var active: MediaController? = null

    private var lingerJob: Job? = null
    private var lingerExpired = false
    private var lyricsJob: Job? = null
    private var trackKey = ""

    private var lastArtSrc: Bitmap? = null
    private var lastArtScaled: Bitmap? = null
    private var lastAccent: Int = 0xFF00E5FF.toInt()

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        onSessions(list ?: emptyList())
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = scheduleSync()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = scheduleSync()
    }

    private val syncRunnable = Runnable { sync() }

    private val transport = object : MediaTransport {
        override fun play() {
            active?.transportControls?.play()
        }

        override fun pause() {
            active?.transportControls?.pause()
        }

        override fun next() {
            active?.transportControls?.skipToNext()
        }

        override fun previous() {
            active?.transportControls?.skipToPrevious()
        }

        override fun seekTo(positionMs: Long) {
            active?.transportControls?.seekTo(positionMs)
            // optimistic update so the scrubber does not jump back while the app catches up
            controller.media.update {
                it.copy(positionMs = positionMs, positionAtElapsed = SystemClock.elapsedRealtime())
            }
        }

        override fun openApp() {
            val mc = active ?: return
            if (!Launch.fire(mc.sessionActivity)) Launch.openPackage(ctx, mc.packageName)
        }

        override fun openOutputSwitcher() {
            val intent = if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_VOLUME)
            else Intent(Settings.ACTION_SOUND_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(intent)
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    fun start() {
        if (!started) {
            started = true
            controller.media.transport = transport
            try {
                audio.registerAudioDeviceCallback(deviceCallback, handler)
            } catch (e: Exception) {
                // ignore
            }
        }
        connect()
    }

    /** Called again when Notification Access becomes available (listener connected). */
    fun connect() {
        if (!started) return
        try {
            msm.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (e: Exception) {
            // not registered yet
        }
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, handler)
            onSessions(msm.getActiveSessions(listenerComponent))
        } catch (e: SecurityException) {
            // Notification Access not granted (yet)
        } catch (e: Exception) {
            // some OEM builds throw on odd states; the next connect() retries
        }
    }

    fun stop() {
        if (!started) return
        started = false
        handler.removeCallbacks(syncRunnable)
        try {
            msm.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (e: Exception) {
            // ignore
        }
        try {
            audio.unregisterAudioDeviceCallback(deviceCallback)
        } catch (e: Exception) {
            // ignore
        }
        for ((mc, cb) in callbacks) {
            try {
                mc.unregisterCallback(cb)
            } catch (e: Exception) {
                // ignore
            }
        }
        callbacks.clear()
        controllers = emptyList()
        active = null
        lingerJob?.cancel()
        lyricsJob?.cancel()
        controller.media.transport = null
        controller.media.set(MediaUi())
        controller.remove(ACTIVITY_ID)
    }

    // ------------------------------------------------------------------ sessions

    private fun onSessions(list: List<MediaController>) {
        val keep = HashSet<MediaController>(list)
        val iter = callbacks.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (!keep.contains(e.key)) {
                try {
                    e.key.unregisterCallback(e.value)
                } catch (ex: Exception) {
                    // ignore
                }
                iter.remove()
            }
        }
        for (mc in list) {
            if (!callbacks.containsKey(mc)) {
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) = scheduleSync()
                    override fun onMetadataChanged(metadata: MediaMetadata?) = scheduleSync()
                    override fun onSessionDestroyed() = scheduleSync()
                }
                try {
                    mc.registerCallback(cb, handler)
                    callbacks[mc] = cb
                } catch (e: Exception) {
                    // ignore this session
                }
            }
        }
        controllers = list
        scheduleSync()
    }

    private fun scheduleSync() {
        handler.removeCallbacks(syncRunnable)
        handler.postDelayed(syncRunnable, 50L)
    }

    private fun choose(list: List<MediaController>): MediaController? {
        val playing = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        if (playing != null) return playing
        val cur = active
        if (cur != null) {
            val same = list.firstOrNull { it.sessionToken == cur.sessionToken }
            if (same != null) return same
        }
        return list.firstOrNull { it.metadata != null }
    }

    // ------------------------------------------------------------------ sync

    private fun sync() {
        val settings = SettingsRepository.current
        if (!settings.masterEnabled || !settings.modMedia) {
            clearMedia()
            return
        }
        val mc = choose(controllers)
        active = mc
        if (mc == null) {
            clearMedia()
            return
        }
        val pkg = mc.packageName ?: ""
        if (!settings.allowsPackage(pkg)) {
            clearMedia()
            return
        }
        val md = mc.metadata
        val ps = mc.playbackState
        val state = ps?.state ?: PlaybackState.STATE_NONE
        val playing = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
        val paused = state == PlaybackState.STATE_PAUSED
        if (!playing && !paused) {
            // stopped / none / error: nothing to show
            clearMedia()
            return
        }

        val title = (md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)).orEmpty()
        val artist = (md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)).orEmpty()
        val album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
        val duration = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        if (title.isBlank() && artist.isBlank()) {
            clearMedia()
            return
        }

        val artSrc = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (artSrc !== lastArtSrc) {
            lastArtSrc = artSrc
            lastArtScaled = Bitmaps.scaleDown(artSrc, 512)
            lastAccent = ColorExtractor.accentOf(lastArtScaled)
        }
        val art = lastArtScaled
        val appIcon = Bitmaps.appIcon(ctx, pkg)

        val now = SystemClock.elapsedRealtime()
        val pos = ps?.position?.takeIf { it >= 0 } ?: 0L
        val posAt = ps?.lastPositionUpdateTime?.takeIf { it > 0 } ?: now
        val speed = ps?.playbackSpeed?.takeIf { it > 0f } ?: 1f
        val (outName, outKind) = currentOutput()

        // playback resumed -> forget the linger timeout
        if (playing) {
            lingerExpired = false
            lingerJob?.cancel()
            lingerJob = null
        } else if (lingerJob == null && !lingerExpired) {
            val sec = settings.pauseLingerSec
            if (sec > 0) {
                lingerJob = scope.launch {
                    delay(sec * 1000L)
                    lingerExpired = true
                    lingerJob = null
                    controller.remove(ACTIVITY_ID)
                    controller.media.update { it.copy(active = false) }
                }
            }
        }
        if (lingerExpired && !playing) return

        val key = "$pkg|$title|$artist|$duration"
        val newTrack = key != trackKey
        if (newTrack) {
            trackKey = key
            startLyrics(settings, title, artist, album, duration)
        }

        val prev = controller.media.state.value
        controller.media.set(
            MediaUi(
                active = true,
                pkg = pkg,
                title = title,
                artist = artist,
                album = album,
                art = art,
                accent = lastAccent,
                playing = playing,
                durationMs = duration,
                positionMs = pos,
                positionAtElapsed = posAt,
                speed = speed,
                output = outName,
                outputKind = outKind,
                lyrics = if (newTrack) emptyList() else prev.lyrics,
                lyricsStatus = if (newTrack) (if (settings.modLyrics) LyricsStatus.LOADING else LyricsStatus.IDLE) else prev.lyricsStatus
            )
        )

        controller.post(
            IslandActivity(
                id = ACTIVITY_ID,
                kind = ActivityKind.MEDIA,
                title = title.ifBlank { Bitmaps.appLabel(ctx, pkg) },
                subtitle = artist,
                icon = art ?: appIcon,
                accent = lastAccent,
                packageName = pkg,
                flag = playing,
                announce = settings.mediaPeek,
                expansion = IslandState.HORIZONTAL_EXPANSION,
                holdMs = 3500L,
                contentIntent = mc.sessionActivity
            )
        )
    }

    private fun clearMedia() {
        lingerJob?.cancel()
        lingerJob = null
        lingerExpired = false
        trackKey = ""
        lyricsJob?.cancel()
        if (controller.media.state.value.active) controller.media.set(MediaUi())
        controller.remove(ACTIVITY_ID)
    }

    // ------------------------------------------------------------------ lyrics

    private fun startLyrics(s: IslandSettings, title: String, artist: String, album: String, durationMs: Long) {
        lyricsJob?.cancel()
        if (!s.modLyrics || title.isBlank()) return
        val forKey = trackKey
        lyricsJob = scope.launch {
            val lines = lyrics.fetch(title, artist, album, durationMs)
            if (trackKey != forKey) return@launch
            controller.media.update {
                it.copy(
                    lyrics = lines,
                    lyricsStatus = if (lines.isEmpty()) LyricsStatus.NOT_FOUND else LyricsStatus.FOUND
                )
            }
        }
    }

    // ------------------------------------------------------------------ output device

    private fun currentOutput(): Pair<String, Int> {
        return try {
            val devs = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val bt = devs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
            if (bt != null) {
                val name = bt.productName?.toString().orEmpty().ifBlank { "Bluetooth" }
                return Pair(name, 1)
            }
            val wired = devs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            if (wired != null) Pair("Headphone", 2) else Pair("Speaker", 0)
        } catch (e: Exception) {
            Pair("Speaker", 0)
        }
    }
}
