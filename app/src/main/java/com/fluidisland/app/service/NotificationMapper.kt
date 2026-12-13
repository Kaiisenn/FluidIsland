package com.fluidisland.app.service

import android.app.Notification
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.fluidisland.app.core.ActivityAction
import com.fluidisland.app.core.ActivityKind
import com.fluidisland.app.core.Bitmaps
import com.fluidisland.app.core.ColorExtractor
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.IslandState
import com.fluidisland.app.core.Launch
import kotlin.math.roundToInt

/**
 * Turns a status-bar notification into an island activity. The rules are deliberately conservative so that the
 * island never shows junk (silent / ongoing system notifications) and never keeps a stale card forever.
 */
object NotificationMapper {
    private val accentCache = HashMap<String, Int>()

    private val declineRe = Regex("(?i)(decline|reject|tolak|abaikan|hang\\s*up|end\\s*call|akhiri|tutup|matikan)")
    private val answerRe = Regex("(?i)(answer|jawab|terima|accept|angkat)")
    private val pauseRe = Regex("(?i)(pause|jeda)")
    private val playRe = Regex("(?i)(resume|start|play|lanjut|mulai)")
    private val stopRe = Regex("(?i)(stop|reset|delete|hapus|cancel|batal|hentikan|dismiss)")
    private val recordRe = Regex("(?i)(screen\\s*record|rekam(an)?\\s*layar|perekam\\s*layar|screen\\s*capture|recording)")

    private val clockPackages = listOf("deskclock", "clockpackage", "alarmclock", "clock")
    private val liveLikePackages = setOf(
        "com.gojek.app", "com.grabtaxi.passenger", "com.ubercab", "com.ubercab.eats",
        "com.shopee.id", "com.shopee.foody", "com.tokopedia.tkpd", "com.maxim.android",
        "in.swiggy.android", "com.application.zomato", "com.doordash.driverapp", "com.dd.doordash"
    )
    private val skipCategories = setOf("progress", "service", "sys", "transport", "err", "recommendation")

    fun map(
        ctx: Context,
        sbn: StatusBarNotification,
        ranking: NotificationListenerService.Ranking?,
        s: IslandSettings,
        initial: Boolean
    ): IslandActivity? {
        val pkg = sbn.packageName ?: return null
        if (pkg == ctx.packageName) return null
        val n = sbn.notification ?: return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val ex = n.extras ?: return null

        val template = ex.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        if (template.endsWith("MediaStyle") || ex.containsKey(Notification.EXTRA_MEDIA_SESSION)) return null // MediaMonitor owns music

        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty().trim()
        val sub = ex.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().trim()
        val cat = n.category.orEmpty()
        val ongoing = sbn.isOngoing || (n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        val chrono = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val max = ex.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val prog = ex.getInt(Notification.EXTRA_PROGRESS, 0)
        val indeterminate = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val appLabel = Bitmaps.appLabel(ctx, pkg)
        val id = "n:" + sbn.key

        fun icon() = largeIcon(ctx, n) ?: Bitmaps.appIcon(ctx, pkg)
        fun accent(): Int = if (n.color != 0) ColorExtractor.vivid(n.color) else appAccent(ctx, pkg)

        // ---------------------------------------------------------------- calls
        val callType = if (Build.VERSION.SDK_INT >= 31) ex.getInt(Notification.EXTRA_CALL_TYPE, 0) else 0
        if (cat == "call" || callType != 0) {
            val incoming = when {
                callType == 1 || callType == 3 -> true // incoming / screening
                callType == 2 -> false
                else -> !chrono && n.fullScreenIntent != null || (!chrono && !ongoing)
            }
            val acts = ArrayList<ActivityAction>()
            val decline = n.actions?.firstOrNull { declineRe.containsMatchIn(it.title ?: "") }
            val answer = n.actions?.firstOrNull { answerRe.containsMatchIn(it.title ?: "") }
            if (incoming) {
                if (decline != null) acts.add(ActivityAction("Tolak", 2, "call_end") { Launch.fire(decline.actionIntent) })
                if (answer != null) acts.add(ActivityAction("Jawab", 1, "call") { Launch.fire(answer.actionIntent) })
                if (acts.isEmpty()) n.actions?.take(2)?.forEachIndexed { i, a ->
                    acts.add(ActivityAction(a.title?.toString().orEmpty(), if (i == 0) 2 else 1, if (i == 0) "call_end" else "call") { Launch.fire(a.actionIntent) })
                }
            } else if (decline != null || !n.actions.isNullOrEmpty()) {
                val hang = decline ?: n.actions?.lastOrNull()
                if (hang != null) acts.add(ActivityAction("Tutup", 2, "call_end") { Launch.fire(hang.actionIntent) })
            }
            val base = if (!incoming && chrono) wallToElapsed(n.`when`) else 0L
            return IslandActivity(
                id = id,
                kind = ActivityKind.CALL,
                title = title.ifEmpty { appLabel },
                subtitle = if (incoming) "Panggilan masuk" else if (base == 0L) "Memanggil…" else "Sedang berbicara",
                icon = icon(),
                accent = 0xFF34C759.toInt(),
                packageName = pkg,
                timerBaseMs = base,
                expansion = IslandState.HORIZONTAL_EXPANSION,
                holdMs = if (incoming) 45_000L else 3500L,
                actions = acts,
                contentIntent = n.contentIntent,
                notificationKey = sbn.key
            )
        }

        // ---------------------------------------------------------------- screen recording
        if (ongoing && recordRe.containsMatchIn("$title $text $pkg")) {
            val stop = n.actions?.firstOrNull { stopRe.containsMatchIn(it.title ?: "") } ?: n.actions?.firstOrNull()
            return IslandActivity(
                id = id,
                kind = ActivityKind.STATUS,
                title = "Merekam",
                subtitle = "Layar sedang direkam",
                glyph = "record",
                accent = 0xFFFF3B30.toInt(),
                packageName = pkg,
                expansion = IslandState.HORIZONTAL_EXPANSION,
                holdMs = 2600L,
                actions = if (stop != null) listOf(ActivityAction("Berhenti", 2) { Launch.fire(stop.actionIntent) }) else emptyList(),
                contentIntent = n.contentIntent,
                notificationKey = sbn.key
            )
        }

        // ---------------------------------------------------------------- navigation
        if (ongoing && (cat == "navigation" || pkg == "com.google.android.apps.maps" || pkg == "com.waze")) {
            if (title.isEmpty() && text.isEmpty()) return null
            return IslandActivity(
                id = id,
                kind = ActivityKind.NAVIGATION,
                title = title.ifEmpty { text },
                subtitle = if (title.isEmpty()) sub else text.ifEmpty { sub },
                glyph = "nav",
                icon = icon(),
                accent = accent(),
                packageName = pkg,
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 3500L,
                contentIntent = n.contentIntent,
                notificationKey = sbn.key
            )
        }

        // ---------------------------------------------------------------- timers / stopwatch
        if (ongoing && chrono) {
            val countDown = ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)
            val acts = ArrayList<ActivityAction>()
            n.actions?.take(2)?.forEach { a ->
                val t = a.title?.toString().orEmpty()
                val (glyph, tone) = when {
                    pauseRe.containsMatchIn(t) -> Pair("pause", 0)
                    playRe.containsMatchIn(t) -> Pair("play", 0)
                    stopRe.containsMatchIn(t) -> Pair("close", 2)
                    else -> Pair("check", 0)
                }
                acts.add(ActivityAction(t, tone, glyph) { Launch.fire(a.actionIntent) })
            }
            return IslandActivity(
                id = id,
                kind = ActivityKind.TIMER,
                title = title.ifEmpty { appLabel },
                subtitle = text,
                glyph = "timer",
                icon = icon(),
                accent = accent(),
                packageName = pkg,
                timerBaseMs = wallToElapsed(n.`when`),
                timerCountDown = countDown,
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 3000L,
                actions = acts,
                contentIntent = n.contentIntent,
                notificationKey = sbn.key
            )
        }

        // ---------------------------------------------------------------- live activities (ride / delivery / downloads)
        val determinate = max > 0 && !indeterminate
        if (ongoing && (determinate || pkg in liveLikePackages)) {
            if (title.isEmpty() && text.isEmpty()) return null
            val frac = if (determinate) (prog.toFloat() / max.toFloat()).coerceIn(0f, 1f) else -1f
            return IslandActivity(
                id = id,
                kind = ActivityKind.LIVE,
                title = title.ifEmpty { appLabel },
                subtitle = text,
                valueText = if (frac >= 0f) "${(frac * 100f).roundToInt()}%" else sub,
                glyph = "nav",
                icon = icon(),
                accent = accent(),
                packageName = pkg,
                progress = frac,
                expansion = IslandState.COMPACT_EXPANDED,
                holdMs = 3500L,
                contentIntent = n.contentIntent,
                notificationKey = sbn.key
            )
        }

        // ---------------------------------------------------------------- ordinary notifications
        if (initial || ongoing) return null // never replay old ones when the listener (re)connects
        if (cat in skipCategories) return null
        if (title.isEmpty() && text.isEmpty()) return null
        if (ranking != null) {
            if (ranking.importance < android.app.NotificationManager.IMPORTANCE_DEFAULT) return null
            if (!ranking.matchesInterruptionFilter()) return null
        }
        if (IslandEngine.foregroundPackage.value == pkg) return null // you are already looking at that app

        val actions = ArrayList<ActivityAction>()
        n.actions?.forEach { a ->
            val label = a.title?.toString().orEmpty()
            if (label.isNotEmpty() && a.remoteInputs.isNullOrEmpty() && actions.size < 2) {
                actions.add(ActivityAction(label, 0) { Launch.fire(a.actionIntent) })
            }
        }
        val lingerMs = (s.notifLingerSec.coerceIn(3, 120)) * 1000L
        return IslandActivity(
            id = id,
            kind = ActivityKind.NOTIFICATION,
            title = title.ifEmpty { appLabel },
            subtitle = appLabel,
            body = text,
            icon = icon(),
            accent = accent(),
            packageName = pkg,
            expansion = IslandState.HORIZONTAL_EXPANSION,
            holdMs = minOf(5000L, lingerMs),
            expiresAtMs = SystemClock.elapsedRealtime() + lingerMs,
            actions = actions,
            contentIntent = n.contentIntent,
            notificationKey = sbn.key
        )
    }

    /** Notification `when` is wall-clock; the island timers run on elapsedRealtime. */
    private fun wallToElapsed(whenMs: Long): Long =
        SystemClock.elapsedRealtime() + (whenMs - System.currentTimeMillis())

    private fun largeIcon(ctx: Context, n: Notification): android.graphics.Bitmap? {
        return try {
            val ic = n.getLargeIcon() ?: return null
            Bitmaps.fromDrawable(ic.loadDrawable(ctx), 96)
        } catch (t: Throwable) {
            null
        }
    }

    private fun appAccent(ctx: Context, pkg: String): Int {
        accentCache[pkg]?.let { return it }
        val c = ColorExtractor.accentOf(Bitmaps.appIcon(ctx, pkg))
        if (accentCache.size > 64) accentCache.clear()
        accentCache[pkg] = c
        return c
    }
}
