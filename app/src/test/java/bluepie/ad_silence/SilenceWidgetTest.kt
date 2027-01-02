package bluepie.ad_silence

import android.app.Notification
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.view.View
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The widget shows the real status, and its button does what it says. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SilenceWidgetTest {
    private val app = RuntimeEnvironment.getApplication()
    private val settings = Preference(app)
    private val pause = MutePause(settings)
    private val service = Robolectric.buildService(NotificationListener::class.java)
    private lateinit var listener: NotificationListener
    private val widgets = shadowOf(AppWidgetManager.getInstance(app))
    private var id = 0

    private fun access(granted: Boolean) = Settings.Secure.putString(app.contentResolver,
        "enabled_notification_listeners",
        if (granted) "${app.packageName}/${NotificationListener::class.java.name}" else "")

    @Before fun create() {
        access(true)
        settings.setEnabled(true)
        settings.setCastingMuteEnabled(false)
        settings.setNotificationEnabled(false)
        settings.setAppConfigured(SupportedApps.SPOTIFY, true)
        listener = service.create().get()
        listener.onListenerConnected()
        id = widgets.createWidget(SilenceWidget::class.java, R.layout.silence_widget)
    }

    @After fun destroy() {
        pause.set(0)
        if (NotificationListener.instance != null) service.destroy()
    }

    private fun shown(view: Int) = widgets.getViewFor(id).findViewById<TextView>(view).text.toString()

    private fun check(status: Int, button: Int) {
        assertEquals(app.getString(status), shown(R.id.widget_status))
        assertEquals(app.getString(button), shown(R.id.widget_action))
    }

    private fun tap() {
        val before = shadowOf(app).broadcastIntents.size
        widgets.getViewFor(id).findViewById<View>(R.id.widget_action).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        // Robolectric records the broadcast but does not start the receiver from the manifest.
        shadowOf(app).broadcastIntents.drop(before).forEach {
            assertEquals(SilenceWidget::class.java.name, it.component!!.className)
            SilenceWidget().onReceive(app, it)
        }
    }

    private fun send(action: String) = SilenceWidget().onReceive(app, Intent(app, SilenceWidget::class.java).setAction(action))

    @Test fun theButtonTurnsMutingOffAndOn() {
        check(R.string.listener_ready, R.string.widget_disable)
        tap()
        assertFalse(settings.isEnabled())
        check(R.string.listener_disabled, R.string.widget_enable)
        tap()
        assertTrue(settings.isEnabled())
        listener.onListenerConnected()
        check(R.string.listener_ready, R.string.widget_disable)
    }

    @Test fun turningOffDuringAnAdBringsTheSoundBack() {
        val audio = listener.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        listener.onNotificationPosted(StatusBarNotification("com.spotify.music", "com.spotify.music", 1, null,
            1000, 1, 0, Notification.Builder(listener, "music").setContentTitle("Advertisement").build(),
            Process.myUserHandle(), 0L))
        assertTrue(audio.isStreamMute(AudioManager.STREAM_MUSIC))
        tap()
        assertFalse(audio.isStreamMute(AudioManager.STREAM_MUSIC))
    }

    @Test fun aPauseIsShownAndCanBeEnded() {
        pause.set(5)
        check(R.string.paused, R.string.widget_resume)
        tap()
        assertFalse(pause.active)
        assertTrue(settings.isEnabled())
        check(R.string.listener_ready, R.string.widget_disable)
        pause.set(5)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(6))
        check(R.string.listener_ready, R.string.widget_disable)
    }

    @Test fun anOutdatedButtonNeverDoesTheOpposite() {
        // The pause ended while the app was not running, the widget still says Resume.
        send(SilenceWidget.RESUME)
        assertTrue(settings.isEnabled())
        send(SilenceWidget.TURN_ON)
        assertTrue(settings.isEnabled())
        send(SilenceWidget.TURN_OFF)
        send(SilenceWidget.TURN_OFF)
        assertFalse(settings.isEnabled())
    }

    @Test fun withoutAccessItOpensTheApp() {
        access(false)
        SilenceWidget.refresh(app)
        check(R.string.app_status_permission_not_granted, R.string.widget_open)
        send(SilenceWidget.TURN_OFF)
        assertTrue("nothing is switched without access", settings.isEnabled())
        tap()
        assertEquals(AdSilenceActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
    }

    @Test fun itFollowsTheAppAndTheConnection() {
        listener.onListenerDisconnected()
        check(R.string.listener_waiting, R.string.widget_disable)
        listener.onListenerConnected()
        check(R.string.listener_ready, R.string.widget_disable)
        val screen = Robolectric.buildActivity(AdSilenceActivity::class.java).setup()
        screen.get().findViewById<View>(R.id.status_toggle).performClick()
        check(R.string.listener_disabled, R.string.widget_enable)
        screen.pause().stop().destroy()
    }
}
