package bluepie.ad_silence

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.notification.NotificationListenerService
import android.util.Log

/** Turns Ad-silence on or off from outside the app, for Quick Settings and the widget. */
internal fun turnMuting(context: Context, on: Boolean, source: String) {
    val settings = Preference(context.applicationContext)
    settings.setEnabled(on)
    if (settings.isDebugLogEnabled()) {
        LogManager.addLifecycleLog(LogEntry("AdSilence", System.currentTimeMillis(), false,
            if (on) "Turned On" else "Turned Off", source, "Lifecycle Event"))
    }
    if (on) startListening(context.applicationContext) else NotificationListener.instance?.stopListening()
    SilenceWidget.refresh(context)
}

private fun startListening(context: Context) {
    val listener = ComponentName(context, NotificationListener::class.java)
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) NotificationListenerService.requestRebind(listener)
        else context.startService(Intent("START_SERVICE").setComponent(listener))
    } catch (e: RuntimeException) {
        Log.e("MuteSwitch", "Could not start listening", e)
    }
}
