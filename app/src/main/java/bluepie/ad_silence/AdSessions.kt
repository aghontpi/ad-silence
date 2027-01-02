package bluepie.ad_silence

/** All calls, including scheduled callbacks, run on the listener's main thread. */
internal class AdSessions(
    private val schedule: (Runnable, Long) -> Unit,
    private val cancel: (Runnable) -> Unit,
    private val mute: (String) -> Unit,
    private val restore: () -> Unit,
    private val watchdog: MuteWatchdog? = null,
    private val muteAgain: (String) -> Unit = {}
) {
    private class Session(val pkg: String) {
        var active = false
        var pending: Runnable? = null
    }

    private val sessions = mutableMapOf<String, Session>()
    private val alarms = mutableSetOf<String>()
    val alarmActive get() = alarms.isNotEmpty()

    fun alarm(key: String, ringing: Boolean) {
        if (ringing) {
            if (alarms.add(key)) clear()
        } else alarms.remove(key)
    }

    fun update(key: String, pkg: String, ad: Boolean, delay: Long) {
        if (alarms.isNotEmpty()) return
        val session = sessions[key] ?: if (ad) Session(pkg).also { sessions[key] = it } else return
        // Repeated updates must not restart either timer.
        if (ad && session.active) {
            watchdog?.arm(key)
            muteAgain(pkg)
        }
        if (session.active == ad) {
            session.pending?.let(cancel)
            session.pending = null
            if (!ad) sessions.remove(key)
            return
        }
        if (session.pending != null) return
        val action = Runnable {
            session.pending = null
            if (ad) {
                val first = sessions.values.none { it.active }
                session.active = true
                watchdog?.arm(key)
                if (first) mute(pkg)
            } else remove(key)
        }
        if (delay <= 0) action.run() else {
            session.pending = action
            schedule(action, delay)
        }
    }

    fun remove(key: String) {
        alarms.remove(key)
        val session = sessions.remove(key) ?: return
        session.pending?.let(cancel)
        watchdog?.cancel(key)
        if (session.active && sessions.values.none { it.active }) restore()
    }

    fun clear(keep: (String) -> Boolean = { false }) {
        sessions.filterValues { !keep(it.pkg) }.keys.forEach(::remove)
    }

    fun disconnect() {
        clear()
        alarms.clear()
    }
}
