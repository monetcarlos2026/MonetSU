package com.monetcarlos.monetsu.manager.starter

import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.content.pm.PackageManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.provider.Settings
import androidx.annotation.StringRes
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import com.monetcarlos.monetsu.server.ServerConstants
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.MonetSUSettings.LaunchMethod
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.adb.AdbClient
import com.monetcarlos.monetsu.manager.adb.AdbKey
import com.monetcarlos.monetsu.manager.adb.AdbKeyException
import com.monetcarlos.monetsu.manager.adb.AdbMdns
import com.monetcarlos.monetsu.manager.adb.PairingStatus
import com.monetcarlos.monetsu.manager.adb.LocalNetworkAccess
import com.monetcarlos.monetsu.manager.adb.PreferenceAdbKeyStore
import com.monetcarlos.monetsu.manager.application
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal
import com.monetcarlos.monetsu.manager.diagnostics.StartupJournal.Event
import com.monetcarlos.monetsu.manager.utils.UserHandleCompat
import com.monetcarlos.monetsu.manager.utils.EnvironmentUtils
import com.monetcarlos.monetsu.manager.tools.DebugPauseService
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLProtocolException

internal data class StartupIdentity(val rootDropped: Boolean, val pid: Int?, val sessionId: String?)

internal enum class StartMode(val preference: Int, val uid: Int) {
    ROOT(LaunchMethod.ROOT, 0),
    WIRELESS(LaunchMethod.ADB, 2000);

    companion object {
        fun last(): StartMode? = entries.firstOrNull { it.preference == MonetSUSettings.getLastLaunchMode() }

        fun connected(): StartMode? {
            val uid = runCatching { if (MonetSU.pingBinder()) MonetSU.getUid() else -1 }.getOrDefault(-1)
            return if (uid == 2000 && readStartupIdentity()?.rootDropped == true) ROOT
            else entries.firstOrNull { it.uid == uid }
        }

        fun readStartupIdentity(binder: IBinder? = MonetSU.getBinder()): StartupIdentity? {
            binder ?: return null
            val request = Parcel.obtain()
            val reply = Parcel.obtain()
            return try {
                request.writeInterfaceToken(MonetSUApiConstants.BINDER_DESCRIPTOR)
                if (!binder.transact(ServerConstants.BINDER_TRANSACTION_ROOT_DROPPED, request, reply, 0)) return null
                reply.readException()
                val rootDropped = reply.readBoolean()
                // Older services return only the launch identity flag.
                val pid = if (reply.dataAvail() >= Int.SIZE_BYTES) reply.readInt().takeIf { it > 0 } else null
                val session = if (reply.dataAvail() > 0) reply.readString() else null
                StartupIdentity(rootDropped, pid, session)
            } catch (_: Exception) {
                null
            } finally {
                reply.recycle()
                request.recycle()
            }
        }
    }
}

internal enum class StartSource { MANUAL, BOOT, RECOVERY }

internal enum class StartFailure(val retryable: Boolean, @param:StringRes val message: Int) {
    ROOT_DENIED(false, R.string.start_with_root_failed),
    ROOT_DROP_FAILED(false, R.string.ms_root_drop_failed),
    ROOT_BINDER_BLOCKED(false, R.string.ms_root_binder_blocked),
    PAIR_REQUIRED(false, R.string.ms_pair_required),
    DEBUGGING_OFF(false, R.string.ms_diag_debugging_off),
    LOCAL_NETWORK_DENIED(false, R.string.ms_local_network_needed),
    DISCOVERY_TIMEOUT(true, R.string.ms_diag_discovery_timeout),
    DISCOVERY_FAILED(true, R.string.ms_diag_discovery_failed),
    CONNECTION(true, R.string.cannot_connect_port),
    KEY_STORE(false, R.string.adb_error_key_store),
    STARTER_FAILED(true, R.string.ms_diag_starter_failed),
    SERVICE_TIMEOUT(true, R.string.ms_diag_service_timeout),
    OFFLINE_UNAVAILABLE(false, R.string.ms_offline_unavailable),
    TCP_UNAVAILABLE(false, R.string.ms_tcp_unverified),
    UNKNOWN(true, R.string.ms_start_failed)
}

internal class StartException(val reason: StartFailure, cause: Exception? = null) : Exception(reason.name, cause)

/** Every app-initiated command goes through one lock. Automatic starts never replace a live service. */
internal object ServiceStartup {
    const val DISABLE_USB_AFTER_START = "disable_usb_debugging_after_start"
    private const val WIFI_DEBUGGING = "adb_wifi_enabled"
    private const val CONNECT_ATTEMPTS = 3
    private const val SERVICE_READY_TIMEOUT_MS = 18_000L
    private val launchLock = Mutex()
    private val exitLine = Regex("monetsu_starter exit with (-?\\d+)")

    suspend fun <T> withTcpChange(block: suspend () -> T): T = launchLock.withLock { block() }

    suspend fun pairedWirelessPort(): Int =
        findWirelessPort(StartSource.MANUAL, null, allowed = { true }, onWirelessEnabled = {})

    suspend fun start(
        mode: StartMode,
        source: StartSource,
        network: Network? = null,
        allowed: () -> Boolean = { true },
        offline: Boolean = false,
        prepareOnly: Boolean = false,
        replaceRunning: Boolean = false,
        temporaryWireless: Boolean = false,
        requireTcp: Boolean = false,
        output: (String) -> Unit = {},
    ): Boolean {
        val atRequest = liveBinder()
        val origin = "${source.name} / ${when {
            offline -> "OFFLINE"
            prepareOnly -> "WARMUP"
            else -> mode.name
        }}"
        try {
            if (source == StartSource.MANUAL && launchLock.isLocked) {
                output(application.getString(R.string.ms_waiting_service))
            }
            return launchLock.withLock {
                ensureAllowed(allowed)
                if (prepareOnly && OfflineAccess.connection.value != null) return@withLock false
                val before = liveBinder()
                val replace = before != null && before == atRequest && replaceRunning &&
                    !offline && source == StartSource.MANUAL
                if (before != null && !replace) return@withLock false

                var enabledByMonetSU = false
                try {
                    StartupJournal.record(Event.START, origin)
                    withContext(Dispatchers.IO) {
                        if (mode == StartMode.ROOT) {
                            startRoot(output, allowed, replace)
                        } else {
                            startAdbCommand(network, output, allowed, source, offline, prepareOnly,
                                replace, requireTcp) { enabledByMonetSU = true }
                        }
                    }
                    if (prepareOnly) {
                        withTimeoutOrNull(SERVICE_READY_TIMEOUT_MS) { OfflineAccess.connection.filterNotNull().first() }
                            ?: throw StartException(StartFailure.SERVICE_TIMEOUT)
                        ensureAllowed(allowed)
                        StartupJournal.record(Event.OFFLINE_READY, origin)
                        return@withLock true
                    }
                    StartupJournal.record(Event.WAIT_BINDER, origin)
                    output(application.getString(R.string.ms_waiting_service))
                    if (!awaitNewBinder(before, mode, acceptAnyMode = !replace)) {
                        throw StartException(StartFailure.SERVICE_TIMEOUT)
                    }
                    StartupJournal.record(Event.CONNECTED, origin)
                    // A successful service binder can arrive before the authorized
                    // offline helper. Let it publish before displaying startup success.
                    if (mode == StartMode.WIRELESS && OfflineAccess.isEnabled() && !OfflineAccess.canStart()) {
                        val ready = withTimeoutOrNull(5_000L) { OfflineAccess.connection.filterNotNull().first() }
                        if (ready != null && OfflineAccess.canStart()) {
                            StartupJournal.record(Event.OFFLINE_READY, origin)
                        } else {
                            StartupJournal.record(Event.FAILED, "$origin / OFFLINE_UNAVAILABLE")
                            output(application.getString(R.string.ms_offline_unavailable))
                        }
                    }
                    disableUsbDebuggingIfRequested()
                    if (source == StartSource.MANUAL) DebuggingPreferences.enableUsbAfterManualStart(application)
                    true
                } finally {
                    if (temporaryWireless && enabledByMonetSU) {
                        runCatching {
                            Settings.Global.putInt(application.contentResolver, WIFI_DEBUGGING, 0)
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val failure = when (error) {
                is StartException -> error
                is TcpFailure -> StartException(StartFailure.TCP_UNAVAILABLE, error)
                is AdbKeyException -> StartException(StartFailure.KEY_STORE, error)
                is ConnectException -> StartException(StartFailure.CONNECTION, error)
                is SSLProtocolException -> {
                    if (listOf("CERTIFICATE_UNKNOWN", "BAD_CERTIFICATE", "CERTIFICATE_REQUIRED").any {
                            error.message?.contains(it, ignoreCase = true) == true
                        }) {
                        PairingStatus.requirePairing()
                        StartException(StartFailure.PAIR_REQUIRED, error)
                    } else StartException(StartFailure.CONNECTION, error)
                }
                is IOException -> StartException(StartFailure.CONNECTION, error)
                else -> StartException(StartFailure.UNKNOWN, error)
            }
            val technical = failure.cause?.javaClass?.simpleName?.let { " / $it" }.orEmpty()
            StartupJournal.record(Event.FAILED, "$origin / ${failure.reason.name}$technical")
            throw failure
        }
    }

    private fun disableUsbDebuggingIfRequested() {
        if (!MonetSUSettings.getPreferences().getBoolean(DISABLE_USB_AFTER_START, false)) return
        if (application.checkSelfPermission(WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) {
            StartupJournal.record(Event.FAILED, "USB_DEBUGGING_PERMISSION")
            return
        }
        runCatching { Settings.Global.putInt(application.contentResolver, Settings.Global.ADB_ENABLED, 0) }
            .onFailure { StartupJournal.record(Event.FAILED, "USB_DEBUGGING_PERMISSION") }
            .onSuccess { if (!it) StartupJournal.record(Event.FAILED, "USB_DEBUGGING_PERMISSION") }
    }

    private suspend fun ensureAllowed(allowed: () -> Boolean) {
        kotlin.coroutines.coroutineContext.ensureActive()
        if (!allowed()) throw CancellationException("Startup disabled")
    }

    private suspend fun startRoot(output: (String) -> Unit, allowed: () -> Boolean, replace: Boolean) {
        ensureAllowed(allowed)
        output(application.getString(R.string.ms_root_diag_request))
        // The main libsu shell is cached, including a non-root fallback.
        // Retrying must ask the root manager again rather than reuse a denial.
        val shell = try {
            Shell.Builder.create().build()
        } catch (error: Exception) {
            output(application.getString(R.string.ms_root_diag_unavailable, error.javaClass.simpleName))
            throw StartException(StartFailure.ROOT_DENIED, error)
        }
        try {
            if (!shell.isRoot) {
                output(application.getString(R.string.ms_root_diag_denied))
                throw StartException(StartFailure.ROOT_DENIED)
            }
            ensureAllowed(allowed)
            output(application.getString(R.string.ms_root_diag_authorized))
            val command = buildString {
                append(Starter.internalCommand)
                if (!replace) append(" --if-stopped")
                if (MonetSUSettings.getPreferences().getBoolean(MonetSUSettings.ROOT_DROP_TO_SHELL, false)) {
                    append(" --drop-root-to-shell")
                }
            }
            val stdout = mutableListOf<String>()
            val stderr = mutableListOf<String>()
            // Use the same shell whose root identity was checked, and retain
            // stderr rather than hiding native starter failures.
            val result = shell.newJob().add(command).to(stdout, stderr).exec()
            stdout.forEach(output)
            stderr.forEach(output)
            output(application.getString(R.string.ms_root_diag_exit, result.code))
            if (!result.isSuccess) {
                StartupJournal.record(Event.FAILED, "Root / exit=${result.code}")
                throw StartException(when (result.code) {
                    10 -> StartFailure.ROOT_BINDER_BLOCKED
                    11 -> StartFailure.ROOT_DROP_FAILED
                    else -> StartFailure.STARTER_FAILED
                })
            }
        } finally {
            runCatching { shell.close() }
        }
    }

    /**
     * Manual restart may use either previously authorized local transport.
     * A failed connection is safe to fall back from; a sent command is not
     * automatically repeated. Strict TCP boot mode retains its own semantics.
     */
    private suspend fun startAdbCommand(
        network: Network?, output: (String) -> Unit, allowed: () -> Boolean,
        source: StartSource, offline: Boolean, prepareOnly: Boolean, replace: Boolean,
        requireTcp: Boolean, onWirelessEnabled: () -> Unit
    ) {
        val manualFallback = source == StartSource.MANUAL && !prepareOnly && !replace && !requireTcp
        suspend fun startOffline(): Boolean {
            ensureAllowed(allowed)
            if (!OfflineAccess.canStart()) return false
            output(application.getString(R.string.ms_offline_start))
            return try {
                OfflineAccess.start()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { false }
        }
        if (offline && startOffline()) return
        if (offline && !manualFallback) throw StartException(StartFailure.OFFLINE_UNAVAILABLE)
        if (offline) StartupJournal.record(Event.RETRY, "MANUAL / OFFLINE_UNAVAILABLE")

        val port = if (prepareOnly) null else TcpDebugging.selectedPort()
        if (port != null) {
            ensureAllowed(allowed)
            output(application.getString(R.string.ms_tcp_connecting, port))
            val client = try {
                TcpDebugging.connectSelected(port)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!manualFallback) throw error
                // Keep the journal and listener ownership; only its live
                // verification is stale. Never change daemon properties here.
                TcpDebugging.markUnavailable(port)
                StartupJournal.record(Event.RETRY, "MANUAL / TCP_UNAVAILABLE")
                null
            }
            if (client != null) {
                client.use {
                    ensureAllowed(allowed)
                    try {
                        sendWirelessCommand(it, output, false, replace)
                    } catch (_: SocketTimeoutException) {
                        // The shell may have received the command; await binder.
                    }
                }
                return
            }
        }
        if (requireTcp) throw StartException(StartFailure.TCP_UNAVAILABLE)
        if (manualFallback && !offline &&
            Settings.Global.getInt(application.contentResolver, WIFI_DEBUGGING, 0) != 1 &&
            startOffline()) return

        // No new pairing or debugging authorization is granted automatically.
        // Existing preferences still govern restoration of wireless debugging.
        output(application.getString(R.string.ms_wireless_start))
        startWirelessCommand(network, output, allowed, source, prepareOnly, replace, onWirelessEnabled)
    }

    private suspend fun startWirelessCommand(
        network: Network?,
        output: (String) -> Unit,
        allowed: () -> Boolean,
        source: StartSource,
        prepareOnly: Boolean,
        replace: Boolean,
        onWirelessEnabled: () -> Unit,
    ) {
        val key by lazy(LazyThreadSafetyMode.NONE) {
            try {
                AdbKey(PreferenceAdbKeyStore(MonetSUSettings.getPreferences()), "monetsu")
            } catch (error: Exception) {
                throw AdbKeyException(error)
            }
        }
        // The listener can be advertised before adbd is ready to accept a newly paired client.
        // Retry only the connection. Once a command is sent, wait for its result.
        repeat(CONNECT_ATTEMPTS) { attempt ->
            ensureAllowed(allowed)
            if (!replace && !prepareOnly && liveBinder() != null) return
            output(application.getString(R.string.ms_wireless_discovery))
            val endpoint = findWirelessPort(source, network, allowed, onWirelessEnabled,
                allowManualRestore = source == StartSource.MANUAL, preferSystemPort = attempt == 0)
            if (endpoint !in 1..65535) throw StartException(StartFailure.DISCOVERY_FAILED)
            output(application.getString(R.string.ms_connecting_port, endpoint))
            AdbClient("127.0.0.1", endpoint, key).use { client ->
                try {
                    client.connect()
                } catch (error: IOException) {
                    if (attempt == CONNECT_ATTEMPTS - 1) throw error
                    StartupJournal.record(Event.RETRY, "${source.name} / CONNECTION / ${attempt + 2}/$CONNECT_ATTEMPTS")
                    return@use
                }
                PairingStatus.confirm()
                ensureAllowed(allowed)
                if (!replace && !prepareOnly && liveBinder() != null) return
                try {
                    sendWirelessCommand(client, output, prepareOnly, replace)
                } catch (_: SocketTimeoutException) {
                    // A delayed shell reply does not mean the launch failed. Wait for the binder.
                }
                return
            }
            delay(600L * (attempt + 1))
        }
    }

    private fun sendWirelessCommand(client: AdbClient, output: (String) -> Unit, prepareOnly: Boolean, replace: Boolean) {
        val command = buildString {
            append(Starter.internalCommand)
            if (!replace) append(" --if-stopped")
            if (prepareOnly || (OfflineAccess.isEnabled() && OfflineAccess.connection.value == null)) {
                append(if (prepareOnly) " --prepare-offline-only=" else " --prepare-offline=")
                append(UserHandleCompat.myUserId())
            }
        }
        var exitCode: Int? = null
        val tail = StringBuilder()
        client.shellCommand(command) { bytes ->
            val text = bytes.toString(Charsets.UTF_8)
            output(text)
            tail.append(text)
            exitLine.find(tail)?.let { exitCode = it.groupValues[1].toIntOrNull() }
            if (tail.length > 512) tail.delete(0, tail.length - 512)
        }
        if (exitCode?.let { it != 0 } == true) {
            StartupJournal.record(Event.FAILED, "ADB / exit=$exitCode")
            throw StartException(StartFailure.STARTER_FAILED)
        }
    }

    private suspend fun findWirelessPort(
        source: StartSource, network: Network?, allowed: () -> Boolean, onWirelessEnabled: () -> Unit,
        allowManualRestore: Boolean = false,
        preferSystemPort: Boolean = false,
    ): Int = withContext(Dispatchers.Main.immediate) {
            if (!PairingStatus.isPaired()) throw StartException(StartFailure.PAIR_REQUIRED)
            if (MonetSUSettings.getWirelessPort() == null && !LocalNetworkAccess.granted(application)) {
                throw StartException(StartFailure.LOCAL_NETWORK_DENIED)
            }
            val resolver = application.contentResolver
            if (Settings.Global.getInt(resolver, WIFI_DEBUGGING, 0) != 1) {
                // Existing boot behavior is preserved; manual startup can restore
                // only when the user has explicitly enabled the new preference.
                val bootRestore = source == StartSource.BOOT && Build.VERSION.SDK_INT >= 33 &&
                    application.checkSelfPermission(WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED &&
                    !DebugPauseService.isPausingDeveloperOptions(application)
                val manualRestore = allowManualRestore && DebuggingPreferences.canRestoreWireless(application)
                if (!bootRestore && !manualRestore) throw StartException(StartFailure.DEBUGGING_OFF)
                ensureAllowed(allowed)
                val enabled = try {
                    Settings.Global.putInt(resolver, WIFI_DEBUGGING, 1)
                } catch (error: SecurityException) {
                    throw StartException(StartFailure.DEBUGGING_OFF, error)
                }
                if (!enabled) throw StartException(StartFailure.DEBUGGING_OFF)
                onWirelessEnabled()
            }
            MonetSUSettings.getWirelessPort()?.let { return@withContext it }
            // A system-reported local TLS port is only a first candidate; the
            // existing TLS handshake validates the key. Retrying uses mDNS.
            if (preferSystemPort) EnvironmentUtils.getAdbTlsPort()?.let {
                return@withContext it
            }
            StartupJournal.record(Event.DISCOVER, source.name)
            try {
                discoverWirelessPort(source, network, 12_000)
            } catch (error: StartException) {
                StartupJournal.record(Event.RETRY, "${source.name} / ${error.reason.name}")
                delay(500)
                ensureAllowed(allowed)
                // OEMs can publish the local record on an interface other than the job's Wi-Fi network.
                discoverWirelessPort(source, null, 14_000)
            }
        }

    private suspend fun discoverWirelessPort(source: StartSource, network: Network?, timeout: Long): Int {
        val found = CompletableDeferred<Int>()
        val discovery = AdbMdns(application, AdbMdns.TLS_CONNECT) { port ->
            if (port in 1..65535) found.complete(port)
        }
        discovery.discoveryFailed = { code ->
            StartupJournal.record(Event.RETRY, "${source.name} / mDNS=$code")
            found.completeExceptionally(StartException(StartFailure.DISCOVERY_FAILED))
        }
        return try {
            try {
                discovery.start(network)
            } catch (error: RuntimeException) {
                throw StartException(StartFailure.DISCOVERY_FAILED, error)
            }
            withTimeoutOrNull(timeout) { found.await() }
                ?: throw StartException(StartFailure.DISCOVERY_TIMEOUT)
        } finally {
            discovery.discoveryFailed = null
            runCatching { discovery.stop() }
        }
    }

    private fun liveBinder(): IBinder? = MonetSU.getBinder()?.takeIf { it.isBinderAlive }

    private suspend fun awaitNewBinder(previous: IBinder?, mode: StartMode, acceptAnyMode: Boolean): Boolean =
        withTimeoutOrNull(SERVICE_READY_TIMEOUT_MS) {
            var connected = false
            while (!connected) {
                delay(150)
                val current = liveBinder()
                connected = current != null && current != previous && (acceptAnyMode || StartMode.connected() == mode)
            }
            true
        } ?: false
}
