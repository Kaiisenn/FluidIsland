package com.fluidisland.app.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fluidisland.app.ui.theme.FluidColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

val GlassShape = RoundedCornerShape(26.dp)

/** Frosted dark-glass surface: translucent gradient fill + a bright-to-dim hairline rim. */
fun Modifier.glass(shape: Shape = GlassShape, fill: Float = 0.07f, rim: Float = 0.20f): Modifier =
    this
        .clip(shape)
        .background(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = fill + 0.05f), Color.White.copy(alpha = fill))),
            shape
        )
        .border(
            BorderStroke(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = rim), Color.White.copy(alpha = rim * 0.3f)))
            ),
            shape
        )

@Composable
fun AuroraBackground(modifier: Modifier = Modifier, dim: Float = 0f, animated: Boolean = true) {
    val t = if (animated) {
        rememberInfiniteTransition(label = "aurora").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart),
            label = "t"
        ).value
    } else {
        0.25f
    }
    Canvas(modifier.fillMaxSize()) {
        drawRect(FluidColors.Bg)
        val w = size.width
        val h = size.height
        val a = (t * 2f * PI).toFloat()
        fun blob(cx: Float, cy: Float, r: Float, c: Color) {
            drawCircle(
                brush = Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(cx, cy), radius = r),
                radius = r,
                center = Offset(cx, cy)
            )
        }
        blob(w * (0.15f + 0.10f * sin(a)), h * (0.10f + 0.04f * cos(a)), w * 0.95f, FluidColors.AccentCyan.copy(alpha = 0.26f))
        blob(w * (0.90f + 0.06f * cos(a)), h * (0.42f + 0.05f * sin(a)), w * 0.85f, Color(0xFF7C4DFF).copy(alpha = 0.20f))
        blob(w * (0.25f + 0.08f * cos(a + 1f)), h * (0.92f + 0.03f * sin(a)), w * 0.9f, Color(0xFF00BFA5).copy(alpha = 0.18f))
        if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
    }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .glass()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        content = content
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        color = Color.White.copy(alpha = 0.5f),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp,
        modifier = modifier.padding(start = 6.dp, top = 6.dp, bottom = 2.dp)
    )
}

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White.copy(alpha = if (enabled) 1f else 0.45f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = FluidColors.AccentCyan,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.8f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Column(modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                color = Color.White.copy(alpha = if (enabled) 0.92f else 0.45f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Text(valueText, color = FluidColors.AccentCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = FluidColors.AccentCyan,
                activeTrackColor = FluidColors.AccentCyan,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                disabledThumbColor = Color.White.copy(alpha = 0.3f),
                disabledActiveTrackColor = Color.White.copy(alpha = 0.3f),
                disabledInactiveTrackColor = Color.White.copy(alpha = 0.1f)
            )
        )
    }
}

/** Horizontally scrolling single-choice chips (works for any number of options without experimental APIs). */
@Composable
fun <T> ChipSelector(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for ((value, label) in options) {
            val on = value == selected
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (on) FluidColors.AccentCyan else Color.White.copy(alpha = 0.10f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(value) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (on) Color.Black else Color.White.copy(alpha = 0.9f),
                    fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium
                )
            }
        }
    }
}

/** tone: 0 = neutral glass, 1 = cyan primary, 2 = red / destructive */
@Composable
fun ActionButton(label: String, modifier: Modifier = Modifier, tone: Int = 0, enabled: Boolean = true, onClick: () -> Unit) {
    val bg = when (tone) {
        1 -> FluidColors.AccentCyan
        2 -> FluidColors.AlertRed.copy(alpha = 0.85f)
        else -> Color.White.copy(alpha = 0.12f)
    }
    val fg = if (tone == 1) Color.Black else Color.White
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg.copy(alpha = if (enabled) bg.alpha else bg.alpha * 0.4f))
            .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null) { onClick() }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg.copy(alpha = if (enabled) 1f else 0.5f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
}

@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}
