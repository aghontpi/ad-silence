package bluepie.ad_silence

import android.app.Notification
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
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
import java.time.Duration

/** Missed Spotify ads and songs that stay silent (#366). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpotifyDetectionTest {
    private val service = Robolectric.buildService(NotificationListener::class.java)
    private lateinit var listener: NotificationListener
    private lateinit var audio: AudioManager
    private val muted get() = audio.isStreamMute(AudioManager.STREAM_MUSIC)

    @Before fun create() {
        listener = service.create().get()
        Preference(listener).apply {
            setEnabled(true)
            setCastingMuteEnabled(false)
            setNotificationEnabled(false)
        }
        audio = listener.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        PlayerSession.title = null
        PlayerSession.owner = "com.spotify.music"
        PlayerSession.state = PlaybackState.STATE_PLAYING
    }

    @After fun destroy() {
        service.destroy()
    }

    /** Spotify sends the song as title, the artist as text and the playlist as subtext. */
    private fun spotify(title: String, artist: String = "", playlist: String = "", expanded: String? = null,
                        session: Boolean = false): StatusBarNotification {
        val notification = Notification.Builder(listener, "music")
            .setContentTitle(title).setContentText(artist).setSubText(playlist).build()
        expanded?.let { notification.extras.putCharSequence(Notification.EXTRA_BIG_TEXT, it) }
        if (session) notification.extras.putParcelable(
            Notification.EXTRA_MEDIA_SESSION, MediaSession(listener, "player").sessionToken)
        return StatusBarNotification("com.spotify.music", "com.spotify.music", 1, null, 1000, 1, 0,
            notification, Process.myUserHandle(), 0L).also(listener::onNotificationPosted)
    }

    private fun advance(ms: Long = 600) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun adIsMutedAndTheNextSongIsHeard() {
        spotify("Advertisement")
        assertTrue(muted)
        spotify("Song", "Artist", "Liked Songs")
        advance()
        assertFalse(muted)
    }

    @Test fun songsFromAPlaylistNamedAfterSpotifyAreHeard() {
        spotify("Advertisement")
        spotify("Song", "Artist", "My Spotify Mix")
        advance()
        assertFalse(muted)
    }

    @Test fun songWithSpotifyInItsTitleIsHeard() {
        spotify("Song - Spotify Singles", "Artist", "Liked Songs")
        assertFalse(muted)
    }

    @Test fun adShownOnlyInExpandedTextIsMuted() {
        spotify("", expanded = "Publicité • 30 s")
        assertTrue(muted)
    }

    @Test fun adLabelledOnlyAsSpotifyIsStillMuted() {
        spotify("Some brand", artist = "Spotify")
        assertTrue(muted)
    }

    /** Podcast ads name the advertiser as artist (#63). */
    @Test fun adFromSpotifyOrAnotherAdvertiserIsMuted() {
        spotify("Podcast", artist = "Something from Spotify")
        assertTrue(muted)
        spotify("Song", "Artist")
        advance()
        assertFalse(muted)
        spotify("Werbung von Gerolsteiner", playlist = "Werbung von Gerolsteiner")
        assertTrue(muted)
    }

    @Test fun artistInCapitalsIsMuted() {
        spotify("Some brand", artist = "SPOTIFY")
        assertTrue(muted)
    }

    /** Seen on a phone with Android 17 and Spotify 9.2.10. */
    @Test fun numberedAdIsMuted() {
        spotify("Android", artist = "Advertisement • 2 of 3")
        assertTrue(muted)
    }

    @Test fun soundReturnsWhenSpotifyGoesQuietAfterAnAd() {
        spotify("Advertisement")
        advance(120_000)
        spotify("Advertisement")
        advance(179_000)
        assertTrue("a long ad break stays muted", muted)
        advance(2_000)
        assertFalse(muted)
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun adNamedOnlyByThePlayerIsMuted() {
        PlayerSession.title = "Advertisement"
        spotify("", session = true)
        assertTrue(muted)
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun playerTitleIsIgnoredForSongsPausedOrOtherApps() {
        PlayerSession.title = "Advertisement Song"
        spotify("", session = true)
        assertFalse(muted)
        PlayerSession.title = "Advertisement"
        spotify("Song", session = true)
        assertFalse(muted)
        PlayerSession.owner = "other.player"
        spotify("", session = true)
        assertFalse(muted)
        PlayerSession.owner = "com.spotify.music"
        PlayerSession.state = PlaybackState.STATE_PAUSED
        spotify("", session = true)
        assertFalse(muted)
    }

    /** What the player reports about the current track. */
    @Implements(MediaController::class)
    class PlayerSession {
        @Implementation fun getPackageName(): String = owner
        @Implementation fun getPlaybackState(): PlaybackState =
            PlaybackState.Builder().setState(state, 0, 1f).build()
        @Implementation fun getMetadata(): MediaMetadata =
            MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).build()

        companion object {
            var title: String? = null
            var owner = ""
            var state = 0
        }
    }
}
