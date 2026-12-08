package com.zy.gamespace.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zy.gamespace.R
import com.zy.gamespace.core.AppRepo
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Segmented selector; disabled options are dimmed and not clickable. */
@Composable
fun Segmented(
    options: List<Pair<String, String>>,
    selected: String?,
    modifier: Modifier = Modifier,
    disabled: Set<String> = emptySet(),
    enabled: Boolean = true,
    subLabels: Map<String, String> = emptyMap(),
    accent: Color = GS.Red,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .05f))
            .border(1.dp, Color.White.copy(alpha = .06f), RoundedCornerShape(14.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val sel = value == selected
            val can = enabled && value !in disabled
            val bg by animateColorAsState(if (sel) accent.copy(alpha = .9f) else Color.Transparent, label = "seg")
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(bg)
                    .clickable(enabled = can) { onSelect(value) }.padding(vertical = 7.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    label, color = when {
                        sel -> if (accent.luminance() > .5f) GS.Bg else Color.White
                        !can -> GS.Faint.copy(alpha = .35f)
                        else -> GS.Text
                    },
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                )
                subLabels[value]?.let {
                    Text(it.uppercase(), color = if (sel) Color.White.copy(alpha = .8f) else GS.Faint, fontSize = 8.sp, letterSpacing = 1.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun RedSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, steps: Int = 0, enabled: Boolean = true, modifier: Modifier = Modifier, accent: Color = GS.Red, onDone: (() -> Unit)? = null) {
    Slider(
        value = value, onValueChange = onChange, valueRange = range, steps = steps, enabled = enabled, modifier = modifier,
        onValueChangeFinished = onDone,
        colors = SliderDefaults.colors(
            thumbColor = Color.White, activeTrackColor = accent, inactiveTrackColor = Color.White.copy(alpha = .1f),
            activeTickColor = Color.White.copy(alpha = .5f), inactiveTickColor = Color.White.copy(alpha = .25f),
        ),
    )
}

/** Large game card made from the app icon (blurred backdrop + sharp icon). */
@Composable
fun GameCover(pkg: String, modifier: Modifier, selected: Boolean = false, title: String? = null, subtitle: String? = null, onClick: (() -> Unit)? = null, overlay: @Composable BoxScope.() -> Unit = {}) {
    val ctx = LocalContext.current
    val bmp by produceState(AppRepo.cachedIcon(pkg), pkg) { value = AppRepo.icon(ctx, pkg) }
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF3A0B14), Color(0xFF12060A))))
            .border(if (selected) 2.dp else 1.dp, if (selected) GS.Red else Color.White.copy(alpha = .08f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        bmp?.let {
            Image(
                it, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(28.dp) else Modifier),
                alpha = if (Build.VERSION.SDK_INT >= 31) 0.85f else 0.35f,
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .05f), Color.Black.copy(alpha = .25f), Color.Black.copy(alpha = .8f)))))
        bmp?.let {
            Image(it, null, Modifier.align(Alignment.TopEnd).padding(14.dp).size(64.dp).clip(RoundedCornerShape(16.dp)))
        }
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(title ?: AppRepo.label(ctx, pkg), color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = Color.White.copy(alpha = .75f), fontSize = 12.sp)
        }
        if (selected) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(12.dp).size(30.dp).clip(CircleShape).background(GS.Red),
                contentAlignment = Alignment.Center,
            ) { Text("✓", color = Color.White, fontWeight = FontWeight.Black, fontSize = 15.sp) }
        }
        overlay()
    }
}

/** 60-second history line chart with a red gradient fill. */
@Composable
fun LineChart(values: List<Float>, max: Float, modifier: Modifier, color: Color = GS.Red) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val grid = Color.White.copy(alpha = .05f)
        for (i in 1..3) drawLine(grid, Offset(0f, h * i / 4), Offset(w, h * i / 4))
        if (values.size < 2) return@Canvas
        val n = 60
        val step = w / (n - 1)
        val start = n - values.size
        val p = Path()
        values.forEachIndexed { i, v ->
            val x = (start + i) * step
            val y = h - (v / max).coerceIn(0f, 1f) * h * 0.92f
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        val fill = Path().apply {
            addPath(p); lineTo(w, h); lineTo(start * step, h); close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = .35f), Color.Transparent)))
        drawPath(p, color, style = Stroke(2.5.dp.toPx()))
        val lastY = h - (values.last() / max).coerceIn(0f, 1f) * h * 0.92f
        drawCircle(color, 4.dp.toPx(), Offset(w, lastY))
    }
}

/** Top-right status: stamina + clock. */
@Composable
fun TopStatus(stamina: Int, max: Int, extra: @Composable (() -> Unit)? = null, onStamina: (() -> Unit)? = null) {
    var now by remember { mutableStateOf(Date()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            now = Date(); delay(10_000)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        extra?.invoke()
        if (extra != null) Spacer(Modifier.width(8.dp))
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = .05f))
                .border(1.dp, GS.Amber.copy(alpha = .35f), RoundedCornerShape(20.dp))
                .then(if (onStamina != null) Modifier.clickable(onClick = onStamina) else Modifier)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_bolt), null, tint = GS.Amber, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("$stamina", color = GS.Text, fontWeight = FontWeight.Black, fontSize = 15.sp)
            Text(" / $max", color = GS.Dim, fontSize = 12.sp)
            if (onStamina != null) {
                Spacer(Modifier.width(6.dp))
                Box(Modifier.size(18.dp).clip(CircleShape).background(GS.Amber.copy(alpha = .9f)), contentAlignment = Alignment.Center) {
                    Text("+", color = GS.Bg, fontWeight = FontWeight.Black, fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(now), color = GS.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun PageHeader(kicker: String, title: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(kicker.uppercase(), color = GS.Dim, fontSize = 10.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
        Text(title, color = GS.Text, fontSize = 22.sp, fontWeight = FontWeight.Black)
    }
}

/** Small metric box (label + value). */
@Composable
fun MetricBox(label: String, value: String, modifier: Modifier = Modifier, color: Color = GS.Text, selected: Boolean = false, accent: Color = GS.Red, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.clip(shape).background(if (selected) accent.copy(alpha = .14f) else Color.White.copy(alpha = .04f))
            .border(1.dp, if (selected) accent.copy(alpha = .8f) else Color.White.copy(alpha = .07f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label.uppercase(), color = GS.Dim, fontSize = 9.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun IconBadge(res: Int, size: Dp = 44.dp, tint: Color = GS.Red) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 3.2f)).background(tint.copy(alpha = .12f)).border(1.dp, tint.copy(alpha = .3f), RoundedCornerShape(size / 3.2f)),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(res), null, tint = tint, modifier = Modifier.size(size * 0.5f)) }
}

/** A titled row inside a settings panel. */
@Composable
fun SettingRow(title: String, sub: String? = null, badge: String? = null, subColor: Color = GS.Dim, modifier: Modifier = Modifier, wide: Boolean = true, control: @Composable () -> Unit) {
    if (wide) {
        Row(modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(0.42f).padding(end = 10.dp)) { RowTitle(title, sub, badge, subColor) }
            Box(Modifier.weight(0.58f)) { control() }
        }
    } else {
        Column(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            RowTitle(title, sub, badge, subColor)
            Spacer(Modifier.height(6.dp))
            control()
        }
    }
}

@Composable
private fun RowTitle(title: String, sub: String?, badge: String?, subColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = GS.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        if (badge != null) {
            Spacer(Modifier.width(6.dp)); Pill(badge, GS.Amber)
        }
    }
    if (sub != null) Text(sub, color = subColor, fontSize = 11.5.sp, lineHeight = 15.sp)
}

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = .06f)))

/**
 * Soft fade at the edges of a scrolling area, so content slides out smoothly instead of being cut hard.
 * Only the side that still has more content fades.
 */
fun Modifier.fadeEdges(canBack: () -> Boolean, canFwd: () -> Boolean, horizontal: Boolean = false, edge: Dp = 22.dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val e = edge.toPx()
        val len = if (horizontal) size.width else size.height
        if (canBack()) drawRect(
            if (horizontal) Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, e)
            else Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, e),
            blendMode = BlendMode.DstIn,
        )
        if (canFwd()) drawRect(
            if (horizontal) Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), len - e, len)
            else Brush.verticalGradient(listOf(Color.Black, Color.Transparent), len - e, len),
            blendMode = BlendMode.DstIn,
        )
    }

/** verticalScroll + faded edges. */
@Composable
fun Modifier.vScroll(state: ScrollState = rememberScrollState()): Modifier =
    fadeEdges({ state.value > 0 }, { state.value < state.maxValue }).verticalScroll(state)

/** horizontalScroll + faded edges. */
@Composable
fun Modifier.hScroll(state: ScrollState = rememberScrollState()): Modifier =
    fadeEdges({ state.value > 0 }, { state.value < state.maxValue }, horizontal = true, edge = 16.dp).horizontalScroll(state)

/** Faded edges for a LazyColumn / LazyRow. */
fun Modifier.lazyFade(state: androidx.compose.foundation.gestures.ScrollableState, horizontal: Boolean = false): Modifier =
    fadeEdges({ state.canScrollBackward }, { state.canScrollForward }, horizontal, if (horizontal) 16.dp else 22.dp)

