package com.example.overlay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object FloatingOverlayBus {
    private val _isSystemOverlayRunning = MutableStateFlow(false)
    val isSystemOverlayRunning: StateFlow<Boolean> = _isSystemOverlayRunning.asStateFlow()

    fun setRunning(running: Boolean) {
        _isSystemOverlayRunning.value = running
    }
}
