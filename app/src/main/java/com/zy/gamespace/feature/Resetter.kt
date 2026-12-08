package com.zy.gamespace.feature

import android.content.Context
import android.os.Build
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.service.BoostSession
import com.zy.gamespace.service.GameBoostService
import com.zy.gamespace.service.SessionState
import com.zy.gamespace.shell.Shell
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The only reset in Game Space. "Reset to default" (Tuning) also restores a changed resolution/density and
 * undoes a manual AOT compile.
 * "Reset to default" (Tuning) and "Reset to original" (Light Texture): puts both the saved per-game
 * settings and the system back to how they were before Game Space touched them.
 */
object Resetter {
    enum class Scope { ALL, TEXTURE, LITE }

    private val TEXTURE_KEYS = listOf("light_texture", "lt_sharp", "lt_steps")
    private val LITE_KEYS = listOf("lw_texture", "fps_target", "anim")
    private val sdk = Build.VERSION.SDK_INT

    /** Returns a short summary for a toast. Never throws. */
    suspend fun reset(ctx: Context, pkg: String, scope: Scope): String {
        val start = System.currentTimeMillis()
        val msg = try {
            run(ctx, pkg, scope)
        } catch (t: Throwable) {
            "Settings reset • system restore failed: ${t.message ?: "error"}"
        }
        // Keep the loading visible long enough to read it.
        val left = 1_200 - (System.currentTimeMillis() - start)
        if (left > 0) delay(left)
        return msg
    }

    private suspend fun run(ctx: Context, pkg: String, scope: Scope): String {
        // 1) Saved settings
        when (scope) {
            Scope.ALL -> Prefs.resetGame(pkg)
            Scope.TEXTURE -> Prefs.putGame(pkg, Prefs.settingsFor(pkg) - TEXTURE_KEYS.toSet())
            Scope.LITE -> Prefs.putGame(pkg, Prefs.settingsFor(pkg) - LITE_KEYS.toSet())
        }

        // 2) System state
        val s = BoostSession.state.value
        val runningHere = (s is SessionState.Active && s.pkg == pkg) || (s is SessionState.Applying && s.pkg == pkg)
        if (scope == Scope.ALL && runningHere) {
            // Turning the session off reverts every tweak it applied (exact previous values).
            GameBoostService.stop(ctx)
            withTimeoutOrNull(15_000) { BoostSession.state.first { it !is SessionState.Active && it !is SessionState.Applying } }
        }
        val sh = ShellManager.shell() ?: return "Settings reset • no core, system not touched"
        when (scope) {
            Scope.ALL -> {
                FeatureEngine.recoverPending(sh) // leftovers from a crash
                if (!BoostSession.isRunning) {
                    if (sdk >= 33) sh.exec("cmd game reset $pkg")
                    if (sdk >= 31) sh.exec("cmd game mode standard $pkg")
                    sh.exec("service call SurfaceFlinger 1022 f 1.0")
                    resetDisplay(sh)
                }
                clearAngle(sh, pkg, keepRouting = false)
                resetCompile(sh, pkg)
            }
            Scope.TEXTURE -> clearAngle(sh, pkg, keepRouting = Prefs.settingsFor(pkg)["gpu_driver"] == "angle")
            Scope.LITE -> if (sdk >= 33 && !runningHere) sh.exec("cmd game reset $pkg")
        }
        return when (scope) {
            Scope.ALL -> "All features reset to default"
            Scope.TEXTURE -> "Light Texture reset to original"
            Scope.LITE -> "Lite Mode reset to original"
        }
    }

    /** Screen resolution / density back to the phone's own values, only when something overrode them. */
    private suspend fun resetDisplay(sh: Shell) {
        if (sh.exec("wm size").out.contains("Override", true)) sh.exec("wm size reset")
        if (sh.exec("wm density").out.contains("Override", true)) sh.exec("wm density reset")
    }

    /** Undo a manual AOT compile (Tools › Game compile): only when the last compile was done from the command line. */
    private suspend fun resetCompile(sh: Shell, pkg: String) {
        val out = sh.exec("pm art dump $pkg 2>/dev/null || dumpsys package $pkg", 45_000).out
        val block = out.indexOf("[$pkg]").let { i -> if (i < 0) out else out.substring(i).let { b -> b.substring(0, b.indexOf("\n[", 1).takeIf { it > 0 } ?: b.length) } }
        if (Regex("reason=cmdline").containsMatchIn(block)) sh.exec("cmd package compile --reset $pkg", 300_000)
    }

    /** Removes the Light Texture ANGLE overrides, and the ANGLE routing when it points at this game. */
    private suspend fun clearAngle(sh: Shell, pkg: String, keepRouting: Boolean) {
        val prop = sh.exec("getprop debug.angle.feature_overrides_enabled").out.trim()
        if (prop.contains("forceTextureLod") || prop.contains("forceNearest")) sh.exec("setprop debug.angle.feature_overrides_enabled ''")
        if (keepRouting || BoostSession.isRunning) return
        val pkgs = sh.exec("settings get global angle_gl_driver_selection_pkgs").out.trim()
        if (pkgs == pkg) {
            sh.exec("settings delete global angle_gl_driver_selection_pkgs")
            sh.exec("settings delete global angle_gl_driver_selection_values")
        }
    }
}
