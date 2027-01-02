package bluepie.ad_silence

import android.app.Notification
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.util.Log

/**
 * Follows Spotify's own player next to its notification. Spotify sends many notification updates when
 * the track changes and Android drops some of them, so the notification can keep showing an ad after
 * the song started, or a song while an ad plays.
 */
internal class PlayerWatch(
    private val handler: Handler,
    private val onChange: (key: String, pkg: String, ad: Boolean) -> Unit
) {
    private var key: String? = null
    private var token: MediaSession.Token? = null
    private var controller: MediaController? = null
    private var words = emptyList<String>()
    private var playerShowedAd = false
    private var lastAd: String? = null
    private var finishedAd: String? = null

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = playerChanged()
        override fun onPlaybackStateChanged(state: PlaybackState?) = playerChanged()
    }

    /**
     * Returns whether an ad is playing, given what the notification says. [old] is a notification that was
     * already there when the app started, so the player may have moved on from it.
     */
    fun check(key: String, app: AppNotification, notificationAd: Boolean, old: Boolean = false): Boolean {
        follow(key, app)
        val extras = app.notification.extras
        val shown = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT)
            .joinToString("\n") { extras?.get(it)?.toString().orEmpty() }
        if (notificationAd) lastAd = shown else finishedAd = null
        if (playerShows() == true) {
            playerShowedAd = true
            finishedAd = null
            return true
        }
        if (old && notificationAd && playsAnother(extras?.get(Notification.EXTRA_TITLE)?.toString())) finishedAd = shown
        // The player already moved on from this ad, the notification is just late.
        return notificationAd && shown != finishedAd
    }

    fun stop(key: String? = this.key) {
        if (key != this.key) return
        controller?.unregisterCallback(callback)
        controller = null
        token = null
        this.key = null
        playerShowedAd = false
        lastAd = null
        finishedAd = null
    }

    @Suppress("DEPRECATION")
    private fun follow(key: String, app: AppNotification) {
        words = app.adString()
        val next = app.notification.extras?.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        if (key == this.key && next == token) return
        stop()
        this.key = key
        token = next ?: return
        try {
            controller = MediaController(app.context, next).takeIf { it.packageName == app.packageName }
            controller?.registerCallback(callback, handler)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not follow the player", e)
            controller = null
        }
    }

    private fun playerChanged() {
        val key = key ?: return
        val pkg = controller?.packageName ?: return
        val ad = playerShows() ?: return
        // Only trust "no ad" from a player that is known to name its ads.
        if (ad == playerShowedAd) return
        playerShowedAd = ad
        finishedAd = if (ad) null else lastAd
        onChange(key, pkg, ad)
    }

    /** True for an ad, false for a song, null when the player is paused or says nothing. */
    private fun playerShows(): Boolean? = try {
        val data = controller?.takeIf { it.playbackState?.state == PlaybackState.STATE_PLAYING }?.metadata
        if (data == null || data.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank()) null
        else isAdLabel(words, listOf(
            data.getString(MediaMetadata.METADATA_KEY_ARTIST),
            data.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        ))
    } catch (_: RuntimeException) {
        null
    }

    /** True when the player is on a different track. An ad it doesn't name still has the same title. */
    private fun playsAnother(title: String?): Boolean = try {
        val playing = controller?.takeIf { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        !playing.isNullOrBlank() && !title.isNullOrBlank() && !playing.trim().equals(title.trim(), true)
    } catch (_: RuntimeException) {
        false
    }

    private companion object {
        const val TAG = "PlayerWatch"
    }
}

/** Spotify puts "Advertisement" or "Advertisement • 1 of 2" where the artist normally is. */
internal fun isAdLabel(words: List<String>, artists: List<String?>): Boolean = words.any { word ->
    word.isNotBlank() && !word.equals("Spotify", true) && artists.any {
        val artist = it?.trim().orEmpty()
        artist.equals(word, true) || artist.startsWith("$word •", true)
    }
}
