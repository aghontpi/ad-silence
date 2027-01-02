package bluepie.ad_silence

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import org.json.JSONObject

/** Saves the selected apps, keywords and delays to a file the user picks, and loads them again. */
internal class ConfigurationTransfer(private val settings: Preference) {
    private val switches = with(settings) {
        listOf(ACCURADIO, SPOTIFY, TIDAL, SPOTIFY_LITE, PANDORA, LIVEONE, SOUNDCLOUD, JIO_SAAVN)
    }

    fun encode(): String {
        val flags = JSONObject()
        switches.forEach { flags.put(it, settings.preferences.getBoolean(it, true)) }
        return JSONObject().put("version", 1).put("enabled", flags)
            .put("apps", settings.toJson(settings.getCustomApps())).toString(2)
    }

    /** Checks the whole file first and changes nothing. The returned function replaces the rules. */
    fun prepare(raw: String): () -> Unit {
        val root = JSONObject(raw)
        require(root.get("version") == 1)
        val enabled = root.getJSONObject("enabled")
        // An app that the file does not know keeps its switch.
        val flags = switches.filter(enabled::has).associateWith { enabled.get(it) as Boolean }
        val list = root.getJSONArray("apps")
        val apps = (0 until list.length()).map { rule(list.getJSONObject(it)) }
        require(apps.distinctBy { it.packageName }.size == apps.size)
        return { settings.replaceRules(flags, apps) }
    }

    /** Accepts what the app editor can save. An empty keyword would match every notification. */
    private fun rule(json: JSONObject): CustomApp {
        val words = json.getJSONArray("keywords")
        fun delay(key: String, most: Long): Long {
            if (!json.has(key)) return 0
            val value = json.get(key)
            require(value is Int || value is Long)
            return (value as Number).toLong().also { require(it in 0..most) }
        }
        return CustomApp(
            name = (json.get("name") as String).also { require(it.isNotBlank()) },
            packageName = (json.get("packageName") as String).also { require(it.isNotBlank()) },
            keywords = (0 until words.length()).map { i ->
                (words.get(i) as String).also { require(it.isNotBlank()) }
            },
            isEnabled = json.get("isEnabled") as Boolean,
            unmuteDelay = delay("unmuteDelay", Long.MAX_VALUE),
            muteDelay = delay("muteDelay", 60_000)
        )
    }

    fun choose(activity: Activity) {
        activity.showPlainDialog(R.string.transfer, activity.getString(R.string.transfer_scope), listOf(
            activity.getString(R.string.export_rules) to {
                open(activity, EXPORT, Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "ad-silence.json"))
            },
            // Not every file app knows JSON, so let the user pick any file.
            activity.getString(R.string.import_rules) to {
                open(activity, IMPORT, Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"))
            }))
    }

    private fun open(activity: Activity, request: Int, intent: Intent) {
        try {
            activity.startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), request)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No app to pick a file", e)
            Toast.makeText(activity, error(request), Toast.LENGTH_LONG).show()
        }
    }

    private fun error(request: Int) = if (request == EXPORT) R.string.save_error else R.string.transfer_error

    fun handle(activity: Activity, request: Int, uri: Uri) {
        val resolver = activity.contentResolver
        val exported = if (request == EXPORT) encode() else ""
        Thread {
            val result = runCatching {
                if (request == EXPORT) {
                    checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(exported.toByteArray()) }
                    null
                } else prepare(checkNotNull(resolver.openInputStream(uri)).use(::read))
            }
            activity.runOnUiThread {
                if (activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                fun say(text: Int) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
                result.exceptionOrNull()?.let { Log.w(TAG, "Backup failed", it) }
                val replace = result.getOrNull()
                when {
                    result.isFailure -> say(error(request))
                    replace == null -> say(R.string.saved_rules)
                    else -> activity.showPlainDialog(R.string.import_rules, activity.getString(R.string.replace_rules),
                        primary = DialogAction(R.string.import_rules) {
                            replace()
                            say(R.string.loaded_rules)
                        })
                }
            }
        }.start()
    }

    /** Any file can be picked, so stop at a size no backup reaches. */
    private fun read(stream: java.io.InputStream): String {
        val bytes = java.io.ByteArrayOutputStream()
        val part = ByteArray(8192)
        while (true) {
            val count = stream.read(part)
            if (count < 0) break
            bytes.write(part, 0, count)
            require(bytes.size() <= LIMIT)
        }
        return bytes.toString("UTF-8")
    }

    companion object {
        const val EXPORT = 7401
        const val IMPORT = 7402
        private const val LIMIT = 1024 * 1024
        private const val TAG = "ConfigurationTransfer"
    }
}
