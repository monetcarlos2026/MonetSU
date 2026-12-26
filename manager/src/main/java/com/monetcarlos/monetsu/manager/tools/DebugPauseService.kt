package com.monetcarlos.monetsu.manager.tools

import android.Manifest
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.monetcarlos.monetsu.manager.AppLanguage
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.utils.UserHandleCompat
import com.monetcarlos.monetsu.manager.R

/**
 * Opt-in convenience service. These are actual device-wide Settings.Global
 * writes, not per-app spoofing. Never grant permissions or run privileged shell
 * commands here: the app must already have direct WRITE_SECURE_SETTINGS.
 */
class DebugPauseService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastEventTime = 0L
    private var foreground: String? = null
    private var usbPaused = false
    private var developerPaused = false
    private val poll = object : Runnable {
        override fun run() {
            if (!canMonitor(this@DebugPauseService)) {
                stopMonitoring()
                return
            }
            val success = runCatching { checkForeground() }.getOrDefault(false)
            if (!success) {
                stopMonitoring()
                return
            }
            handler.postDelayed(this, 800)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            foreground = null
            lastEventTime = System.currentTimeMillis()
            if (!restorePending(this@DebugPauseService)) {
                stopMonitoring()
                return
            }
            usbPaused = false
            developerPaused = false
            pausingDeveloperOptions = false
        }
    }

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(this, screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || intent?.action != ACTION_START) {
            stopMonitoring()
            return START_NOT_STICKY
        }
        if (!canMonitor(this) || !postNotification()) {
            stopMonitoring()
            return START_NOT_STICKY
        }
        val developer = intent.getBooleanExtra(DebugPauseActivity.EXTRA_DEVELOPER_OPTIONS, false)
        val key = if (developer) MODE_DEVELOPER else MODE_USB
        if (selectedApps(developer).isEmpty()) {
            if (activeModes.value.isEmpty()) stopMonitoring()
            return START_NOT_STICKY
        }
        if (activeModes.value.isEmpty() && !restorePending(this)) {
            stopMonitoring()
            return START_NOT_STICKY
        }
        if (activeModes.value.isEmpty()) {
            // The current activity is MonetSU; wait for subsequent app events.
            lastEventTime = System.currentTimeMillis()
            foreground = null
        }
        activeModes.value = activeModes.value + key
        handler.removeCallbacks(poll)
        handler.post(poll)
        return START_NOT_STICKY
    }

    private fun checkForeground(): Boolean {
        val interactive = getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val now = System.currentTimeMillis()
        if (!interactive) {
            foreground = null
            lastEventTime = now
        } else {
            if (now < lastEventTime) {
                lastEventTime = now
                foreground = null
            }
            val events = getSystemService(UsageStatsManager::class.java).queryEvents(lastEventTime, now)
                ?: return false
            val event = UsageEvents.Event()
            var latest = lastEventTime
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                latest = maxOf(latest, event.timeStamp)
                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> foreground = event.packageName
                    UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED ->
                        if (foreground == event.packageName) foreground = null
                }
            }
            // Repeating the newest millisecond is harmless and avoids dropping
            // different events emitted at the same timestamp.
            lastEventTime = maxOf(latest, now - 30_000L)
        }
        val target = foreground
        val usb = interactive && target != null && MODE_USB in activeModes.value &&
            target in selectedApps(false)
        val developer = interactive && target != null && MODE_DEVELOPER in activeModes.value &&
            target in selectedApps(true)
        if (usb == usbPaused && developer == developerPaused) return true

        // Developers' setting may indirectly stop transports on some ROMs.
        // Journal both existing transport values before disabling it, so an
        // opt-in session can restore the exact previous on/off state.
        pausingDeveloperOptions = developerPaused || developer
        if (!developer && !restoreKeys(this, listOf(DEV, WIFI))) return false
        if (!usb && !developer && !restoreKeys(this, listOf(USB))) return false
        if (developer && !developerPaused) {
            if (!snapshot(this, listOf(DEV, USB, WIFI))) return false
            if (!disable(this, DEV)) return false
        }
        if (usb) {
            if (!snapshot(this, listOf(USB))) return false
            if (!disable(this, USB)) return false
        }
        usbPaused = usb
        developerPaused = developer
        pausingDeveloperOptions = developer
        return true
    }

    private fun postNotification(): Boolean = runCatching {
        val manager = getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return@runCatching false
        val context = AppLanguage.localizedContext(this)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,
            context.getString(R.string.ms_debug_pause_monitoring), NotificationManager.IMPORTANCE_LOW))
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE)
            return@runCatching false
        val stop = PendingIntent.getService(this, 1,
            Intent(this, DebugPauseService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(this, 2,
            Intent(this, DebugPauseActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        startForeground(NOTIFICATION_ID, Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_system_icon)
            .setContentTitle(context.getString(R.string.ms_debug_pause_monitoring))
            .setContentText(context.getString(R.string.ms_debug_pause_monitoring_hint))
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null,
                context.getString(R.string.ms_debug_pause_stop), stop).build())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build())
        true
    }.getOrDefault(false)

    private fun stopMonitoring() {
        handler.removeCallbacks(poll)
        activeModes.value = emptySet()
        restorePending(this)
        pausingDeveloperOptions = false
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        runCatching { unregisterReceiver(screenReceiver) }
        activeModes.value = emptySet()
        restorePending(this)
        pausingDeveloperOptions = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "com.monetcarlos.monetsu.action.DEBUG_PAUSE_START"
        private const val ACTION_STOP = "com.monetcarlos.monetsu.action.DEBUG_PAUSE_STOP"
        private const val CHANNEL = "monetsu_debug_pause"
        private const val NOTIFICATION_ID = 0x4d535a
        private const val MODE_USB = "usb"
        private const val MODE_DEVELOPER = "developer"
        private const val USB = Settings.Global.ADB_ENABLED
        private const val DEV = Settings.Global.DEVELOPMENT_SETTINGS_ENABLED
        private const val WIFI = "adb_wifi_enabled"
        private val keys = listOf(DEV, USB, WIFI)
        private const val PREFIX = "debug_pause.original."
        internal val activeModes = mutableStateOf(emptySet<String>())
        @Volatile private var pausingDeveloperOptions = false

        internal fun isPausingDeveloperOptions(context: Context): Boolean =
            pausingDeveloperOptions || pending(context, DEV)

        internal fun isPausingUsb(context: Context): Boolean =
            isPausingDeveloperOptions(context) || pending(context, USB) ||
                activeModes.value.isNotEmpty()

        private fun preferences(context: Context) =
            context.createDeviceProtectedStorageContext().getSharedPreferences("debug_pause", Context.MODE_PRIVATE)

        internal fun selectedApps(developer: Boolean): Set<String> =
            MonetSUSettings.getPreferences().getStringSet(
                if (developer) "debug_pause_apps_developer" else "debug_pause_apps_usb", emptySet()).orEmpty().toSet()

        internal fun setSelectedApps(developer: Boolean, selected: Set<String>) {
            MonetSUSettings.getPreferences().edit().putStringSet(
                if (developer) "debug_pause_apps_developer" else "debug_pause_apps_usb", selected).apply()
        }

        internal fun hasSecurePermission(context: Context): Boolean =
            UserHandleCompat.myUserId() == 0 &&
                context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

        internal fun hasUsageAccess(context: Context): Boolean =
            runCatching {
                context.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
                ) == AppOpsManager.MODE_ALLOWED
            }.getOrDefault(false)

        internal fun canMonitor(context: Context): Boolean {
            val notifications = context.getSystemService(NotificationManager::class.java)
            return hasSecurePermission(context) && hasUsageAccess(context) &&
                notifications.areNotificationsEnabled() &&
                notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        private fun pending(context: Context, key: String): Boolean =
            preferences(context).contains(PREFIX + key)

        internal fun hasPendingRestore(context: Context): Boolean = keys.any { pending(context, it) }

        internal fun isModeActive(developer: Boolean): Boolean =
            (if (developer) MODE_DEVELOPER else MODE_USB) in activeModes.value

        internal fun start(context: Context, developer: Boolean): Boolean =
            canMonitor(context) && runCatching {
                context.startForegroundService(Intent(context, DebugPauseService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(DebugPauseActivity.EXTRA_DEVELOPER_OPTIONS, developer))
            }.isSuccess

        internal fun stop(context: Context) {
            context.stopService(Intent(context, DebugPauseService::class.java))
        }

        // Record (synchronously, before any write) only values which were on.
        // A zero needs no restoration and never triggers enabling a setting.
        private fun snapshot(context: Context, requested: List<String>): Boolean {
            if (!hasSecurePermission(context)) return false
            return runCatching {
                val prefs = preferences(context)
                val editor = prefs.edit()
                requested.forEach { key ->
                    if (!prefs.contains(PREFIX + key) &&
                        Settings.Global.getInt(context.contentResolver, key, 0) == 1)
                        editor.putInt(PREFIX + key, 1)
                }
                editor.commit()
            }.getOrDefault(false)
        }

        private fun disable(context: Context, key: String): Boolean =
            hasSecurePermission(context) && runCatching {
                Settings.Global.getInt(context.contentResolver, key, 0) == 0 ||
                    (Settings.Global.putInt(context.contentResolver, key, 0) &&
                        Settings.Global.getInt(context.contentResolver, key, 0) == 0)
            }.getOrDefault(false)

        /**
         * Only restore settings which were recorded as enabled in this session.
         * Leave a failed journal entry for the next process start or manual retry.
         */
        private fun restoreKeys(context: Context, requested: List<String>): Boolean {
            val prefs = preferences(context)
            var success = true
            requested.forEach { key ->
                if (prefs.contains(PREFIX + key)) {
                    val restored = hasSecurePermission(context) && runCatching {
                        Settings.Global.getInt(context.contentResolver, key, 0) == 1 ||
                            (Settings.Global.putInt(context.contentResolver, key, 1) &&
                                Settings.Global.getInt(context.contentResolver, key, 0) == 1)
                    }.getOrDefault(false)
                    if (restored) {
                        if (!prefs.edit().remove(PREFIX + key).commit()) success = false
                    } else success = false
                }
            }
            return success
        }

        /** Called at application startup before any automatic debug reconfiguration. */
        internal fun restorePending(context: Context): Boolean = restoreKeys(context, keys)
    }
}
