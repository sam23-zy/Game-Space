package com.zy.gamespace.monitor

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

data class Stats(
    val fps: Int? = null,
    val cpu: Int? = null,
    val cpuMhz: Int? = null,
    val gpu: Int? = null,
    val gpuMhz: Int? = null,
    val ramPct: Int = 0,
    val ramUsedMb: Long = 0,
    val ramTotalMb: Long = 0,
    val battery: Int = 0,
    val batTemp: Float = 0f,
    val cpuTemp: Float? = null,
    val currentMa: Int? = null,
    val voltage: Float = 0f,
    val charging: Boolean = false,
    val ping: Int? = null,
    val cpuMaxMhz: Int? = null,
    val health: String = "—",
    val plugged: String? = null,
    val remainingMin: Int? = null,
    val chargeWatts: Float? = null,
    /** True when the phone does not let us read GPU load (checked for a few seconds with a core). */
    val gpuHidden: Boolean = false,
) {
    /** Rough performance index: current CPU clock vs max, reduced when hot. */
    val perfIndex: Int?
        get() {
            val cur = cpuMhz ?: return null
            val max = cpuMaxMhz ?: return null
            val t = cpuTemp ?: batTemp
            val thermal = if (t <= 40f) 1f else (1f - (t - 40f) * 0.025f).coerceAtLeast(0.5f)
            return (100f * cur / max * thermal * 1.35f).toInt().coerceIn(1, 150)
        }
}

/** Collects live device stats. One shell round-trip per sample keeps the overhead tiny. */
class StatsMonitor(private val ctx: Context, private val focus: () -> String? = { null }) {
    private var gpuMisses = 0
    private var sfBroken = false
    private var sfSame = 0
    private var layer: String? = null
    private var layerPkg: String? = null
    private var layerAge = 0
    private var lastFrames = -1L
    private var lastFramesT = 0L
    private var lastIdle = 0L
    private var lastTotal = 0L
    private var tick = 0
    private var lastPing: Int? = null
    private var last = Stats()

    suspend fun sample(): Stats = withContext(Dispatchers.IO) {
        tick++
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val bi = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val temp = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val volt = (bi?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f
        val status = bi?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val health = when (bi?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
            else -> "—"
        }
        val plugged = when (bi?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC adapter"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            8 -> "Dock"
            else -> null
        }
        val curRaw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val currentMa = if (curRaw == Int.MIN_VALUE || curRaw == 0) null
        else (if (kotlin.math.abs(curRaw) > 20_000) curRaw / 1000 else curRaw)

        var fps: Int? = null
        var cpu: Int? = null
        var gpu: Int? = null
        var gpuMhz: Int? = null
        var cpuTemp: Float? = null
        var cpuMhz: Int? = readCpuFreqDirect()

        val st = ShellManager.status.value
        if (st.anyGranted) {
            val r = ShellManager.exec(PROBE, 4_000)
            if (r.code >= 0) {
                val parts = (r.out + "\n").split("#--#")
                // 0: SurfaceFlinger page-flip counter (code 1013). Some ROMs answer with an error or a frozen value:
                // then the frame timestamps of the focused layer are used instead.
                val sf = parts.getOrNull(0).orEmpty()
                val frames = if (sfBroken || sf.contains("Error", true)) null
                else Regex("Parcel\\(\\s*([0-9a-fA-F]{8})[\\s')]").find(sf)?.groupValues?.get(1)?.toLongOrNull(16)?.takeIf { it > 0 }
                if (frames != null) {
                    val now = System.nanoTime()
                    if (lastFrames >= 0 && frames >= lastFrames) {
                        val dt = (now - lastFramesT) / 1e9
                        if (dt > 0.2) fps = ((frames - lastFrames) / dt).toInt().coerceIn(0, 240)
                    }
                    sfSame = if (frames == lastFrames) sfSame + 1 else 0
                    if (sfSame >= 5) sfBroken = latencyFps() != null
                    lastFrames = frames; lastFramesT = now
                } else {
                    if (!sfBroken && tick > 1) sfBroken = true
                    fps = latencyFps()
                }
                // 1: /proc/stat
                parts.getOrNull(1)?.trim()?.split(Regex("\\s+"))?.drop(1)?.mapNotNull { it.toLongOrNull() }?.let { v ->
                    if (v.size >= 4) {
                        val idle = v[3] + (v.getOrNull(4) ?: 0)
                        val total = v.sum()
                        if (lastTotal > 0 && total > lastTotal) cpu = (100 * (1 - (idle - lastIdle).toDouble() / (total - lastTotal))).toInt().coerceIn(0, 100)
                        lastIdle = idle; lastTotal = total
                    }
                }
                // 2: GPU busy (Adreno / Mali / Exynos / MediaTek / devfreq), tagged lines
                gpu = parseGpu(parts.getOrNull(2).orEmpty())
                // 3: GPU clock
                parts.getOrNull(3)?.lines()?.firstNotNullOfOrNull { Regex("^\\s*(\\d+)").find(it)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { v -> v > 0 } }?.let {
                    gpuMhz = (if (it > 10_000_000) it / 1_000_000 else if (it > 10_000) it / 1000 else it).toInt()
                }
                // 4: CPU freqs
                parts.getOrNull(4)?.lines()?.mapNotNull { it.trim().toLongOrNull() }?.maxOrNull()?.let { cpuMhz = (it / 1000).toInt() }
                // 5: CPU temp
                parts.getOrNull(5)?.lines()?.mapNotNull { it.trim().toLongOrNull() }?.filter { it in 1..200_000 }?.maxOrNull()?.let {
                    cpuTemp = if (it > 1000) it / 1000f else it.toFloat()
                }
            }
        }

        if (gpu == null) gpu = readGpuDirect()
        if (gpu == null && st.anyGranted) gpuMisses++ else if (gpu != null) gpuMisses = 0
        if (tick % 3 == 1) lastPing = ping()

        // Time remaining: discharge estimate from the charge counter, or Android's charge-time estimate.
        val counter = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) // µAh
        val remaining = when {
            charging && android.os.Build.VERSION.SDK_INT >= 28 ->
                bm.computeChargeTimeRemaining().takeIf { it > 0 }?.let { (it / 60000).toInt() }
            !charging && currentMa != null && kotlin.math.abs(currentMa) > 50 && counter > 0 && counter != Int.MIN_VALUE ->
                (counter / 1000.0 / kotlin.math.abs(currentMa) * 60).toInt().coerceAtMost(48 * 60)
            else -> null
        }
        val watts = if (charging && currentMa != null) kotlin.math.abs(currentMa) / 1000f * volt else null

        Stats(
            fps = fps ?: last.fps.takeIf { lastFrames >= 0 },
            cpu = cpu ?: last.cpu,
            cpuMhz = cpuMhz,
            gpu = gpu,
            gpuMhz = gpuMhz,
            ramPct = (100 * (mi.totalMem - mi.availMem) / mi.totalMem.coerceAtLeast(1)).toInt(),
            ramUsedMb = (mi.totalMem - mi.availMem) / 1048576,
            ramTotalMb = mi.totalMem / 1048576,
            battery = level,
            batTemp = temp,
            cpuTemp = cpuTemp,
            currentMa = currentMa,
            voltage = volt,
            charging = charging,
            ping = lastPing,
            cpuMaxMhz = cpuMax,
            health = health,
            plugged = plugged,
            remainingMin = remaining,
            chargeWatts = watts,
            gpuHidden = gpu == null && gpuMisses >= 3,
        ).also { last = it }
    }

    /** First usable GPU load from the tagged probe output: P = percent file, B = kgsl "busy total", L = devfreq "45@…Hz". */
    private fun parseGpu(out: String): Int? {
        val lines = out.lines().map { it.trim() }
        fun firstInt(t: String) = Regex("(\\d+)").find(t)?.groupValues?.get(1)?.toIntOrNull()
        lines.filter { it.startsWith("P ") }.firstNotNullOfOrNull { firstInt(it.substring(2))?.takeIf { v -> v in 0..100 } }?.let { return it }
        lines.firstOrNull { it.startsWith("B ") }?.substring(2)?.trim()?.split(Regex("\\s+"))?.mapNotNull { it.toLongOrNull() }?.let { v ->
            if (v.size >= 2 && v[1] > 0) return (v[0] * 100 / v[1]).toInt().coerceIn(0, 100)
        }
        return lines.filter { it.startsWith("L ") }.firstNotNullOfOrNull { firstInt(it.substring(2))?.takeIf { v -> v in 0..100 } }
    }

    /** Some phones let any app read the GPU load: no core needed then. */
    private fun readGpuDirect(): Int? = try {
        GPU_FILES.firstNotNullOfOrNull { p ->
            File(p).takeIf { it.canRead() }?.readText()?.let { Regex("(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { v -> v in 0..100 } }
        }
    } catch (_: Throwable) {
        null
    }

    /** FPS of the focused app from SurfaceFlinger frame timestamps (`--latency`), for ROMs where code 1013 does not work. */
    private suspend fun latencyFps(): Int? {
        val pkg = focus() ?: ctx.packageName
        if (layer == null || layerPkg != pkg || layerAge++ > 10) {
            layerAge = 0; layerPkg = pkg
            val list = ShellManager.exec("dumpsys SurfaceFlinger --list", 4_000).out.lines().map { it.trim() }.filter { it.contains(pkg) }
            layer = list.firstOrNull { it.startsWith("SurfaceView") && !it.contains("Background") }
                ?: list.firstOrNull { it.contains("BLAST") && !it.startsWith("Bounds") }
                ?: list.firstOrNull { !it.startsWith("Bounds") }
        }
        val l = layer ?: return null
        val now = System.nanoTime()
        val r = ShellManager.exec("dumpsys SurfaceFlinger --latency '${l.replace("'", "'\\''")}'", 4_000)
        val ts = r.out.lines().drop(1).mapNotNull { line ->
            line.trim().split(Regex("\\s+")).getOrNull(1)?.toLongOrNull()?.takeIf { it in 1 until Long.MAX_VALUE }
        }
        if (ts.isEmpty()) { layer = null; return null }
        return ts.count { it > now - 1_000_000_000L && it <= now + 50_000_000L }.coerceIn(0, 240)
    }

    private val cpuMax: Int? by lazy {
        try {
            (0 until 16).mapNotNull { File("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq").takeIf { f -> f.canRead() }?.readText()?.trim()?.toLongOrNull() }
                .maxOrNull()?.let { (it / 1000).toInt() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readCpuFreqDirect(): Int? = try {
        (0 until 16).mapNotNull { File("/sys/devices/system/cpu/cpu$it/cpufreq/scaling_cur_freq").takeIf { f -> f.canRead() }?.readText()?.trim()?.toLongOrNull() }
            .maxOrNull()?.let { (it / 1000).toInt() }
    } catch (_: Throwable) {
        null
    }

    private fun ping(): Int? = try {
        val t = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress("1.1.1.1", 443), 1500) }
        ((System.nanoTime() - t) / 1_000_000).toInt()
    } catch (_: Throwable) {
        null
    }

    companion object {
        private const val SEP = "echo '#--#'"
        private val GPU_FILES = listOf(
            "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage", "/sys/kernel/gpu/gpu_busy", "/sys/class/misc/mali0/device/utilization",
            "/sys/devices/platform/mali.0/utilization", "/sys/kernel/ged/hal/gpu_utilization", "/sys/module/ged/parameters/gpu_loading",
            "/proc/mtk_mali/utilization", "/sys/class/kgsl/kgsl-3d0/devfreq/gpu_load",
        )
        private const val GPU_DEVFREQ = "*gpu*|*mali*|*kgsl*|*g3d*|*sgpu*|*.gpu"
        private val GPU_LOAD = (
            "for f in ${GPU_FILES.joinToString(" ")} /sys/devices/platform/*.mali/utilization /sys/devices/platform/*/*.mali/utilization; do " +
                "[ -r \"§f\" ] && echo \"P §(head -n 1 \"§f\" 2>/dev/null)\"; done; " +
                "[ -r /sys/class/kgsl/kgsl-3d0/gpubusy ] && echo \"B §(cat /sys/class/kgsl/kgsl-3d0/gpubusy 2>/dev/null)\"; " +
                "for d in /sys/class/devfreq/*; do case \"§d\" in $GPU_DEVFREQ) [ -r \"§d/load\" ] && echo \"L §(cat \"§d/load\" 2>/dev/null)\";; esac; done"
            ).replace('§', '$')
        private val GPU_CLOCK = (
            "for f in /sys/class/kgsl/kgsl-3d0/gpuclk /sys/kernel/gpu/gpu_clock /sys/class/misc/mali0/device/clock /sys/kernel/ged/hal/current_freqency; do " +
                "[ -r \"§f\" ] && head -n 1 \"§f\" 2>/dev/null; done; " +
                "for d in /sys/class/devfreq/*; do case \"§d\" in $GPU_DEVFREQ) cat \"§d/cur_freq\" 2>/dev/null;; esac; done"
            ).replace('§', '$')
        private val PROBE = listOf(
            "service call SurfaceFlinger 1013 2>/dev/null | head -n 1",
            "head -n 1 /proc/stat 2>/dev/null",
            GPU_LOAD,
            GPU_CLOCK,
            "cat /sys/devices/system/cpu/cpu*/cpufreq/scaling_cur_freq 2>/dev/null",
            "for z in /sys/class/thermal/thermal_zone*; do case \"\$(cat \$z/type 2>/dev/null)\" in *cpu*|*CPU*|*tsens_tz_sensor*|*soc_max*|*mtktscpu*|*cpu-*) cat \$z/temp 2>/dev/null;; esac; done",
        ).joinToString("; $SEP; ")
    }
}
