package com.monetcarlos.monetsu.manager.starter

import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.R
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Explicit Root-only configuration for an already authenticated listener created
 * by MonetSU. No automatic writes, no privilege escalation or SELinux changes.
 * A private journal permits recovery even after an interruption or reboot.
 */
internal object PersistentTcpDebugging {
    private const val PORT = "persist_tcp_owned_port"
    private const val PREVIOUS = "persist_tcp_previous"
    private const val VERIFIED = "persist_tcp_last_verified"
    private const val PROPERTY = "persist.adb.tcp.port"
    private val prefs get() = MonetSUSettings.getPreferences()
    fun recordedPort(): Int? = prefs.getInt(PORT, -1).takeIf { it in 1024..65535 }
    fun lastVerified() = prefs.getBoolean(VERIFIED, false)
    private fun clearJournal() {
        check(prefs.edit().remove(PORT).remove(PREVIOUS).remove(VERIFIED).commit())
    }
    private fun inactive(value: String) = value in setOf("", "0", "-1")

    private fun Shell.read(command: String): String {
        val result = newJob().add(command).exec()
        if (!result.isSuccess) throw TcpFailure(R.string.ms_tcp_persist_failed)
        return result.out.joinToString("\n").trim().take(64)
    }

    private fun withRoot(block: (Shell) -> Unit) {
        val shell = try { Shell.Builder.create().build() }
        catch (_: Exception) { throw TcpFailure(R.string.ms_tcp_persist_root) }
        try {
            if (!shell.isRoot || shell.read("id -u") != "0") throw TcpFailure(R.string.ms_tcp_persist_root)
            block(shell)
        } finally {
            runCatching { shell.close() }
        }
    }

    suspend fun enable() = ServiceStartup.withTcpChange {
        val port = TcpDebugging.selectedPort()
            ?: throw TcpFailure(R.string.ms_tcp_persist_owned_required)
        if (!TcpDebugging.owned() || recordedPort() != null) throw TcpFailure(R.string.ms_tcp_persist_owned_required)
        withContext(Dispatchers.IO) {
            // Require prior RSA authorization and secure ADB again, not simply a
            // reachable TCP socket or a Root shell.
            TcpDebugging.connectSelected(port).close()
            withRoot { shell ->
                if (shell.read("getprop ro.adb.secure") != "1" ||
                    shell.read("getprop service.adb.tcp.port") != port.toString()) {
                    throw TcpFailure(R.string.ms_tcp_insecure)
                }
                val previous = shell.read("getprop $PROPERTY")
                if (!inactive(previous)) throw TcpFailure(R.string.ms_tcp_persist_external)
                val original = previous.toIntOrNull()?.takeIf { it == -1 || it == 0 } ?: 0
                // Record before writing, so a process death never loses the
                // ability to return the setting to its original inactive value.
                check(prefs.edit().putInt(PORT, port).putInt(PREVIOUS, original)
                    .putBoolean(VERIFIED, false).commit())
                val result = shell.newJob().add("setprop $PROPERTY $port").exec()
                val actual = shell.read("getprop $PROPERTY")
                if (!result.isSuccess || actual != port.toString()) {
                    if (inactive(actual)) clearJournal()
                    throw TcpFailure(R.string.ms_tcp_persist_failed)
                }
                check(prefs.edit().putBoolean(VERIFIED, true).commit())
            }
        }
    }

    suspend fun disable() = ServiceStartup.withTcpChange {
        val port = recordedPort() ?: return@withTcpChange
        val previous = prefs.getInt(PREVIOUS, 0).takeIf { it == -1 || it == 0 } ?: 0
        withContext(Dispatchers.IO) {
            withRoot { shell ->
                val current = shell.read("getprop $PROPERTY")
                if (inactive(current)) {
                    clearJournal()
                    return@withRoot
                }
                // Do not overwrite another app or administrator's port.
                if (current != port.toString()) throw TcpFailure(R.string.ms_tcp_persist_external)
                val result = shell.newJob().add("setprop $PROPERTY $previous").exec()
                val actual = shell.read("getprop $PROPERTY")
                if (!result.isSuccess || !inactive(actual)) throw TcpFailure(R.string.ms_tcp_persist_failed)
                clearJournal()
            }
        }
    }
}
