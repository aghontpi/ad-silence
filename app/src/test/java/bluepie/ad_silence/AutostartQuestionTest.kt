package bluepie.ad_silence

import android.os.Build
import android.os.Looper
import android.provider.Settings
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** Xiaomi, Redmi and Poco phones were asked to turn on autostart again and again (#349). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutostartQuestionTest {
    private val maker = Build.MANUFACTURER
    private val app = RuntimeEnvironment.getApplication()

    @Before fun poco() {
        phone("Poco")
        NotificationListener.instance = null
        Preference(app).setEnabled(true)
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners",
            "${app.packageName}/${NotificationListener::class.java.name}")
    }

    @After fun reset() {
        phone(maker)
        NotificationListener.instance = null
    }

    private fun phone(name: String) = ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", name)

    private fun open(): ActivityController<AdSilenceActivity> {
        ShadowDialog.reset()
        return Robolectric.buildActivity(AdSilenceActivity::class.java).setup()
    }

    private fun advance(ms: Long = 5_000) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private val asked get() = ShadowDialog.getLatestDialog()?.isShowing == true

    private fun press(button: Int) = ShadowDialog.getLatestDialog().findViewById<Button>(button).performClick()

    @Test fun asksWhenTheAppIsNotRunningInTheBackground() {
        open()
        advance()
        assertTrue(asked)
    }

    @Test fun doesNotAskWhileAndroidIsStillConnectingTheApp() {
        open()
        advance(1_000)
        assertFalse(asked)
        NotificationListener.instance = Robolectric.buildService(NotificationListener::class.java).get()
        advance()
        assertFalse(asked)
    }

    @Test fun neverAsksAgainAfterIgnore() {
        open()
        advance()
        press(R.id.btn_cancel)
        val activity = open().get()
        advance()
        assertFalse(asked)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.miui_autostart_btn).visibility)
    }

    @Test fun neverAsksAgainAfterOpeningTheSettings() {
        val screen = open()
        advance()
        press(R.id.btn_delete)
        assertEquals("com.miui.securitycenter", shadowOf(screen.get()).nextStartedActivity.component?.packageName)
        screen.pause().resume()
        advance()
        open()
        advance()
        assertFalse(asked)
    }

    @Test fun neverAsksAfterUsingTheButtonOnTheHomeScreen() {
        open().get().findViewById<Button>(R.id.miui_autostart_btn).performClick()
        open()
        advance()
        assertFalse(asked)
    }

    @Test fun asksAgainWhenTheSettingsPageDidNotOpen() {
        shadowOf(app).checkActivities(true)
        open()
        advance()
        press(R.id.btn_delete)
        open()
        advance()
        assertTrue(asked)
    }

    @Test fun doesNotAskAfterLeavingTheApp() {
        open().pause()
        advance()
        assertFalse(asked)
    }

    @Test fun otherPhonesAreNeverAsked() {
        phone("OnePlus")
        open()
        advance()
        assertFalse(asked)
    }
}
