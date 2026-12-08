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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zy.gamespace.R
import com.zy.gamespace.feature.Metric
import com.zy.gamespace.feature.RunState
import com.zy.gamespace.feature.StatusItem
import com.zy.gamespace.feature.StatusSnap
import com.zy.gamespace.feature.StepState
import com.zy.gamespace.feature.StepUi
import com.zy.gamespace.feature.TaskDef
import com.zy.gamespace.feature.TaskRun
import com.zy.gamespace.feature.TaskRunner
import com.zy.gamespace.feature.Tasks
import com.zy.gamespace.feature.ToolGroup
import com.zy.gamespace.feature.ToolStatus
import com.zy.gamespace.shell.CoreStatus
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun groupIcon(id: String): Int = when (id) {
    "compile" -> R.drawable.ic_bolt
    "clean" -> R.drawable.ic_broom
    else -> R.drawable.ic_nav_tune
}

fun groupColor(kind: String): Color = when (kind) {
    "Compile" -> GS.Violet
    "Clean" -> GS.Cyan
    "Storage" -> GS.Blue
    else -> GS.Amber
}

/**
 * One page per tool group (e.g. Game compile = Full / Balanced / Reset):
 * live status (re-read on every open and after each run), an action selector, live steps + log, and the result.
 */
@Composable
fun ToolPage(group: ToolGroup, games: List<String>, selected: String?, onSelect: (String) -> Unit, core: CoreStatus, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cur by TaskRunner.state.collectAsState()
    val snaps by ToolStatus.snaps.collectAsState()
    val run = cur?.takeIf { it.taskId in group }
    val other = cur?.takeIf { it.taskId !in group && it.state == RunState.RUNNING }
    val busy = run?.state == RunState.RUNNING
    var sel by remember(group.id) { mutableStateOf(run?.taskId?.takeIf { id -> group.primary.any { it.id == id } } ?: group.primary.first().id) }
    val def = run?.let { Tasks[it.taskId] } ?: Tasks[sel] ?: group.primary.first()
    val accent = groupColor(group.kind)
    val snap = snaps[group.id]

    fun refresh() = ToolStatus.refresh(ctx, group, selected, core.anyGranted, core.hasRoot)
    // Fresh status every time the page opens, when the game / core changes, and after a run ends.
    LaunchedEffect(group.id, selected, core.anyGranted, core.hasRoot) { refresh() }
    LaunchedEffect(run?.state) { if (run != null && run.state != RunState.RUNNING) refresh() }

    fun canRun(d: TaskDef) = core.anyGranted && other == null && !busy && (!d.needsGame || selected != null)
    fun start(d: TaskDef) {
        if (!core.anyGranted) return ctx.toast("Grant Shizuku, Root or LibADB first")
        if (!TaskRunner.start(ctx, d, if (d.needsGame) selected else null, core.hasRoot)) ctx.toast("Another tool is running")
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
            IconBadge(groupIcon(group.id), 42.dp, accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${group.actions.size} TOOLS IN ONE", color = accent, fontSize = 10.sp, letterSpacing = 2.5.sp, fontWeight = FontWeight.Bold)
                Text(group.title, color = GS.Text, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = (-0.3).sp)
            }
            if (group.perGame) {
                GamePicker(games, run?.pkg ?: selected) { if (!busy) { TaskRunner.clear(); onSelect(it) } }
                Spacer(Modifier.width(10.dp))
            }
            StatusChip(run)
        }
        Spacer(Modifier.height(12.dp))

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth >= 600.dp
            val statusCard: @Composable (Modifier) -> Unit = { m -> StatusCard(snap, selected, core, run, accent, m, scroll = wide, onRefresh = ::refresh) }
            val actionCard: @Composable () -> Unit = {
                ActionCard(group, def, run, busy, accent) { id -> if (!busy) { TaskRunner.clear(); sel = id } }
            }
            val actions: @Composable () -> Unit = {
                Actions(group, def, run, sel, selected, core, other, accent, ::canRun, ::start, onBack)
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    statusCard(Modifier.weight(0.4f).fillMaxHeight())
                    Column(Modifier.weight(0.6f).fillMaxHeight()) {
                        actionCard()
                        Spacer(Modifier.height(10.dp))
                        StepsCard(def, run, accent, Modifier.fillMaxWidth().weight(1f))
                        Spacer(Modifier.height(10.dp))
                        actions()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().vScroll()) {
                    statusCard(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    actionCard()
                    Spacer(Modifier.height(10.dp))
                    StepsCard(def, run, accent, Modifier.fillMaxWidth().height(300.dp))
                    Spacer(Modifier.height(10.dp))
                    actions()
                }
            }
        }
    }
}

@Composable
private fun StatusCard(
    snap: StatusSnap?, selected: String?, core: CoreStatus, run: TaskRun?, accent: Color, modifier: Modifier, scroll: Boolean, onRefresh: () -> Unit,
) {
    val loading = snap == null || snap.loading
    GlassCard(modifier, corner = 20.dp, accent = accent, padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("CURRENT STATUS", color = accent, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        loading -> "Reading…"
                        !core.anyGranted -> "Core off • live data unavailable"
                        else -> "Updated " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(snap!!.at))
                    },
                    color = if (!core.anyGranted && !loading) GS.Amber else GS.Faint, fontSize = 10.sp,
                )
            }
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = .12f))
                    .border(1.dp, accent.copy(alpha = .35f), RoundedCornerShape(10.dp)).clickable(enabled = !loading, onClick = onRefresh),
                contentAlignment = Alignment.Center,
            ) {
                if (loading) CircularProgressIndicator(Modifier.size(14.dp), color = accent, strokeWidth = 2.dp)
                else Text("↻", color = accent, fontSize = 16.sp, fontWeight = FontWeight.Black)
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(if (scroll) Modifier.weight(1f).vScroll() else Modifier) {
            val items = snap?.items.orEmpty()
            if (items.isEmpty()) repeat(3) { StatusRow(StatusItem("…", "…"), Modifier.alpha(.4f)) }
            else items.forEach { StatusRow(it, if (loading) Modifier.alpha(.55f) else Modifier) }
            if (run != null && run.state != RunState.RUNNING) {
                Spacer(Modifier.height(10.dp))
                Text("LAST RESULT", color = GS.Dim, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                ResultBlock(run, accent)
            }
        }
    }
}

@Composable
private fun StatusRow(s: StatusItem, modifier: Modifier = Modifier) {
    val c = when {
        s.value == "Unknown" -> GS.Faint
        s.good == true -> GS.Green
        s.good == false -> GS.Amber
        else -> GS.Text
    }
    Row(
        modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = .25f))
            .border(1.dp, GS.Line, RoundedCornerShape(12.dp)).padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(s.label.uppercase(), color = GS.Dim, fontSize = 9.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            s.note?.let { Text(it, color = GS.Faint, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Spacer(Modifier.width(8.dp))
        Text(s.value, color = c, fontSize = 13.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
    }
}

@Composable
private fun ActionCard(group: ToolGroup, def: TaskDef, run: TaskRun?, busy: Boolean, accent: Color, onPick: (String) -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), corner = 20.dp, padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(run, accent, 76.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("ACTION", color = GS.Dim, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                if (group.primary.size > 1) {
                    Segmented(
                        group.primary.map { it.id to it.short }, def.id.takeIf { id -> group.primary.any { it.id == id } },
                        enabled = !busy, accent = accent, onSelect = onPick,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                AnimatedContent(def.id, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "act") { id ->
                    val d = Tasks[id] ?: def
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.title, color = GS.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(8.dp))
                            Pill("⏱ ${d.est}", accent)
                            if (d.needsGame) { Spacer(Modifier.width(6.dp)); Pill("PER GAME", GS.Dim) }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(d.desc, color = GS.Dim, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        d.warning?.let { Text("ⓘ $it", color = GS.Amber, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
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
private fun ProgressRing(run: TaskRun?, accent: Color, ring: Dp) {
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
    Box(Modifier.size(ring), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 7.dp.toPx()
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
                color = if (run == null) GS.Dim else color, fontSize = 20.sp, fontWeight = FontWeight.Black,
            )
            Text(if (run == null) "Ready" else Tasks.fmtMs(elapsed), color = GS.Dim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ResultBlock(run: TaskRun, accent: Color) {
    val color = when (run.state) {
        RunState.DONE -> GS.Green
        RunState.FAILED -> GS.Red
        else -> accent
    }
    Text(
        (Tasks[run.taskId]?.short?.let { "$it • " } ?: "") + (run.summary ?: "Working…"),
        color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 16.sp,
    )
    run.label?.let { Text(it, color = GS.Dim, fontSize = 11.sp) }
    if (run.metrics.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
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
    group: ToolGroup, def: TaskDef, run: TaskRun?, sel: String, selected: String?, core: CoreStatus, other: TaskRun?, accent: Color,
    canRun: (TaskDef) -> Boolean, start: (TaskDef) -> Unit, onBack: () -> Unit,
) {
    val grad = listOf(accent.copy(alpha = .75f), accent, accent.copy(alpha = .8f))
    val pick = Tasks[sel] ?: group.primary.first()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val hint = when {
            !core.anyGranted -> "Needs Shizuku, Root or LibADB"
            other != null -> "Another tool is running: ${Tasks[other.taskId]?.title}"
            group.perGame && selected == null -> "Add a game first"
            run?.state == RunState.RUNNING -> "You can close this page, it keeps running"
            else -> null
        }
        Text(hint ?: "", color = GS.Dim, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 2)
        if (run?.state == RunState.RUNNING) {
            SmallButton("HIDE", primary = false, onClick = onBack)
            return@Row
        }
        // Reset-type actions live on the same page, as secondary buttons.
        group.secondary.forEach { s -> SmallButton(s.short.uppercase(), primary = false, enabled = canRun(s)) { start(s) } }
        if (run != null) SmallButton("DONE", primary = false) { TaskRunner.clear() }
        val again = run != null && run.taskId == pick.id
        GlowButton(
            if (again) "RUN AGAIN" else "START ${pick.short.uppercase()}", height = 44.dp,
            enabled = canRun(pick), colors = grad,
        ) { start(pick) }
    }
}
