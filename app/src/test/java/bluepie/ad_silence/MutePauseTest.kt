package bluepie.ad_silence

import android.app.Notification
import android.content.Context
import android.media.AudioManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.service.quicksettings.Tile
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import bluepie.ad_silence.SpotifyDetectionTest.PlayerSession
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import java.time.Duration

/** Muting can be paused for a while and comes back by itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MutePauseTest {
    private var service = Robolectric.buildService(NotificationListener::class.java)
    private lateinit var listener: NotificationListener
    private lateinit var audio: AudioManager
    private lateinit var settings: Preference
    private val pause by lazy { MutePause(settings) }
    private val muted get() = audio.isStreamMute(AudioManager.STREAM_MUSIC)

    @Before fun create() {
        listener = service.create().get()
        Settings.Secure.putString(listener.contentResolver, "enabled_notification_listeners",
            "${listener.packageName}/${NotificationListener::class.java.name}")
        settings = Preference(listener).apply {
            setEnabled(true)
            setCastingMuteEnabled(false)
            setNotificationEnabled(false)
            setAppConfigured(SupportedApps.SPOTIFY, true)
        }
        audio = listener.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        listener.onListenerConnected()
    }

    @After fun destroy() {
        pause.set(0)
        settings.removeCustomApp("com.spotify.music")
        service.destroy()
    }

    private fun notification(title: String, edit: Notification.() -> Unit = {}) = StatusBarNotification(
        "com.spotify.music", "com.spotify.music", 1, null, 1000, 1, 0,
        Notification.Builder(listener, "music").setContentTitle(title).build().apply(edit),
        Process.myUserHandle(), 0L)

    private fun post(title: String) = listener.onNotificationPosted(notification(title))

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun pausingDuringAnAdBringsTheSoundBackAndKeepsIt() {
        post("Advertisement")
        assertTrue(muted)
        pause.set(5)
        assertFalse(muted)
        assertEquals(3, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        post("Advertisement")
        advance(60_000)
        assertFalse(muted)
        assertEquals(R.string.paused, listener.diagnostics.lastReason)
    }

    @Test fun mutingComesBackByItself() {
        pause.set(5)
        advance(299_000)
        post("Advertisement")
        assertFalse(muted)
        advance(2_000)
        assertFalse(pause.active)
        post("Advertisement")
        assertTrue(muted)
    }

    @Test fun anAdThatIsPlayingIsMutedWhenThePauseEnds() {
        pause.set(5)
        shadowOf(listener).addActiveNotification(notification("Advertisement"))
        advance(300_001)
        assertTrue(muted)
    }

    @Test fun resumeNowMutesTheAdThatIsPlaying() {
        pause.set(30)
        shadowOf(listener).addActiveNotification(notification("Advertisement"))
        assertFalse(muted)
        pause.set(0)
        assertTrue(muted)
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun spotifysPlayerCanNotMuteDuringAPause() {
        PlayerSession.owner = "com.spotify.music"
        PlayerSession.state = PlaybackState.STATE_PLAYING
        PlayerSession.title = "Song"
        PlayerSession.artist = "Artist"
        val token = MediaSession(listener, "player").sessionToken
        listener.onNotificationPosted(notification("Song") {
            extras.putParcelable(Notification.EXTRA_MEDIA_SESSION, token)
        })
        val callback = PlayerSession.callback!!
        pause.set(5)
        PlayerSession.artist = "Advertisement"
        callback.onMetadataChanged(null)
        assertFalse(muted)
    }

    @Test fun aWaitingMuteDelayIsDropped() {
        settings.addCustomApp(CustomApp("Spotify", "com.spotify.music", listOf("Promo"), muteDelay = 500))
        post("Promo")
        pause.set(5)
        advance(2_000)
        assertFalse(muted)
    }

    @Test fun turningTheAppOffEndsThePause() {
        pause.set(30)
        settings.setEnabled(false)
        assertFalse(pause.active)
        settings.setEnabled(true)
        post("Advertisement")
        assertTrue(muted)
    }

    @Test fun thePauseSurvivesARestartOfTheApp() {
        pause.set(5)
        service.destroy()
        service = Robolectric.buildService(NotificationListener::class.java)
        listener = service.create().get()
        listener.onListenerConnected()
        post("Advertisement")
        assertFalse(muted)
        advance(300_001)
        post("Advertisement")
        assertTrue(muted)
    }

    @Test fun quickSettingsResumesInsteadOfTurningTheAppOff() {
        val tile = Robolectric.buildService(AdSilenceTile::class.java).create().get()
        pause.set(15)
        tile.onStartListening()
        assertEquals(Tile.STATE_INACTIVE, tile.qsTile.state)
        assertEquals(listener.getString(R.string.paused), tile.qsTile.subtitle.toString())
        tile.onClick()
        assertFalse(pause.active)
        assertTrue(settings.isEnabled())
        assertEquals(Tile.STATE_ACTIVE, tile.qsTile.state)
        assertNull(tile.qsTile.subtitle)
        tile.onClick()
        assertFalse(settings.isEnabled())
    }

    @Test fun theHomeScreenOffersTheThreeTimesAndResume() {
        val screen = Robolectric.buildActivity(AdSilenceActivity::class.java).setup()
        val home = screen.get()
        val button = home.findViewById<Button>(R.id.pause)
        val status = home.findViewById<TextView>(R.id.status_subtitle)
        assertEquals(home.getString(R.string.pause), button.text.toString())
        button.performClick()
        val choices = ShadowAlertDialog.getLatestAlertDialog().findViewById<ViewGroup>(R.id.dialog_choices)
        assertEquals(listOf(5, 15, 30).map { home.getString(R.string.pause_minutes, it) },
            (0 until choices.childCount).map { (choices.getChildAt(it) as Button).text.toString() })
        choices.getChildAt(1).performClick()
        assertTrue(pause.remaining in 14 * 60_000L..15 * 60_000L)
        assertEquals(home.getString(R.string.paused), status.text.toString())
        assertNotEquals(home.getString(R.string.pause), button.text.toString())
        button.performClick()
        assertFalse(pause.active)
        assertEquals(home.getString(R.string.listener_ready), status.text.toString())
        home.findViewById<View>(R.id.status_toggle).performClick()
        assertFalse("nothing to pause while the app is off", button.isEnabled)
        screen.pause().stop().destroy()
    }
}
