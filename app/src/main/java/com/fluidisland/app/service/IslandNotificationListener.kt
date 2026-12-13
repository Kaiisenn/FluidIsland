package com.fluidisland.app.service

import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.SettingsRepository

/**
 * Reads every posted / removed notification and feeds the island queue. It also lets the island clear a
 * notification from the system shade when the user swipes it away on the island.
 */
class IslandNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        IslandEngine.setListenerConnected(true)
        IslandEngine.controller.notificationCanceller = { key ->
            try {
                cancelNotification(key)
            } catch (e: Exception) {
                // listener already unbound
            }
        }
        IslandService.start(this)
        IslandService.instance?.onListenerConnected()
        scanExisting()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        IslandEngine.setListenerConnected(false)
        IslandEngine.controller.notificationCanceller = null
        try {
            requestRebind(ComponentName(this, IslandNotificationListener::class.java))
        } catch (e: Exception) {
            // ignore
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        if (sbn == null) return
        IslandEngine.listenerBeat()
        val s = SettingsRepository.current
        if (!s.masterEnabled) return
        try {
            val ranking = Ranking()
            val r = if (rankingMap != null && rankingMap.getRanking(sbn.key, ranking)) ranking else null
            val a = NotificationMapper.map(applicationContext, sbn, r, s, initial = false) ?: return
            IslandEngine.controller.post(a)
        } catch (e: Exception) {
            // one weird notification must never break the stream
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        if (sbn == null) return
        IslandEngine.listenerBeat()
        IslandEngine.controller.removeByNotificationKey(sbn.key)
    }

    private fun scanExisting() {
        val s = SettingsRepository.current
        if (!s.masterEnabled) return
        try {
            val list = activeNotifications ?: return
            for (sbn in list) {
                try {
                    val a = NotificationMapper.map(applicationContext, sbn, null, s, initial = true) ?: continue
                    // an already running call / timer / navigation should sit quietly in the queue
                    IslandEngine.controller.post(a.copy(announce = false))
                } catch (e: Exception) {
                    // skip this one
                }
            }
        } catch (e: Exception) {
            // listener not fully bound yet
        }
    }

    override fun onDestroy() {
        IslandEngine.setListenerConnected(false)
        super.onDestroy()
    }
}
