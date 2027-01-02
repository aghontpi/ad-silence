package bluepie.ad_silence

import android.app.Notification
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import android.os.Process
import android.service.notification.StatusBarNotification
import android.widget.Button
import android.widget.TextView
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

/** Counts only ads that were really silent, each one once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [IgnoringAudio::class])
class MuteStatisticsTest {
    private val service = Robolectric.buildService(NotificationListener::class.java)
    private lateinit var listener: NotificationListener
    private lateinit var audio: AudioManager
    private val saved get() = MuteStatistics(listener)

    @Before fun create() {
        IgnoringAudio.ignore = 0
        IgnoringAudio.refuseMute = false
        listener = service.create().get()
        Preference(listener).apply {
            setEnabled(true)
            setCastingMuteEnabled(false)
            setNotificationEnabled(false)
            setAppConfigured(SupportedApps.SPOTIFY, true)
        }
        audio = listener.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        listener.statistics.reset()
    }

    @After fun destroy() {
        IgnoringAudio.ignore = 0
        MutePause(Preference(listener)).set(0)
        service.destroy()
    }

    private fun post(title: String, to: NotificationListener = listener) = to.onNotificationPosted(
        StatusBarNotification("com.spotify.music", "com.spotify.music", 1, null, 1000, 1, 0,
            Notification.Builder(listener, "music").setContentTitle(title).build(), Process.myUserHandle(), 0L))

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** One ad of 30 seconds, and the song after it. The sound comes back after Spotify's unmute delay. */
    private fun adBreak(vararg ads: String = arrayOf("Advertisement")) {
        ads.forEach {
            post(it)
            advance(30_000L / ads.size)
        }
        post("Song")
        advance(600)
    }

    @Test fun adBreaksAndTheirTimeAreAddedUp() {
        adBreak()
        adBreak()
        assertEquals(2L, saved.count)
        assertTrue("${saved.duration}", saved.duration in 60_000L..62_000L)
    }

    @Test fun adsOneAfterAnotherAreOneBreak() {
        adBreak("Advertisement • 1 of 2", "Advertisement • 2 of 2")
        assertEquals(1L, saved.count)
    }

    @Test fun anAdThatIsStillPlayingIsShownButNotSavedYet() {
        post("Advertisement")
        advance(10_000)
        assertEquals(1L, listener.statistics.count)
        assertTrue(listener.statistics.duration >= 10_000)
        assertEquals(0L, saved.count)
    }

    @Test fun anAdIsCountedOnceWhenThePhoneRestartsTheApp() {
        post("Advertisement")
        advance(5_000)
        // Killed without any callback, and started again while the ad still plays.
        val again = Robolectric.buildService(NotificationListener::class.java).create().get()
        post("Advertisement", again)
        advance(5_000)
        post("Song", again)
        advance(600)
        assertFalse(audio.isStreamMute(AudioManager.STREAM_MUSIC))
        assertEquals(1L, saved.count)
    }

    @Test fun aMuteThePhoneIgnoredIsNotCounted() {
        IgnoringAudio.ignore = Int.MAX_VALUE
        adBreak()
        assertEquals(0L, saved.count)
        assertEquals(0L, saved.duration)
    }

    @Test fun aMuteThatWorksOnTheSecondTryIsCounted() {
        IgnoringAudio.ignore = 3
        adBreak()
        assertEquals(1L, saved.count)
    }

    @Test fun soundThatWasAlreadyOffIsNotCounted() {
        Preference(listener).setForceMuteNoCheckEnabled(false)
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
        adBreak()
        assertEquals(0L, saved.count)
    }

    @Test fun songsAndPausesAreNotCounted() {
        post("Song")
        MutePause(Preference(listener)).set(5)
        adBreak()
        assertEquals(0L, saved.count)
    }

    @Test fun theScreenShowsTheTotalsAndAsksBeforeClearing() {
        adBreak()
        val screen = Robolectric.buildActivity(AdSilenceActivity::class.java).setup()
        screen.get().findViewById<Button>(R.id.statistics).performClick()
        fun dialog() = ShadowAlertDialog.getLatestAlertDialog()
        assertEquals(listener.getString(R.string.totals, 1, "00:30"),
            dialog().findViewById<TextView>(R.id.tv_dialog_message).text.toString())
        dialog().findViewById<Button>(R.id.btn_cancel).performClick()
        assertEquals(1L, saved.count)
        dialog().findViewById<Button>(R.id.btn_primary).performClick()
        assertEquals(0L, saved.count)
        assertEquals(0L, saved.duration)
        screen.pause().stop().destroy()
    }
}
