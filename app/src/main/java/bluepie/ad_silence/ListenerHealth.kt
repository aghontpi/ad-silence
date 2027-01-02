package bluepie.ad_silence

import android.content.Context

/** Tells the home screen and Diagnostics whether Ad-silence is really listening. */
internal object ListenerHealth {
    private val observers = mutableSetOf<() -> Unit>()
    var connected = false
        set(value) {
            field = value
            refresh()
        }

    fun observe(callback: () -> Unit) { observers.add(callback) }
    fun remove(callback: () -> Unit) { observers.remove(callback) }
    fun refresh() = observers.toList().forEach { it() }

    fun status(context: Context): Int = when {
        !checkNotificationListenerPermission(context) -> R.string.app_status_permission_not_granted
        !Preference(context).isEnabled() -> R.string.listener_disabled
        !connected -> R.string.listener_waiting
        MutePause(Preference(context)).active -> R.string.paused
        else -> R.string.listener_ready
    }
}
