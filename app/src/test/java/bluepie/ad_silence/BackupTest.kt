package bluepie.ad_silence

import android.app.Activity
import android.app.Notification
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.os.Process
import android.service.notification.StatusBarNotification
import android.view.ViewGroup
import android.widget.Button
import org.json.JSONObject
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
import org.robolectric.shadows.ShadowToast
import java.io.ByteArrayOutputStream

/** App rules can be saved to a file and loaded again, without losing anything when the file is wrong. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupTest {
    private val screen = Robolectric.buildActivity(AdSilenceActivity::class.java)
    private val activity get() = screen.get()
    private val uri = Uri.parse("content://sample/ad-silence.json")
    private lateinit var settings: Preference
    private val transfer by lazy { ConfigurationTransfer(settings) }
    private val radio = CustomApp("Radio", "sample.radio", listOf("Spot", "إعلان", "a \"quoted\" word"),
        isEnabled = false, unmuteDelay = 90_000, muteDelay = 500)

    @Before fun open() {
        screen.setup()
        settings = Preference(activity)
        clear()
        ShadowAlertDialog.reset()
        ShadowToast.reset()
    }

    @After fun close() {
        clear()
        screen.pause().stop().destroy()
    }

    private fun clear() {
        settings.getCustomApps().map { it.packageName }.forEach(settings::removeCustomApp)
        settings.setAppConfigured(SupportedApps.SPOTIFY, true)
        settings.setAppConfigured(SupportedApps.TIDAL, true)
    }

    private fun waitFor(finished: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!finished() && System.nanoTime() < end) {
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue("It did not finish", finished())
    }

    private fun load(text: String) {
        shadowOf(activity.contentResolver).registerInputStream(uri, text.byteInputStream())
        transfer.handle(activity, ConfigurationTransfer.IMPORT, uri)
        waitFor { ShadowAlertDialog.getLatestAlertDialog() != null || ShadowToast.getLatestToast() != null }
    }

    private fun press(button: Int) =
        ShadowAlertDialog.getLatestAlertDialog().findViewById<Button>(button).performClick()

    @Test fun everythingComesBackTheSame() {
        settings.addCustomApp(radio)
        settings.addCustomApp(CustomApp("No words", "no.words", emptyList()))
        settings.setAppConfigured(SupportedApps.SPOTIFY, false)
        val file = transfer.encode()
        clear()
        val apply = transfer.prepare(file)
        assertTrue("nothing changes before it is confirmed", settings.getCustomApps().isEmpty())
        apply()
        assertEquals(listOf("sample.radio", "no.words"), settings.getCustomApps().map { it.packageName })
        assertEquals(radio, settings.getCustomApps().first())
        assertFalse(settings.isAppConfigured(SupportedApps.SPOTIFY))
        assertTrue(settings.isAppConfigured(SupportedApps.TIDAL))
        // Also on disk, not only in memory.
        assertEquals(file, transfer.encode())
        assertEquals(2, org.json.JSONArray(settings.preferences.getString("CustomApps", "")).length())
    }

    @Test fun importAsksBeforeReplacingTheRules() {
        settings.addCustomApp(CustomApp("New", "new.radio", listOf("Spot")))
        val file = transfer.encode()
        clear()
        settings.addCustomApp(CustomApp("Old", "old.radio", listOf("Promo")))
        fun apps() = settings.getCustomApps().map { it.packageName }
        load(file)
        assertEquals(listOf("old.radio"), apps())
        press(R.id.btn_cancel)
        assertEquals(listOf("old.radio"), apps())
        ShadowAlertDialog.reset()
        load(file)
        press(R.id.btn_primary)
        assertEquals(listOf("new.radio"), apps())
        assertEquals(activity.getString(R.string.loaded_rules), ShadowToast.getTextOfLatestToast())
    }

    @Test fun aWrongFileChangesNothing() {
        settings.addCustomApp(radio)
        val good = transfer.encode()
        fun changed(edit: JSONObject.(JSONObject) -> Unit) = JSONObject(good).run {
            edit(getJSONArray("apps").getJSONObject(0))
            toString()
        }
        val files = listOf("", "{not a backup", "[]", "{}", "x".repeat(1024 * 1024 + 1),
            changed { put("version", 2) },
            changed { getJSONObject("enabled").put("Spotify", "yes") },
            changed { it.put("muteDelay", -1) },
            changed { it.put("muteDelay", 60_001) },
            changed { it.put("unmuteDelay", 1.5) },
            changed { it.put("packageName", " ") },
            changed { it.getJSONArray("keywords").put("") },
            changed { it.getJSONArray("keywords").put(5) },
            changed { app -> getJSONArray("apps").put(app) })
        for (file in files) {
            ShadowToast.reset()
            load(file)
            assertEquals(file.take(200), activity.getString(R.string.transfer_error), ShadowToast.getTextOfLatestToast())
            assertNull(file.take(200), ShadowAlertDialog.getLatestAlertDialog())
            assertEquals(listOf(radio), settings.getCustomApps())
        }
    }

    @Test fun anAppTheFileDoesNotKnowKeepsItsSwitch() {
        settings.setAppConfigured(SupportedApps.TIDAL, false)
        val file = JSONObject(transfer.encode()).apply { getJSONObject("enabled").remove("Tidal") }.toString()
        transfer.prepare(file)()
        assertFalse(settings.isAppConfigured(SupportedApps.TIDAL))
    }

    @Test fun exportWritesTheFileThatWasPicked() {
        settings.addCustomApp(radio)
        val out = ByteArrayOutputStream()
        shadowOf(activity.contentResolver).registerOutputStream(uri, out)
        activity.findViewById<Button>(R.id.transfer).performClick()
        ShadowAlertDialog.getLatestAlertDialog().findViewById<ViewGroup>(R.id.dialog_choices).getChildAt(0).performClick()
        val picker = shadowOf(activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.intent.action)
        shadowOf(activity).receiveResult(picker.intent, Activity.RESULT_OK, Intent().setData(uri))
        waitFor { ShadowToast.getLatestToast() != null }
        assertEquals(activity.getString(R.string.saved_rules), ShadowToast.getTextOfLatestToast())
        assertEquals(transfer.encode(), out.toString("UTF-8"))
    }

    @Test fun aFileThatCanNotBeOpenedIsReported() {
        transfer.handle(activity, ConfigurationTransfer.IMPORT, Uri.parse("content://gone/file"))
        waitFor { ShadowToast.getLatestToast() != null }
        assertEquals(activity.getString(R.string.transfer_error), ShadowToast.getTextOfLatestToast())
        ShadowToast.reset()
        shadowOf(activity.contentResolver).registerOutputStream(uri, object : java.io.OutputStream() {
            override fun write(b: Int) = throw java.io.IOException("full")
        })
        transfer.handle(activity, ConfigurationTransfer.EXPORT, uri)
        waitFor { ShadowToast.getLatestToast() != null }
        assertEquals(activity.getString(R.string.save_error), ShadowToast.getTextOfLatestToast())
    }

    @Test fun importedRulesWorkRightAwayAndReleaseAnAdOfAnAppThatIsNowOff() {
        val service = Robolectric.buildService(NotificationListener::class.java).create()
        val listener = service.get()
        settings.setEnabled(true)
        settings.setCastingMuteEnabled(false)
        val audio = listener.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        fun post(pkg: String, title: String) = listener.onNotificationPosted(StatusBarNotification(pkg, pkg, 1, null,
            1000, 1, 0, Notification.Builder(listener, "music").setContentTitle(title).build(),
            Process.myUserHandle(), 0L))
        settings.addCustomApp(CustomApp("Radio", "sample.radio", listOf("Promo")))
        settings.setAppConfigured(SupportedApps.SPOTIFY, false)
        val file = transfer.encode()
        clear()
        post("com.spotify.music", "Advertisement")
        assertTrue(audio.isStreamMute(AudioManager.STREAM_MUSIC))
        transfer.prepare(file)()
        assertFalse(audio.isStreamMute(AudioManager.STREAM_MUSIC))
        post("sample.radio", "Promo")
        assertTrue(audio.isStreamMute(AudioManager.STREAM_MUSIC))
        service.destroy()
    }
}
