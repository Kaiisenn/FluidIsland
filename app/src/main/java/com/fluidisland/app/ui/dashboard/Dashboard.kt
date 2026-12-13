package com.fluidisland.app.ui.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fluidisland.app.core.Haptics
import com.fluidisland.app.core.IslandController
import com.fluidisland.app.core.IslandEngine
import com.fluidisland.app.core.IslandSettings
import com.fluidisland.app.core.SettingsRepository
import com.fluidisland.app.ui.common.AuroraBackground
import com.fluidisland.app.ui.common.Badge
import com.fluidisland.app.ui.common.glass
import com.fluidisland.app.ui.theme.FluidColors
import java.util.Locale
import kotlin.math.roundToInt

enum class DashTab(val label: String, val icon: ImageVector) {
    HOME("Beranda", Icons.Rounded.Home),
    APPEARANCE("Tampilan", Icons.Rounded.Palette),
    PHYSICS("Fisika", Icons.Rounded.Tune),
    MODULES("Modul", Icons.Rounded.Widgets),
    DIAGNOSTICS("Diagnosa", Icons.Rounded.HealthAndSafety)
}

// ------------------------------------------------------------------------------------------ shared helpers

internal fun updateSettings(block: (IslandSettings) -> IslandSettings) = SettingsRepository.update(block)

internal fun f2(x: Float): String = String.format(Locale.US, "%.2f", x)

internal fun dpText(x: Float): String = "${x.roundToInt()} dp"

/** Scrolling page body with the standard gutter and spacing. */
@Composable
internal fun PageColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

@Composable
internal fun QuickChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** Live preview kept on top of the Appearance / Physics pages so every slider can be judged immediately. */
@Composable
internal fun PinnedPreview(preview: IslandController, settings: IslandSettings) {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PreviewPanel(preview, settings, height = 196.dp)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val quick = listOf(DemoKind.MUSIC, DemoKind.CALL, DemoKind.CHARGING, DemoKind.NOTIF, DemoKind.NAV, DemoKind.MULTI, DemoKind.CLEAR)
            for (k in quick) {
                QuickChip(k.chip) { DemoEvents.run(k, preview, sendToReal = false, showLyrics = false) }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------ the shell

@Composable
fun Dashboard() {
    val ctx = LocalContext.current
    val settings by SettingsRepository.flow.collectAsState()
    val scope = rememberCoroutineScope()

    // One preview island for the whole dashboard: it has its own queue and media hub, so playing with it
    // never touches the real overlay unless the user asks for that.
    val preview = remember {
        IslandController(scope, { SettingsRepository.current }).also { c ->
            c.haptic = { kind ->
                if (SettingsRepository.current.haptics) Haptics.play(ctx, kind)
            }
        }
    }

    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tab = DashTab.entries[tabIndex.coerceIn(0, DashTab.entries.size - 1)]

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(Modifier.fillMaxSize(), dim = 0.25f)

        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            DashHeader(settings)

            Box(Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                        (fadeIn(tween(260)) + slideInHorizontally(tween(300)) { full -> dir * full / 8 }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(tween(300)) { full -> -dir * full / 8 })
                    },
                    label = "tab"
                ) { t ->
                    when (t) {
                        DashTab.HOME -> HomePage(preview, settings)
                        DashTab.APPEARANCE -> AppearancePage(preview, settings)
                        DashTab.PHYSICS -> PhysicsPage(preview, settings)
                        DashTab.MODULES -> ModulesPage(settings)
                        DashTab.DIAGNOSTICS -> DiagnosticsPage(settings)
                    }
                }
            }

            DashDock(tab) { tabIndex = it.ordinal }
        }
    }
}

@Composable
private fun DashHeader(settings: IslandSettings) {
    val running by IslandEngine.serviceRunning.collectAsState()
    Row(
        Modifier.fillMaxWidth().padding(start = 22.dp, end = 18.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Fluid Island", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
            Text("Dynamic Island untuk Android", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
        }
        when {
            !settings.masterEnabled -> Badge("MATI", Color.White.copy(alpha = 0.6f))
            running -> Badge("AKTIF", FluidColors.ActiveGreen)
            else -> Badge("BERHENTI", FluidColors.AlertAmber)
        }
    }
}

@Composable
private fun DashDock(selected: DashTab, onSelect: (DashTab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .glass(RoundedCornerShape(30.dp), fill = 0.10f, rim = 0.22f)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (t in DashTab.entries) {
            val on = t == selected
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (on) FluidColors.AccentCyan.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(t) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    t.icon,
                    contentDescription = t.label,
                    tint = if (on) FluidColors.AccentCyan else Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.padding(bottom = 2.dp)
                )
                Text(
                    t.label,
                    color = if (on) FluidColors.AccentCyan else Color.White.copy(alpha = 0.6f),
                    fontSize = 10.5.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
