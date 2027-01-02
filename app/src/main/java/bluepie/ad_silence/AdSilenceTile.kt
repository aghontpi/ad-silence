package bluepie.ad_silence

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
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
            if (settings.isEnabled() && pause.active) pause.set(0) else turn(!settings.isEnabled())
        }
        refresh()
    }

    private fun turn(on: Boolean) {
        val settings = Preference(applicationContext)
        settings.setEnabled(on)
        if (settings.isDebugLogEnabled()) {
            LogManager.addLifecycleLog(LogEntry("AdSilence", System.currentTimeMillis(), false,
                if (on) "Turned On" else "Turned Off", "From Quick Settings", "Lifecycle Event"))
        }
        if (on) startListening(applicationContext) else NotificationListener.instance?.stopListening()
    }

    private fun startListening(context: Context) {
        try {
            NotificationListenerService.requestRebind(ComponentName(context, NotificationListener::class.java))
        } catch (e: RuntimeException) {
            Log.e("AdSilenceTile", "Failed to request rebind", e)
        }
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
