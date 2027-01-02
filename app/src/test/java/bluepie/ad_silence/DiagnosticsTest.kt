package bluepie.ad_silence

import android.app.Notification
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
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

/** Diagnostics says what was decided and why, and the home screen shows if the app is listening. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [IgnoringAudio::class])
class DiagnosticsTest {
    private val service = Robolectric.buildService(NotificationListener::class.java)
    private val screen = Robolectric.buildActivity(AdSilenceActivity::class.java)
    private lateinit var listener: NotificationListener
    private lateinit var audio: AudioManager
    private val stream = AudioManager.STREAM_MUSIC
    private val reasons get() = listener.diagnostics.reasons

    @Before fun create() {
        IgnoringAudio.ignore = 0
        IgnoringAudio.refuseMute = false
        listener = service.create().get()
        Settings.Secure.putString(listener.contentResolver, "enabled_notification_listeners",
            "${listener.packageName}/${NotificationListener::class.java.name}")
        Preference(listener).apply {
            setEnabled(true)
            setCastingMuteEnabled(false)
            setNotificationEnabled(false)
            setAppConfigured(SupportedApps.SPOTIFY, true)
        }
        audio = listener.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(stream, 3, 0)
    }

    @After fun destroy() {
        IgnoringAudio.ignore = 0
        service.destroy()
    }

    private fun post(title: String, pkg: String = "com.spotify.music", alarm: Boolean = false) {
        val notification = Notification.Builder(listener, "music").setContentTitle(title).build()
        if (alarm) {
            notification.category = Notification.CATEGORY_ALARM
            notification.flags = notification.flags or Notification.FLAG_INSISTENT
        }
        listener.onNotificationPosted(StatusBarNotification(pkg, pkg, if (alarm) 2 else 1,
            null, 1000, 1, 0, notification, Process.myUserHandle(), 0L))
    }

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun aNormalAdIsExplainedFromStartToEnd() {
        post("Song")
        post("Advertisement")
        post("Song")
        advance(600)
        assertEquals(listOf(R.string.diag_release, R.string.diag_playing, R.string.diag_muted,
            R.string.diag_match, R.string.diag_playing), reasons)
    }

    @Test fun reasonsForNotMutingAreShown() {
        Preference(listener).setAppConfigured(SupportedApps.SPOTIFY, false)
        post("Advertisement")
        assertEquals(R.string.diag_disabled, listener.diagnostics.lastReason)
        Preference(listener).setAppConfigured(SupportedApps.SPOTIFY, true)
        post("Wake up", "com.android.deskclock", alarm = true)
        post("Advertisement")
        assertEquals(R.string.diag_alarm, listener.diagnostics.lastReason)
        assertFalse(audio.isStreamMute(stream))
    }

    @Test fun otherAppsAreNeverListed() {
        post("Advertisement", "com.example.bank")
        assertEquals(emptyList<Int>(), reasons)
    }

    @Test fun soundThatWasAlreadyOffIsListedOnce() {
        Preference(listener).setForceMuteNoCheckEnabled(false)
        audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
        repeat(30) { post("Advertisement") }
        assertEquals(1, reasons.count { it == R.string.diag_skip })
        assertTrue(reasons.size <= 3)
    }

    @Test fun aPhoneThatIgnoresTheMuteIsReported() {
        IgnoringAudio.ignore = 1000
        post("Advertisement")
        advance(60_000)
        assertTrue(R.string.diag_blocked in reasons)
    }

    @Test fun anExpiredAdIsReported() {
        post("Advertisement")
        advance(181_000)
        assertEquals(listOf(R.string.diag_release, R.string.diag_timeout, R.string.diag_muted,
            R.string.diag_match), reasons)
    }

    @Test fun normalPlaybackCannotPushAnAdOut() {
        val diagnostics = Diagnostics()
        diagnostics.record(R.string.diag_match, "a")
        repeat(100) { diagnostics.record(R.string.diag_playing, if (it % 2 == 0) "a" else "b") }
        assertEquals(20, diagnostics.reasons.size)
        assertEquals(R.string.diag_match, diagnostics.reasons.last())
    }

    @Test fun theCopiedReportHasNoSongTitles() {
        listener.onListenerConnected()
        screen.setup()
        post("My Secret Song")
        post("Advertisement")
        screen.get().findViewById<Button>(R.id.diagnostics).performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        dialog.findViewById<Button>(R.id.btn_cancel).performClick()
        val report = (listener.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .primaryClip!!.getItemAt(0).text.toString()
        assertTrue(report, report.contains(listener.getString(R.string.diag_muted)))
        assertTrue(report, report.contains(listener.getString(R.string.listener_ready)))
        assertFalse(report, report.contains("Secret") || report.contains("Advertisement"))
        assertTrue("copying keeps the dialog open", dialog.isShowing)
        dialog.dismiss()
        screen.pause().stop().destroy()
    }

    @Test fun homeScreenOffersReconnectOnlyWhenTheConnectionDoesNotCome() {
        listener.onListenerConnected()
        val home = screen.setup().get()
        val status = home.findViewById<TextView>(R.id.status_subtitle)
        val reconnect = home.findViewById<View>(R.id.reconnect)
        assertEquals(home.getString(R.string.listener_ready), status.text.toString())
        listener.onListenerDisconnected()
        assertEquals(home.getString(R.string.listener_waiting), status.text.toString())
        advance(1000)
        assertEquals("a short gap must not show the button", View.GONE, reconnect.visibility)
        advance(3000)
        assertEquals(View.VISIBLE, reconnect.visibility)
        listener.onListenerConnected()
        assertEquals(View.GONE, reconnect.visibility)
        home.findViewById<View>(R.id.status_toggle).performClick()
        assertEquals(home.getString(R.string.listener_disabled), status.text.toString())
        screen.pause().stop().destroy()
    }

    @Test fun debugLogRowsShowTheTitleAndOpenToTheSameDetails() {
        val home = screen.setup().get()
        val song = LogEntry("com.spotify.music", 1L, false, "Song", "Artist", "Playlist", "song artist")
        val adapter = LogAdapter(home, listOf(song, song.copy(isAd = true), song.copy(title = "", text = "", subText = "")))
        val parent = FrameLayout(home) as ViewGroup
        fun text(row: View, id: Int) = row.findViewById<TextView>(id).text.toString()
        var row = adapter.getView(0, null, parent)
        assertEquals("Song", text(row, R.id.log_headline))
        assertEquals(home.getString(R.string.log_not_ad), text(row, R.id.status_text))
        assertEquals(View.GONE, row.findViewById<View>(R.id.log_details).visibility)
        song.isExpanded = true
        row = adapter.getView(0, row, parent)
        assertEquals(View.VISIBLE, row.findViewById<View>(R.id.log_details).visibility)
        assertEquals("Title: Song\nText: Artist\nSubText: Playlist\nChecked Text: song artist",
            text(row, R.id.log_details))
        row = adapter.getView(1, row, parent)
        assertEquals(home.getString(R.string.diag_match), text(row, R.id.status_text))
        row = adapter.getView(2, row, parent)
        assertEquals(home.getString(R.string.log_empty), text(row, R.id.log_headline))
        screen.pause().stop().destroy()
    }
}
