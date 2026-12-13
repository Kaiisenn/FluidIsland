package com.fluidisland.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val a = intent.action
        if (a != Intent.ACTION_BOOT_COMPLETED && a != Intent.ACTION_MY_PACKAGE_REPLACED) return
        try {
            IslandService.start(context)
        } catch (e: Exception) {
            // starting a foreground service can be refused by the OEM; the listener / accessibility connect will retry
        }
    }
}
