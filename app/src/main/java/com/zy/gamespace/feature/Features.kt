package com.zy.gamespace.feature

data class Opt(val value: String, val label: String)

enum class Cat(val title: String) {
    GRAPHICS("Graphics"),
    PERFORMANCE("Performance"),
    NETWORK("Network"),
    FOCUS("Focus"),
    ROOT("Root Boost"),
    MONITOR("Monitor"),
    TEXTURE("Light Texture"),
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
    /** Texture levels, used by the Light Texture page. "0" = original. */
    val TEXTURE_LEVELS = listOf(
        Opt("0", "Original"), Opt("1", "Light"), Opt("2", "Retro"), Opt("3", "Blocky"), Opt("4", "Extreme"),
    )

    val all: List<Feature> = listOf(
        // ---------------- GRAPHICS ----------------
        Feature(
            "refresh", "Refresh rate", "Locks the display refresh rate while you play.", Cat.GRAPHICS,
            options = listOf(Opt("60", "60"), Opt("90", "90"), Opt("120", "120"), Opt("144", "144"), Opt("165", "165")),
            defaultOpt = "120",
        ),
        Feature(
            "saturation", "Color saturation", "SurfaceFlinger color saturation boost (1.0 = normal).", Cat.GRAPHICS,
            defaultOpt = "1.2",
        ),
        Feature(
            "color_mode", "Color mode", "Display color profile, if your screen supports it.", Cat.GRAPHICS,
            options = listOf(Opt("0", "Natural"), Opt("1", "Vivid"), Opt("2", "High contrast")), defaultOpt = "1",
        ),
        Feature(
            "lw_texture", "Game resolution", "Renders the game below native resolution for higher FPS and less heat (Android 13+ downscale, global resolution on older Android).",
            Cat.GRAPHICS, defaultOpt = "0.7",
        ),
        Feature(
            "fps_target", "FPS limit", "Game intervention FPS cap (Android 13+).", Cat.GRAPHICS, minSdk = 33,
            options = listOf(Opt("30", "30"), Opt("60", "60"), Opt("90", "90"), Opt("120", "120")), defaultOpt = "60",
        ),
        Feature("msaa", "Anti-aliasing 4x MSAA", "Sharper edges in OpenGL ES games. Applies after the game restarts.", Cat.GRAPHICS, conflicts = setOf("light_texture")),
        Feature(
            "gpu_driver", "Graphics driver", "Updatable game driver, or ANGLE (OpenGL on Vulkan).", Cat.GRAPHICS, minSdk = 29,
            options = listOf(Opt("game", "Game Driver"), Opt("angle", "ANGLE Vulkan")), defaultOpt = "game",
        ),
        Feature("skiavk", "HWUI Vulkan", "Vulkan pipeline for app UI rendering.", Cat.GRAPHICS, minSdk = 28, experimental = true),
        Feature("landscape", "Lock landscape", "Disables auto-rotate and locks the screen to landscape.", Cat.GRAPHICS),
        Feature(
            "brightness", "Brightness lock", "Disables adaptive brightness and locks the level.", Cat.GRAPHICS,
            options = listOf(Opt("128", "50%"), Opt("192", "75%"), Opt("255", "100%")), defaultOpt = "192",
        ),

        // ---------------- PERFORMANCE ----------------
        Feature(
            "game_mode", "Game Mode", "Android Game Mode for this game (cmd game mode).", Cat.PERFORMANCE, minSdk = 31,
            options = listOf(Opt("standard", "Standard"), Opt("performance", "Performance"), Opt("battery", "Saver")), defaultOpt = "performance",
        ),
        Feature("perf_mode", "Fixed performance mode", "Locks CPU/GPU clocks for stability.", Cat.PERFORMANCE, minSdk = 31),
        Feature(
            "anim", "System animation", "Window, transition and animator speed.", Cat.PERFORMANCE,
            options = listOf(Opt("1", "Normal"), Opt("0.5", "Fast"), Opt("0", "Off")), defaultOpt = "0.5",
        ),
        Feature("thermal", "Thermal limit unlock", "Overrides thermal status so throttling starts later.", Cat.PERFORMANCE, minSdk = 29, experimental = true),
        Feature("kill_bg", "Clear RAM on launch", "Kills cached background processes before the game starts.", Cat.PERFORMANCE),
        Feature("protect", "Protect game process", "Keeps the game out of Doze, standby buckets and app-idle.", Cat.PERFORMANCE),
        Feature("doze_off", "Disable Doze", "Turns device idle (Doze) off while playing.", Cat.PERFORMANCE),
        Feature("saver_off", "Force battery saver off", "Full clocks even if battery saver was on.", Cat.PERFORMANCE, conflicts = setOf("battery_saver")),
        Feature("battery_saver", "Battery saver while playing", "Lower brightness, limit refresh rate, pause background sync.", Cat.PERFORMANCE, conflicts = setOf("saver_off", "perf_mode")),

        // ---------------- NETWORK ----------------
        Feature("low_latency", "Wi-Fi low latency", "Forces Wi-Fi low-latency + high-performance mode.", Cat.NETWORK, minSdk = 29),
        Feature("scan_off", "Stop background scans", "Stops always-on Wi-Fi/Bluetooth scanning that causes ping spikes.", Cat.NETWORK),
        Feature(
            "dns", "Fast Private DNS", "Switches Private DNS to a fast resolver.", Cat.NETWORK, minSdk = 28,
            options = listOf(Opt("one.one.one.one", "Cloudflare"), Opt("dns.google", "Google"), Opt("dns.adguard-dns.com", "AdGuard")),
        ),
        Feature("data_saver_off", "Disable data saver", "Lifts background data restriction during the session.", Cat.NETWORK),

        // ---------------- FOCUS ----------------
        Feature("dnd", "Do Not Disturb", "Priority-only DND while you play.", Cat.FOCUS, minSdk = 29),
        Feature("headsup_off", "Block heads-up", "No floating notification pop-ups over the game.", Cat.FOCUS),
        Feature("screen_on", "Screen always on", "Screen timeout set to 30 minutes.", Cat.FOCUS),
        Feature("touch", "Touch boost", "Shorter long-press / multi-press timeouts (+ vendor touch game mode with root).", Cat.FOCUS),
        Feature("haptic_off", "Disable haptics", "Turns off system haptic feedback.", Cat.FOCUS),

        // ---------------- ROOT ----------------
        Feature("cpu_gov", "CPU performance governor", "All CPU clusters on the 'performance' governor.", Cat.ROOT, root = true),
        Feature("gpu_boost", "GPU max clock", "GPU devfreq governor to performance, Adreno clocks/bus forced on.", Cat.ROOT, root = true),
        Feature("top_app", "Top-app boost", "Raises schedtune/uclamp boost for the foreground app.", Cat.ROOT, root = true),
        Feature("affinity", "Big-core affinity", "Pins the game's threads to the big/prime CPU cores.", Cat.ROOT, root = true),
        Feature("priority", "High process priority", "renice -10 and real-time I/O class for the game.", Cat.ROOT, root = true),
        Feature("drop_caches", "Deep RAM clean", "sync + drop page caches + compact memory before launch.", Cat.ROOT, root = true),
        Feature("io_boost", "I/O boost", "Larger read-ahead and no I/O stats on storage queues.", Cat.ROOT, root = true),

        // ---------------- MONITOR ----------------
        Feature(
            "hud", "Floating monitor", "In-game overlay with FPS, CPU, GPU, temperature, battery and ping.", Cat.MONITOR,
            options = listOf(Opt("compact", "Compact"), Opt("full", "Full")), defaultOpt = "full",
        ),

        // ---------------- LIGHT TEXTURE (own page) ----------------
        Feature(
            "light_texture", "Light Texture", "Lower texture detail through ANGLE (texture LOD offset). OpenGL ES games only.",
            Cat.TEXTURE, minSdk = 29, options = TEXTURE_LEVELS.drop(1), defaultOpt = "1", conflicts = setOf("msaa"),
        ),
        Feature("lt_sharp", "Sharp pixels", "Blocky texture edges (nearest filtering).", Cat.TEXTURE, minSdk = 29),
        Feature("lt_steps", "Hard distance steps", "Near-to-far detail changes become stepped (nearest mip).", Cat.TEXTURE, minSdk = 29),
    )

    private val byId = all.associateBy { it.id }
    operator fun get(id: String): Feature? = byId[id]
}
