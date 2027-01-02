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
    private val playerSession by lazy { MediaSession(listener, "player") }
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
        PlayerSession.artist = null
        PlayerSession.callback = null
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
            Notification.EXTRA_MEDIA_SESSION, playerSession.sessionToken)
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

    private fun player(title: String, artist: String, state: Int = PlaybackState.STATE_PLAYING) {
        PlayerSession.title = title
        PlayerSession.artist = artist
        PlayerSession.state = state
        PlayerSession.callback?.onMetadataChanged(null)
    }

    /** Seen on a phone: the song started, but Android dropped Spotify's last notification update. */
    @Test @Config(shadows = [PlayerSession::class])
    fun soundReturnsWhenTheSongUpdateIsDropped() {
        player("Spotify", "Advertisement • 2 of 2")
        spotify("Brand", "Advertisement • 2 of 2", session = true)
        assertTrue(muted)
        player("Song", "Artist")
        spotify("Brand", "Advertisement • 2 of 2", session = true)
        advance()
        assertFalse(muted)
        spotify("Brand", "Advertisement • 2 of 2", session = true)
        assertFalse("the old ad text must not mute the song", muted)
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun adIsMutedWhenItsUpdateIsDropped() {
        player("Song", "Artist")
        spotify("Song", "Artist", session = true)
        player("Spotify", "Advertisement • 1 of 2")
        assertTrue(muted)
        spotify("Song", "Artist", session = true)
        advance()
        assertTrue("the old song text must not unmute the ad", muted)
        player("Spotify", "Advertisement • 2 of 2")
        advance()
        assertTrue(muted)
        player("Next song", "Artist")
        advance()
        assertFalse(muted)
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun sameAdIsMutedAgainInTheNextBreak() {
        repeat(2) {
            player("Spotify", "Advertisement")
            spotify("Brand", "Advertisement", session = true)
            assertTrue(muted)
            player("Song", "Artist")
            advance()
            assertFalse(muted)
        }
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun adNamedOnlyByTheNotificationStaysMuted() {
        player("Brand", "Brand")
        spotify("Brand", "Advertisement", session = true)
        player("Brand", "Brand")
        advance()
        assertTrue(muted)
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun playerIsIgnoredWhenTheAppIsOff() {
        player("Song", "Artist")
        spotify("Song", "Artist", session = true)
        Preference(listener).setEnabled(false)
        player("Spotify", "Advertisement")
        assertFalse(muted)
    }

    /** The phone kills the app without any callback, then starts it again. */
    private fun restartAfterKill(showing: StatusBarNotification) =
        Robolectric.buildService(NotificationListener::class.java).create().get().also {
            shadowOf(it).addActiveNotification(showing)
            it.onListenerConnected()
        }

    private fun playerShows(title: String, artist: String) {
        PlayerSession.title = title
        PlayerSession.artist = artist
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun soundReturnsAfterARestartWhenTheNotificationStillShowsTheAd() {
        playerShows("Brand", "Advertisement")
        val ad = spotify("Brand", "Advertisement", session = true)
        assertTrue(muted)
        playerShows("Song", "Artist")
        val restarted = restartAfterKill(ad)
        advance()
        assertFalse(muted)
        // Android sends the late notification again, the song is still playing.
        restarted.onNotificationPosted(ad)
        advance()
        assertFalse(muted)
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun adStaysMutedAfterARestart() {
        playerShows("Brand", "Advertisement")
        val ad = spotify("Brand", "Advertisement", session = true)
        restartAfterKill(ad)
        advance()
        assertTrue(muted)
        playerShows("Song", "Artist")
        PlayerSession.callback!!.onMetadataChanged(null)
        advance()
        assertFalse(muted)
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun adThatThePlayerDoesNotNameStaysMutedAfterARestart() {
        playerShows("Brand", "")
        val ad = spotify("Brand", "Advertisement", session = true)
        restartAfterKill(ad)
        advance()
        assertTrue(muted)
    }

    @Test @Config(shadows = [PlayerSession::class])
    fun nextAdIsMutedAfterALateNotificationWasIgnored() {
        playerShows("Song", "Artist")
        val restarted = restartAfterKill(spotify("Brand", "Advertisement", session = true))
        advance()
        assertFalse(muted)
        playerShows("Brand", "Advertisement")
        PlayerSession.callback!!.onMetadataChanged(null)
        assertTrue(muted)
        assertNotNull(restarted)
    }

    @Test fun onlyAnAdLabelAsArtistCounts() {
        val words = listOf("Advertisement", "Spotify")
        assertTrue(isAdLabel(words, listOf("Advertisement • 1 of 2")))
        assertTrue(isAdLabel(words, listOf(null, "advertisement")))
        assertFalse(isAdLabel(words, listOf("The Advertisement Band", "Spotify", null)))
    }

    /** What the player reports about the current track. */
    @Implements(MediaController::class)
    class PlayerSession {
        @Implementation fun getPackageName(): String = owner
        @Implementation fun getPlaybackState(): PlaybackState =
            PlaybackState.Builder().setState(state, 0, 1f).build()
        @Implementation fun getMetadata(): MediaMetadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, artist).build()
        @Implementation fun registerCallback(callback: MediaController.Callback, handler: android.os.Handler?) {
            PlayerSession.callback = callback
        }
        @Implementation fun unregisterCallback(callback: MediaController.Callback) {
            PlayerSession.callback = null
        }

        companion object {
            var title: String? = null
            var artist: String? = null
            var callback: MediaController.Callback? = null
            var owner = ""
            var state = 0
        }
    }
}
