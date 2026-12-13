package com.fluidisland.app.ui.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.IslandState
import com.fluidisland.app.core.perfProfile
import com.fluidisland.app.ui.island.IslandRoot
import com.fluidisland.app.ui.theme.FluidColors
import kotlin.math.min

/**
 * A fake phone screen with the real [IslandRoot] on top of it. It runs the very same composable, springs, shaders
 * and gestures as the overlay, so what you tune in the dashboard is exactly what you get on the real screen.
 *
 * In landscape the mock is laid out at a virtual 700 x 320 dp and scaled down to fit, so the side-capsule layout
 * is shown at its true proportions.
 */
@Composable
fun PreviewPanel(
    controller: IslandController,
    settings: IslandSettings,
    modifier: Modifier = Modifier,
    height: Dp = 220.dp,
    landscape: Boolean = false,
    onOpen: (IslandActivity) -> Unit = {}
) {
    val ctx = LocalContext.current
    val perf = remember(settings) { settings.perfProfile(ctx) }
    val state by controller.state.collectAsState()

    // Mirrors the Shizuku feature: while the island is expanded the status bar icons fade away.
    val expanded = state != IslandState.COMPACT_IDLE && state != IslandState.ACTION_DISMISSAL
    val clockGone = settings.shizukuStatusBar && settings.statusHideClock && expanded
    val iconsGone = settings.shizukuStatusBar && settings.statusHideIcons && expanded
    val clockAlpha by animateFloatAsState(if (clockGone) 0f else 1f, tween(180), label = "clock")
    val iconAlpha by animateFloatAsState(if (iconsGone) 0f else 1f, tween(180), label = "icons")

    val shape = RoundedCornerShape(30.dp)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(height),
        contentAlignment = Alignment.Center
    ) {
        val vw = if (landscape) 700f else maxWidth.value
        val vh = if (landscape) 320f else maxHeight.value
        val scale = if (landscape) min(maxWidth.value / vw, maxHeight.value / vh) else 1f

        Box(
            Modifier
                .requiredSize(vw.dp, vh.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF101B33), Color(0xFF2A1B4D), Color(0xFF0A0E1A))
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
        ) {
            // wallpaper blobs so the glass has something colourful behind it
            Canvas(Modifier.fillMaxSize()) {
                fun blob(cx: Float, cy: Float, r: Float, c: Color) {
                    drawCircle(
                        brush = Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(cx, cy), radius = r),
                        radius = r,
                        center = Offset(cx, cy)
                    )
                }
                blob(size.width * 0.18f, size.height * 0.25f, size.width * 0.55f, FluidColors.AccentCyan.copy(alpha = 0.30f))
                blob(size.width * 0.85f, size.height * 0.70f, size.width * 0.60f, Color(0xFFFF4D9D).copy(alpha = 0.26f))
                blob(size.width * 0.55f, size.height * 1.00f, size.width * 0.50f, FluidColors.AlertAmber.copy(alpha = 0.20f))
            }

            // fake status bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "9:41",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.graphicsLayer { alpha = clockAlpha }
                )
                Canvas(
                    Modifier
                        .size(width = 58.dp, height = 12.dp)
                        .graphicsLayer { alpha = iconAlpha }
                ) {
                    val h = size.height
                    // signal bars
                    for (i in 0 until 4) {
                        val bh = h * (0.35f + 0.22f * i)
                        drawRoundRect(
                            Color.White,
                            topLeft = Offset(i * 5.dp.toPx(), h - bh),
                            size = Size(3.dp.toPx(), bh),
                            cornerRadius = CornerRadius(1.dp.toPx())
                        )
                    }
                    // wifi dot
                    drawCircle(Color.White, radius = 3.dp.toPx(), center = Offset(28.dp.toPx(), h / 2f))
                    // battery
                    drawRoundRect(
                        Color.White.copy(alpha = 0.45f),
                        topLeft = Offset(36.dp.toPx(), 1.dp.toPx()),
                        size = Size(20.dp.toPx(), h - 2.dp.toPx()),
                        cornerRadius = CornerRadius(3.dp.toPx())
                    )
                    drawRoundRect(
                        Color.White,
                        topLeft = Offset(37.5f.dp.toPx(), 2.5f.dp.toPx()),
                        size = Size(13.dp.toPx(), h - 5.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx())
                    )
                }
            }

            // punch-hole camera (fixed on the glass, the island sits on top of it)
            val hole = 11.dp
            val holeMod = if (landscape) {
                Modifier.align(Alignment.CenterStart).padding(start = ((settings.compactHeightDp + 4f) / 2f - 5.5f).dp)
            } else {
                Modifier.align(Alignment.TopCenter).padding(top = (settings.compactHeightDp / 2f - 5.5f).dp)
            }
            Box(holeMod.size(hole).clip(CircleShape).background(Color.Black))

            // the island itself
            Box(
                Modifier
                    .fillMaxSize()
                    .offset(x = settings.offsetXDp.dp, y = settings.offsetYDp.dp)
            ) {
                IslandRoot(
                    controller = controller,
                    settings = settings,
                    perf = perf,
                    screenWidthDp = vw,
                    landscape = landscape,
                    landscapeAtEnd = false,
                    autoHidden = false,
                    onOpen = onOpen,
                    onShade = {},
                    onEdgePeek = {}
                )
            }
        }
    }
}
