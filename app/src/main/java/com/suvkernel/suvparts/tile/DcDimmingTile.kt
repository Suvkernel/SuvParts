package com.suvkernel.suvparts.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.suvkernel.suvparts.R
import com.suvkernel.suvparts.data.KernelRepo
import com.suvkernel.suvparts.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Quick Settings tile for DC dimming */
class DcDimmingTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() {
        scope.launch { refresh() }
    }

    override fun onClick() {
        scope.launch {
            val on = withContext(Dispatchers.IO) { KernelRepo.snapshot() }?.dcEnabled ?: return@launch
            if (KernelRepo.setDcDimming(!on)) Prefs(this@DcDimmingTile).dcDimming = !on
            refresh()
        }
    }

    private suspend fun refresh() {
        val snap = withContext(Dispatchers.IO) { KernelRepo.snapshot() }
        val tile = qsTile ?: return
        tile.state = when {
            snap == null || !snap.dcSupported -> Tile.STATE_UNAVAILABLE
            snap.dcEnabled -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.subtitle = when {
            snap == null -> getString(R.string.root_needed_short)
            !snap.dcSupported -> getString(R.string.not_supported_short)
            else -> null
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
