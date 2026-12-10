package com.suvkernel.suvparts.ui

import com.suvkernel.suvparts.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The chosen look, shared by the activity (which draws it) and the settings screen (which changes it) */
object Look {
    data class State(val mode: ThemeMode = ThemeMode.Dark, val materialYou: Boolean = false)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun load(prefs: Prefs) {
        _state.value = State(ThemeMode.entries.firstOrNull { it.name == prefs.themeMode } ?: ThemeMode.Dark,
            prefs.materialYou)
    }

    fun setMode(prefs: Prefs, mode: ThemeMode) {
        prefs.themeMode = mode.name
        _state.value = _state.value.copy(mode = mode)
    }

    fun setMaterialYou(prefs: Prefs, on: Boolean) {
        prefs.materialYou = on
        _state.value = _state.value.copy(materialYou = on)
    }
}
