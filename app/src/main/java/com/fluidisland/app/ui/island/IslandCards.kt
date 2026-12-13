package com.fluidisland.app.ui.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fluidisland.app.core.ActivityAction
import com.fluidisland.app.core.ActivityKind
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.IslandState
import com.fluidisland.app.core.PerfProfile
import com.fluidisland.app.ui.fx.rememberFrameTime
import com.fluidisland.app.ui.theme.FluidColors
import kotlin.math.roundToInt
import kotlin.math.sin

/** Entry point: picks the right layout for (activity, state). */
@Composable
fun IslandContent(a: IslandActivity, state: IslandState, landscape: Boolean, lyricsOpen: Boolean) {
    when (state) {
        IslandState.COMPACT_IDLE, IslandState.ACTION_DISMISSAL ->
            if (landscape) LandscapeCapsule(a, big = false) else CompactContent(a)
        IslandState.HORIZONTAL_EXPANSION ->
            if (landscape) LandscapeCapsule(a, big = true) else HorizontalContent(a)
        IslandState.COMPACT_EXPANDED -> MediumContent(a)
        IslandState.FULL_INTERACTIVE_EXPANSION -> FullContent(a, lyricsOpen)
    }
}

private val White70 = Color.White.copy(alpha = 0.70f)
private val White55 = Color.White.copy(alpha = 0.55f)

// =====================================================================================
// 1. COMPACT_IDLE
// =====================================================================================

@Composable
fun CompactContent(a: IslandActivity) {
    val ui = LocalIsland.current
    val accent = Color(a.accent)
    if (a.kind == ActivityKind.PRIVACY) {
        PrivacyDots(a)
        return
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { CompactLeft(a, accent) }
        Spacer(Modifier.width(36.dp)) // room for the physical camera cut-out
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { CompactRight(a, accent, ui.perf) }
    }
}

@Composable
private fun CompactLeft(a: IslandActivity, accent: Color) {
    when (a.kind) {
        ActivityKind.MEDIA -> AppIcon(a.icon, 22.dp, "music", accent)
        ActivityKind.CALL -> Icon(glyphIcon("call"), null, tint = GlassGreen, modifier = Modifier.size(18.dp))
        ActivityKind.TIMER -> Icon(glyphIcon("timer"), null, tint = accent, modifier = Modifier.size(18.dp))
        ActivityKind.NAVIGATION -> Icon(glyphIcon("nav"), null, tint = accent, modifier = Modifier.size(18.dp))
        ActivityKind.CHARGING -> Icon(glyphIcon("bolt"), null, tint = GlassGreen, modifier = Modifier.size(18.dp))
        ActivityKind.BLUETOOTH -> Icon(glyphIcon("headphones"), null, tint = Color.White, modifier = Modifier.size(18.dp))
        ActivityKind.BIOMETRIC -> Icon(glyphIcon(if (a.flag) "unlock" else "lock"), null, tint = if (a.flag) GlassGreen else Color.White, modifier = Modifier.size(17.dp))
        ActivityKind.NOTIFICATION, ActivityKind.LIVE -> AppIcon(a.icon, 22.dp, a.glyph.ifEmpty { "notif" }, accent)
        ActivityKind.NETWORK -> IslandText("↓ " + a.title, 11.sp, FontWeight.SemiBold, GlassGreen)
        else -> Icon(glyphIcon(a.glyph.ifEmpty { "notif" }), null, tint = accent, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun CompactRight(a: IslandActivity, accent: Color, perf: PerfProfile) {
    when (a.kind) {
        ActivityKind.MEDIA -> AudioBars(a.flag, accent.lighten(), perf)
        ActivityKind.CALL ->
            if (a.timerBaseMs > 0L) TimerText(a, 13.sp, GlassGreen) else IslandText(a.subtitle.ifEmpty { "Panggilan" }, 12.sp, FontWeight.SemiBold, GlassGreen)
        ActivityKind.TIMER -> TimerText(a, 13.sp, accent)
        ActivityKind.NAVIGATION -> IslandText(a.title, 13.sp, FontWeight.SemiBold, Color.White)
        ActivityKind.CHARGING -> IslandText("${(a.value * 100).roundToInt()}%", 13.sp, FontWeight.SemiBold, GlassGreen)
        ActivityKind.BLUETOOTH -> IslandText(a.valueText, 12.sp, FontWeight.SemiBold, Color.White)
        ActivityKind.NOTIFICATION -> Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
        ActivityKind.LIVE ->
            if (a.progress >= 0f) IslandText("${(a.progress * 100).roundToInt()}%", 12.sp, FontWeight.SemiBold, Color.White)
            else IslandText(a.valueText, 12.sp, FontWeight.SemiBold, Color.White)
        ActivityKind.NETWORK -> IslandText("↑ " + a.subtitle, 11.sp, FontWeight.SemiBold, FluidColors.AccentCyan)
        ActivityKind.STATUS -> IslandText(a.title, 11.sp, FontWeight.SemiBold, Color.White)
        ActivityKind.HUD -> Box(Modifier.width(34.dp)) { ProgressTrack(a.value, accent, height = 4.dp) }
        else -> Unit
    }
}

@Composable
fun PrivacyDots(a: IslandActivity) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (a.glyph == "mic" || a.glyph == "both") {
            Box(Modifier.size(9.dp).clip(CircleShape).background(GlassAmber))
        }
        if (a.glyph == "both") Spacer(Modifier.width(6.dp))
        if (a.glyph == "camera" || a.glyph == "both") {
            Box(Modifier.size(9.dp).clip(CircleShape).background(GlassGreen))
        }
    }
}

@Composable
fun LandscapeCapsule(a: IslandActivity, big: Boolean) {
    val accent = Color(a.accent)
    val ui = LocalIsland.current
    Column(
        Modifier.fillMaxSize().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)
    ) {
        when (a.kind) {
            ActivityKind.MEDIA -> {
                AppIcon(a.icon, if (big) 30.dp else 22.dp, "music", accent)
                AudioBars(a.flag, accent.lighten(), ui.perf, bars = 3)
            }
            ActivityKind.TIMER, ActivityKind.CALL -> {
                Icon(glyphIcon(if (a.kind == ActivityKind.CALL) "call" else "timer"), null, tint = if (a.kind == ActivityKind.CALL) GlassGreen else accent, modifier = Modifier.size(18.dp))
                if (a.timerBaseMs > 0L) TimerText(a, 10.sp, Color.White) else IslandText(a.title, 10.sp)
            }
            ActivityKind.CHARGING -> {
                Icon(glyphIcon("bolt"), null, tint = GlassGreen, modifier = Modifier.size(18.dp))
                IslandText("${(a.value * 100).roundToInt()}%", 10.sp, FontWeight.SemiBold, GlassGreen)
            }
            else -> {
                AppIcon(a.icon, 22.dp, a.glyph.ifEmpty { "notif" }, accent)
                if (big) IslandText(a.title, 9.sp, FontWeight.Medium, White70)
            }
        }
    }
}

// =====================================================================================
// 2. HORIZONTAL_EXPANSION
// =====================================================================================

@Composable
fun HorizontalContent(a: IslandActivity) {
    val ui = LocalIsland.current
    val accent = Color(a.accent)
    if (a.kind == ActivityKind.BIOMETRIC) {
        BiometricRow(a)
        return
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        when (a.kind) {
            ActivityKind.CALL -> {
                AppIcon(a.icon, 30.dp, "call", GlassGreen, circle = true)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    IslandText(a.title, 14.sp, FontWeight.SemiBold)
                    IslandText(a.subtitle.ifEmpty { "Panggilan masuk" }, 11.sp, FontWeight.Medium, GlassGreen)
                }
                if (a.actions.isNotEmpty()) {
                    a.actions.take(2).forEach { act ->
                        Spacer(Modifier.width(6.dp))
                        RoundButton(
                            glyph = act.glyph.ifEmpty { if (act.tone == 2) "call_end" else "call" },
                            size = 32.dp,
                            bg = toneColor(act.tone)
                        ) { act.run() }
                    }
                } else if (a.timerBaseMs > 0L) {
                    TimerText(a, 14.sp, GlassGreen)
                }
            }
            ActivityKind.NOTIFICATION -> {
                AppIcon(a.icon, 28.dp, "notif", accent)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    IslandText(a.title, 13.sp, FontWeight.SemiBold)
                    IslandText(a.body.ifEmpty { a.subtitle }, 12.sp, FontWeight.Normal, White70)
                }
            }
            ActivityKind.BLUETOOTH -> {
                GlyphBadge("headphones", Color.White, accent.copy(alpha = 0.35f), 28.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    IslandText(a.title, 13.sp, FontWeight.SemiBold)
                    IslandText("Terhubung", 11.sp, FontWeight.Medium, White70)
                }
                IslandText(a.valueText, 13.sp, FontWeight.Bold, GlassGreen)
            }
            ActivityKind.HUD -> {
                Icon(glyphIcon(a.glyph), null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                ProgressTrack(a.value, if (a.flag) GlassAmber else Color.White, Modifier.weight(1f), 6.dp)
                Spacer(Modifier.width(10.dp))
                IslandText(a.valueText, 12.sp, FontWeight.SemiBold, Color.White)
            }
            ActivityKind.CHARGING -> {
                GlyphBadge("bolt", Color.Black, GlassGreen, 28.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    IslandText("Mengisi daya", 13.sp, FontWeight.SemiBold)
                    IslandText(a.valueText, 11.sp, FontWeight.Medium, GlassGreen)
                }
                IslandText("${(a.value * 100).roundToInt()}%", 15.sp, FontWeight.Bold, GlassGreen)
            }
            ActivityKind.ALERT -> {
                GlyphBadge(a.glyph.ifEmpty { "battery_low" }, Color.Black, GlassAmber, 28.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    IslandText(a.title, 13.sp, FontWeight.SemiBold)
                    if (a.subtitle.isNotEmpty()) IslandText(a.subtitle, 11.sp, FontWeight.Medium, White70)
                }
                a.actions.firstOrNull()?.let { act ->
                    PillButton(act.label, toneColor(act.tone)) { act.run() }
                }
            }
            ActivityKind.CLIPBOARD -> {
                GlyphBadge("clipboard", Color.White, accent.copy(alpha = 0.35f), 28.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    IslandText("Disalin", 11.sp, FontWeight.Medium, White70)
                    IslandText(a.body.ifEmpty { a.title }, 13.sp, FontWeight.SemiBold)
                }
                a.actions.firstOrNull()?.let { act ->
                    Spacer(Modifier.width(6.dp))
                    PillButton(act.label, Color.White.copy(alpha = 0.2f)) { act.run() }
                }
            }
            ActivityKind.MEDIA -> {
                AppIcon(a.icon, 28.dp, "music", accent)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    IslandText(a.title, 13.sp, FontWeight.SemiBold)
                    IslandText(a.subtitle, 11.sp, FontWeight.Normal, White70)
                }
                AudioBars(a.flag, accent.lighten(), ui.perf)
            }
            else -> {
                AppIcon(a.icon, 28.dp, a.glyph.ifEmpty { "notif" }, accent)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    IslandText(a.title, 13.sp, FontWeight.SemiBold)
                    if (a.subtitle.isNotEmpty()) IslandText(a.subtitle, 11.sp, FontWeight.Normal, White70)
                }
                a.actions.firstOrNull()?.let { act ->
                    Spacer(Modifier.width(6.dp))
                    PillButton(act.label, toneColor(act.tone)) { act.run() }
                }
            }
        }
    }
}

fun toneColor(tone: Int): Color = when (tone) {
    1 -> FluidColors.ActiveGreen
    2 -> FluidColors.AlertRed
    else -> Color.White.copy(alpha = 0.22f)
}

// =====================================================================================
// 3. COMPACT_EXPANDED
// =====================================================================================

@Composable
fun MediumContent(a: IslandActivity) {
    val ui = LocalIsland.current
    val accent = Color(a.accent)
    when (a.kind) {
        ActivityKind.NAVIGATION -> Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphBadge("nav", Color.White, accent.copy(alpha = 0.32f), 46.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                IslandText("Belokan berikutnya", 12.sp, FontWeight.Medium, White70)
                IslandText(a.title, 28.sp, FontWeight.Bold)
                IslandText(a.subtitle, 12.sp, FontWeight.Medium, White70)
            }
        }
        ActivityKind.TIMER -> Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphBadge("timer", Color.Black, accent, 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                IslandText(a.title.ifEmpty { "Timer" }, 12.sp, FontWeight.Medium, accent)
                TimerText(a, 32.sp, Color.White, FontWeight.Bold)
            }
            a.actions.take(2).forEach { act ->
                Spacer(Modifier.width(8.dp))
                RoundButton(
                    glyph = act.glyph.ifEmpty { if (act.tone == 2) "close" else "pause" },
                    size = 40.dp,
                    bg = if (act.tone == 2) GlassRed else Color.White.copy(alpha = 0.22f)
                ) { act.run() }
            }
        }
        ActivityKind.LIVE -> Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(a.icon, 34.dp, a.glyph.ifEmpty { "nav" }, accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    IslandText(a.title, 14.sp, FontWeight.SemiBold)
                    IslandText(a.subtitle, 12.sp, FontWeight.Normal, White70)
                }
                IslandText(a.valueText, 12.sp, FontWeight.SemiBold, Color.White)
            }
            Spacer(Modifier.height(12.dp))
            if (a.progress >= 0f) ProgressTrack(a.progress, accent, Modifier.fillMaxWidth(), 6.dp)
        }
        ActivityKind.CHARGING -> ChargingCard(a)
        ActivityKind.BLUETOOTH -> BluetoothCard(a, big = false)
        ActivityKind.CALL -> Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(a.icon, 46.dp, "call", GlassGreen, circle = true)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                IslandText(a.title, 17.sp, FontWeight.SemiBold)
                if (a.timerBaseMs > 0L) TimerText(a, 13.sp, White70, FontWeight.Medium)
                else IslandText(a.subtitle, 13.sp, FontWeight.Medium, GlassGreen)
            }
            a.actions.take(2).forEach { act ->
                Spacer(Modifier.width(8.dp))
                RoundButton(act.glyph.ifEmpty { if (act.tone == 2) "call_end" else "call" }, 42.dp, toneColor(act.tone)) { act.run() }
            }
        }
        ActivityKind.NOTIFICATION -> Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(a.icon, 40.dp, "notif", accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                IslandText(a.title, 14.sp, FontWeight.SemiBold)
                IslandText(a.body.ifEmpty { a.subtitle }, 13.sp, FontWeight.Normal, White70, maxLines = 2)
            }
        }
        ActivityKind.MEDIA -> {
            val m by ui.controller.media.state.collectAsState()
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(m.art ?: a.icon, 54.dp, "music", accent)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    IslandText(m.title.ifEmpty { a.title }, 15.sp, FontWeight.SemiBold)
                    IslandText(m.artist.ifEmpty { a.subtitle }, 13.sp, FontWeight.Normal, White70)
                }
                RoundButton(if (m.playing) "pause" else "play", 44.dp, Color.White.copy(alpha = 0.2f)) {
                    if (m.playing) ui.controller.media.transport?.pause() else ui.controller.media.transport?.play()
                }
            }
        }
        else -> HorizontalContent(a)
    }
}

@Composable
fun ChargingCard(a: IslandActivity) {
    val ui = LocalIsland.current
    val t = rememberFrameTime(active = true, fps30 = ui.perf.fps30)
    Box(Modifier.fillMaxSize()) {
        // surge rings pulsing out from the battery
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(60.dp.toPx(), size.height / 2f)
            for (k in 0 until 3) {
                val ph = (t.floatValue * 0.9f + k / 3f) % 1f
                drawCircle(
                    color = GlassGreen.copy(alpha = (1f - ph) * 0.28f),
                    radius = ph * size.width * 0.5f,
                    center = c,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            BatteryPill(a.value, true, ui.perf, Modifier.size(width = 84.dp, height = 36.dp), GlassGreen)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                IslandText("Mengisi daya", 12.sp, FontWeight.Medium, White70)
                IslandText(a.valueText.ifEmpty { "Mengisi" }, 15.sp, FontWeight.SemiBold, GlassGreen)
            }
            IslandText("${(a.value * 100).roundToInt()}%", 30.sp, FontWeight.Bold, Color.White)
        }
    }
}

@Composable
fun BatteryPill(level: Float, charging: Boolean, perf: PerfProfile, modifier: Modifier, color: Color) {
    val lv by animateFloatAsState(level.coerceIn(0f, 1f), spring(dampingRatio = 0.8f, stiffness = 90f), label = "bat")
    val t = rememberFrameTime(active = charging, fps30 = perf.fps30)
    Canvas(modifier) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(Color.White.copy(alpha = 0.20f), cornerRadius = r)
        val fw = (size.width * lv).coerceAtLeast(size.height * 0.5f)
        drawRoundRect(color, size = Size(fw, size.height), cornerRadius = r)
        if (charging) {
            val x = ((t.floatValue * 0.7f) % 1.5f - 0.25f) * size.width
            clipRect(0f, 0f, fw, size.height) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                        startX = x - 26.dp.toPx(),
                        endX = x + 26.dp.toPx()
                    )
                )
            }
        }
    }
}

@Composable
fun BluetoothCard(a: IslandActivity, big: Boolean) {
    val ui = LocalIsland.current
    val accent = Color(a.accent)
    val t = rememberFrameTime(active = true, fps30 = ui.perf.fps30)
    val labels = if (a.levels.size == 3) listOf("L", "R", "Case") else listOf("")
    val body: @Composable () -> Unit = {
        // 3D-ish device tile: slow Y-axis swing + soft glow
        Box(
            Modifier
                .size(if (big) 76.dp else 62.dp)
                .graphicsLayer {
                    rotationY = sin(t.floatValue * 1.3f) * 22f
                    rotationX = sin(t.floatValue * 0.9f) * 6f
                    cameraDistance = 14f * density
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(listOf(accent.copy(alpha = 0.55f), Color.Transparent)),
                    radius = size.minDimension * 0.62f
                )
            }
            GlyphBadge("headphones", Color.White, Color.White.copy(alpha = 0.16f), if (big) 58.dp else 46.dp)
        }
    }
    if (big) {
        Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
            body()
            IslandText(a.title, 16.sp, FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                a.levels.forEachIndexed { i, lv -> BatteryRing(lv, labels.getOrElse(i) { "" }) }
            }
        }
    } else {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            body()
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                IslandText(a.title, 15.sp, FontWeight.Bold)
                IslandText("Terhubung", 11.sp, FontWeight.Medium, White70)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    a.levels.forEachIndexed { i, lv -> BatteryRing(lv, labels.getOrElse(i) { "" }, small = true) }
                }
            }
        }
    }
}

@Composable
fun BatteryRing(level: Int, label: String, small: Boolean = false) {
    val sz = if (small) 30.dp else 42.dp
    val lv by animateFloatAsState(level.coerceIn(0, 100) / 100f, spring(stiffness = 90f), label = "ring")
    val col = if (level <= 20) GlassRed else GlassGreen
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(sz), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 3.dp.toPx()
                drawArc(Color.White.copy(alpha = 0.2f), 0f, 360f, false, Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), style = Stroke(sw))
                drawArc(col, -90f, 360f * lv, false, Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round))
            }
            IslandText(if (level < 0) "–" else "$level", if (small) 9.sp else 12.sp, FontWeight.Bold)
        }
        if (label.isNotEmpty()) IslandText(label, 10.sp, FontWeight.Medium, White55)
    }
}

// =====================================================================================
// 4. FULL_INTERACTIVE_EXPANSION
// =====================================================================================

@Composable
fun FullContent(a: IslandActivity, lyricsOpen: Boolean) {
    when (a.kind) {
        ActivityKind.MEDIA -> MediaFull(a, lyricsOpen)
        ActivityKind.CALL -> CallFull(a)
        ActivityKind.NOTIFICATION -> NotificationFull(a)
        ActivityKind.BLUETOOTH -> BluetoothCard(a, big = true)
        else -> MediumContent(a)
    }
}

@Composable
fun CallFull(a: IslandActivity) {
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(a.icon, 54.dp, "call", GlassGreen, circle = true)
            Spacer(Modifier.width(14.dp))
            Column {
                IslandText(a.title, 19.sp, FontWeight.Bold)
                if (a.timerBaseMs > 0L) TimerText(a, 15.sp, GlassGreen, FontWeight.Medium)
                else IslandText(a.subtitle.ifEmpty { "Panggilan" }, 14.sp, FontWeight.Medium, GlassGreen)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            a.actions.take(3).forEach { act: ActivityAction ->
                PillButton(act.label, toneColor(act.tone), glyph = act.glyph) { act.run() }
            }
        }
    }
}

@Composable
fun NotificationFull(a: IslandActivity) {
    val ui = LocalIsland.current
    val accent = Color(a.accent)
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.Top) {
            AppIcon(a.icon, 42.dp, "notif", accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                IslandText(a.title, 15.sp, FontWeight.Bold)
                if (a.subtitle.isNotEmpty()) IslandText(a.subtitle, 11.sp, FontWeight.Medium, White55)
                Spacer(Modifier.height(4.dp))
                IslandText(a.body, 13.sp, FontWeight.Normal, Color.White.copy(alpha = 0.85f), maxLines = 3)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            a.actions.take(2).forEach { act ->
                PillButton(act.label, Color.White.copy(alpha = 0.2f)) { act.run() }
            }
            Spacer(Modifier.weight(1f))
            PillButton("Hapus", GlassRed.copy(alpha = 0.85f)) { ui.controller.dismiss(a.id) }
            PillButton("Buka", accent.copy(alpha = 0.9f)) { ui.onOpen(a) }
        }
    }
}

// =====================================================================================
// Unlock / Face / Fingerprint
// =====================================================================================

@Composable
fun BiometricRow(a: IslandActivity) {
    val ui = LocalIsland.current
    Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        BiometricGlyph(a.glyph, a.flag, 28.dp, ui.perf)
        Spacer(Modifier.width(10.dp))
        IslandText(
            when {
                a.flag -> "Terbuka"
                a.glyph == "fingerprint" -> "Memverifikasi sidik jari…"
                else -> "Memindai wajah…"
            },
            13.sp, FontWeight.SemiBold
        )
        Spacer(Modifier.weight(1f))
        AnimatedContent(targetState = a.flag, label = "lock") { unlocked ->
            Icon(
                glyphIcon(if (unlocked) "unlock" else "lock"),
                null,
                tint = if (unlocked) GlassGreen else Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun BiometricGlyph(kind: String, unlocked: Boolean, size: androidx.compose.ui.unit.Dp, perf: PerfProfile) {
    val t = rememberFrameTime(active = !unlocked, fps30 = perf.fps30)
    val col by animateColorAsState(if (unlocked) GlassGreen else FluidColors.AccentCyan, tween(300), label = "bio")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 2.2.dp.toPx()
            if (kind == "fingerprint") {
                for (k in 0 until 3) {
                    val ph = if (unlocked) 1f else (t.floatValue * 0.9f + k / 3f) % 1f
                    drawCircle(
                        color = col.copy(alpha = (1f - ph) * 0.75f),
                        radius = this.size.minDimension / 2f * (0.45f + 0.55f * ph),
                        style = Stroke(width = sw * (1f - ph) + 0.6f)
                    )
                }
            } else {
                val rot = if (unlocked) 0f else t.floatValue * 420f
                for (k in 0 until 3) {
                    drawArc(
                        color = col,
                        startAngle = rot + k * 120f,
                        sweepAngle = if (unlocked) 118f else 62f,
                        useCenter = false,
                        topLeft = Offset(sw, sw),
                        size = Size(this.size.width - 2 * sw, this.size.height - 2 * sw),
                        style = Stroke(sw, cap = StrokeCap.Round)
                    )
                }
            }
        }
        Icon(glyphIcon(if (kind == "fingerprint") "fingerprint" else "face"), null, tint = col, modifier = Modifier.size(size * 0.52f))
    }
}
