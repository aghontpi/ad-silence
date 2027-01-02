package bluepie.ad_silence

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.util.Log
import android.widget.Switch

class Utils {
    private val TAG = "Utils"

    fun disableSwitch(toggle: Switch) {
        toggle.isChecked = false
        toggle.isEnabled = false
    }

    fun enableSwitch(toggle: Switch) {
        toggle.isChecked = true
        toggle.isEnabled = true
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            Log.v(TAG, "exception: $e")
            false
        }
    }

    fun isAccuradioInstalled(context: Context) =
        isPackageInstalled(context, context.getString(R.string.accuradio_pkg_name))

    fun isSpotifyInstalled(context: Context) =
        isPackageInstalled(context, context.getString(R.string.spotify_package_name))

    fun isSpotifyLiteInstalled(context: Context) =
        isPackageInstalled(context, context.getString(R.string.spotify_lite_package_name))

    fun isTidalInstalled(context: Context) =
        isPackageInstalled(context, context.getString(R.string.tidal_package_name))

    fun isPandoraInstalled(context: Context) =
        isPackageInstalled(context, context.getString(R.string.pandora_package_name))

    fun isLiveOneInstalled(context: Context) =
        isPackageInstalled(context, context.getString(R.string.liveOne_package_name))

    fun isSoundcloudInstalled(context: Context) =
        isPackageInstalled(context, context.getString(R.string.soundcloud_package_name))

    fun isJioSaavnInstalled(context: Context) =
        isPackageInstalled(context, context.getString(R.string.jio_saavn_pkg_name))

    /** With crossfade, Spotify announces the ad before the song has finished (#345). */
    fun getMuteDelay(packageName: String, preference: Preference): Long =
        preference.getCustomApps().find { it.packageName == packageName }?.muteDelay ?: 0L

    fun getUnmuteDelay(app: SupportedApps, packageName: String? = null, preference: Preference? = null): Long {
        val custom = preference?.getCustomApps()?.find { it.packageName == packageName }
        return custom?.unmuteDelay ?: when (app) {
            SupportedApps.SPOTIFY_LITE -> 540
            SupportedApps.SPOTIFY -> 480
            else -> 0
        }
    }
}

@Suppress("DEPRECATION")
internal fun AudioManager.muteLocal(
    settings: Preference, memory: MuteMemory, sameRoute: () -> Boolean
): (() -> Unit)? {
    val stream = AudioManager.STREAM_MUSIC
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
        // This API is reference counted. Each mute needs exactly one release.
        if (getStreamVolume(stream) == 0) return null
        setStreamMute(stream, true)
        return { setStreamMute(stream, false) }
    }
    val original = getStreamVolume(stream)
    val alreadyMuted = isStreamMute(stream)
    // The app was killed during an ad, this mute is still ours to undo.
    if (alreadyMuted && memory.active) return restoreLocal(memory.volume, memory.entireDevice, memory, sameRoute)
    if (alreadyMuted) {
        if (settings.isForceMuteNoCheckEnabled()) adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
        return null
    }
    val entireDevice = settings.isMuteEntireDeviceEnabled()
    memory.save(original, entireDevice)
    if (entireDevice) adjustVolume(AudioManager.ADJUST_MUTE, 0)
    else adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
    return restoreLocal(original, entireDevice, memory, sameRoute)
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.M)
private fun AudioManager.restoreLocal(
    original: Int, entireDevice: Boolean, memory: MuteMemory, sameRoute: () -> Boolean
): () -> Unit {
    val stream = AudioManager.STREAM_MUSIC
    fun adjust(direction: Int) {
        if (entireDevice) adjustVolume(direction, 0)
        else adjustStreamVolume(stream, direction, 0)
    }
    return {
        if (entireDevice) {
            adjust(AudioManager.ADJUST_UNMUTE)
        } else if (isStreamMute(stream) || getStreamVolume(stream) == 0) {
            adjust(AudioManager.ADJUST_UNMUTE)
            // Some fine-grained volume implementations remain at zero after unmute.
            if (needsVolumeRecovery(original, getStreamVolume(stream), sameRoute())) {
                setStreamVolume(stream, original, 0)
            }
        }
        if (!isStreamMute(stream)) memory.clear()
    }
}

/** Turns the sound back on if the app was killed while it was muted for an ad. */
internal fun AudioManager.restoreAfterKill(memory: MuteMemory) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !memory.active) return
    if (isStreamMute(AudioManager.STREAM_MUSIC)) {
        // The output may have changed since then, so only unmute and keep the volume as it is.
        restoreLocal(memory.volume, memory.entireDevice, memory) { false }()
    } else memory.clear()
}

internal fun AudioManager.isLocalMuted(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
        isStreamMute(AudioManager.STREAM_MUSIC) || getStreamVolume(AudioManager.STREAM_MUSIC) == 0

internal fun AudioManager.sendMute(settings: Preference) {
    if (settings.isMuteEntireDeviceEnabled()) adjustVolume(AudioManager.ADJUST_MUTE, 0)
    else {
        adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
        // OnePlus refuses ADJUST_MUTE from background apps while music plays, but allows the toggle.
        // Never toggle when the sound is already off, that would turn it on.
        if (!isLocalMuted()) adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0)
    }
}

internal fun needsVolumeRecovery(original: Int, current: Int, sameRoute: Boolean): Boolean =
    original > 0 && current == 0 && sameRoute
