package com.suvkernel.suvparts.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Prefs
import com.suvkernel.suvparts.data.Snapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UiState(
    val loading: Boolean = true,
    val rootDenied: Boolean = false,
    val snap: Snapshot = Snapshot(),
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val lastChargeLimit get() = prefs.lastChargeLimit

    suspend fun refresh() {
        val snap = KernelRepo.snapshot()
        _state.update {
            if (snap == null) it.copy(loading = false, rootDenied = true)
            else UiState(loading = false, rootDenied = false, snap = snap)
        }
    }

    fun setDcDimming(on: Boolean) = launchThenRefresh {
        if (KernelRepo.setDcDimming(on)) prefs.dcDimming = on
    }

    fun setDcThreshold(level: Int) = launchThenRefresh {
        if (KernelRepo.setDcThreshold(level)) prefs.dcThreshold = level
    }

    fun setChargeLimitOn(on: Boolean) =
        setChargeLimit(if (on) prefs.lastChargeLimit else KernelRepo.CHARGE_LIMIT_OFF)

    fun setChargeLimit(percent: Int) = launchThenRefresh {
        if (KernelRepo.setChargeLimit(percent)) {
            prefs.chargeLimit = percent
            if (percent < KernelRepo.CHARGE_LIMIT_OFF) prefs.lastChargeLimit = percent
        }
    }

    private fun launchThenRefresh(block: suspend () -> Unit) {
        viewModelScope.launch {
            block()
            refresh()
        }
    }
}
