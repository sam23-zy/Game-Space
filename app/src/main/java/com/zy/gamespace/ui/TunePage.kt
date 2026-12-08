package com.zy.gamespace.ui

import com.zy.gamespace.feature.Resetter

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zy.gamespace.R
import com.zy.gamespace.core.AppRepo
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.feature.Cat
import com.zy.gamespace.feature.Feature
import com.zy.gamespace.feature.FeatureEngine
import com.zy.gamespace.feature.Features
import com.zy.gamespace.shell.CoreStatus
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.launch
import com.zy.gamespace.feature.RunState
import com.zy.gamespace.feature.TaskRunner
import com.zy.gamespace.feature.Tasks
import com.zy.gamespace.feature.ToolGroups
import com.zy.gamespace.feature.ToolStatus

@Composable
fun GamePicker(games: List<String>, selected: String?, onSelect: (String) -> Unit) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = .05f))
                .border(1.dp, GS.Violet.copy(alpha = .45f), RoundedCornerShape(18.dp))
                .clickable(enabled = games.isNotEmpty()) { open = true }.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected != null) AppIcon(selected, 32.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.widthIn(max = 170.dp)) {
                Text(selected?.let { AppRepo.label(ctx, it) } ?: "No game", color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Per-game settings", color = GS.Dim, fontSize = 10.sp)
            }
            Spacer(Modifier.width(6.dp))
            Text("▾", color = GS.Dim, fontSize = 16.sp)
        }
        DropdownMenu(open, onDismissRequest = { open = false }, modifier = Modifier.background(GS.Surface)) {
            games.forEach { g ->
                DropdownMenuItem(
                    text = { Text(AppRepo.label(ctx, g), color = GS.Text) },
                    leadingIcon = { AppIcon(g, 24.dp) },
                    onClick = { onSelect(g); open = false },
                )
            }
        }
    }
}

@Composable
fun TunePage(games: List<String>, selected: String?, onSelect: (String) -> Unit, core: CoreStatus, stamina: Int, max: Int, onTool: (String) -> Unit) {
    val ctx = LocalContext.current
    val all by Prefs.gameSettings.collectAsState()
    val sel = remember(all, selected) { Prefs.settingsFor(selected) }
    val pkg = selected
    fun set(id: String, v: String?) {
        if (pkg != null) setFeature(pkg, id, v) else ctx.toast("Add a game first")
    }
    val maxHz = remember { FeatureEngine.maxRefresh(ctx) }
    val sdk = Build.VERSION.SDK_INT

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PageHeader("Game Space", "Tuning", Modifier.weight(1f))
            GamePicker(games, selected, onSelect)
            Spacer(Modifier.width(10.dp))
            val scope = rememberCoroutineScope()
            val busy by UiBusy.state.collectAsState()
            SmallButton("↺ Reset to default", primary = false, enabled = pkg != null && busy == null) {
                val p = pkg ?: return@SmallButton
                scope.launch {
                    val msg = UiBusy.run("RESETTING", "All features • ${AppRepo.label(ctx, p)}") {
                        Resetter.reset(ctx, p, Resetter.Scope.ALL)
                    }
                    ctx.toast(msg)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(Modifier.weight(1f)) {
            val twoCol = maxWidth > 620.dp
            val boxW = maxWidth
            val graphics: @Composable ColumnScope.() -> Unit = {
                PanelTitle(R.drawable.ic_nav_tune, "Graphics", GS.Violet)
                val wide = boxW > 760.dp || !twoCol
                SettingRow(
                    "Refresh rate", if (maxHz < 143) "${maxHz.toInt()} Hz max on this phone" else null, wide = wide,
                ) {
                    val opts = listOf("off" to "Auto", "60" to "60", "90" to "90", "120" to "120", "144" to "144")
                    Segmented(opts, sel["refresh"] ?: "off", disabled = opts.map { it.first }.filter { it != "off" && it.toFloat() > maxHz + 1 }.toSet(), accent = GS.Violet) {
                        set("refresh", it.takeIf { v -> v != "off" })
                    }
                }
                Divider()
                var sat by remember(sel["saturation"]) { mutableFloatStateOf(sel["saturation"]?.toFloatOrNull() ?: 1f) }
                SettingRow("Color saturation", "%.1fx".format(sat), subColor = GS.Violet, wide = wide) {
                    Column {
                        RedSlider(sat, { sat = it }, 0.8f..2.0f, steps = 11, onDone = {
                            set("saturation", if (kotlin.math.abs(sat - 1f) < 0.05f) null else "%.1f".format(java.util.Locale.US, sat))
                        }, accent = GS.Violet)
                        Row {
                            Text("0.8x", color = GS.Faint, fontSize = 10.sp, modifier = Modifier.weight(1f)); Text("2.0x", color = GS.Faint, fontSize = 10.sp)
                        }
                    }
                }
                Divider()
                SettingRow("Color mode", "Depends on your screen", wide = wide) {
                    Segmented(listOf("off" to "Auto", "0" to "Natural", "1" to "Vivid", "2" to "Contrast"), sel["color_mode"] ?: "off", accent = GS.Violet) {
                        set("color_mode", it.takeIf { v -> v != "off" })
                    }
                }
                Divider()
                var res by remember(sel["lw_texture"]) { mutableFloatStateOf(sel["lw_texture"]?.toFloatOrNull() ?: 1f) }
                SettingRow(
                    "Game resolution", "${(res * 100).toInt()}% · ${if (res >= 0.99f) "Native" else if (sdk >= 33) "Downscaled" else "Global"}",
                    badge = if (sdk >= 33) "Android 13+" else "Global", subColor = GS.Violet, wide = wide,
                ) {
                    Column {
                        RedSlider(res, { res = it }, 0.5f..1f, steps = 9, onDone = {
                            set("lw_texture", if (res >= 0.99f) null else "%.2f".format(java.util.Locale.US, res))
                        }, accent = GS.Violet)
                        Row {
                            Text("50%", color = GS.Faint, fontSize = 10.sp, modifier = Modifier.weight(1f)); Text("100%", color = GS.Faint, fontSize = 10.sp)
                        }
                    }
                }
                Divider()
                SettingRow("FPS limit", if (sdk < 33) "Android 13+ only" else null, wide = wide) {
                    Segmented(listOf("30" to "30", "60" to "60", "90" to "90", "120" to "120", "max" to "Max"), sel["fps_target"] ?: "max", enabled = sdk >= 33, accent = GS.Violet) {
                        set("fps_target", it.takeIf { v -> v != "max" })
                    }
                }
                Divider()
                SettingRow("Anti-aliasing 4x MSAA", "Applies after the game restarts", wide = true) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        NeonSwitch(sel.containsKey("msaa")) { set("msaa", if (it) "1" else null) }
                    }
                }
                Divider()
                SettingRow("Graphics driver", if (sdk < 29) "Android 10+ only" else null, wide = wide) {
                    Segmented(
                        listOf("default" to "Default", "game" to "Game Driver", "angle" to "ANGLE"), sel["gpu_driver"] ?: "default", enabled = sdk >= 29,
                        subLabels = mapOf("default" to "System", "game" to "Updatable", "angle" to "Vulkan"),
                     accent = GS.Violet) { set("gpu_driver", it.takeIf { v -> v != "default" }) }
                }
                Divider()
                SettingRow("Brightness lock", null, wide = wide) {
                    Segmented(listOf("off" to "Auto", "128" to "50%", "192" to "75%", "255" to "100%"), sel["brightness"] ?: "off", accent = GS.Violet) {
                        set("brightness", it.takeIf { v -> v != "off" })
                    }
                }
                Divider()
                FeatureSwitch(Features["landscape"]!!, sel, core, ::set)
                FeatureSwitch(Features["skiavk"]!!, sel, core, ::set)
            }
            val performance: @Composable ColumnScope.() -> Unit = {
                PanelTitle(R.drawable.ic_nav_perf, "Performance", GS.RedSoft)
                SettingRow("Game Mode", if (sdk < 31) "Android 12+ only" else null, wide = false) {
                    Segmented(listOf("standard" to "Standard", "performance" to "Boost", "battery" to "Saver"), sel["game_mode"] ?: "standard", enabled = sdk >= 31) {
                        set("game_mode", it.takeIf { v -> v != "standard" })
                    }
                }
                Divider()
                SettingRow("System animation", null, wide = false) {
                    Segmented(listOf("1" to "Normal", "0.5" to "Fast", "0" to "Off"), sel["anim"] ?: "1") {
                        set("anim", it.takeIf { v -> v != "1" })
                    }
                }
                Divider()
                listOf("perf_mode", "thermal", "kill_bg", "protect", "doze_off", "saver_off", "battery_saver").forEach { FeatureSwitch(Features[it]!!, sel, core, ::set) }
                Section(Cat.NETWORK, sel, core, ::set)
                Section(Cat.FOCUS, sel, core, ::set)
                Section(Cat.ROOT, sel, core, ::set)
                Section(Cat.MONITOR, sel, core, ::set)
                ToolsSection(selected, core, onTool)
                Spacer(Modifier.height(8.dp))
                Text("All settings are restored when you exit the game.", color = GS.Faint, fontSize = 11.sp)
            }
            if (twoCol) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    GlassCard(Modifier.weight(0.6f).fillMaxHeight(), corner = 24.dp) {
                        Column(Modifier.vScroll()) { graphics() }
                    }
                    GlassCard(Modifier.weight(0.4f).fillMaxHeight(), corner = 24.dp) {
                        Column(Modifier.vScroll()) { performance() }
                    }
                }
            } else {
                GlassCard(Modifier.fillMaxSize(), corner = 24.dp) {
                    Column(Modifier.vScroll()) {
                        graphics(); Spacer(Modifier.height(16.dp)); performance()
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelTitle(icon: Int, title: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
        Icon(painterResource(icon), null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(title.uppercase(), color = GS.Text, fontSize = 13.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
    }
    Divider()
}

@Composable
private fun Section(cat: Cat, sel: Map<String, String>, core: CoreStatus, set: (String, String?) -> Unit) {
    Spacer(Modifier.height(14.dp))
    Text(cat.title.uppercase(), color = GS.Violet, fontSize = 11.sp, letterSpacing = 2.5.sp, fontWeight = FontWeight.Bold)
    if (cat == Cat.ROOT && !core.hasRoot) Text("Needs Root (su) or Shizuku in root mode.", color = GS.Amber, fontSize = 11.sp)
    Features.all.filter { it.cat == cat }.forEach { FeatureSwitch(it, sel, core, set) }
}

/** A toggle for one feature, with option chips when it has choices. */
@Composable
fun FeatureSwitch(f: Feature, sel: Map<String, String>, core: CoreStatus, set: (String, String?) -> Unit) {
    val supported = FeatureEngine.isSupported(f, core.hasRoot)
    val v = sel[f.id]
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f.title, color = if (supported) GS.Text else GS.Faint, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    if (f.root) {
                        Spacer(Modifier.width(6.dp)); Pill("ROOT", GS.Amber)
                    }
                    if (f.experimental) {
                        Spacer(Modifier.width(6.dp)); Pill("EXP", GS.RedSoft)
                    }
                    if (Build.VERSION.SDK_INT < f.minSdk) {
                        Spacer(Modifier.width(6.dp)); Pill("API ${f.minSdk}+", GS.Dim)
                    }
                }
                Text(f.desc, color = GS.Dim, fontSize = 11.sp, lineHeight = 14.sp)
            }
            NeonSwitch(v != null, enabled = supported) { set(f.id, if (it) f.defaultValue else null) }
        }
        if (f.options.isNotEmpty() && v != null && supported) {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.hScroll(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                f.options.forEach { o ->
                    val s = o.value == v
                    Text(
                        o.label, color = if (s) Color.White else GS.Dim, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(if (s) GS.Red else Color.White.copy(alpha = .05f))
                            .border(1.dp, GS.Red.copy(alpha = if (s) 1f else .3f), RoundedCornerShape(9.dp))
                            .clickable { set(f.id, o.value) }.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

// ---------------- one-shot tools (each opens its own Task page) ----------------

@Composable
private fun ToolsSection(selected: String?, core: CoreStatus, onTool: (String) -> Unit) {
    val ctx = LocalContext.current
    val cur by TaskRunner.state.collectAsState()
    val history by TaskRunner.history.collectAsState()
    val snaps by ToolStatus.snaps.collectAsState()
    androidx.compose.runtime.LaunchedEffect(selected, core.anyGranted, core.hasRoot) { ToolStatus.refreshAll(ctx, selected, core.anyGranted, core.hasRoot) }
    Spacer(Modifier.height(14.dp))
    Text("TOOLS", color = GS.Blue, fontSize = 11.sp, letterSpacing = 2.5.sp, fontWeight = FontWeight.Bold)
    Text("Similar tools share one page with live status, steps and the result.", color = GS.Faint, fontSize = 11.sp)
    Spacer(Modifier.height(4.dp))
    ToolGroups.all.forEach { g ->
        val running = cur?.taskId in g && cur?.state == RunState.RUNNING
        val last = g.actions.mapNotNull { history[it.id] }.maxByOrNull { it.endedAt ?: 0L }
        val accent = groupColor(g.kind)
        val snap = snaps[g.id]
        Row(
            Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .035f))
                .border(1.dp, if (running) accent.copy(alpha = .6f) else GS.Line, RoundedCornerShape(14.dp))
                .clickable { onTool(g.id) }.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(groupIcon(g.id), 36.dp, accent)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(g.title, color = GS.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(6.dp))
                    Text(g.actions.joinToString(" · ") { it.short }, color = GS.Faint, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // Live status headline (Unknown without a core).
                val head = snap?.items?.take(2)?.joinToString("  •  ") { "${it.label}: ${it.value}" }
                Text(
                    when {
                        snap == null || (snap.loading && snap.items.isEmpty()) -> "Reading status…"
                        else -> head ?: ""
                    },
                    color = if (snap?.items?.any { it.value == "Unknown" } == true) GS.Faint else accent,
                    fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (running || last != null) Text(
                    if (running) "Running ${Tasks[cur?.taskId ?: ""]?.short ?: ""}…" else "Last: ${Tasks[last!!.taskId]?.short} • ${last.summary ?: ""}",
                    color = when {
                        running -> GS.Amber
                        last?.state == RunState.FAILED -> GS.Red
                        else -> GS.Green
                    },
                    fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (running) CircularProgressIndicator(Modifier.size(16.dp), color = accent, strokeWidth = 2.dp)
            else Text("›", color = accent, fontSize = 20.sp)
        }
    }
}
