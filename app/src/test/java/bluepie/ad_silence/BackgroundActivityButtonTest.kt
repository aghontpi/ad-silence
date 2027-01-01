package bluepie.ad_silence

import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.View
import android.widget.Button
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackgroundActivityButtonTest {
    private val maker = Build.MANUFACTURER
    private val screen = Robolectric.buildActivity(AdSilenceActivity::class.java)

    private fun open(manufacturer: String = maker): AdSilenceActivity {
        ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", manufacturer)
        return screen.setup().get()
    }

    private fun press(activity: AdSilenceActivity, button: Int) {
        activity.findViewById<Button>(R.id.background_activity_btn).performClick()
        ShadowDialog.getLatestDialog().findViewById<Button>(button).performClick()
    }

    private val app = org.robolectric.RuntimeEnvironment.getApplication()

    @org.junit.Before fun grantAccess() {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners",
            "${app.packageName}/${NotificationListener::class.java.name}")
    }

    @After fun reset() = ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", maker)

    @Test fun buttonIsThereOnEveryPhone() {
        listOf("OnePlus", "Google", "samsung", "Xiaomi").forEach {
            ReflectionHelpers.setStaticField(Build::class.java, "MANUFACTURER", it)
            val activity = Robolectric.buildActivity(AdSilenceActivity::class.java).setup().get()
            val button = activity.findViewById<View>(R.id.background_activity_btn)
            assertEquals(it, View.VISIBLE, button.visibility)
            assertEquals(it, View.VISIBLE, (button.parent as View).visibility)
        }
    }

    @Test fun hiddenUntilNotificationAccessIsGranted() {
        Settings.Secure.putString(app.contentResolver, "enabled_notification_listeners", "")
        assertEquals(View.GONE, open().findViewById<View>(R.id.background_activity_container).visibility)
    }

    @Test fun opensTheInfoPageOfThisApp() {
        val activity = open()
        press(activity, R.id.btn_open_settings)
        val intent: Intent = shadowOf(activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:" + activity.packageName, intent.dataString)
        assertFalse(ShadowDialog.getLatestDialog().isShowing)
    }

    @Test fun cancelOpensNothing() {
        val activity = open()
        press(activity, R.id.btn_cancel)
        assertNull(shadowOf(activity).nextStartedActivity)
        assertFalse(ShadowDialog.getLatestDialog().isShowing)
    }

    @Test fun tellsTheUserWhereToGoWhenThePageIsMissing() {
        val activity = open()
        shadowOf(activity.application).checkActivities(true)
        press(activity, R.id.btn_open_settings)
        assertEquals(activity.getString(R.string.background_activity_open_failed), ShadowToast.getTextOfLatestToast())
    }
}
