package com.zy.gamespace.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object GS {
    val Bg = Color(0xFF07040A)
    val Surface = Color(0xFF130709)
    val Red = Color(0xFFFF1E3C)
    val RedDeep = Color(0xFF9E0019)
    val RedSoft = Color(0xFFFF5C74)
    val Text = Color(0xFFF7EEF0)
    val Dim = Color(0xFFB09398)
    val Faint = Color(0x66B09398)
    val Green = Color(0xFF3DFF9A)
    val Amber = Color(0xFFFFB648)
}

val LocalEffects = staticCompositionLocalOf { true }

@Composable
fun GameSpaceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = GS.Red, onPrimary = Color.White, secondary = GS.RedSoft,
            background = GS.Bg, surface = GS.Surface, onSurface = GS.Text, onBackground = GS.Text,
            surfaceVariant = Color(0xFF22101A), outline = GS.Red.copy(alpha = .5f),
        ),
        content = content,
    )
}

/** Animated dark-red space: drifting glow orbs, a faint grid, rising sparks and a scan sweep. */
@Composable
fun SpaceBackground(modifier: Modifier = Modifier) {
    val fx = LocalEffects.current
    val tr = rememberInfiniteTransition(label = "bg")
    val tState = tr.animateFloat(0f, 1f, infiniteRepeatable(tween(if (fx) 26000 else 1, easing = LinearEasing)), label = "t")
    val sparks = remember { List(26) { Triple(Math.random().toFloat(), Math.random().toFloat(), 0.4f + Math.random().toFloat()) } }
    Canvas(modifier.fillMaxSize()) {
        val t = if (fx) tState.value else 0.15f
        val w = size.width
        val h = size.height
        val m = maxOf(w, h)
        drawRect(Brush.verticalGradient(listOf(Color(0xFF14060B), GS.Bg, Color(0xFF0C0306))))
        fun orb(cx: Float, cy: Float, r: Float, c: Color) =
            drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(cx, cy), radius = r), r, Offset(cx, cy))
        val a = (2 * PI * t).toFloat()
        orb(w * (0.18f + 0.12f * sin(a)), h * (0.22f + 0.10f * cos(a)), m * 0.48f, GS.Red.copy(alpha = 0.20f))
        orb(w * (0.85f + 0.08f * cos(a * 2)), h * (0.78f + 0.08f * sin(a)), m * 0.42f, GS.RedDeep.copy(alpha = 0.30f))
        orb(w * (0.6f + 0.2f * sin(a + 2f)), h * (0.35f + 0.2f * cos(a * 1.5f)), m * 0.22f, GS.RedSoft.copy(alpha = 0.10f))
        // grid
        val step = 46.dp.toPx()
        val gc = Color.White.copy(alpha = 0.025f)
        var x = (t * step * 4) % step
        while (x < w) {
            drawLine(gc, Offset(x, 0f), Offset(x, h)); x += step
        }
        var y = (t * step * 4) % step
        while (y < h) {
            drawLine(gc, Offset(0f, y), Offset(w, y)); y += step
        }
        if (fx) {
            // rising sparks
            sparks.forEach { (sx, sy, sp) ->
                val p = (sy + t * 3f * sp) % 1f
                val px = w * sx + sin((p * 8 + sx * 10).toDouble()).toFloat() * 12.dp.toPx()
                val py = h * (1.05f - p * 1.1f)
                drawCircle(GS.RedSoft.copy(alpha = 0.55f * sin(p * PI).toFloat()), (1.2f + sp * 1.4f).dp.toPx(), Offset(px, py))
            }
            // scan sweep
            val sy = h * ((t * 5f) % 1f)
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, GS.Red.copy(alpha = 0.06f), Color.Transparent), startY = sy - 60.dp.toPx(), endY = sy + 60.dp.toPx()),
                topLeft = Offset(0f, sy - 60.dp.toPx()), size = Size(w, 120.dp.toPx()),
            )
        }
        // vignette
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), center = Offset(w / 2, h / 2), radius = m * 0.8f))
    }
}

private fun Modifier.glow(color: Color, corner: Dp, alpha: Float): Modifier = drawBehind {
    if (alpha <= 0f) return@drawBehind
    val c = corner.toPx()
    for (i in 1..4) {
        val g = i * 2.5f.dp.toPx()
        drawRoundRect(
            color.copy(alpha = alpha * (0.22f - i * 0.045f)),
            topLeft = Offset(-g, -g), size = Size(size.width + 2 * g, size.height + 2 * g),
            cornerRadius = CornerRadius(c + g), style = Stroke(2.5f.dp.toPx()),
        )
    }
}

/** Frosted translucent glass panel with a red edge light. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 18.dp,
    highlight: Boolean = false,
    padding: PaddingValues = PaddingValues(14.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(corner)
    Column(
        modifier
            .glow(GS.Red, corner, if (highlight && LocalEffects.current) 1f else 0f)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        if (highlight) GS.Red.copy(alpha = .20f) else Color.White.copy(alpha = .075f),
                        Color.White.copy(alpha = .02f),
                        if (highlight) GS.Red.copy(alpha = .08f) else Color.White.copy(alpha = .035f),
                    )
                )
            )
            .border(
                1.dp,
                Brush.linearGradient(listOf(GS.Red.copy(alpha = if (highlight) .95f else .45f), Color.White.copy(alpha = .07f), GS.Red.copy(alpha = if (highlight) .5f else .18f))),
                shape,
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Big pulsing red call-to-action. */
@Composable
fun GlowButton(
    text: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    onClick: () -> Unit,
) {
    val fx = LocalEffects.current
    val tr = rememberInfiniteTransition(label = "pulse")
    val pulse by tr.animateFloat(0.45f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "p")
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier
            .scale(if (pressed) 0.97f else 1f)
            .height(height)
            .glow(GS.Red, height / 2, if (enabled && fx) pulse else 0f)
            .clip(shape)
            .background(
                if (enabled) Brush.horizontalGradient(listOf(GS.RedDeep, GS.Red, GS.RedSoft))
                else Brush.horizontalGradient(listOf(Color(0xFF2A1A1E), Color(0xFF3A2328)))
            )
            .border(1.dp, Color.White.copy(alpha = if (enabled) .30f else .08f), shape)
            .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = Color.White.copy(alpha = if (enabled) 1f else .4f), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text, color = Color.White.copy(alpha = if (enabled) 1f else .45f), fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (sub != null) Text(sub, color = Color.White.copy(alpha = .75f), fontSize = 10.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun SmallButton(text: String, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (primary && enabled) Brush.horizontalGradient(listOf(GS.RedDeep, GS.Red)) else Brush.horizontalGradient(listOf(Color.White.copy(alpha = .07f), Color.White.copy(alpha = .04f))))
            .border(1.dp, if (primary) Color.White.copy(alpha = .2f) else GS.Red.copy(alpha = .4f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) Color.White else GS.Faint, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 0.5.sp, maxLines = 1)
    }
}

@Composable
fun NeonSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked, onCheckedChange = onChange, enabled = enabled,
        modifier = Modifier.scale(0.82f),
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White, checkedTrackColor = GS.Red, checkedBorderColor = GS.RedSoft,
            uncheckedThumbColor = GS.Dim, uncheckedTrackColor = Color.White.copy(alpha = .06f), uncheckedBorderColor = GS.Red.copy(alpha = .35f),
        ),
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 3.dp, height = 14.dp).background(GS.Red, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(8.dp))
        Text(text.uppercase(), color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 2.sp, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, color = GS.Dim, fontSize = 11.sp)
    }
}

@Composable
fun Pill(text: String, color: Color = GS.Red, modifier: Modifier = Modifier) {
    Text(
        text, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = .14f)).border(1.dp, color.copy(alpha = .4f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Stamina meter: 120 max, 60 per run. */
@Composable
fun StaminaBar(value: Int, max: Int, nextIn: String?, modifier: Modifier = Modifier, compact: Boolean = false) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⚡", fontSize = if (compact) 13.sp else 16.sp)
            Spacer(Modifier.width(4.dp))
            Text("STAMINA", color = GS.Dim, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("$value", color = GS.Text, fontWeight = FontWeight.Black, fontSize = if (compact) 14.sp else 18.sp)
            Text("/$max", color = GS.Dim, fontSize = 11.sp)
        }
        Spacer(Modifier.height(5.dp))
        val frac = value / max.toFloat()
        Box(Modifier.fillMaxWidth().height(if (compact) 6.dp else 8.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = .07f))) {
            Box(Modifier.fillMaxWidth(frac).fillMaxSize().background(Brush.horizontalGradient(listOf(GS.RedDeep, GS.Red, GS.Amber))))
            // marker at 60 (= one run)
            Box(Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(GS.Bg))
        }
        if (nextIn != null && !compact) {
            Spacer(Modifier.height(3.dp))
            Text(nextIn, color = GS.Dim, fontSize = 10.sp)
        }
    }
}
