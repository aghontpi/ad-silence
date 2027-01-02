package bluepie.ad_silence

import android.app.Notification
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import android.os.Process
import android.service.notification.StatusBarNotification
import android.widget.EditText
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** With crossfade, Spotify announces the ad before the song has finished (#345). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MuteDelayTest {
    private val service = Robolectric.buildService(NotificationListener::class.java)
    private lateinit var listener: NotificationListener
    private lateinit var settings: Preference
    private lateinit var audio: AudioManager
    private val muted get() = audio.isStreamMute(AudioManager.STREAM_MUSIC)

    @Before fun create() {
        forgetCachedApps()
        listener = service.create().get()
        settings = Preference(listener)
        settings.setEnabled(true)
        settings.setCastingMuteEnabled(false)
        settings.setNotificationEnabled(false)
        audio = listener.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
    }

    @After fun destroy() {
        service.destroy()
        forgetCachedApps()
    }

    private fun forgetCachedApps() =
        ReflectionHelpers.setStaticField(Preference::class.java, "cachedCustomApps", null)

    private fun delays(mute: Long, unmute: Long = 480) = settings.addCustomApp(
        CustomApp("Spotify", "com.spotify.music", listOf("Advertisement"), true, unmute, mute))

    private fun spotify(title: String) = StatusBarNotification("com.spotify.music", "com.spotify.music", 1,
        null, 1000, 1, 0, Notification.Builder(listener, "music").setContentTitle(title).build(),
        Process.myUserHandle(), 0L).also(listener::onNotificationPosted)

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun adIsMutedAfterTheDelay() {
        delays(mute = 3000)
        spotify("Advertisement")
        advance(2900)
        assertFalse(muted)
        advance(200)
        assertTrue(muted)
        spotify("Song")
        advance(600)
        assertFalse(muted)
    }

    @Test fun repeatedAdUpdatesDoNotRestartTheDelay() {
        delays(mute = 3000)
        spotify("Advertisement")
        repeat(3) {
            advance(900)
            spotify("Advertisement")
        }
        advance(400)
        assertTrue(muted)
    }

    @Test fun songBeforeTheDelayEndsIsNeverMuted() {
        delays(mute = 3000)
        spotify("Advertisement")
        advance(1000)
        spotify("Song")
        advance(10_000)
        assertFalse(muted)
    }

    @Test fun closedPlayerBeforeTheDelayEndsIsNeverMuted() {
        delays(mute = 3000)
        listener.onNotificationRemoved(spotify("Advertisement"))
        advance(10_000)
        assertFalse(muted)
    }

    @Test fun turningTheAppOffCancelsTheDelay() {
        delays(mute = 3000)
        spotify("Advertisement")
        settings.setEnabled(false)
        advance(10_000)
        assertFalse(muted)
    }

    @Test fun adsAreMutedAtOnceWithoutADelay() {
        spotify("Advertisement")
        assertTrue(muted)
    }

    @Test fun delayIsSavedAndOldSettingsHaveNone() {
        delays(mute = 2500, unmute = 700)
        forgetCachedApps()
        assertEquals(2500L, settings.getCustomApps().single().muteDelay)
        assertEquals(700L, settings.getCustomApps().single().unmuteDelay)
        settings.preferences.edit().putString("CustomApps",
            """[{"name":"Radio","packageName":"radio","keywords":["Ad"],"unmuteDelay":150}]""").commit()
        forgetCachedApps()
        assertEquals(0L, settings.getCustomApps().single().muteDelay)
        assertEquals(150L, settings.getCustomApps().single().unmuteDelay)
    }

    @Test fun editorShowsTheMuteDelayAboveTheUnmuteDelay() {
        val activity = Robolectric.buildActivity(AdSilenceActivity::class.java).setup().get()
        val form = activity.layoutInflater.inflate(R.layout.dialog_add_custom_app, null)
        val mute = form.findViewById<EditText>(R.id.et_mute_delay).parent as android.view.View
        val unmute = form.findViewById<EditText>(R.id.et_unmute_delay).parent as android.view.View
        val list = mute.parent as android.view.ViewGroup
        assertEquals(list.indexOfChild(mute) + 1, list.indexOfChild(unmute))
    }
}
