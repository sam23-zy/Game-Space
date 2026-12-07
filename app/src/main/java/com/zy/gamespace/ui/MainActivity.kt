package com.zy.gamespace.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.zy.gamespace.BuildConfig
import com.zy.gamespace.R
import com.zy.gamespace.core.AppInfo
import com.zy.gamespace.core.AppRepo
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.core.Stamina
import com.zy.gamespace.feature.FeatureEngine
import com.zy.gamespace.service.BoostSession
import com.zy.gamespace.service.SessionState
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val tab = mutableIntStateOf(0)

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        tab.intValue = intent?.getIntExtra(EXTRA_TAB, 0) ?: 0
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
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
    }
}

@Composable
private fun MainScreen(tab: Int, onTab: (Int) -> Unit) {
    Box(Modifier.fillMaxSize()) {
        SpaceBackground()
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab") { t ->
                    when (t) {
                        0 -> HomeScreen { onTab(1) }
                        1 -> AppsScreen()
                        else -> SettingsScreen()
                    }
                }
            }
            BottomBar(tab, onTab)
        }
    }
}

@Composable
private fun BottomBar(tab: Int, onTab: (Int) -> Unit) {
    val items = listOf(Triple("Home", Icons.Filled.Home, 0), Triple("List Apps", Icons.AutoMirrored.Filled.List, 1), Triple("Settings", Icons.Filled.Settings, 2))
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        GlassCard(Modifier.widthIn(max = 480.dp).fillMaxWidth(), corner = 24.dp, padding = PaddingValues(6.dp)) {
            Row(Modifier.fillMaxWidth()) {
                items.forEach { (label, icon, i) -> NavItem(label, icon, tab == i, Modifier.weight(1f)) { onTab(i) } }
            }
        }
    }
}

@Composable
private fun NavItem(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp))
            .background(if (selected) Brush.verticalGradient(listOf(GS.Red.copy(alpha = .35f), GS.Red.copy(alpha = .12f))) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
            .clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = if (selected) Color.White else GS.Dim, modifier = Modifier.size(22.dp))
        Text(label, color = if (selected) Color.White else GS.Dim, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

// =============================== HOME ===============================

@Composable
private fun HomeScreen(onAddGames: () -> Unit) {
    val ctx = LocalContext.current
    val core by ShellManager.status.collectAsState()
    val games by Prefs.games.collectAsState()
    val sel by Prefs.selections.collectAsState()
    val stamina by Stamina.state.collectAsState()
    val session by BoostSession.state.collectAsState()
    var showAdb by remember { mutableStateOf(false) }
    KeepRefreshing({ Stamina.refresh() })

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 600.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_logo), null, Modifier.size(width = 44.dp, height = 32.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("GAME SPACE", color = GS.Text, fontWeight = FontWeight.Black, fontSize = 24.sp, letterSpacing = 4.sp)
                    Text("Shizuku • Root • LibADB", color = GS.Red, fontSize = 11.sp, letterSpacing = 2.sp)
                }
                if (session is SessionState.Active) Pill("BOOSTING", GS.Green)
            }

            // Stamina
            GlassCard(Modifier.fillMaxWidth()) {
                StaminaBar(
                    stamina.value, stamina.max,
                    if (stamina.value >= stamina.max) "Full • each run costs ${Stamina.COST}"
                    else "+1 in ${Stamina.fmt(stamina.nextInMs)} • full in ${Stamina.fmt(stamina.fullInMs)} • each run costs ${Stamina.COST}",
                )
            }

            // Core permissions
            Column {
                SectionTitle("Core permission", trailing = if (core.anyGranted) "ready" else "grant one")
                CorePermissionCards(core, wide) { showAdb = true }
            }

            // OPEN / RUN GAME SPACE
            GlowButton(
                text = if (core.anyGranted) "OPEN GAME SPACE" else "LOCKED",
                sub = if (core.anyGranted) "Core: ${core.active?.label ?: "ready"} • ${games.size} games • ${sel.size} features"
                else "Grant Shizuku, Root or LibADB first",
                icon = if (core.anyGranted) Icons.Filled.PlayArrow else Icons.Filled.Lock,
                enabled = core.anyGranted,
                height = 64.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                ctx.startActivity(Intent(ctx, GameSpaceActivity::class.java))
            }

            // Quick info
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoTile("Games", games.size.toString(), Modifier.weight(1f), onClick = onAddGames)
                InfoTile("Features", sel.size.toString(), Modifier.weight(1f))
                InfoTile("Display", "${FeatureEngine.maxRefresh(ctx).toInt()}Hz", Modifier.weight(1f))
            }
            GlassCard(Modifier.fillMaxWidth()) {
                SectionTitle("Device")
                DeviceRow("Model", "${Build.MANUFACTURER} ${Build.MODEL}")
                DeviceRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                DeviceRow("Chipset", if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE)
                DeviceRow("ABI", Build.SUPPORTED_ABIS.firstOrNull() ?: "?")
                DeviceRow("Root features", if (core.hasRoot) "available" else "need root")
            }
            if (games.isEmpty()) {
                GlassCard(Modifier.fillMaxWidth(), onClick = onAddGames) {
                    Text("No games yet", color = GS.Text, fontWeight = FontWeight.Bold)
                    Text("Open List Apps and add your games to Game Space.", color = GS.Dim, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (showAdb) AdbDialog { showAdb = false }
}

@Composable
private fun InfoTile(label: String, value: String, modifier: Modifier, onClick: (() -> Unit)? = null) {
    GlassCard(modifier, padding = PaddingValues(12.dp), onClick = onClick) {
        Text(value, color = GS.Text, fontSize = 20.sp, fontWeight = FontWeight.Black)
        Text(label.uppercase(), color = GS.Dim, fontSize = 10.sp, letterSpacing = 1.5.sp)
    }
}

@Composable
private fun DeviceRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, color = GS.Dim, fontSize = 12.sp, modifier = Modifier.width(110.dp))
        Text(v, color = GS.Text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("LIST APPS", color = GS.Text, fontWeight = FontWeight.Black, fontSize = 22.sp, letterSpacing = 3.sp, modifier = Modifier.padding(top = 8.dp))
        Text("Add games to Game Space • ${games.size} added", color = GS.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                GlassField(query, { query = it }, "Search apps…", Modifier.fillMaxWidth())
                Icon(Icons.Filled.Search, null, tint = GS.Dim, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            SmallButton(if (onlyGames) "GAMES" else "ALL", primary = onlyGames) { onlyGames = !onlyGames }
        }
        Spacer(Modifier.height(10.dp))
        val list = apps
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = GS.Red) }
        } else {
            val shown = remember(list, query, onlyGames) {
                list.filter { (!onlyGames || it.isGame) && (query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true)) }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                items(shown, key = { it.pkg }) { app ->
                    val added = app.pkg in games
                    GlassCard(Modifier.fillMaxWidth(), highlight = added, padding = PaddingValues(10.dp), onClick = {
                        if (added) Prefs.removeGame(app.pkg) else Prefs.addGame(app.pkg)
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(app.pkg, 42.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(app.label, color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    if (app.isGame) {
                                        Spacer(Modifier.width(6.dp)); Pill("GAME")
                                    }
                                }
                                Text(app.pkg, color = GS.Dim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box(
                                Modifier.size(34.dp).clip(RoundedCornerShape(17.dp))
                                    .background(if (added) GS.Red else Color.White.copy(alpha = .06f))
                                    .border(1.dp, GS.Red.copy(alpha = .6f), RoundedCornerShape(17.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(if (added) Icons.Filled.Check else Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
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

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("SETTINGS", color = GS.Text, fontWeight = FontWeight.Black, fontSize = 22.sp, letterSpacing = 3.sp)

        GlassCard(Modifier.fillMaxWidth()) {
            SectionTitle("Preferred core", trailing = "active: ${core.active?.label ?: "none"}")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("auto" to "Auto", "shizuku" to "Shizuku", "root" to "Root", "adb" to "LibADB").forEach { (k, l) ->
                    SmallButton(l, Modifier.weight(1f), primary = backend == k) {
                        backend = k; Prefs.backend = k; ShellManager.onCoreChanged()
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Auto uses Root › Shizuku › LibADB, whichever is granted.", color = GS.Dim, fontSize = 11.sp)
        }

        GlassCard(Modifier.fillMaxWidth()) {
            SectionTitle("Session")
            ToggleRow("Auto-off when game is in background", "Turns features off after 30s outside the game (default: only when the game is closed).", autoBg) {
                autoBg = it; Prefs.autoStopBackground = it
            }
            ToggleRow("Visual effects", "Animated background, glow and sparks. Turn off on low-end devices.", fx) { Prefs.setEffects(it) }
        }

        GlassCard(Modifier.fillMaxWidth()) {
            SectionTitle("Tools")
            SettingAction("Shell console", "Run any command through the active core") { console = true }
            SettingAction("LibADB / Wireless debugging", "Pair, connect or disconnect") { adb = true }
            SettingAction("Auto-grant app permissions", "Notifications, overlay (HUD), usage access, battery whitelist") {
                scope.launch { ctx.toast(ShellManager.grantOwnPermissions()) }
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

        GlassCard(Modifier.fillMaxWidth()) {
            SectionTitle("Stamina")
            Text(
                "Max ${Stamina.MAX} stamina. Each game run costs ${Stamina.COST}. Regenerates +1 every ${Stamina.REGEN_MS / 60000} minutes.",
                color = GS.Dim, fontSize = 12.sp,
            )
        }

        GlassCard(Modifier.fillMaxWidth()) {
            SectionTitle("About")
            Text("Game Space ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = GS.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("Tweaks are applied only while your game runs and are restored automatically when it closes. Some features depend on your device and Android version.", color = GS.Dim, fontSize = 11.sp)
        }
        Spacer(Modifier.height(8.dp))
    }
    if (console) ConsoleDialog { console = false }
    if (adb) AdbDialog { adb = false }
}

@Composable
private fun ToggleRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = GS.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(desc, color = GS.Dim, fontSize = 11.sp, lineHeight = 15.sp)
        }
        NeonSwitch(checked, onChange = onChange)
    }
}

@Composable
private fun SettingAction(title: String, desc: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = GS.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(desc, color = GS.Dim, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Text("›", color = GS.Red, fontSize = 22.sp)
    }
}
