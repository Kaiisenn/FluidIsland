package com.fluidisland.app.core

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Holds the live priority queue of activities and drives the 5-state machine. One instance per island (real + preview). */
class IslandController(
    private val scope: CoroutineScope,
    private val settingsProvider: () -> IslandSettings,
    val media: MediaHub = MediaHub()
) {
    private val _activities = MutableStateFlow<List<IslandActivity>>(emptyList())
    val activities: StateFlow<List<IslandActivity>> = _activities.asStateFlow()

    private val _state = MutableStateFlow(IslandState.COMPACT_IDLE)
    val state: StateFlow<IslandState> = _state.asStateFlow()

    private val _pinnedId = MutableStateFlow<String?>(null)

    val current: StateFlow<IslandActivity?> =
        combine(_activities, _pinnedId) { list, pinned ->
            list.firstOrNull { it.id == pinned } ?: list.firstOrNull()
        }.stateIn(scope, SharingStarted.Eagerly, null)

    private val _lyricsOpen = MutableStateFlow(false)
    val lyricsOpen: StateFlow<Boolean> = _lyricsOpen.asStateFlow()

    /** -1 = last swipe went left, +1 = right, used for slide direction when swapping activities */
    private val _cycleDir = MutableStateFlow(1)
    val cycleDir: StateFlow<Int> = _cycleDir.asStateFlow()

    var haptic: (HapticKind) -> Unit = {}
    var notificationCanceller: ((String) -> Unit)? = null

    private var collapseJob: Job? = null
    private var expandDeadline = 0L   // watchdog: nothing auto-opened may stay open past this
    private var dismissAt = 0L        // watchdog: the "swipe to dismiss" hint may not outlive a lost gesture
    private val expiryJobs = HashMap<String, Job>()
    private var pendingCancel: Job? = null
    private var undoActivity: IslandActivity? = null

    // ---------------- posting / removing ----------------

    fun post(a: IslandActivity, force: Boolean = false) {
        val s = settingsProvider()
        if (!force && !s.isKindEnabled(a.kind)) return
        if (!force && !s.allowsPackage(a.packageName)) return

        val old = _activities.value
        val existing = old.firstOrNull { it.id == a.id }
        val next = (old.filterNot { it.id == a.id } + a).sortedByDescending { it.kind.priority }
        _activities.value = next
        scheduleExpiry(a)

        val changed = existing == null ||
            (a.kind == ActivityKind.NOTIFICATION && existing.body != a.body) ||
            (a.kind == ActivityKind.MEDIA && existing.title != a.title) ||
            (a.kind == ActivityKind.CALL && ((existing.timerBaseMs == 0L) != (a.timerBaseMs == 0L)))
        if (a.announce && changed) {
            val cur = current.value
            val takeOver = cur == null || a.kind.priority >= cur.kind.priority || a.expiresAtMs > 0
            if (takeOver) {
                _pinnedId.value = a.id
                expandTo(a.expansion, a.holdMs)
            }
        } else if (existing != null && a.announce && a.expiresAtMs > 0L &&
            current.value?.id == a.id && _state.value != IslandState.COMPACT_IDLE
        ) {
            // transient event refreshed (e.g. volume keeps changing): keep it open a bit longer
            expandTo(_state.value, a.holdMs)
        }
    }

    fun remove(id: String) {
        expiryJobs.remove(id)?.cancel()
        val old = _activities.value
        if (old.none { it.id == id }) return
        val wasCurrent = (current.value?.id == id)
        _activities.value = old.filterNot { it.id == id }
        if (_pinnedId.value == id) _pinnedId.value = null
        if (_activities.value.isEmpty() || (wasCurrent && _state.value != IslandState.COMPACT_IDLE)) {
            collapseNow()
        }
    }

    fun removeByNotificationKey(key: String) {
        val ids = _activities.value.filter { it.notificationKey == key }.map { it.id }
        ids.forEach { remove(it) }
    }

    fun clearAll() {
        expiryJobs.values.forEach { it.cancel() }
        expiryJobs.clear()
        _activities.value = emptyList()
        _pinnedId.value = null
        collapseNow()
    }

    private fun scheduleExpiry(a: IslandActivity) {
        expiryJobs.remove(a.id)?.cancel()
        if (a.expiresAtMs <= 0L) return
        val wait = a.expiresAtMs - SystemClock.elapsedRealtime()
        expiryJobs[a.id] = scope.launch {
            if (wait > 0) delay(wait)
            remove(a.id)
        }
    }

    // ---------------- state machine ----------------

    private fun expandTo(target: IslandState, holdMs: Long) {
        val cur = _state.value
        // Never downgrade a card the user opened on purpose
        if (cur == IslandState.FULL_INTERACTIVE_EXPANSION && target != IslandState.FULL_INTERACTIVE_EXPANSION && userOpened) {
            return
        }
        userOpened = false
        if (cur != target) {
            _state.value = target
            haptic(HapticKind.SOFT)
        }
        expandDeadline = if (target == IslandState.COMPACT_IDLE) 0L
        else SystemClock.elapsedRealtime() + (if (holdMs > 0) holdMs else 8_000L) + 2_000L
        collapseJob?.cancel()
        if (target != IslandState.COMPACT_IDLE && holdMs > 0) {
            collapseJob = scope.launch {
                delay(holdMs)
                collapseNow()
            }
        }
    }

    private var userOpened = false

    /** Long press / swipe down by the user. */
    fun userExpand(target: IslandState? = null) {
        val cur = current.value ?: return
        val to = target ?: defaultExpansionOf(cur)
        userOpened = true
        _state.value = to
        haptic(HapticKind.SOFT)
        expandDeadline = if (to == IslandState.COMPACT_IDLE || keepsOpen(cur.kind)) 0L
        else SystemClock.elapsedRealtime() + 15_000L + 2_000L
        collapseJob?.cancel()
        if (to != IslandState.COMPACT_IDLE && !keepsOpen(cur.kind)) {
            collapseJob = scope.launch {
                delay(15_000)
                collapseNow()
            }
        }
    }

    private fun keepsOpen(k: ActivityKind) =
        k == ActivityKind.MEDIA || k == ActivityKind.CALL || k == ActivityKind.NAVIGATION || k == ActivityKind.TIMER

    fun defaultExpansionOf(a: IslandActivity): IslandState = when (a.kind) {
        ActivityKind.MEDIA, ActivityKind.CALL, ActivityKind.NOTIFICATION, ActivityKind.BLUETOOTH -> IslandState.FULL_INTERACTIVE_EXPANSION
        ActivityKind.NAVIGATION, ActivityKind.TIMER, ActivityKind.LIVE, ActivityKind.CHARGING -> IslandState.COMPACT_EXPANDED
        else -> IslandState.HORIZONTAL_EXPANSION
    }

    fun stepExpand() {
        when (_state.value) {
            IslandState.COMPACT_IDLE, IslandState.ACTION_DISMISSAL -> userExpand()
            IslandState.HORIZONTAL_EXPANSION -> userExpand(IslandState.COMPACT_EXPANDED)
            IslandState.COMPACT_EXPANDED -> userExpand(IslandState.FULL_INTERACTIVE_EXPANSION)
            IslandState.FULL_INTERACTIVE_EXPANSION -> Unit
        }
    }

    fun collapse() {
        collapseNow()
        haptic(HapticKind.TICK)
    }

    private fun collapseNow() {
        collapseJob?.cancel()
        userOpened = false
        expandDeadline = 0L
        _lyricsOpen.value = false
        if (_state.value != IslandState.COMPACT_IDLE) _state.value = IslandState.COMPACT_IDLE
    }

    fun setLyricsOpen(open: Boolean) {
        _lyricsOpen.value = open
    }

    fun beginDismiss() {
        if (_state.value == IslandState.COMPACT_IDLE) {
            dismissAt = SystemClock.elapsedRealtime()
            _state.value = IslandState.ACTION_DISMISSAL
        }
    }

    fun cancelDismiss() {
        if (_state.value == IslandState.ACTION_DISMISSAL) _state.value = IslandState.COMPACT_IDLE
    }

    // ---------------- multitasking ----------------

    fun secondaryOf(cur: IslandActivity?): IslandActivity? {
        val list = _activities.value
        return list.firstOrNull { it.id != cur?.id }
    }

    fun cycle(dir: Int) {
        val list = _activities.value
        if (list.size < 2) return
        val idx = list.indexOfFirst { it.id == current.value?.id }.coerceAtLeast(0)
        val n = ((idx + dir) % list.size + list.size) % list.size
        _cycleDir.value = if (dir >= 0) 1 else -1
        _pinnedId.value = list[n].id
        collapseNow()
        haptic(HapticKind.TICK)
    }

    fun swapWithSecondary() {
        val sec = secondaryOf(current.value) ?: return
        _cycleDir.value = 1
        _pinnedId.value = sec.id
        haptic(HapticKind.TICK)
    }

    // ---------------- dismissing ----------------

    /** Swipe-out. For notifications the system notification is cancelled after a short undo window. */
    fun dismiss(id: String) {
        val a = _activities.value.firstOrNull { it.id == id } ?: return
        remove(id)
        haptic(HapticKind.TICK)
        val key = a.notificationKey
        if (key != null) {
            undoActivity = a
            pendingCancel?.cancel()
            pendingCancel = scope.launch {
                delay(UNDO_WINDOW_MS)
                notificationCanceller?.invoke(key)
                undoActivity = null
            }
            post(
                IslandActivity(
                    id = "undo",
                    kind = ActivityKind.ALERT,
                    title = "Notifikasi dihapus",
                    glyph = "undo",
                    expiresAtMs = SystemClock.elapsedRealtime() + UNDO_WINDOW_MS,
                    holdMs = UNDO_WINDOW_MS,
                    actions = listOf(ActivityAction("Urungkan", 1) { undoDismiss() })
                ),
                force = true
            )
        }
    }

    fun undoDismiss() {
        pendingCancel?.cancel()
        remove("undo")
        val a = undoActivity ?: return
        undoActivity = null
        post(a.copy(announce = false), force = true)
        haptic(HapticKind.SOFT)
    }

    // ---------------- watchdog ----------------

    /**
     * Safety net that does not depend on any single timer job surviving: expired activities are purged, an
     * auto-opened card that outlived its hold time is closed, and a lost swipe gesture cannot leave the
     * "Swipe to Dismiss" hint on screen. (Cheap: one pass over a handful of items per second.)
     */
    private fun sweep() {
        val now = SystemClock.elapsedRealtime()
        for (a in _activities.value) {
            if (a.expiresAtMs in 1L..now) remove(a.id)
        }
        val st = _state.value
        if (st == IslandState.ACTION_DISMISSAL && now - dismissAt > 3_000L) {
            cancelDismiss()
        } else if (st != IslandState.COMPACT_IDLE && st != IslandState.ACTION_DISMISSAL) {
            if (_activities.value.isEmpty() || (expandDeadline in 1L..now)) collapseNow()
        }
    }

    init {
        scope.launch {
            while (true) {
                delay(1_000L)
                sweep()
            }
        }
    }

    companion object {
        const val UNDO_WINDOW_MS = 3500L
    }
}
