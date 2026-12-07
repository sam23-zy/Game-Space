package com.zy.gamespace.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.zy.gamespace.R
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.shell.AdbManager
import com.zy.gamespace.shell.ShellManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Wireless debugging pairing without leaving the Settings screen:
 * discovers the pairing port via mDNS and lets the user type the 6-digit code into the notification.
 */
class AdbPairService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var discoverJob: Job? = null
    private var pairPort = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CODE -> {
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString()?.filter { it.isDigit() }
                if (!code.isNullOrEmpty()) scope.launch { pair(code) }
            }
            ACTION_STOP -> stop()
            else -> {
                fg(build("Searching for pairing service…", "Open Developer options › Wireless debugging › Pair device with pairing code", searching = true))
                startDiscovery()
            }
        }
        return START_NOT_STICKY
    }

    private fun fg(n: android.app.Notification) {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, Notifs.ID_PAIR, n, type)
    }

    private fun update(n: android.app.Notification) {
        try {
            getSystemService(NotificationManager::class.java).notify(Notifs.ID_PAIR, n)
        } catch (_: SecurityException) {
        }
    }

    private fun startDiscovery() {
        discoverJob?.cancel()
        discoverJob = scope.launch {
            val deadline = System.currentTimeMillis() + 5 * 60_000
            while (System.currentTimeMillis() < deadline) {
                val p = AdbManager.discoverPort(this@AdbPairService, AdbManager.TYPE_PAIRING, 15_000)
                if (p != null) {
                    pairPort = p
                    ShellManager.setAdbMessage("Pairing service found on port $p — enter the code in the notification")
                    update(build("Pairing service found (port $p)", "Tap ENTER CODE and type the 6-digit pairing code", input = true))
                    return@launch
                }
            }
            update(build("Pairing service not found", "Wireless debugging must be on and the pairing dialog open.", done = true))
            delay(4000); stop()
        }
    }

    private suspend fun pair(code: String) {
        if (pairPort == 0) return
        update(build("Pairing…", "Port $pairPort", searching = true))
        val r = AdbManager.pair(this, pairPort, code)
        if (!r.ok) {
            update(build("Pairing failed", r.out.lines().lastOrNull()?.take(120) ?: "Wrong code?", input = true))
            return
        }
        Prefs.adbPaired = true
        update(build("Paired ✔ Connecting…", "Looking for the Wireless debugging port", searching = true))
        val serial = AdbManager.autoConnect(this, Prefs.adbLastPort)
        if (serial != null) {
            update(build("LibADB connected ✔", serial, done = true))
            ShellManager.connectAdb(silent = true)
        } else {
            update(build("Paired, but not connected", "Return to Game Space and tap Connect.", done = true))
            ShellManager.setAdbMessage("Paired. Tap Connect.")
        }
        delay(3500)
        stop()
    }

    private fun build(title: String, text: String, searching: Boolean = false, input: Boolean = false, done: Boolean = false): android.app.Notification {
        val b = NotificationCompat.Builder(this, Notifs.CH_PAIR)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(Notifs.RED)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOnlyAlertOnce(!input)
            .setOngoing(!done)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        if (searching) b.setProgress(0, 0, true)
        if (input) {
            val ri = RemoteInput.Builder(KEY_CODE).setLabel("Pairing code").build()
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getService(this, 2, Intent(this, AdbPairService::class.java).setAction(ACTION_CODE), flags)
            b.addAction(NotificationCompat.Action.Builder(0, "ENTER CODE", pi).addRemoteInput(ri).build())
        }
        if (!done) {
            val stopPi = PendingIntent.getService(
                this, 3, Intent(this, AdbPairService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            b.addAction(0, "CANCEL", stopPi)
        }
        return b.build()
    }

    private fun stop() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_CODE = "com.zy.gamespace.PAIR_CODE"
        private const val ACTION_STOP = "com.zy.gamespace.PAIR_STOP"
        private const val KEY_CODE = "code"

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, AdbPairService::class.java))
        }
    }
}
