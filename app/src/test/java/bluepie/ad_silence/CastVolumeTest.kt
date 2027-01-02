package bluepie.ad_silence

import android.app.Notification
import android.media.session.MediaController
import android.media.session.MediaSession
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
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** Ads are muted on the Cast device, and its volume has to come back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [CastVolumeTest.CastPlayer::class])
class CastVolumeTest {
    private val service = Robolectric.buildService(NotificationListener::class.java)
    private lateinit var listener: NotificationListener
    private val session by lazy { MediaSession(listener, "player") }

    @Before fun create() {
        CastPlayer.volume = 1
        CastPlayer.connection = "living room"
        listener = service.create().get()
        Preference(listener).apply {
            setEnabled(true)
            setCastingMuteEnabled(true)
            setNotificationEnabled(false)
        }
    }

    @After fun destroy() {
        service.destroy()
        session.release()
    }

    private fun message(title: String) = StatusBarNotification("com.spotify.music", "com.spotify.music", 1,
        null, 1000, 1, 0, Notification.Builder(listener, "music").setContentTitle(title)
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken)).build(),
        Process.myUserHandle(), 0L)

    private fun spotify(title: String, to: NotificationListener = listener) {
        shadowOf(to).addActiveNotification(message(title))
        to.onNotificationPosted(message(title))
    }

    private fun advance() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))

    /** The phone kills the app without any callback, then starts it again. */
    private fun restartAfterKill(playing: String) =
        Robolectric.buildService(NotificationListener::class.java).create().get().also {
            shadowOf(it).addActiveNotification(message(playing))
            it.onListenerConnected()
        }

    @Test fun adsMutedOnTheCastDeviceAreCounted() {
        MuteStatistics(listener).reset()
        spotify("Advertisement")
        advance()
        spotify("Song")
        advance()
        assertEquals(1L, MuteStatistics(listener).count)
        assertTrue(MuteStatistics(listener).duration >= 600)
    }

    @Test fun castVolumeComesBackAfterTheAd() {
        spotify("Advertisement")
        assertEquals(0, CastPlayer.volume)
        spotify("Song")
        advance()
        assertEquals(1, CastPlayer.volume)
        assertFalse(CastMemory(listener).active)
    }

    @Test fun castVolumeComesBackWhenTheAppIsKilledDuringTheAd() {
        spotify("Advertisement")
        assertEquals(0, CastPlayer.volume)
        restartAfterKill("Song")
        assertEquals(1, CastPlayer.volume)
        assertFalse(CastMemory(listener).active)
    }

    @Test fun adStaysMutedAfterARestartAndThenTheVolumeComesBack() {
        spotify("Advertisement")
        val restarted = restartAfterKill("Advertisement")
        assertEquals(0, CastPlayer.volume)
        spotify("Song", restarted)
        advance()
        assertEquals(1, CastPlayer.volume)
    }

    @Test fun restartKeepsAVolumeTheUserChanged() {
        spotify("Advertisement")
        CastPlayer.volume = 7
        restartAfterKill("Song")
        assertEquals(7, CastPlayer.volume)
    }

    @Test fun restartKeepsACastDeviceTheUserTurnedDown() {
        spotify("Advertisement")
        spotify("Song")
        advance()
        CastPlayer.volume = 0
        restartAfterKill("Song")
        assertEquals(0, CastPlayer.volume)
    }

    @Test fun restartDoesNotTurnUpADifferentCastDevice() {
        spotify("Advertisement")
        CastPlayer.connection = "bedroom"
        restartAfterKill("Song")
        assertEquals(0, CastPlayer.volume)
    }

    /** Spotify's player while it plays on a Cast device. */
    @Implements(MediaController::class)
    class CastPlayer {
        @Implementation fun getPackageName() = "com.spotify.music"
        @Implementation fun getMetadata(): android.media.MediaMetadata? = null
        @Implementation fun getPlaybackState(): android.media.session.PlaybackState? = null
        @Implementation fun registerCallback(callback: MediaController.Callback, handler: android.os.Handler?) = Unit
        @Implementation fun unregisterCallback(callback: MediaController.Callback) = Unit
        @Implementation fun setVolumeTo(value: Int, flags: Int) {
            volume = value
        }
        @Implementation fun getPlaybackInfo(): MediaController.PlaybackInfo = ReflectionHelpers.callConstructor(
            MediaController.PlaybackInfo::class.java,
            ReflectionHelpers.ClassParameter.from(Int::class.java, MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE),
            ReflectionHelpers.ClassParameter.from(Int::class.java, android.media.VolumeProvider.VOLUME_CONTROL_ABSOLUTE),
            ReflectionHelpers.ClassParameter.from(Int::class.java, 24),
            ReflectionHelpers.ClassParameter.from(Int::class.java, volume),
            ReflectionHelpers.ClassParameter.from(android.media.AudioAttributes::class.java,
                android.media.AudioAttributes.Builder().build()),
            ReflectionHelpers.ClassParameter.from(String::class.java, connection))

        companion object {
            var volume = 1
            var connection = "living room"
        }
    }
}
