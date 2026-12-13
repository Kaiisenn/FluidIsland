package com.fluidisland.app.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Observable now-playing state for one island (real overlay or in-app preview). */
class MediaHub {
    private val _state = MutableStateFlow(MediaUi())
    val state: StateFlow<MediaUi> = _state.asStateFlow()

    @Volatile
    var transport: MediaTransport? = null

    fun set(ui: MediaUi) {
        _state.value = ui
    }

    fun update(block: (MediaUi) -> MediaUi) {
        _state.value = block(_state.value)
    }
}
