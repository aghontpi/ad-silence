package bluepie.ad_silence

import android.graphics.Rect
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

/** Everything stays reachable on small screens, and the app editor can be scrolled and saved. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp-mdpi")
class CompactDesignTest {
    private val controller = Robolectric.buildActivity(AdSilenceActivity::class.java)
    private val activity get() = controller.get()

    private fun access(granted: Boolean) = RuntimeEnvironment.getApplication().let {
        Settings.Secure.putString(it.contentResolver, "enabled_notification_listeners",
            if (granted) "${it.packageName}/${NotificationListener::class.java.name}" else "")
    }

    @Before fun open() {
        access(true)
        controller.setup()
    }

    @After fun close() {
        // Saved apps are cached in memory, other tests would see them.
        Preference(activity).removeCustomApp("com.spotify.music")
        controller.pause().stop().destroy()
    }

    private fun measure(view: View, width: Int, height: Int = 0) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, if (height > 0) View.MeasureSpec.EXACTLY else View.MeasureSpec.UNSPECIFIED))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    private fun ViewGroup.place(view: View) =
        Rect(0, 0, view.width, view.height).also { offsetDescendantRectToMyCoords(view, it) }

    private fun checkButtons() {
        val controls = activity.findViewById<ViewGroup>(R.id.app_controls_container)
        assertEquals(View.VISIBLE, controls.visibility)
        measure(controls, 264)
        val rows = listOf(R.id.select_apps_btn to R.id.pause, R.id.statistics to R.id.diagnostics,
            R.id.debug_log_btn to R.id.settings_btn,
            R.id.transfer to R.id.about_btn)
            .map { (left, right) -> listOf(left, right).map { controls.place(controls.findViewById<Button>(it)) } }
        for ((left, right) in rows) {
            assertTrue(left.height() >= 44 && left.left >= 0 && right.right <= controls.width)
            assertEquals(left.top, right.top)
            assertEquals(left.height(), right.height())
            assertTrue(left.right < right.left)
        }
        assertTrue(rows[0][0].bottom < rows[1][0].top && rows[1][0].bottom < rows[2][0].top &&
            rows[2][0].bottom < rows[3][0].top)
        val status = controls.place(controls.findViewById(R.id.status_toggle))
        val background = controls.place(controls.findViewById(R.id.background_activity_btn))
        assertTrue(background.top >= status.bottom && background.bottom < rows[0][0].top)
    }

    @Test fun buttonsFitOnANarrowScreen() = checkButtons()

    @Test @Config(qualifiers = "it-rIT-w320dp-h640dp-mdpi")
    fun buttonsFitInItalian() = checkButtons()

    @Test fun grantButtonIsOnlyThereUntilAccessIsGranted() {
        val ids = listOf(R.id.grant_permission, R.id.permission_issue_info, R.id.access_intro)
        ids.forEach { assertEquals(View.GONE, activity.findViewById<View>(it).visibility) }
        access(false)
        controller.pause().resume()
        ids.forEach { assertEquals(View.VISIBLE, activity.findViewById<View>(it).visibility) }
        assertEquals(activity.getString(R.string.grant_permission_button),
            activity.findViewById<Button>(R.id.grant_permission).text.toString())
        assertEquals(View.GONE, activity.findViewById<View>(R.id.app_controls_container).visibility)
    }

    private fun openSpotifyEditor() = run {
        activity.findViewById<Button>(R.id.select_apps_btn).performClick()
        ShadowAlertDialog.getLatestAlertDialog().findViewById<View>(R.id.spotify_edit_btn).performClick()
        ShadowAlertDialog.getLatestAlertDialog()
    }

    @Test fun swipingOnKeywordsScrollsTheEditor() {
        val dialog = openSpotifyEditor()
        val scroll = dialog.findViewById<ScrollView>(R.id.sv_content)
        val keywords = dialog.findViewById<EditText>(R.id.et_keywords)
        measure(scroll, 308, 320)
        // Leave only the top of the keywords box visible, as on a short screen.
        measure(scroll, 308, scroll.place(keywords).top + 80)
        val box = scroll.place(keywords)
        val start = SystemClock.uptimeMillis()
        fun touch(action: Int, y: Float, step: Int) =
            MotionEvent.obtain(start, start + step * 20L, action, box.centerX().toFloat(), y, 0).let {
                scroll.dispatchTouchEvent(it)
                it.recycle()
            }
        val y = box.top + 70f
        touch(MotionEvent.ACTION_DOWN, y, 0)
        for (step in 1..10) touch(MotionEvent.ACTION_MOVE, y - step * 15, step)
        touch(MotionEvent.ACTION_UP, y - 150, 11)
        assertTrue("The form did not scroll", scroll.scrollY > 0)
    }

    @Test fun saveStaysAboveTheKeyboard() {
        val dialog = openSpotifyEditor()
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            dialog.window!!.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
        var parent = dialog.findViewById<View>(R.id.btn_save).parent
        while (parent is View) {
            assertFalse("Save must stay outside the scrolling form", parent is ScrollView)
            parent = parent.parent
        }
    }

    @Test fun editorStillSavesBothDelays() {
        val dialog = openSpotifyEditor()
        dialog.findViewById<EditText>(R.id.et_mute_delay).setText("5000")
        dialog.findViewById<EditText>(R.id.et_unmute_delay).setText("300")
        dialog.findViewById<Button>(R.id.btn_save).performClick()
        val saved = Preference(activity).getCustomApps().single { it.packageName == "com.spotify.music" }
        assertEquals(5000L, saved.muteDelay)
        assertEquals(300L, saved.unmuteDelay)
    }

    @Test fun sharedPopUpShowsChoicesAndClosesAfterOne() {
        var picked = ""
        val dialog = activity.showPlainDialog(R.string.settings, "Message",
            listOf("One" to { picked = "One" }, "Two" to { picked = "Two" }))
        assertEquals("Message", dialog.findViewById<TextView>(R.id.tv_dialog_message).text.toString())
        assertEquals(View.GONE, dialog.findViewById<View>(R.id.btn_primary).visibility)
        dialog.findViewById<ViewGroup>(R.id.dialog_choices).getChildAt(1).performClick()
        assertEquals("Two", picked)
        assertFalse(dialog.isShowing)
    }
}
