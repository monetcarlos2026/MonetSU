package com.monetcarlos.monetsu.manager.tools

import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.UserManager
import android.util.Log
import android.widget.Toast
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.dhizuku.DhizukuBridge

class DeviceOwnerActivity : SubpageActivity() {
    private enum class Owner(val label: Int) {
        DEVICE(R.string.ms_device_owner), PROFILE(R.string.ms_profile_owner),
    }

    private var deviceOwner by mutableStateOf<String?>(null)
    private var profileOwner by mutableStateOf<String?>(null)
    private var adminActive by mutableStateOf(false)
    private var managedProfile by mutableStateOf(false)
    private var bridgeEnabled by mutableStateOf(false)
    private var removing by mutableStateOf(false)
    private var removalMessage by mutableStateOf<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSubpage {
            ShakeGuide(lifecycle, R.string.ms_device_owner, R.string.ms_dhizuku_owner_required)
            Page(stringResource(R.string.ms_device_owner), ::returnToParent) {
                var selected by remember { mutableStateOf(Owner.DEVICE) }
                SegmentedOptions(Owner.entries, selected, { stringResource(it.label) }) { selected = it }
                var confirmRemoval by remember { mutableStateOf<Owner?>(null) }
                val owner = if (selected == Owner.DEVICE) deviceOwner else profileOwner
                val ordinaryAdmin = selected == Owner.DEVICE && adminActive &&
                    deviceOwner != packageName && profileOwner != packageName
                val isOwner = owner == packageName
                val managedOwner = isOwner && selected == Owner.PROFILE && managedProfile
                val detail = if (selected == Owner.DEVICE) R.string.ms_device_owner_scope
                    else R.string.ms_profile_owner_scope
                Block {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Label(stringResource(selected.label), 18, weight = FontWeight.SemiBold)
                        Label(owner ?: stringResource(if (ordinaryAdmin) R.string.ms_owner_admin_only
                            else R.string.ms_device_owner_none), 15)
                        Label(stringResource(detail), 15, muted())
                    }
                }
                if (isOwner && adminActive && !removing) {
                    Block {
                        Row(Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Label(stringResource(R.string.ms_dhizuku_bridge), 17, weight = FontWeight.SemiBold)
                                Label(stringResource(R.string.ms_dhizuku_bridge_scope), 13, muted())
                            }
                            Switch(bridgeEnabled, stringResource(R.string.ms_dhizuku_bridge), optimistic = false) { value ->
                                identity.run { DhizukuBridge.setEnabled(value); bridgeEnabled = value }
                            }
                        }
                    }
                }
                if (removing) {
                    Label(stringResource(R.string.ms_owner_removing), 15, muted())
                } else if (managedOwner) {
                    Label(stringResource(R.string.ms_owner_managed_profile_notice), 14, muted())
                } else if (isOwner || ordinaryAdmin) {
                    Block {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Label(stringResource(R.string.ms_owner_remove), 18, weight = FontWeight.SemiBold)
                            Label(stringResource(R.string.ms_owner_remove_detail), 14, muted())
                            Action(stringResource(R.string.ms_owner_remove), Modifier.fillMaxWidth(), danger = true) {
                                confirmRemoval = selected
                            }
                        }
                    }
                } else if (owner == null) {
                    val operation = if (selected == Owner.DEVICE) "set-device-owner" else "set-profile-owner"
                    val command = "adb shell dpm $operation " + DhizukuBridge.admin(this@DeviceOwnerActivity).flattenToShortString()
                    Label(stringResource(R.string.ms_dhizuku_owner_required), 14, muted())
                    Label(stringResource(R.string.ms_owner_provision_notice), 14, muted())
                    Label(command, 14, accent())
                    Action(stringResource(R.string.ms_copy_command), Modifier.fillMaxWidth()) {
                        getSystemService(ClipboardManager::class.java).setPrimaryClip(
                            ClipData.newPlainText("MonetSU", command))
                        Toast.makeText(this@DeviceOwnerActivity, R.string.ms_command_copied, Toast.LENGTH_SHORT).show()
                    }
                }
                removalMessage?.let { message ->
                    Label(stringResource(message), 15, muted())
                    if (message == R.string.ms_owner_removed) {
                        Action(stringResource(R.string.ms_owner_open_app_info), Modifier.fillMaxWidth()) {
                            runCatching {
                                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", packageName, null)))
                            }
                        }
                    }
                }
                confirmRemoval?.let { role ->
                    Dialog(onDismissRequest = { confirmRemoval = null }) {
                        val entrance = rememberDialogEntrance()
                        GlassDialogPanel(Modifier.dialogEntrance(entrance)) {
                            FixedDialogLayout(
                                padding = 18.dp, spacing = 12.dp,
                                header = {
                                    Label(stringResource(R.string.ms_owner_remove), 20, weight = FontWeight.SemiBold)
                                },
                                footer = {
                                    Action(stringResource(R.string.ms_owner_remove), Modifier.fillMaxWidth(), danger = true) {
                                        confirmRemoval = null
                                        removeOwnAdmin(role)
                                    }
                                    Action(stringResource(R.string.ms_close), Modifier.fillMaxWidth()) {
                                        confirmRemoval = null
                                    }
                                },
                            ) {
                                Label(stringResource(R.string.ms_owner_remove_detail), 15)
                            }
                        }
                    }
                }
                Action(stringResource(R.string.ms_device_owner_guide), Modifier.fillMaxWidth()) {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://developer.android.com/work/dpc/provisioning")))
                    }
                }
                Action(stringResource(R.string.ms_device_admin_settings), Modifier.fillMaxWidth(), primary = true) {
                    openDeviceSettings()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshOwners()
        if (!removing && removalMessage != null) {
            val cleared = deviceOwner != packageName && profileOwner != packageName && !adminActive
            removalMessage = when {
                cleared -> R.string.ms_owner_removed
                removalMessage == R.string.ms_owner_removed -> null
                else -> removalMessage
            }
        }
    }

    private fun refreshOwners() {
        val policy = getSystemService(DevicePolicyManager::class.java)
        val admins = policy.activeAdmins.orEmpty()
        // Check our own role directly, even if the active-admin list is incomplete.
        deviceOwner = if (policy.isDeviceOwnerApp(packageName)) packageName
            else admins.firstOrNull { policy.isDeviceOwnerApp(it.packageName) }?.packageName
        profileOwner = if (policy.isProfileOwnerApp(packageName)) packageName
            else admins.firstOrNull { policy.isProfileOwnerApp(it.packageName) }?.packageName
        adminActive = policy.isAdminActive(DhizukuBridge.admin(this))
        managedProfile = getSystemService(UserManager::class.java).isManagedProfile
        bridgeEnabled = DhizukuBridge.enabled()
    }

    // The public self-removal APIs are deprecated/test-oriented. Never use a
    // privileged shell, remove another app's owner, or wipe a managed profile.
    @Suppress("DEPRECATION")
    private fun removeOwnAdmin(role: Owner) {
        if (removing) return
        removing = true
        removalMessage = null
        lifecycleScope.launch {
            try {
                val policy = getSystemService(DevicePolicyManager::class.java)
                val admin = DhizukuBridge.admin(this@DeviceOwnerActivity)
                val device = policy.isDeviceOwnerApp(packageName)
                val profile = policy.isProfileOwnerApp(packageName)
                val active = policy.isAdminActive(admin)
                val clearDevice = role == Owner.DEVICE && device && active
                val clearProfile = role == Owner.PROFILE && profile && active &&
                    !getSystemService(UserManager::class.java).isManagedProfile
                val clearAdmin = role == Owner.DEVICE && active && !device && !profile
                check(clearDevice || clearProfile || clearAdmin) { "MonetSU no longer holds this removable role" }

                // Revoke compatibility clients before relinquishing the role.
                DhizukuBridge.setEnabled(false)
                bridgeEnabled = false
                when {
                    clearDevice -> policy.clearDeviceOwnerApp(packageName)
                    clearProfile -> policy.clearProfileOwner(admin)
                    clearAdmin -> policy.removeActiveAdmin(admin)
                }

                // Android may finish admin removal asynchronously after onDisabled.
                var cleared = false
                var ordinaryRemovalRequested = clearAdmin
                for (attempt in 0..20) {
                    refreshOwners()
                    val ownerCleared = deviceOwner != packageName && profileOwner != packageName
                    if (ownerCleared && !adminActive) {
                        cleared = true
                        break
                    }
                    // Some implementations may leave a regular administrator
                    // behind. Only request its removal once the owner is gone.
                    if (attempt >= 4 && ownerCleared && adminActive && !ordinaryRemovalRequested) {
                        ordinaryRemovalRequested = true
                        policy.removeActiveAdmin(admin)
                    }
                    delay(250)
                }
                removalMessage = if (cleared) R.string.ms_owner_removed else R.string.ms_owner_remove_failed
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("DeviceOwnerActivity", "Self-removal did not complete", failure)
                removalMessage = R.string.ms_owner_remove_failed
            } finally {
                removing = false
                refreshOwners()
            }
        }
    }

    private fun openDeviceSettings() {
        val opened = runCatching { startActivity(Intent("android.settings.DEVICE_ADMIN_SETTINGS")) }
        if (opened.isFailure) runCatching { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
    }
}
