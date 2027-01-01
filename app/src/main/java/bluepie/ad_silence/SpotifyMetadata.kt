package bluepie.ad_silence

import android.app.Notification
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState

/** Only inspect the media session attached to this player's own notification. */
@Suppress("DEPRECATION")
internal fun AppNotification.spotifyMetadataMatch(words: List<String>): String? {
    return try {
        val token = notification.extras?.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
            ?: return null
        val controller = MediaController(context, token)
        if (controller.packageName != packageName ||
            controller.playbackState?.state != PlaybackState.STATE_PLAYING) return null
        val data = controller.metadata ?: return null
        matchMetadataTitles(words, listOf(
            data.getString(MediaMetadata.METADATA_KEY_TITLE),
            data.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        ))
    } catch (_: RuntimeException) {
        // An expired session must never block ordinary notification parsing.
        null
    }
}

internal fun matchMetadataTitles(words: List<String>, titles: List<String?>): String? =
    words.firstOrNull { word ->
        word.isNotBlank() && !word.equals("Spotify", true) &&
            !word.equals("allow-keyword-empty", true) &&
            titles.any { it?.trim().equals(word, true) }
    }
