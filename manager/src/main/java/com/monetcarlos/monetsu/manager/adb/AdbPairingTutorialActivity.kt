// Modified for MonetSU by MonetCarlos. See NOTICE.
package com.monetcarlos.monetsu.manager.adb

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.manager.starter.StarterActivity

class AdbPairingTutorialActivity : SubpageActivity() {
    private var ready by mutableStateOf(false)
    private var localNetworkGranted by mutableStateOf(false)
    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        localNetworkGranted = LocalNetworkAccess.granted(this)
        if (localNetworkGranted && ready && PairingStatus.phase.value == PairingStatus.Phase.READY) search()
    }
    private var foreground by mutableStateOf(false)
    private var startArmed by mutableStateOf(false)
    private var armedGeneration = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSubpage {
            ShakeGuide(lifecycle, R.string.ms_pair_guide, R.string.ms_pair_step_submit)
            val stage by PairingStatus.phase.collectAsState()
            val generation by PairingStatus.generation.collectAsState()
            LaunchedEffect(stage, foreground, startArmed, generation) {
                if (foreground && startArmed && stage == PairingStatus.Phase.PAIRED && generation > armedGeneration) {
                    startArmed = false
                    if (MonetSUSettings.getPreferences().getBoolean(PairingStatus.START_AFTER_PAIR, false) &&
                        !MonetSU.pingBinder()) identity.run {
                        startActivity(Intent(this@AdbPairingTutorialActivity, StarterActivity::class.java)
                            .putExtra(StarterActivity.EXTRA_IS_ROOT, false))
                        finish()
                    }
                }
            }
            Page(stringResource(R.string.ms_pair_title),::returnToParent) {
                Block {
                    Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(13.dp)) {
                        if (!localNetworkGranted) {
                            Label(stringResource(R.string.ms_local_network_permission), 19, weight = FontWeight.SemiBold)
                            Label(stringResource(R.string.ms_local_network_needed), 15, muted())
                            Action(stringResource(R.string.ms_local_network_request), Modifier.fillMaxWidth(), true) {
                                if (MonetSUSettings.getPreferences().getBoolean(LocalNetworkAccess.REQUESTED, false) &&
                                    !shouldShowRequestPermissionRationale(LocalNetworkAccess.PERMISSION)) {
                                    runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", packageName, null))) }
                                } else {
                                    MonetSUSettings.getPreferences().edit().putBoolean(LocalNetworkAccess.REQUESTED, true).apply()
                                    permissionRequest.launch(LocalNetworkAccess.PERMISSION)
                                }
                            }
                        } else if (stage == PairingStatus.Phase.PAIRED) {
                            Label(stringResource(R.string.notification_adb_pairing_succeed_title), 19, weight = FontWeight.SemiBold)
                            Label(stringResource(R.string.notification_adb_pairing_succeed_text), 15, muted())
                            Action(stringResource(R.string.ms_return_home), Modifier.fillMaxWidth(), true) { returnToParent() }
                            Action(stringResource(R.string.ms_pair_again), Modifier.fillMaxWidth()) { search() }
                        } else if (!ready) {
                            Label(stringResource(R.string.ms_allow_notifications),19,weight=FontWeight.SemiBold)
                            Label(stringResource(R.string.ms_notification_hint),15,muted())
                            Action(stringResource(R.string.ms_notification_settings),Modifier.fillMaxWidth(),true) {
                                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
                            }
                        } else {
                            val title = when (stage) {
                                PairingStatus.Phase.SEARCHING -> R.string.ms_pair_waiting
                                PairingStatus.Phase.CODE_FOUND -> R.string.notification_adb_pairing_service_found_title
                                PairingStatus.Phase.CONNECTING -> R.string.notification_adb_pairing_working_title
                                PairingStatus.Phase.FAILED -> R.string.notification_adb_pairing_failed_title
                                else -> R.string.ms_pair_ready
                            }
                            Label(stringResource(title), 19, weight = FontWeight.SemiBold)
                            Action(stringResource(R.string.ms_open_developer),Modifier.fillMaxWidth(),true) {
                                runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                    .putExtra(":settings:fragment_args_key","toggle_adb_wireless")) }
                                    .onFailure { Toast.makeText(this@AdbPairingTutorialActivity,getString(R.string.ms_enable_developer),Toast.LENGTH_SHORT).show() }
                            }
                            if (stage != PairingStatus.Phase.CONNECTING && stage != PairingStatus.Phase.CODE_FOUND) {
                                Action(stringResource(R.string.ms_scan_again), Modifier.fillMaxWidth()) { search() }
                            }
                        }
                    }
                }
                Block {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                        Label(stringResource(R.string.ms_pair_guide), 19, weight = FontWeight.SemiBold)
                        val steps = listOf(
                            R.string.ms_pair_step_developer, R.string.ms_pair_step_wifi,
                            R.string.ms_pair_step_code, R.string.ms_pair_step_submit,
                        )
                        steps.forEachIndexed { index, step ->
                            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Label((index + 1).toString(), 15, accent(), FontWeight.SemiBold)
                                Label(stringResource(step), 15, modifier = Modifier.weight(1f))
                            }
                        }
                        val linkLabel = stringResource(R.string.ms_pair_reference)
                        Action(linkLabel, Modifier.fillMaxWidth()) { openWebLink(referenceUri(), linkLabel) }
                    }
                }
            }
        }
    }

    private fun referenceUri(): Uri {
        val locale = resources.configuration.locales[0]
        val section = when {
            locale.language != "zh" -> ""
            locale.script == "Hant" || locale.country in listOf("TW", "HK", "MO") -> "zh-hant/"
            else -> "zh-hans/"
        }
        return Uri.parse("https://shizuku.rikka.app/${section}guide/setup/")
    }
    private fun search() {
        if (!LocalNetworkAccess.granted(this)) return
        armedGeneration = PairingStatus.generation.value
        val started = runCatching { startForegroundService(AdbPairingService.startIntent(this)) != null }.getOrDefault(false)
        startArmed = started && MonetSUSettings.getPreferences().getBoolean(PairingStatus.START_AFTER_PAIR, false)
        if (!started) Toast.makeText(this, R.string.ms_pair_start_failed, Toast.LENGTH_LONG).show()
    }
    override fun onResume() {
        super.onResume()
        foreground = true
        localNetworkGranted = LocalNetworkAccess.granted(this)
        val nm = getSystemService(NotificationManager::class.java)
        val channel = nm.getNotificationChannel(AdbPairingService.notificationChannel)
        ready = nm.areNotificationsEnabled() && channel?.importance != NotificationManager.IMPORTANCE_NONE
        if (ready && localNetworkGranted && PairingStatus.phase.value == PairingStatus.Phase.READY) search()
    }

    override fun onPause() {
        foreground = false
        super.onPause()
    }
}
