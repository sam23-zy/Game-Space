package com.zy.gamespace.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A blocking "working…" overlay shown by Game Space (same look as the RUN loading). */
object UiBusy {
    data class Info(val title: String, val sub: String)

    private val _state = MutableStateFlow<Info?>(null)
    val state: StateFlow<Info?> = _state

    suspend fun <T> run(title: String, sub: String, block: suspend () -> T): T {
        _state.value = Info(title, sub)
        try {
            return block()
        } finally {
            _state.value = null
        }
    }
}
