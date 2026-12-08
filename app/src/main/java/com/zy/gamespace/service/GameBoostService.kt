package com.zy.gamespace.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.zy.gamespace.core.AppRepo
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.feature.FeatureEngine
import com.zy.gamespace.monitor.StatsMonitor
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Foreground service that owns a game session:
 * applies the selected features, shows the notification (with DISABLE ALL), runs the HUD,
 * watches the game process and restores everything automatically when the game is closed.
 */
class GameBoostService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lifecycle = Mutex()
    private var sessionJob: Job? = null
    private var hudJob: Job? = null
    private var hud: HudOverlay? = null
    private var currentPkg: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val pkg = intent.getStringExtra(EXTRA_PKG) ?: return START_NOT_STICKY
                goForeground(Notifs.preparing(this, AppRepo.label(this, pkg)))
                scope.launch { startSession(pkg) }
            }
            ACTION_STOP -> {
                goForeground(Notifs.preparing(this, "Restoring"))
                scope.launch { stopSession("Disabled", "All features turned off and settings restored.") }
            }
            ACTION_RESTORE -> {
                // From the notification (after the user confirmed): close the game, then revert everything.
                val pkg = currentPkg ?: (BoostSession.state.value as? SessionState.Active)?.pkg
                goForeground(Notifs.preparing(this, "Restoring"))
                scope.launch {
                    if (pkg != null) ShellManager.exec("am force-stop $pkg")
                    stopSession("Restored", "All features reset and the game was closed.")
                }
            }
            else -> {
                // Restarted by the system without a session: clean up and leave.
                goForeground(Notifs.preparing(this, "Restoring"))
                scope.launch { stopSession(null, null) }
            }
        }
        return START_NOT_STICKY
    }

    private fun goForeground(n: android.app.Notification) {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Notifs.ID_BOOST, n, type)
    }

    private suspend fun startSession(pkg: String) = lifecycle.withLock {
        if (currentPkg != null) teardown()
        val label = AppRepo.label(this, pkg)
        BoostSession.set(SessionState.Applying(pkg))
        val sh = ShellManager.shell()
        if (sh == null) {
            BoostSession.set(SessionState.Failed(pkg, "No core permission (Shizuku / Root / LibADB) is available."))
            finish(); return@withLock
        }
        // Leftovers from a previous crash are restored first.
        val leftovers = Prefs.pendingRevert
        if (leftovers.isNotEmpty()) FeatureEngine.revert(sh, leftovers)

        val sel = Prefs.settingsFor(pkg)
        val result = FeatureEngine.apply(this, sh, pkg, sel)
        currentPkg = pkg
        BoostSession.set(SessionState.Active(pkg, label, result.applied, System.currentTimeMillis()))
        notifyActive(label, result.applied, emptyList())

        sel["hud"]?.let { style -> showHud(style == "compact") }
        sessionJob = scope.launch { watch(pkg, label, result.applied) }
    }

    private fun notifyActive(label: String, applied: List<com.zy.gamespace.feature.AppliedFeature>, extra: List<String>) {
        try {
            getSystemService(NotificationManager::class.java).notify(Notifs.ID_BOOST, Notifs.active(this, label, applied, extra))
        } catch (_: SecurityException) {
        }
    }

    private suspend fun showHud(compact: Boolean) = withContext(Dispatchers.Main) {
        val h = HudOverlay(this@GameBoostService, compact)
        if (!h.show()) return@withContext
        hud = h
        hudJob = scope.launch {
            val mon = StatsMonitor(this@GameBoostService) { currentPkg }
            while (isActive) {
                val s = mon.sample()
                withContext(Dispatchers.Main) { hud?.update(s) }
                delay(1000)
            }
        }
    }

    /** Watches the game process; the session ends by itself when the game is closed. */
    private suspend fun watch(pkg: String, label: String, applied: List<com.zy.gamespace.feature.AppliedFeature>) {
        val started = System.currentTimeMillis()
        var seen = false
        var pidApplied = false
        var bgSince = 0L
        var tick = 0
        var unsaved = 0L
        var lastT = System.currentTimeMillis()
        while (scope.isActive) {
            delay(2000)
            tick++
            val now = System.currentTimeMillis()
            if (seen) unsaved += now - lastT
            lastT = now
            if (unsaved >= 30_000) {
                Prefs.addPlaytime(pkg, unsaved); unsaved = 0
            }
            val sh = ShellManager.shell() ?: continue
            val r = sh.exec("pidof $pkg", 5_000)
            val pid = r.out.trim().split(Regex("\\s+")).firstOrNull()?.toIntOrNull()
            when {
                r.ok && pid != null -> {
                    seen = true
                    if (!pidApplied) {
                        pidApplied = true
                        val extra = FeatureEngine.applyPidTweaks(sh, pid, Prefs.settingsFor(pkg))
                        if (extra.isNotEmpty()) notifyActive(label, applied, extra)
                    }
                }
                r.code == 1 || (r.ok && pid == null) -> {
                    if (seen || System.currentTimeMillis() - started > 30_000) {
                        if (unsaved > 0) Prefs.addPlaytime(pkg, unsaved)
                        stopSession("Game closed • $label", "Game Space turned every feature off and restored your settings.")
                        return
                    }
                }
                // negative codes: shell hiccup, try again next tick
            }
            if (seen && Prefs.autoStopBackground && tick % 2 == 0) {
                val top = sh.exec("dumpsys activity activities | grep -m 1 -E 'topResumedActivity|mResumedActivity'", 5_000).out
                if (top.isNotBlank() && !top.contains(pkg)) {
                    if (bgSince == 0L) bgSince = System.currentTimeMillis()
                    else if (System.currentTimeMillis() - bgSince > 30_000) {
                        stopSession("Game in background • $label", "Features disabled after 30s in the background.")
                        return
                    }
                } else bgSince = 0L
            }
        }
    }

    private suspend fun teardown() {
        hudJob?.cancel(); hudJob = null
        withContext(Dispatchers.Main) { hud?.hide(); hud = null }
        val undo = Prefs.pendingRevert
        if (undo.isNotEmpty()) {
            val sh = ShellManager.shell()
            if (sh != null) FeatureEngine.revert(sh, undo)
        }
        currentPkg = null
    }

    private suspend fun stopSession(title: String?, text: String?) {
        val self = sessionJob
        lifecycle.withLock {
            teardown()
            BoostSession.set(SessionState.Idle)
            if (title != null && text != null) Notifs.done(this, title, text)
            finish()
        }
        if (self != null && self != kotlinx.coroutines.currentCoroutineContext()[Job]) self.cancel()
    }

    private fun finish() {
        if (BoostSession.state.value !is SessionState.Failed) BoostSession.set(SessionState.Idle)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        hud?.hide()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.zy.gamespace.START"
        const val ACTION_STOP = "com.zy.gamespace.STOP"
        const val ACTION_RESTORE = "com.zy.gamespace.RESTORE"
        const val EXTRA_PKG = "pkg"

        fun start(ctx: Context, pkg: String) {
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, GameBoostService::class.java).setAction(ACTION_START).putExtra(EXTRA_PKG, pkg)
            )
        }

        fun restore(ctx: Context) {
            ctx.startService(Intent(ctx, GameBoostService::class.java).setAction(ACTION_RESTORE))
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, GameBoostService::class.java).setAction(ACTION_STOP))
        }
    }
}
