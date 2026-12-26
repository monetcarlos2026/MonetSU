package com.monetcarlos.monetsu.manager.diagnostics

import androidx.annotation.StringRes
import android.os.Parcel
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import com.monetcarlos.monetsu.RuntimeLog
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.server.ServerConstants
import java.util.concurrent.TimeUnit

internal enum class LogRetention(@param:StringRes val label: Int, private val days: Long) {
    ONE_DAY(R.string.ms_log_retention_1, 1),
    THREE_DAYS(R.string.ms_log_retention_3, 3),
    SEVEN_DAYS(R.string.ms_log_retention_7, 7);

    fun cutoff(now: Long = System.currentTimeMillis()): Long = now - TimeUnit.DAYS.toMillis(days)
}

internal enum class LogFilter(@param:StringRes val label: Int, val level: RuntimeLog.Level?) {
    ALL(R.string.ms_filter_all, null),
    INFO(R.string.ms_console_info, RuntimeLog.Level.INFO),
    WARNING(R.string.ms_log_warning, RuntimeLog.Level.WARNING),
    ERROR(R.string.ms_log_error, RuntimeLog.Level.ERROR);
}

internal object Diagnostics {
    private const val ENABLED = "runtime_logging_enabled"
    private const val RETENTION = "runtime_log_retention"
    private const val FILTER = "runtime_log_filter"
    private val prefs get() = MonetSUSettings.getPreferences()

    fun isLoggingEnabled(): Boolean =
        prefs.getBoolean(ENABLED, true)

    fun retention(): LogRetention =
        LogRetention.entries.firstOrNull { it.name == prefs.getString(RETENTION, null) } ?: LogRetention.ONE_DAY

    fun setRetention(retention: LogRetention) {
        StartupJournal.prune(maxOf(retention().cutoff(), retention.cutoff()))
        prefs.edit().putString(RETENTION, retention.name).apply()
    }

    fun filter(): LogFilter =
        LogFilter.entries.firstOrNull { it.name == prefs.getString(FILTER, null) } ?: LogFilter.ALL

    fun setFilter(filter: LogFilter) {
        prefs.edit().putString(FILTER, filter.name).apply()
    }

    fun initialize() {
        StartupJournal.prune(retention().cutoff())
        RuntimeLog.setEnabled(isLoggingEnabled())
        RuntimeLog.add("Manager process started")
    }

    fun setLoggingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(ENABLED, enabled).apply()
        RuntimeLog.setEnabled(enabled)
        if (enabled) RuntimeLog.add("Runtime logging enabled")
        else StartupJournal.clear()
    }

    /** Clears local events and the buffer on a connected MonetSU service, if present. */
    fun clearRuntimeLogs(): Boolean {
        RuntimeLog.clear()
        StartupJournal.clear()
        val service = MonetSU.getBinder() ?: return true
        if (!service.isBinderAlive) return true
        val request = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            request.writeInterfaceToken(MonetSUApiConstants.BINDER_DESCRIPTOR)
            if (service.transact(ServerConstants.BINDER_TRANSACTION_CLEAR_RUNTIME_LOG, request, reply, 0)) {
                reply.readException()
                true
            } else false
        } catch (_: Exception) {
            false
        } finally {
            reply.recycle()
            request.recycle()
        }
    }

    /** Runs off the UI thread. Null also covers a service from before this feature. */
    fun readServiceLog(): List<RuntimeLog.Entry>? {
        val service = MonetSU.getBinder() ?: return null
        val request = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            request.writeInterfaceToken(MonetSUApiConstants.BINDER_DESCRIPTOR)
            request.writeBoolean(isLoggingEnabled())
            request.writeBoolean(true)
            if (!service.transact(ServerConstants.BINDER_TRANSACTION_RUNTIME_LOG, request, reply, 0)) {
                null
            } else {
                reply.readException()
                val lines = reply.createStringArrayList().orEmpty()
                if (reply.dataAvail() >= lines.size * 12L) {
                    lines.map { line ->
                        val timestamp = reply.readLong()
                        val level = RuntimeLog.Level.entries.getOrNull(reply.readInt()) ?: RuntimeLog.Level.INFO
                        RuntimeLog.Entry(timestamp, level, line)
                    }
                } else {
                    // A service from before the upgrade returns display text without metadata.
                    lines.map { line -> RuntimeLog.Entry(0, RuntimeLog.Level.INFO, line) }
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            reply.recycle()
            request.recycle()
        }
    }
}
