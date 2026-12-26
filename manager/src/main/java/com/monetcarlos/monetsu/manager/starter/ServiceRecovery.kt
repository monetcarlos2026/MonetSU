package com.monetcarlos.monetsu.manager.starter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import android.provider.Settings
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import com.monetcarlos.monetsu.server.ServerConstants
import com.monetcarlos.monetsu.manager.AppLanguage
import com.monetcarlos.monetsu.manager.MainActivity
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.diagnostics.Diagnostics
import com.monetcarlos.monetsu.manager.diagnostics.RuntimeLogsActivity
import com.monetcarlos.monetsu.manager.application
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal.Event
import com.monetcarlos.monetsu.manager.receiver.BootStartupJob
import com.monetcarlos.monetsu.manager.utils.UserHandleCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Observes only the MonetSU service, and only while this manager process is alive. */
internal object ServiceRecovery {
    const val STOP_NOTIFICATIONS = "notify_on_service_failure"
    const val DEFAULT_STOP_NOTIFICATIONS = true
    private const val NOTIFICATION_CHANNEL = "monetsu_service_failure"
    private const val NOTIFICATION_ID = 0x4d5356
    private const val GUARD_RECOVERY_WINDOW_MS = 45_000L
    private const val ENABLED = "recover_on_disconnect"
    private const val GUARD_ENABLED = "guard_service_process"
    private const val PAUSED_BOOT = "service_manually_stopped_on_boot"
    private const val HEALTHY_MS = 60_000L
    private val delays = longArrayOf(2_000, 6_000, 15_000)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs get() = MonetSUSettings.getPreferences()

    private var current: IBinder? = null
    private var mode: StartMode? = null
    private var connectedAt = 0L
    private var attempts = 0
    private var recovery: Job? = null
    @Volatile private var manualStarts = 0
    private var guardArmed = false
    private var stopNotice: Job? = null
    private var watchdogRegistered: IBinder? = null

    fun initialize() {
        if (UserHandleCompat.myUserId() != 0) return
        IndependentAdbAutoStart.initialize()
        MonetSU.addBinderReceivedListenerSticky(::connected)
        MonetSU.addBinderDeadListener(::disconnected)
        scope.launch { OfflineAccess.connection.collect { updateGuard() } }
    }

    fun bootNumber() = Settings.Global.getInt(application.contentResolver, Settings.Global.BOOT_COUNT, 0)

    fun isEnabled() = prefs.getBoolean(ENABLED, true)
    fun isGuardEnabled() = prefs.getBoolean(GUARD_ENABLED, true)

    fun setGuardEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(GUARD_ENABLED, enabled).apply()
        if (enabled) updateGuard() else clearGuard()
    }

    private fun clearGuard() {
        setWatchdog(null)
        OfflineAccess.watchService(null)
        guardArmed = false
    }

    private fun updateGuard() {
        if (OfflineAccess.connection.value == null) {
            guardArmed = false
            setWatchdog(null)
            return
        }
        val binder = current ?: return
        if (!isGuardEnabled() || mode != StartMode.WIRELESS || manualStarts != 0 || !automaticAllowed()) {
            clearGuard()
            return
        }
        guardArmed = OfflineAccess.watchService(binder)
        setWatchdog(binder.takeIf { guardArmed })
    }

    private fun setWatchdog(binder: IBinder?) {
        if (binder == watchdogRegistered) return
        fun setEnabled(target: IBinder, enabled: Boolean): Boolean {
            if (!target.isBinderAlive) return false
            val request = Parcel.obtain()
            val reply = Parcel.obtain()
            return try {
                request.writeInterfaceToken(MonetSUApiConstants.BINDER_DESCRIPTOR)
                request.writeBoolean(enabled)
                target.transact(ServerConstants.BINDER_TRANSACTION_SET_WATCHDOG, request, reply, 0) &&
                    run { reply.readException(); true }
            } catch (_: Exception) {
                false
            } finally {
                request.recycle()
                reply.recycle()
            }
        }
        watchdogRegistered?.let { setEnabled(it, false) }
        watchdogRegistered = binder?.takeIf { setEnabled(it, true) }
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(ENABLED, enabled).apply()
        if (!enabled && recovery?.isActive == true) {
            recovery?.cancel()
            scheduleStopNotice(2_000L)
        }
    }

    fun automaticAllowed() =
        UserHandleCompat.myUserId() == 0 && prefs.getInt(PAUSED_BOOT, -1) != bootNumber()

    fun pauseForStop() {
        prefs.edit().putInt(PAUSED_BOOT, bootNumber()).apply()
        recovery?.cancel()
        clearStopNotice()
        clearGuard()
        BootStartupJob.cancel(application)
        StartupJournal.record(Event.STOP)
    }

    suspend fun runManual(replaceRunning: Boolean, action: suspend () -> Unit) {
        // Only an intentional restart needs to disarm the guard around the old binder.
        if (replaceRunning) {
            manualStarts++
            clearGuard()
        }
        try {
            action()
            prefs.edit().remove(PAUSED_BOOT).apply()
            attempts = 0
            connectedAt = SystemClock.elapsedRealtime()
        } finally {
            if (replaceRunning) manualStarts--
            updateGuard()
        }
    }

    private fun connected() {
        val binder = MonetSU.getBinder() ?: return
        if (current == binder) return
        val activeMode = StartMode.connected() ?: return
        current = binder
        clearStopNotice()
        mode = activeMode
        connectedAt = SystemClock.elapsedRealtime()
        MonetSUSettings.setLastLaunchMode(activeMode.preference)
        IndependentAdbAutoStart.onConnected(binder)
        updateGuard()
    }

    private fun disconnected() {
        if (MonetSU.pingBinder() || current == null) return
        current = null
        IndependentAdbAutoStart.onDisconnected()
        watchdogRegistered = null
        val previousMode = mode ?: return
        if (!automaticAllowed() || manualStarts != 0 || recovery?.isActive == true) return
        if (guardArmed && isGuardEnabled() && OfflineAccess.connection.value != null) {
            guardArmed = false
            scheduleStopNotice(GUARD_RECOVERY_WINDOW_MS)
            return
        }
        if (!isEnabled()) {
            scheduleStopNotice(2_000L)
            return
        }
        if (SystemClock.elapsedRealtime() - connectedAt >= HEALTHY_MS) attempts = 0

        recovery = scope.launch {
            while (attempts < delays.size) {
                StartupJournal.record(Event.RETRY, "RECOVERY / ${previousMode.name} / ${attempts + 1}/${delays.size}")
                delay(delays[attempts])
                if (!isEnabled() || !automaticAllowed() || MonetSU.pingBinder()) return@launch
                attempts++
                try {
                    ServiceStartup.start(previousMode, StartSource.RECOVERY, allowed = {
                        isEnabled() && automaticAllowed()
                    })
                    if (MonetSU.pingBinder()) return@launch
                } catch (error: StartException) {
                    if (!error.reason.retryable) {
                        StartupJournal.record(Event.RECOVERY_DONE, error.reason.name)
                        scheduleStopNotice()
                        return@launch
                    }
                }
            }
            StartupJournal.record(Event.RECOVERY_DONE)
            scheduleStopNotice()
        }
    }

    fun clearStopNotice() {
        stopNotice?.cancel()
        application.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    private fun scheduleStopNotice(delayMillis: Long = 0) {
        stopNotice?.cancel()
        if (!prefs.getBoolean(STOP_NOTIFICATIONS, DEFAULT_STOP_NOTIFICATIONS)) return
        stopNotice = scope.launch {
            delay(delayMillis)
            if (!prefs.getBoolean(STOP_NOTIFICATIONS, DEFAULT_STOP_NOTIFICATIONS) || !automaticAllowed() ||
                manualStarts != 0 || MonetSU.pingBinder()) return@launch
            val manager = application.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) return@launch
            val context = AppLanguage.localizedContext(application)
            val title = context.getString(R.string.ms_stop_notice)
            manager.createNotificationChannel(NotificationChannel(NOTIFICATION_CHANNEL, title,
                NotificationManager.IMPORTANCE_DEFAULT))
            val destination = if (Diagnostics.isLoggingEnabled()) RuntimeLogsActivity::class.java else MainActivity::class.java
            val open = PendingIntent.getActivity(context, NOTIFICATION_ID, Intent(context, destination)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            manager.notify(NOTIFICATION_ID, Notification.Builder(context, NOTIFICATION_CHANNEL)
                .setSmallIcon(R.drawable.ic_system_icon)
                .setContentTitle(context.getString(R.string.ms_stop_notice_title))
                .setContentText(context.getString(R.string.ms_stop_notice_text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build())
        }
    }
}
