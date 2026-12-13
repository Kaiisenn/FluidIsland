package com.fluidisland.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.fluidisland.app.core.IslandEngine

/**
 * Gives the island three things the notification listener cannot: which app is in the foreground (smart auto-hide in
 * games / video), a way to pull down the system shade, and a second heartbeat for the diagnostics page.
 */
class IslandAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        IslandEngine.setAccessibilityConnected(true)
        IslandEngine.openShade = { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) }
        IslandService.start(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        IslandEngine.accessibilityBeat()
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isEmpty() || pkg == packageName) return
        // The shade, volume panel, keyboards and permission dialogs are not "the app you are in".
        if (pkg == "com.android.systemui" || pkg.contains("inputmethod") || pkg.contains("keyboard")) return
        IslandEngine.setForegroundPackage(pkg)
    }

    override fun onInterrupt() {
        // nothing to interrupt
    }

    override fun onUnbind(intent: Intent?): Boolean {
        IslandEngine.setAccessibilityConnected(false)
        IslandEngine.openShade = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        IslandEngine.setAccessibilityConnected(false)
        IslandEngine.openShade = null
        super.onDestroy()
    }
}
