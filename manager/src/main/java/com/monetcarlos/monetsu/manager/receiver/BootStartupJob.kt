package com.monetcarlos.monetsu.manager.receiver

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.PersistableBundle
import androidx.annotation.StringRes
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.adb.PairingStatus
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal.Event
import com.monetcarlos.monetsu.manager.starter.ServiceRecovery
import com.monetcarlos.monetsu.manager.starter.OfflineAccess
import com.monetcarlos.monetsu.manager.starter.ServiceStartup
import com.monetcarlos.monetsu.manager.starter.StartException
import com.monetcarlos.monetsu.manager.starter.StartFailure
import com.monetcarlos.monetsu.manager.starter.StartMode
import com.monetcarlos.monetsu.manager.starter.StartSource
import com.monetcarlos.monetsu.manager.starter.TcpDebugging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

internal enum class BootMode(@param:StringRes val label: Int, @param:StringRes val hint: Int) {
    OFF(R.string.ms_boot_off, R.string.ms_boot_off_hint),
    BROADCAST(R.string.ms_boot_broadcast, R.string.ms_autostart_hint),
    WIRELESS(R.string.ms_boot_wireless, R.string.ms_boot_wireless_hint),
    WARMUP(R.string.ms_boot_warmup, R.string.ms_boot_warmup_hint),
    ROOT(R.string.ms_root_start, R.string.ms_boot_root_hint),
    TCP(R.string.ms_boot_tcp, R.string.ms_boot_tcp_hint);

    fun transport(): StartMode? = when (this) {
        OFF -> null
        BROADCAST -> StartMode.last()
        WIRELESS, WARMUP, TCP -> StartMode.WIRELESS
        ROOT -> StartMode.ROOT
    }
}

class BootStartupJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val mode = StartMode.entries.firstOrNull { it.name == params.extras.getString(MODE) } ?: return false
        val bootMode = BootMode.entries.firstOrNull { it.name == params.extras.getString(BOOT_MODE) } ?: BootMode.BROADCAST
        if (!allowed(bootMode) || MonetSU.pingBinder()) return false
        work = scope.launch {
            val retry = try {
                if (bootMode == BootMode.TCP) {
                    val reconnected = try {
                        TcpDebugging.reconnectRemembered { allowed(bootMode) && !MonetSU.pingBinder() }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        throw StartException(StartFailure.TCP_UNAVAILABLE, error)
                    }
                    if (!reconnected) throw StartException(StartFailure.TCP_UNAVAILABLE)
                }
                ServiceStartup.start(mode, StartSource.BOOT, network = params.network,
                    allowed = { allowed(bootMode) }, prepareOnly = bootMode == BootMode.WARMUP,
                    temporaryWireless = bootMode == BootMode.WIRELESS,
                    requireTcp = bootMode == BootMode.TCP)
                false
            } catch (cancelled: CancellationException) {
                if (!isActive) return@launch
                false
            } catch (failure: StartException) {
                val count = MonetSUSettings.getPreferences().getInt(ATTEMPTS, 0) + 1
                MonetSUSettings.getPreferences().edit().putInt(ATTEMPTS, count).apply()
                val waitingForDebugging = mode == StartMode.WIRELESS && failure.reason == StartFailure.DEBUGGING_OFF
                val waitingForTcp = bootMode == BootMode.TCP && failure.reason == StartFailure.TCP_UNAVAILABLE
                if (waitingForTcp) StartupJournal.record(Event.RETRY, "BOOT / TCP / ${count}/${MAX_ATTEMPTS}")
                (failure.reason.retryable || waitingForDebugging || waitingForTcp) &&
                    count < MAX_ATTEMPTS && allowed(bootMode)
            }
            // If Android stopped the job, its callback owns the reschedule decision.
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        val bootMode = BootMode.entries.firstOrNull { it.name == params.extras.getString(BOOT_MODE) } ?: BootMode.BROADCAST
        return allowed(bootMode) && !MonetSU.pingBinder()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun allowed(mode: BootMode) = mode != BootMode.OFF && currentMode(this) == mode &&
        (mode != BootMode.WARMUP || OfflineAccess.isEnabled()) && ServiceRecovery.automaticAllowed()

    companion object {
        private const val ID = 0x4d5355
        private const val MODE = "mode"
        private const val BOOT_MODE = "startup_boot_mode"
        private const val LAST_BOOT = "startup_last_boot_job"
        private const val ATTEMPTS = "startup_boot_attempt_count"
        private const val MAX_ATTEMPTS = 3

        internal fun restoreBootReceiver(context: Context) {
            val receiver = receiver(context)
            val packages = context.packageManager
            // Earlier versions disabled the receiver when boot startup was off.
            // Its handler now reads the mode before scheduling any work.
            if (packages.getComponentEnabledSetting(receiver) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                packages.setComponentEnabledSetting(receiver, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                    PackageManager.DONT_KILL_APP)
            }
        }

        internal fun currentMode(context: Context): BootMode {
            val legacy = if (context.packageManager.getComponentEnabledSetting(receiver(context)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED) BootMode.BROADCAST else BootMode.OFF
            val stored = MonetSUSettings.getPreferences().getString(BOOT_MODE, null)
            return BootMode.entries.firstOrNull { it.name == stored } ?: legacy
        }

        internal fun setMode(context: Context, mode: BootMode) {
            if (currentMode(context) == mode) return
            MonetSUSettings.getPreferences().edit().putString(BOOT_MODE, mode.name).apply()
            cancel(context)
        }

        fun cancel(context: Context) {
            context.getSystemService(JobScheduler::class.java).cancel(ID)
        }

        internal fun schedule(context: Context, bootMode: BootMode, mode: StartMode) {
            if (currentMode(context) != bootMode) return
            val prefs = MonetSUSettings.getPreferences()
            val boot = ServiceRecovery.bootNumber()
            if (prefs.getInt(LAST_BOOT, -1) == boot) return
            if (bootMode == BootMode.WARMUP && !OfflineAccess.isEnabled()) {
                StartupJournal.record(Event.FAILED, "BOOT / OFFLINE_UNAVAILABLE")
                return
            }
            if (mode == StartMode.WIRELESS && !PairingStatus.isPaired()) {
                StartupJournal.record(Event.FAILED, "BOOT / PAIR_REQUIRED")
                return
            }

            if (bootMode == BootMode.TCP && TcpDebugging.rememberedPort() == null) {
                StartupJournal.record(Event.FAILED, "BOOT / TCP_UNAVAILABLE")
                return
            }
            val builder = JobInfo.Builder(ID, ComponentName(context, BootStartupJob::class.java))
                .setExtras(PersistableBundle().apply {
                    putString(MODE, mode.name)
                    putString(BOOT_MODE, bootMode.name)
                })
                .setBackoffCriteria(10_000, JobInfo.BACKOFF_POLICY_LINEAR)
            if (mode == StartMode.WIRELESS && bootMode != BootMode.TCP) {
                builder.setRequiredNetwork(NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build())
            }
            val scheduler = context.getSystemService(JobScheduler::class.java)
            try {
                val expedited = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    runCatching {
                        scheduler.schedule(builder.setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS
                    }.getOrDefault(false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) builder.setExpedited(false)
                if (expedited || scheduler.schedule(builder.build()) == JobScheduler.RESULT_SUCCESS) {
                    prefs.edit().putInt(LAST_BOOT, boot).putInt(ATTEMPTS, 0).apply()
                    StartupJournal.record(
                        if (mode == StartMode.WIRELESS && bootMode != BootMode.TCP) Event.BOOT_WAIT_WIFI else Event.BOOT_QUEUED,
                        mode.name
                    )
                } else {
                    StartupJournal.record(Event.FAILED, "BOOT / schedule failed")
                }
            } catch (error: RuntimeException) {
                StartupJournal.record(Event.FAILED, "BOOT / ${error.javaClass.simpleName}")
            }
        }

        private fun receiver(context: Context) = ComponentName(context, BootCompleteReceiver::class.java)
    }
}
