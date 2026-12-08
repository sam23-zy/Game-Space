package com.zy.gamespace.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.zy.gamespace.R
import com.zy.gamespace.core.AppRepo
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.core.Stamina
import com.zy.gamespace.feature.Features
import com.zy.gamespace.monitor.Stats
import com.zy.gamespace.monitor.StatsMonitor
import com.zy.gamespace.service.BoostSession
import com.zy.gamespace.service.GameBoostService
import com.zy.gamespace.service.SessionState
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.delay

/** The core of the app: a horizontal console with a side rail (Games, Performance, Battery, Tuning, Light Texture). */
class GameSpaceActivity : ComponentActivity() {
    private val autoRun = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        autoRun.value = intent?.getStringExtra(EXTRA_RUN)
        setContent {
            val fx by Prefs.effects.collectAsState()
            GameSpaceTheme {
                CompositionLocalProvider(LocalEffects provides fx) {
                    GameSpaceRoot(
                        startPage = Page.entries.firstOrNull { it.name == intent?.getStringExtra(EXTRA_PAGE) } ?: Page.GAMES,
                        startTexture = intent?.getStringExtra(EXTRA_PAGE) == "TEXTURE",
                        startTask = intent?.getStringExtra(EXTRA_PAGE)?.removePrefix("TASK:")?.takeIf { intent?.getStringExtra(EXTRA_PAGE)?.startsWith("TASK:") == true },
                        autoRun = autoRun.value, onAutoRunHandled = { autoRun.value = null },
                        onExit = { finish() },
                        onHome = { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)) },
                        onAddGames = {
                            startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, 1).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_RUN)?.let { autoRun.value = it }
    }

    override fun onResume() {
        super.onResume()
        ShellManager.recheck()
        Stamina.refresh()
    }

    companion object {
        const val EXTRA_RUN = "run_pkg"
        const val EXTRA_PAGE = "page"
    }
}

enum class Page(val icon: Int, val label: String, val color: Color) {
    GAMES(R.drawable.ic_nav_game, "Games", GS.RedSoft),
    PERFORMANCE(R.drawable.ic_nav_perf, "Performance", GS.Cyan),
    BATTERY(R.drawable.ic_nav_battery, "Battery", GS.Green),
    TUNE(R.drawable.ic_nav_tune, "Tuning", GS.Violet),
}

/** Rolling 60-second history of the main metrics. */
class History {
    val cpu = mutableStateListOf<Float>()
    val gpu = mutableStateListOf<Float>()
    val ram = mutableStateListOf<Float>()
    val fps = mutableStateListOf<Float>()
    val temps = mutableStateListOf<Float>()
    val start = System.currentTimeMillis()

    fun add(s: Stats) {
        fun push(l: MutableList<Float>, v: Float?) {
            if (v == null) return
            l.add(v); if (l.size > 60) l.removeAt(0)
        }
        push(cpu, s.cpu?.toFloat() ?: s.cpuMhz?.let { m -> s.cpuMaxMhz?.let { 100f * m / it } })
        push(gpu, s.gpu?.toFloat())
        push(ram, s.ramPct.toFloat())
        push(fps, s.fps?.toFloat())
        if (s.batTemp > 0) {
            temps.add(s.batTemp); if (temps.size > 3600) temps.removeAt(0)
        }
    }
}

@Composable
private fun GameSpaceRoot(startPage: Page, startTexture: Boolean, startTask: String?, autoRun: String?, onAutoRunHandled: () -> Unit, onExit: () -> Unit, onHome: () -> Unit, onAddGames: () -> Unit) {
    val ctx = LocalContext.current
    val games by Prefs.games.collectAsState()
    val core by ShellManager.status.collectAsState()
    val session by BoostSession.state.collectAsState()
    val stamina by Stamina.state.collectAsState()
    val last by Prefs.lastGameFlow.collectAsState()
    var selected by remember { mutableStateOf(last?.takeIf { it in games } ?: games.firstOrNull()) }
    var page by remember { mutableStateOf(startPage) }
    var textureOpen by remember { mutableStateOf(startTexture) }
    var taskOpen by remember { mutableStateOf<String?>(startTask) }
    var staminaOpen by remember { mutableStateOf(false) }
    var coreAsk by remember { mutableStateOf(false) }
    var adbOpen by remember { mutableStateOf(false) }
    var exitAsk by remember { mutableStateOf(false) }
    // Back (and the power button) ask before leaving Game Space. The Light Texture page handles its own back.
    androidx.activity.compose.BackHandler(enabled = !textureOpen && taskOpen == null) { exitAsk = true }
    // Every time Game Space comes back, re-validate the core; if none answers, ask for it again.
    LaunchedEffect(core.anyGranted, core.checking) {
        if (core.anyGranted) coreAsk = false
        else if (!core.checking) { delay(400); if (!ShellManager.status.value.anyGranted && !ShellManager.status.value.checking) coreAsk = true }
    }
    var pendingLaunch by remember { mutableStateOf<String?>(null) }
    var stats by remember { mutableStateOf(Stats()) }
    val history = remember { History() }

    LaunchedEffect(games) { if (selected !in games) selected = games.firstOrNull() }
    LaunchedEffect(Unit) {
        val mon = StatsMonitor(ctx)
        while (true) {
            stats = mon.sample(); history.add(stats); Stamina.refresh(); delay(1000)
        }
    }
    LaunchedEffect(session, pendingLaunch) {
        val p = pendingLaunch ?: return@LaunchedEffect
        when (val s = session) {
            is SessionState.Active -> if (s.pkg == p) {
                Stamina.consume()
                pendingLaunch = null
                ctx.toast("${s.features.count { it.ok }} features active • launching ${s.label}")
                if (!AppRepo.launch(ctx, p)) ctx.toast("Cannot launch this app")
            }
            is SessionState.Failed -> {
                ctx.toast(s.message); pendingLaunch = null; BoostSession.set(SessionState.Idle)
            }
            else -> {}
        }
    }

    fun runGame(pkg: String?) {
        if (pkg == null) return ctx.toast("Add a game first")
        if (!core.anyGranted) {
            coreAsk = true; return
        }
        val s = session
        if (s is SessionState.Active && s.pkg == pkg) {
            AppRepo.launch(ctx, pkg); return
        }
        if (!Stamina.refresh().canRun) {
            staminaOpen = true; return
        }
        Prefs.lastGame = pkg
        pendingLaunch = pkg
        GameBoostService.start(ctx, pkg)
    }

    LaunchedEffect(autoRun) {
        autoRun?.let {
            if (it in games) {
                selected = it; runGame(it)
            }
            onAutoRunHandled()
        }
    }

    Box(Modifier.fillMaxSize()) {
        SpaceBackground()
        Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout)) {
            Rail(page, onPage = { page = it }, onPower = { exitAsk = true }, active = session is SessionState.Active)
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().padding(start = 4.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)) {
                val compact = maxHeight < 360.dp
                AnimatedContent(page, transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(340, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { dir * it / 9 } +
                        fadeIn(androidx.compose.animation.core.tween(280))) togetherWith
                        (androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(220)) { -dir * it / 14 } + fadeOut(androidx.compose.animation.core.tween(160)))
                }, label = "page") { p ->
                    when (p) {
                        Page.GAMES -> GamesPage(
                            games, selected, stats, session, stamina.value, stamina.max, stamina.canRun, core.anyGranted, compact,
                            onSelect = { selected = it }, onRun = { runGame(selected) }, onStop = { GameBoostService.stop(ctx) },
                            onTexture = { textureOpen = true }, onAddGames = onAddGames, onStamina = { staminaOpen = true },
                        )
                        Page.PERFORMANCE -> PerformancePage(stats, history, games.toSet(), core.anyGranted)
                        Page.BATTERY -> BatteryPage(stats, history, selected, session)
                        Page.TUNE -> TunePage(games, selected, { selected = it }, core, stamina.value, stamina.max, onTool = { taskOpen = it })
                    }
                }
            }
        }

        // Light Texture: its own full page on top of Game Space, opened only from Select Game.
        AnimatedVisibility(
            textureOpen,
            enter = fadeIn() + androidx.compose.animation.slideInVertically { it / 6 },
            exit = fadeOut() + androidx.compose.animation.slideOutVertically { it / 6 },
        ) {
            androidx.activity.compose.BackHandler { textureOpen = false }
            Box(Modifier.fillMaxSize().background(GS.Bg).clickable(enabled = true, indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {}) {
                SpaceBackground()
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 18.dp, vertical = 12.dp)) {
                    TexturePage(games, selected, { selected = it }, onBack = { textureOpen = false })
                }
            }
        }

        // Tool / task page (AOT compile, cleaning…), opened from Tuning › Tools.
        val taskDef = taskOpen?.let { com.zy.gamespace.feature.ToolGroups[it] ?: com.zy.gamespace.feature.ToolGroups.ofTask(it) }
        AnimatedVisibility(
            taskDef != null,
            enter = fadeIn() + androidx.compose.animation.slideInVertically { it / 6 },
            exit = fadeOut() + androidx.compose.animation.slideOutVertically { it / 6 },
        ) {
            val d = remember(taskOpen) { taskDef } ?: return@AnimatedVisibility
            androidx.activity.compose.BackHandler { taskOpen = null }
            Box(Modifier.fillMaxSize().background(GS.Bg).clickable(enabled = true, indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {}) {
                SpaceBackground()
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 18.dp, vertical = 12.dp)) {
                    ToolPage(d, games, selected, { selected = it }, core, onBack = { taskOpen = null })
                }
            }
        }

        val busy by UiBusy.state.collectAsState()
        val activating = pendingLaunch != null || session is SessionState.Applying
        AnimatedVisibility(activating || busy != null, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = .7f))
                    .clickable(enabled = true, indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {},
                contentAlignment = Alignment.Center,
            ) {
                val b = busy
                val accent = if (b != null && !activating) GS.Violet else GS.Red
                GlassCard(highlight = true, accent = accent, padding = PaddingValues(24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(28.dp), color = accent, strokeWidth = 3.dp)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(if (b != null && !activating) b.title else "ACTIVATING", color = GS.Text, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                            Text(
                                if (b != null && !activating) b.sub
                                else "${Prefs.settingsFor(selected).size} features • ${selected?.let { AppRepo.label(ctx, it) } ?: ""}",
                                color = GS.Dim, fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
    if (coreAsk && !adbOpen) CoreAskDialog(core, onAdb = { adbOpen = true }, onDismiss = { coreAsk = false })
    if (adbOpen) AdbDialog { adbOpen = false }
    if (staminaOpen) StaminaDialog { staminaOpen = false }
    if (exitAsk) GlassDialog({ exitAsk = false }, "Exit Game Space?") {
        val act = session as? SessionState.Active
        Text(
            if (act != null) "${act.label} is still boosted: its features stay on until the game is closed or you press DISABLE ALL in the notification."
            else "You can come back any time from Home.",
            color = GS.Dim, fontSize = 13.sp, lineHeight = 18.sp,
        )
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SmallButton("CANCEL", primary = false) { exitAsk = false }
            Spacer(Modifier.width(8.dp))
            SmallButton("EXIT") { exitAsk = false; onExit() }
        }
    }
}

@Composable
private fun CoreAskDialog(core: com.zy.gamespace.shell.CoreStatus, onAdb: () -> Unit, onDismiss: () -> Unit) {
    GlassDialog(onDismiss, "Core permission needed") {
        Text(
            "Game Space could not reach Shizuku, Root or LibADB. Grant one again to use the features.",
            color = GS.Dim, fontSize = 12.sp, lineHeight = 17.sp,
        )
        Spacer(Modifier.height(10.dp))
        CorePermissionCards(core, true, onAdb)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SmallButton("CHECK AGAIN", primary = false) { ShellManager.recheck() }
            Spacer(Modifier.width(8.dp))
            SmallButton("LATER", primary = false, onClick = onDismiss)
        }
    }
}

@Composable
private fun Rail(page: Page, onPage: (Page) -> Unit, onPower: () -> Unit, active: Boolean) {
    Column(
        Modifier.fillMaxHeight().width(74.dp)
            .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .5f), Color.Black.copy(alpha = .18f))))
            .drawBehind { drawLine(GS.Line, Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1f) }
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(GS.Violet.copy(alpha = .35f), GS.Red.copy(alpha = .35f))))
                .border(1.dp, Color.White.copy(alpha = .15f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) { Image(painterResource(R.drawable.ic_logo), null, Modifier.size(width = 24.dp, height = 18.dp)) }
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.weight(1f).vScroll(),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Page.entries.forEach { p ->
                val sel = p == page
                val bar by androidx.compose.animation.core.animateDpAsState(if (sel) 20.dp else 0.dp, androidx.compose.animation.core.spring(dampingRatio = .6f, stiffness = 400f), label = "bar")
                val bg by androidx.compose.animation.animateColorAsState(if (sel) p.color.copy(alpha = .16f) else Color.Transparent, label = "bg")
                val tint by androidx.compose.animation.animateColorAsState(if (sel) p.color else GS.Dim, label = "tint")
                val sc by androidx.compose.animation.core.animateFloatAsState(if (sel) 1.12f else 1f, androidx.compose.animation.core.spring(dampingRatio = .5f, stiffness = 500f), label = "sc")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(3.dp).height(bar).clip(RoundedCornerShape(2.dp)).background(p.color))
                    Spacer(Modifier.width(7.dp))
                    Box(
                        Modifier.size(width = 50.dp, height = 42.dp).clip(RoundedCornerShape(14.dp))
                            .background(bg)
                            .clickable { onPage(p) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(p.icon), p.label, tint = tint, modifier = Modifier.size(21.dp).graphicsLayer { scaleX = sc; scaleY = sc })
                    }
                    Spacer(Modifier.width(10.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(Color.White.copy(alpha = .06f))
                .border(1.dp, if (active) GS.Green.copy(alpha = .6f) else Color.White.copy(alpha = .1f), CircleShape)
                .clickable(onClick = onPower),
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_power), "Exit", tint = GS.Text, modifier = Modifier.size(22.dp)) }
    }
}

// =============================== GAMES (Select Game) ===============================

@Composable
private fun GamesPage(
    games: List<String>, selected: String?, s: Stats, session: SessionState, stamina: Int, max: Int, canRun: Boolean, coreOk: Boolean, compact: Boolean,
    onSelect: (String) -> Unit, onRun: () -> Unit, onStop: () -> Unit, onTexture: () -> Unit, onAddGames: () -> Unit, onStamina: () -> Unit,
) {
    val ctx = LocalContext.current
    val playtime by Prefs.playtime.collectAsState()
    val all by Prefs.gameSettings.collectAsState()
    val active = session as? SessionState.Active
    var tip by remember { mutableStateOf(!Prefs.textureTipSeen) }
    val selSettings = remember(all, selected) { Prefs.settingsFor(selected) }
    val btnH = if (compact) 44.dp else 52.dp

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.Top) {
            PageHeader("Game Space", "Select Game", Modifier.weight(1f))
            TopStatus(stamina, max, onStamina = onStamina)
        }
        Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val cardW = (maxHeight * 1.05f).coerceAtMost(maxWidth * 0.55f)
            val ls = androidx.compose.foundation.lazy.rememberLazyListState()
            LazyRow(state = ls, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize().lazyFade(ls, horizontal = true)) {
                items(games, key = { it }) { pkg ->
                    GameCover(
                        pkg, Modifier.width(cardW).fillMaxHeight(), selected = pkg == selected,
                        subtitle = (playtime[pkg]?.let { "⏱ ${Prefs.fmtPlaytime(it)}" } ?: "Not played yet") +
                            if (active?.pkg == pkg) " • ACTIVE" else "",
                        onClick = { onSelect(pkg) },
                    )
                }
                item {
                    Box(
                        Modifier.width(if (games.isEmpty()) cardW else 120.dp).fillMaxHeight().clip(RoundedCornerShape(22.dp))
                            .border(1.dp, GS.Cyan.copy(alpha = .4f), RoundedCornerShape(22.dp))
                            .background(GS.Cyan.copy(alpha = .05f)).clickable(onClick = onAddGames),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.Add, null, tint = GS.Cyan, modifier = Modifier.size(26.dp))
                            Text(if (games.isEmpty()) "Add your games" else "Add", color = GS.Dim, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
        if (active != null) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(GS.Green.copy(alpha = .08f))
                    .border(1.dp, GS.Green.copy(alpha = .35f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(GS.Green))
                Spacer(Modifier.width(8.dp))
                Text(
                    "ACTIVE on ${active.label} • ${active.features.count { it.ok }} features • auto-off when the game closes",
                    color = GS.Text, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                SmallButton("DISABLE ALL", primary = false, onClick = onStop)
            }
        }
        Box {
            GlassCard(Modifier.fillMaxWidth(), corner = 22.dp, padding = PaddingValues(horizontal = 12.dp, vertical = if (compact) 8.dp else 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).hScroll(), verticalAlignment = Alignment.CenterVertically) {
                        val t = s.cpuTemp ?: s.batTemp
                        StripStat("Temp", "%.1f°C".format(t), if (t >= 45) GS.Red else if (t >= 40) GS.Amber else GS.Text)
                        StripStat("CPU", s.cpuMhz?.let { "%.2f GHz".format(it / 1000f) } ?: "--", GS.Cyan)
                        StripStat("Ping", s.ping?.let { "$it ms" } ?: "--", when {
                            s.ping == null -> GS.Text
                            s.ping < 60 -> GS.Green
                            s.ping < 120 -> GS.Amber
                            else -> GS.Red
                        })
                        StripStat("Score", s.perfIndex?.let { "$it%" } ?: "--", GS.Violet)
                        StripStat("Battery", "${s.battery}%", if (s.battery <= 15) GS.Red else GS.Green, last = true)
                    }
                    Spacer(Modifier.width(10.dp))
                    val ltOn = selSettings.containsKey("light_texture")
                    Row(
                        Modifier.height(btnH).clip(RoundedCornerShape(16.dp))
                            .background(if (ltOn) GS.Violet.copy(alpha = .16f) else Color.White.copy(alpha = .04f))
                            .border(1.dp, GS.Violet.copy(alpha = if (ltOn) .9f else .45f), RoundedCornerShape(16.dp))
                            .clickable {
                                tip = false; Prefs.textureTipSeen = true; onTexture()
                            }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.ic_nav_texture), null, tint = GS.Violet, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Light Texture", color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                if (tip) {
                                    Spacer(Modifier.width(5.dp)); Pill("NEW", GS.Amber)
                                }
                            }
                            Text(
                                if (ltOn) Features.TEXTURE_LEVELS.firstOrNull { it.value == selSettings["light_texture"] }?.label ?: "" else "Off • tap to set",
                                color = if (ltOn) GS.Violet else GS.Dim, fontSize = 10.sp,
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    val label = selected?.let { AppRepo.label(ctx, it) } ?: "No game"
                    when {
                        !coreOk -> GlowButton("SETUP CORE", height = btnH, onClick = onRun)
                        active != null && active.pkg == selected -> GlowButton("OPEN", sub = label, icon = Icons.Filled.PlayArrow, height = btnH, onClick = onRun)
                        else -> GlowButton(
                            label.take(16), sub = if (canRun) "⚡ ${Stamina.COST} stamina" else "Low stamina • get more", icon = Icons.Filled.PlayArrow,
                            height = btnH, enabled = selected != null, onClick = onRun,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StripStat(label: String, value: String, color: Color = GS.Text, last: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.padding(horizontal = 10.dp)) {
            Text(label.uppercase(), color = GS.Dim, fontSize = 9.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
            Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
        if (!last) Box(Modifier.width(1.dp).height(30.dp).background(Color.White.copy(alpha = .08f)))
    }
}
