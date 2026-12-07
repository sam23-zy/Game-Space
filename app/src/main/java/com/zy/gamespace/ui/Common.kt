package com.zy.gamespace.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zy.gamespace.core.AppRepo
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.service.AdbPairService
import com.zy.gamespace.shell.AdbManager
import com.zy.gamespace.shell.CoreStatus
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.launch

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

@Composable
fun AppIcon(pkg: String, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState(AppRepo.cachedIcon(pkg), pkg) { value = AppRepo.icon(ctx, pkg) }
    Box(modifier.size(size).clip(RoundedCornerShape(size / 4)).background(Color.White.copy(alpha = .05f)), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it, null, Modifier.size(size)) }
    }
}

@Composable
fun GlassField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, number: Boolean = false, mono: Boolean = false) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .06f))
            .border(1.dp, GS.Red.copy(alpha = .35f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) Text(hint, color = GS.Faint, fontSize = 13.sp)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = GS.Text, fontSize = 13.sp, fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default),
            cursorBrush = SolidColor(GS.Red),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun GlassDialog(onDismiss: () -> Unit, title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.padding(16.dp).widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.verticalGradient(listOf(Color(0xF21A080D), Color(0xF20B0407))))
        ) {
            GlassCard(Modifier.fillMaxWidth(), corner = 22.dp, padding = androidx.compose.foundation.layout.PaddingValues(18.dp)) {
                Text(title, color = GS.Text, fontWeight = FontWeight.Black, fontSize = 17.sp, letterSpacing = 1.sp)
                Spacer(Modifier.height(12.dp))
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) { content() }
            }
        }
    }
}

/** Status dot + text. */
@Composable
fun StatusLine(ok: Boolean, text: String, warn: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val c = if (ok) GS.Green else if (warn) GS.Amber else GS.Red
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(c))
        Spacer(Modifier.width(6.dp))
        Text(text, color = if (ok) GS.Text else GS.Dim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The three core permission providers. At least one must be granted to run Game Space. */
@Composable
fun CorePermissionCards(core: CoreStatus, wide: Boolean, onAdb: () -> Unit) {
    val ctx = LocalContext.current
    val cards: List<@Composable (Modifier) -> Unit> = listOf(
        { m ->
            CoreCard(
                m, "SHIZUKU", core.active == com.zy.gamespace.shell.Backend.SHIZUKU,
                ok = core.shizukuReady,
                status = when {
                    core.shizukuReady -> "Granted • " + if (core.shizukuUid == 0) "root mode" else "adb/shell mode"
                    core.shizukuOld -> "Shizuku too old, please update"
                    core.shizukuRunning -> "Running • permission needed"
                    core.shizukuInstalled -> "Installed • not running"
                    else -> "Not installed"
                },
                button = when {
                    core.shizukuReady -> null
                    core.shizukuRunning -> "GRANT"
                    core.shizukuInstalled -> "OPEN"
                    else -> "INSTALL"
                },
                busy = false,
            ) { ShellManager.requestShizuku(ctx) }
        },
        { m ->
            CoreCard(
                m, "ROOT (SU)", core.active == com.zy.gamespace.shell.Backend.ROOT,
                ok = core.rootGranted,
                status = when {
                    core.rootGranted -> "Granted • full power"
                    core.rootBusy -> "Waiting for your root manager…"
                    core.rootDenied -> "Denied or not rooted"
                    else -> "Magisk / KernelSU / APatch"
                },
                button = if (core.rootGranted) null else "REQUEST",
                busy = core.rootBusy,
            ) { ShellManager.requestRoot() }
        },
        { m ->
            CoreCard(
                m, "LIBADB", core.active == com.zy.gamespace.shell.Backend.ADB,
                ok = core.adbConnected,
                status = when {
                    !core.adbBundled -> "libadb.so not bundled in this build"
                    core.adbConnected -> "Connected • ${core.adbSerial}"
                    core.adbBusy -> core.adbMessage ?: "Working…"
                    else -> core.adbMessage ?: "Wireless debugging (no PC needed)"
                },
                button = if (core.adbBundled) (if (core.adbConnected) "MANAGE" else "SETUP") else null,
                busy = core.adbBusy,
            ) { onAdb() }
        },
    )
    if (wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { cards.forEach { it(Modifier.weight(1f)) } }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { cards.forEach { it(Modifier.fillMaxWidth()) } }
    }
}

@Composable
private fun CoreCard(modifier: Modifier, name: String, active: Boolean, ok: Boolean, status: String, button: String?, busy: Boolean, onClick: () -> Unit) {
    GlassCard(modifier, highlight = active, padding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = GS.Text, fontWeight = FontWeight.Black, fontSize = 13.sp, letterSpacing = 1.5.sp)
                    if (active) {
                        Spacer(Modifier.width(6.dp)); Pill("ACTIVE", GS.Green)
                    }
                }
                Spacer(Modifier.height(4.dp))
                StatusLine(ok, status, warn = busy)
            }
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = GS.Red, strokeWidth = 2.dp)
            else if (button != null) SmallButton(button, onClick = onClick)
        }
    }
}

/** LibADB setup: notification pairing (recommended), manual pairing and connect. */
@Composable
fun AdbDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val core by ShellManager.status.collectAsState()
    val scope = rememberCoroutineScope()
    var pairPort by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var connPort by remember { mutableStateOf("") }
    var log by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    GlassDialog(onDismiss, "LibADB • Wireless debugging") {
        Text(
            "1. Developer options › turn on Wireless debugging (Wi-Fi required).\n" +
                "2. Tap PAIR VIA NOTIFICATION, then in Settings choose \"Pair device with pairing code\" and type the code in the notification.\n" +
                "3. Game Space connects automatically. Repeat pairing only after reinstalling.",
            color = GS.Dim, fontSize = 12.sp, lineHeight = 17.sp,
        )
        Spacer(Modifier.height(10.dp))
        StatusLine(core.adbConnected, core.adbMessage ?: if (core.adbConnected) "Connected ${core.adbSerial}" else "Not connected", warn = core.adbBusy)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            SmallButton("PAIR VIA NOTIFICATION") {
                AdbPairService.start(ctx)
                openDevOptions(ctx)
            }
            SmallButton("DEVELOPER OPTIONS", primary = false) { openDevOptions(ctx) }
        }
        Spacer(Modifier.height(14.dp))
        SectionTitle("Manual pairing")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassField(pairPort, { pairPort = it.filter(Char::isDigit) }, "Pair port", Modifier.weight(1f), number = true)
            GlassField(code, { code = it.filter(Char::isDigit) }, "6-digit code", Modifier.weight(1f), number = true)
        }
        Spacer(Modifier.height(8.dp))
        SmallButton("PAIR", enabled = !busy && pairPort.isNotEmpty() && code.length >= 6) {
            busy = true
            scope.launch {
                val r = AdbManager.pair(ctx, pairPort.toInt(), code)
                log = r.out.ifBlank { if (r.ok) "Paired" else "Pairing failed" }
                if (r.ok) {
                    Prefs.adbPaired = true; ShellManager.connectAdb()
                }
                busy = false
            }
        }
        Spacer(Modifier.height(14.dp))
        SectionTitle("Connect")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassField(connPort, { connPort = it.filter(Char::isDigit) }, "Port (auto)", Modifier.weight(1f), number = true)
            SmallButton("CONNECT", enabled = !busy) {
                if (connPort.isEmpty()) ShellManager.connectAdb()
                else {
                    busy = true
                    scope.launch {
                        val s = AdbManager.connect(ctx, connPort.toInt())
                        if (s != null) {
                            Prefs.adbLastPort = connPort.toInt(); Prefs.adbPaired = true
                        }
                        ShellManager.connectAdb()
                        busy = false
                    }
                }
            }
            if (core.adbConnected) SmallButton("DISCONNECT", primary = false) { ShellManager.disconnectAdb() }
        }
        if (log.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(log, color = GS.Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(14.dp))
        SmallButton("CLOSE", primary = false, modifier = Modifier.align(Alignment.End), onClick = onDismiss)
    }
}

/** Runs any command through the active core (Shizuku / Root / LibADB). */
@Composable
fun ConsoleDialog(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val core by ShellManager.status.collectAsState()
    var cmd by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val quick = listOf("getprop ro.product.model", "dumpsys battery", "cmd game list-modes", "wm size", "settings list global", "id")
    GlassDialog(onDismiss, "Shell Console • ${core.active?.label ?: "no core"}") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            quick.forEach { q -> SmallButton(q, primary = false) { cmd = q } }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassField(cmd, { cmd = it }, "command…", Modifier.weight(1f), mono = true)
            Spacer(Modifier.width(8.dp))
            SmallButton(if (busy) "…" else "RUN", enabled = !busy && cmd.isNotBlank()) {
                busy = true
                scope.launch {
                    val r = ShellManager.exec(cmd, 30_000)
                    out = "$ $cmd\n${r.out}\n[exit ${r.code}]"
                    busy = false
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 300.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = .5f))
                .padding(10.dp).verticalScroll(rememberScrollState())
        ) {
            Text(out.ifEmpty { "Output appears here" }, color = if (out.isEmpty()) GS.Faint else GS.Green, fontSize = 11.sp, fontFamily = FontFamily.Monospace, lineHeight = 14.sp)
        }
        Spacer(Modifier.height(12.dp))
        SmallButton("CLOSE", primary = false, modifier = Modifier.align(Alignment.End), onClick = onDismiss)
    }
}

fun openDevOptions(ctx: Context) {
    try {
        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ctx.toast("Tap \"Build number\" 7 times to enable Developer options")
        } catch (_: Exception) {
        }
    }
}

@Composable
fun KeepRefreshing(block: suspend () -> Unit, intervalMs: Long = 1000) {
    LaunchedEffect(Unit) {
        while (true) {
            block(); kotlinx.coroutines.delay(intervalMs)
        }
    }
}
