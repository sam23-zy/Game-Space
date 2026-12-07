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

    private val _games = MutableStateFlow<List<String>>(emptyList())
    val games: StateFlow<List<String>> = _games

    private val _selections = MutableStateFlow<Map<String, String>>(emptyMap())
    /** featureId -> value ("1" for a simple toggle, otherwise the option value). Missing = off. */
    val selections: StateFlow<Map<String, String>> = _selections

    private val _effects = MutableStateFlow(true)
    val effects: StateFlow<Boolean> = _effects

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("game_space", Context.MODE_PRIVATE)
        _games.value = readArray("games")
        _selections.value = readObject("selections")
        _effects.value = sp.getBoolean("effects", true)
        if (!sp.contains("selections")) {
            // Sensible first-run defaults
            setSelections(
                mapOf(
                    "game_mode" to "1",
                    "kill_bg" to "1",
                    "no_anim" to "1",
                    "headsup_off" to "1",
                    "protect" to "1",
                    "hud" to "full",
                )
            )
        }
    }

    // ---- games ----
    fun addGame(pkg: String) {
        if (pkg in _games.value) return
        val l = _games.value + pkg
        _games.value = l; writeArray("games", l)
    }

    fun removeGame(pkg: String) {
        val l = _games.value - pkg
        _games.value = l; writeArray("games", l)
    }

    var lastGame: String?
        get() = sp.getString("last_game", null)
        set(v) = sp.edit { putString("last_game", v) }

    // ---- features ----
    fun setSelections(map: Map<String, String>) {
        _selections.value = map
        sp.edit { putString("selections", JSONObject(map).toString()) }
    }

    fun setFeature(id: String, value: String?) {
        val m = _selections.value.toMutableMap()
        if (value == null) m.remove(id) else m[id] = value
        setSelections(m)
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

    var permsAutoGranted: Boolean
        get() = sp.getBoolean("perms_granted", false)
        set(v) = sp.edit { putBoolean("perms_granted", v) }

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
}
