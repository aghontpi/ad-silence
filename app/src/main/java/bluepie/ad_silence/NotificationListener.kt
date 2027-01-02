package bluepie.ad_silence

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.os.Handler
import android.os.Looper
import android.media.MediaRouter

@SuppressLint("LongLogTag")
class NotificationListener : NotificationListenerService() {
    private val TAG = "NotificationListenerService"
    private var audioManager: AudioManager? = null
    private var appNotificationHelper: AppNotificationHelper? = null
    private val handler = Handler(Looper.getMainLooper())
    internal val diagnostics = Diagnostics()
    internal val statistics by lazy { MuteStatistics(applicationContext) }
    private val watchdog = MuteWatchdog(handler, ::releaseStaleAd)
    private fun releaseStaleAd(key: String) {
        diagnostics.record(R.string.diag_timeout)
        sessions.remove(key)
    }

    private val sessions = AdSessions(
        { task, delay -> handler.postDelayed(task, delay) },
        { handler.removeCallbacks(it) }, ::muteOutput, ::restoreOutput, watchdog, ::muteAgain
    )
    private val player = PlayerWatch(handler, ::playerChanged)
    private var restoreVolume: (() -> Unit)? = null
    private var localMute = false
    private val checkToken = Any()
    private lateinit var settings: Preference
    private lateinit var memory: MuteMemory
    private lateinit var castMemory: CastMemory
    private val pause by lazy { MutePause(settings) }
    private val refreshWidget: () -> Unit = { SilenceWidget.refresh(this) }
    private val pauseTask = Runnable { updatePause() }

    /** Brings the sound back when a pause starts, and looks for a playing ad when it ends. */
    private fun updatePause() {
        handler.removeCallbacks(pauseTask)
        val listening = ListenerHealth.connected && settings.isEnabled()
        if (pause.active) {
            player.stop()
            sessions.clear()
            handler.postDelayed(pauseTask, pause.remaining)
        }
        if (listening && settings.needsForegroundService()) {
            try {
                appNotificationHelper?.updateNotification(statusText())
            } catch (e: SecurityException) {
                Log.w(TAG, "Notification permission revoked", e)
            }
        }
        if (listening && !pause.active) inspectActive()
        ListenerHealth.refresh()
    }

    private fun statusText(otherwise: String = "AdSilence, listening for ads") =
        if (pause.active) getString(R.string.paused) else otherwise

    private val settingsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == MutePause.KEY) updatePause()
        sessions.clear { pkg ->
            val type = applicationContext.preloadedApp(pkg)
            settings.isEnabled() && settings.isAppConfigured(
                if (type == SupportedApps.INVALID) SupportedApps.CUSTOM else type, pkg
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        startTime = System.currentTimeMillis()
        audioManager = applicationContext.getSystemService(AUDIO_SERVICE) as AudioManager
        appNotificationHelper = AppNotificationHelper(applicationContext)
        settings = Preference(applicationContext)
        memory = MuteMemory(applicationContext)
        castMemory = CastMemory(applicationContext)
        settings.preferences.registerOnSharedPreferenceChangeListener(settingsListener)
        ListenerHealth.observe(refreshWidget)
        if (pause.active) updatePause()

        Log.v(TAG, "listener created")
        if (Preference(applicationContext).isDebugLogEnabled()) {
            LogManager.addLifecycleLog(
                LogEntry(
                    appName = "AdSilence",
                    timestamp = System.currentTimeMillis(),
                    isAd = false,
                    title = "Service Created",
                    text = "Notification Listener Service Created",
                    subText = "Lifecycle Event"
                )
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val preference = Preference(applicationContext)

        if (intent?.action == "STOP_SERVICE") {
            Log.v(TAG, "Service received STOP_SERVICE. Stopping foreground.")
            if (preference.isDebugLogEnabled()) {
                LogManager.addLifecycleLog(LogEntry(
                    appName = "AdSilence",
                    timestamp = System.currentTimeMillis(),
                    isAd = false,
                    title = "Service Stop",
                    text = "Service received STOP_SERVICE. Stopping foreground.",
                    subText = "Lifecycle Event"
                ))
            }
            stopListening()
            return Service.START_NOT_STICKY
        } else if (intent?.action == "STOP_FOREGROUND") {
            Log.v(TAG, "Service received STOP_FOREGROUND.")
            if (preference.isDebugLogEnabled()) {
                LogManager.addLifecycleLog(LogEntry(
                    appName = "AdSilence",
                    timestamp = System.currentTimeMillis(),
                    isAd = false,
                    title = "Service Stop Foreground",
                    text = "Service received STOP_FOREGROUND.",
                    subText = "Lifecycle Event"
                ))
            }
            if (!preference.isEnabled() || !preference.needsForegroundService()) stopForeground(true)
        } else if (intent?.action == "START_SERVICE") {
            Log.v(TAG, "Service received START_SERVICE. Starting foreground.")
            if (preference.isDebugLogEnabled()) {
                LogManager.addLifecycleLog(LogEntry(
                    appName = "AdSilence",
                    timestamp = System.currentTimeMillis(),
                    isAd = false,
                    title = "Service Start",
                    text = "Service received START_SERVICE. Starting foreground.",
                    subText = "Lifecycle Event"
                ))
            }
            if (preference.isEnabled() && preference.needsForegroundService()) {
                appNotificationHelper?.getNotificationBuilder(statusText("adSilence, service started"))?.run {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        startForeground(NOTIFICATION_ID, this.build(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    } else {
                        startForeground(NOTIFICATION_ID, this.build())
                    }
                }
            }
        } else {
            // Default behavior for system start
            Log.v(TAG, "Service restored by system (START_STICKY).")
            if (preference.isDebugLogEnabled()) {
                LogManager.addLifecycleLog(LogEntry(
                    appName = "AdSilence",
                    timestamp = System.currentTimeMillis(),
                    isAd = false,
                    title = "Service Restored",
                    text = "Service restored by system (START_STICKY).",
                    subText = "Lifecycle Event"
                ))
            }

            if (preference.isEnabled() && preference.needsForegroundService()) {
                appNotificationHelper?.getNotificationBuilder(statusText("adSilence, service started"))?.run {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        startForeground(NOTIFICATION_ID, this.build(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    } else {
                        startForeground(NOTIFICATION_ID, this.build())
                    }
                }
            }
        }
        return Service.START_STICKY
    }

    internal fun stopListening() {
        sessions.clear()
        stopForeground(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ListenerHealth.connected = false
            try {
                requestUnbind()
            } catch (e: SecurityException) {
                // Android has already disconnected the listener, so there is nothing to unbind.
                Log.w(TAG, "The listener is not connected", e)
            }
        }
        stopSelf()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        if (!settings.isEnabled()) restoreAfterKill()
        if (!settings.isEnabled() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopListening()
            return
        }
        ListenerHealth.connected = true
        val preference = Preference(applicationContext)
        if (preference.isEnabled() && preference.needsForegroundService()) {
            appNotificationHelper?.updateNotification(statusText())?.run {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        startForeground(NOTIFICATION_ID, this, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    } else {
                        startForeground(NOTIFICATION_ID, this) // persistent notification
                    }
                } catch (e: IllegalStateException) {
                    Log.e(TAG, "Could not start the foreground service, Android 17 will ignore mutes", e)
                }
            }
        }
        if (!inspectActive()) return
        if (restoreVolume == null) restoreAfterKill()
        Log.v(TAG, "notification listener connected")
        if (preference.isDebugLogEnabled()) {
            LogManager.addLifecycleLog(
                LogEntry(
                    appName = "AdSilence",
                    timestamp = System.currentTimeMillis(),
                    isAd = false,
                    title = "Listener Connected",
                    text = "Notification Listener Connected",
                    subText = "Lifecycle Event"
                )
            )
        }
    }

    /** Looks at the notifications that are already there. Returns false without access to them. */
    private fun inspectActive(): Boolean {
        val active = try {
            activeNotifications.orEmpty()
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification access revoked during connection", e)
            ListenerHealth.connected = false
            return false
        }
        active.filter { it.isRingingAlarm() }.forEach { sessions.alarm(it.key, true) }
        active.forEach { processNotification(it, old = true) }
        return true
    }

    override fun onListenerDisconnected() {
        ListenerHealth.connected = false
        player.stop()
        sessions.disconnect()
        super.onListenerDisconnected()
        Log.v(TAG, "notification listener disconnected")
        if (Preference(applicationContext).isDebugLogEnabled()) {
            LogManager.addLifecycleLog(
                LogEntry(
                    appName = "AdSilence",
                    timestamp = System.currentTimeMillis(),
                    isAd = false,
                    title = "Listener Disconnected",
                    text = "Notification Listener Disconnected",
                    subText = "Lifecycle Event"
                )
            )
        }
    }

    override fun onDestroy() {
        ListenerHealth.connected = false
        ListenerHealth.remove(refreshWidget)
        settings.preferences.unregisterOnSharedPreferenceChangeListener(settingsListener)
        player.stop()
        handler.removeCallbacksAndMessages(null)
        sessions.disconnect()
        super.onDestroy()
        instance = null
        Log.v(TAG, "listener destroyed")
        if (Preference(applicationContext).isDebugLogEnabled()) {
            LogManager.addLifecycleLog(
                LogEntry(
                    appName = "AdSilence",
                    timestamp = System.currentTimeMillis(),
                    isAd = false,
                    title = "Service Destroyed",
                    text = "Notification Listener Service Destroyed",
                    subText = "Lifecycle Event"
                )
            )
        }
    }

    private fun StatusBarNotification.isRingingAlarm(): Boolean =
        notification.category == android.app.Notification.CATEGORY_ALARM &&
            (notification.fullScreenIntent != null ||
                notification.flags and android.app.Notification.FLAG_INSISTENT != 0)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        // Before Android N, listener callbacks may arrive on a binder thread.
        if (Looper.myLooper() == handler.looper) processNotification(sbn)
        else handler.post { processNotification(sbn) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return
        if (Looper.myLooper() == handler.looper) removeNotification(sbn.key)
        else handler.post { removeNotification(sbn.key) }
    }

    private fun removeNotification(key: String) {
        player.stop(key)
        sessions.remove(key)
    }

    private fun processNotification(sbn: StatusBarNotification, old: Boolean = false) {
        val ringing = sbn.isRingingAlarm()
        sessions.alarm(sbn.key, ringing)
        if (ringing) diagnostics.record(R.string.diag_alarm)
        if (ringing || !settings.isEnabled()) return
        val pkg = sbn.packageName
        val app = AppNotification(applicationContext, sbn.notification, pkg)
        val type = app.getApp()
        if (!settings.isAppConfigured(type, pkg)) {
            if (type != SupportedApps.INVALID) diagnostics.record(R.string.diag_disabled, pkg)
            return
        }
        val parser = NotificationParser(app)
        val notificationAd = parser.isAd()
        if (settings.isDebugLogEnabled()) parser.lastLogEntry?.let(LogManager::addLog)
        if (pause.active) {
            diagnostics.record(R.string.paused, pkg)
            return
        }
        val ad = if (followsPlayer(pkg)) player.check(sbn.key, app, notificationAd, old) else notificationAd
        update(sbn.key, pkg, ad, delayFor(type, pkg, ad))
    }

    private fun update(key: String, pkg: String, ad: Boolean, delay: Long) {
        diagnostics.record(when {
            sessions.alarmActive -> R.string.diag_alarm
            !ad -> R.string.diag_playing
            delay > 0 -> R.string.diag_delay
            else -> R.string.diag_match
        }, pkg)
        sessions.update(key, pkg, ad, delay)
    }

    private fun delayFor(type: SupportedApps, pkg: String, ad: Boolean) =
        if (ad) Utils().getMuteDelay(pkg, settings) else Utils().getUnmuteDelay(type, pkg, settings)

    private fun followsPlayer(pkg: String) = applicationContext.preloadedApp(pkg).let {
        it == SupportedApps.SPOTIFY || it == SupportedApps.SPOTIFY_LITE
    }

    /** The player moved to an ad or a song, the notification may be late or never come. */
    private fun playerChanged(key: String, pkg: String, ad: Boolean) {
        val type = applicationContext.preloadedApp(pkg)
        if (!settings.isEnabled() || pause.active || !settings.isAppConfigured(type, pkg)) return
        if (settings.isDebugLogEnabled()) {
            LogManager.addLog(LogEntry(pkg, System.currentTimeMillis(), ad,
                if (ad) "Ad started" else "Ad finished", "Reported by the player", "Player",
                fromPlayer = true))
        }
        update(key, pkg, ad, delayFor(type, pkg, ad))
    }

    private fun muteOutput(pkg: String) = muteOutput(pkg, retry = false)

    private fun muteOutput(pkg: String, retry: Boolean) {
        try {
            val casting = settings.isCastingMuteEnabled()
            val router = getSystemService(MEDIA_ROUTER_SERVICE) as? MediaRouter
            val route = router?.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
            val remote = casting && route?.playbackType == MediaRouter.RouteInfo.PLAYBACK_TYPE_REMOTE
            val controller = if (casting && !remote) getMediaControllerForCasting(pkg) else null
            restoreVolume = when {
                remote -> route.muteRoute(castMemory)
                controller != null -> controller.muteSession(castMemory)
                else -> audioManager?.muteLocal(settings, memory) {
                    route != null && route == router?.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
                }
            }
            localMute = !remote && controller == null
            if (restoreVolume != null) {
                diagnostics.record(R.string.diag_muted, pkg)
                if (!localMute) statistics.begin()
                reportAudio(true)
                checkMute(0)
            } else if (!retry) {
                // A mute that fails again would only fill the list.
                diagnostics.record(R.string.diag_skip, pkg)
            }
        } catch (e: RuntimeException) {
            if (!retry) diagnostics.record(R.string.diag_error, pkg)
            Log.e(TAG, "Could not mute output", e)
        }
    }

    /** The player sent the ad again. Mute again in case the first mute was ignored or undone. */
    private fun muteAgain(pkg: String) {
        if (restoreVolume == null) muteOutput(pkg, retry = true) else if (localMute) checkMute(0)
    }

    /** Some phones refuse a mute without any error, so check that the sound is really off. */
    private fun checkMute(attempt: Int) {
        handler.removeCallbacksAndMessages(checkToken)
        if (restoreVolume == null || !localMute) return
        if (isSilent()) return
        Log.w(TAG, "The sound is still on, muting again")
        try {
            audioManager?.sendMute(settings)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Could not mute output", e)
        }
        if (isSilent()) return
        if (attempt < CHECK_DELAYS.size) {
            handler.postAtTime({ checkMute(attempt + 1) }, checkToken,
                android.os.SystemClock.uptimeMillis() + CHECK_DELAYS[attempt])
        } else {
            diagnostics.record(R.string.diag_blocked)
            if (settings.isDebugLogEnabled()) {
                LogManager.addLifecycleLog(LogEntry("AdSilence", System.currentTimeMillis(), true,
                    "Mute Blocked", "Ad detected, but the phone did not turn the sound off", "Error"))
            }
        }
    }

    /** Counts the ad only when the sound is really off, not when the phone ignored the mute. */
    private fun isSilent(): Boolean {
        if (audioManager?.isLocalMuted() == false) return false
        statistics.begin()
        return true
    }

    private fun restoreOutput() {
        handler.removeCallbacksAndMessages(checkToken)
        val restore = restoreVolume ?: return
        restoreVolume = null
        statistics.end()
        try {
            restore()
            diagnostics.record(R.string.diag_release)
            reportAudio(false)
        } catch (e: RuntimeException) {
            diagnostics.record(R.string.diag_error)
            Log.e(TAG, "Could not restore output", e)
        }
        if (localMute) checkUnmute(restore, 0)
    }

    /** A phone can ignore the unmute too, so check that the sound is really back. */
    private fun checkUnmute(restore: () -> Unit, attempt: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (audioManager?.isStreamMute(AudioManager.STREAM_MUSIC) != true) return
        if (attempt == CHECK_DELAYS.size) {
            diagnostics.record(R.string.diag_unmute_blocked)
            if (settings.isDebugLogEnabled()) {
                LogManager.addLifecycleLog(LogEntry("AdSilence", System.currentTimeMillis(), false,
                    "Unmute Blocked", "Ad finished, but the phone did not turn the sound back on", "Error"))
            }
            return
        }
        handler.postAtTime({
            try {
                if (audioManager?.isStreamMute(AudioManager.STREAM_MUSIC) == true) restore()
            } catch (e: RuntimeException) {
                Log.e(TAG, "Could not restore output", e)
            }
            checkUnmute(restore, attempt + 1)
        }, checkToken, android.os.SystemClock.uptimeMillis() + CHECK_DELAYS[attempt])
    }

    private fun restoreAfterKill() {
        try {
            audioManager?.restoreAfterKill(memory)
            restoreCastAfterKill()
        } catch (e: RuntimeException) {
            Log.e(TAG, "Could not restore output", e)
        }
    }

    private fun restoreCastAfterKill() {
        if (!castMemory.active) return
        val route = (getSystemService(MEDIA_ROUTER_SERVICE) as? MediaRouter)
            ?.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
        if (route?.playbackType == MediaRouter.RouteInfo.PLAYBACK_TYPE_REMOTE) route.restoreAfterKill(castMemory)
        else getMediaControllerForCasting(castMemory.pkg)?.restoreAfterKill(castMemory)
        castMemory.clear()
    }

    private fun reportAudio(muted: Boolean) {
        val status = if (muted) "AdSilence, ad-detected" else "AdSilence, listening for ads"
        if (settings.isDebugLogEnabled()) {
            LogManager.addLifecycleLog(LogEntry("AdSilence", System.currentTimeMillis(), muted,
                if (muted) "Muted" else "Unmuted", status, "Action"))
        }
        if (settings.isEnabled() && settings.needsForegroundService()) appNotificationHelper?.updateNotification(status)
    }

    companion object {
        private val CHECK_DELAYS = longArrayOf(250, 1000, 3000)
        @Volatile var startTime: Long = 0
        @Volatile var instance: NotificationListener? = null
    }

    fun checkForCastingNotification(): String? {
        try {
            val notifications = activeNotifications
            for (sbn in notifications) {
                val extras = sbn.notification.extras
                val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString()
                val text = extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString() ?: ""
                val subText = extras.getCharSequence(android.app.Notification.EXTRA_SUB_TEXT)?.toString() ?: ""
                
                // "Casting to..." (GMS & others)
                if (title?.contains("Casting to", ignoreCase = true) == true || 
                    text.contains("Casting to", ignoreCase = true) == true) {
                    return "$title"
                }
                
                // "Listening on..." (Spotify)
                if (subText.contains("Listening on", ignoreCase = true) == true) {
                    return "Casting: $subText" // e.g. "Casting: Listening on Kitchen Speaker"
                }

            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking for casting notification", e)
        }
        return null
    }
    fun getMediaControllerForCasting(packageName: String? = null): android.media.session.MediaController? {
        var fallbackController: android.media.session.MediaController? = null
        
        try {
            val notifications = activeNotifications
            if (notifications.isEmpty()) {
                Log.v(TAG, "getMediaControllerForCasting: No active notifications found.")
            }
            
            for (sbn in notifications) {
                if (packageName != null && sbn.packageName != packageName) continue
                val extras = sbn.notification.extras
                val token = extras.getParcelable<android.media.session.MediaSession.Token>(android.app.Notification.EXTRA_MEDIA_SESSION)
                val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString() ?: "No Title"
                val subText = extras.getCharSequence(android.app.Notification.EXTRA_SUB_TEXT)?.toString() ?: ""
                

                if (token != null) {
                    val controller = android.media.session.MediaController(applicationContext, token)
                    val playbackInfo = controller.playbackInfo

                    // A notification can expose a local media session too. Only a remote
                    // session should use the casting mute path.
                    if (playbackInfo?.playbackType != android.media.session.MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE) {
                        continue
                    }
                    
                    // 1. High Priority: Explicit "Casting" text
                    val isCastingText = subText.contains("Listening on", ignoreCase = true) || 
                                      subText.contains("Casting to", ignoreCase = true) ||
                                      title.contains("Casting to", ignoreCase = true)

                    if (isCastingText) {
                         Log.v(TAG, "Found MediaSession for casting (Explicit): ${sbn.packageName}")
                         return controller
                    }
                    
                    // 2. Fallback: Check if it's playing
                    // We prefer a controller that is actually playing over a paused one
                    val playbackState = controller.playbackState
                    val isPlaying = playbackState != null && 
                                   (playbackState.state == android.media.session.PlaybackState.STATE_PLAYING ||
                                    playbackState.state == android.media.session.PlaybackState.STATE_BUFFERING)
                    
                    if (isPlaying) {
                        Log.v(TAG, "Found candidate MediaSession (Playing): ${sbn.packageName}")
                        fallbackController = controller
                    } else if (fallbackController == null) {
                        // Store as last resort if we haven't found a playing one yet
                        Log.v(TAG, "Found candidate MediaSession (Token Only): ${sbn.packageName}")
                        fallbackController = controller
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting MediaController", e)
        }
        
        if (fallbackController != null) {
            Log.v(TAG, "Using fallback MediaController")
            return fallbackController
        }
        
        return null
    }
}
