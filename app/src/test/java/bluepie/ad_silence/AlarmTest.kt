package bluepie.ad_silence

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
import java.time.Duration

/** Spotify can be the sound of a Google Clock alarm, and an ad must not silence it (#361). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlarmTest {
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
    }

    @After fun destroy() {
        service.destroy()
    }

    private fun spotify(title: String) =
        post("com.spotify.music", 1, Notification.Builder(listener, "music").setContentTitle(title).build())

    /** Google Clock marks a ringing alarm with the alarm category and a full-screen intent. */
    private fun clock(ringing: Boolean, id: Int = 2, insistent: Boolean = false): StatusBarNotification {
        val builder = Notification.Builder(listener, "alarm").setContentTitle("Alarm")
            .setCategory(Notification.CATEGORY_ALARM)
        if (ringing && !insistent) builder.setFullScreenIntent(
            PendingIntent.getActivity(listener, 0, Intent(), PendingIntent.FLAG_IMMUTABLE), true)
        val notification = builder.build()
        if (insistent) notification.flags = notification.flags or Notification.FLAG_INSISTENT
        return post("com.google.android.deskclock", id, notification)
    }

    private fun post(pkg: String, id: Int, notification: Notification) =
        StatusBarNotification(pkg, pkg, id, null, 1000, 1, 0, notification, Process.myUserHandle(), 0L)
            .also(listener::onNotificationPosted)

    private fun advance() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))

    @Test fun adThatStartsDuringAnAlarmIsNotMuted() {
        clock(ringing = true)
        spotify("Advertisement")
        assertFalse(muted)
    }

    @Test fun alarmThatStartsDuringAnAdRestoresSoundAtOnce() {
        spotify("Advertisement")
        assertTrue(muted)
        clock(ringing = true)
        assertFalse(muted)
    }

    @Test fun repeatingAlarmSoundAlsoCountsAsRinging() {
        clock(ringing = true, insistent = true)
        spotify("Advertisement")
        assertFalse(muted)
    }

    @Test fun adsAreMutedAgainAfterTheAlarmIsDismissed() {
        val alarm = clock(ringing = true)
        spotify("Advertisement")
        listener.onNotificationRemoved(alarm)
        spotify("Advertisement")
        assertTrue(muted)
        spotify("Song")
        advance()
        assertFalse(muted)
    }

    @Test fun adsAreMutedAgainOnceTheAlarmIsSnoozed() {
        clock(ringing = true)
        clock(ringing = false)
        spotify("Advertisement")
        assertTrue(muted)
    }

    @Test fun secondAlarmKeepsSoundOnAfterTheFirstIsDismissed() {
        val first = clock(ringing = true)
        clock(ringing = true, id = 3)
        listener.onNotificationRemoved(first)
        spotify("Advertisement")
        assertFalse(muted)
    }

    /** Guards normal use: an upcoming-alarm reminder must not switch ad muting off. */
    @Test fun upcomingAlarmReminderDoesNotStopAdMuting() {
        clock(ringing = false)
        spotify("Advertisement")
        assertTrue(muted)
    }
}
