package bluepie.ad_silence

import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Process
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.service.quicksettings.Tile
import android.widget.Switch
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ad-silence can be turned on and off from Quick Settings (#345). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickSettingsTileTest {
    private val app = RuntimeEnvironment.getApplication()
    private val settings = Preference(app)
    private val service = Robolectric.buildService(NotificationListener::class.java)
    private val tile by lazy { Robolectric.buildService(AdSilenceTile::class.java).create().get() }

    @Before fun create() {
        access(true)
        settings.setEnabled(true)
        settings.setCastingMuteEnabled(false)
        settings.setNotificationEnabled(false)
    }

    @After fun destroy() {
        if (NotificationListener.instance != null) service.destroy()
    }

    private fun access(granted: Boolean) = Settings.Secure.putString(app.contentResolver,
        "enabled_notification_listeners",
        if (granted) "${app.packageName}/${NotificationListener::class.java.name}" else "")

    @Test fun tileShowsWhetherTheAppIsOn() {
        tile.onStartListening()
        assertEquals(Tile.STATE_ACTIVE, tile.qsTile.state)
        settings.setEnabled(false)
        tile.onStartListening()
        assertEquals(Tile.STATE_INACTIVE, tile.qsTile.state)
    }

    @Test fun tappingTurnsTheAppOffAndOnAgain() {
        tile.onClick()
        assertFalse(settings.isEnabled())
        assertEquals(Tile.STATE_INACTIVE, tile.qsTile.state)
        tile.onClick()
        assertTrue(settings.isEnabled())
        assertEquals(Tile.STATE_ACTIVE, tile.qsTile.state)
    }

    @Test fun turningOffDuringAnAdBringsTheSoundBack() {
        val listener = service.create().get()
        val audio = listener.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        listener.onNotificationPosted(StatusBarNotification("com.spotify.music", "com.spotify.music", 1, null,
            1000, 1, 0, Notification.Builder(listener, "music").setContentTitle("Advertisement").build(),
            Process.myUserHandle(), 0L))
        assertTrue(audio.isStreamMute(AudioManager.STREAM_MUSIC))
        tile.onClick()
        assertFalse(audio.isStreamMute(AudioManager.STREAM_MUSIC))
    }

    @Test fun tileIsUnavailableWithoutNotificationAccess() {
        access(false)
        tile.onClick()
        assertTrue("a tap must not change anything", settings.isEnabled())
        assertEquals(Tile.STATE_UNAVAILABLE, tile.qsTile.state)
    }

    @Test fun openAppFollowsTheTile() {
        val activity = Robolectric.buildActivity(AdSilenceActivity::class.java).setup().get()
        val switch = activity.findViewById<Switch>(R.id.status_toggle)
        assertTrue(switch.isChecked)
        tile.onClick()
        activity.onWindowFocusChanged(true)
        assertFalse(switch.isChecked)
    }

    @Test fun tileIsOnlyOfferedToTheSystem() {
        val info = app.packageManager.getServiceInfo(
            android.content.ComponentName(app, AdSilenceTile::class.java), PackageManager.GET_META_DATA)
        assertTrue(info.enabled)
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", info.permission)
    }
}
