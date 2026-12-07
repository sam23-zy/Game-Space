package com.zy.gamespace.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

object Prefs {
    private lateinit var sp: SharedPreferences

    /** Feature values used for a game that has no settings of its own yet. */
    val DEFAULTS: Map<String, String> = mapOf(
        "game_mode" to "performance",
        "kill_bg" to "1",
        "headsup_off" to "1",
        "protect" to "1",
        "hud" to "full",
    )

    private val _games = MutableStateFlow<List<String>>(emptyList())
    val games: StateFlow<List<String>> = _games

    /** package -> (featureId -> value). Missing feature = off. */
    private val _gameSettings = MutableStateFlow<Map<String, Map<String, String>>>(emptyMap())
    val gameSettings: StateFlow<Map<String, Map<String, String>>> = _gameSettings

    private val _playtime = MutableStateFlow<Map<String, Long>>(emptyMap())
    val playtime: StateFlow<Map<String, Long>> = _playtime

    private val _lastGame = MutableStateFlow<String?>(null)
    val lastGameFlow: StateFlow<String?> = _lastGame

    private val _effects = MutableStateFlow(true)
    val effects: StateFlow<Boolean> = _effects

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("game_space", Context.MODE_PRIVATE)
        _games.value = readArray("games")
        _gameSettings.value = readNested("game_settings")
        _playtime.value = readObject("playtime").mapValues { it.value.toLongOrNull() ?: 0L }
        _lastGame.value = sp.getString("last_game", null)
        _effects.value = sp.getBoolean("effects", true)
        if (!sp.contains("player_id")) {
            val id = (1..8).map { "0123456789ABCDEF".random() }.joinToString("")
            sp.edit { putString("player_id", id) }
        }
    }

    val playerId: String get() = sp.getString("player_id", "00000000") ?: "00000000"

    // ---- games ----
    const val MAX_GAMES = 20

    fun addGame(pkg: String): Boolean {
        if (pkg in _games.value) return true
        if (_games.value.size >= MAX_GAMES) return false
        val l = _games.value + pkg
        _games.value = l; writeArray("games", l)
        return true
    }

    fun removeGame(pkg: String) {
        val l = _games.value - pkg
        _games.value = l; writeArray("games", l)
        if (lastGame == pkg) lastGame = l.firstOrNull()
    }

    var lastGame: String?
        get() = _lastGame.value
        set(v) {
            _lastGame.value = v; sp.edit { putString("last_game", v) }
        }

    // ---- per-game feature settings ----
    fun settingsFor(pkg: String?): Map<String, String> =
        pkg?.let { _gameSettings.value[it] } ?: DEFAULTS

    fun setFeature(pkg: String, id: String, value: String?) {
        val m = settingsFor(pkg).toMutableMap()
        if (value == null) m.remove(id) else m[id] = value
        putGame(pkg, m)
    }

    fun putGame(pkg: String, map: Map<String, String>) {
        val all = _gameSettings.value.toMutableMap()
        all[pkg] = map
        _gameSettings.value = all
        sp.edit { putString("game_settings", JSONObject(all.mapValues { JSONObject(it.value) }).toString()) }
    }

    fun resetGame(pkg: String) = putGame(pkg, DEFAULTS)

    // ---- playtime ----
    fun addPlaytime(pkg: String, ms: Long) {
        val m = _playtime.value.toMutableMap()
        m[pkg] = (m[pkg] ?: 0L) + ms
        _playtime.value = m
        sp.edit { putString("playtime", JSONObject(m.mapValues { it.value.toString() }).toString()) }
    }

    // ---- settings ----
    /** auto | root | shizuku | adb */
    var backend: String
        get() = sp.getString("backend", "auto") ?: "auto"
        set(v) = sp.edit { putString("backend", v) }

    var autoStopBackground: Boolean
        get() = sp.getBoolean("auto_stop_bg", false)
        set(v) = sp.edit { putBoolean("auto_stop_bg", v) }

    fun setEffects(v: Boolean) {
        _effects.value = v; sp.edit { putBoolean("effects", v) }
    }

    var rootAllowed: Boolean
        get() = sp.getBoolean("root_allowed", false)
        set(v) = sp.edit { putBoolean("root_allowed", v) }

    var adbPaired: Boolean
        get() = sp.getBoolean("adb_paired", false)
        set(v) = sp.edit { putBoolean("adb_paired", v) }

    var adbLastPort: Int
        get() = sp.getInt("adb_port", 0)
        set(v) = sp.edit { putInt("adb_port", v) }

    var textureTipSeen: Boolean
        get() = sp.getBoolean("texture_tip", false)
        set(v) = sp.edit { putBoolean("texture_tip", v) }

    // ---- stamina ----
    var stamina: Int
        get() = sp.getInt("stamina", Stamina.MAX)
        set(v) = sp.edit { putInt("stamina", v) }

    var staminaTs: Long
        get() = sp.getLong("stamina_ts", System.currentTimeMillis())
        set(v) = sp.edit { putLong("stamina_ts", v) }

    // ---- crash-safe revert journal ----
    var pendingRevert: List<String>
        get() = readArray("revert")
        set(v) = writeArray("revert", v)

    // ---- helpers ----
    private fun readArray(key: String): List<String> = try {
        val a = JSONArray(sp.getString(key, "[]"))
        List(a.length()) { a.getString(it) }
    } catch (_: Exception) {
        emptyList()
    }

    private fun writeArray(key: String, list: List<String>) =
        sp.edit { putString(key, JSONArray(list).toString()) }

    private fun readObject(key: String): Map<String, String> = try {
        val o = JSONObject(sp.getString(key, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    } catch (_: Exception) {
        emptyMap()
    }

    private fun readNested(key: String): Map<String, Map<String, String>> = try {
        val o = JSONObject(sp.getString(key, "{}") ?: "{}")
        o.keys().asSequence().associateWith { k ->
            val inner = o.getJSONObject(k)
            inner.keys().asSequence().associateWith { inner.getString(it) }
        }
    } catch (_: Exception) {
        emptyMap()
    }

    fun fmtPlaytime(ms: Long): String {
        val m = ms / 60000
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }
}
