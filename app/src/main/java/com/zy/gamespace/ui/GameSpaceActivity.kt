package com.zy.gamespace.ui

import android.app.ActivityManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.zy.gamespace.feature.Cat
import com.zy.gamespace.feature.Feature
import com.zy.gamespace.feature.FeatureEngine
import com.zy.gamespace.feature.Features
import com.zy.gamespace.monitor.Stats
import com.zy.gamespace.monitor.StatsMonitor
import com.zy.gamespace.service.BoostSession
import com.zy.gamespace.service.GameBoostService
import com.zy.gamespace.service.SessionState
import com.zy.gamespace.shell.CoreStatus
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The core of the app: a horizontal console with games, every feature, live stats and RUN GAME. */
class GameSpaceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            val fx by Prefs.effects.collectAsState()
            GameSpaceTheme {
                CompositionLocalProvider(LocalEffects provides fx) {
                    GameSpaceScreen(onExit = { finish() }, onAddGames = {
                        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, 1).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
                    })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ShellManager.refreshShizuku()
        Stamina.refresh()
    }
}

private enum class Tab(val title: String, val cat: Cat?) {
    PERFORMANCE("Performance", Cat.PERFORMANCE),
    GRAPHICS("Graphics", Cat.GRAPHICS),
    NETWORK("Network", Cat.NETWORK),
    FOCUS("Focus", Cat.FOCUS),
    ROOT("Root Boost", Cat.ROOT),
    MONITOR("Monitor", Cat.MONITOR),
    TOOLS("Tools", null),
}

@Composable
private fun GameSpaceScreen(onExit: () -> Unit, onAddGames: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val games by Prefs.games.collectAsState()
    val sel by Prefs.selections.collectAsState()
    val core by ShellManager.status.collectAsState()
    val session by BoostSession.state.collectAsState()
    val stamina by Stamina.state.collectAsState()
    var selected by remember { mutableStateOf(Prefs.lastGame?.takeIf { it in games } ?: games.firstOrNull()) }
    var tab by remember { mutableStateOf(Tab.PERFORMANCE) }
    var pendingLaunch by remember { mutableStateOf<String?>(null) }
    var stats by remember { mutableStateOf(Stats()) }
    var showAdb by remember { mutableStateOf(false) }

    LaunchedEffect(games) { if (selected !in games) selected = games.firstOrNull() }
    LaunchedEffect(Unit) {
        val mon = StatsMonitor(ctx)
        while (true) {
            stats = mon.sample(); Stamina.refresh(); delay(1000)
        }
    }
    // Launch the game once the service reports the features are active.
    LaunchedEffect(session, pendingLaunch) {
        val p = pendingLaunch ?: return@LaunchedEffect
        when (val s = session) {
            is SessionState.Active -> if (s.pkg == p) {
                Stamina.consume()
                pendingLaunch = null
                val n = s.features.count { it.ok }
                ctx.toast("$n features active • launching ${s.label}")
                if (!AppRepo.launch(ctx, p)) ctx.toast("Cannot launch this app")
            }
            is SessionState.Failed -> {
                ctx.toast(s.message); pendingLaunch = null; BoostSession.set(SessionState.Idle)
            }
            else -> {}
        }
    }

    fun runGame() {
        val pkg = selected ?: return ctx.toast("Add a game first")
        if (!core.anyGranted) return ctx.toast("Grant Shizuku, Root or LibADB first")
        val s = session
        if (s is SessionState.Active && s.pkg == pkg) {
            AppRepo.launch(ctx, pkg); return
        }
        if (!Stamina.refresh().canRun) return ctx.toast("Not enough stamina • +1 in ${Stamina.fmt(stamina.nextInMs)}")
        Prefs.lastGame = pkg
        pendingLaunch = pkg
        GameBoostService.start(ctx, pkg)
    }

    Box(Modifier.fillMaxSize()) {
        SpaceBackground()
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(10.dp)) {
            val compact = maxHeight < 380.dp
            val leftW = (maxWidth * 0.30f).coerceIn(190.dp, 300.dp)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // ---------------- LEFT: brand, stamina, games ----------------
                GlassCard(Modifier.width(leftW).fillMaxHeight(), padding = PaddingValues(if (compact) 10.dp else 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(width = 30.dp, height = 22.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("GAME SPACE", color = GS.Text, fontWeight = FontWeight.Black, fontSize = if (compact) 12.sp else 15.sp, letterSpacing = if (compact) 1.sp else 2.5.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            Text(core.active?.let { "CORE • ${it.label}" } ?: "NO CORE", color = if (core.anyGranted) GS.Red else GS.Amber, fontSize = 9.sp, letterSpacing = 1.5.sp)
                        }
                        Box(Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .06f)).clickable(onClick = onExit), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Close, null, tint = GS.Dim, modifier = Modifier.size(16.dp))
                        }
                    }
                    Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                    StaminaBar(stamina.value, stamina.max, null, compact = true)
                    if (stamina.value < stamina.max) Text("+1 in ${Stamina.fmt(stamina.nextInMs)}", color = GS.Dim, fontSize = 9.sp, modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                    SectionTitle("My games", trailing = "${games.size}")
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(if (compact) 64.dp else 74.dp),
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(games, key = { it }) { pkg ->
                            GameTile(pkg, pkg == selected, (session as? SessionState.Active)?.pkg == pkg, compact) { selected = pkg }
                        }
                        item(span = { if (games.isEmpty()) GridItemSpan(maxLineSpan) else GridItemSpan(1) }) {
                            AddTile(games.isEmpty(), compact, onAddGames)
                        }
                    }
                }

                // ---------------- RIGHT: stats, features, run ----------------
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatsStrip(stats, compact)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(Tab.entries.toList()) { t ->
                            val count = t.cat?.let { c -> Features.all.count { it.cat == c && sel.containsKey(it.id) } } ?: 0
                            TabChip(t.title + if (count > 0) " • $count" else "", t == tab) { tab = t }
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (tab == Tab.TOOLS) ToolsGrid(selected, core, compact)
                        else FeatureGrid(tab.cat!!, sel, core, locked = session is SessionState.Active, compact = compact)
                    }
                    RunBar(selected, sel.size, session, stamina.canRun, core, compact, onRun = ::runGame, onStop = { GameBoostService.stop(ctx) }, onSetup = { showAdb = true })
                }
            }
        }

        // Activating overlay
        AnimatedVisibility(pendingLaunch != null || session is SessionState.Applying, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .65f)).clickable(enabled = true) {}, contentAlignment = Alignment.Center) {
                GlassCard(highlight = true, padding = PaddingValues(24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(28.dp), color = GS.Red, strokeWidth = 3.dp)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("ACTIVATING", color = GS.Text, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                            Text("${sel.size} features • ${selected?.let { AppRepo.label(ctx, it) } ?: ""}", color = GS.Dim, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
    if (showAdb) AdbDialog { showAdb = false }
}

@Composable
private fun GameTile(pkg: String, selected: Boolean, active: Boolean, compact: Boolean, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val scale by animateFloatAsState(if (selected) 1f else 0.94f, label = "s")
    GlassCard(
        Modifier.fillMaxWidth().alpha(if (selected) 1f else 0.85f),
        corner = 14.dp, highlight = selected, padding = PaddingValues(6.dp), onClick = onClick,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AppIcon(pkg, (if (compact) 38 else 46).dp * scale)
            if (active) Box(Modifier.align(Alignment.TopEnd).size(9.dp).clip(RoundedCornerShape(5.dp)).background(GS.Green))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            AppRepo.label(ctx, pkg), color = if (selected) GS.Text else GS.Dim, fontSize = 10.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun AddTile(empty: Boolean, compact: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().then(if (empty) Modifier.height(90.dp) else Modifier.aspectRatio(if (compact) 0.95f else 0.9f))
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, GS.Red.copy(alpha = .5f), RoundedCornerShape(14.dp))
            .background(GS.Red.copy(alpha = .06f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Add, null, tint = GS.Red)
            Text(if (empty) "Add games from List Apps" else "Add", color = GS.Dim, fontSize = 10.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun TabChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Text(
        text.uppercase(),
        color = if (selected) Color.White else GS.Dim, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = Modifier.clip(shape)
            .background(if (selected) Brush.horizontalGradient(listOf(GS.RedDeep, GS.Red)) else Brush.horizontalGradient(listOf(Color.White.copy(alpha = .06f), Color.White.copy(alpha = .03f))))
            .border(1.dp, if (selected) Color.White.copy(alpha = .25f) else GS.Red.copy(alpha = .25f), shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

// ---------------- live stats ----------------

@Composable
private fun StatsStrip(s: Stats, compact: Boolean) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val fpsColor = when {
            s.fps == null -> GS.Text
            s.fps >= 55 -> GS.Green
            s.fps >= 30 -> GS.Amber
            else -> GS.Red
        }
        StatChip("FPS", s.fps?.toString() ?: "--", "", fpsColor, s.fps?.let { it / 120f }, compact)
        StatChip("CPU", s.cpu?.toString() ?: "--", "%", GS.Text, s.cpu?.let { it / 100f }, compact, s.cpuMhz?.let { "${it}MHz" })
        StatChip("GPU", s.gpu?.toString() ?: "--", "%", GS.Text, s.gpu?.let { it / 100f }, compact, s.gpuMhz?.let { "${it}MHz" })
        StatChip("RAM", s.ramPct.toString(), "%", GS.Text, s.ramPct / 100f, compact, "${s.ramUsedMb / 1024f}".take(4) + "/${(s.ramTotalMb + 512) / 1024}G")
        val t = s.cpuTemp ?: s.batTemp
        StatChip(if (s.cpuTemp != null) "CPU °C" else "TEMP", "%.1f".format(t), "°", if (t >= 45) GS.Red else if (t >= 40) GS.Amber else GS.Text, t / 60f, compact, "BAT %.1f°".format(s.batTemp))
        StatChip("BATTERY", s.battery.toString(), "%", if (s.battery <= 15) GS.Red else GS.Text, s.battery / 100f, compact,
            (s.currentMa?.let { "${kotlin.math.abs(it)}mA " } ?: "") + "%.2fV".format(s.voltage) + if (s.charging) " ⚡" else "")
        StatChip("PING", s.ping?.toString() ?: "--", "ms", when {
            s.ping == null -> GS.Text
            s.ping < 60 -> GS.Green
            s.ping < 120 -> GS.Amber
            else -> GS.Red
        }, s.ping?.let { (it / 200f).coerceAtMost(1f) }, compact)
        val ctx = LocalContext.current
        val am = remember { ctx.getSystemService(ActivityManager::class.java) }
        StatChip("DEVICE", Build.MODEL.take(14), "", GS.Text, null, compact, if (am.isLowRamDevice) "low-RAM" else "Android ${Build.VERSION.RELEASE}")
    }
}

@Composable
private fun StatChip(label: String, value: String, unit: String, color: Color, frac: Float?, compact: Boolean, sub: String? = null) {
    GlassCard(corner = 14.dp, padding = PaddingValues(horizontal = 10.dp, vertical = if (compact) 6.dp else 8.dp)) {
        Text(label, color = GS.Dim, fontSize = 9.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = color, fontSize = if (compact) 16.sp else 19.sp, fontWeight = FontWeight.Black, maxLines = 1)
            if (unit.isNotEmpty()) Text(unit, color = GS.Dim, fontSize = 10.sp, modifier = Modifier.padding(start = 1.dp, bottom = 2.dp))
        }
        if (frac != null) {
            Box(Modifier.width(64.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = .08f))) {
                Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).fillMaxHeight().background(Brush.horizontalGradient(listOf(GS.RedDeep, color))))
            }
        } else Spacer(Modifier.width(64.dp).height(3.dp))
        if (sub != null && !compact) Text(sub, color = GS.Faint, fontSize = 8.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
    }
}

// ---------------- features ----------------

@Composable
private fun FeatureGrid(cat: Cat, sel: Map<String, String>, core: CoreStatus, locked: Boolean, compact: Boolean) {
    val list = remember(cat) { Features.all.filter { it.cat == cat } }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (compact) 180.dp else 210.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 4.dp),
    ) {
        if (cat == Cat.ROOT && !core.hasRoot) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Root Boost needs Root (su) or Shizuku running as root.", color = GS.Amber, fontSize = 11.sp)
            }
        }
        if (locked) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("A session is active — changes apply on the next RUN GAME.", color = GS.Dim, fontSize = 11.sp)
            }
        }
        items(list, key = { it.id }) { f -> FeatureTile(f, sel[f.id], FeatureEngine.isSupported(f, core.hasRoot)) }
    }
}

@Composable
private fun FeatureTile(f: Feature, value: String?, supported: Boolean) {
    val on = value != null
    fun toggle(v: Boolean) {
        if (v) {
            f.conflicts.forEach { Prefs.setFeature(it, null) }
            Prefs.setFeature(f.id, f.defaultValue)
        } else Prefs.setFeature(f.id, null)
    }
    GlassCard(
        Modifier.fillMaxWidth().alpha(if (supported) 1f else 0.45f),
        corner = 16.dp, highlight = on && supported, padding = PaddingValues(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 10.dp),
        onClick = if (supported) ({ toggle(!on) }) else null,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.title, color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, lineHeight = 15.sp, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                    if (f.root) Pill("ROOT", GS.Amber)
                    if (f.experimental) Pill("EXP", GS.RedSoft)
                    if (Build.VERSION.SDK_INT < f.minSdk) Pill("API ${f.minSdk}+", GS.Dim)
                }
            }
            NeonSwitch(on, enabled = supported) { toggle(it) }
        }
        Text(f.desc, color = GS.Dim, fontSize = 10.5.sp, lineHeight = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 8.dp))
        if (f.options.isNotEmpty() && on && supported) {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                f.options.forEach { o ->
                    val s = o.value == value
                    Text(
                        o.label, color = if (s) Color.White else GS.Dim, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (s) GS.Red else Color.White.copy(alpha = .06f))
                            .border(1.dp, GS.Red.copy(alpha = if (s) 1f else .3f), RoundedCornerShape(8.dp))
                            .clickable { Prefs.setFeature(f.id, o.value) }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

// ---------------- tools (one-shot actions) ----------------

private data class Tool(val title: String, val desc: String, val needsGame: Boolean = false, val root: Boolean = false, val run: suspend (pkg: String?, root: Boolean) -> String)

private val tools = listOf(
    Tool("Boost RAM Now", "Kill background processes (+ drop caches with root)") { _, root ->
        ShellManager.exec("am kill-all")
        if (root) ShellManager.exec("sync; echo 3 > /proc/sys/vm/drop_caches")
        "RAM boosted"
    },
    Tool("Optimize Game", "AOT compile with dex2oat 'speed' for faster loading & less stutter", needsGame = true) { pkg, _ ->
        val r = ShellManager.exec("cmd package compile -m speed -f $pkg", 600_000)
        if (r.ok) "Optimized ✔" else r.out.take(100)
    },
    Tool("Reset Game Compile", "Back to the default (speed-profile) compilation", needsGame = true) { pkg, _ ->
        ShellManager.exec("cmd package compile --reset $pkg", 300_000).let { if (it.ok) "Reset ✔" else it.out.take(100) }
    },
    Tool("Clear Game Cache", "Deletes only the game's cache, never your data", needsGame = true) { pkg, root ->
        if (root) ShellManager.exec("rm -rf /data/data/$pkg/cache/* /data/data/$pkg/code_cache/* /sdcard/Android/data/$pkg/cache/*")
        else ShellManager.exec("pm clear --cache-only $pkg || rm -rf /sdcard/Android/data/$pkg/cache/*")
        "Cache cleared"
    },
    Tool("Trim All Caches", "Frees cached files of all apps (pm trim-caches)") { _, _ ->
        ShellManager.exec("pm trim-caches 999G", 120_000); "Caches trimmed"
    },
    Tool("Storage TRIM", "Runs fstrim on internal storage") { _, _ ->
        ShellManager.exec("sm fstrim", 300_000).let { if (it.ok) "TRIM started" else it.out.take(100) }
    },
    Tool("Force Stop Game", "Kill the selected game completely", needsGame = true) { pkg, _ ->
        ShellManager.exec("am force-stop $pkg"); "Stopped"
    },
    Tool("Reset Display", "Restore resolution & density (wm size/density reset)") { _, _ ->
        ShellManager.exec("wm size reset; wm density reset"); "Display restored"
    },
    Tool("Reset Battery Stats", "Clear battery usage history (dumpsys batterystats --reset)") { _, _ ->
        ShellManager.exec("dumpsys batterystats --reset"); "Battery stats reset"
    },
    Tool("Grant App Permissions", "Overlay (HUD), notifications, usage access, battery whitelist") { _, _ ->
        ShellManager.grantOwnPermissions()
    },
)

@Composable
private fun ToolsGrid(selected: String?, core: CoreStatus, compact: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(if (compact) 180.dp else 210.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(tools, key = { it.title }) { t ->
            val enabled = core.anyGranted && (!t.needsGame || selected != null) && busy == null
            GlassCard(Modifier.fillMaxWidth().alpha(if (enabled || busy == t.title) 1f else 0.5f), corner = 16.dp, highlight = busy == t.title, padding = PaddingValues(12.dp), onClick = if (enabled) ({
                busy = t.title
                scope.launch {
                    val msg = try {
                        t.run(selected, core.hasRoot)
                    } catch (e: Throwable) {
                        e.message ?: "Error"
                    }
                    busy = null
                    ctx.toast("${t.title}: $msg")
                }
            }) else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.title, color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    if (busy == t.title) CircularProgressIndicator(Modifier.size(16.dp), color = GS.Red, strokeWidth = 2.dp)
                    else Icon(Icons.Filled.PlayArrow, null, tint = GS.Red, modifier = Modifier.size(18.dp))
                }
                Text(t.desc, color = GS.Dim, fontSize = 10.5.sp, lineHeight = 13.sp, maxLines = 2)
            }
        }
    }
}

// ---------------- run bar ----------------

@Composable
private fun RunBar(
    selected: String?, featureCount: Int, session: SessionState, canRun: Boolean, core: CoreStatus, compact: Boolean,
    onRun: () -> Unit, onStop: () -> Unit, onSetup: () -> Unit,
) {
    val ctx = LocalContext.current
    val active = session as? SessionState.Active
    GlassCard(Modifier.fillMaxWidth(), corner = 20.dp, highlight = active != null, padding = PaddingValues(horizontal = 12.dp, vertical = if (compact) 6.dp else 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected != null) AppIcon(selected, if (compact) 34.dp else 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(selected?.let { AppRepo.label(ctx, it) } ?: "No game selected", color = GS.Text, fontWeight = FontWeight.Black, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        active != null -> "ACTIVE on ${active.label} • ${active.features.count { it.ok }} features • auto-off when closed"
                        !core.anyGranted -> "Grant a core permission (Shizuku / Root / LibADB)"
                        else -> "$featureCount features selected • activates on RUN • costs ⚡${Stamina.COST}"
                    },
                    color = if (active != null) GS.Green else GS.Dim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                !core.anyGranted -> GlowButton("SETUP CORE", height = if (compact) 42.dp else 48.dp, onClick = onSetup)
                active != null -> {
                    SmallButton("DISABLE", primary = false, onClick = onStop)
                    Spacer(Modifier.width(8.dp))
                    GlowButton(if (active.pkg == selected) "OPEN GAME" else "SWITCH", icon = Icons.Filled.PlayArrow, height = if (compact) 42.dp else 48.dp, enabled = selected != null, onClick = onRun)
                }
                else -> GlowButton(
                    "RUN GAME", sub = "⚡ ${Stamina.COST} stamina", icon = Icons.Filled.PlayArrow,
                    height = if (compact) 42.dp else 50.dp, enabled = selected != null && canRun, onClick = onRun,
                )
            }
        }
    }
}
