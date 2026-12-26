// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.starter

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.AppConstants.EXTRA
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.adb.AdbPairingTutorialActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import rikka.lifecycle.viewModels

class StarterActivity : SubpageActivity() {

    private val rootStart by lazy { intent.getBooleanExtra(EXTRA_IS_ROOT, true) }
    private val offlineStart by lazy { intent.getBooleanExtra(EXTRA_OFFLINE, false) }

    private val viewModel by viewModels {
        StarterViewModel(
            if (rootStart) StartMode.ROOT else StartMode.WIRELESS,
            offlineStart,
            intent.getBooleanExtra(EXTRA_REPLACE_RUNNING, false)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    viewModel.state.collect { state ->
                        val keepOn = MonetSUSettings.getPreferences().getBoolean(KEEP_SCREEN_ON_START, false) &&
                            !state.started && state.error == null
                        if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                } finally {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        showSubpage {
            val state by viewModel.state.collectAsState()
            var showDetails by remember { mutableStateOf(false) }
            LaunchedEffect(state.started) {
                if (state.started) {
                    delay(3000)
                    if (!isFinishing) finish()
                }
            }
            Page(stringResource(R.string.ms_start_service), ::returnToParent) {
                val failure = state.error
                val method = when {
                    rootStart -> R.string.ms_root_start
                    offlineStart -> R.string.ms_offline_start
                    TcpDebugging.selectedPort() != null -> R.string.ms_tcp_mode
                    else -> R.string.ms_wireless_start
                }
                val status = when {
                    state.started -> R.string.ms_running
                    failure != null -> R.string.ms_start_error_status
                    else -> R.string.ms_connecting
                }
                Block {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Label(stringResource(method), 14, muted())
                        Label(stringResource(status), 23, weight = FontWeight.Bold)
                        if (state.started) Label(stringResource(R.string.ms_started), 14, muted())
                        if (failure != null) Label(stringResource(failure), 15, muted())
                    }
                }
                Block {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (failure != null) {
                            if (failure == R.string.ms_pair_required) {
                                Action(stringResource(R.string.ms_pair_now), Modifier.fillMaxWidth(), true) {
                                    startActivity(Intent(this@StarterActivity, AdbPairingTutorialActivity::class.java))
                                    finish()
                                }
                            }
                            if (failure == R.string.ms_local_network_needed) {
                                Action(stringResource(R.string.ms_local_network_request), Modifier.fillMaxWidth()) {
                                    runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.fromParts("package", packageName, null))) }
                                }
                            }
                            if (failure in wirelessSettingsErrors) {
                                Action(stringResource(R.string.ms_developer_options), Modifier.fillMaxWidth()) {
                                    runCatching {
                                        startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                            .putExtra(":settings:fragment_args_key", "toggle_adb_wireless"))
                                    }.onFailure {
                                        Toast.makeText(this@StarterActivity, R.string.ms_enable_developer, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            if (failure != R.string.ms_pair_required) {
                                Action(stringResource(R.string.notification_adb_pairing_retry), Modifier.fillMaxWidth(), true) {
                                    showDetails = false
                                    viewModel.start()
                                }
                            }
                        }
                        if (state.report.isNotBlank()) {
                            if (failure != null) {
                                val label = if (showDetails) R.string.ms_hide_details else R.string.ms_details
                                Action(stringResource(label), Modifier.fillMaxWidth()) { showDetails = !showDetails }
                            }
                            if (failure == null || showDetails) {
                                BasicText(state.report, style = TextStyle(color = muted(), fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp, lineHeight = 19.sp))
                            }
                        }
                        Action(stringResource(R.string.ms_return_home), Modifier.fillMaxWidth(), failure == null) {
                            returnToParent()
                        }
                    }
                }
            }
        }
    }

    override fun onPause() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onPause()
    }

    companion object {
        const val KEEP_SCREEN_ON_START = "keep_screen_on_during_startup"
        const val EXTRA_IS_ROOT = "$EXTRA.IS_ROOT"
        const val EXTRA_OFFLINE = "$EXTRA.OFFLINE"
        const val EXTRA_REPLACE_RUNNING = "$EXTRA.REPLACE_RUNNING"
        private val wirelessSettingsErrors = setOf(
            R.string.ms_diag_debugging_off, R.string.ms_diag_discovery_timeout,
            R.string.ms_diag_discovery_failed, R.string.cannot_connect_port
        )
    }
}

private data class StartScreen(
    val report: String = "",
    @StringRes val error: Int? = null,
    val started: Boolean = false,
)

private class StarterViewModel(
    private val mode: StartMode,
    private val offline: Boolean,
    private val replaceRunning: Boolean,
) : ViewModel() {
    private val output = MutableStateFlow(StartScreen())
    val state = output.asStateFlow()
    private var startup: Job? = null

    init {
        start()
    }

    fun start() {
        if (startup?.isActive == true) return
        output.value = StartScreen()
        startup = viewModelScope.launch {
            try {
                ServiceRecovery.runManual(replaceRunning) {
                    ServiceStartup.start(mode, StartSource.MANUAL, offline = offline, replaceRunning = replaceRunning) { line ->
                        output.update {
                            it.copy(report = (it.report + "\n" + line.trimEnd()).takeLast(12_000).trimStart())
                        }
                    }
                }
                output.update {
                    it.copy(started = true)
                }
            } catch (error: StartException) {
                output.update { it.copy(error = error.reason.message) }
            }
        }
    }
}
