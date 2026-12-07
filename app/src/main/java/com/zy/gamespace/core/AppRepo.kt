package com.zy.gamespace.core

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppInfo(val pkg: String, val label: String, val isGame: Boolean, val system: Boolean)

/** Launchable apps only, via a <queries> intent filter (no QUERY_ALL_PACKAGES needed). */
object AppRepo {
    private val icons = LruCache<String, ImageBitmap>(160)
    private val labels = HashMap<String, String>()

    suspend fun load(ctx: Context): List<AppInfo> = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != ctx.packageName }
            .map { ai ->
                val label = ai.loadLabel(pm).toString()
                synchronized(labels) { labels[ai.packageName] = label }
                AppInfo(ai.packageName, label, isGame(ai), ai.flags and ApplicationInfo.FLAG_SYSTEM != 0)
            }
            .sortedWith(compareByDescending<AppInfo> { it.isGame }.thenBy { it.label.lowercase() })
    }

    @Suppress("DEPRECATION")
    fun isGame(ai: ApplicationInfo): Boolean =
        (Build.VERSION.SDK_INT >= 26 && ai.category == ApplicationInfo.CATEGORY_GAME) ||
            (ai.flags and ApplicationInfo.FLAG_IS_GAME != 0)

    fun label(ctx: Context, pkg: String): String {
        synchronized(labels) { labels[pkg] }?.let { return it }
        return try {
            val pm = ctx.packageManager
            pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString().also { synchronized(labels) { labels[pkg] = it } }
        } catch (_: Exception) {
            pkg.substringAfterLast('.')
        }
    }

    fun installed(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getApplicationInfo(pkg, 0); true
    } catch (_: Exception) {
        false
    }

    fun cachedIcon(pkg: String): ImageBitmap? = icons.get(pkg)

    suspend fun icon(ctx: Context, pkg: String, px: Int = 144): ImageBitmap? {
        icons.get(pkg)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                ctx.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap().also { icons.put(pkg, it) }
            } catch (_: Exception) {
                null
            }
        }
    }

    fun launch(ctx: Context, pkg: String): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        } catch (_: Exception) {
            false
        }
    }
}
