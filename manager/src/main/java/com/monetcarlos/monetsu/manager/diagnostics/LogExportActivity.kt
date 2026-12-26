package com.monetcarlos.monetsu.manager.diagnostics

import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import com.monetcarlos.monetsu.manager.GlassDialogPanel
import com.monetcarlos.monetsu.manager.FixedDialogLayout
import com.monetcarlos.monetsu.manager.Action
import com.monetcarlos.monetsu.manager.Label
import com.monetcarlos.monetsu.manager.dialogEntrance
import com.monetcarlos.monetsu.manager.rememberDialogEntrance
import com.monetcarlos.monetsu.manager.SubpageActivity
import com.monetcarlos.monetsu.manager.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

abstract class LogExportActivity : SubpageActivity() {
    private var pendingExport: String? = null

    private val chooseExportFile =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { destination ->
            val report = pendingExport
            pendingExport = null
            if (destination == null || report == null) return@registerForActivityResult
            lifecycleScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        requireNotNull(contentResolver.openOutputStream(destination, "wt")).use { output ->
                            output.write(report.toByteArray(Charsets.UTF_8))
                        }
                    }.isSuccess
                }
                Toast.makeText(
                    this@LogExportActivity,
                    if (saved) R.string.ms_log_exported else R.string.ms_log_action_failed,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingExport = savedInstanceState?.getString("pendingLogExport")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingExport?.let { outState.putString("pendingLogExport", it) }
    }

    protected fun exportLog(filename: String, report: String) {
        if (pendingExport != null) return
        pendingExport = report
        if (runCatching { chooseExportFile.launch(filename) }.isFailure) {
            pendingExport = null
            Toast.makeText(this, R.string.ms_log_action_failed, Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
internal fun ClearLogDialog(onDismiss: () -> Unit, onClear: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val entrance = rememberDialogEntrance()
        GlassDialogPanel(Modifier.dialogEntrance(entrance)) {
            FixedDialogLayout(
                padding = 18.dp, spacing = 12.dp,
                header = {
                    Label(stringResource(R.string.ms_clear_logs_title), 20, weight = FontWeight.SemiBold)
                },
                footer = {
                    Action(stringResource(R.string.ms_clear_logs), Modifier.fillMaxWidth(), danger = true) {
                        onDismiss()
                        onClear()
                    }
                    Action(stringResource(R.string.ms_close), Modifier.fillMaxWidth(), click = onDismiss)
                },
            ) {
                Label(stringResource(R.string.ms_clear_logs_detail), 15)
            }
        }
    }
}
