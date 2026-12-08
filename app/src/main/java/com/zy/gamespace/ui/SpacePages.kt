package com.zy.gamespace.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zy.gamespace.R
import com.zy.gamespace.core.HeavyApp
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.core.ProcessRepo
import com.zy.gamespace.core.Stamina
import com.zy.gamespace.monitor.Stats
import com.zy.gamespace.service.SessionState
import kotlinx.coroutines.launch

// =============================== PERFORMANCE ===============================

@Composable
fun PerformancePage(s: Stats, h: History, games: Set<String>, coreOk: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var metric by remember { mutableStateOf("CPU") }
    var apps by remember { mutableStateOf<List<HeavyApp>?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun reload() {
        apps = if (coreOk) ProcessRepo.heavyApps(ctx, games + ctx.packageName) else null
    }
    LaunchedEffect(coreOk) { reload() }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.Top) {
            PageHeader("Game Space", "Performance", Modifier.weight(1f))
            TempChip(s)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlassCard(Modifier.weight(0.6f).fillMaxHeight(), corner = 24.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricBox("CPU", s.cpu?.let { "$it%" } ?: s.cpuMhz?.let { "${it}MHz" } ?: "—", Modifier.weight(1f), GS.RedSoft, metric == "CPU", GS.RedSoft) { metric = "CPU" }
                    MetricBox("GPU", s.gpu?.let { "$it%" } ?: s.gpuMhz?.let { "${it}MHz" } ?: if (s.gpuHidden) "Hidden" else "—", Modifier.weight(1f), GS.Violet, metric == "GPU", GS.Violet) { metric = "GPU" }
                    MetricBox("RAM", "${s.ramPct}%", Modifier.weight(1f), GS.Cyan, metric == "RAM", GS.Cyan) { metric = "RAM" }
                    MetricBox("FPS", s.fps?.toString() ?: "${com.zy.gamespace.feature.FeatureEngine.maxRefresh(ctx).toInt()} Hz", Modifier.weight(1f), GS.Green, metric == "FPS", GS.Green) { metric = "FPS" }
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = .35f)).padding(12.dp)
                ) {
                    val (list, max) = when (metric) {
                        "GPU" -> h.gpu to 100f
                        "RAM" -> h.ram to 100f
                        "FPS" -> h.fps to 144f
                        else -> h.cpu to 100f
                    }
                    val chartColor = when (metric) { "GPU" -> GS.Violet; "RAM" -> GS.Cyan; "FPS" -> GS.Green; else -> GS.RedSoft }
                    LineChart(list.toList(), max, Modifier.fillMaxSize().padding(bottom = 16.dp), chartColor)
                    if (list.isEmpty()) Text(
                        when {
                            metric == "GPU" && s.gpuHidden -> "This phone does not let apps read GPU load" +
                                (s.gpuMhz?.let { " • GPU clock $it MHz" } ?: "") + "\nWith Root it can usually be read."
                            coreOk || (metric == "GPU" && s.gpu != null) -> "Collecting…"
                            else -> "Grant a core permission to read $metric"
                        },
                        color = GS.Faint, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp),
                    )
                    Text("60 SEC", color = GS.Faint, fontSize = 10.sp, letterSpacing = 2.sp, modifier = Modifier.align(Alignment.BottomStart))
                    Text("NOW", color = GS.Faint, fontSize = 10.sp, letterSpacing = 2.sp, modifier = Modifier.align(Alignment.BottomEnd))
                }
            }
            GlassCard(Modifier.weight(0.4f).fillMaxHeight(), corner = 24.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Clear RAM", color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text("${s.ramPct}%", color = GS.Text, fontWeight = FontWeight.Black, fontSize = 18.sp)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlowButton("CLEAR RAM", Modifier.weight(1f), height = 42.dp, enabled = coreOk && !busy, colors = listOf(Color(0xFF1B7FA3), GS.Cyan, Color(0xFF7CEBFF))) {
                        busy = true
                        scope.launch {
                            val before = s.ramUsedMb
                            ProcessRepo.clearRam(apps.orEmpty().map { it.pkg })
                            reload(); busy = false
                            ctx.toast("RAM cleared" + if (before > 0) "" else "")
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("%.1f / %.0f GB".format(s.ramUsedMb / 1024f, s.ramTotalMb / 1024f), color = GS.Dim, fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                Divider()
                Spacer(Modifier.height(8.dp))
                Text("HEAVY BACKGROUND APPS", color = GS.Dim, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Column(Modifier.weight(1f).vScroll()) {
                    val l = apps
                    when {
                        !coreOk -> Text("Needs Shizuku, Root or LibADB.", color = GS.Faint, fontSize = 12.sp)
                        l == null -> CircularProgressIndicator(Modifier.size(20.dp).padding(top = 8.dp), color = GS.Red, strokeWidth = 2.dp)
                        l.isEmpty() -> Text("Nothing heavy running in the background.", color = GS.Faint, fontSize = 12.sp)
                        else -> l.forEach { a ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                AppIcon(a.pkg, 30.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(a.label, color = GS.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${a.mb} MB", color = GS.Dim, fontSize = 12.sp)
                                Spacer(Modifier.width(8.dp))
                                SmallButton("Stop", primary = false) {
                                    scope.launch { ProcessRepo.stop(a.pkg); reload() }
                                }
                            }
                        }
                    }
                }
                Text("ⓘ Games & system apps not shown", color = GS.Faint, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun TempChip(s: Stats) {
    val t = s.cpuTemp ?: s.batTemp
    val (label, c) = when {
        t >= 45 -> "Hot" to GS.Red
        t >= 40 -> "Warm" to GS.Amber
        else -> "Normal" to GS.Green
    }
    Row(
        Modifier.clip(RoundedCornerShape(20.dp)).border(1.dp, c.copy(alpha = .5f), RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_thermo), null, tint = c, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("%.0f°C ".format(t), color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(label, color = c, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

// =============================== BATTERY ===============================

@Composable
fun BatteryPage(s: Stats, h: History, selected: String?, session: SessionState) {
    val all by Prefs.gameSettings.collectAsState()
    val saverOn = remember(all, selected) { Prefs.settingsFor(selected).containsKey("battery_saver") }
    val since = (session as? SessionState.Active)?.since ?: h.start
    val mins = ((System.currentTimeMillis() - since) / 60000).toInt()
    val temps = h.temps.toList()

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.Top) {
            PageHeader("Game Space", "Battery", Modifier.weight(1f))
            Row(
                Modifier.clip(RoundedCornerShape(20.dp)).border(1.dp, GS.Green.copy(alpha = .4f), RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_nav_battery), null, tint = GS.Green, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (s.charging) "Charging" else "On battery", color = GS.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlassCard(Modifier.weight(0.6f).fillMaxHeight(), corner = 24.dp) {
                Column(Modifier.vScroll()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BatteryGlyph(s.battery, s.charging)
                        Spacer(Modifier.width(14.dp))
                        Text("${s.battery}", color = GS.Text, fontSize = 40.sp, fontWeight = FontWeight.Black)
                        Text("%", color = GS.Dim, fontSize = 20.sp, modifier = Modifier.padding(top = 18.dp))
                        Spacer(Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(if (s.charging) "UNTIL FULL" else "TIME REMAINING", color = GS.Dim, fontSize = 10.sp, letterSpacing = 2.sp)
                            Text(s.remainingMin?.let { "${it / 60}h ${it % 60}m" } ?: "—", color = GS.Text, fontSize = 20.sp, fontWeight = FontWeight.Black)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricBox("Temp", "%.1f°C".format(s.batTemp), Modifier.weight(1f), tempColor(s.batTemp))
                        MetricBox("Voltage", "%.2f V".format(s.voltage), Modifier.weight(1f))
                        MetricBox(
                            if (s.charging) "Current in" else "Current out",
                            s.currentMa?.let { "%,d mA".format(it) } ?: "—", Modifier.weight(1f),
                            if ((s.currentMa ?: 0) < 0) GS.RedSoft else GS.Green,
                        )
                        MetricBox("Health", s.health, Modifier.weight(1f), if (s.health == "Good") GS.Green else GS.Amber)
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = .35f)).padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_thermo), null, tint = tempColor(s.batTemp), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("BATTERY TEMP · $mins MIN SESSION", color = GS.Dim, fontSize = 10.sp, letterSpacing = 2.sp, modifier = Modifier.weight(1f))
                            Text(if (s.batTemp >= 45) "Hot" else if (s.batTemp >= 40) "Warm" else "Normal", color = tempColor(s.batTemp), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(14.dp))
                        TempGauge(s.batTemp)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricBox("Start", temps.firstOrNull()?.let { "%.1f°".format(it) } ?: "—", Modifier.weight(1f))
                            MetricBox("Avg", if (temps.isEmpty()) "—" else "%.1f°".format(temps.average()), Modifier.weight(1f))
                            MetricBox("Max", temps.maxOrNull()?.let { "%.1f°C".format(it) } ?: "—", Modifier.weight(1f), tempColor(temps.maxOrNull() ?: 0f))
                        }
                    }
                }
            }
            Column(Modifier.weight(0.4f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                GlassCard(Modifier.fillMaxWidth(), corner = 24.dp, highlight = saverOn) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(R.drawable.ic_bolt)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Battery Saver", color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(if (saverOn) "On while playing" else "Off", color = if (saverOn) GS.Green else GS.Dim, fontSize = 12.sp)
                        }
                        NeonSwitch(saverOn, enabled = selected != null) { on -> selected?.let { setFeature(it, "battery_saver", if (on) "1" else null) } }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Lower brightness, limit refresh rate, pause background sync while playing" + (selected?.let { "" } ?: " (add a game first)") + ".",
                        color = GS.Dim, fontSize = 12.sp, lineHeight = 16.sp,
                    )
                }
                GlassCard(Modifier.fillMaxWidth().weight(1f), corner = 24.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(R.drawable.ic_nav_battery)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Charging", color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(if (s.charging) "Charging" else "Not charging", color = if (s.charging) GS.Green else GS.Dim, fontSize = 12.sp)
                        }
                        Text(s.chargeWatts?.let { "%.1f W".format(it) } ?: "—", color = GS.Text, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricBox("Charger", s.plugged ?: "—", Modifier.weight(1f))
                        MetricBox("Speed", s.chargeWatts?.let { if (it >= 15) "Fast" else "Normal" } ?: "—", Modifier.weight(1f), if ((s.chargeWatts ?: 0f) >= 15) GS.Green else GS.Text)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(if (s.charging) "Power = current × voltage, measured live." else "Plug in a charger to see charging speed.", color = GS.Faint, fontSize = 11.sp)
                }
            }
        }
    }
}

private fun tempColor(t: Float) = when {
    t >= 45 -> GS.Red
    t >= 40 -> GS.Amber
    else -> GS.Green
}

@Composable
private fun BatteryGlyph(level: Int, charging: Boolean) {
    Canvas(Modifier.size(width = 74.dp, height = 40.dp)) {
        val stroke = 3.dp.toPx()
        val bodyW = size.width - 7.dp.toPx()
        drawRoundRect(GS.Text.copy(alpha = .7f), Offset(stroke / 2, stroke / 2), Size(bodyW - stroke, size.height - stroke), CornerRadius(8.dp.toPx()), style = Stroke(stroke))
        drawRoundRect(GS.Text.copy(alpha = .7f), Offset(bodyW + 1.dp.toPx(), size.height * 0.32f), Size(5.dp.toPx(), size.height * 0.36f), CornerRadius(2.dp.toPx()))
        val pad = 6.dp.toPx()
        val fillW = (bodyW - 2 * pad) * (level / 100f).coerceIn(0.03f, 1f)
        drawRoundRect(
            Brush.horizontalGradient(if (level <= 15) listOf(GS.RedDeep, GS.Red) else listOf(Color(0xFF1FA870), if (charging) GS.Cyan else GS.Green)),
            Offset(pad, pad), Size(fillW, size.height - 2 * pad), CornerRadius(4.dp.toPx()),
        )
    }
}

@Composable
private fun TempGauge(t: Float) {
    Column {
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val h = 8.dp.toPx()
            val y = (size.height - h) / 2
            drawRoundRect(
                Brush.horizontalGradient(0f to Color(0xFF1F5F3A), 0.5f to Color(0xFF6B5320), 0.75f to Color(0xFF6B1E26), 1f to Color(0xFF7A1020)),
                Offset(0f, y), Size(size.width, h), CornerRadius(h / 2),
            )
            val x = ((t - 30f) / 20f).coerceIn(0f, 1f) * size.width
            drawRoundRect(tempColor(t), Offset(x - 3.dp.toPx(), 0f), Size(6.dp.toPx(), size.height), CornerRadius(3.dp.toPx()))
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            Text("30°", color = GS.Dim, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("40°", color = GS.Amber, fontSize = 11.sp, modifier = Modifier.weight(0.5f))
            Text("45°", color = GS.Red, fontSize = 11.sp, modifier = Modifier.weight(0.5f))
            Text("50°", color = GS.Dim, fontSize = 11.sp)
        }
    }
}

/** Sets a per-game feature, turning off anything it conflicts with. */
fun setFeature(pkg: String, id: String, value: String?) {
    if (value != null) com.zy.gamespace.feature.Features[id]?.conflicts?.forEach { Prefs.setFeature(pkg, it, null) }
    Prefs.setFeature(pkg, id, value)
}

