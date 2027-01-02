package bluepie.ad_silence

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Home screen widget with the status and one button. */
class SilenceWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context))
    }

    /**
     * The widget can be out of date, for example when a pause ended while the app was not running.
     * So each button does what it says, and never the opposite.
     */
    override fun onReceive(context: Context, intent: Intent) {
        val allowed = checkNotificationListenerPermission(context)
        when (intent.action) {
            RESUME -> if (allowed) MutePause(Preference(context)).run { if (active) set(0) }
            TURN_ON, TURN_OFF -> if (allowed) turnMuting(context, intent.action == TURN_ON, "From the widget")
            else -> return super.onReceive(context, intent)
        }
        refresh(context)
    }

    companion object {
        internal const val RESUME = "bluepie.ad_silence.RESUME"
        internal const val TURN_ON = "bluepie.ad_silence.TURN_ON"
        internal const val TURN_OFF = "bluepie.ad_silence.TURN_OFF"
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        internal fun views(context: Context): RemoteViews {
            val open = PendingIntent.getActivity(context, 0, Intent(context, AdSilenceActivity::class.java), FLAGS)
            val settings = Preference(context)
            val (label, action) = when {
                !checkNotificationListenerPermission(context) -> R.string.widget_open to null
                !settings.isEnabled() -> R.string.widget_enable to TURN_ON
                MutePause(settings).active -> R.string.widget_resume to RESUME
                else -> R.string.widget_disable to TURN_OFF
            }
            return RemoteViews(context.packageName, R.layout.silence_widget).apply {
                setTextViewText(R.id.widget_status, context.getString(ListenerHealth.status(context)))
                setTextViewText(R.id.widget_action, context.getString(label))
                setOnClickPendingIntent(R.id.widget_summary, open)
                setOnClickPendingIntent(R.id.widget_action, if (action == null) open else PendingIntent.getBroadcast(
                    context, 1, Intent(context, SilenceWidget::class.java).setAction(action), FLAGS))
            }
        }

        fun refresh(context: Context) {
            // Some devices have no widgets at all.
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, SilenceWidget::class.java)) ?: return
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context))
        }
    }
}
