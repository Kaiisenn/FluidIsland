package com.fluidisland.app.ui.island

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.LrcLine
import com.fluidisland.app.core.LyricsStatus
import com.fluidisland.app.core.PerfProfile
import kotlin.math.abs

@Composable
fun Scrubber(
    progress: Float,
    color: Color,
    enabled: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val shown = (dragFrac ?: progress).coerceIn(0f, 1f)
    val thumbScale by animateFloatAsState(if (dragFrac != null) 1.35f else 1f, spring(stiffness = 500f), label = "thumb")
    Box(
        modifier
            .height(22.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled) {
                if (enabled) detectTapGestures { off -> onSeek((off.x / widthPx).coerceIn(0f, 1f)) }
            }
            .pointerInput(enabled) {
                if (enabled) detectHorizontalDragGestures(
                    onDragStart = { off -> dragFrac = (off.x / widthPx).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragFrac?.let(onSeek)
                        dragFrac = null
                    },
                    onDragCancel = { dragFrac = null },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFrac = (change.position.x / widthPx).coerceIn(0f, 1f)
                    }
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val trackH = 5.dp.toPx()
            val cy = size.height / 2f
            val r = CornerRadius(trackH / 2f)
            drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(0f, cy - trackH / 2f), Size(size.width, trackH), r)
            drawRoundRect(color, Offset(0f, cy - trackH / 2f), Size(size.width * shown, trackH), r)
            if (enabled) {
                drawCircle(Color.White, radius = 5.5.dp.toPx() * thumbScale, center = Offset(size.width * shown, cy))
            }
        }
    }
}

@Composable
fun LyricsView(
    lines: List<LrcLine>,
    status: LyricsStatus,
    positionMs: Long,
    accent: Color,
    perf: PerfProfile,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (lines.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            IslandText(
                when (status) {
                    LyricsStatus.LOADING -> "Mencari lirik…"
                    LyricsStatus.NOT_FOUND -> "Lirik tidak ditemukan untuk lagu ini"
                    else -> "Lirik belum tersedia"
                },
                13.sp, FontWeight.Medium, Color.White.copy(alpha = 0.6f)
            )
        }
        return
    }
    var idx = 0
    for (i in lines.indices) {
        if (lines[i].timeMs <= positionMs + 120) idx = i else break
    }
    val listState = rememberLazyListState()
    LaunchedEffect(idx, lines.size) {
        val vh = listState.layoutInfo.viewportSize.height
        listState.animateScrollToItem(idx, -(vh * 0.30f).toInt())
    }
    LazyColumn(
        modifier,
        state = listState,
        contentPadding = PaddingValues(top = 6.dp, bottom = 90.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(lines) { i, line ->
            val dist = abs(i - idx)
            val active = dist == 0
            val alpha by animateFloatAsState(
                if (active) 1f else (0.55f - 0.1f * dist).coerceAtLeast(0.18f),
                spring(stiffness = 220f), label = "la"
            )
            val scale by animateFloatAsState(if (active) 1f else 0.86f, spring(dampingRatio = 0.8f, stiffness = 260f), label = "ls")
            val blurDp by animateFloatAsState(
                if (active || perf.low) 0f else (dist * 1.3f).coerceAtMost(4f),
                spring(stiffness = 220f), label = "lb"
            )
            Text(
                text = line.text.ifBlank { "♪" },
                style = TextStyle(
                    color = if (active) Color.White else Color.White.copy(alpha = alpha),
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    shadow = if (active) Shadow(accent.copy(alpha = 0.85f), Offset.Zero, 22f) else null
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .blur(blurDp.dp)
                    .clickable { onSeek(line.timeMs) }
                    .padding(end = 8.dp)
            )
        }
    }
}

@Composable
fun MediaFull(act: IslandActivity, lyricsOpen: Boolean) {
    val ui = LocalIsland.current
    val media = ui.controller.media
    val m by media.state.collectAsState()
    val pos = rememberLivePosition(m)
    val accent = Color(m.accent)
    val transport = media.transport
    val canLyrics = ui.settings.modLyrics

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(m.art, 50.dp, "music", accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                IslandText(m.title.ifEmpty { act.title }, 16.sp, FontWeight.Bold, accent.lighten())
                IslandText(m.artist.ifEmpty { act.subtitle }, 14.sp, FontWeight.Medium, Color.White.copy(alpha = 0.92f))
                IslandText(m.album, 12.sp, FontWeight.Normal, Color.White.copy(alpha = 0.55f))
            }
            AudioBars(m.playing, accent.lighten(), ui.perf, bars = 5)
        }
        if (lyricsOpen) {
            LyricsView(
                lines = m.lyrics,
                status = m.lyricsStatus,
                positionMs = pos.longValue,
                accent = accent,
                perf = ui.perf,
                onSeek = { transport?.seekTo(it) },
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)
            )
        } else {
            Spacer(Modifier.height(10.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IslandText(fmtClock(pos.longValue), 11.sp, FontWeight.Medium, Color.White.copy(alpha = 0.6f))
            Scrubber(
                progress = if (m.durationMs > 0) pos.longValue.toFloat() / m.durationMs else 0f,
                color = Color.White.copy(alpha = 0.92f),
                enabled = m.durationMs > 0,
                onSeek = { f -> transport?.seekTo((f * m.durationMs).toLong()) },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            )
            IslandText("-" + fmtClock((m.durationMs - pos.longValue).coerceAtLeast(0L)), 11.sp, FontWeight.Medium, Color.White.copy(alpha = 0.6f))
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // output switcher badge
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                Row(
                    Modifier
                        .pressable { transport?.openOutputSwitcher() }
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(glyphIcon(if (m.outputKind == 1) "headphones" else "cast"), null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    IslandText(m.output, 11.sp, FontWeight.Medium, Color.White, Modifier.width(52.dp))
                }
            }
            RoundButton("prev", 42.dp, Color.Transparent) { transport?.previous() }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .size(52.dp)
                    .pressable { if (m.playing) transport?.pause() else transport?.play() }
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.95f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(glyphIcon(if (m.playing) "pause" else "play"), null, tint = Color.Black, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(6.dp))
            RoundButton("next", 42.dp, Color.Transparent) { transport?.next() }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (canLyrics) {
                    Box(
                        Modifier
                            .pressable { ui.controller.setLyricsOpen(!lyricsOpen) }
                            .clip(RoundedCornerShape(50))
                            .background(if (lyricsOpen) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        IslandText("Lirik", 12.sp, FontWeight.SemiBold, Color.White)
                    }
                }
            }
        }
    }
}

/** Brightens a colour so it stays legible on top of dark glass. */
fun Color.lighten(amount: Float = 0.45f): Color = Color(
    red = red + (1f - red) * amount,
    green = green + (1f - green) * amount,
    blue = blue + (1f - blue) * amount,
    alpha = alpha
)
