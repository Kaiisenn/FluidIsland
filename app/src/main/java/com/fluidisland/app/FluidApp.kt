package com.fluidisland.app

import android.app.Application
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.SettingsRepository
import com.fluidisland.app.shizuku.ShizukuStatusBarController

class FluidApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(this)
        IslandEngine.init(this)
        ShizukuStatusBarController.attach(this)

        // Fail-safe #3: if anything in this process crashes, the status bar is handed back before we die.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                ShizukuStatusBarController.restoreNow()
            } catch (t: Throwable) {
                // nothing more we can do
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
