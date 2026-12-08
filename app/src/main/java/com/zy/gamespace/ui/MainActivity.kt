package com.zy.gamespace.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import com.zy.gamespace.BuildConfig
import com.zy.gamespace.R
import com.zy.gamespace.core.AppInfo
import com.zy.gamespace.core.AppPerms
import com.zy.gamespace.core.AppRepo
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.core.Stamina
import com.zy.gamespace.feature.FeatureEngine
import com.zy.gamespace.service.BoostSession
import com.zy.gamespace.service.SessionState
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val tab = mutableIntStateOf(TAB_HOME)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        tab.intValue = intent?.getIntExtra(EXTRA_TAB, TAB_HOME) ?: TAB_HOME
        setContent {
            val fx by Prefs.effects.collectAsState()
            GameSpaceTheme {
                CompositionLocalProvider(LocalEffects provides fx) {
                    MainScreen(tab.intValue) { tab.intValue = it }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        tab.intValue = intent.getIntExtra(EXTRA_TAB, tab.intValue)
    }

    override fun onResume() {
        super.onResume()
        ShellManager.recheck()
        Stamina.refresh()
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_HOME = 0
        const val TAB_APPS = 1
        const val TAB_SETTINGS = 2
    }
}

@Composable
private fun MainScreen(tab: Int, onTab: (Int) -> Unit) {
    Box(Modifier.fillMaxSize()) {
        SpaceBackground()
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            AnimatedContent(tab, transitionSpec = {
                // nav order on screen: Apps · Home · Settings
                fun pos(t: Int) = when (t) { MainActivity.TAB_APPS -> 0; MainActivity.TAB_HOME -> 1; else -> 2 }
                val dir = if (pos(targetState) > pos(initialState)) 1 else -1
                (androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { dir * it / 6 } +
                    fadeIn(androidx.compose.animation.core.tween(260))) togetherWith
                    (androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(220)) { -dir * it / 10 } + fadeOut(androidx.compose.animation.core.tween(160)))
            }, label = "tab") { t ->
                when (t) {
                    MainActivity.TAB_APPS -> AppsScreen()
                    MainActivity.TAB_SETTINGS -> SettingsScreen()
                    else -> HomeScreen(onAddGames = { onTab(MainActivity.TAB_APPS) })
                }
            }
            BottomBar(tab, onTab, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** Floating pill navigation: Apps • Home • Settings. */
@Composable
private fun BottomBar(tab: Int, onTab: (Int) -> Unit, modifier: Modifier) {
    val items = listOf(
        Triple(MainActivity.TAB_APPS, "List Apps", painterResource(R.drawable.ic_apps)),
        Triple(MainActivity.TAB_HOME, "Home", rememberVectorPainter(Icons.Filled.Home)),
        Triple(MainActivity.TAB_SETTINGS, "Settings", rememberVectorPainter(Icons.Filled.Settings)),
    )
    Box(
        modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, GS.Bg.copy(alpha = .92f), GS.Bg)))
            .navigationBarsPadding().padding(top = 18.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(32.dp)).background(Color(0xFA15141C))
                .border(1.dp, GS.Line, RoundedCornerShape(32.dp)).padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEach { (i, label, icon) -> NavPill(label, icon, tab == i) { onTab(i) } }
        }
    }
}

@Composable
private fun NavPill(label: String, icon: Painter, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(42.dp).clip(RoundedCornerShape(21.dp))
            .background(if (selected) Brush.horizontalGradient(listOf(GS.Violet.copy(alpha = .28f), GS.Red.copy(alpha = .28f))) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)))
            .clickable(onClick = onClick).padding(horizontal = if (selected) 18.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, tint = if (selected) Color.White else GS.Dim, modifier = Modifier.size(21.dp))
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

// =============================== HOME ===============================

@Composable
private fun HomeScreen(onAddGames: () -> Unit) {
    val ctx = LocalContext.current
    val core by ShellManager.status.collectAsState()
    val games by Prefs.games.collectAsState()
    val stamina by Stamina.state.collectAsState()
    val session by BoostSession.state.collectAsState()
    val playtime by Prefs.playtime.collectAsState()
    val lastFlow by Prefs.lastGameFlow.collectAsState()
    val last = lastFlow?.takeIf { it in games } ?: games.firstOrNull()
    var showAdb by remember { mutableStateOf(false) }
    var showStamina by remember { mutableStateOf(false) }
    KeepRefreshing({ Stamina.refresh() })

    fun openSpace(run: String? = null) {
        if (!core.anyGranted) return ctx.toast("Grant a core permission first (Shizuku, Root or LibADB)")
        ctx.startActivity(Intent(ctx, GameSpaceActivity::class.java).apply { run?.let { putExtra(GameSpaceActivity.EXTRA_RUN, it) } })
    }

    var coreOpen by rememberSaveable { mutableStateOf(false) }
    val locked = !core.anyGranted
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 600.dp
        Column(
            Modifier.fillMaxSize().vScroll().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            // Header: brand + player chip
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(GS.Violet.copy(alpha = .35f), GS.Red.copy(alpha = .35f))))
                        .border(1.dp, Color.White.copy(alpha = .15f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) { Image(painterResource(R.drawable.ic_logo), null, Modifier.size(width = 22.dp, height = 16.dp)) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Game Space", color = GS.Text, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    Text("v${BuildConfig.VERSION_NAME} • booster", color = GS.Dim, fontSize = 11.sp)
                }
                Row(
                    Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = .05f))
                        .border(1.dp, GS.Line, RoundedCornerShape(20.dp)).padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(GS.Cyan.copy(alpha = .15f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Person, null, tint = GS.Cyan, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("ID ${Prefs.playerId}", color = GS.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            val launchSec: @Composable () -> Unit = {
                // Launch card
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF2A1840), Color(0xFF1A1020), Color(0xFF3A0F1C))))
                        .border(1.dp, Brush.linearGradient(listOf(GS.Violet.copy(alpha = .6f), Color.White.copy(alpha = .06f), GS.Red.copy(alpha = .6f))), RoundedCornerShape(24.dp))
                        .padding(16.dp),
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (locked) "Grant a core to start" else "Ready to play", color = GS.Dim, fontSize = 12.sp)
                                Text("Enter Game Space", color = GS.Text, fontSize = 19.sp, fontWeight = FontWeight.Black)
                                Spacer(Modifier.height(4.dp))
                                StatusLine(!locked, when {
                                    core.checking && locked -> "Checking core…"
                                    locked -> "No core permission"
                                    else -> "Core: ${core.active?.label ?: "ready"}"
                                }, warn = core.checking)
                            }
                            Box(
                                Modifier.size(52.dp).clip(CircleShape)
                                    .background(if (locked) Brush.linearGradient(listOf(Color.White.copy(alpha = .08f), Color.White.copy(alpha = .08f))) else Brush.linearGradient(listOf(GS.Violet, GS.Red)))
                                    .clickable { if (locked) coreOpen = true else openSpace() },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (locked) Icon(Icons.Filled.Lock, null, tint = GS.Dim, modifier = Modifier.size(20.dp))
                                else Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MiniTile("Stamina", "${stamina.value}/${stamina.max}", GS.Amber, Modifier.weight(1f), action = "+") { showStamina = true }
                            MiniTile("Games", "${games.size}/${Prefs.MAX_GAMES}", GS.Cyan, Modifier.weight(1f), action = "+", onClick = onAddGames)
                            MiniTile("Session", if (session is SessionState.Active) "ON" else "OFF", if (session is SessionState.Active) GS.Green else GS.Dim, Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = .08f))) {
                            Box(Modifier.fillMaxWidth(stamina.value / stamina.max.toFloat()).fillMaxHeight().background(Brush.horizontalGradient(listOf(GS.Violet, GS.RedSoft, GS.Amber))))
                        }
                        if (stamina.value < stamina.max) Text(
                            "+1 in ${Stamina.fmt(stamina.nextInMs)} • or watch an ad for +${Stamina.AD_REWARD}",
                            color = GS.Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp),
                        )
                    }
                }

            }
            val coreSec: @Composable () -> Unit = {
                Column {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { coreOpen = !coreOpen }, verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("Core permission", Modifier.weight(1f), trailing = if (core.anyGranted) "ready ✔" else "grant one", accent = if (core.anyGranted) GS.Green else GS.Red)
                        Text(if (coreOpen || locked) "▴" else "▾", color = GS.Dim, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp))
                    }
                    AnimatedVisibility(coreOpen || locked) { CorePermissionCards(core, false) { showAdb = true } }
                }
            }
            val libSec: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Game library
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("Game library", Modifier.weight(1f), trailing = "${games.size}/${Prefs.MAX_GAMES}", accent = GS.Cyan)
                        Spacer(Modifier.width(8.dp))
                        SmallButton("+ ADD", primary = false, onClick = onAddGames)
                    }
                    if (last == null) {
                        GlassCard(Modifier.fillMaxWidth(), corner = 20.dp, onClick = onAddGames) {
                            Text("No games yet", color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Add your games from List Apps.", color = GS.Dim, fontSize = 12.sp)
                        }
                    } else {
                        GameCover(last, Modifier.fillMaxWidth().height(160.dp), title = "") {
                            Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                                Pill("LAST PLAYED", GS.Cyan)
                                Spacer(Modifier.height(6.dp))
                                Text(AppRepo.label(ctx, last), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
                                Text("⏱ ${Prefs.fmtPlaytime(playtime[last] ?: 0)}", color = Color.White.copy(alpha = .8f), fontSize = 12.sp)
                            }
                            GlowButton("PLAY", Modifier.align(Alignment.BottomEnd).padding(14.dp), icon = Icons.Filled.PlayArrow, height = 42.dp) { openSpace(last) }
                        }
                        val others = games.filter { it != last }
                        if (others.isNotEmpty()) {
                            val ls = androidx.compose.foundation.lazy.rememberLazyListState()
                            LazyRow(Modifier.lazyFade(ls, horizontal = true), state = ls, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(others, key = { it }) { g ->
                                    GameCover(g, Modifier.width(132.dp).height(92.dp), subtitle = Prefs.fmtPlaytime(playtime[g] ?: 0)) { }
                                }
                            }
                        }
                    }
                }
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f).appear(1), verticalArrangement = Arrangement.spacedBy(14.dp)) { launchSec(); coreSec() }
                    Column(Modifier.weight(1f).appear(2)) { libSec() }
                }
            } else {
                Box(Modifier.appear(1)) { launchSec() }
                Box(Modifier.appear(2)) { coreSec() }
                Box(Modifier.appear(3)) { libSec() }
            }
            Spacer(Modifier.height(90.dp))
        }
    }
    if (showAdb) AdbDialog { showAdb = false }
    if (showStamina) StaminaDialog { showStamina = false }
}

@Composable
private fun MiniTile(label: String, value: String, color: Color, modifier: Modifier, action: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = .25f)).border(1.dp, color.copy(alpha = .25f), RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label.uppercase(), color = GS.Dim, fontSize = 9.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
            Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
        if (action != null) Box(Modifier.size(20.dp).clip(CircleShape).background(color.copy(alpha = .2f)), contentAlignment = Alignment.Center) {
            Text(action, color = color, fontSize = 13.sp, fontWeight = FontWeight.Black)
        }
    }
}

// =============================== LIST APPS ===============================

@Composable
private fun AppsScreen() {
    val ctx = LocalContext.current
    val games by Prefs.games.collectAsState()
    val apps by produceState<List<AppInfo>?>(null) { value = AppRepo.load(ctx) }
    var query by rememberSaveable { mutableStateOf("") }
    var onlyGames by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(6.dp))
        Text("List Apps", color = GS.Text, fontSize = 24.sp, fontWeight = FontWeight.Black)
        Text("Tap to add games to Game Space • ${games.size}/${Prefs.MAX_GAMES} added", color = GS.Dim, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                GlassField(query, { query = it }, "Search apps…", Modifier.fillMaxWidth())
                Icon(Icons.Filled.Search, null, tint = GS.Dim, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Segmented(listOf("all" to "All", "games" to "Games"), if (onlyGames) "games" else "all", Modifier.width(150.dp)) { onlyGames = it == "games" }
        }
        Spacer(Modifier.height(12.dp))
        val list = apps
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = GS.Red) }
        } else {
            val shown = remember(list, query, onlyGames) {
                list.filter { (!onlyGames || it.isGame) && (query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true)) }
            }
            val gs = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            LazyVerticalGrid(
                GridCells.Adaptive(330.dp), Modifier.lazyFade(gs), state = gs,
                verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 100.dp),
            ) {
                gridItems(shown, key = { it.pkg }) { app ->
                    val added = app.pkg in games
                    GlassCard(Modifier.fillMaxWidth(), corner = 16.dp, highlight = added, accent = GS.Cyan, padding = PaddingValues(10.dp), onClick = {
                        if (added) Prefs.removeGame(app.pkg)
                        else if (!Prefs.addGame(app.pkg)) ctx.toast("Game Library is full (${Prefs.MAX_GAMES})")
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(app.pkg, 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(app.label, color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    if (app.isGame) {
                                        Spacer(Modifier.width(6.dp)); Pill("GAME", GS.Violet)
                                    }
                                }
                                Text(app.pkg, color = GS.Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box(
                                Modifier.size(30.dp).clip(CircleShape).background(if (added) GS.Cyan.copy(alpha = .85f) else Color.White.copy(alpha = .06f))
                                    .border(1.dp, if (added) GS.Cyan else Color.White.copy(alpha = .2f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Icon(if (added) Icons.Filled.Check else Icons.Filled.Add, null, tint = if (added) GS.Bg else Color.White, modifier = Modifier.size(16.dp)) }
                        }
                    }
                }
            }
        }
    }
}

// =============================== SETTINGS ===============================

@Composable
private fun SettingsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val core by ShellManager.status.collectAsState()
    val fx by Prefs.effects.collectAsState()
    var backend by remember { mutableStateOf(Prefs.backend) }
    var autoBg by remember { mutableStateOf(Prefs.autoStopBackground) }
    var console by remember { mutableStateOf(false) }
    var adb by remember { mutableStateOf(false) }

    // Re-check permission status every time the user comes back from a system settings page.
    var permTick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) permTick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }
    val notifOk = remember(permTick) { AppPerms.notifications(ctx) }
    val overlayOk = remember(permTick) { AppPerms.overlay(ctx) }
    val batteryOk = remember(permTick) { AppPerms.batteryUnrestricted(ctx) }

    Column(
        Modifier.fillMaxSize().vScroll().padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(6.dp))
        Text("Settings", color = GS.Text, fontSize = 24.sp, fontWeight = FontWeight.Black)

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth > 600.dp
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                GlassCard(Modifier.fillMaxWidth().appear(1), corner = 20.dp) {
                    SectionTitle("App permissions", accent = GS.Cyan)
                    Text("Requested through Android's own dialogs and settings pages.", color = GS.Dim, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    PermRow("Notifications", "Shows active features and the DISABLE ALL button", notifOk) {
                        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else AppPerms.openNotificationSettings(ctx)
                    }
                    PermRow("Display over other apps", "Needed only for the in-game Floating monitor (HUD)", overlayOk) { AppPerms.openOverlaySettings(ctx) }
                    PermRow("Unrestricted battery", "Keeps the session alive while you play (optional)", batteryOk) { AppPerms.openBatterySettings(ctx) }
                }
                GlassCard(Modifier.fillMaxWidth().appear(2), corner = 20.dp) {
                    SectionTitle("Preferred core", trailing = "active: ${core.active?.label ?: "none"}", accent = GS.Violet)
                    Segmented(listOf("auto" to "Auto", "shizuku" to "Shizuku", "root" to "Root", "adb" to "LibADB"), backend, accent = GS.Violet) {
                        backend = it; Prefs.backend = it; ShellManager.onCoreChanged()
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Auto uses Root › Shizuku › LibADB, whichever is granted.", color = GS.Dim, fontSize = 11.sp)
                }
                GlassCard(Modifier.fillMaxWidth().appear(3), corner = 20.dp) {
                    SectionTitle("Session", accent = GS.Amber)
                    ToggleRow("Auto-off when game is in background", "Turns features off after 30s outside the game (default: only when the game is closed).", autoBg) {
                        autoBg = it; Prefs.autoStopBackground = it
                    }
                    ToggleRow("Visual effects", "Animated background, glow and sparks. Turn off on low-end devices.", fx) { Prefs.setEffects(it) }
                }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                GlassCard(Modifier.fillMaxWidth().appear(4), corner = 20.dp) {
                    SectionTitle("Tools", accent = GS.Blue)
                    SettingAction("Shell console", "Run any command through the active core") { console = true }
                    SettingAction("LibADB / Wireless debugging", "Pair, connect or disconnect") { adb = true }
                    if (com.zy.gamespace.ads.RewardAds.privacyOptionsRequired(ctx)) SettingAction("Ad privacy options", "Review or change your ad consent") {
                        ctx.findActivity()?.let { com.zy.gamespace.ads.RewardAds.showPrivacyOptions(it) }
                    }
                    SettingAction("Emergency restore", "Undo any leftover tweaks + reset resolution/density") {
                        scope.launch {
                            val sh = ShellManager.shell()
                            if (sh == null) ctx.toast("No core permission") else {
                                if (!BoostSession.isRunning) FeatureEngine.revert(sh, Prefs.pendingRevert)
                                sh.exec("wm size reset; wm density reset")
                                ctx.toast("Restored")
                            }
                        }
                    }
                }
                GlassCard(Modifier.fillMaxWidth().appear(5), corner = 20.dp) {
                    SectionTitle("About", accent = GS.Dim)
                    Text("Game Space ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • Player ${Prefs.playerId}", color = GS.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Tweaks are applied only while your game runs and restored automatically when it closes. Results depend on your device and Android version.",
                        color = GS.Dim, fontSize = 11.sp, lineHeight = 15.sp,
                    )
                }
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                GlassCard(Modifier.fillMaxWidth().appear(1), corner = 20.dp) {
                    SectionTitle("App permissions", accent = GS.Cyan)
                    Text("Requested through Android's own dialogs and settings pages.", color = GS.Dim, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    PermRow("Notifications", "Shows active features and the DISABLE ALL button", notifOk) {
                        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else AppPerms.openNotificationSettings(ctx)
                    }
                    PermRow("Display over other apps", "Needed only for the in-game Floating monitor (HUD)", overlayOk) { AppPerms.openOverlaySettings(ctx) }
                    PermRow("Unrestricted battery", "Keeps the session alive while you play (optional)", batteryOk) { AppPerms.openBatterySettings(ctx) }
                }
                GlassCard(Modifier.fillMaxWidth().appear(2), corner = 20.dp) {
                    SectionTitle("Preferred core", trailing = "active: ${core.active?.label ?: "none"}", accent = GS.Violet)
                    Segmented(listOf("auto" to "Auto", "shizuku" to "Shizuku", "root" to "Root", "adb" to "LibADB"), backend, accent = GS.Violet) {
                        backend = it; Prefs.backend = it; ShellManager.onCoreChanged()
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Auto uses Root › Shizuku › LibADB, whichever is granted.", color = GS.Dim, fontSize = 11.sp)
                }
                GlassCard(Modifier.fillMaxWidth().appear(3), corner = 20.dp) {
                    SectionTitle("Session", accent = GS.Amber)
                    ToggleRow("Auto-off when game is in background", "Turns features off after 30s outside the game (default: only when the game is closed).", autoBg) {
                        autoBg = it; Prefs.autoStopBackground = it
                    }
                    ToggleRow("Visual effects", "Animated background, glow and sparks. Turn off on low-end devices.", fx) { Prefs.setEffects(it) }
                }
                GlassCard(Modifier.fillMaxWidth().appear(4), corner = 20.dp) {
                    SectionTitle("Tools", accent = GS.Blue)
                    SettingAction("Shell console", "Run any command through the active core") { console = true }
                    SettingAction("LibADB / Wireless debugging", "Pair, connect or disconnect") { adb = true }
                    if (com.zy.gamespace.ads.RewardAds.privacyOptionsRequired(ctx)) SettingAction("Ad privacy options", "Review or change your ad consent") {
                        ctx.findActivity()?.let { com.zy.gamespace.ads.RewardAds.showPrivacyOptions(it) }
                    }
                    SettingAction("Emergency restore", "Undo any leftover tweaks + reset resolution/density") {
                        scope.launch {
                            val sh = ShellManager.shell()
                            if (sh == null) ctx.toast("No core permission") else {
                                if (!BoostSession.isRunning) FeatureEngine.revert(sh, Prefs.pendingRevert)
                                sh.exec("wm size reset; wm density reset")
                                ctx.toast("Restored")
                            }
                        }
                    }
                }
                GlassCard(Modifier.fillMaxWidth().appear(5), corner = 20.dp) {
                    SectionTitle("About", accent = GS.Dim)
                    Text("Game Space ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • Player ${Prefs.playerId}", color = GS.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Tweaks are applied only while your game runs and restored automatically when it closes. Results depend on your device and Android version.",
                        color = GS.Dim, fontSize = 11.sp, lineHeight = 15.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(90.dp))
    }
    if (console) ConsoleDialog { console = false }
    if (adb) AdbDialog { adb = false }
}

@Composable
private fun PermRow(title: String, desc: String, ok: Boolean, onAllow: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            StatusLine(ok, title)
            Text(desc, color = GS.Dim, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(start = 14.dp))
        }
        if (ok) Text("Allowed", color = GS.Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        else SmallButton("ALLOW", onClick = onAllow)
    }
}

@Composable
private fun ToggleRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = GS.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(desc, color = GS.Dim, fontSize = 11.sp, lineHeight = 15.sp)
        }
        NeonSwitch(checked, onChange = onChange)
    }
}

@Composable
private fun SettingAction(title: String, desc: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = GS.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(desc, color = GS.Dim, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Text("›", color = GS.Red, fontSize = 22.sp)
    }
}
