package bluepie.ad_silence

import org.junit.Assert.*
import org.junit.Test

class AdSessionsTest {
    private val timers = mutableMapOf<Runnable, Long>()
    private val events = mutableListOf<String>()
    private val sessions = AdSessions(
        { task, delay -> timers[task] = delay }, { timers.remove(it) },
        { events.add("mute $it") }, { events.add("restore") }
    )

    private fun fire(delay: Long) {
        val task = timers.keys.single()
        assertEquals(delay, timers.remove(task))
        task.run()
    }

    @Test fun crossfadeDelayDoesNotRestartOrMuteAfterSongReturns() {
        sessions.update("player", "spotify", true, 500)
        sessions.update("player", "spotify", true, 600)
        assertEquals(listOf(500L), timers.values.toList())
        sessions.update("player", "spotify", false, 480)
        assertTrue(timers.isEmpty())
        assertTrue(events.isEmpty())
        sessions.update("player", "spotify", true, 500)
        fire(500)
        assertEquals(listOf("mute spotify"), events)
    }

    @Test fun consecutiveAdsCancelUnmuteAndIgnoreUnrelatedNotifications() {
        sessions.update("player", "spotify", true, 0)
        sessions.update("other", "spotify", false, 0)
        sessions.update("player", "spotify", false, 480)
        sessions.update("player", "spotify", true, 0)
        assertTrue(timers.isEmpty())
        sessions.update("player", "spotify", false, 480)
        sessions.update("player", "spotify", false, 900)
        fire(480)
        assertEquals(listOf("mute spotify", "restore"), events)
    }

    @Test fun removalAndDisableReleaseOnlyLastActiveAd() {
        sessions.update("1", "radio", true, 0)
        sessions.update("2", "music", true, 0)
        sessions.clear { it == "music" }
        assertEquals(listOf("mute radio"), events)
        sessions.update("2", "music", false, 500)
        sessions.remove("2")
        sessions.disconnect()
        assertTrue(timers.isEmpty())
        assertEquals(listOf("mute radio", "restore"), events)
    }

    @Test fun alarmInterruptsMuteAndBlocksAdsUntilLastAlarmEnds() {
        sessions.update("1", "music", true, 0)
        sessions.update("2", "radio", true, 100)
        sessions.alarm("clock", true)
        sessions.alarm("second", true)
        sessions.remove("clock")
        sessions.update("1", "music", true, 0)
        assertEquals(listOf("mute music", "restore"), events)
        assertTrue(timers.isEmpty())
        sessions.alarm("second", false)
        sessions.update("1", "music", true, 0)
        assertEquals(3, events.size)
    }

    @Test fun disconnectClearsPendingAndActiveMutes() {
        sessions.update("1", "radio", true, 0)
        sessions.update("2", "music", true, 50)
        sessions.disconnect()
        assertTrue(timers.isEmpty())
        assertEquals(listOf("mute radio", "restore"), events)
    }

    @Test fun castRestoresExactLowVolumeAndRespectsManualChanges() {
        var volume = 1
        fun mute() = muteRemote(volume, { volume }) { volume = it }
        val restore = mute()!!
        assertEquals(0, volume)
        assertNull(mute())
        restore()
        assertEquals(1, volume)
        val next = mute()!!
        volume = 7
        next()
        assertEquals(7, volume)
    }

    @Test fun recoverOnlyStuckZeroOnSameRoute() {
        assertTrue(needsVolumeRecovery(1, 0, true))
        assertFalse(needsVolumeRecovery(0, 0, true))
        assertFalse(needsVolumeRecovery(1, 0, false))
        assertFalse(needsVolumeRecovery(1, 2, true))
    }
}
