package com.zy.gamespace.shell

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.feature.FeatureEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import rikka.shizuku.Shizuku

data class CoreStatus(
    val shizukuInstalled: Boolean = false,
    val shizukuRunning: Boolean = false,
    val shizukuGranted: Boolean = false,
    val shizukuUid: Int = -1,
    val shizukuOld: Boolean = false,
    val rootGranted: Boolean = false,
    val rootBusy: Boolean = false,
    val rootDenied: Boolean = false,
    val adbBundled: Boolean = false,
    val adbSerial: String? = null,
    val adbBusy: Boolean = false,
    val adbMessage: String? = null,
    val active: Backend? = null,
    val checking: Boolean = false,
    val activeIsRoot: Boolean = false,
) {
    val shizukuReady get() = shizukuRunning && shizukuGranted
    val adbConnected get() = adbSerial != null
    /** The gate: at least one core permission must be granted before Game Space can run. */
    val anyGranted get() = shizukuReady || rootGranted || adbConnected
    val hasRoot get() = rootGranted || (shizukuReady && shizukuUid == 0)
}

object ShellManager {
    private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
    private const val REQ_SHIZUKU = 7101

    private lateinit var app: Context
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _status = MutableStateFlow(CoreStatus())
    val status: StateFlow<CoreStatus> = _status

    private val lock = Mutex()
    private var shell: Shell? = null

    fun init(ctx: Context) {
        app = ctx.applicationContext
        _status.update { it.copy(adbBundled = AdbManager.binary(app) != null) }
        try {
            Shizuku.addBinderReceivedListenerSticky { refreshShizuku(); if (_status.value.shizukuReady) onCoreChanged() }
            Shizuku.addBinderDeadListener { refreshShizuku(); dropShell(Backend.SHIZUKU) }
            Shizuku.addRequestPermissionResultListener { _, _ -> refreshShizuku(); onCoreChanged() }
        } catch (_: Throwable) {
        }
        refreshShizuku()
        scope.launch {
            if (Prefs.rootAllowed) {
                val ok = RootShell.test()
                _status.update { it.copy(rootGranted = ok) }
            }
            if (Prefs.adbPaired && _status.value.adbBundled) connectAdb(silent = true)
            onCoreChanged()
        }
    }

    fun refreshShizuku() {
        if (!::app.isInitialized) return
        val installed = try {
            app.packageManager.getPackageInfo(SHIZUKU_PKG, 0); true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
        val running = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
        val old = running && try {
            Shizuku.isPreV11()
        } catch (_: Throwable) {
            false
        }
        val granted = running && !old && try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
        val uid = if (running) try {
            Shizuku.getUid()
        } catch (_: Throwable) {
            -1
        } else -1
        _status.update {
            it.copy(shizukuInstalled = installed || running, shizukuRunning = running, shizukuGranted = granted, shizukuUid = uid, shizukuOld = old)
        }
    }

    private val rechecking = AtomicBoolean(false)

    /**
     * Re-validates every core when a screen comes back to the foreground: re-reads Shizuku, re-tests root,
     * reconnects LibADB if its connection dropped, and makes sure the active shell really answers.
     * Without this a shell that died while the app was in the background looked "granted" but did nothing.
     */
    fun recheck() {
        if (!::app.isInitialized) return
        refreshShizuku()
        if (!rechecking.compareAndSet(false, true)) return
        scope.launch {
            try {
                _status.update { it.copy(checking = true) }
                if (Prefs.rootAllowed && !_status.value.rootGranted && !_status.value.rootBusy) {
                    val ok = RootShell.test()
                    _status.update { it.copy(rootGranted = ok) }
                }
                if (!probe()) {
                    // The shell is dead or its core went away: drop it and try every core again.
                    lock.withLock { shell?.close(); shell = null }
                    val st = _status.value
                    if (st.adbConnected) _status.update { it.copy(adbSerial = null) }
                    if (st.adbBundled && Prefs.adbPaired && !st.adbBusy) {
                        val serial = AdbManager.autoConnect(app, Prefs.adbLastPort)
                        serial?.substringAfterLast(':')?.toIntOrNull()?.let { Prefs.adbLastPort = it }
                        _status.update { it.copy(adbSerial = serial) }
                    }
                    if (Prefs.rootAllowed && st.rootGranted) {
                        _status.update { it.copy(rootGranted = RootShell.test()) }
                    }
                    probe()
                }
                shell()?.let { FeatureEngine.recoverPending(it) }
            } catch (_: Throwable) {
            } finally {
                _status.update { it.copy(checking = false) }
                rechecking.set(false)
            }
        }
    }

    /** True when a shell for a granted core opens and answers a trivial command. */
    private suspend fun probe(): Boolean {
        if (!_status.value.anyGranted) return false
        val sh = shell() ?: return false
        return sh.exec("echo ok", 6_000).out.contains("ok")
    }

    /** Opens Shizuku / Play Store when needed, otherwise shows the Shizuku permission dialog. */
    fun requestShizuku(ctx: Context) {
        refreshShizuku()
        val s = _status.value
        when {
            !s.shizukuInstalled -> openUrl(ctx, "https://play.google.com/store/apps/details?id=$SHIZUKU_PKG")
            !s.shizukuRunning -> {
                val i = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)
                if (i != null) ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            !s.shizukuGranted -> try {
                Shizuku.requestPermission(REQ_SHIZUKU)
            } catch (_: Throwable) {
            }
        }
    }

    fun requestRoot() {
        scope.launch {
            _status.update { it.copy(rootBusy = true, rootDenied = false) }
            val ok = RootShell.test()
            Prefs.rootAllowed = ok
            _status.update { it.copy(rootBusy = false, rootGranted = ok, rootDenied = !ok) }
            if (!ok) dropShell(Backend.ROOT)
            onCoreChanged()
        }
    }

    fun connectAdb(silent: Boolean = false) {
        scope.launch {
            _status.update { it.copy(adbBusy = true, adbMessage = if (silent) null else "Connecting…") }
            val serial = AdbManager.autoConnect(app, Prefs.adbLastPort)
            if (serial != null) {
                Prefs.adbPaired = true
                serial.substringAfterLast(':').toIntOrNull()?.let { Prefs.adbLastPort = it }
            }
            _status.update {
                it.copy(
                    adbBusy = false, adbSerial = serial,
                    adbMessage = when {
                        serial != null -> "Connected $serial"
                        silent -> null
                        else -> "Not connected. Enable Wireless debugging and pair first."
                    }
                )
            }
            onCoreChanged()
        }
    }

    fun setAdbMessage(msg: String?, busy: Boolean = false) = _status.update { it.copy(adbMessage = msg, adbBusy = busy) }

    fun disconnectAdb() {
        scope.launch {
            _status.value.adbSerial?.let { AdbManager.run(app, 10, "disconnect", it) }
            dropShell(Backend.ADB)
            _status.update { it.copy(adbSerial = null, adbMessage = "Disconnected") }
            onCoreChanged()
        }
    }

    private fun granted(b: Backend): Boolean {
        val s = _status.value
        return when (b) {
            Backend.ROOT -> s.rootGranted
            Backend.SHIZUKU -> s.shizukuReady
            Backend.ADB -> s.adbConnected && s.adbBundled
        }
    }

    private fun order(): List<Backend> {
        val all = listOf(Backend.ROOT, Backend.SHIZUKU, Backend.ADB)
        val pref = when (Prefs.backend) {
            "root" -> Backend.ROOT
            "shizuku" -> Backend.SHIZUKU
            "adb" -> Backend.ADB
            else -> null
        }
        return (listOfNotNull(pref) + all).distinct().filter { granted(it) }
    }

    /** Returns a live shell for the best granted backend (preferred one first), reopening it if it died. */
    suspend fun shell(): Shell? = lock.withLock {
        val wanted = order()
        val cur = shell
        if (cur != null && cur.alive && wanted.firstOrNull() == cur.backend) return cur
        cur?.close(); shell = null
        for (b in wanted) {
            val s = when (b) {
                Backend.ROOT -> RootShell.open()
                Backend.SHIZUKU -> ShizukuShell.open()
                Backend.ADB -> _status.value.adbSerial?.let { AdbManager.openShell(app, it) }
            }
            if (s != null) {
                shell = s
                _status.update { it.copy(active = b, activeIsRoot = s.isRoot) }
                return s
            }
        }
        _status.update { it.copy(active = null, activeIsRoot = false) }
        null
    }

    suspend fun exec(cmd: String, timeoutMs: Long = 15_000): ShellResult =
        shell()?.exec(cmd, timeoutMs) ?: ShellResult(-1, "No core permission available (Shizuku, Root or LibADB)")

    private fun dropShell(b: Backend) {
        scope.launch {
            lock.withLock {
                if (shell?.backend == b) {
                    shell?.close(); shell = null
                    _status.update { it.copy(active = null) }
                }
            }
        }
    }

    /** Called whenever a backend becomes available: picks the shell and restores leftovers from a crash. */
    fun onCoreChanged() {
        scope.launch {
            val sh = shell() ?: return@launch
            FeatureEngine.recoverPending(sh)
        }
    }

    private fun openUrl(ctx: Context, url: String) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Throwable) {
        }
    }
}
