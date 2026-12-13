package com.fluidisland.app.ui.island

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.MediaUi
import com.fluidisland.app.core.PerfProfile
import com.fluidisland.app.ui.fx.rememberFrameTime
import com.fluidisland.app.ui.theme.FluidColors
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin

class IslandUi(
    val controller: IslandController,
    val settings: IslandSettings,
    val perf: PerfProfile,
    val onOpen: (IslandActivity) -> Unit,
    val onShade: () -> Unit
)

val LocalIsland = staticCompositionLocalOf<IslandUi> { error("IslandUi not provided") }

fun glyphIcon(name: String): ImageVector = when (name) {
    "volume" -> Icons.Rounded.VolumeUp
    "volume_off" -> Icons.Rounded.VolumeOff
    "brightness" -> Icons.Rounded.WbSunny
    "flashlight" -> Icons.Rounded.FlashlightOn
    "ringer_silent" -> Icons.Rounded.NotificationsOff
    "ringer_vibrate" -> Icons.Rounded.Vibration
    "ringer_normal" -> Icons.Rounded.NotificationsActive
    "dnd" -> Icons.Rounded.DoNotDisturbOn
    "vpn" -> Icons.Rounded.VpnKey
    "hotspot" -> Icons.Rounded.WifiTethering
    "record" -> Icons.Rounded.FiberManualRecord
    "mic" -> Icons.Rounded.Mic
    "camera" -> Icons.Rounded.Videocam
    "battery_low" -> Icons.Rounded.BatteryAlert
    "bolt" -> Icons.Rounded.FlashOn
    "undo" -> Icons.Rounded.Undo
    "clipboard" -> Icons.Rounded.ContentPaste
    "lock" -> Icons.Rounded.Lock
    "unlock" -> Icons.Rounded.LockOpen
    "face" -> Icons.Rounded.Face
    "fingerprint" -> Icons.Rounded.Fingerprint
    "headphones" -> Icons.Rounded.Headphones
    "bluetooth" -> Icons.Rounded.Bluetooth
    "timer" -> Icons.Rounded.Timer
    "nav" -> Icons.Rounded.Navigation
    "speed" -> Icons.Rounded.Speed
    "check" -> Icons.Rounded.Check
    "close" -> Icons.Rounded.Close
    "call" -> Icons.Rounded.Call
    "call_end" -> Icons.Rounded.CallEnd
    "cast" -> Icons.Rounded.Cast
    "music" -> Icons.Rounded.MusicNote
    "play" -> Icons.Rounded.PlayArrow
    "pause" -> Icons.Rounded.Pause
    "next" -> Icons.Rounded.SkipNext
    "prev" -> Icons.Rounded.SkipPrevious
    "share" -> Icons.Rounded.Share
    else -> Icons.Rounded.Notifications
}

fun Int.asColor(): Color = Color(this)

fun fmtClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Press feedback: a small spring scale, no ripple (ripples would draw outside the rounded island). */
fun Modifier.pressable(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "press"
    )
    this
        .graphicsLayer {
            scaleX = s
            scaleY = s
        }
        .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
}

@Composable
fun AppIcon(
    bitmap: Bitmap?,
    size: Dp,
    fallbackGlyph: String,
    tint: Color,
    modifier: Modifier = Modifier,
    circle: Boolean = false
) {
    val shape = if (circle) CircleShape else RoundedCornerShape(size * 0.27f)
    val img = remember(bitmap) { bitmap?.asImageBitmap() }
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(if (img == null) tint.copy(alpha = 0.22f) else Color.Transparent),
        contentAlignment = Alignment.Center
    ) {
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(glyphIcon(fallbackGlyph), contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.58f))
        }
    }
}

@Composable
fun GlyphBadge(glyph: String, tint: Color, bg: Color, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Icon(glyphIcon(glyph), contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.56f))
    }
}

@Composable
fun RoundButton(
    glyph: String,
    size: Dp,
    bg: Color,
    tint: Color = Color.White,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier
            .size(size)
            .pressable(onClick = onClick)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(glyphIcon(glyph), contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.54f))
    }
}

@Composable
fun PillButton(label: String, bg: Color, modifier: Modifier = Modifier, glyph: String = "", onClick: () -> Unit) {
    Box(
        modifier
            .pressable(onClick = onClick)
            .clip(RoundedCornerShape(50))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (glyph.isNotEmpty()) {
                Icon(glyphIcon(glyph), null, tint = Color.White, modifier = Modifier.size(15.dp))
                Spacer(Modifier.size(5.dp))
            }
            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
fun IslandText(
    text: String,
    size: TextUnit = 14.sp,
    weight: FontWeight = FontWeight.Medium,
    color: Color = Color.White,
    modifier: Modifier = Modifier,
    maxLines: Int = 1
) {
    Text(
        text = text,
        color = color,
        fontSize = size,
        fontWeight = weight,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** Animated audio visualizer bars. Capped to 30 fps in Performance Mode. */
@Composable
fun AudioBars(playing: Boolean, color: Color, perf: PerfProfile, modifier: Modifier = Modifier, bars: Int = 4) {
    val t = rememberFrameTime(active = playing, fps30 = perf.fps30)
    Canvas(modifier.size((bars * 4 + (bars - 1) * 2).dp, 16.dp)) {
        val bw = 3.dp.toPx()
        val gap = 2.dp.toPx()
        for (i in 0 until bars) {
            val k = if (playing) 0.28f + 0.72f * abs(sin(t.floatValue * (3.1f + i * 1.37f) + i * 1.9f)) else 0.22f
            val hh = size.height * k
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (bw + gap), (size.height - hh) / 2f),
                size = Size(bw, hh),
                cornerRadius = CornerRadius(bw / 2f)
            )
        }
    }
}

/** Running timer text for TIMER/CALL activities. */
@Composable
fun TimerText(
    a: IslandActivity,
    size: TextUnit,
    color: Color,
    weight: FontWeight = FontWeight.SemiBold,
    modifier: Modifier = Modifier
) {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(a.timerPaused, a.timerBaseMs, a.timerCountDown) {
        while (!a.timerPaused) {
            now.longValue = SystemClock.elapsedRealtime()
            delay(250)
        }
    }
    val ms = when {
        a.timerPaused -> a.timerFrozenMs
        a.timerCountDown -> a.timerBaseMs - now.longValue
        else -> now.longValue - a.timerBaseMs
    }
    Text(
        text = fmtClock(ms),
        color = color,
        fontSize = size,
        fontWeight = weight,
        maxLines = 1,
        modifier = modifier
    )
}

/** Live playback position, ticking only while playing. */
@Composable
fun rememberLivePosition(ui: MediaUi): LongState {
    val pos = remember { mutableLongStateOf(ui.livePosition(SystemClock.elapsedRealtime())) }
    LaunchedEffect(ui.playing, ui.positionMs, ui.positionAtElapsed, ui.durationMs, ui.speed) {
        pos.longValue = ui.livePosition(SystemClock.elapsedRealtime())
        while (ui.playing) {
            delay(80)
            pos.longValue = ui.livePosition(SystemClock.elapsedRealtime())
        }
    }
    return pos
}

@Composable
fun ProgressTrack(progress: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 5.dp) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), spring(stiffness = Spring.StiffnessLow), label = "prog")
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(Color.White.copy(alpha = 0.18f), cornerRadius = r)
        if (p > 0f) {
            drawRoundRect(color, size = Size(size.width * p, size.height), cornerRadius = r)
        }
    }
}

val CapRound = StrokeCap.Round
val GlassGreen = FluidColors.ActiveGreen
val GlassRed = FluidColors.AlertRed
val GlassAmber = FluidColors.AlertAmber
