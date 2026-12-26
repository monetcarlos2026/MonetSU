package com.monetcarlos.monetsu.manager.starter

import android.provider.Settings
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.adb.AdbClient
import com.monetcarlos.monetsu.manager.adb.AdbKey
import com.monetcarlos.monetsu.manager.adb.PairingStatus
import com.monetcarlos.monetsu.manager.adb.PreferenceAdbKeyStore
import com.monetcarlos.monetsu.manager.application
import com.monetcarlos.monetsu.manager.tools.DebugPauseService
import com.monetcarlos.monetsu.manager.utils.UserHandleCompat
import com.monetcarlos.monetsu.manager.utils.EnvironmentUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ConnectException
import java.net.Socket
import java.security.SecureRandom

/**
 * Explicitly requested, authenticated legacy ADB transport. This object does
 * not write daemon properties; Root-only persistence is handled separately.
 * A journal is recorded before sending tcpip so an interrupted action never
 * leaves a listener falsely labelled disabled.
 */
internal object TcpDebugging {
    private const val CONFIG_PORT = "tcp_config_port"
    private const val RANDOM = "tcp_random_port"
    private const val PORT = "tcp_requested_port"
    private const val BOOT = "tcp_requested_boot"
    private const val OWNED = "tcp_owned"
    private const val VERIFIED = "tcp_verified"
    private val prefs get() = MonetSUSettings.getPreferences()
    private fun boot() = Settings.Global.getInt(application.contentResolver, Settings.Global.BOOT_COUNT, -1)
    fun configuredPort() = prefs.getInt(CONFIG_PORT, 30475)
    fun random() = prefs.getBoolean(RANDOM, false)
    fun setConfiguration(port: Int, random: Boolean) {
        require(port in 1024..65535)
        prefs.edit().putInt(CONFIG_PORT, port).putBoolean(RANDOM, random).apply()
    }
    fun recordedPort(): Int? = prefs.getInt(PORT, -1).takeIf {
        it in 1024..65535 && boot() >= 0 && prefs.getInt(BOOT, -2) == boot()
    }
    fun selectedPort(): Int? = recordedPort()?.takeIf { prefs.getBoolean(VERIFIED, false) }
    // A previous verified value is only a candidate, not a valid connection.
    // Android may remove its listener at reboot. Never recreate it automatically.
    fun rememberedPort(): Int? = prefs.getInt(PORT, -1).takeIf {
        it in 1024..65535 && prefs.getBoolean(VERIFIED, false)
    }

    suspend fun reconnectRemembered(allowed: () -> Boolean): Boolean = ServiceStartup.withTcpChange {
        safeContext()
        val port = rememberedPort() ?: return@withTcpChange false
        if (!allowed()) return@withTcpChange false
        val previouslyOwned = owned() && recordedPort() == port
        val persistentOwned = withContext(Dispatchers.IO) {
            connectVerified(port).use { it.isOurPersistentPort(port) }
        }
        if (!allowed()) return@withTcpChange false
        record(port, true, owned = previouslyOwned || persistentOwned)
        true
    }
    /** Only known local ports are considered; no LAN or range scan, no new key enrollment. */
    suspend fun discoverExisting(): Int? = ServiceStartup.withTcpChange {
        safeContext()
        val current = recordedPort()
        val candidates = if (current != null) listOf(current) else
            (EnvironmentUtils.getAdbTcpCandidatePorts() + listOfNotNull(
                rememberedPort(), PersistentTcpDebugging.recordedPort(), configuredPort()
            )).filter { it in 1024..65535 }.distinct().take(5)
        val found = withContext(Dispatchers.IO) {
            for (port in candidates) {
                if (portClosed(port)) continue
                try {
                    val persisted = connectVerified(port).use { it.isOurPersistentPort(port) }
                    return@withContext port to persisted
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Not an authenticated listener for our own key. Never enroll a key.
                }
            }
            null
        }
        if (found != null) {
            val (port, persistentOwned) = found
            record(port, true, owned() && current == port || persistentOwned)
        } else if (current != null) {
            record(current, false)
        }
        found?.first
    }

    // Called under ServiceStartup's launch lock after a failed authenticated connection.
    fun markUnavailable(port: Int) {
        if (recordedPort() == port) record(port, false)
    }

    fun owned(): Boolean = recordedPort() != null && prefs.getBoolean(OWNED, false)
    private fun record(port: Int, verified: Boolean, owned: Boolean = owned()) {
        check(prefs.edit().putInt(PORT, port).putInt(BOOT, boot()).putBoolean(VERIFIED, verified).putBoolean(OWNED, owned).commit())
    }
    private fun forget() { check(prefs.edit().remove(PORT).remove(BOOT).remove(VERIFIED).remove(OWNED).commit()) }
    private fun key() = AdbKey(PreferenceAdbKeyStore(prefs), "monetsu")
    private fun safeContext() {
        if (UserHandleCompat.myUserId() != 0 || boot() < 0 || !PairingStatus.isPaired() ||
            DebugPauseService.isPausingDeveloperOptions(application) ||
            Settings.Global.getInt(application.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 1) {
            throw TcpFailure(R.string.ms_tcp_pair_required)
        }
    }

    private fun AdbClient.readFixed(command: String): String {
        val result = StringBuilder()
        shellCommand(command) { chunk ->
            if (result.length + chunk.size > 4096) throw IOException("Unexpected ADB response")
            result.append(chunk.toString(Charsets.UTF_8))
        }
        return result.toString().trim()
    }

    // Each fixed read is bounded; no shell text supplied by the user.
    // Do not activate on debuggable/no-auth builds, even when TLS paired.
    private fun AdbClient.checkSecureShell() {
        if (readFixed("id -u") != "2000" || readFixed("getprop ro.adb.secure") != "1") {
            throw TcpFailure(R.string.ms_tcp_insecure)
        }
    }

    private fun AdbClient.isOurPersistentPort(port: Int) =
        PersistentTcpDebugging.recordedPort() == port &&
            PersistentTcpDebugging.lastVerified() &&
            readFixed("getprop persist.adb.tcp.port") == port.toString()

    private fun AdbClient.checkPort(port: Int) {
        checkSecureShell()
        val servicePort = readFixed("getprop service.adb.tcp.port").toIntOrNull()?.takeIf { it > 0 }
        val persistentPort = readFixed("getprop persist.adb.tcp.port").toIntOrNull()?.takeIf { it > 0 }
        if ((servicePort ?: persistentPort) != port) throw TcpFailure(R.string.ms_tcp_unverified)
    }

    private fun portClosed(port: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 500) }
        false
    } catch (_: ConnectException) { true } catch (_: IOException) { false }

    private fun pickPort(fixed: Int, random: Boolean): Int {
        if (!random) {
            if (!portClosed(fixed)) throw TcpFailure(R.string.ms_tcp_port_busy)
            return fixed
        }
        val rng = SecureRandom()
        repeat(16) {
            val port = 49152 + rng.nextInt(16384)
            if (portClosed(port)) return port
        }
        throw TcpFailure(R.string.ms_tcp_port_busy)
    }

    /** Uses TLS only for activation, never a fallback to cleartext. */
    suspend fun activate(fixed: Int, random: Boolean) = ServiceStartup.withTcpChange {
        safeContext()
        require(fixed in 1024..65535)
        if (recordedPort() != null) throw TcpFailure(R.string.ms_tcp_unverified)
        val port = withContext(Dispatchers.IO) { pickPort(fixed, random) }
        val tlsPort = ServiceStartup.pairedWirelessPort()
        withContext(Dispatchers.IO) {
            AdbClient("127.0.0.1", tlsPort, key()).use { client ->
                client.connect()
                client.checkSecureShell()
                // Don't take ownership of a listener configured independently.
                val existing = client.readFixed("getprop service.adb.tcp.port")
                val persistent = client.readFixed("getprop persist.adb.tcp.port")
                val addrs = client.readFixed("getprop service.adb.listen_addrs")
                if (existing !in listOf("", "0", "-1") || persistent !in listOf("", "0", "-1") || addrs.isNotEmpty()) {
                    throw TcpFailure(R.string.ms_tcp_existing)
                }
                if (!portClosed(port)) throw TcpFailure(R.string.ms_tcp_port_busy)
                record(port, false, owned = true)
                // adbd restart may drop this socket before its reply closes.
                runCatching { client.switchTcpPort(port) {} }
            }
            var verified = false
            repeat(8) {
                if (!verified) {
                    delay(700L)
                    verified = runCatching { connectSelected(port).close() }.isSuccess
                }
            }
            if (!verified) throw TcpFailure(R.string.ms_tcp_unverified)
            record(port, true)
        }
    }

    /** Select an already configured listener without changing daemon state. */
    suspend fun useExisting(port: Int) = ServiceStartup.withTcpChange {
        safeContext()
        require(port in 1024..65535)
        if (recordedPort() != null) throw TcpFailure(R.string.ms_tcp_unverified)
        withContext(Dispatchers.IO) { connectVerified(port).close() }
        record(port, true, owned = false)
    }

    /** Legacy client is loopback-only, requires already-known key and shell UID. */
    fun connectSelected(port: Int): AdbClient {
        safeContext()
        if (recordedPort() != port) throw TcpFailure(R.string.ms_tcp_unverified)
        return connectVerified(port)
    }

    private fun connectVerified(port: Int): AdbClient {
        val client = AdbClient("127.0.0.1", port, key())
        try {
            client.connectLegacyAuthenticated()
            client.checkPort(port)
            return client
        } catch (e: Exception) {
            client.close()
            throw e
        }
    }

    suspend fun verify(): Boolean = ServiceStartup.withTcpChange {
        val port = recordedPort() ?: return@withTcpChange false
        val ok = withContext(Dispatchers.IO) { runCatching { connectSelected(port).close() }.isSuccess }
        record(port, ok)
        ok
    }

    /** Stop selecting TCP immediately, but retain the journal until closure is verified. */
    suspend fun deactivate() = ServiceStartup.withTcpChange {
        if (PersistentTcpDebugging.recordedPort() != null) throw TcpFailure(R.string.ms_tcp_persist_disable_first)
        val port = recordedPort() ?: return@withTcpChange
        if (!owned()) {
            forget()
            return@withTcpChange
        }
        record(port, false)
        // If legacy was rejected, an existing authenticated TLS connection can
        // still safely request USB mode, but only if the daemon reports our port.
        val sent = withContext(Dispatchers.IO) {
            runCatching {
                connectSelected(port).use { client -> runCatching { client.returnToUsb {} } }
            }.isSuccess
        }
        if (!sent) {
            val tlsPort = ServiceStartup.pairedWirelessPort()
            withContext(Dispatchers.IO) {
                AdbClient("127.0.0.1", tlsPort, key()).use { client ->
                    client.connect()
                    client.checkSecureShell()
                    val current = client.readFixed("getprop service.adb.tcp.port")
                    if (current == port.toString()) runCatching { client.returnToUsb {} }
                    else if (current !in listOf("", "0", "-1")) throw TcpFailure(R.string.ms_tcp_existing)
                }
            }
        }
        delay(1500L)
        val tlsPort = ServiceStartup.pairedWirelessPort()
        withContext(Dispatchers.IO) {
            AdbClient("127.0.0.1", tlsPort, key()).use { client ->
                client.connect()
                client.checkSecureShell()
                if (client.readFixed("getprop service.adb.tcp.port") !in listOf("", "0", "-1") ||
                    client.readFixed("getprop persist.adb.tcp.port") !in listOf("", "0", "-1") ||
                    client.readFixed("getprop service.adb.listen_addrs").isNotEmpty() || !portClosed(port)) {
                    throw TcpFailure(R.string.ms_tcp_unverified)
                }
            }
            forget()
        }
    }
}

internal class TcpFailure(val label: Int): IOException()
