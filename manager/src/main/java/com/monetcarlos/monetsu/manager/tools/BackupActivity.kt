package com.monetcarlos.monetsu.manager.tools

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class BackupActivity : SubpageActivity() {
    private var busy by mutableStateOf(false)
    private var restoreFile by mutableStateOf<Uri?>(null)
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) performBackupAction {
            SettingsBackup.export(this, uri)
            showMessage(R.string.ms_backup_exported)
        }
    }
    private val selectRestore = registerForActivityResult(ActivityResultContracts.OpenDocument()) { restoreFile = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSubpage {
            Page(stringResource(R.string.ms_backup), ::returnToParent) {
                Label(stringResource(R.string.ms_backup_scope), 15, muted())
                Block {
                    Line(stringResource(R.string.ms_backup_export), stringResource(R.string.ms_backup_export_hint)) {
                        if (!busy) export.launch("MonetSU-backup.zip")
                    }
                    Rule()
                    Line(stringResource(R.string.ms_backup_restore), stringResource(R.string.ms_backup_restore_hint)) {
                        if (!busy) selectRestore.launch(arrayOf("application/zip", "application/octet-stream"))
                    }
                }
                if (busy) Label(stringResource(R.string.ms_backup_working), 15, muted())
            }
            restoreFile?.let { uri ->
                Dialog(onDismissRequest = { restoreFile = null }) {
                    val entrance = rememberDialogEntrance()
                    GlassDialogPanel(Modifier.dialogEntrance(entrance)) {
                        FixedDialogLayout(
                            padding = 20.dp, spacing = 14.dp,
                            header = {
                                Label(stringResource(R.string.ms_backup_restore), 22, weight = FontWeight.Bold)
                            },
                            footer = {
                                Action(stringResource(R.string.ms_backup_restore), Modifier.fillMaxWidth(), primary = true) {
                                    restoreFile = null
                                    performBackupAction {
                                        val language = SettingsBackup.restore(this@BackupActivity, uri)
                                        setResult(Activity.RESULT_OK)
                                        MonetSUSettings.applyNightMode(this@BackupActivity)
                                        if (language != AppLanguage.current(this@BackupActivity)) language.applyTo(this@BackupActivity)
                                        showMessage(R.string.ms_backup_restored)
                                        finish()
                                    }
                                }
                                Action(stringResource(R.string.ms_close), Modifier.fillMaxWidth()) { restoreFile = null }
                            },
                        ) {
                            Label(stringResource(R.string.ms_backup_confirm), 15, muted())
                        }
                    }
                }
            }
        }
    }

    private fun performBackupAction(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showMessage(R.string.ms_backup_failed)
            } finally {
                busy = false
            }
        }
    }

    private fun showMessage(id: Int) {
        Toast.makeText(this, id, Toast.LENGTH_SHORT).show()
    }
}
