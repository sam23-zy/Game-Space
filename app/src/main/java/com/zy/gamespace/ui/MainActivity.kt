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
        ShellManager.refreshShizuku()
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
            AnimatedContent(tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab") { t ->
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
            Modifier.clip(RoundedCornerShape(32.dp)).background(Color(0xFA140709))
                .border(1.dp, GS.Red.copy(alpha = .3f), RoundedCornerShape(32.dp)).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEach { (i, label, icon) -> NavPill(label, icon, tab == i) { onTab(i) } }
        }
    }
}

@Composable
private fun NavPill(label: String, icon: Painter, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(48.dp).clip(RoundedCornerShape(24.dp))
            .background(if (selected) GS.Red.copy(alpha = .22f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = if (selected) 20.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, tint = if (selected) GS.RedSoft else GS.Dim, modifier = Modifier.size(24.dp))
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Text(label, color = GS.RedSoft, fontWeight = FontWeight.Bold, fontSize = 15.sp)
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

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 600.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Home", color = GS.Text, fontSize = 34.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text("PLAYER ID", color = GS.Dim, fontSize = 10.sp, letterSpacing = 3.sp)
                    Text(Prefs.playerId, color = GS.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                }
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(GS.Red.copy(alpha = .08f)).border(1.dp, GS.Red.copy(alpha = .5f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Person, null, tint = GS.RedSoft) }
            }

            // Hero
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(118.dp).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFF3B0A14), Color(0xFF0B0306))))
                        .border(2.dp, Brush.sweepGradient(listOf(GS.Red, Color.Transparent, GS.RedSoft, Color.Transparent, GS.Red)), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Image(painterResource(R.drawable.ic_logo), null, Modifier.size(width = 64.dp, height = 46.dp)) }
                Spacer(Modifier.width(18.dp))
                Column {
                    Text("GAME BOOSTER", color = GS.Red, fontSize = 11.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Bold)
                    Text("GAME SPACE", color = GS.Text, fontSize = 30.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Black)
                    Text("v${BuildConfig.VERSION_NAME}", color = GS.Dim, fontSize = 13.sp)
                }
            }

            // Enter Game Space + stamina
            GlassCard(Modifier.fillMaxWidth(), corner = 28.dp, padding = PaddingValues(18.dp), highlight = session is SessionState.Active) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { openSpace() }) {
                    Box(
                        Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = .06f)).border(1.dp, Color.White.copy(alpha = .1f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Image(painterResource(R.drawable.ic_logo), null, Modifier.size(width = 30.dp, height = 22.dp)) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (core.anyGranted) "Enter" else "Locked", color = GS.Dim, fontSize = 13.sp)
                        Text("Game Space", color = GS.Text, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    }
                    Box(
                        Modifier.size(50.dp).clip(CircleShape).background(if (core.anyGranted) Color.White else Color.White.copy(alpha = .1f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (core.anyGranted) Text("→", color = GS.Bg, fontSize = 24.sp, fontWeight = FontWeight.Black)
                        else Icon(Icons.Filled.Lock, null, tint = GS.Dim, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.height(14.dp))
                Divider()
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(CircleShape).border(2.dp, GS.Amber.copy(alpha = .7f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_bolt), null, tint = GS.Amber, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Stamina", color = GS.Dim, fontSize = 12.sp)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${stamina.value}", color = GS.Text, fontSize = 22.sp, fontWeight = FontWeight.Black)
                            Text(" / ${stamina.max}", color = GS.Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 3.dp))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = .08f))) {
                        Box(Modifier.fillMaxWidth(stamina.value / stamina.max.toFloat()).fillMaxHeight().background(Brush.horizontalGradient(listOf(GS.RedDeep, GS.Red, GS.Amber))))
                    }
                    Spacer(Modifier.width(14.dp))
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(GS.Red.copy(alpha = .85f)).clickable { showStamina = true },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                }
                if (stamina.value < stamina.max) Text(
                    "+1 in ${Stamina.fmt(stamina.nextInMs)} • full in ${Stamina.fmt(stamina.fullInMs)}",
                    color = GS.Faint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp, start = 46.dp),
                )
            }

            // Core permission
            Column {
                SectionTitle("Core permission", trailing = if (core.anyGranted) "ready ✔" else "grant one to unlock")
                CorePermissionCards(core, wide) { showAdb = true }
            }

            // Game library
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Game Library", color = GS.Text, fontSize = 22.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.width(8.dp))
                Text("${games.size} / ${Prefs.MAX_GAMES}", color = GS.Dim, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Row(
                    Modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = .06f)).clickable(onClick = onAddGames)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Add", color = GS.Text, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.Add, null, tint = GS.Text, modifier = Modifier.size(18.dp))
                }
            }
            if (last == null) {
                GlassCard(Modifier.fillMaxWidth(), corner = 26.dp, onClick = onAddGames) {
                    Text("No games yet", color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Add your games from List Apps.", color = GS.Dim, fontSize = 13.sp)
                }
            } else {
                GameCover(last, Modifier.fillMaxWidth().height(220.dp), title = "") {
                    Column(Modifier.align(Alignment.TopStart).padding(20.dp)) {
                        Text("LAST PLAYED", color = GS.RedSoft, fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(AppRepo.label(ctx, last), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
                        Text("⏱ ${Prefs.fmtPlaytime(playtime[last] ?: 0)}", color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
                    }
                    GlowButton("PLAY", Modifier.align(Alignment.BottomStart).padding(18.dp), icon = Icons.Filled.PlayArrow, height = 50.dp) { openSpace(last) }
                }
                val others = games.filter { it != last }
                if (others.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(others, key = { it }) { g ->
                            GameCover(g, Modifier.width(150.dp).height(110.dp), subtitle = Prefs.fmtPlaytime(playtime[g] ?: 0)) { }
                        }
                    }
                }
            }
            Spacer(Modifier.height(90.dp))
        }
    }
    if (showAdb) AdbDialog { showAdb = false }
    if (showStamina) GlassDialog({ showStamina = false }, "Stamina") {
        Text(
            "Max ${Stamina.MAX} stamina. Every RUN GAME costs ${Stamina.COST}.\n" +
                "Stamina refills by itself: +1 every ${Stamina.REGEN_MS / 60000} minutes " +
                "(${Stamina.COST} in ${Stamina.COST * Stamina.REGEN_MS / 3_600_000} hours).",
            color = GS.Dim, fontSize = 13.sp, lineHeight = 19.sp,
        )
        Spacer(Modifier.height(12.dp))
        StaminaBar(stamina.value, stamina.max, if (stamina.value < stamina.max) "Full in ${Stamina.fmt(stamina.fullInMs)}" else "Full")
        Spacer(Modifier.height(14.dp))
        SmallButton("OK", modifier = Modifier.align(Alignment.End)) { showStamina = false }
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
        Text("List Apps", color = GS.Text, fontSize = 34.sp, fontWeight = FontWeight.Black)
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
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 100.dp)) {
                items(shown, key = { it.pkg }) { app ->
                    val added = app.pkg in games
                    GlassCard(Modifier.fillMaxWidth(), corner = 18.dp, highlight = added, padding = PaddingValues(10.dp), onClick = {
                        if (added) Prefs.removeGame(app.pkg)
                        else if (!Prefs.addGame(app.pkg)) ctx.toast("Game Library is full (${Prefs.MAX_GAMES})")
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(app.pkg, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(app.label, color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    if (app.isGame) {
                                        Spacer(Modifier.width(6.dp)); Pill("GAME")
                                    }
                                }
                                Text(app.pkg, color = GS.Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(if (added) GS.Red else Color.White.copy(alpha = .06f))
                                    .border(1.dp, GS.Red.copy(alpha = .6f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Icon(if (added) Icons.Filled.Check else Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(6.dp))
        Text("Settings", color = GS.Text, fontSize = 34.sp, fontWeight = FontWeight.Black)

        GlassCard(Modifier.fillMaxWidth(), corner = 24.dp) {
            SectionTitle("App permissions")
            Text("Requested through Android's own dialogs and settings pages.", color = GS.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            PermRow("Notifications", "Shows active features and the DISABLE ALL button", notifOk) {
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else AppPerms.openNotificationSettings(ctx)
            }
            PermRow("Display over other apps", "Needed only for the in-game Floating monitor (HUD)", overlayOk) { AppPerms.openOverlaySettings(ctx) }
            PermRow("Unrestricted battery", "Keeps the session alive while you play (optional)", batteryOk) { AppPerms.openBatterySettings(ctx) }
        }

        GlassCard(Modifier.fillMaxWidth(), corner = 24.dp) {
            SectionTitle("Preferred core", trailing = "active: ${core.active?.label ?: "none"}")
            Segmented(listOf("auto" to "Auto", "shizuku" to "Shizuku", "root" to "Root", "adb" to "LibADB"), backend) {
                backend = it; Prefs.backend = it; ShellManager.onCoreChanged()
            }
            Spacer(Modifier.height(6.dp))
            Text("Auto uses Root › Shizuku › LibADB, whichever is granted.", color = GS.Dim, fontSize = 11.sp)
        }

        GlassCard(Modifier.fillMaxWidth(), corner = 24.dp) {
            SectionTitle("Session")
            ToggleRow("Auto-off when game is in background", "Turns features off after 30s outside the game (default: only when the game is closed).", autoBg) {
                autoBg = it; Prefs.autoStopBackground = it
            }
            ToggleRow("Visual effects", "Animated background, glow and sparks. Turn off on low-end devices.", fx) { Prefs.setEffects(it) }
        }

        GlassCard(Modifier.fillMaxWidth(), corner = 24.dp) {
            SectionTitle("Tools")
            SettingAction("Shell console", "Run any command through the active core") { console = true }
            SettingAction("LibADB / Wireless debugging", "Pair, connect or disconnect") { adb = true }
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

        GlassCard(Modifier.fillMaxWidth(), corner = 24.dp) {
            SectionTitle("About")
            Text("Game Space ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • Player ${Prefs.playerId}", color = GS.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(
                "Tweaks are applied only while your game runs and restored automatically when it closes. Results depend on your device and Android version.",
                color = GS.Dim, fontSize = 11.sp, lineHeight = 15.sp,
            )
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
