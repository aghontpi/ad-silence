package bluepie.ad_silence

import android.media.MediaRouter
import android.widget.Button
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaRouter

/** Searching for Cast devices uses battery and is not needed to mute ads (#354). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [CastSearchTest.Router::class])
class CastSearchTest {
    @Test fun debugLogFollowsCastingWithoutSearching() {
        Router.flags.clear()
        val activity = Robolectric.buildActivity(AdSilenceActivity::class.java).setup().get()
        activity.findViewById<Button>(R.id.debug_log_btn).performClick()
        assertEquals(listOf(0), Router.flags)
    }

    @Test fun listenerNeverSearches() {
        Router.flags.clear()
        val service = Robolectric.buildService(NotificationListener::class.java).create()
        service.get().onListenerConnected()
        assertTrue(Router.flags.isEmpty())
        service.destroy()
    }

    @Implements(MediaRouter::class)
    class Router : ShadowMediaRouter() {
        @Implementation fun addCallback(types: Int, callback: MediaRouter.Callback, flags: Int) {
            Router.flags += flags
        }

        companion object {
            val flags = mutableListOf<Int>()
        }
    }
}
