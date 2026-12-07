package com.zy.gamespace.core

import android.content.Context
import com.zy.gamespace.shell.ShellManager

data class HeavyApp(val pkg: String, val label: String, val mb: Int)

/** Background apps using the most memory (needs a core: Shizuku / Root / LibADB). */
object ProcessRepo {
    suspend fun heavyApps(ctx: Context, exclude: Set<String>, limit: Int = 6): List<HeavyApp>? {
        val r = ShellManager.exec("ps -A -o RSS,NAME", 8_000)
        if (!r.ok) return null
        val apps = AppRepo.load(ctx).filter { !it.system && !it.isGame && it.pkg !in exclude }.associateBy { it.pkg }
        val byPkg = HashMap<String, Long>()
        r.out.lineSequence().drop(1).forEach { line ->
            val parts = line.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size == 2) {
                val kb = parts[0].toLongOrNull() ?: return@forEach
                val pkg = parts[1].substringBefore(':')
                if (pkg in apps) byPkg[pkg] = (byPkg[pkg] ?: 0L) + kb
            }
        }
        return byPkg.entries.sortedByDescending { it.value }.take(limit)
            .map { HeavyApp(it.key, apps[it.key]!!.label, (it.value / 1024).toInt()) }
    }

    suspend fun stop(pkg: String) = ShellManager.exec("am force-stop $pkg")

    suspend fun clearRam(pkgs: List<String>) {
        ShellManager.exec("am kill-all")
        for (p in pkgs) ShellManager.exec("am kill $p")
    }
}
