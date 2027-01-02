package bluepie.ad_silence

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi

/** Turns Ad-silence on and off from the Quick Settings panel (#345), or ends a pause. */
@RequiresApi(Build.VERSION_CODES.N)
class AdSilenceTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val settings = Preference(applicationContext)
        val pause = MutePause(settings)
        if (checkNotificationListenerPermission(this)) {
            if (settings.isEnabled() && pause.active) pause.set(0)
            else turnMuting(this, !settings.isEnabled(), "From Quick Settings")
        }
        refresh()
    }

    private fun refresh() {
        val settings = Preference(applicationContext)
        val paused = settings.isEnabled() && MutePause(settings).active
        qsTile?.apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (paused) getString(R.string.paused) else null
            }
            state = when {
                !checkNotificationListenerPermission(this@AdSilenceTile) -> Tile.STATE_UNAVAILABLE
                settings.isEnabled() && !paused -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            updateTile()
        }
    }
}
