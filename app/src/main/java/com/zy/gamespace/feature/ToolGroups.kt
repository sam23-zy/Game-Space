package com.zy.gamespace.feature

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** One line of a tool group's live status. [good]: true = green, false = amber, null = neutral. */
data class StatusItem(val label: String, val value: String, val note: String? = null, val good: Boolean? = null)

/**
 * Similar tools share one page and one card: e.g. Full / Balanced / Reset compile are all "Game compile".
 * [status] reads the current state each time the page opens; without a core, shell-only values are "Unknown".
 */
class ToolGroup(
    val id: String,
    val title: String,
    val desc: String,
    val kind: String,
    private val actionIds: List<String>,
    val status: suspend (ctx: Context, pkg: String?, core: Boolean, root: Boolean) -> List<StatusItem>,
) {
    val actions: List<TaskDef> get() = actionIds.mapNotNull { Tasks[it] }
    val primary get() = actions.filter { !it.secondary }
    val secondary get() = actions.filter { it.secondary }
    val perGame get() = actions.any { it.needsGame }
    operator fun contains(taskId: String?) = taskId != null && taskId in actionIds
}

data class StatusSnap(val items: List<StatusItem>, val pkg: String?, val core: Boolean, val at: Long, val loading: Boolean)

object ToolGroups {
    private const val UNKNOWN = "Unknown"
    private const val NEEDS_CORE = "Needs Shizuku, Root or LibADB"

    private suspend fun sh(cmd: String, timeout: Long = 15_000): String? {
        val r = withTimeoutOrNull(timeout + 2000) { ShellManager.exec(cmd, timeout) } ?: return null
        return r.out.takeIf { r.ok || it.isNotBlank() }
    }

    private fun unknown(label: String, note: String = NEEDS_CORE) = StatusItem(label, UNKNOWN, note)

    /** What an ART compiler filter means for the player. */
    fun filterMeaning(f: String): Pair<String, Boolean?> = when (f) {
        "speed", "everything" -> "Fully compiled (fastest)" to true
        "speed-profile" -> "Balanced — hot code compiled" to true
        "verify", "quicken", "assume-verified", "extract", "run-from-apk", "run-from-apk-fallback", "space", "space-profile" ->
            "Android default (not compiled)" to null
        "error" -> "Compile error" to false
        else -> "Unrecognised state" to null
    }

    private suspend fun compileStatus(ctx: Context, pkg: String?, core: Boolean, root: Boolean): List<StatusItem> {
        if (pkg == null) return listOf(StatusItem("Game", "None selected", "Add a game first"))
        if (!core) return listOf(unknown("Compiler filter"), unknown("Last compile reason"))
        val text = sh("pm art dump $pkg 2>/dev/null || dumpsys package $pkg", 45_000)
            ?: return listOf(StatusItem("Compiler filter", UNKNOWN, "Android did not answer", false))
        val block = text.indexOf("[$pkg]").let { i ->
            if (i < 0) text else text.substring(i).let { s -> s.substring(0, s.indexOf("\n[", 1).takeIf { it > 0 } ?: s.length) }
        }
        val filter = Regex("status=([A-Za-z_-]+)").find(block)?.groupValues?.get(1)
        val reason = Regex("reason=([A-Za-z_-]+)").find(block)?.groupValues?.get(1)
        val (meaning, good) = filter?.let { filterMeaning(it) } ?: ("No dexopt info found" to false)
        return listOf(
            StatusItem("Compiler filter", filter ?: UNKNOWN, meaning, good),
            StatusItem("Last compile reason", reason ?: UNKNOWN, reasonMeaning(reason)),
        )
    }

    private fun reasonMeaning(r: String?): String? = when (r) {
        null -> null
        "cmdline" -> "Compiled manually (by a tool)"
        "install", "install-dm", "install-fast", "install-bulk" -> "Compiled when installed"
        "bg-dexopt", "bg-dexopt-hl" -> "Android background optimisation"
        "ab-ota", "boot-after-ota", "first-boot" -> "System update / first boot"
        "prebuilt" -> "Preinstalled app"
        else -> null
    }

    private suspend fun cleanStatus(ctx: Context, pkg: String?, core: Boolean, root: Boolean): List<StatusItem> {
        val out = mutableListOf<StatusItem>()
        out += StatusItem("Free storage", Tasks.fmtMb(Tasks.freeStorage()), "Internal storage", Tasks.freeStorage() > 2L * 1024 * 1024 * 1024)
        val ram = Tasks.freeRam(ctx)
        out += StatusItem("Available RAM", Tasks.fmtMb(ram), "Memory free for apps", ram > 1500L * 1024 * 1024)
        if (pkg == null) return out + StatusItem("Game cache", "—", "Add a game first")
        if (!core) return out + unknown("Game cache") + unknown("Game process")
        // Cache size: exact with root, external cache (+ Android's last estimate) without it.
        val kb = if (root) {
            sh("du -sk /data/data/$pkg/cache /data/data/$pkg/code_cache /sdcard/Android/data/$pkg/cache 2>/dev/null")
                ?.lines()?.sumOf { it.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: 0L }
        } else {
            val ext = sh("du -sk /sdcard/Android/data/$pkg/cache 2>/dev/null")?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.toLongOrNull() ?: 0L
            ext + (diskstatsCache(pkg) ?: 0L) / 1024
        }
        out += if (kb == null) unknown("Game cache", "Could not read")
        else StatusItem("Game cache", Tasks.fmtMb(kb * 1024), if (root) "Internal + external cache" else "Estimate (Android disk stats)", if (kb > 300 * 1024) false else null)
        val pid = sh("pidof $pkg")?.trim().orEmpty()
        out += StatusItem("Game process", if (pid.isNotEmpty()) "Running" else "Stopped", if (pid.isNotEmpty()) "pid $pid" else "Not in memory", if (pid.isNotEmpty()) null else true)
        return out
    }

    /** Android's own cached per-app cache size, from `dumpsys diskstats` (bytes). */
    private suspend fun diskstatsCache(pkg: String): Long? {
        val t = sh("dumpsys diskstats", 10_000) ?: return null
        fun arr(key: String) = Regex("$key: \\[([^\\]]*)]").find(t)?.groupValues?.get(1)?.split(',')?.map { it.trim().trim('"') }
        val names = arr("Package Names") ?: return null
        val caches = arr("Cache Sizes") ?: return null
        val i = names.indexOf(pkg)
        return if (i >= 0) caches.getOrNull(i)?.toLongOrNull() else null
    }

    private suspend fun systemStatus(ctx: Context, pkg: String?, core: Boolean, root: Boolean): List<StatusItem> {
        val out = mutableListOf<StatusItem>()
        out += StatusItem("Free storage", Tasks.fmtMb(Tasks.freeStorage()), "Internal storage")
        val bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (bat != null) {
            val lvl = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val temp = bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            out += StatusItem("Battery", "$lvl% • " + "%.1f°C".format(temp), null, temp < 40f)
        }
        if (!core) return out + unknown("Resolution") + unknown("Density") + unknown("Last maintenance") + unknown("Battery history")
        val size = sh("wm size").orEmpty()
        val dens = sh("wm density").orEmpty()
        fun field(t: String, k: String) = t.lines().firstOrNull { it.startsWith(k) }?.substringAfter(":")?.trim()
        val ps = field(size, "Physical"); val os = field(size, "Override")
        val pd = field(dens, "Physical"); val od = field(dens, "Override")
        out += StatusItem("Resolution", os ?: ps ?: UNKNOWN, if (os != null) "Changed (default $ps)" else "Default", if (os != null) false else true)
        out += StatusItem("Density", (od ?: pd ?: UNKNOWN) + if (pd != null) " dpi" else "", if (od != null) "Changed (default $pd)" else "Default", if (od != null) false else true)
        val maint = sh("dumpsys mount 2>/dev/null | grep -i 'Last maintenance'", 10_000)?.lines()?.firstOrNull { it.isNotBlank() }
            ?.substringAfter(":")?.trim()
        out += StatusItem("Last maintenance", maint?.takeIf { it.isNotEmpty() } ?: UNKNOWN, "Idle maintenance / TRIM")
        val hist = sh("dumpsys batterystats 2>/dev/null | head -n 30", 12_000)?.let { Regex("Battery History \\((\\d+)% used").find(it)?.groupValues?.get(1) }
        out += StatusItem("Battery history", hist?.let { "$it% used" } ?: UNKNOWN, "Usage history buffer", hist?.toIntOrNull()?.let { it < 60 })
        return out
    }

    val all: List<ToolGroup> = listOf(
        ToolGroup(
            "compile", "Game compile",
            "Compile the game ahead of time with dex2oat. Full = fastest, Balanced = only the code the game uses. Reset returns to Android's default.",
            "Compile", listOf("aot", "aot_profile", "aot_reset"), ::compileStatus,
        ),
        ToolGroup(
            "clean", "Cleaner",
            "Free storage and memory before you play: the game's cache, every app's cache, background apps, or stop the game completely.",
            "Clean", listOf("cache", "trim_caches", "ram", "force_stop"), ::cleanStatus,
        ),
        ToolGroup(
            "system", "System maintenance",
            "Maintenance, not a boost: keep storage fast (TRIM), fix a wrong screen resolution/density, or restart battery usage measurement.",
            "Storage", listOf("fstrim", "display", "batt_stats"), ::systemStatus,
        ),
    )

    operator fun get(id: String?) = all.firstOrNull { it.id == id }
    fun ofTask(taskId: String?) = all.firstOrNull { taskId in it }
}

/** Latest status per group, refreshed every time a page opens or a run finishes. */
object ToolStatus {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()
    private val _snaps = MutableStateFlow<Map<String, StatusSnap>>(emptyMap())
    val snaps: StateFlow<Map<String, StatusSnap>> = _snaps

    fun refresh(ctx: Context, g: ToolGroup, pkg: String?, core: Boolean, root: Boolean) {
        val app = ctx.applicationContext
        synchronized(jobs) {
            jobs[g.id]?.cancel()
            _snaps.update { m -> m + (g.id to (m[g.id]?.copy(loading = true) ?: StatusSnap(emptyList(), pkg, core, 0, true))) }
            jobs[g.id] = scope.launch {
                val items = runCatching { g.status(app, pkg, core, root) }.getOrElse { listOf(StatusItem("Status", "Unknown", it.message, false)) }
                _snaps.update { it + (g.id to StatusSnap(items, pkg, core, System.currentTimeMillis(), false)) }
            }
        }
    }

    fun refreshAll(ctx: Context, pkg: String?, core: Boolean, root: Boolean) = ToolGroups.all.forEach { refresh(ctx, it, pkg, core, root) }
}
