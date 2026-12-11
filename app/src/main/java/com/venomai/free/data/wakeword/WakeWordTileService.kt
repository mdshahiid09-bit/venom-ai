package com.venomai.free.data.wakeword

import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.venomai.free.data.storage.SecurePreferences

@RequiresApi(Build.VERSION_CODES.N)
class WakeWordTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        val prefs = SecurePreferences(this)
        val cur = prefs.loadSettings()
        val snapshot = WakeWordServiceBus.state.value

        when {
            // If service is actively running, 1-tap toggles Pause Mic (full mic release) / Resume Mic
            cur.wakeWordEnabled && snapshot.isServiceRunning -> {
                WakeWordForegroundService.toggleManualMicPause(this)
            }

            // If wake word is enabled in prefs but service isn't running yet, start it
            cur.wakeWordEnabled && !snapshot.isServiceRunning -> {
                startWakeWordIfPermitted(prefs, cur)
            }

            // If wake word was OFF, turn it ON
            else -> {
                startWakeWordIfPermitted(prefs, cur)
            }
        }
        refreshTileState()
    }

    private fun startWakeWordIfPermitted(
        prefs: SecurePreferences,
        cur: com.venomai.free.data.model.VenomSettings
    ) {
        val micOk = WakeWordForegroundService.hasRecordAudioPermission(this)
        val overlayOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }
        if (micOk && overlayOk) {
            prefs.saveSettings(cur.copy(wakeWordEnabled = true, wakeWordBackgroundEnabled = true))
            WakeWordForegroundService.startOrResume(this)
        } else {
            WakeWordDebugTracker.log(
                "TILE",
                "Cannot enable from Quick Settings: micOk=$micOk overlayOk=$overlayOk",
                isError = true
            )
        }
    }

    private fun refreshTileState() {
        val tile = qsTile ?: return
        val enabled = try {
            SecurePreferences(this).loadSettings().wakeWordEnabled
        } catch (_: Throwable) {
            false
        }
        val snapshot = WakeWordServiceBus.state.value
        val isPaused = snapshot.isServiceRunning && snapshot.isManualMicPaused

        tile.state = when {
            enabled && snapshot.isServiceRunning && !isPaused -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.label = "Hey Venom"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                isPaused -> "Mic Paused"
                enabled && snapshot.isServiceRunning -> "Sun raha hai"
                enabled -> "Ready"
                else -> "Off"
            }
        }
        tile.updateTile()
    }
}
