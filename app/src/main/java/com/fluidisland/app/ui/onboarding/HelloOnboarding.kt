package com.fluidisland.app.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.fluidisland.app.core.PermId
import com.fluidisland.app.core.Permissions
import com.fluidisland.app.service.IslandService
import com.fluidisland.app.shizuku.ShizukuStatusBarController
import com.fluidisland.app.ui.common.AuroraBackground
import com.fluidisland.app.ui.common.Badge
import com.fluidisland.app.ui.common.glass
import com.fluidisland.app.ui.theme.FluidColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// =====================================================================================
// The cursive "Hello": hand-built Bezier strokes (viewBox 840 x 380), drawn pen-like.
// =====================================================================================

private object InkHello {
    const val VW = 840f
    const val VH = 380f
    const val BASE = 15f

    private const val H1 = "M84,306 C90,222 108,132 134,76 C146,50 174,54 168,92 C160,142 126,232 102,306"
    private const val H2 =
        "M214,306 C220,222 238,132 264,76 C276,50 304,54 298,92 C290,142 256,232 232,306 C246,318 262,296 286,268"
    private const val H3 = "M98,214 C150,192 212,206 268,184"
    private const val ELLO =
        "M286,268 C322,252 360,226 352,200 C344,178 306,192 304,230 C302,270 338,286 374,264 " +
            "C406,244 418,132 438,64 C448,34 476,42 468,80 C458,124 432,238 452,274 C464,294 498,280 522,252 " +
            "C548,220 548,116 570,62 C580,34 608,44 600,82 C590,126 564,240 584,276 C596,296 628,282 650,258 " +
            "C662,246 686,228 676,206 C666,186 630,202 628,234 C626,272 672,288 712,246 C734,224 760,222 774,234"

    class Stroke(val path: Path, val measure: PathMeasure, val len: Float, val xs: FloatArray, val ys: FloatArray, val ws: FloatArray)

    class Ink(val strokes: List<Stroke>, val gap: Float, val total: Float)

    fun build(): Ink {
        val strokes = ArrayList<Stroke>()
        // pen order: first stem, second stem with its swash into "ello", the word itself, last the crossbar
        for (d in listOf(H1, H2, ELLO, H3)) {
            val path = PathParser().parsePathString(d).toPath()
            val pm = PathMeasure()
            pm.setPath(path, false)
            val len = pm.length
            val n = max(2, ceil(len / 4f).toInt())
            val xs = FloatArray(n + 1)
            val ys = FloatArray(n + 1)
            val raw = FloatArray(n + 1)
            val nib = (-40.0 * PI / 180.0).toFloat() // broad-nib angle → thick down-strokes, thin up-strokes
            for (i in 0..n) {
                val dist = len * i / n
                val p = pm.getPosition(dist)
                val tg = pm.getTangent(dist)
                xs[i] = p.x
                ys[i] = p.y
                val ang = atan2(tg.y, tg.x)
                raw[i] = BASE * (0.38f + 0.62f * abs(sin(ang - nib)))
            }
            // smooth the pen width so the thickness changes like ink, not like steps
            var ws = raw
            repeat(3) {
                val out = FloatArray(n + 1)
                for (i in 0..n) {
                    var sum = 0f
                    var c = 0
                    for (k in -3..3) {
                        val j = i + k
                        if (j in 0..n) {
                            sum += ws[j]
                            c++
                        }
                    }
                    out[i] = sum / c
                }
                ws = out
            }
            strokes.add(Stroke(path, pm, len, xs, ys, ws))
        }
        var total = 0f
        for (s in strokes) total += s.len
        val gap = 26f
        total += gap * (strokes.size - 1)
        return Ink(strokes, gap, total)
    }
}

@Composable
private fun HelloCanvas(ink: InkHello.Ink, progress: Float, pop: Float, tip: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = (size.width * 0.84f) / InkHello.VW
        val ox = (size.width - InkHello.VW * s) / 2f
        val oy = (size.height - InkHello.VH * s) / 2f
        withTransform({
            scale(pop, pop, Offset(size.width / 2f, size.height / 2f))
            translate(ox, oy)
            scale(s, s, Offset.Zero)
        }) {
            var budget = progress * ink.total
            var tipPos: Offset? = null
            for (st in ink.strokes) {
                if (budget <= 0f) break
                val d = min(budget, st.len)
                val k = ((d / st.len) * (st.xs.size - 1)).toInt().coerceIn(1, st.xs.size - 1)

                val seg = Path()
                st.measure.getSegment(0f, d, seg, true)
                drawPath(seg, Color.White.copy(alpha = 0.10f), style = Stroke(InkHello.BASE * 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(seg, Color.White.copy(alpha = 0.20f), style = Stroke(InkHello.BASE * 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                for (j in 0 until k) {
                    drawLine(
                        color = Color.White,
                        start = Offset(st.xs[j], st.ys[j]),
                        end = Offset(st.xs[j + 1], st.ys[j + 1]),
                        strokeWidth = st.ws[j],
                        cap = StrokeCap.Round
                    )
                }
                tipPos = Offset(st.xs[k], st.ys[k])
                budget -= st.len + ink.gap
            }
            val tp = tipPos
            if (tp != null && tip > 0.01f) {
                val r = 40f
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.95f * tip), Color(0xFFB2FFF6).copy(alpha = 0.45f * tip), Color.Transparent),
                        center = tp,
                        radius = r
                    ),
                    radius = r,
                    center = tp
                )
                drawCircle(Color.White.copy(alpha = tip), radius = InkHello.BASE * 0.55f, center = tp)
            }
        }
    }
}

// =====================================================================================
// Permission cards
// =====================================================================================

private enum class Level { REQUIRED, RECOMMENDED, OPTIONAL }

private class PermCard(val id: PermId, val icon: ImageVector, val title: String, val desc: String, val level: Level)

private fun cards(): List<PermCard> {
    val list = ArrayList<PermCard>()
    list.add(PermCard(PermId.ACCESSIBILITY, Icons.Rounded.Accessibility, "Layanan aksesibilitas", "Menggambar island DI ATAS status bar & layar kunci sehingga bisa disentuh, tahu aplikasi yang terbuka (auto-hide game/video), dan membuka panel notifikasi. Tidak membaca isi layar.", Level.REQUIRED))
    list.add(PermCard(PermId.NOTIFICATION_ACCESS, Icons.Rounded.Notifications, "Akses notifikasi", "Membaca notifikasi, panggilan, navigasi, timer dan sesi musik (lirik sinkron).", Level.REQUIRED))
    list.add(PermCard(PermId.OVERLAY, Icons.Rounded.Layers, "Tampil di atas aplikasi lain", "Cadangan bila layanan aksesibilitas mati (island jadi overlay biasa dan tidak bisa disentuh di area status bar).", Level.OPTIONAL))
    if (Build.VERSION.SDK_INT >= 33) {
        list.add(PermCard(PermId.POST_NOTIFICATIONS, Icons.Rounded.NotificationsActive, "Kirim notifikasi", "Notifikasi kecil \"Fluid Island berjalan\" supaya sistem tidak mematikan layanan.", Level.REQUIRED))
    }
    if (Build.VERSION.SDK_INT >= 31) {
        list.add(PermCard(PermId.BLUETOOTH, Icons.Rounded.Bluetooth, "Bluetooth", "Popup earbuds / TWS saat terhubung (nama perangkat dan baterai bila tersedia).", Level.REQUIRED))
    }
    list.add(PermCard(PermId.BATTERY, Icons.Rounded.BatteryChargingFull, "Abaikan optimasi baterai", "Mencegah HP mematikan island di latar belakang.", Level.RECOMMENDED))
    list.add(PermCard(PermId.SHIZUKU, Icons.Rounded.AdminPanelSettings, "Otorisasi Shizuku", "Opsional: status bar ikut menyingkir saat island melebar (jam & ikon tidak bertabrakan).", Level.OPTIONAL))
    return list
}

// =====================================================================================
// Onboarding flow
// =====================================================================================

@Composable
fun HelloOnboarding(onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val ink = remember { InkHello.build() }

    val draw = remember { Animatable(0f) }
    val pop = remember { Animatable(1f) }
    val tipFade = remember { Animatable(1f) }
    val m1 = remember { Animatable(0f) }   // Hello card → centre pill
    val m2 = remember { Animatable(0f) }   // pill → top header
    val panel = remember { Animatable(0f) }
    val dock = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    var revealed by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var leaving by remember { mutableStateOf(false) }
    var btnCenter by remember { mutableStateOf(Offset.Zero) }

    val perms = remember { cards() }

    LaunchedEffect(Unit) {
        draw.animateTo(1f, tween(3600, easing = CubicBezierEasing(0.42f, 0.0f, 0.30f, 1.0f)))
        tipFade.animateTo(0f, tween(300))
        pop.snapTo(1.07f)
        pop.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 260f))
        delay(380)
        m1.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 140f))
        m2.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 120f))
        panel.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 140f))
    }
    LaunchedEffect(panel.value > 0.15f) {
        if (panel.value > 0.15f) {
            for (i in 1..perms.size + 2) {
                delay(90)
                revealed = i
            }
            dock.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 160f))
        }
    }

    // real-time permission status: every resume + a light poll
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1200)
            tick++
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    val granted = remember(tick) { perms.associate { it.id to Permissions.granted(ctx, it.id) } }
    val readyCount = granted.values.count { it }
    val essentialOk = remember(tick) { Permissions.essentialMissing(ctx).isEmpty() }

    // as soon as the essentials are in, bring the island up so the user can already see it work
    LaunchedEffect(essentialOk) {
        if (essentialOk) IslandService.start(ctx)
    }

    fun go(id: PermId) {
        try {
            when (id) {
                PermId.OVERLAY -> ctx.startActivity(Permissions.overlayIntent(ctx))
                PermId.NOTIFICATION_ACCESS -> ctx.startActivity(Permissions.notificationAccessIntent())
                PermId.ACCESSIBILITY -> ctx.startActivity(Permissions.accessibilityIntent())
                PermId.POST_NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                PermId.BLUETOOTH -> if (Build.VERSION.SDK_INT >= 31) btLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                PermId.BATTERY -> ctx.startActivity(Permissions.batteryIntent(ctx))
                PermId.SHIZUKU -> {
                    if (Permissions.shizukuBinder()) {
                        ShizukuStatusBarController.requestPermission()
                    } else {
                        Permissions.shizukuAppIntent(ctx)?.let { ctx.startActivity(it) }
                    }
                }
            }
        } catch (e: Exception) {
            try {
                ctx.startActivity(Permissions.appDetailsIntent(ctx))
            } catch (e2: Exception) {
                // nothing else to try
            }
        }
    }

    // gradient adapts a little to the device accent on Android 12+
    val cyanA = Color(0xFF22F7DC)
    val cyanB = Color(0xFF00B4F0)
    val accent = if (Build.VERSION.SDK_INT >= 31) {
        try {
            lerp(cyanB, dynamicDarkColorScheme(ctx).primary, 0.30f)
        } catch (e: Exception) {
            cyanB
        }
    } else {
        cyanB
    }
    val backdrop = Brush.linearGradient(listOf(cyanA, accent, Color(0xFF2979FF).copy(alpha = 0.9f)))

    LaunchedEffect(leaving) {
        if (leaving) {
            exit.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
            onFinish()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = maxWidth
        val screenH = maxHeight
        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        AuroraBackground(dim = 0.18f * m2.value)

        // ---- the morphing card: Hello backdrop → pill → header ----
        val pillW = 210.dp
        val pillH = 64.dp
        val headW: Dp = min(screenW.value - 40f, 340f).dp
        val headH = 72.dp
        val a = m1.value
        val b = m2.value
        val cardW = lerp(lerp(screenW, pillW, a), headW, b)
        val cardH = lerp(lerp(screenH, pillH, a), headH, b)
        val cardY = lerp(lerp(0.dp, (screenH - pillH) / 2f, a), topInset + 14.dp, b)
        val radius = lerp(lerp(0.dp, 32.dp, a), 36.dp, b)
        val shape = RoundedCornerShape(radius)

        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = cardY)
                .size(cardW, cardH.coerceAtLeast(1.dp))
                .clip(shape)
        ) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - a * 0.95f).coerceIn(0f, 1f) }.background(backdrop))
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = a.coerceIn(0f, 1f) }
                    .background(Color(0xFF0B0F14).copy(alpha = 0.78f))
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = b.coerceIn(0f, 1f) }
                    .glass(shape, fill = 0.05f, rim = 0.30f)
            )
            // header text
            Column(
                Modifier.fillMaxSize().graphicsLayer { alpha = ((b - 0.35f) / 0.65f).coerceIn(0f, 1f) },
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Judul, Guide, & Setup", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text("Fluid Island", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }

        // ---- cursive Hello, fading away as the card collapses ----
        HelloCanvas(
            ink = ink,
            progress = draw.value,
            pop = pop.value,
            tip = tipFade.value,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = (1f - a * 1.7f).coerceIn(0f, 1f)
                    val sc = 1f - 0.45f * a
                    scaleX = sc
                    scaleY = sc
                }
        )

        // ---- middle glass panel with the permission checklist ----
        val panelTop = topInset + 14.dp + headH + 16.dp
        val panelBottom = bottomInset + 14.dp + 76.dp + 14.dp
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = panelTop, bottom = panelBottom, start = 16.dp, end = 16.dp)
                .fillMaxSize()
                .graphicsLayer {
                    alpha = panel.value.coerceIn(0f, 1f)
                    val sc = 0.94f + 0.06f * panel.value
                    scaleX = sc
                    scaleY = sc
                    translationY = (1f - panel.value) * 40.dp.toPx()
                }
                .glass(RoundedCornerShape(32.dp), fill = 0.06f, rim = 0.22f)
        ) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Menu setup yang diperlukan untuk diaktifkan",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                perms.forEachIndexed { i, p ->
                    PermissionRow(p, granted[p.id] == true, visible = revealed > i) { go(p.id) }
                }
                RestrictedHint(visible = revealed > perms.size) {
                    try {
                        ctx.startActivity(Permissions.appDetailsIntent(ctx))
                    } catch (e: Exception) {
                        // ignore
                    }
                }
            }
        }

        // ---- bottom dock with the circular → button ----
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomInset + 14.dp, start = 18.dp, end = 18.dp)
                .fillMaxWidth()
                .height(76.dp)
                .graphicsLayer {
                    alpha = dock.value.coerceIn(0f, 1f)
                    translationY = (1f - dock.value) * 110.dp.toPx()
                }
                .glass(RoundedCornerShape(38.dp), fill = 0.10f, rim = 0.28f)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("$readyCount/${perms.size} siap", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (essentialOk) "Semua izin inti aktif — lanjut ke dashboard" else "Aktifkan yang berlabel Required agar island jalan",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 12.sp,
                        lineHeight = 15.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                val press = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .size(56.dp)
                        .onGloballyPositioned { btnCenter = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(cyanA, cyanB)))
                        .clickable(interactionSource = press, indication = null) {
                            if (!leaving) leaving = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Lanjut", tint = Color.Black, modifier = Modifier.size(28.dp))
                }
            }
        }

        // ---- shared-element style exit: the button grows into the dashboard backdrop ----
        if (exit.value > 0.001f) {
            val e = exit.value
            Canvas(Modifier.fillMaxSize()) {
                val maxR = hypot(size.width, size.height)
                val r = 28.dp.toPx() + (maxR - 28.dp.toPx()) * e
                drawCircle(FluidColors.Bg.copy(alpha = min(1f, e * 1.6f)), radius = r, center = btnCenter)
                drawCircle(
                    brush = Brush.radialGradient(listOf(cyanA.copy(alpha = 0.55f * (1f - e)), Color.Transparent), center = btnCenter, radius = r),
                    radius = r,
                    center = btnCenter
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(p: PermCard, granted: Boolean, visible: Boolean, onClick: () -> Unit) {
    val a by animateFloatAsState(if (visible) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 200f), label = "row")
    val check by animateFloatAsState(if (granted) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 260f), label = "check")
    val tint = if (granted) FluidColors.ActiveGreen else when (p.level) {
        Level.REQUIRED -> FluidColors.AlertAmber
        Level.RECOMMENDED -> FluidColors.AccentCyan
        Level.OPTIONAL -> Color.White.copy(alpha = 0.6f)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = a
                translationY = (1f - a) * 36.dp.toPx()
                val sc = 0.96f + 0.04f * a
                scaleX = sc
                scaleY = sc
            }
            .glass(RoundedCornerShape(22.dp), fill = 0.06f, rim = 0.16f)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(if (granted) Icons.Rounded.Check else p.icon, null, tint = tint, modifier = Modifier.size(22.dp).graphicsLayer { scaleX = 0.8f + 0.2f * check; scaleY = 0.8f + 0.2f * check })
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(p.desc, color = Color.White.copy(alpha = 0.58f), fontSize = 11.5.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(8.dp))
        Badge(
            when {
                granted -> "Granted"
                p.level == Level.REQUIRED -> "Required"
                p.level == Level.RECOMMENDED -> "Disarankan"
                else -> "Opsional"
            },
            tint
        )
    }
}

@Composable
private fun RestrictedHint(visible: Boolean, onOpen: () -> Unit) {
    val a by animateFloatAsState(if (visible) 1f else 0f, spring(dampingRatio = 0.85f, stiffness = 180f), label = "hint")
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = a; translationY = (1f - a) * 24.dp.toPx() }
            .glass(RoundedCornerShape(20.dp), fill = 0.04f, rim = 0.12f)
            .padding(12.dp)
    ) {
        Text("Tombol Aksesibilitas / Akses Notifikasi abu-abu?", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(3.dp))
        Text(
            "Android memblokir izin sensitif untuk APK dari luar Play Store. Buka Info Aplikasi → menu ⋮ (kanan atas) → \"Izinkan setelan terbatas\", lalu ulangi.",
            color = Color.White.copy(alpha = 0.62f),
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Buka Info Aplikasi",
            color = FluidColors.AccentCyan,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onOpen() }
        )
    }
}
