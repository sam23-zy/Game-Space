package com.zy.gamespace.ui

import androidx.compose.runtime.rememberCoroutineScope

import kotlinx.coroutines.launch

import com.zy.gamespace.feature.Resetter

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zy.gamespace.R
import com.zy.gamespace.core.AppRepo
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.feature.Features
import java.io.File

/** Editable copy of a game's Light Texture / Lite Mode settings, written on Save. */
private data class Draft(
    val enabled: Boolean, val level: Int, val sharp: Boolean, val steps: Boolean,
    val lite: Boolean, val scale: Float, val fps: String?, val animOff: Boolean,
) {
    val preset: String
        get() = when {
            level == 1 && !sharp && !steps -> "smooth"
            level == 2 && sharp && !steps -> "retro"
            level == 3 && sharp && steps -> "blocky"
            else -> "custom"
        }

    companion object {
        fun of(m: Map<String, String>) = Draft(
            enabled = m.containsKey("light_texture"),
            level = m["light_texture"]?.toIntOrNull() ?: 1,
            sharp = m.containsKey("lt_sharp"), steps = m.containsKey("lt_steps"),
            lite = m.containsKey("lw_texture"),
            scale = m["lw_texture"]?.toFloatOrNull() ?: 0.7f,
            fps = m["fps_target"], animOff = m["anim"] == "0",
        )
    }
}

private fun angleAvailable(): Boolean = Build.VERSION.SDK_INT >= 29 && listOf(
    "/system/lib64/libGLESv2_angle.so", "/system/lib/libGLESv2_angle.so", "/vendor/lib64/libGLESv2_angle.so",
).any { File(it).exists() }

@Composable
fun TexturePage(games: List<String>, selected: String?, onSelect: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val all by Prefs.gameSettings.collectAsState()
    var draft by remember(selected, all) { mutableStateOf(Draft.of(Prefs.settingsFor(selected))) }
    var tab by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val busy by UiBusy.state.collectAsState()
    val angle = remember { angleAvailable() }
    val supported = Build.VERSION.SDK_INT >= 29

    fun save() {
        val pkg = selected ?: return ctx.toast("Add a game first")
        val m = Prefs.settingsFor(pkg).toMutableMap()
        listOf("light_texture", "lt_sharp", "lt_steps").forEach { m.remove(it) }
        if (draft.enabled) {
            m["light_texture"] = draft.level.coerceIn(1, 4).toString()
            if (draft.sharp) m["lt_sharp"] = "1"
            if (draft.steps) m["lt_steps"] = "1"
            m.remove("msaa")
        }
        if (draft.lite) {
            m["lw_texture"] = "%.2f".format(java.util.Locale.US, draft.scale)
            draft.fps?.let { m["fps_target"] = it } ?: m.remove("fps_target")
            if (draft.animOff) m["anim"] = "0"
            m.remove("msaa")
        } else if (tab == 1) {
            m.remove("lw_texture")
        }
        Prefs.putGame(pkg, m)
        ctx.toast("Saved for ${AppRepo.label(ctx, pkg)} • applies on next RUN")
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .06f)).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { Text("←", color = GS.Text, fontSize = 20.sp) }
            Spacer(Modifier.width(10.dp))
            Segmented(listOf("0" to "Texture", "1" to "Lite Mode"), tab.toString(), Modifier.width(300.dp), accent = GS.Violet) { tab = it.toInt() }
            Spacer(Modifier.weight(1f))
            GamePicker(games, selected, onSelect)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // ---- preview + per-game enable ----
            Column(Modifier.weight(0.42f).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(22.dp)).border(1.dp, GS.Violet.copy(alpha = .5f), RoundedCornerShape(22.dp))) {
                        val level = if (tab == 0) (if (draft.enabled) draft.level else 0) else if (draft.lite) (if (draft.scale < 0.6f) 2 else if (draft.scale < 0.95f) 1 else 0) else 0
                        TexturePreviewImage(level, draft.sharp && tab == 0, draft.steps && tab == 0, Modifier.fillMaxSize())
                        Text(
                            (if (level == 0) "ORIGINAL" else Features.TEXTURE_LEVELS[level].label.uppercase()),
                            color = Color.White, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(10.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = .6f)).padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                GlassCard(Modifier.fillMaxWidth(), corner = 18.dp, padding = PaddingValues(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selected != null) AppIcon(selected, 40.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            val name = selected?.let { AppRepo.label(ctx, it) } ?: "No game"
                            Text(name, color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                            Text(if (tab == 0) "Enable Light Texture" else "Enable Lite Mode", color = GS.Dim, fontSize = 11.sp)
                        }
                        if (tab == 0) NeonSwitch(draft.enabled, enabled = selected != null && supported) { draft = draft.copy(enabled = it) }
                        else NeonSwitch(draft.lite, enabled = selected != null) { draft = draft.copy(lite = it) }
                    }
                }
            }
            // ---- controls ----
            Column(Modifier.weight(0.58f).fillMaxHeight()) {
                Column(Modifier.weight(1f).vScroll()) {
                    if (tab == 0) TextureControls(draft, angle, supported) { draft = it } else LiteControls(draft) { draft = it }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(0.38f).height(52.dp).clip(RoundedCornerShape(26.dp)).border(1.dp, Color.White.copy(alpha = .15f), RoundedCornerShape(26.dp))
                            .clickable(enabled = busy == null) {
                                val p = selected
                                draft = if (tab == 0) draft.copy(enabled = false, level = 1, sharp = false, steps = false)
                                else draft.copy(lite = false, scale = 0.7f, fps = null, animOff = false)
                                if (p != null) scope.launch {
                                    val msg = UiBusy.run("RESETTING", (if (tab == 0) "Light Texture" else "Lite Mode") + " • ${AppRepo.label(ctx, p)}") {
                                        Resetter.reset(ctx, p, if (tab == 0) Resetter.Scope.TEXTURE else Resetter.Scope.LITE)
                                    }
                                    ctx.toast(msg)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text("↺ Reset to original", color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                    GlowButton("SAVE", Modifier.weight(0.62f), height = 48.dp, enabled = selected != null, colors = listOf(Color(0xFF5B3FD9), GS.Violet, Color(0xFFC3B2FF)), onClick = ::save)
                }
            }
        }
    }
}

@Composable
private fun TextureControls(d: Draft, angle: Boolean, supported: Boolean, onChange: (Draft) -> Unit) {
    val on = d.enabled
    fun upd(x: Draft) = onChange(x.copy(enabled = true))
    Text("QUICK PRESET", color = GS.Dim, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    Segmented(
        listOf("smooth" to "Smooth", "retro" to "Retro", "blocky" to "Full Blocky", "custom" to "Custom"), if (on) d.preset else null, enabled = supported,
     accent = GS.Violet) {
        when (it) {
            "smooth" -> upd(d.copy(level = 1, sharp = false, steps = false))
            "retro" -> upd(d.copy(level = 2, sharp = true, steps = false))
            "blocky" -> upd(d.copy(level = 3, sharp = true, steps = true))
            else -> upd(d.copy(level = 4, sharp = true, steps = false))
        }
    }
    Spacer(Modifier.height(14.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Texture detail", color = GS.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(if (on) Features.TEXTURE_LEVELS[d.level].label else "Original", color = GS.Violet, fontWeight = FontWeight.Bold)
    }
    RedSlider((if (on) d.level else 0).toFloat(), { v ->
        val l = v.toInt()
        onChange(if (l == 0) d.copy(enabled = false) else d.copy(enabled = true, level = l))
    }, 0f..4f, steps = 3, enabled = supported, accent = GS.Violet)
    Row(Modifier.fillMaxWidth()) {
        Features.TEXTURE_LEVELS.forEach {
            Text(
                it.label, color = if ((if (on) d.level else 0).toString() == it.value) GS.Text else GS.Faint, fontSize = 11.sp,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ToggleCard("Sharp pixels", "Blocky texture edges. Off = soft blur.", d.sharp, Modifier.weight(1f), on) { onChange(d.copy(sharp = it)) }
        ToggleCard("Hard distance steps", "Near-to-far detail changes become stepped.", d.steps, Modifier.weight(1f), on) { onChange(d.copy(steps = it)) }
    }
    Spacer(Modifier.height(12.dp))
    Hint("ⓘ", "Changed it while playing? Close the game and open it again.")
    Hint("💡", "Looks best with the game's own graphics on the lowest setting.")
    Hint(
        if (angle) "✔" else "⚠",
        when {
            !supported -> "Needs Android 10 or newer."
            angle -> "ANGLE found on this phone. Works with OpenGL ES games (not Vulkan)."
            else -> "ANGLE not found in /system. It may still work if your ROM ships ANGLE as an app; OpenGL ES games only."
        },
        if (angle) GS.Green else GS.Amber,
    )
}

@Composable
private fun LiteControls(d: Draft, onChange: (Draft) -> Unit) {
    fun upd(x: Draft) = onChange(x.copy(lite = true))
    Text("LITE MODE", color = GS.Dim, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
    Text("Lower render resolution and a steady FPS cap: less heat, longer battery, smoother on low-end phones.", color = GS.Dim, fontSize = 12.sp, lineHeight = 16.sp)
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Render scale", color = GS.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text("${(d.scale * 100).toInt()}%", color = GS.Violet, fontWeight = FontWeight.Bold)
    }
    RedSlider(d.scale, { upd(d.copy(scale = it)) }, 0.5f..1f, steps = 9, accent = GS.Violet)
    Spacer(Modifier.height(10.dp))
    Text("FPS cap" + if (Build.VERSION.SDK_INT < 33) " (Android 13+)" else "", color = GS.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    Segmented(listOf("30" to "30", "45" to "45", "60" to "60", "max" to "Max"), d.fps ?: "max", enabled = Build.VERSION.SDK_INT >= 33, accent = GS.Violet) {
        upd(d.copy(fps = it.takeIf { v -> v != "max" }))
    }
    Spacer(Modifier.height(12.dp))
    ToggleCard("Turn off animations", "System animations off while playing.", d.animOff, Modifier.fillMaxWidth(), true) { upd(d.copy(animOff = it)) }
    Spacer(Modifier.height(10.dp))
    Hint("ⓘ", if (Build.VERSION.SDK_INT >= 33) "Uses Android game downscaling: only the game renders at lower resolution." else "Android < 13: the whole screen resolution is lowered during the session and restored after.")
}

@Composable
private fun ToggleCard(title: String, desc: String, checked: Boolean, modifier: Modifier, enabled: Boolean, onChange: (Boolean) -> Unit) {
    GlassCard(modifier, corner = 18.dp, highlight = checked && enabled, padding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = if (enabled) GS.Text else GS.Faint, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            NeonSwitch(checked, enabled = enabled, onChange = onChange)
        }
        Text(desc, color = GS.Dim, fontSize = 11.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun Hint(icon: String, text: String, color: Color = GS.Dim) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text(icon, color = color, fontSize = 12.sp, modifier = Modifier.width(22.dp))
        Text(text, color = color, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

