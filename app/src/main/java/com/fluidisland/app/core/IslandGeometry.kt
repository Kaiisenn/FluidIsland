package com.fluidisland.app.core

/** Sizes in dp. */
data class IslandSize(val w: Float, val h: Float, val r: Float)

object IslandGeometry {
    /** Extra room around the island so spring overshoot and cycle-drag never get clipped by the window. */
    const val PAD_X = 28f
    const val PAD_BOTTOM = 28f
    const val HINT_H = 30f
    const val SPLIT_GAP = 6f

    private fun maxCardWidth(screenW: Float) = minOf(screenW - 24f, 380f)

    fun target(
        state: IslandState,
        act: IslandActivity?,
        s: IslandSettings,
        screenW: Float,
        landscape: Boolean,
        lyricsOpen: Boolean
    ): IslandSize {
        val ch = s.compactHeightDp
        if (landscape) {
            return when (state) {
                IslandState.COMPACT_IDLE, IslandState.ACTION_DISMISSAL -> IslandSize(ch + 4f, 116f, (ch + 4f) / 2f)
                IslandState.HORIZONTAL_EXPANSION -> IslandSize(60f, 156f, 30f)
                IslandState.COMPACT_EXPANDED -> IslandSize(300f, 100f, s.expandedRadiusDp)
                IslandState.FULL_INTERACTIVE_EXPANSION ->
                    IslandSize(360f, fullHeight(act, lyricsOpen).coerceAtMost(210f), s.expandedRadiusDp + 2f)
            }
        }
        val maxW = maxCardWidth(screenW)
        return when (state) {
            IslandState.COMPACT_IDLE, IslandState.ACTION_DISMISSAL -> {
                val w = when (act?.kind) {
                    ActivityKind.PRIVACY -> (ch * 2.2f).coerceAtLeast(60f)
                    else -> s.compactWidthDp
                }
                IslandSize(w, ch, ch / 2f)
            }
            IslandState.HORIZONTAL_EXPANSION -> IslandSize(minOf(maxW, 340f), ch + 12f, (ch + 12f) / 2f)
            IslandState.COMPACT_EXPANDED -> {
                val h = when (act?.kind) {
                    ActivityKind.NAVIGATION -> 98f
                    ActivityKind.CHARGING -> 96f
                    ActivityKind.BLUETOOTH -> 112f
                    ActivityKind.LIVE -> 96f
                    else -> 88f
                }
                IslandSize(maxW, h, s.expandedRadiusDp)
            }
            IslandState.FULL_INTERACTIVE_EXPANSION ->
                IslandSize(maxW, fullHeight(act, lyricsOpen), s.expandedRadiusDp + 2f)
        }
    }

    private fun fullHeight(act: IslandActivity?, lyricsOpen: Boolean): Float = when (act?.kind) {
        ActivityKind.MEDIA -> if (lyricsOpen) 318f else 184f
        ActivityKind.CALL -> 170f
        ActivityKind.NOTIFICATION -> if (act?.actions?.isNotEmpty() == true) 176f else 138f
        ActivityKind.BLUETOOTH -> 168f
        ActivityKind.NAVIGATION -> 168f
        ActivityKind.TIMER -> 150f
        else -> 150f
    }

    /** Window (px-independent, dp) that has to exist for the given configuration. */
    fun windowSize(
        state: IslandState,
        act: IslandActivity?,
        s: IslandSettings,
        screenW: Float,
        landscape: Boolean,
        lyricsOpen: Boolean,
        hasSecondary: Boolean
    ): Pair<Float, Float> {
        val t = target(state, act, s, screenW, landscape, lyricsOpen)
        if (landscape) {
            return Pair(t.w + PAD_X, t.h + PAD_X)
        }
        var w = t.w + PAD_X * 2f
        var h = t.h + PAD_BOTTOM
        if (state == IslandState.COMPACT_IDLE && s.splitMode && hasSecondary) {
            w += (s.compactHeightDp + SPLIT_GAP) * 2f
        }
        if (state == IslandState.ACTION_DISMISSAL) {
            w = screenW
            h += HINT_H
        }
        return Pair(w.coerceAtMost(screenW), h)
    }
}
