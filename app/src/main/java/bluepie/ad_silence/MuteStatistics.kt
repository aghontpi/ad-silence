package bluepie.ad_silence

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.core.content.edit

/** Counts ad breaks and the time without sound. Only two numbers are kept, on the phone. */
internal class MuteStatistics(context: Context) {
    private val store = context.getSharedPreferences("mute_totals", Context.MODE_PRIVATE)
    private var started: Long? = null
    val count get() = store.getLong("sessions", 0) + if (started != null) 1 else 0
    val duration get() = store.getLong("ms", 0) +
        (started?.let { SystemClock.elapsedRealtime() - it } ?: 0L)

    fun begin() {
        if (started == null) started = SystemClock.elapsedRealtime()
    }

    /** Saved once at the end, so an ad is not counted twice when the phone restarts the app during it. */
    fun end() {
        if (started == null) return
        store.edit {
            putLong("sessions", count)
            putLong("ms", duration)
        }
        started = null
    }

    fun reset() {
        store.edit { clear() }
        if (started != null) started = SystemClock.elapsedRealtime()
    }

    fun show(activity: Activity) {
        activity.showPlainDialog(R.string.statistics,
            message = activity.getString(R.string.totals, count, DateUtils.formatElapsedTime(duration / 1000)),
            secondary = DialogAction(R.string.reset) {
                activity.showPlainDialog(R.string.reset, activity.getString(R.string.reset_stats),
                    primary = DialogAction(R.string.reset) { reset() })
            },
            primary = DialogAction(R.string.close))
    }
}
