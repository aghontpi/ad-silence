package bluepie.ad_silence

import android.media.MediaRouter
import android.media.VolumeProvider
import android.media.session.MediaController

/** Capture the actual target once. Never raise an already silent or manually adjusted output. */
internal fun muteRemote(
    volume: Int,
    currentVolume: () -> Int?,
    setVolume: (Int) -> Unit
): (() -> Unit)? {
    if (volume <= 0) return null
    setVolume(0)
    return { if (currentVolume() == 0) setVolume(volume) }
}

internal fun MediaRouter.RouteInfo.muteRoute(): (() -> Unit)? {
    if (volumeHandling != MediaRouter.RouteInfo.PLAYBACK_VOLUME_VARIABLE) return null
    return muteRemote(volume, { volume }, ::requestSetVolume)
}

internal fun MediaController.muteSession(): (() -> Unit)? {
    val info = playbackInfo ?: return null
    if (info.volumeControl != VolumeProvider.VOLUME_CONTROL_ABSOLUTE) return null
    return muteRemote(info.currentVolume, {
        playbackInfo?.takeIf { it.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE }
            ?.currentVolume
    }) { setVolumeTo(it, 0) }
}
