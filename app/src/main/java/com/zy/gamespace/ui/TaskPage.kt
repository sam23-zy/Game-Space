package com.zy.gamespace.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zy.gamespace.R
import com.zy.gamespace.feature.Metric
import com.zy.gamespace.feature.RunState
import com.zy.gamespace.feature.StepState
import com.zy.gamespace.feature.StepUi
import com.zy.gamespace.feature.TaskDef
import com.zy.gamespace.feature.TaskRun
import com.zy.gamespace.feature.TaskRunner
import com.zy.gamespace.feature.Tasks
import com.zy.gamespace.shell.CoreStatus
import kotlinx.coroutines.delay

fun taskIcon(id: String): Int = when (id) {
    "aot", "aot_profile", "aot_reset" -> R.drawable.ic_bolt
    "cache", "trim_caches" -> R.drawable.ic_broom
    "ram" -> R.drawable.ic_nav_perf
    "fstrim" -> R.drawable.ic_nav_tune
    "force_stop" -> R.drawable.ic_power
    "batt_stats" -> R.drawable.ic_nav_battery
    else -> R.drawable.ic_nav_game
}

fun taskColor(d: TaskDef): Color = when (d.group) {
    "Compile" -> GS.Violet
    "Clean" -> GS.Cyan
    "Storage" -> GS.Blue
    else -> GS.Amber
}

/** Full page for one tool: what it does, live steps + log while running, and the result. */
@Composable
fun TaskPage(def: TaskDef, games: List<String>, selected: String?, onSelect: (String) -> Unit, core: CoreStatus, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cur by TaskRunner.state.collectAsState()
    val run = cur?.takeIf { it.taskId == def.id }
    val other = cur?.takeIf { it.taskId != def.id && it.state == RunState.RUNNING }
    val accent = taskColor(def)
    val canStart = core.anyGranted && other == null && run?.state != RunState.RUNNING && (!def.needsGame || selected != null)

    fun start() {
        if (!core.anyGranted) return ctx.toast("Grant Shizuku, Root or LibADB first")
        if (!TaskRunner.start(ctx, def, if (def.needsGame) selected else null, core.hasRoot)) ctx.toast("Another task is running")
    }

    Column(Modifier.fillMaxSize()) {
        // ---- header ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(Color.White.copy(alpha = .06f))
                    .border(1.dp, GS.Line, RoundedCornerShape(13.dp)).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { Text("←", color = GS.Text, fontSize = 19.sp) }
            Spacer(Modifier.width(12.dp))
            IconBadge(taskIcon(def.id), 42.dp, accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(def.group.uppercase() + " TOOL", color = accent, fontSize = 10.sp, letterSpacing = 2.5.sp, fontWeight = FontWeight.Bold)
                Text(def.title, color = GS.Text, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = (-0.3).sp)
            }
            if (def.needsGame) {
                Box(Modifier.then(if (run?.state == RunState.RUNNING) Modifier.clickable(enabled = false) {} else Modifier)) {
                    GamePicker(games, run?.pkg ?: selected) { if (run?.state != RunState.RUNNING) { TaskRunner.clear(); onSelect(it) } }
                }
                Spacer(Modifier.width(10.dp))
            }
            StatusChip(run)
        }
        Spacer(Modifier.height(12.dp))

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth >= 600.dp
            val left: @Composable ColumnScope.() -> Unit = {
                ProgressRing(run, accent, if (wide) Modifier.fillMaxWidth().weight(1f).heightIn(min = 150.dp) else Modifier.fillMaxWidth().height(170.dp))
                Spacer(Modifier.height(10.dp))
                AnimatedContent(run?.state, transitionSpec = { (fadeIn(tween(250)) + scaleIn(initialScale = .96f)) togetherWith fadeOut(tween(150)) }, label = "res") { st ->
                    Column {
                        when (st) {
                            null -> Intro(def, accent)
                            else -> ResultBlock(run, accent)
                        }
                    }
                }
            }
            val right: @Composable ColumnScope.() -> Unit = {
                StepsCard(def, run, accent, Modifier.fillMaxWidth().weight(1f))
                Spacer(Modifier.height(10.dp))
                Actions(run, canStart, other, def, selected, core, accent, ::start, onBack)
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    GlassCard(Modifier.weight(0.42f).fillMaxHeight(), corner = 20.dp) { left() }
                    Column(Modifier.weight(0.58f).fillMaxHeight()) { right() }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    GlassCard(Modifier.fillMaxWidth().weight(0.45f), corner = 20.dp) { Column(Modifier.vScroll()) { left() } }
                    Spacer(Modifier.height(10.dp))
                    Column(Modifier.weight(0.55f)) { right() }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(run: TaskRun?) {
    val (text, color) = when (run?.state) {
        null -> "READY" to GS.Dim
        RunState.RUNNING -> "RUNNING" to GS.Amber
        RunState.DONE -> "DONE" to GS.Green
        RunState.FAILED -> "FAILED" to GS.Red
    }
    val c by animateColorAsState(color, label = "chip")
    Row(
        Modifier.clip(RoundedCornerShape(20.dp)).background(c.copy(alpha = .12f)).border(1.dp, c.copy(alpha = .45f), RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(6.dp))
        Text(text, color = c, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
    }
}

@Composable
private fun ProgressRing(run: TaskRun?, accent: Color, modifier: Modifier) {
    val total = run?.steps?.size ?: 1
    val frac = if (run == null) 0f else if (run.state != RunState.RUNNING) 1f
    else (run.done + if (run.steps.any { it.state == StepState.RUN }) 0.5f else 0f) / total
    val p by animateFloatAsState(frac, spring(stiffness = 120f), label = "ring")
    val spin = rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "a")
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(run?.state) {
        while (run?.state == RunState.RUNNING) {
            now = System.currentTimeMillis(); delay(200)
        }
    }
    val color = when (run?.state) {
        RunState.FAILED -> GS.Red
        RunState.DONE -> GS.Green
        else -> accent
    }
    val elapsed = run?.let { (it.endedAt ?: now) - it.startedAt } ?: 0L
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(150.dp)) {
            val sw = 10.dp.toPx()
            val inset = sw / 2
            val arcSize = Size(size.width - sw, size.height - sw)
            drawArc(Color.White.copy(alpha = .07f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(sw))
            drawArc(
                Brush.sweepGradient(listOf(color.copy(alpha = .5f), color, color.copy(alpha = .5f))), -90f, 360f * p, false,
                Offset(inset, inset), arcSize, style = Stroke(sw, cap = StrokeCap.Round),
            )
            if (run?.state == RunState.RUNNING) rotate(spin.value) {
                drawArc(Color.White.copy(alpha = .55f), -90f, 26f, false, Offset(inset, inset), arcSize, style = Stroke(sw * 0.45f, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                when (run?.state) {
                    null -> "—"
                    RunState.DONE -> "✓"
                    RunState.FAILED -> "✕"
                    else -> "${(p * 100).toInt()}%"
                },
                color = if (run == null) GS.Dim else color, fontSize = 34.sp, fontWeight = FontWeight.Black,
            )
            Text(
                if (run == null) "Not started" else Tasks.fmtMs(elapsed),
                color = GS.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            )
            if (run != null) Text("${run.done}/${run.steps.size} steps", color = GS.Faint, fontSize = 10.sp)
        }
    }
}

@Composable
private fun Intro(def: TaskDef, accent: Color) {
    Text(def.desc, color = GS.Text, fontSize = 13.sp, lineHeight = 18.sp)
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Pill("⏱ ${def.est}", accent)
        if (def.needsGame) {
            Spacer(Modifier.width(6.dp)); Pill("PER GAME", GS.Dim)
        }
    }
    def.warning?.let {
        Spacer(Modifier.height(8.dp))
        Text("ⓘ $it", color = GS.Amber, fontSize = 11.sp)
    }
}

@Composable
private fun ResultBlock(run: TaskRun?, accent: Color) {
    if (run == null) return
    val color = when (run.state) {
        RunState.DONE -> GS.Green
        RunState.FAILED -> GS.Red
        else -> accent
    }
    Text(
        run.summary ?: (run.steps.firstOrNull { it.state == StepState.RUN }?.label?.let { "$it…" } ?: "Working…"),
        color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 17.sp,
    )
    run.label?.let { Text(it, color = GS.Dim, fontSize = 11.sp) }
    if (run.metrics.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        run.metrics.forEach { MetricRow(it) }
    }
}

@Composable
private fun MetricRow(m: Metric) {
    val c = when (m.good) {
        true -> GS.Green
        false -> GS.Amber
        null -> GS.Text
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = .28f))
            .border(1.dp, GS.Line, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(m.label.uppercase(), color = GS.Dim, fontSize = 9.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.before, color = GS.Dim, fontSize = 13.sp, maxLines = 1)
                Text("  →  ", color = GS.Faint, fontSize = 12.sp)
                Text(m.after, color = c, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1)
            }
        }
        m.change?.let { Pill(it, c) }
    }
}

@Composable
private fun StepsCard(def: TaskDef, run: TaskRun?, accent: Color, modifier: Modifier) {
    val steps = run?.steps ?: remember(def.id) { def.steps().map { StepUi(it.label) } }
    GlassCard(modifier, corner = 20.dp, padding = PaddingValues(12.dp)) {
        Text("STEPS", color = GS.Dim, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Column(Modifier.weight(1f).vScroll()) {
            steps.forEachIndexed { i, s -> StepRow(i, s, accent, last = i == steps.lastIndex) }
            if (run != null && run.log.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("LOG", color = GS.Dim, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                LogBox(run.log)
            }
        }
    }
}

@Composable
private fun StepRow(i: Int, s: StepUi, accent: Color, last: Boolean) {
    val color by animateColorAsState(
        when (s.state) {
            StepState.OK -> GS.Green
            StepState.FAIL -> GS.Red
            StepState.RUN -> accent
            StepState.SKIP -> GS.Faint
            StepState.WAIT -> GS.Faint
        }, label = "step",
    )
    Row(Modifier.fillMaxWidth()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(color.copy(alpha = .14f)).border(1.5.dp, color, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                when (s.state) {
                    StepState.RUN -> CircularProgressIndicator(Modifier.size(14.dp), color = accent, strokeWidth = 2.dp)
                    StepState.OK -> Text("✓", color = color, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    StepState.FAIL -> Text("✕", color = color, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    StepState.SKIP -> Text("–", color = color, fontSize = 12.sp, fontWeight = FontWeight.Black)
                    StepState.WAIT -> Text("${i + 1}", color = GS.Dim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (!last) Box(Modifier.width(2.dp).height(20.dp).background(if (s.state == StepState.OK) GS.Green.copy(alpha = .5f) else GS.Line))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(top = 2.dp)) {
            Text(s.label, color = if (s.state == StepState.WAIT) GS.Dim else GS.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            val d = s.detail ?: if (s.state == StepState.RUN) "Working…" else null
            if (d != null) Text(d, color = if (s.state == StepState.FAIL) GS.Red else GS.Dim, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (s.ms > 0) Text(Tasks.fmtMs(s.ms), color = GS.Faint, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun LogBox(log: List<String>) {
    val ls = rememberLazyListState()
    LaunchedEffect(log.size) { if (log.isNotEmpty()) ls.animateScrollToItem(log.lastIndex) }
    LazyColumn(
        Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = .45f))
            .border(1.dp, GS.Line, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp).lazyFade(ls),
        state = ls,
    ) {
        itemsIndexed(log) { _, l ->
            Text(
                l, color = if (l.startsWith("$")) GS.Cyan else if (l.contains("✖")) GS.Red else GS.Dim,
                fontSize = 10.sp, fontFamily = FontFamily.Monospace, lineHeight = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Actions(
    run: TaskRun?, canStart: Boolean, other: TaskRun?, def: TaskDef, selected: String?, core: CoreStatus, accent: Color,
    start: () -> Unit, onBack: () -> Unit,
) {
    val grad = listOf(accent.copy(alpha = .75f), accent, accent.copy(alpha = .8f))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val hint = when {
            !core.anyGranted -> "Needs Shizuku, Root or LibADB"
            other != null -> "Another tool is running: ${Tasks[other.taskId]?.title}"
            def.needsGame && selected == null -> "Add a game first"
            run?.state == RunState.RUNNING -> "You can close this page, it keeps running"
            else -> null
        }
        Text(hint ?: "", color = GS.Dim, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 2)
        when (run?.state) {
            RunState.RUNNING -> SmallButton("HIDE", primary = false, onClick = onBack)
            RunState.DONE, RunState.FAILED -> {
                SmallButton("DONE", primary = false) { TaskRunner.clear(); onBack() }
                GlowButton("RUN AGAIN", height = 44.dp, enabled = canStart, colors = grad, onClick = start)
            }
            null -> GlowButton("START", height = 46.dp, enabled = canStart, colors = grad, onClick = start)
        }
    }
}
