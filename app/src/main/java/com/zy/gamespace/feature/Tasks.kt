package com.zy.gamespace.feature

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.zy.gamespace.core.AppRepo
import com.zy.gamespace.shell.ShellManager
import com.zy.gamespace.shell.ShellResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One-shot tools (AOT compile, cache cleaning, RAM clean, TRIM…) run as a list of steps,
 * so the Task page can show live status per step, elapsed time, a log and a before/after result.
 */
enum class StepState { WAIT, RUN, OK, FAIL, SKIP }
enum class RunState { RUNNING, DONE, FAILED }

data class StepUi(val label: String, val state: StepState = StepState.WAIT, val detail: String? = null, val ms: Long = 0)
data class Metric(val label: String, val before: String, val after: String, val change: String? = null, val good: Boolean? = null)

data class TaskRun(
    val taskId: String,
    val pkg: String?,
    val label: String?,
    val state: RunState,
    val steps: List<StepUi>,
    val log: List<String>,
    val metrics: List<Metric>,
    val summary: String?,
    val startedAt: Long,
    val endedAt: Long? = null,
) {
    val done get() = steps.count { it.state == StepState.OK || it.state == StepState.SKIP || it.state == StepState.FAIL }
}

class StepFail(msg: String) : Exception(msg)

/** What a step can use: the shell (logged), the app context and the metrics table. */
class TaskCtx(val app: Context, val pkg: String?, val root: Boolean, private val onLog: (String) -> Unit, private val onMetric: (Metric) -> Unit) {
    val vars = HashMap<String, Any>()

    fun log(s: String) = onLog(s)
    fun metric(m: Metric) = onMetric(m)
    fun fail(msg: String): Nothing = throw StepFail(msg)

    suspend fun sh(cmd: String, timeoutMs: Long = 30_000): ShellResult {
        log("$ $cmd")
        val r = ShellManager.exec(cmd, timeoutMs)
        r.out.lines().map { it.trimEnd() }.filter { it.isNotBlank() }.take(12).forEach { log("  $it") }
        if (!r.ok) log("  (exit ${r.code})")
        return r
    }

    fun pkgOrFail(): String = pkg ?: fail("Select a game first")
}

data class TaskStep(val label: String, val optional: Boolean = false, val run: suspend TaskCtx.() -> String?)

data class TaskDef(
    val id: String,
    val title: String,
    val desc: String,
    val group: String,
    val needsGame: Boolean = false,
    val est: String = "a few seconds",
    val warning: String? = null,
    val steps: () -> List<TaskStep>,
    val summary: TaskCtx.(ms: Long) -> String,
    /** Short name for the action selector. */
    val short: String = title,
    /** Shown as a secondary button (e.g. "Reset") instead of in the selector. */
    val secondary: Boolean = false,
)

object Tasks {
    fun fmtMb(bytes: Long): String = if (bytes >= 1L shl 30) "%.2f GB".format(bytes / (1024f * 1024f * 1024f)) else "${bytes / (1024 * 1024)} MB"
    fun fmtMs(ms: Long): String = if (ms < 1000) "${ms} ms" else if (ms < 60_000) "%.1f s".format(ms / 1000f) else "${ms / 60_000}m ${(ms / 1000) % 60}s"

    fun freeStorage(): Long = StatFs(Environment.getDataDirectory().path).availableBytes
    fun freeRam(ctx: Context): Long =
        ActivityManager.MemoryInfo().also { (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }.availMem

    /** ART compiler filter of the game's base APK, e.g. "speed-profile", "speed", "verify". */
    private suspend fun TaskCtx.compileFilter(pkg: String): String {
        val r = sh("pm art dump $pkg 2>/dev/null || dumpsys package $pkg", 60_000)
        val text = r.out
        val block = text.indexOf("[$pkg]").let { i -> if (i >= 0) text.substring(i).let { s -> s.substring(0, s.indexOf("\n[", 1).takeIf { it > 0 } ?: s.length) } else text }
        return Regex("status=([A-Za-z_-]+)").find(block)?.groupValues?.get(1) ?: "unknown"
    }

    private fun storageMeasure(key: String, label: String) = TaskStep(label) {
        val f = freeStorage(); vars[key] = f; "Free: ${fmtMb(f)}"
    }

    private fun storageResult(label: String = "Measure again") = TaskStep(label) {
        delay(600)
        val before = vars["free0"] as Long
        val after = freeStorage()
        val diff = after - before
        metric(Metric("Free storage", fmtMb(before), fmtMb(after), (if (diff >= 0) "+" else "−") + fmtMb(kotlin.math.abs(diff)), diff > 0))
        vars["freed"] = diff
        "Free: ${fmtMb(after)}"
    }

    private fun compileTask(id: String, title: String, desc: String, mode: String?, est: String, short: String) = TaskDef(
        id, title, desc, "Compile", needsGame = true, est = est, short = short, secondary = mode == null,
        warning = "The game is closed while it compiles.",
        steps = {
            listOf(
                TaskStep("Read compile state") {
                    val f = compileFilter(pkgOrFail()); vars["f0"] = f; "Filter: $f"
                },
                TaskStep("Close the game") { sh("am force-stop ${pkgOrFail()}"); "Closed" },
                TaskStep(if (mode == null) "Reset compilation" else "Compile with dex2oat ($mode)") {
                    val p = pkgOrFail()
                    val r = if (mode == null) sh("cmd package compile --reset $p", 600_000)
                    else sh("cmd package compile -m $mode -f $p", 900_000)
                    if (!r.ok || r.out.contains("Failure", true) || r.out.contains("Error", true)) fail(r.out.lines().firstOrNull { it.isNotBlank() }?.take(90) ?: "exit ${r.code}")
                    "Success"
                },
                TaskStep("Verify result") {
                    val after = compileFilter(pkgOrFail())
                    val before = vars["f0"] as? String ?: "?"
                    vars["f1"] = after
                    metric(Metric("Compiler filter", before, after, good = if (mode == null) null else after.startsWith(mode.substringBefore('-'))))
                    "Filter: $after"
                },
            )
        },
        summary = { ms -> "${if (mode == null) "Reset" else "Compiled"} in ${fmtMs(ms)} • now ${vars["f1"] ?: "?"}" },
    )

    val all: List<TaskDef> = listOf(
        compileTask(
            "aot", "Optimize game (AOT)", "Full ahead-of-time compile (dex2oat speed): faster loading and fewer stutters. Uses more storage.",
            "speed", "10 s – 3 min", "Full (speed)",
        ),
        compileTask(
            "aot_profile", "Balanced compile", "Compile only the code the game really uses (speed-profile). Good balance of speed and size.",
            "speed-profile", "5 s – 1 min", "Balanced",
        ),
        compileTask("aot_reset", "Reset compile", "Return the game to Android's default compilation.", null, "5 – 30 s", "Reset"),
        TaskDef(
            "cache", "Clear game cache", "Deletes only the game's cache files. Your progress, login and data stay.", "Clean", needsGame = true,
            steps = {
                listOf(
                    storageMeasure("free0", "Measure storage"),
                    TaskStep("Close the game") { sh("am force-stop ${pkgOrFail()}"); "Closed" },
                    TaskStep("Delete cache") {
                        val p = pkgOrFail()
                        if (root) sh("rm -rf /data/data/$p/cache/* /data/data/$p/code_cache/* /sdcard/Android/data/$p/cache/*")
                        else {
                            val r = sh("pm clear --cache-only $p")
                            if (!r.ok) sh("rm -rf /sdcard/Android/data/$p/cache/*")
                        }
                        "Done"
                    },
                    storageResult(),
                )
            },
            summary = { ms -> "Freed ${fmtMb((vars["freed"] as? Long ?: 0L).coerceAtLeast(0))} in ${fmtMs(ms)}" },
            short = "Game cache",
        ),
        TaskDef(
            "trim_caches", "Trim all caches", "Asks Android to free the cache of every app.", "Clean", est = "5 – 30 s",
            steps = {
                listOf(
                    storageMeasure("free0", "Measure storage"),
                    TaskStep("Trim caches of all apps") { sh("pm trim-caches 999G", 180_000); "Done" },
                    storageResult(),
                )
            },
            summary = { ms -> "Freed ${fmtMb((vars["freed"] as? Long ?: 0L).coerceAtLeast(0))} in ${fmtMs(ms)}" },
            short = "All caches",
        ),
        TaskDef(
            "ram", "Clean RAM", "Stops background apps (and drops kernel caches with root) to give the game more memory.", "Clean",
            steps = {
                listOf(
                    TaskStep("Measure memory") { val f = freeRam(app); vars["r0"] = f; "Available: ${fmtMb(f)}" },
                    TaskStep("Stop background apps") { sh("am kill-all"); "Done" },
                    TaskStep("Drop kernel caches", optional = true) {
                        if (!root) "Skipped (needs root)" else {
                            sh("sync; echo 3 > /proc/sys/vm/drop_caches; echo 1 > /proc/sys/vm/compact_memory 2>/dev/null"); "Done"
                        }
                    },
                    TaskStep("Measure again") {
                        delay(1200)
                        val before = vars["r0"] as Long
                        val after = freeRam(app)
                        val d = after - before
                        vars["freed"] = d
                        metric(Metric("Available RAM", fmtMb(before), fmtMb(after), (if (d >= 0) "+" else "−") + fmtMb(kotlin.math.abs(d)), d > 0))
                        "Available: ${fmtMb(after)}"
                    },
                )
            },
            summary = { ms -> "+${fmtMb((vars["freed"] as? Long ?: 0L).coerceAtLeast(0))} RAM in ${fmtMs(ms)}" },
            short = "RAM",
        ),
        TaskDef(
            "fstrim", "Storage TRIM", "Tells the storage chip which blocks are free so loading and saving stay fast. Android does it by itself about once a day while charging; run it after deleting or updating big games.", "Storage",
            steps = {
                listOf(
                    TaskStep("Request TRIM") {
                        val r = sh("sm fstrim", 300_000)
                        if (!r.ok) fail(r.out.lines().firstOrNull { it.isNotBlank() }?.take(90) ?: "exit ${r.code}")
                        "Requested"
                    },
                    TaskStep("Run idle maintenance", optional = true) { val r = sh("sm idle-maint run", 60_000); if (r.ok) "Started" else "Not available" },
                )
            },
            summary = { ms -> "TRIM requested in ${fmtMs(ms)} • finishing in background" },
            short = "Storage TRIM",
        ),
        TaskDef(
            "force_stop", "Force stop game", "Kills the selected game completely.", "Game", needsGame = true,
            steps = {
                listOf(
                    TaskStep("Check process") { val r = sh("pidof ${pkgOrFail()}"); vars["was"] = r.out.isNotBlank(); if (r.out.isNotBlank()) "Running (pid ${r.out.trim()})" else "Not running" },
                    TaskStep("Force stop") { sh("am force-stop ${pkgOrFail()}"); "Done" },
                    TaskStep("Verify") {
                        delay(400)
                        val alive = sh("pidof ${pkgOrFail()}").out.isNotBlank()
                        if (alive) fail("Still running")
                        metric(Metric("Process", if (vars["was"] == true) "running" else "stopped", "stopped", good = true))
                        "Stopped"
                    },
                )
            },
            summary = { ms -> "Game stopped in ${fmtMs(ms)}" },
            short = "Stop game",
        ),
        TaskDef(
            "display", "Reset display", "Puts the screen resolution and density back to the phone's original values. Use it if the screen looks too big, too small or blurry after a resolution change or another tool.", "Game",
            steps = {
                listOf(
                    TaskStep("Read display") {
                        val s = sh("wm size").out.lines().lastOrNull { it.isNotBlank() }?.substringAfter(": ")?.trim() ?: "?"
                        val d = sh("wm density").out.lines().lastOrNull { it.isNotBlank() }?.substringAfter(": ")?.trim() ?: "?"
                        vars["s0"] = s; vars["d0"] = d; "$s • $d dpi"
                    },
                    TaskStep("Reset size & density") { sh("wm size reset; wm density reset"); "Done" },
                    TaskStep("Verify") {
                        val s = sh("wm size").out.lines().lastOrNull { it.isNotBlank() }?.substringAfter(": ")?.trim() ?: "?"
                        val d = sh("wm density").out.lines().lastOrNull { it.isNotBlank() }?.substringAfter(": ")?.trim() ?: "?"
                        metric(Metric("Resolution", vars["s0"] as String, s))
                        metric(Metric("Density", vars["d0"] as String, d))
                        "$s • $d dpi"
                    },
                )
            },
            summary = { ms -> "Display restored in ${fmtMs(ms)}" },
            short = "Reset display",
        ),
        TaskDef(
            "batt_stats", "Reset battery stats", "Clears Android's battery usage history so you can measure a game's drain from zero. It does not make the battery healthier or faster.", "Storage",
            steps = { listOf(TaskStep("Reset battery history") { sh("dumpsys batterystats --reset"); "Done" }) },
            summary = { ms -> "Battery stats reset in ${fmtMs(ms)}" },
            short = "Battery stats",
        ),
    )

    operator fun get(id: String) = all.firstOrNull { it.id == id }
}

/** Runs one task at a time, in the background, so the page can be closed and reopened. */
object TaskRunner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<TaskRun?>(null)
    val state: StateFlow<TaskRun?> = _state
    /** Last finished run per task id (shown in the Tools list). */
    private val _history = MutableStateFlow<Map<String, TaskRun>>(emptyMap())
    val history: StateFlow<Map<String, TaskRun>> = _history

    val running get() = _state.value?.state == RunState.RUNNING

    fun start(ctx: Context, def: TaskDef, pkg: String?, root: Boolean): Boolean {
        if (running) return false
        val steps = def.steps()
        val now = System.currentTimeMillis()
        _state.value = TaskRun(def.id, pkg, pkg?.let { AppRepo.label(ctx, it) }, RunState.RUNNING, steps.map { StepUi(it.label) }, emptyList(), emptyList(), null, now)
        val tctx = TaskCtx(
            ctx.applicationContext, pkg, root,
            onLog = { line -> _state.update { it?.copy(log = (it.log + line).takeLast(200)) } },
            onMetric = { m -> _state.update { it?.copy(metrics = it.metrics.filter { x -> x.label != m.label } + m) } },
        )
        scope.launch {
            var failed: String? = null
            for ((i, step) in steps.withIndex()) {
                setStep(i) { it.copy(state = StepState.RUN) }
                val t0 = System.currentTimeMillis()
                try {
                    val detail = step.run(tctx)
                    setStep(i) { it.copy(state = StepState.OK, detail = detail, ms = System.currentTimeMillis() - t0) }
                } catch (e: Throwable) {
                    val msg = e.message ?: e.javaClass.simpleName
                    tctx.log("  ✖ $msg")
                    if (step.optional) setStep(i) { it.copy(state = StepState.SKIP, detail = msg, ms = System.currentTimeMillis() - t0) }
                    else {
                        setStep(i) { it.copy(state = StepState.FAIL, detail = msg, ms = System.currentTimeMillis() - t0) }
                        failed = msg
                        break
                    }
                }
            }
            val end = System.currentTimeMillis()
            _state.update { r ->
                r?.copy(
                    state = if (failed == null) RunState.DONE else RunState.FAILED,
                    summary = failed?.let { "Failed: $it" } ?: def.summary(tctx, end - r.startedAt),
                    endedAt = end,
                    steps = if (failed != null) r.steps.map { s -> if (s.state == StepState.WAIT) s.copy(state = StepState.SKIP, detail = "Not run") else s } else r.steps,
                )
            }
            _state.value?.let { fin -> _history.update { it + (def.id to fin) } }
        }
        return true
    }

    private fun setStep(i: Int, f: (StepUi) -> StepUi) =
        _state.update { r -> r?.copy(steps = r.steps.mapIndexed { j, s -> if (j == i) f(s) else s }) }

    /** Forget a finished run so the page shows the start screen again. */
    fun clear() {
        if (!running) _state.value = null
    }
}
