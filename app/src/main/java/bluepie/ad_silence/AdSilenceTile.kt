package bluepie.ad_silence

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import androidx.annotation.RequiresApi

/** Turns Ad-silence on and off from the Quick Settings panel (#345). */
@RequiresApi(Build.VERSION_CODES.N)
class AdSilenceTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        if (checkNotificationListenerPermission(this)) turn(!Preference(applicationContext).isEnabled())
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
        qsTile?.apply {
            state = when {
                !checkNotificationListenerPermission(this@AdSilenceTile) -> Tile.STATE_UNAVAILABLE
                Preference(applicationContext).isEnabled() -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            updateTile()
        }
    }
}
