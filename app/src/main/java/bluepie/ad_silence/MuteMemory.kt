package bluepie.ad_silence

import android.content.Context

/**
 * Remembers that Ad-silence turned the sound off. If the phone kills the app during an ad, it can tell
 * its own mute from one the user made, and turn the sound back on after it starts again.
 */
internal class MuteMemory(context: Context) {
    private val store = context.getSharedPreferences("mute_memory", Context.MODE_PRIVATE)

    val active get() = store.getBoolean("active", false)
    val volume get() = store.getInt("volume", 0)
    val entireDevice get() = store.getBoolean("entireDevice", false)

    fun save(volume: Int, entireDevice: Boolean) = store.edit()
        .putBoolean("active", true).putInt("volume", volume).putBoolean("entireDevice", entireDevice).apply()

    fun clear() {
        if (active) store.edit().clear().apply()
    }
}
