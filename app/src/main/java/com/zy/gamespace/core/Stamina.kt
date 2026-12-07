package com.zy.gamespace.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class StaminaInfo(val value: Int, val max: Int, val nextInMs: Long, val fullInMs: Long) {
    val canRun: Boolean get() = value >= Stamina.COST
}

/**
 * Stamina: max 120, every game run costs 60. Regenerates +1 every [REGEN_MS] (60 points ≈ 3 hours).
 */
object Stamina {
    const val MAX = 120
    const val COST = 60
    const val REGEN_MS = 3 * 60 * 1000L

    private val _state = MutableStateFlow(StaminaInfo(MAX, MAX, 0, 0))
    val state: StateFlow<StaminaInfo> = _state

    @Synchronized
    fun refresh(): StaminaInfo {
        val now = System.currentTimeMillis()
        var v = Prefs.stamina.coerceIn(0, MAX)
        var ts = Prefs.staminaTs
        if (ts > now) ts = now // clock moved backwards
        if (v >= MAX) {
            ts = now
        } else {
            val gained = ((now - ts) / REGEN_MS).toInt()
            if (gained > 0) {
                v = (v + gained).coerceAtMost(MAX)
                ts = if (v >= MAX) now else ts + gained * REGEN_MS
            }
        }
        Prefs.stamina = v
        Prefs.staminaTs = ts
        val next = if (v >= MAX) 0 else REGEN_MS - (now - ts)
        val full = if (v >= MAX) 0 else next + (MAX - v - 1) * REGEN_MS
        return StaminaInfo(v, MAX, next, full).also { _state.value = it }
    }

    @Synchronized
    fun consume(): Boolean {
        val s = refresh()
        if (s.value < COST) return false
        if (s.value >= MAX) Prefs.staminaTs = System.currentTimeMillis()
        Prefs.stamina = s.value - COST
        refresh()
        return true
    }

    /** Reward for watching an ad. */
    const val AD_REWARD = 30

    @Synchronized
    fun add(amount: Int) {
        val s = refresh()
        Prefs.stamina = (s.value + amount).coerceAtMost(MAX)
        if (Prefs.stamina >= MAX) Prefs.staminaTs = System.currentTimeMillis()
        refresh()
    }

    fun fmt(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%dh %02dm".format(h, m) else "%02d:%02d".format(m, s)
    }
}
