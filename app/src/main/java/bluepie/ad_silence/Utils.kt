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
internal fun AudioManager.muteLocal(settings: Preference, sameRoute: () -> Boolean): (() -> Unit)? {
    val stream = AudioManager.STREAM_MUSIC
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
        // This API is reference counted. Each mute needs exactly one release.
        if (getStreamVolume(stream) == 0) return null
        setStreamMute(stream, true)
        return { setStreamMute(stream, false) }
    }
    val original = getStreamVolume(stream)
    val alreadyMuted = isStreamMute(stream)
    if (alreadyMuted) {
        if (settings.isForceMuteNoCheckEnabled()) adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
        return null
    }
    val entireDevice = settings.isMuteEntireDeviceEnabled()
    fun adjust(direction: Int) {
        if (entireDevice) adjustVolume(direction, 0)
        else adjustStreamVolume(stream, direction, 0)
    }
    adjust(AudioManager.ADJUST_MUTE)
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
    }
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
