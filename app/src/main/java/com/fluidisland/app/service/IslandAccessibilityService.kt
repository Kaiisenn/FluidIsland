package com.fluidisland.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.fluidisland.app.core.IslandEngine

/**
 * The island's window host. Accessibility overlay windows (TYPE_ACCESSIBILITY_OVERLAY) sit ABOVE the status bar and
 * the lock screen and, unlike a normal app overlay, they actually receive touches in the status-bar area, which is
 * where the island lives. It also reports the foreground app (smart auto-hide in games / video) and can pull down
 * the system shade.
 */
class IslandAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: IslandAccessibilityService? = null
            private set
    }

    /** Window manager that is allowed to add TYPE_ACCESSIBILITY_OVERLAY windows. */
    val overlayWindowManager: WindowManager
        get() = getSystemService(Context.WINDOW_SERVICE) as WindowManager

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        IslandEngine.setAccessibilityConnected(true)
        IslandEngine.openShade = { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) }
        IslandService.start(this)
        IslandService.instance?.onHostChanged()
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
        release()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun release() {
        if (instance === this) instance = null
        IslandEngine.setAccessibilityConnected(false)
        IslandEngine.openShade = null
        // the overlay window dies with this service; let the host re-attach elsewhere (or wait)
        IslandService.instance?.onHostChanged()
    }
}
