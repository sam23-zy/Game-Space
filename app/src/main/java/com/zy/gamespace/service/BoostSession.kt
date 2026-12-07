package com.zy.gamespace.service

import com.zy.gamespace.feature.AppliedFeature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface SessionState {
    data object Idle : SessionState
    data class Applying(val pkg: String) : SessionState
    data class Active(val pkg: String, val label: String, val features: List<AppliedFeature>, val since: Long) : SessionState
    data class Failed(val pkg: String, val message: String) : SessionState
}

object BoostSession {
    private val _state = MutableStateFlow<SessionState>(SessionState.Idle)
    val state: StateFlow<SessionState> = _state

    val isRunning: Boolean
        get() = _state.value is SessionState.Applying || _state.value is SessionState.Active

    internal fun set(s: SessionState) {
        _state.value = s
    }
}
