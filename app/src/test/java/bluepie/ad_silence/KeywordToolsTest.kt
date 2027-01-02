package bluepie.ad_silence

import android.app.AlertDialog
import android.app.Notification
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

/** Keywords can be tested before saving, and made from a Debug Log row. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KeywordToolsTest {
    private val spotify = "com.spotify.music"
    private val screen = Robolectric.buildActivity(AdSilenceActivity::class.java)
    private val activity get() = screen.get()
    private lateinit var settings: Preference

    @Before fun open() {
        screen.setup()
        settings = Preference(activity)
        clear()
        LogManager.clearLogs()
    }

    @After fun close() {
        clear()
        LogManager.clearLogs()
        screen.pause().stop().destroy()
    }

    private fun clear() = settings.getCustomApps().map { it.packageName }.forEach(settings::removeCustomApp)
    private fun latest(): AlertDialog = ShadowAlertDialog.getLatestAlertDialog()
    private fun AlertDialog.press(id: Int) = findViewById<Button>(id).performClick()
    private fun AlertDialog.type(id: Int, text: String) = findViewById<EditText>(id).setText(text)

    private fun editor(name: String = "Radio", pkg: String = "sample.radio", words: String = "Promo") = run {
        activity.findViewById<Button>(R.id.select_apps_btn).performClick()
        latest().press(R.id.btn_add_custom_app)
        latest().also {
            it.type(R.id.et_app_name, name)
            it.type(R.id.et_package_name, pkg)
            it.type(R.id.et_keywords, words)
        }
    }

    private fun AlertDialog.check(title: String = "", text: String = ""): String {
        type(R.id.sample_title, title)
        type(R.id.sample_text, text)
        press(R.id.btn_check)
        return findViewById<TextView>(R.id.sample_result).text.toString()
    }

    @Test fun testingUsesTheKeywordsInTheEditorWithoutSaving() {
        val editor = editor(words = "Promo, Spot")
        editor.press(R.id.try_keywords)
        val preview = latest()
        assertEquals(View.GONE, preview.findViewById<View>(R.id.sample_result).visibility)
        assertEquals(activity.getString(R.string.diag_match), preview.check(text = "a new promo"))
        assertEquals(activity.getString(R.string.diag_clean), preview.check(title = "Song"))
        preview.press(R.id.btn_cancel)
        assertTrue(editor.isShowing)
        assertTrue(settings.getCustomApps().isEmpty())
    }

    /** What the test says must be what happens with a real notification. */
    @Test fun testingGivesTheSameAnswerAsARealNotification() {
        val fields = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_BIG_TEXT)
        val samples = listOf("Advertisement", "advertisement", "Spotify", "My Spotify Mix", "Song", "Promo", "a promo here", "")
        val packages = listOf(R.string.accuradio_pkg_name, R.string.spotify_package_name, R.string.spotify_lite_package_name,
            R.string.tidal_package_name, R.string.pandora_package_name, R.string.liveOne_package_name,
            R.string.soundcloud_package_name, R.string.jio_saavn_pkg_name).map(activity::getString) + "sample.radio"
        val words = listOf("Advertisement", "Promo", "allow-keyword-empty")
        var ads = 0
        for (pkg in packages) {
            settings.addCustomApp(CustomApp(pkg, pkg, words))
            for (field in fields) for (sample in samples) {
                val app = AppNotification(activity, Notification().apply { extras.putCharSequence(field, sample) }, pkg)
                val real = NotificationParser(app).isAd()
                assertEquals("$pkg $field '$sample'", real, NotificationParser(app, words).isAd())
                if (real) ads++
            }
            clear()
        }
        assertTrue("$ads", ads in 50..250)
    }

    private fun holdFirstRow(): Boolean {
        activity.findViewById<Button>(R.id.debug_log_btn).performClick()
        val list = latest().findViewById<ListView>(R.id.log_list_view)
        return list.onItemLongClickListener.onItemLongClick(list, list.adapter.getView(0, null, list), 0, 0)
    }

    private fun choices() = latest().findViewById<ViewGroup>(R.id.dialog_choices).let { list ->
        (0 until list.childCount).map { list.getChildAt(it) as Button }
    }

    @Test fun holdingARowAddsItsTextAsAKeyword() {
        LogManager.addLog(LogEntry(spotify, 1, false, "Radio promo", "Station", "Station"))
        assertTrue(holdFirstRow())
        assertEquals(listOf("Radio promo", "Station"), choices().map { it.text.toString() })
        choices()[0].performClick()
        val review = latest()
        review.type(R.id.dialog_input, "promo, radio")
        review.press(R.id.btn_primary)
        assertTrue("two keywords are refused", review.isShowing)
        review.type(R.id.dialog_input, " promo ")
        review.press(R.id.btn_primary)
        assertFalse(review.isShowing)
        val editor = latest()
        assertEquals(activity.getString(R.string.spotify), editor.findViewById<EditText>(R.id.et_app_name).text.toString())
        assertFalse("the package of a built-in app stays", editor.findViewById<View>(R.id.et_package_name).isEnabled)
        assertTrue("nothing is saved before Save", settings.getCustomApps().isEmpty())
        editor.press(R.id.btn_save)
        val saved = settings.getCustomApps().single()
        assertEquals(spotify, saved.packageName)
        assertEquals("promo", saved.keywords.last())
        assertTrue("the default keywords stay", "Advertisement" in saved.keywords)
        assertEquals(480L, saved.unmuteDelay)
    }

    @Test fun holdingARowKeepsTheRestOfASavedApp() {
        val radio = CustomApp("Radio", "sample.radio", listOf("Spot"), isEnabled = true, unmuteDelay = 300, muteDelay = 500)
        settings.addCustomApp(radio)
        LogManager.addLog(LogEntry("sample.radio", 1, false, "", "", ""))
        assertTrue(holdFirstRow())
        assertEquals("allow-keyword-empty", choices().single().text.toString())
        choices()[0].performClick()
        latest().press(R.id.btn_primary)
        latest().press(R.id.btn_save)
        assertEquals(radio.copy(keywords = listOf("Spot", "allow-keyword-empty")), settings.getCustomApps().single())
    }

    @Test fun rowsWithoutNotificationTextAreNotOffered() {
        val rows = listOf(LogEntry("AdSilence", 1, false, "Listener Connected", "Connected", "Lifecycle Event"),
            LogEntry(spotify, 1, true, "Ad started", "Reported by the player", "Player", fromPlayer = true),
            LogEntry("removed.app", 1, false, "Song", "", ""))
        for (row in rows) {
            LogManager.clearLogs()
            LogManager.addLog(row)
            assertFalse(row.title, holdFirstRow())
        }
    }

    @Test fun wrongValuesAreShownInsteadOfChanged() {
        val editor = editor(words = " , ")
        editor.press(R.id.try_keywords)
        assertSame(editor, latest())
        editor.press(R.id.btn_save)
        assertEquals(activity.getString(R.string.invalid_keywords), editor.findViewById<EditText>(R.id.et_keywords).error)
        editor.type(R.id.et_keywords, "Promo")
        editor.type(R.id.et_mute_delay, "60001")
        editor.press(R.id.btn_save)
        assertEquals(activity.getString(R.string.invalid_delay), editor.findViewById<EditText>(R.id.et_mute_delay).error)
        assertTrue(editor.isShowing && settings.getCustomApps().isEmpty())
        editor.type(R.id.et_mute_delay, "")
        editor.type(R.id.et_package_name, " sample.radio ")
        editor.press(R.id.btn_save)
        assertEquals(CustomApp("Radio", "sample.radio", listOf("Promo")), settings.getCustomApps().single())
    }
}
