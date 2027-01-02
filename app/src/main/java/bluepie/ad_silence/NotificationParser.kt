package bluepie.ad_silence

import android.app.Notification
import android.content.Context
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import bluepie.ad_silence.triggers.spotifyTrigger
import java.util.*

data class AppNotification(
    val context: Context,
    val notification: Notification,
    val packageName: String,
)

fun Context.preloadedApp(packageName: String): SupportedApps {
    return when (packageName) {
        getString(R.string.accuradio_pkg_name) -> SupportedApps.ACCURADIO
        getString(R.string.spotify_package_name) -> SupportedApps.SPOTIFY
        getString(R.string.tidal_package_name) -> SupportedApps.TIDAL
        getString(R.string.spotify_lite_package_name) -> SupportedApps.SPOTIFY_LITE
        getString(R.string.pandora_package_name) -> SupportedApps.PANDORA
        getString(R.string.liveOne_package_name) -> SupportedApps.LiveOne
        getString(R.string.soundcloud_package_name) -> SupportedApps.Soundcloud
        getString(R.string.jio_saavn_pkg_name) -> SupportedApps.JIO_SAAVN
        else -> SupportedApps.INVALID
    }
}

fun AppNotification.getPreloadedAppType(): SupportedApps = context.preloadedApp(packageName)

fun AppNotification.getApp(): SupportedApps {
    val preloadedAppType = getPreloadedAppType()
    if (preloadedAppType != SupportedApps.INVALID) {
        return preloadedAppType
    }

    val preference = Preference(context)
    val customApps = preference.getCustomApps()
    if (customApps.any { it.packageName == packageName && it.isEnabled }) {
        return SupportedApps.CUSTOM
    }

    return SupportedApps.INVALID
}

fun AppNotification.adString(): List<String> {
    val preference = Preference(context)
    val customApp = preference.getCustomApps().find { it.packageName == packageName }
    
    if (customApp != null) {
        return customApp.keywords
    }

    return DefaultAppConfig.getDefaultKeywords(getApp(), context)
}

interface NotificationParserInterface {
    var appNotification: AppNotification
    fun isAd(): Boolean
}

/** [previewKeywords] checks these words instead of the saved ones, with the same rules. */
class NotificationParser(
    override var appNotification: AppNotification,
    private val previewKeywords: List<String>? = null
) :
    NotificationParserInterface {
    private val TAG = "NotificationParser"
    private val keywords by lazy { previewKeywords ?: appNotification.adString() }

    var lastLogEntry: LogEntry? = null

    private var matchedText: String = "";
    private var isEmptyMatch: Boolean = false;

    private fun checkPreloadedAppAd(appType: SupportedApps): Boolean {
        return when (appType) {
            SupportedApps.ACCURADIO -> parseAccuradioNotification()
            SupportedApps.SPOTIFY, SupportedApps.SPOTIFY_LITE -> parseSpotifyNotification()
            SupportedApps.TIDAL -> parseTidalNotification()
            SupportedApps.PANDORA -> parsePandoraNotification()
            SupportedApps.LiveOne -> parseLiveOneNotification()
            SupportedApps.Soundcloud -> parseSoundCloudNotification()
            SupportedApps.JIO_SAAVN -> parseJioSaavnNotification()
            else -> false
        }
    }

    override fun isAd(): Boolean {
        // An app in the editor may not be saved yet, so it has no type of its own.
        val appType = if (previewKeywords == null) appNotification.getApp() else appNotification.getPreloadedAppType()
            .takeUnless { it == SupportedApps.INVALID } ?: SupportedApps.CUSTOM
        var isAd = if (appType == SupportedApps.CUSTOM) {
            val customResult = parseCustomAppNotification()
            if (!customResult) {
                // if user keywords are not matched, check preloaded app keywords
                val preloadedAppType = appNotification.getPreloadedAppType()
                val preference = Preference(appNotification.context)
                if (preference.isAppConfigured(preloadedAppType)) {
                    Log.v(TAG, "custom app keywords not matched, checking preloaded keywords: $preloadedAppType")
                    checkPreloadedAppAd(preloadedAppType)
                } else {
                    Log.v(TAG, "custom app keywords not matched, preloaded app not configured: $preloadedAppType")
                    false
                }
            } else {
                true
            }
        } else {
            checkPreloadedAppAd(appType)
        }
        
        val title = appNotification.notification.extras?.get("android.title")?.toString() ?: ""
        val text = appNotification.notification.extras?.get("android.text")?.toString() ?: ""
        val subText = appNotification.notification.extras?.get("android.subText")?.toString() ?: ""
        
        lastLogEntry = LogEntry(
            appName = appNotification.packageName,
            timestamp = System.currentTimeMillis(),
            isAd = isAd,
            title = title,
            text = text,
            subText = subText,
            matchedText = matchedText,
            isEmptyMatch = isEmptyMatch
        )
        
        return isAd
    }


    private fun extractTextFromRemoteViews(remoteViews: RemoteViews): String {
        return try {
            // Inflate the RemoteViews into a temporary container.
            val parent = FrameLayout(appNotification.context)
            val view = remoteViews.apply(appNotification.context, parent)
            // Traverse the inflated view tree to extract all text.
            extractTextFromView(view)
        } catch (e: Exception) {
            Log.e(TAG, "RemoteViews inflation failed", e)
            ""
        }
    }

    private fun extractTextFromView(view: View): String {
        val sb = StringBuilder()
        if (view is TextView) {
            sb.append(view.text)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                sb.append(" ").append(extractTextFromView(view.getChildAt(i)))
            }
        }
        return sb.toString().trim()
    }

    private fun extractTextViaReflection(remoteViews: RemoteViews): String {
        var fields: ArrayList<*>? = null
        remoteViews.javaClass.declaredFields.forEach { field ->
            if (field.name == "mActions") {
                field.isAccessible = true
                fields = field.get(remoteViews) as? ArrayList<*>
            }
        }
        val info = LinkedList<String>()
        fields?.forEach { action ->
            action?.javaClass?.declaredFields
                ?.firstOrNull { it.name == "value" }
                ?.apply { isAccessible = true }
                ?.let { field ->
                    when (val v = field.get(action)) {
                        is String -> info.push(v)
                    }
                }
        }
        return info.joinToString(" ")
    }


    private fun parseAccuradioNotification(): Boolean {
        Log.v(
            TAG,
            "detected ${appNotification.context.getString(R.string.accuradio)} -> " +
                    appNotification.context.getString(R.string.accuradio_pkg_name)
        )
        val notification = appNotification.notification
        try {
            var notificationText = ""
            // remote views
            val remoteViews = notification.contentView
                ?: notification.bigContentView
                ?: notification.headsUpContentView

            // Trying to inflate the RemoteViews
            if (remoteViews != null) {
                try {
                    notificationText = extractTextFromRemoteViews(remoteViews)
                } catch (e: Exception) {
                    Log.e(TAG, "RemoteViews inflation failed", e)
                    notificationText = ""
                }
            }

            // fallback to reflection.
            if (notificationText.isBlank() && remoteViews != null) {
                notificationText = extractTextViaReflection(remoteViews)
            }

            var notificationInfo: LinkedList<String> = LinkedList()

            notificationInfo.push(notificationText);

            listOf("android.title", "android.text", "android.subText").forEach { key ->
                appNotification.notification.extras?.get(key)?.toString()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { notificationInfo.push(it) }
            }

            var isAd = false
            val title = notification.extras?.get("android.title")?.toString() ?: ""
            val text = notification.extras?.get("android.text")?.toString() ?: ""
            val subText = notification.extras?.get("android.subText")?.toString() ?: ""
            for (adString in keywords) {
                Log.v(TAG, "trying match against \"$notificationInfo\" with $adString")
                if (adString.equals("allow-keyword-empty", ignoreCase = true)) {
                    if (matchesEmptyKeyword(adString, title, text, subText)) {
                        Log.v(TAG, "detection in Accuradio by empty-check (${appNotification.packageName})")
                        matchedText = "allow-keyword-empty"
                        isEmptyMatch = true
                        isAd = true
                        break
                    }
                } else if (notificationInfo.any { it.contains(adString, ignoreCase = true) }) {
                    Log.v(TAG, "detection in Accuradio: $adString")
                    matchedText = adString;
                    isAd = true
                    break
                }
            }

            return isAd
        } catch (e: Exception) {
            Log.v(TAG, "Ad-silence exception in parsing accuradio", e)
            return false
        }
    }

    private fun parseSpotifyNotification(): Boolean {
        Log.v(
            TAG,
            "detected ${appNotification.context.getString(R.string.spotify)} -> ${
                appNotification.getApp()
            }"
        )

        var isAd = false
        this.appNotification.notification.extras?.get("android.title").toString().run {
            Log.v(
                TAG,
                "trying match against \"$this\" with ${
                    keywords.take(10)
                }...refer app/src/main/java/bluepie/ad_silence/triggers/Spotify.kt in source (ie) github"
            )
            for (adString in keywords) {
                if (this == adString) {
                    matchedText = adString;
                    Log.v(TAG, "detection in Spotify: $adString")
                    isAd = true
                    break
                }
            }
        }

        Log.v(
            TAG,
            "[spotify notification][new detection] " + this.appNotification.notification.extras.toString()
        )
        Log.v(
            TAG,
            "[spotify notification][new detection] ticker: ${this.appNotification.notification.tickerText}"
        )

        // miui & stock seems to have sub & txt reversed, https://github.com/aghontpi/ad-silence/pull/64
        val spotifyAdText = appNotification.context.getString(R.string.spotify_ad2);

        if (!isAd) {
            // new add detection method https://github.com/aghontpi/ad-silence/issues/63
            // Spotify also puts the playlist name here, so "My Spotify Mix" must not count as an ad
            // https://github.com/aghontpi/ad-silence/issues/366
            this.appNotification.notification.extras?.get("android.subText").toString().run {
                if (this.trim() == spotifyAdText) {
                    Log.v(TAG, "[new detection][spotify] detected subTxt: '${this}'")
                    matchedText = this;
                    isAd = true
                }
            }
        }

        if (!isAd) {
            // new add detection method https://github.com/aghontpi/ad-silence/issues/63
            this.appNotification.notification.extras?.get("android.text").toString().run {
                if (this.contains(spotifyAdText) || this == spotifyAdText) {
                    Log.v(TAG, "[spotify][new detection] detected txt: '${this}'")
                    matchedText = this;
                    isAd = true
                }
            }
        }


        if (!isAd) {
            //https://github.com/aghontpi/ad-silence/pull/64#issuecomment-1179105786
            //also refer miui & stock comment above
            listOf(
                this.appNotification.notification.extras?.get("android.subText"),
                this.appNotification.notification.extras?.get("android.title"),
                this.appNotification.notification.extras?.get("android.text"),
                this.appNotification.notification.extras?.get(Notification.EXTRA_BIG_TEXT)
            ).forEachIndexed { index, diffTypeString ->
                // a playlist (subText) or song (title) can have the word Spotify in its name
                val isSongOrPlaylist = index < 2
                val songString = diffTypeString.toString();
                if (songString != "null" && songString is String && !isAd) {
                    val isMatchFound = keywords
                        .filterNot { isSongOrPlaylist && it == spotifyAdText }
                        .filter { songString.contains(it, ignoreCase = true) }
                    if (isMatchFound.isNotEmpty() && !isAd) {
                        Log.v(
                            TAG,
                            "[spotify][new detection][regex match] found \"${
                                isMatchFound.joinToString(separator = ",")
                            }\" against \"$songString\""
                        )
                        matchedText = songString;
                        isAd = true
                    }
                }
            }


        }

        if (!isAd && this.appNotification.notification.extras?.get("android.title")?.toString().isNullOrBlank()) {
            // no title in the notification, check the track name from the player itself
            appNotification.spotifyMetadataMatch(keywords)?.let {
                matchedText = it
                isAd = true
            }
        }

        return isAd
    }

    private fun parseTidalNotification(): Boolean {
        var isAd = false
        this.appNotification.notification.extras?.get("android.title").toString().run {
            Log.v(TAG, "trying match against \"$this\" with ${keywords}")
            for (adString in keywords) {
                if (this == adString) {
                    Log.v(TAG, "detection in Tidal: $adString")
                    isAd = true
                    break
                }
            }
        }
        return isAd
    }

    private fun parsePandoraNotification(): Boolean {
        var isAd = false
        this.appNotification.notification.extras?.get("android.title").toString().run {
            Log.v(TAG, "trying match against \"$this\" with ${keywords}")
            for (adString in keywords) {
                if (this == adString) {
                    Log.v(TAG, "detection in Pandora: $adString")
                    isAd = true
                    break
                }
            }
        }
        return isAd
    }

    private fun parseLiveOneNotification(): Boolean {
        var isAd = false
        val text = this.appNotification.notification.extras?.get("android.text").toString()
        val title = this.appNotification.notification.extras?.get("android.title").toString()
        Log.v(TAG, "trying match against \"$text\", \"$title\" with ${keywords}")
        for (adString in keywords) {
            if (text == "null" || title == adString || text == adString) {
                Log.v(TAG, "detection in LiveOne: $adString")
                isAd = true
                break
            }
        }
        return isAd
    }

    private fun parseSoundCloudNotification(): Boolean {
        var isAd = false
        try {
            val text = this.appNotification.notification.extras?.get("android.text").toString()
            val title = this.appNotification.notification.extras?.get("android.title").toString()
            Log.v(
                TAG,
                "[trying] match against \"$text\", \"$title\" with ${keywords}"
            )
            for (adString in keywords) {
                if (title == adString || text == adString) {
                    Log.v(TAG, "[detection][soundcloud]: $adString")
                    isAd = true
                    break
                }
            }
        } catch (e: Exception) {
            Log.v(TAG, "[parseSoundcloud][ex] " + e.message)
        }
        return isAd
    }

    private fun parseCustomAppNotification(): Boolean {
        var isAd = false
        val adStrings = keywords
        
        val title = appNotification.notification.extras?.get("android.title")?.toString() ?: ""
        val text = appNotification.notification.extras?.get("android.text")?.toString() ?: ""
        val subText = appNotification.notification.extras?.get("android.subText")?.toString() ?: ""

        Log.v(TAG, "trying match against \"$title\", \"$text\", \"$subText\" with $adStrings")
        
        for (adString in adStrings) {
             if (adString.equals("allow-keyword-empty", ignoreCase = true)) {
                 if (matchesEmptyKeyword(adString, title, text, subText)) {
                     Log.v(TAG, "detection in Custom App by empty-check (${appNotification.packageName})")
                     matchedText = "allow-keyword-empty"
                     isEmptyMatch = true
                     isAd = true
                     break
                 }
             } else if (title.contains(adString, ignoreCase = true) || 
                 text.contains(adString, ignoreCase = true) || 
                 subText.contains(adString, ignoreCase = true)) {
                 Log.v(TAG, "detection in Custom App (${appNotification.packageName}): $adString")
                 matchedText = adString
                 isAd = true
                 break
             }
        }
        return isAd
    }

    private fun parseJioSaavnNotification(): Boolean {
        var isAd = false
        val title = this.appNotification.notification.extras?.get("android.title").toString()
        val text = this.appNotification.notification.extras?.get("android.text").toString()
        val subText = this.appNotification.notification.extras?.get("android.subText").toString()

        Log.v(TAG, "trying match against \"$title\", \"$text\", \"$subText\" with ${keywords}")

        for (adString in keywords) {
            if (title.contains(adString, ignoreCase = true) || 
                text.contains(adString, ignoreCase = true) ||
                subText.contains(adString, ignoreCase = true)) {
                Log.v(TAG, "detection in Jio Saavn: $adString")
                isAd = true
                break
            }
        }
        return isAd
    }
}
