package bluepie.ad_silence

import android.content.Context
import android.media.MediaRouter
import android.media.VolumeProvider
import android.media.session.MediaController
import android.os.Build

/**
 * Remembers the volume of a Cast device that Ad-silence turned down for an ad. If the phone kills the
 * app during the ad, the volume can be put back after it starts again.
 */
internal class CastMemory(context: Context) {
    private val store = context.getSharedPreferences("cast_memory", Context.MODE_PRIVATE)

    val active get() = store.contains("target")
    val pkg get() = store.getString("pkg", null)

    /** The volume before the ad, or 0 if another Cast device was muted. */
    fun volumeOf(target: String) = if (store.getString("target", null) == target) store.getInt("volume", 0) else 0

    fun save(target: String, pkg: String?, volume: Int) = store.edit()
        .putString("target", target).putString("pkg", pkg).putInt("volume", volume).apply()

    fun clear() {
        if (active) store.edit().clear().apply()
    }
}

/** Capture the actual target once. Never raise an already silent or manually adjusted output. */
internal fun muteRemote(
    volume: Int,
    currentVolume: () -> Int?,
    saved: Int = 0,
    onMute: (Int) -> Unit = {},
    onRestore: () -> Unit = {},
    setVolume: (Int) -> Unit
): (() -> Unit)? {
    // Already at 0 with a saved volume: the app was killed during this ad, the mute is still ours to undo.
    val original = if (volume > 0) volume else saved
    if (original <= 0) return null
    if (volume > 0) {
        onMute(volume)
        setVolume(0)
    }
    return {
        if (currentVolume() == 0) setVolume(original)
        onRestore()
    }
}

internal fun MediaRouter.RouteInfo.muteRoute(memory: CastMemory): (() -> Unit)? {
    if (volumeHandling != MediaRouter.RouteInfo.PLAYBACK_VOLUME_VARIABLE) return null
    val target = castTarget()
    return muteRemote(volume, { volume }, memory.volumeOf(target), { memory.save(target, null, it) },
        memory::clear, ::requestSetVolume)
}

internal fun MediaController.muteSession(memory: CastMemory): (() -> Unit)? {
    val info = playbackInfo ?: return null
    if (info.volumeControl != VolumeProvider.VOLUME_CONTROL_ABSOLUTE) return null
    val target = castTarget()
    return muteRemote(info.currentVolume, ::remoteVolume, memory.volumeOf(target),
        { memory.save(target, packageName, it) }, memory::clear) { setVolumeTo(it, 0) }
}

/** Puts the volume back if the app was killed during an ad, unless it was changed since then. */
internal fun MediaRouter.RouteInfo.restoreAfterKill(memory: CastMemory) {
    val saved = memory.volumeOf(castTarget())
    if (saved > 0 && volume == 0) requestSetVolume(saved)
}

internal fun MediaController.restoreAfterKill(memory: CastMemory) {
    val saved = memory.volumeOf(castTarget())
    if (saved > 0 && remoteVolume() == 0) setVolumeTo(saved, 0)
}

private fun MediaController.remoteVolume() = playbackInfo
    ?.takeIf { it.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE }?.currentVolume

private fun MediaRouter.RouteInfo.castTarget() = "route:$name"

/** Android 11 and newer name the Cast connection, so a different device is never turned up. */
private fun MediaController.castTarget(): String {
    val connection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) playbackInfo?.volumeControlId else null
    return "session:$packageName:${connection.orEmpty()}"
}
