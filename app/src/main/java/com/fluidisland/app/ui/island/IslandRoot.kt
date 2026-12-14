package com.fluidisland.app.ui.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fluidisland.app.core.ActivityKind
import com.fluidisland.app.core.HapticKind
import com.fluidisland.app.core.IslandActivity
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandGeometry
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.IslandState
import com.fluidisland.app.core.PerfProfile
import com.fluidisland.app.core.TapAction
import com.fluidisland.app.core.accentOverride
import com.fluidisland.app.core.dampingRatio
import com.fluidisland.app.core.stiffness
import com.fluidisland.app.ui.fx.ParticleLayer
import com.fluidisland.app.ui.fx.TouchFxLayer
import com.fluidisland.app.ui.fx.TouchFxState
import com.fluidisland.app.ui.fx.applyMotionBlur
import com.fluidisland.app.ui.fx.blurAmount
import com.fluidisland.app.ui.fx.trackTouch
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private class RoundShape(val radiusPx: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = radiusPx.coerceAtMost(minOf(size.width, size.height) / 2f).coerceAtLeast(0f)
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
    }
}

private class LastHolder {
    var act: IslandActivity? = null
    val known = HashMap<String, IslandActivity>()
}

private data class SlotKey(val id: String, val state: IslandState, val lyrics: Boolean)

private fun Float.sgn() = if (this < 0f) -1f else 1f

/**
 * The whole island: morphing container (springs), liquid surface, particles, content slot, touch FX, gestures,
 * split dual-pill with metaball bridge, dismissal hint, and the auto-hide edge handle.
 * It fills the overlay window and draws the island at the top (portrait) or side (landscape).
 */
@Composable
fun IslandRoot(
    controller: IslandController,
    settings: IslandSettings,
    perf: PerfProfile,
    screenWidthDp: Float,
    landscape: Boolean,
    landscapeAtEnd: Boolean,
    autoHidden: Boolean,
    onOpen: (IslandActivity) -> Unit,
    onShade: () -> Unit,
    onEdgePeek: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by controller.state.collectAsState()
    val current by controller.current.collectAsState()
    val activities by controller.activities.collectAsState()
    val lyricsOpen by controller.lyricsOpen.collectAsState()
    val dens = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val holder = remember { LastHolder() }
    val settingsNow by rememberUpdatedState(settings)

    val cur = current
    if (cur != null) holder.act = cur
    for (a in activities) holder.known[a.id] = a
    if (holder.known.size > 48) holder.known.clear()
    val shownAct = cur ?: holder.act
    val visible = (cur != null || settings.showWhenIdle) && !autoHidden

    // ---------- morph springs ----------
    val target = IslandGeometry.target(state, shownAct, settings, screenWidthDp, landscape, lyricsOpen)
    val w = remember { Animatable(target.w) }
    val h = remember { Animatable(target.h) }
    val r = remember { Animatable(target.r) }
    val damp = settings.dampingRatio()
    val stiff = settings.stiffness()
    LaunchedEffect(target, damp, stiff) {
        val spec = spring<Float>(dampingRatio = damp, stiffness = stiff)
        launch { w.animateTo(target.w, spec) }
        launch { h.animateTo(target.h, spec) }
        launch { r.animateTo(target.r, spec) }
    }

    val mix = remember { Animatable(0f) }
    val glassTarget = if (state == IslandState.COMPACT_IDLE || state == IslandState.ACTION_DISMISSAL) 0f else 1f
    LaunchedEffect(glassTarget) { mix.animateTo(glassTarget, tween(420)) }

    val accentInt = settings.accentOverride(shownAct?.packageName).let { if (it != 0) it else shownAct?.accent ?: 0xFF00E5FF.toInt() }
    val accent by animateColorAsState(Color(accentInt), tween(500), label = "accent")

    // ---------- gesture + touch state ----------
    val dragX = remember { Animatable(0f) }
    val dragY = remember { Animatable(0f) }
    var dragVx by remember { mutableFloatStateOf(0f) }
    val pressScale = remember { Animatable(1f) }
    val touchFx = remember { TouchFxState() }
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { touchFx.tiltX to touchFx.tiltY }.collect { (tx, ty) ->
            val on = settingsNow.touchTilt
            launch { tiltX.animateTo(if (on) tx else 0f, spring(dampingRatio = 0.55f, stiffness = 260f)) }
            launch { tiltY.animateTo(if (on) ty else 0f, spring(dampingRatio = 0.55f, stiffness = 260f)) }
        }
    }

    val ui = remember(controller, settings, perf, onOpen, onShade) { IslandUi(controller, settings, perf, onOpen, onShade) }
    val motionOn = perf.motionBlur && settings.motionBlur

    // split dual-pill: secondary bubble + metaball gap
    val secondary = if (state == IslandState.COMPACT_IDLE) controller.secondaryOf(cur) else null
    val showSecondary = !landscape && settings.splitMode && visible && secondary != null
    val gap = remember { Animatable(-20f) }
    LaunchedEffect(showSecondary, cur?.id) {
        val overlap = -settings.compactHeightDp * 0.7f
        if (showSecondary) {
            gap.snapTo(overlap)
            gap.animateTo(IslandGeometry.SPLIT_GAP, spring(dampingRatio = 0.5f, stiffness = 220f))
        } else {
            gap.snapTo(overlap)
        }
    }

    val align = when {
        landscape && landscapeAtEnd -> Alignment.CenterEnd
        landscape -> Alignment.CenterStart
        else -> Alignment.TopCenter
    }

    CompositionLocalProvider(LocalIsland provides ui) {
        Box(modifier.fillMaxSize()) {

            // --- metaball bridge between pill and bubble ---
            if (showSecondary) {
                Canvas(Modifier.fillMaxSize()) {
                    val g = gap.value
                    val ch = settings.compactHeightDp * dens
                    val maxGap = 14f
                    if (g < maxGap) {
                        val k = (1f - (g / maxGap)).coerceIn(0f, 1f)
                        val cx = size.width / 2f
                        val pillRight = cx + w.value * dens / 2f
                        val x1 = pillRight - ch * 0.35f
                        val x2 = pillRight + g * dens + ch * 0.35f
                        val yc = ch / 2f
                        val edge = ch * 0.46f
                        val waist = edge * (0.25f + 0.75f * k * k)
                        val xm1 = x1 + (x2 - x1) * 0.35f
                        val xm2 = x1 + (x2 - x1) * 0.65f
                        val p = Path()
                        p.moveTo(x1, yc - edge)
                        p.cubicTo(xm1, yc - waist, xm2, yc - waist, x2, yc - edge)
                        p.lineTo(x2, yc + edge)
                        p.cubicTo(xm2, yc + waist, xm1, yc + waist, x1, yc + edge)
                        p.close()
                        drawPath(p, Color(0xFF050507).copy(alpha = 0.96f))
                    }
                }
            }

            // --- secondary bubble ---
            AnimatedVisibility(
                visible = showSecondary,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(((w.value / 2f + gap.value + settings.compactHeightDp / 2f) * dens).roundToInt(), 0) },
                enter = scaleIn(spring(dampingRatio = 0.55f, stiffness = 300f), initialScale = 0.2f) + fadeIn(),
                exit = scaleOut(tween(160), targetScale = 0.2f) + fadeOut(tween(120))
            ) {
                val sec = secondary ?: holder.known.values.firstOrNull()
                Box(
                    Modifier
                        .size(settings.compactHeightDp.dp)
                        .pressable { controller.swapWithSecondary() }
                        .clip(CircleShape)
                        .background(Color(0xFF050507).copy(alpha = 0.96f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (sec != null) {
                        AppIcon(sec.icon, (settings.compactHeightDp * 0.62f).dp, kindGlyph(sec), Color(sec.accent), circle = true)
                    }
                }
            }

            // --- dismissal hint ---
            val hintAlpha by animateFloatAsState(if (state == IslandState.ACTION_DISMISSAL) 1f else 0f, tween(180), label = "hint")
            if (hintAlpha > 0.01f && !landscape) {
                Text(
                    text = "←   Swipe to Dismiss   →",
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (target.h + 9f).dp)
                        .graphicsLayer { alpha = hintAlpha }
                )
            }

            // --- auto-hide edge handle ---
            if (autoHidden && cur != null) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 1.dp)
                        .size(width = 56.dp, height = 16.dp)
                        .pressable { onEdgePeek() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(width = 38.dp, height = 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.38f)))
                }
            }

            // --- the island ---
            AnimatedVisibility(
                visible = visible,
                modifier = Modifier.align(align),
                enter = scaleIn(spring(dampingRatio = 0.7f, stiffness = 260f), initialScale = 0.35f, transformOrigin = TransformOrigin(0.5f, 0f)) + fadeIn(tween(160)),
                exit = scaleOut(tween(200), targetScale = 0.35f, transformOrigin = TransformOrigin(0.5f, 0f)) + fadeOut(tween(160))
            ) {
                val vt = remember { VelocityTracker() }
                Box(
                    Modifier
                        .graphicsLayer {
                            val wv = w.value
                            val hv = h.value
                            translationX = dragX.value
                            translationY = dragY.value
                            val str = settingsNow.tiltStrength * 9f
                            rotationY = tiltX.value * str
                            rotationX = -tiltY.value * str
                            cameraDistance = 14f * density
                            scaleX = pressScale.value
                            scaleY = pressScale.value
                            val dismissFade = if (state == IslandState.ACTION_DISMISSAL || abs(dragX.value) > 8f * density) {
                                (1f - abs(dragX.value) / (size.width.coerceAtLeast(1f) * 3.2f)).coerceIn(0.25f, 1f)
                            } else 1f
                            alpha = dismissFade
                            clip = true
                            shape = RoundShape(r.value.coerceAtLeast(0f) * density)
                            if (motionOn) {
                                val vx = abs(w.velocity) * density * (if (wv > 0f) 1f else 0f) + abs(dragVx)
                                val vy = abs(h.velocity) * density * (if (hv > 0f) 1f else 0f)
                                applyMotionBlur(vx, vy, settingsNow.motionBlurIntensity)
                            } else {
                                renderEffect = null
                            }
                        }
                        .layout { measurable, _ ->
                            val wp = (w.value * dens).roundToInt().coerceAtLeast(1)
                            val hp = (h.value * dens).roundToInt().coerceAtLeast(1)
                            val placeable = measurable.measure(Constraints.fixed(wp, hp))
                            layout(wp, hp) { placeable.place(0, 0) }
                        }
                        .trackTouch { p ->
                            touchFx.onTouch(p, scope, w.value * dens, h.value * dens, settingsNow.touchRipple)
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    scope.launch { pressScale.animateTo(0.975f, spring(dampingRatio = 0.6f, stiffness = 500f)) }
                                    tryAwaitRelease()
                                    scope.launch { pressScale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 420f)) }
                                },
                                onTap = {
                                    val c = controller.current.value
                                    val st = controller.state.value
                                    if (c != null) {
                                        if (st == IslandState.COMPACT_IDLE || st == IslandState.ACTION_DISMISSAL) {
                                            when (settingsNow.tapAction) {
                                                TapAction.OPEN_APP -> onOpen(c)
                                                TapAction.EXPAND -> controller.userExpand()
                                                TapAction.SHADE -> onShade()
                                            }
                                        } else {
                                            onOpen(c)
                                        }
                                    }
                                },
                                onLongPress = {
                                    val st = controller.state.value
                                    if (st == IslandState.COMPACT_IDLE || st == IslandState.ACTION_DISMISSAL) controller.userExpand()
                                    else controller.stepExpand()
                                }
                            )
                        }
                        .pointerInput(landscape) {
                            var totalX = 0f
                            var totalY = 0f
                            var passed = false
                            var dismissMode = false
                            val thr = 56.dp.toPx()
                            detectDragGestures(
                                onDragStart = {
                                    totalX = 0f; totalY = 0f; passed = false; dismissMode = false
                                    vt.resetTracking()
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    vt.addPosition(change.uptimeMillis, change.position)
                                    dragVx = vt.calculateVelocity().x
                                    totalX += amount.x
                                    totalY += amount.y
                                    val horizontal = abs(totalX) > abs(totalY)
                                    val st = controller.state.value
                                    val cc = controller.current.value
                                    val multi = controller.activities.value.size > 1
                                    if (horizontal) {
                                        if (!dismissMode && abs(totalX) > 10.dp.toPx() && st == IslandState.COMPACT_IDLE &&
                                            (!multi || cc?.kind == ActivityKind.NOTIFICATION)
                                        ) {
                                            dismissMode = true
                                            controller.beginDismiss()
                                        }
                                        val compact = st == IslandState.COMPACT_IDLE || st == IslandState.ACTION_DISMISSAL
                                        val follow = when {
                                            dismissMode -> totalX
                                            compact -> (totalX * 0.35f).coerceIn(-22.dp.toPx(), 22.dp.toPx())
                                            cc?.kind?.dismissible == true -> totalX * 0.9f
                                            else -> (totalX * 0.25f).coerceIn(-18.dp.toPx(), 18.dp.toPx())
                                        }
                                        scope.launch { dragX.snapTo(follow) }
                                        val over = abs(totalX) > thr
                                        if (over && !passed) {
                                            passed = true
                                            controller.haptic(HapticKind.TICK)
                                        } else if (!over && passed) {
                                            passed = false
                                        }
                                    } else {
                                        val lim = 14.dp.toPx()
                                        scope.launch { dragY.snapTo((totalY * 0.25f).coerceIn(-lim, lim)) }
                                    }
                                },
                                onDragEnd = {
                                    val vx = vt.calculateVelocity().x
                                    val st = controller.state.value
                                    val cc = controller.current.value
                                    val horizontal = abs(totalX) > abs(totalY)
                                    val screenPx = screenWidthDp * dens
                                    val multi = controller.activities.value.size > 1
                                    scope.launch {
                                        dragVx = 0f
                                        if (horizontal && cc != null) {
                                            val go = abs(totalX) > thr || abs(vx) > 2200f
                                            val sign = (if (abs(totalX) > thr) totalX else vx).sgn()
                                            val compact = st == IslandState.COMPACT_IDLE || st == IslandState.ACTION_DISMISSAL
                                            when {
                                                go && compact && (dismissMode || !multi || cc.kind == ActivityKind.NOTIFICATION) -> {
                                                    dragX.animateTo(sign * screenPx, tween(190))
                                                    controller.dismiss(cc.id)
                                                    dragX.snapTo(0f)
                                                }
                                                go && compact && multi -> {
                                                    dragX.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 400f))
                                                    controller.cycle(if (sign < 0f) 1 else -1)
                                                }
                                                go && !compact && cc.kind.dismissible -> {
                                                    dragX.animateTo(sign * screenPx, tween(220))
                                                    controller.dismiss(cc.id)
                                                    dragX.snapTo(0f)
                                                }
                                                go && !compact && multi -> {
                                                    dragX.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 400f))
                                                    controller.cycle(if (sign < 0f) 1 else -1)
                                                }
                                                else -> {
                                                    if (dismissMode) controller.cancelDismiss()
                                                    dragX.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 380f))
                                                }
                                            }
                                        } else if (!horizontal) {
                                            if (totalY > thr * 0.8f) controller.stepExpand()
                                            else if (totalY < -thr * 0.8f) controller.collapse()
                                            dragY.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 400f))
                                            dragX.animateTo(0f, spring(stiffness = 400f))
                                        } else {
                                            dragX.animateTo(0f, spring(stiffness = 400f))
                                        }
                                    }
                                },
                                onDragCancel = {
                                    dragVx = 0f
                                    scope.launch {
                                        controller.cancelDismiss()
                                        dragX.animateTo(0f, spring(stiffness = 400f))
                                        dragY.animateTo(0f, spring(stiffness = 400f))
                                    }
                                }
                            )
                        }
                ) {
                    IslandSurface(
                        style = settings.style,
                        settings = settings,
                        perf = perf,
                        accent = accent,
                        radiusPx = { r.value.coerceAtLeast(0f) * dens },
                        glassMix = { mix.value },
                        touch = touchFx,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (perf.particles) {
                        ParticleLayer(
                            effect = settings.particle,
                            density = settings.particleDensity,
                            speed = settings.particleSpeed,
                            tint = if (settings.particleColor != 0) Color(settings.particleColor) else accent,
                            playing = controller.media.state.collectAsState().value.playing,
                            fps30 = perf.fps30,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    val slotKey = SlotKey(shownAct?.id ?: "", state, lyricsOpen)
                    AnimatedContent(
                        targetState = slotKey,
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = if (landscape) Alignment.CenterStart else Alignment.TopCenter,
                        transitionSpec = {
                            val dir = controller.cycleDir.value
                            val swap = initialState.id != targetState.id
                            val enter = if (swap) {
                                slideInHorizontally(tween(320)) { full -> full * dir / 3 } + fadeIn(tween(220, 60))
                            } else {
                                fadeIn(tween(240, 80)) + scaleIn(tween(280), initialScale = 0.94f)
                            }
                            val exit = if (swap) {
                                slideOutHorizontally(tween(260)) { full -> -full * dir / 3 } + fadeOut(tween(140))
                            } else {
                                fadeOut(tween(110))
                            }
                            ContentTransform(
                                targetContentEnter = enter,
                                initialContentExit = exit,
                                sizeTransform = SizeTransform(clip = false) { _, _ -> snap<IntSize>() }
                            )
                        },
                        label = "slot"
                    ) { k ->
                        val act = holder.known[k.id] ?: shownAct
                        if (act != null) {
                            val sz = IslandGeometry.target(k.state, act, settings, screenWidthDp, landscape, k.lyrics)
                            val blurT = transition.animateFloat(label = "cblur", transitionSpec = { tween(240) }) { s ->
                                if (s == EnterExitState.Visible) 0f else 10f
                            }
                            Box(
                                Modifier
                                    .requiredSize(sz.w.dp, sz.h.dp)
                                    .blurAmount(motionOn) { blurT.value * dens }
                            ) {
                                IslandContent(act, k.state, landscape, k.lyrics)
                            }
                        }
                    }

                    TouchFxLayer(
                        state = touchFx,
                        color = accent,
                        glowEnabled = settings.touchGlow,
                        rippleEnabled = settings.touchRipple,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

private fun kindGlyph(a: IslandActivity): String = when (a.kind) {
    ActivityKind.MEDIA -> "music"
    ActivityKind.CALL -> "call"
    ActivityKind.TIMER -> "timer"
    ActivityKind.NAVIGATION -> "nav"
    ActivityKind.CHARGING -> "bolt"
    ActivityKind.BLUETOOTH -> "headphones"
    else -> a.glyph.ifEmpty { "notif" }
}
