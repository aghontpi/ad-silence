package bluepie.ad_silence

import android.app.Notification
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Looper
import android.os.Process
import android.service.notification.StatusBarNotification
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioManager
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** Some phones ignore volume changes from background apps without any error (#366). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [IgnoringAudio::class])
class IgnoredMuteTest {
    private val service = Robolectric.buildService(NotificationListener::class.java)
    private lateinit var listener: NotificationListener
    private lateinit var audio: AudioManager
    private val muted get() = audio.isStreamMute(AudioManager.STREAM_MUSIC)

    @Before fun create() {
        IgnoringAudio.ignore = 0
        IgnoringAudio.mutes = 0
        IgnoringAudio.toggles = 0
        IgnoringAudio.refuseMute = false
        listener = service.create().get()
        Preference(listener).apply {
            setEnabled(true)
            setCastingMuteEnabled(false)
            setNotificationEnabled(false)
            setDebugLogEnabled(true)
        }
        audio = listener.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
    }

    @After fun destroy() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 34)
        service.destroy()
    }

    private fun spotify(title: String) {
        val notification = Notification.Builder(listener, "music").setContentTitle(title).build()
        listener.onNotificationPosted(StatusBarNotification("com.spotify.music", "com.spotify.music", 1,
            null, 1000, 1, 0, notification, Process.myUserHandle(), 0L))
    }

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun blockedLogs() = LogManager.getLogs().count { it.title == "Mute Blocked" }

    /** Seen on a OnePlus with Android 17: ADJUST_MUTE is refused, the toggle works. */
    @Test fun toggleIsUsedWhenThePhoneRefusesTheMute() {
        IgnoringAudio.refuseMute = true
        spotify("Advertisement")
        assertTrue(muted)
        repeat(3) { spotify("Advertisement") }
        advance(10_000)
        assertTrue("another ad update must not toggle the sound back on", muted)
        assertEquals(1, IgnoringAudio.toggles)
        spotify("Song")
        advance(600)
        assertFalse(muted)
    }

    @Test fun toggleIsNotUsedWhenTheMuteWorks() {
        spotify("Advertisement")
        spotify("Advertisement")
        advance(10_000)
        assertEquals(0, IgnoringAudio.toggles)
    }

    @Test fun ignoredMuteIsTriedAgain() {
        IgnoringAudio.ignore = 3
        spotify("Advertisement")
        assertFalse(muted)
        advance(300)
        assertTrue(muted)
        spotify("Song")
        advance(600)
        assertFalse(muted)
    }

    @Test fun nextAdUpdateMutesWhenEarlierTriesWereIgnored() {
        IgnoringAudio.ignore = Int.MAX_VALUE
        val before = blockedLogs()
        spotify("Advertisement")
        advance(10_000)
        assertFalse(muted)
        assertEquals(before + 1, blockedLogs())
        IgnoringAudio.ignore = 0
        spotify("Advertisement")
        assertTrue(muted)
    }

    @Test fun workingMuteIsSentOnlyOnce() {
        spotify("Advertisement")
        advance(10_000)
        assertEquals(1, IgnoringAudio.mutes)
    }

    @Test fun soundTurnedOnByHandStaysOnUntilTheNextAdUpdate() {
        spotify("Advertisement")
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        advance(10_000)
        assertFalse(muted)
        spotify("Advertisement")
        assertTrue(muted)
    }

    @Test fun songDuringRetriesIsNotMuted() {
        IgnoringAudio.ignore = 3
        spotify("Advertisement")
        Preference(listener).setEnabled(false)
        advance(10_000)
        assertFalse(muted)
    }

    @Test fun android17KeepsTheForegroundServiceWithTheStatusSwitchOff() {
        listener.onListenerConnected()
        assertNull(shadowOf(listener).lastForegroundNotification)
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 37)
        listener.onListenerConnected()
        assertNotNull(shadowOf(listener).lastForegroundNotification)
    }
}

/** Drops the first volume commands silently, or refuses every ADJUST_MUTE. */
@Implements(AudioManager::class)
class IgnoringAudio : ShadowAudioManager() {
    @Implementation
    public override fun adjustStreamVolume(stream: Int, direction: Int, flags: Int) {
        if (direction == AudioManager.ADJUST_MUTE) mutes++
        if (direction == AudioManager.ADJUST_TOGGLE_MUTE) toggles++
        if (refuseMute && direction == AudioManager.ADJUST_MUTE) return
        if (ignore > 0) {
            ignore--
            return
        }
        // The Robolectric shadow does not know the toggle, a phone flips the current state.
        super.adjustStreamVolume(stream, when {
            direction != AudioManager.ADJUST_TOGGLE_MUTE -> direction
            isStreamMute(stream) -> AudioManager.ADJUST_UNMUTE
            else -> AudioManager.ADJUST_MUTE
        }, flags)
    }

    companion object {
        var ignore = 0
        var mutes = 0
        var toggles = 0
        var refuseMute = false
    }
}
