package com.zy.gamespace.feature

data class Opt(val value: String, val label: String)

enum class Cat(val title: String) {
    PERFORMANCE("Performance"),
    GRAPHICS("Graphics"),
    NETWORK("Network"),
    FOCUS("Focus"),
    ROOT("Root Boost"),
    MONITOR("Monitor"),
}

data class Feature(
    val id: String,
    val title: String,
    val desc: String,
    val cat: Cat,
    val root: Boolean = false,
    val minSdk: Int = 24,
    val options: List<Opt> = emptyList(),
    val defaultOpt: String? = null,
    val conflicts: Set<String> = emptySet(),
    val experimental: Boolean = false,
) {
    val defaultValue: String get() = defaultOpt ?: options.firstOrNull()?.value ?: "1"
    fun label(value: String?): String = options.firstOrNull { it.value == value }?.label ?: ""
}

object Features {
    val all: List<Feature> = listOf(
        // ---------------- PERFORMANCE ----------------
        Feature("game_mode", "Game Mode: Performance", "Android Game Mode set to PERFORMANCE for the game (cmd game mode).", Cat.PERFORMANCE, minSdk = 31),
        Feature("perf_mode", "Sustained Performance", "Fixed performance mode: holds CPU/GPU clocks steady (cmd power).", Cat.PERFORMANCE, minSdk = 31),
        Feature("thermal", "Thermal Limit Unlock", "Overrides thermal status to NONE so the system throttles later.", Cat.PERFORMANCE, minSdk = 29, experimental = true),
        Feature("kill_bg", "Kill Background Apps", "Frees RAM before launch by killing cached background processes.", Cat.PERFORMANCE),
        Feature("protect", "Protect Game Process", "Whitelists the game from Doze, standby buckets and app-idle.", Cat.PERFORMANCE),
        Feature("doze_off", "Disable Doze", "Turns device idle (Doze) off while playing.", Cat.PERFORMANCE),
        Feature("saver_off", "Disable Battery Saver", "Forces battery saver off for full clocks.", Cat.PERFORMANCE),

        // ---------------- GRAPHICS ----------------
        Feature(
            "lw_texture", "Lightweight Texture", "Renders the game at a lower resolution for smoother FPS and less heat (game downscale; global resolution on Android < 13).",
            Cat.GRAPHICS,
            options = listOf(Opt("0.85", "Light"), Opt("0.7", "Balanced"), Opt("0.5", "Ultra Light")),
            defaultOpt = "0.7", conflicts = setOf("msaa"),
        ),
        Feature(
            "fps_target", "FPS Target", "Game intervention FPS target (Android 13+).", Cat.GRAPHICS, minSdk = 33,
            options = listOf(Opt("30", "30"), Opt("60", "60"), Opt("90", "90"), Opt("120", "120"), Opt("144", "144")),
            defaultOpt = "60",
        ),
        Feature(
            "refresh", "Max Refresh Rate", "Locks the display to a high refresh rate.", Cat.GRAPHICS,
            options = listOf(Opt("60", "60Hz"), Opt("90", "90Hz"), Opt("120", "120Hz"), Opt("144", "144Hz"), Opt("165", "165Hz")),
            defaultOpt = "120",
        ),
        Feature("msaa", "HD Graphics (4x MSAA)", "Forces 4x MSAA in OpenGL ES games: sharper edges, more GPU load.", Cat.GRAPHICS, conflicts = setOf("lw_texture")),
        Feature("angle", "ANGLE Renderer", "Runs the game's OpenGL through ANGLE (Vulkan backend).", Cat.GRAPHICS, minSdk = 29, experimental = true),
        Feature("game_driver", "Updatable GPU Driver", "Opts the game into the updatable (game) GPU driver if your device has one.", Cat.GRAPHICS, minSdk = 30),
        Feature("skiavk", "HWUI Vulkan", "Uses the Vulkan pipeline for app UI rendering (debug.hwui.renderer).", Cat.GRAPHICS, minSdk = 28, experimental = true),
        Feature("no_anim", "Disable Animations", "Window, transition and animator scales set to 0.", Cat.GRAPHICS),
        Feature("landscape", "Lock Landscape", "Disables auto-rotate and locks the screen to landscape.", Cat.GRAPHICS),
        Feature(
            "brightness", "Brightness Lock", "Disables adaptive brightness and locks the level.", Cat.GRAPHICS,
            options = listOf(Opt("128", "50%"), Opt("192", "75%"), Opt("255", "100%")), defaultOpt = "192",
        ),

        // ---------------- NETWORK ----------------
        Feature("low_latency", "Wi-Fi Low Latency", "Forces Wi-Fi low-latency + high-performance mode.", Cat.NETWORK, minSdk = 29),
        Feature("scan_off", "Stop Background Scans", "Stops always-on Wi-Fi/Bluetooth scanning that causes ping spikes.", Cat.NETWORK),
        Feature(
            "dns", "Fast Private DNS", "Switches Private DNS to a fast resolver.", Cat.NETWORK, minSdk = 28,
            options = listOf(Opt("one.one.one.one", "Cloudflare"), Opt("dns.google", "Google"), Opt("dns.adguard-dns.com", "AdGuard")),
        ),
        Feature("data_saver_off", "Disable Data Saver", "Lifts background data restriction during the session.", Cat.NETWORK),

        // ---------------- FOCUS ----------------
        Feature("dnd", "Do Not Disturb", "Priority-only DND while you play.", Cat.FOCUS, minSdk = 29),
        Feature("headsup_off", "Block Heads-up", "No floating notification pop-ups over the game.", Cat.FOCUS),
        Feature("screen_on", "Screen Always On", "Screen timeout set to 30 minutes.", Cat.FOCUS),
        Feature("touch", "Touch Boost", "Shorter long-press / multi-press timeouts (+ vendor touch game mode with root).", Cat.FOCUS),
        Feature("haptic_off", "Disable Haptics", "Turns off system haptic feedback.", Cat.FOCUS),

        // ---------------- ROOT ----------------
        Feature("cpu_gov", "CPU Performance Governor", "All CPU clusters switched to the 'performance' governor.", Cat.ROOT, root = true),
        Feature("gpu_boost", "GPU Max Clock", "GPU devfreq governor to performance, Adreno clocks/bus forced on.", Cat.ROOT, root = true),
        Feature("top_app", "Top-App Boost", "Raises schedtune/uclamp boost for the foreground app.", Cat.ROOT, root = true),
        Feature("affinity", "Big-Core Affinity", "Pins the game's threads to the big/prime CPU cores.", Cat.ROOT, root = true),
        Feature("priority", "High Process Priority", "renice -10 and real-time I/O class for the game.", Cat.ROOT, root = true),
        Feature("drop_caches", "Deep RAM Clean", "sync + drop page caches + compact memory before launch.", Cat.ROOT, root = true),
        Feature("io_boost", "I/O Boost", "Larger read-ahead and no I/O stats on storage queues.", Cat.ROOT, root = true),

        // ---------------- MONITOR ----------------
        Feature(
            "hud", "Floating Monitor", "In-game overlay with FPS, CPU, GPU, temperature, battery and ping.", Cat.MONITOR,
            options = listOf(Opt("compact", "Compact"), Opt("full", "Full")), defaultOpt = "full",
        ),
    )

    private val byId = all.associateBy { it.id }
    operator fun get(id: String): Feature? = byId[id]
}
