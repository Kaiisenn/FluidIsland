package com.fluidisland.app.core

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide singleton shared by the overlay service, the notification listener, the accessibility service
 * and the dashboard. Everything runs in one process so plain StateFlows are enough (no IPC, no allocation per event).
 */
object IslandEngine {
    lateinit var appContext: Context
        private set

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val controller: IslandController by lazy {
        IslandController(scope, { SettingsRepository.current }).also { c ->
            c.haptic = { kind ->
                if (SettingsRepository.current.haptics) Haptics.play(appContext, kind)
            }
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    // ---- live status used by diagnostics + auto-hide rules ----
    private val _foregroundPackage = MutableStateFlow("")
    val foregroundPackage: StateFlow<String> = _foregroundPackage.asStateFlow()
    fun setForegroundPackage(p: String) {
        _foregroundPackage.value = p
    }

    private val _keyguardLocked = MutableStateFlow(false)
    val keyguardLocked: StateFlow<Boolean> = _keyguardLocked.asStateFlow()
    fun setKeyguardLocked(v: Boolean) {
        _keyguardLocked.value = v
    }

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()
    fun setServiceRunning(v: Boolean) {
        _serviceRunning.value = v
    }

    private val _listenerBeat = MutableStateFlow(0L)
    val listenerBeat: StateFlow<Long> = _listenerBeat.asStateFlow()
    fun listenerBeat() {
        _listenerBeat.value = SystemClock.elapsedRealtime()
    }

    private val _accessibilityBeat = MutableStateFlow(0L)
    val accessibilityBeat: StateFlow<Long> = _accessibilityBeat.asStateFlow()
    fun accessibilityBeat() {
        _accessibilityBeat.value = SystemClock.elapsedRealtime()
    }

    private val _listenerConnected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()
    fun setListenerConnected(v: Boolean) {
        _listenerConnected.value = v
        if (v) listenerBeat()
    }

    private val _accessibilityConnected = MutableStateFlow(false)
    val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()
    fun setAccessibilityConnected(v: Boolean) {
        _accessibilityConnected.value = v
        if (v) accessibilityBeat()
    }

    /** Set by the accessibility service so the island can pull down the system shade on request. */
    @Volatile var openShade: (() -> Unit)? = null
}
