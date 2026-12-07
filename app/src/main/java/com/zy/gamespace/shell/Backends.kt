package com.zy.gamespace.shell

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.coroutines.resume

/** Root through `su` (Magisk / KernelSU / APatch / SuperSU). */
object RootShell {
    suspend fun test(): Boolean = withContext(Dispatchers.IO) {
        try {
            val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val done = p.waitFor(30, TimeUnit.SECONDS)
            if (!done) {
                p.destroy(); return@withContext false
            }
            p.inputStream.bufferedReader().readText().contains("uid=0")
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun open(): Shell? = withContext(Dispatchers.IO) {
        try {
            val sh = PersistentShell(ProcessBuilder("su").start(), Backend.ROOT, true)
            if (sh.exec("id -u", 20_000).out.trim() == "0") sh else {
                sh.close(); null
            }
        } catch (_: Throwable) {
            null
        }
    }
}

/** Shizuku: a remote `sh` running as shell (uid 2000) or root (uid 0). */
object ShizukuShell {
    private val newProcess by lazy {
        Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        ).apply { isAccessible = true }
    }

    suspend fun open(): Shell? = withContext(Dispatchers.IO) {
        try {
            val p = newProcess.invoke(null, arrayOf("sh"), null, null) as Process
            val sh = PersistentShell(p, Backend.SHIZUKU, Shizuku.getUid() == 0)
            if (sh.exec("echo ok", 10_000).out.trim() == "ok") sh else {
                sh.close(); null
            }
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * LibADB: the Android `adb` client shipped as `lib/<abi>/libadb.so`
 * (extracted to nativeLibraryDir, the only place an app may execute binaries from on Android 10+).
 * Talks to the device's own adbd through Wireless debugging (Android 11+) or `adb tcpip 5555`.
 */
object AdbManager {
    const val HOST = "127.0.0.1"
    const val TYPE_CONNECT = "_adb-tls-connect._tcp"
    const val TYPE_PAIRING = "_adb-tls-pairing._tcp"

    fun binary(ctx: Context): File? =
        File(ctx.applicationInfo.nativeLibraryDir, "libadb.so").takeIf { it.exists() }

    private fun builder(ctx: Context, args: List<String>): ProcessBuilder {
        val bin = binary(ctx) ?: error("libadb.so is not bundled in this build")
        return ProcessBuilder(listOf(bin.absolutePath) + args)
            .directory(ctx.filesDir)
            .redirectErrorStream(true)
            .apply {
                environment()["HOME"] = ctx.filesDir.absolutePath
                environment()["TMPDIR"] = ctx.cacheDir.absolutePath
                environment()["ADB_MDNS_OPENSCREEN"] = "0"
            }
    }

    /** Runs one adb command. Never waits for EOF: `start-server` forks a daemon that may keep the pipe. */
    suspend fun run(ctx: Context, timeoutSec: Long, vararg args: String): ShellResult =
        withContext(Dispatchers.IO) {
            try {
                val p = builder(ctx, args.toList()).start()
                p.outputStream.close()
                val buf = StringBuffer()
                val reader = thread(isDaemon = true) {
                    try {
                        val r = p.inputStream.bufferedReader()
                        while (true) {
                            val l = r.readLine() ?: break
                            buf.append(l).append('\n')
                        }
                    } catch (_: Throwable) {
                    }
                }
                val done = p.waitFor(timeoutSec, TimeUnit.SECONDS)
                reader.join(700)
                if (!done) {
                    p.destroy(); ShellResult(-2, buf.toString().trim() + "\ntimeout")
                } else ShellResult(p.exitValue(), buf.toString().trim())
            } catch (t: Throwable) {
                ShellResult(-1, t.message ?: t.toString())
            }
        }

    suspend fun startServer(ctx: Context) = run(ctx, 20, "start-server")

    suspend fun pair(ctx: Context, port: Int, code: String): ShellResult {
        startServer(ctx)
        val r = run(ctx, 40, "pair", "$HOST:$port", code.trim())
        val ok = r.out.contains("Successfully paired", true)
        return ShellResult(if (ok) 0 else 1, r.out)
    }

    suspend fun connect(ctx: Context, port: Int): String? {
        startServer(ctx)
        val serial = "$HOST:$port"
        val r = run(ctx, 20, "connect", serial)
        val o = r.out.lowercase()
        if (o.contains("connected to") && !o.contains("failed") && !o.contains("cannot")) {
            // wait for the device to be online
            repeat(10) {
                val st = run(ctx, 8, "-s", serial, "get-state").out.trim()
                if (st == "device") return serial
                kotlinx.coroutines.delay(400)
            }
        }
        return null
    }

    suspend fun connectedSerial(ctx: Context): String? {
        val r = run(ctx, 10, "devices")
        return r.out.lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.size >= 2 && it[1] == "device" && (it[0].startsWith(HOST) || it[0].startsWith("localhost")) }
            ?.get(0)
    }

    /** Finds an already connected localhost device, or discovers the Wireless debugging port via mDNS. */
    suspend fun autoConnect(ctx: Context, lastPort: Int): String? {
        if (binary(ctx) == null) return null
        startServer(ctx)
        connectedSerial(ctx)?.let { return it }
        discoverPort(ctx, TYPE_CONNECT, 6_000)?.let { p -> connect(ctx, p)?.let { return it } }
        if (lastPort > 0) connect(ctx, lastPort)?.let { return it }
        return connect(ctx, 5555) // legacy `adb tcpip 5555`
    }

    suspend fun openShell(ctx: Context, serial: String): Shell? = withContext(Dispatchers.IO) {
        try {
            val sh = PersistentShell(builder(ctx, listOf("-s", serial, "shell")).start(), Backend.ADB, false)
            if (sh.exec("echo ok", 15_000).out.trim().endsWith("ok")) sh else {
                sh.close(); null
            }
        } catch (_: Throwable) {
            null
        }
    }

    // ---------------- mDNS (NsdManager) ----------------

    private fun localAddresses(): Set<InetAddress> = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .toSet()
    } catch (_: Throwable) {
        emptySet()
    }

    @Suppress("DEPRECATION")
    suspend fun discoverPort(ctx: Context, type: String, timeoutMs: Long): Int? = withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { cont ->
            val nsd = ctx.getSystemService(NsdManager::class.java)
            val done = AtomicBoolean(false)
            val locals = localAddresses()
            lateinit var listener: NsdManager.DiscoveryListener
            fun finish(port: Int?) {
                if (done.compareAndSet(false, true)) {
                    try {
                        nsd.stopServiceDiscovery(listener)
                    } catch (_: Throwable) {
                    }
                    if (cont.isActive) cont.resume(port)
                }
            }
            listener = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
                    if (done.compareAndSet(false, true) && cont.isActive) cont.resume(null)
                }

                override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                override fun onDiscoveryStarted(serviceType: String?) {}
                override fun onDiscoveryStopped(serviceType: String?) {}
                override fun onServiceLost(serviceInfo: NsdServiceInfo?) {}
                override fun onServiceFound(info: NsdServiceInfo) {
                    try {
                        nsd.resolveService(info, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                            override fun onServiceResolved(si: NsdServiceInfo) {
                                val h = si.host
                                val mine = h == null || h.isLoopbackAddress || locals.isEmpty() ||
                                    locals.any { it.hostAddress == h.hostAddress } ||
                                    (h !is Inet4Address && locals.none { it is Inet4Address })
                                if (mine && si.port > 0) finish(si.port)
                            }
                        })
                    } catch (_: Throwable) {
                    }
                }
            }
            try {
                nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
            } catch (_: Throwable) {
                finish(null)
            }
            cont.invokeOnCancellation {
                if (done.compareAndSet(false, true)) {
                    try {
                        nsd.stopServiceDiscovery(listener)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }
}
