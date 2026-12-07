package com.zy.gamespace.shell

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class ShellResult(val code: Int, val out: String) {
    val ok: Boolean get() = code == 0
}

enum class Backend(val label: String) {
    ROOT("Root (su)"),
    SHIZUKU("Shizuku"),
    ADB("LibADB"),
}

interface Shell {
    val backend: Backend
    val isRoot: Boolean
    val alive: Boolean
    suspend fun exec(cmd: String, timeoutMs: Long = 15_000): ShellResult
    fun close()
}

/** Quote a value for /system/bin/sh. */
fun shq(s: String): String = "'" + s.replace("'", "'\\''") + "'"

/**
 * A long-lived `sh` process (su, Shizuku remote process or `adb shell`).
 * Commands are serialized and delimited with a unique end marker that also carries the exit code,
 * so spawning cost is paid only once and root managers do not toast for every command.
 */
class PersistentShell(
    private val process: Process,
    override val backend: Backend,
    override val isRoot: Boolean,
) : Shell {

    private val writer = process.outputStream.bufferedWriter()
    private val lines = LinkedBlockingQueue<String>()
    private val mutex = Mutex()

    @Volatile
    private var dead = false

    override val alive: Boolean get() = !dead

    init {
        thread(isDaemon = true, name = "gs-sh-out") {
            try {
                process.inputStream.bufferedReader().forEachLine { lines.put(it) }
            } catch (_: Throwable) {
            }
            dead = true
            lines.put(EOF)
        }
        thread(isDaemon = true, name = "gs-sh-err") {
            try {
                process.errorStream.bufferedReader().forEachLine { }
            } catch (_: Throwable) {
            }
        }
    }

    override suspend fun exec(cmd: String, timeoutMs: Long): ShellResult = mutex.withLock {
        withContext(Dispatchers.IO) { execLocked(cmd, timeoutMs) }
    }

    private fun execLocked(cmd: String, timeoutMs: Long): ShellResult {
        if (dead) return ShellResult(-1, "shell is not running")
        lines.clear()
        val marker = "__GS_END_${System.nanoTime()}__"
        try {
            writer.write("{ $cmd\n} </dev/null 2>&1; echo \"$marker\$?\"\n")
            writer.flush()
        } catch (e: IOException) {
            dead = true
            return ShellResult(-1, e.message ?: "write failed")
        }
        val sb = StringBuilder()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val left = deadline - System.currentTimeMillis()
            val line = if (left > 0) lines.poll(left, TimeUnit.MILLISECONDS) else null
            if (line == null) {
                // Stuck command (e.g. unbalanced quote): kill the shell, the manager reopens it.
                close()
                return ShellResult(-2, sb.append("timeout").toString())
            }
            if (line === EOF) {
                dead = true
                return ShellResult(-1, sb.toString().trimEnd())
            }
            val idx = line.indexOf(marker)
            if (idx >= 0) {
                if (idx > 0) sb.append(line, 0, idx).append('\n')
                val code = line.substring(idx + marker.length).trim().toIntOrNull() ?: -1
                return ShellResult(code, sb.toString().trimEnd())
            }
            sb.append(line).append('\n')
        }
    }

    override fun close() {
        dead = true
        try {
            writer.write("exit\n"); writer.flush()
        } catch (_: Throwable) {
        }
        try {
            process.destroy()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private val EOF = String(charArrayOf('\u0000'))
    }
}
