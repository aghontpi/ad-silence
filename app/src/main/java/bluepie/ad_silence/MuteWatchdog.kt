package bluepie.ad_silence

import android.os.Handler

/** A player can stop publishing updates without removing its last notification. */
internal class MuteWatchdog(private val handler: Handler, private val expire: (String) -> Unit) {
    private val timers = mutableMapOf<String, Runnable>()

    fun arm(key: String) {
        cancel(key)
        val timer = Runnable {
            timers.remove(key)
            expire(key)
        }
        timers[key] = timer
        handler.postDelayed(timer, TIMEOUT)
    }

    fun cancel(key: String) {
        timers.remove(key)?.let(handler::removeCallbacks)
    }

    companion object {
        const val TIMEOUT = 180_000L
    }
}
