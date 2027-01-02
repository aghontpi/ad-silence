package bluepie.ad_silence

import android.app.Activity
import android.text.format.DateFormat
import androidx.core.content.edit
import java.util.Date

/** Stops muting for a while without turning the app off. Two clocks, so changing the time can not make it longer. */
internal class MutePause(private val settings: Preference) {
    val until get() = settings.preferences.getLong(KEY, 0L)
    val remaining get() = minOf(
        until - System.currentTimeMillis(),
        settings.preferences.getLong(ELAPSED, 0L) - android.os.SystemClock.elapsedRealtime()
    ).coerceIn(0L, 30 * 60_000L)
    val active get() = remaining > 0L

    fun set(minutes: Int) {
        require(minutes in listOf(0, 5, 15, 30))
        val duration = minutes * 60_000L
        settings.preferences.edit {
            putLong(ELAPSED, android.os.SystemClock.elapsedRealtime() + duration)
            putLong(KEY, if (minutes == 0) 0L else System.currentTimeMillis() + duration)
        }
        ListenerHealth.refresh()
    }

    fun choose(activity: Activity) {
        if (active) {
            set(0)
            return
        }
        activity.showPlainDialog(R.string.pause, choices = listOf(5, 15, 30).map { minutes ->
            activity.getString(R.string.pause_minutes, minutes) to { set(minutes) }
        })
    }

    fun label(activity: Activity) = if (active)
        activity.getString(R.string.resume_now, DateFormat.getTimeFormat(activity).format(Date(until)))
    else activity.getString(R.string.pause)

    companion object {
        const val KEY = "mutePauseUntil"
        private const val ELAPSED = "mutePauseElapsed"
    }
}
