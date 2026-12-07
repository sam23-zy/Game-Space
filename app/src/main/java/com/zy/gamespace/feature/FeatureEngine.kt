package com.zy.gamespace.feature

import android.content.Context
import android.os.Build
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.service.BoostSession
import com.zy.gamespace.shell.Shell
import com.zy.gamespace.shell.ShellResult
import com.zy.gamespace.shell.shq
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AppliedFeature(val id: String, val title: String, val value: String, val ok: Boolean, val note: String? = null)

data class ApplyResult(val applied: List<AppliedFeature>, val undo: List<String>)

/** Records how to undo every change it makes, so everything can be restored when the game closes. */
class Tx(private val sh: Shell) {
    val undo = ArrayList<String>()
    var failures = 0
        private set

    private fun journal() {
        Prefs.pendingRevert = undo.toList()
    }

    suspend fun run(cmd: String, revert: String? = null, timeout: Long = 15_000): ShellResult {
        val r = sh.exec(cmd, timeout)
        if (!r.ok || r.out.contains("Exception") || r.out.startsWith("Unknown") || r.out.contains("not found")) failures++
        else if (revert != null) {
            undo += revert; journal()
        }
        return r
    }

    suspend fun setting(ns: String, key: String, value: String) {
        val old = sh.exec("settings get $ns $key").out.lines().lastOrNull()?.trim().orEmpty()
        val r = sh.exec("settings put $ns $key ${shq(value)}")
        if (r.ok && !r.out.contains("Exception")) {
            undo += if (old.isEmpty() || old == "null") "settings delete $ns $key" else "settings put $ns $key ${shq(old)}"
            journal()
        } else failures++
    }

    suspend fun prop(key: String, value: String) {
        val old = sh.exec("getprop $key").out.trim()
        val r = sh.exec("setprop $key ${shq(value)}")
        if (r.ok) {
            undo += "setprop $key ${shq(old)}"; journal()
        } else failures++
    }

    /** Writes a sysfs/procfs node (root only), remembering the old value. Missing nodes are skipped. */
    suspend fun node(path: String, value: String): Boolean {
        if (!sh.isRoot) return false
        val old = sh.exec("cat $path 2>/dev/null")
        if (!old.ok || old.out.isEmpty()) return false
        val oldVal = old.out.lines().first().trim().removeSurrounding("[", "]")
        val r = sh.exec("chmod 0644 $path 2>/dev/null; echo ${shq(value)} > $path")
        if (r.ok) {
            undo += "echo ${shq(oldVal)} > $path"; journal(); return true
        }
        return false
    }

    suspend fun glob(pattern: String): List<String> =
        sh.exec("for f in $pattern; do [ -e \"\$f\" ] && echo \"\$f\"; done").out.lines().map { it.trim() }.filter { it.startsWith("/") }
}

object FeatureEngine {
    private val mutex = Mutex()
    private val sdk = Build.VERSION.SDK_INT

    fun isSupported(f: Feature, hasRoot: Boolean): Boolean = sdk >= f.minSdk && (!f.root || hasRoot)

    suspend fun apply(ctx: Context, sh: Shell, pkg: String, sel: Map<String, String>): ApplyResult = mutex.withLock {
        val out = ArrayList<AppliedFeature>()
        val tx = Tx(sh)
        val selected = Features.all.filter { sel.containsKey(it.id) }
        for (f in selected) {
            val v = sel[f.id] ?: continue
            if (f.id == "lt_sharp" || f.id == "lt_steps") continue // part of light_texture
            if (f.cat == Cat.MONITOR) {
                out += AppliedFeature(f.id, f.title, v, true); continue
            }
            if (!isSupported(f, sh.isRoot)) {
                out += AppliedFeature(f.id, f.title, v, false, if (f.root) "needs root" else "Android too old"); continue
            }
            val before = tx.failures
            val note = try {
                applyOne(ctx, tx, sh, f.id, v, pkg, sel)
            } catch (t: Throwable) {
                t.message
            }
            out += AppliedFeature(f.id, f.title, v, tx.failures == before, note)
        }
        Prefs.pendingRevert = tx.undo.toList()
        ApplyResult(out, tx.undo.toList())
    }

    private suspend fun applyOne(ctx: Context, tx: Tx, sh: Shell, id: String, v: String, pkg: String, sel: Map<String, String>): String? {
        when (id) {
            "game_mode" -> if (v != "standard") tx.run("cmd game mode $v $pkg", "cmd game mode standard $pkg")
            "perf_mode" -> tx.run("cmd power set-fixed-performance-mode-enabled true", "cmd power set-fixed-performance-mode-enabled false")
            "thermal" -> tx.run("cmd thermalservice override-status 0", "cmd thermalservice reset")
            "kill_bg" -> tx.run("am kill-all")
            "protect" -> {
                tx.run("dumpsys deviceidle whitelist +$pkg", "dumpsys deviceidle whitelist -$pkg")
                tx.run("am set-inactive $pkg false")
                if (sdk >= 28) tx.run("am set-standby-bucket $pkg active")
            }
            "doze_off" -> tx.run("dumpsys deviceidle disable", "dumpsys deviceidle enable")
            "battery_saver" -> tx.setting("global", "low_power", "1")
            "saver_off" -> {
                tx.setting("global", "low_power", "0")
                if (sdk >= 29) tx.run("cmd power set-mode 0")
            }

            "lw_texture", "fps_target" -> return applyIntervention(tx, sh, id, pkg, sel)
            "refresh" -> {
                val hz = minOf(v.toFloat(), maxRefresh(ctx)).let { if (it < 30f) v.toFloat() else it }
                tx.setting("system", "peak_refresh_rate", "%.1f".format(java.util.Locale.US, hz))
                tx.setting("system", "min_refresh_rate", "%.1f".format(java.util.Locale.US, hz))
                return "${hz.toInt()}Hz"
            }
            "msaa" -> tx.prop("debug.egl.force_msaa", "true")
            "gpu_driver" -> if (v == "angle") routeAngle(tx, pkg)
            else tx.setting("global", "updatable_driver_production_opt_in_apps", pkg)
            "saturation" -> {
                val f = v.toFloatOrNull()?.coerceIn(0.5f, 2.5f) ?: 1f
                tx.run("service call SurfaceFlinger 1022 f $f", "service call SurfaceFlinger 1022 f 1.0")
                return "${f}x"
            }
            "color_mode" -> tx.setting("system", "display_color_mode", v)
            "light_texture" -> {
                val lvl = v.toIntOrNull()?.coerceIn(1, 4) ?: 1
                if (sel["gpu_driver"] != "angle") routeAngle(tx, pkg)
                val feats = buildList {
                    add("forceTextureLodOffset$lvl")
                    if (sel.containsKey("lt_sharp")) add("forceNearestFiltering")
                    if (sel.containsKey("lt_steps")) add("forceNearestMipFiltering")
                }
                tx.prop("debug.angle.feature_overrides_enabled", feats.joinToString(":"))
                tx.prop("debug.egl.force_msaa", "false")
                return Features.TEXTURE_LEVELS.firstOrNull { it.value == v }?.label + " via ANGLE"
            }
            "skiavk" -> tx.prop("debug.hwui.renderer", "skiavk")
            "anim" -> {
                tx.setting("global", "window_animation_scale", v)
                tx.setting("global", "transition_animation_scale", v)
                tx.setting("global", "animator_duration_scale", v)
            }
            "landscape" -> {
                tx.setting("system", "accelerometer_rotation", "0")
                tx.setting("system", "user_rotation", "1")
            }
            "brightness" -> {
                tx.setting("system", "screen_brightness_mode", "0")
                tx.setting("system", "screen_brightness", v)
            }

            "low_latency" -> {
                tx.run("cmd wifi force-low-latency-mode enabled", "cmd wifi force-low-latency-mode disabled")
                tx.run("cmd wifi force-hi-perf-mode enabled", "cmd wifi force-hi-perf-mode disabled")
            }
            "scan_off" -> {
                tx.setting("global", "wifi_scan_always_enabled", "0")
                tx.setting("global", "ble_scan_always_enabled", "0")
            }
            "dns" -> {
                tx.setting("global", "private_dns_mode", "hostname")
                tx.setting("global", "private_dns_specifier", v)
            }
            "data_saver_off" -> {
                val was = sh.exec("cmd netpolicy get restrict-background").out.contains("enabled")
                tx.run("cmd netpolicy set restrict-background false", if (was) "cmd netpolicy set restrict-background true" else null)
            }

            "dnd" -> {
                val zen = sh.exec("settings get global zen_mode").out.trim()
                tx.run("cmd notification set_dnd priority", if (zen == "0" || zen == "null") "cmd notification set_dnd off" else null)
            }
            "headsup_off" -> tx.setting("global", "heads_up_notifications_enabled", "0")
            "screen_on" -> tx.setting("system", "screen_off_timeout", "1800000")
            "touch" -> {
                tx.setting("secure", "long_press_timeout", "300")
                tx.setting("secure", "multi_press_timeout", "200")
                if (sh.isRoot) {
                    tx.node("/proc/touchpanel/game_switch_enable", "1")
                    tx.node("/proc/touchpanel/oplus_tp_limit_enable", "0")
                    tx.node("/sys/devices/virtual/touch/touch_dev/bump_sample_rate", "1")
                }
            }
            "haptic_off" -> tx.setting("system", "haptic_feedback_enabled", "0")

            // ---- root ----
            "cpu_gov" -> {
                var n = 0
                val nodes = tx.glob("/sys/devices/system/cpu/cpufreq/policy*/scaling_governor")
                    .ifEmpty { tx.glob("/sys/devices/system/cpu/cpu*/cpufreq/scaling_governor") }
                for (p in nodes) if (tx.node(p, "performance")) n++
                return "$n clusters"
            }
            "gpu_boost" -> {
                var n = 0
                for (p in tx.glob("/sys/class/kgsl/kgsl-3d0/devfreq/governor /sys/class/devfreq/*gpu*/governor /sys/class/devfreq/*mali*/governor /sys/class/devfreq/*.gpu/governor"))
                    if (tx.node(p, "performance")) n++
                if (tx.node("/sys/class/kgsl/kgsl-3d0/force_clk_on", "1")) n++
                if (tx.node("/sys/class/kgsl/kgsl-3d0/force_bus_on", "1")) n++
                if (tx.node("/sys/class/kgsl/kgsl-3d0/force_rail_on", "1")) n++
                return if (n == 0) "no GPU nodes found" else "$n nodes"
            }
            "top_app" -> {
                val a = tx.node("/dev/stune/top-app/schedtune.boost", "20")
                val b = tx.node("/dev/cpuctl/top-app/cpu.uclamp.min", "50")
                tx.node("/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive", "1")
                return if (a || b) null else "kernel has no stune/uclamp"
            }
            "affinity", "priority" -> return "applied when the game starts"
            "drop_caches" -> {
                tx.run("sync; echo 3 > /proc/sys/vm/drop_caches; echo 1 > /proc/sys/vm/compact_memory 2>/dev/null; true")
            }
            "io_boost" -> {
                for (p in tx.glob("/sys/block/sd*/queue/read_ahead_kb /sys/block/mmcblk0/queue/read_ahead_kb")) tx.node(p, "2048")
                for (p in tx.glob("/sys/block/sd*/queue/iostats /sys/block/mmcblk0/queue/iostats")) tx.node(p, "0")
            }
        }
        return null
    }

    private suspend fun routeAngle(tx: Tx, pkg: String) {
        tx.setting("global", "angle_gl_driver_selection_pkgs", pkg)
        tx.setting("global", "angle_gl_driver_selection_values", "angle")
    }

    /** FPS limit + game resolution share one game-intervention command. */
    private suspend fun applyIntervention(tx: Tx, sh: Shell, id: String, pkg: String, sel: Map<String, String>): String? {
        val fps = sel["fps_target"]
        val scale = sel["lw_texture"]?.takeIf { (it.toFloatOrNull() ?: 1f) < 0.99f }
        if (scale == null && fps == null) return "native"
        if (sdk >= 33) {
            // Only run once (on the first of the two features)
            val first = if (scale != null) "lw_texture" else "fps_target"
            if (id != first) return null
            val args = buildString {
                if (scale != null) append(" --downscale $scale")
                if (fps != null) append(" --fps $fps")
            }
            tx.run("cmd game mode performance $pkg", "cmd game mode standard $pkg")
            val r = tx.run("cmd game set --mode 2$args $pkg", "cmd game reset $pkg")
            if (scale != null) tx.prop("debug.egl.force_msaa", "false")
            return if (r.ok) null else r.out.take(80)
        }
        if (id == "fps_target") return "Android 13+ only"
        // Android < 13: lower the global render resolution (restored when the game closes)
        val size = Regex("(\\d+)x(\\d+)").find(sh.exec("wm size").out.lines().first { it.contains("Physical") || it.contains("size") })
        val dens = Regex("(\\d+)").find(sh.exec("wm density").out.lines().first())
        val s = scale!!.toFloat()
        if (size != null) {
            val w = (size.groupValues[1].toInt() * s).toInt() and 1.inv()
            val h = (size.groupValues[2].toInt() * s).toInt() and 1.inv()
            tx.run("wm size ${w}x$h", "wm size reset")
        }
        if (dens != null) {
            val d = (dens.groupValues[1].toInt() * s).toInt()
            tx.run("wm density $d", "wm density reset")
        }
        tx.prop("debug.egl.force_msaa", "false")
        return "global ${(s * 100).toInt()}% resolution"
    }

    /** Root tweaks that need the running game's pid. */
    suspend fun applyPidTweaks(sh: Shell, pid: Int, sel: Map<String, String>): List<String> {
        if (!sh.isRoot) return emptyList()
        val done = ArrayList<String>()
        if (sel.containsKey("affinity")) {
            val freqs = sh.exec("for c in /sys/devices/system/cpu/cpu[0-9]*; do echo \"\${c##*cpu} \$(cat \$c/cpufreq/cpuinfo_max_freq 2>/dev/null)\"; done").out
                .lines().mapNotNull { l -> l.trim().split(" ").takeIf { it.size == 2 }?.let { (c, f) -> c.toIntOrNull()?.let { it to (f.toLongOrNull() ?: 0L) } } }
            val min = freqs.minOfOrNull { it.second } ?: 0L
            val big = freqs.filter { it.second > min }.map { it.first }
            if (big.isNotEmpty() && big.size < freqs.size) {
                val mask = big.fold(0L) { m, c -> m or (1L shl c) }
                if (sh.exec("taskset -ap ${java.lang.Long.toHexString(mask)} $pid >/dev/null").ok) done += "Big-Core Affinity"
            }
        }
        if (sel.containsKey("priority")) {
            sh.exec("renice -n -10 -p $pid")
            sh.exec("ionice -c 1 -n 0 -p $pid 2>/dev/null || true")
            done += "High Priority"
        }
        return done
    }

    suspend fun revert(sh: Shell, undo: List<String>) = mutex.withLock {
        for (cmd in undo.asReversed()) sh.exec(cmd)
        Prefs.pendingRevert = emptyList()
    }

    /** Restores settings left behind by a crash / force-stop while no session is running. */
    suspend fun recoverPending(sh: Shell) {
        if (BoostSession.isRunning) return
        val pending = Prefs.pendingRevert
        if (pending.isNotEmpty()) revert(sh, pending)
    }

    fun maxRefresh(ctx: Context): Float = try {
        val dm = ctx.getSystemService(android.hardware.display.DisplayManager::class.java)
        dm.getDisplay(android.view.Display.DEFAULT_DISPLAY).supportedModes.maxOf { it.refreshRate }
    } catch (_: Throwable) {
        60f
    }
}
