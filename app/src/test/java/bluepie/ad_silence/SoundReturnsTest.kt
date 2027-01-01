package bluepie.ad_silence

import android.app.Notification
import android.content.Context
import android.media.AudioManager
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
import java.time.Duration

/** The sound has to come back after an ad (#381, #382). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [StubbornAudio::class])
class SoundReturnsTest {
    private val service = Robolectric.buildService(NotificationListener::class.java)
    private lateinit var listener: NotificationListener
    private lateinit var audio: AudioManager
    private val muted get() = audio.isStreamMute(AudioManager.STREAM_MUSIC)
    private val volume get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    @Before fun create() {
        StubbornAudio.zeroAfterUnmute = false
        StubbornAudio.ignoredUnmutes = 0
        listener = service.create().get()
        Preference(listener).apply {
            setEnabled(true)
            setCastingMuteEnabled(false)
            setNotificationEnabled(false)
        }
        audio = listener.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After fun destroy() {
        service.destroy()
    }

    private fun message(title: String) = StatusBarNotification("com.spotify.music", "com.spotify.music", 1,
        null, 1000, 1, 0, Notification.Builder(listener, "music").setContentTitle(title).build(),
        Process.myUserHandle(), 0L)

    private fun spotify(title: String, to: NotificationListener = listener) = to.onNotificationPosted(message(title))

    private fun advance(ms: Long = 600) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** The phone kills the app without any callback, then starts it again. */
    private fun restartAfterKill(playing: String): NotificationListener {
        return Robolectric.buildService(NotificationListener::class.java).create().get().also {
            shadowOf(it).addActiveNotification(message(playing))
            it.onListenerConnected()
        }
    }

    /** Samsung Sound Assistant with a small volume step leaves the volume at 0 after the unmute (#381). */
    @Test fun lowSamsungVolumeComesBack() {
        StubbornAudio.zeroAfterUnmute = true
        spotify("Advertisement")
        assertTrue(muted)
        spotify("Song")
        advance()
        assertFalse(muted)
        assertEquals(1, volume)
    }

    @Test fun ignoredUnmuteIsTriedAgain() {
        spotify("Advertisement")
        StubbornAudio.ignoredUnmutes = 2
        spotify("Song")
        advance(5_000)
        assertFalse(muted)
    }

    @Test fun nextAdStaysMutedWhenTheUnmuteWasIgnored() {
        spotify("Advertisement")
        StubbornAudio.ignoredUnmutes = 1
        spotify("Song")
        advance(500)
        spotify("Advertisement")
        advance(10_000)
        assertTrue(muted)
        spotify("Song")
        advance()
        assertFalse(muted)
    }

    @Test fun soundReturnsWhenTheAppIsKilledDuringAnAdAndMissesTheSong() {
        spotify("Advertisement")
        assertTrue(muted)
        restartAfterKill("Song")
        advance()
        assertFalse(muted)
    }

    @Test fun soundReturnsWhenTheAppIsKilledAndThenTurnedOff() {
        spotify("Advertisement")
        Preference(listener).preferences.edit().putBoolean("appEnabled", false).commit()
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
        MuteMemory(listener).save(1, false)
        restartAfterKill("Song")
        assertFalse(muted)
    }

    @Test fun restartKeepsASoundTheUserTurnedOff() {
        spotify("Advertisement")
        spotify("Song")
        advance()
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
        restartAfterKill("Song")
        advance()
        assertTrue(muted)
    }

    @Test fun soundReturnsWhenTheAppIsKilledAndTheAdIsStillPlaying() {
        spotify("Advertisement")
        val restarted = restartAfterKill("Advertisement")
        assertTrue(muted)
        spotify("Song", restarted)
        advance()
        assertFalse(muted)
    }

    @Test fun soundTurnedOffByTheUserStaysOff() {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
        spotify("Advertisement")
        spotify("Song")
        advance()
        assertTrue(muted)
    }

    @Test fun forceMuteMutesAnAdThatIsStillAudible() {
        Preference(listener).setForceMuteNoCheckEnabled(true)
        spotify("Advertisement")
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        spotify("Advertisement")
        assertTrue(muted)
    }
}

/** A phone that gives the sound back badly. */
@Implements(AudioManager::class)
class StubbornAudio : ShadowAudioManager() {
    @Implementation
    public override fun adjustStreamVolume(stream: Int, direction: Int, flags: Int) {
        if (direction == AudioManager.ADJUST_UNMUTE && ignoredUnmutes > 0) {
            ignoredUnmutes--
            return
        }
        super.adjustStreamVolume(stream, direction, flags)
        if (direction == AudioManager.ADJUST_UNMUTE && zeroAfterUnmute) setStreamVolume(stream, 0, 0)
    }

    companion object {
        var zeroAfterUnmute = false
        var ignoredUnmutes = 0
    }
}
