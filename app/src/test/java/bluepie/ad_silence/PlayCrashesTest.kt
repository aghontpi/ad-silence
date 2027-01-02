package bluepie.ad_silence

import android.content.Intent
import android.service.notification.NotificationListenerService
import android.view.View
import android.widget.Button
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowNotificationListenerService
import org.robolectric.shadows.ShadowToast

/** Android refuses to unbind a listener that is not connected, as in the crash reports of v0.8.1. */
@Implements(NotificationListenerService::class)
class NotConnectedListener : ShadowNotificationListenerService() {
    @Implementation(minSdk = 24)
    override fun requestUnbind() {
        asked++
        throw SecurityException("Disallowed call from unknown notification listener")
    }

    companion object { var asked = 0 }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [NotConnectedListener::class])
class PlayCrashesTest {
    private val app = RuntimeEnvironment.getApplication()
    private val settings = Preference(app)
    private val service = Robolectric.buildService(NotificationListener::class.java)

    @Before fun reset() {
        NotConnectedListener.asked = 0
        settings.setEnabled(true)
    }

    @After fun restore() = settings.setEnabled(true)

    @Test fun turningOffWithoutAConnectionStopsTheService() {
        val listener = service.create().get()
        settings.setEnabled(false)
        listener.onStartCommand(Intent("STOP_SERVICE"), 0, 1)
        assertEquals(1, NotConnectedListener.asked)
        assertTrue(shadowOf(listener).isStoppedBySelf)
        assertFalse(ListenerHealth.connected)
        service.destroy()
    }

    @Test fun turningOffFromQuickSettingsOrTheWidgetDoesNotCrash() {
        val listener = service.create().get()
        turnMuting(app, false, "Test")
        assertEquals(1, NotConnectedListener.asked)
        assertTrue(shadowOf(listener).isStoppedBySelf)
        assertFalse(settings.isEnabled())
        service.destroy()
    }

    @Test fun linksWithoutABrowserShowAMessage() {
        shadowOf(app).checkActivities(true)
        val screen = Robolectric.buildActivity(AdSilenceActivity::class.java).setup()
        screen.get().findViewById<View>(R.id.about_btn).performClick()
        val about = ShadowAlertDialog.getLatestAlertDialog()
        for (button in listOf(R.id.github_button, R.id.report_issue_btn)) {
            ShadowToast.reset()
            about.findViewById<Button>(button).performClick()
            assertEquals(app.getString(R.string.no_browser), ShadowToast.getTextOfLatestToast())
            assertTrue(about.isShowing)
        }
        screen.pause().stop().destroy()
    }
}
