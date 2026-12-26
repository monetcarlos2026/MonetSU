package com.monetcarlos.monetsu.manager.tools

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R
import com.monetcarlos.monetsu.manager.authorization.AuthorizationManager
import com.monetcarlos.monetsu.manager.utils.UserHandleCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.shizuku.server.IShizukuService

class AppControlsActivity : SubpageActivity() {
    private data class App(val label: String, val info: PackageInfo) {
        val system: Boolean
            get() = (info.applicationInfo?.flags ?: 0) and
                (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }

    private enum class AppScope(val label: Int) {
        ALL(R.string.ms_scope_all), USER(R.string.ms_freeze_scope_user), SYSTEM(R.string.ms_scope_system);
    }
    private val firewall by lazy { intent.getBooleanExtra(EXTRA_FIREWALL, false) }
    private var apps by mutableStateOf<List<App>>(emptyList())
    private var loadingApps by mutableStateOf(true)
    private var appLoadFailed by mutableStateOf(false)
    private var appLoadJob: Job? = null
    private var activePackage by mutableStateOf<String?>(null)
    private var chain by mutableStateOf<Boolean?>(null)
    private var denied by mutableStateOf<Boolean?>(null)
    private var busy by mutableStateOf(false)
    private var error by mutableIntStateOf(0)

    private fun back() {
        if (activePackage != null) activePackage = null else returnToParent()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activePackage = savedInstanceState?.getString(EXTRA_PACKAGE) ?: intent.getStringExtra(EXTRA_PACKAGE)
        val detailBack = object : OnBackPressedCallback(activePackage != null) {
            override fun handleOnBackPressed() { activePackage = null }
        }
        onBackPressedDispatcher.addCallback(this, detailBack)
        showSubpage {
            SideEffect { detailBack.isEnabled = activePackage != null }
            var query by rememberSaveable { mutableStateOf("") }
            var scope by rememberSaveable { mutableStateOf(AppScope.ALL) }
            val title = if (firewall) R.string.ms_firewall else R.string.ms_runtime_permissions
            ShakeGuide(lifecycle, title, if (firewall) R.string.ms_firewall_hint else R.string.ms_runtime_permissions_hint,
                available = !firewall || activePackage == null)
            val app = apps.firstOrNull { it.info.packageName == activePackage }
            val visible = remember(apps, query, scope) {
                val term = query.trim()
                apps.filter { entry ->
                    (scope == AppScope.ALL || entry.system == (scope == AppScope.SYSTEM)) &&
                        (entry.label.contains(term, true) || entry.info.packageName.contains(term, true))
                }
            }
            ScrollViewport { top, bottom ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, top = top + 18.dp, end = 18.dp, bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        PageBackButton(::back)
                        Spacer(Modifier.height(12.dp))
                        val detail = app?.takeUnless { firewall }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            detail?.info?.applicationInfo?.let { AppRowIcon(it, accent()) }
                            Label(detail?.label ?: stringResource(title), 30, weight = FontWeight.Bold)
                        }
                        if (error != 0 && app == null) Label(stringResource(error), 15, muted())
                        if (loadingApps) AppListProgress()
                        if (appLoadFailed) Label(stringResource(R.string.ms_load_failed), 15, muted())
                    }
                    if (firewall || app == null) {
                        item {
                            Label(stringResource(if (firewall) R.string.ms_firewall_hint else R.string.ms_runtime_permissions_hint), 15, muted())
                            if (firewall && chain == false) {
                                Action(stringResource(R.string.ms_firewall_enable), Modifier.fillMaxWidth(), primary = true) {
                                    identity.run { enableFirewall() }
                                }
                            }
                        }
                        item {
                            AppSearchField(query) { query = it }
                        }
                        item {
                            SegmentedOptions(AppScope.entries, scope, { stringResource(it.label) }) { scope = it }
                        }
                        if (!loadingApps && !appLoadFailed && visible.isEmpty()) item {
                            Label(stringResource(R.string.ms_search_empty), 15, muted())
                        }
                        items(visible, key = { it.info.packageName }) { entry ->
                            Block {
                                Line(entry.label, entry.info.packageName, leading = {
                                    entry.info.applicationInfo?.let { AppRowIcon(it, accent()) }
                                }) {
                                    if (!firewall || !busy) {
                                        activePackage = entry.info.packageName
                                        if (firewall) refreshFirewall(entry.info.packageName.takeIf { canControlNetworking(entry.info) })
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            Label(app.info.packageName, 14, muted())
                            Action(stringResource(R.string.ms_runtime_permission_settings), Modifier.fillMaxWidth(), primary = true) {
                                openAppSettings(app.info.packageName)
                            }
                        }
                        val permissions = runtimePermissions(app.info)
                        if (permissions.isEmpty()) item {
                            Label(stringResource(R.string.ms_no_runtime_permissions), 15, muted())
                        }
                        items(permissions) { permission ->
                            Block {
                                Row(Modifier.fillMaxWidth().padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Label(permission.first, 17, weight = FontWeight.Medium)
                                        Label(permission.second, 13, muted())
                                    }
                                    if (app.info.packageName != packageName && MonetSU.pingBinder()) {
                                        Switch(permission.third, permission.first, optimistic = false) { grant ->
                                            identity.run { changeRuntimePermission(app.info, permission.second, grant) }
                                        }
                                    } else {
                                        Label(stringResource(if (permission.third) R.string.ms_filter_granted
                                            else R.string.ms_filter_not_granted), 13, muted())
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (firewall && app != null) FirewallDialog(app)
        }
    }

    @Composable
    private fun FirewallDialog(app: App) {
        val pkg = app.info.packageName
        val rule = denied
        val editable = canControlNetworking(app.info)
        val shared = editable && apps.count { it.info.applicationInfo?.uid == app.info.applicationInfo?.uid } > 1
        Dialog(onDismissRequest = ::back) {
            val entrance = rememberDialogEntrance()
            GlassDialogPanel(Modifier.dialogEntrance(entrance)) {
                FixedDialogLayout(
                    padding = 20.dp, spacing = 14.dp,
                    header = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            app.info.applicationInfo?.let { AppRowIcon(it, accent()) }
                            Column(Modifier.weight(1f)) {
                                Label(app.label, 20, weight = FontWeight.SemiBold)
                                Label(pkg, 13, muted())
                            }
                        }
                    },
                    footer = {
                        if (editable && !busy) {
                            if (chain == false) {
                                Action(stringResource(R.string.ms_firewall_enable), Modifier.fillMaxWidth(), primary = true) {
                                    identity.run { enableFirewall(pkg) }
                                }
                            } else if (chain == true && rule != null) {
                                val action = if (rule) R.string.ms_firewall_allow else R.string.ms_firewall_block
                                Action(stringResource(action), Modifier.fillMaxWidth(), primary = !rule, danger = rule) {
                                    identity.run { changeFirewall(pkg) { command ->
                                        val current = currentPackage(pkg)
                                        check(canControlNetworking(current) &&
                                            current.applicationInfo?.uid == app.info.applicationInfo?.uid &&
                                            current.firstInstallTime == app.info.firstInstallTime)
                                        check(command("get-package-networking-enabled $pkg") ==
                                            "$pkg:${if (rule) "deny" else "allow"}")
                                        command("set-package-networking-enabled $rule $pkg")
                                        check(command("get-package-networking-enabled $pkg") ==
                                            "$pkg:${if (rule) "allow" else "deny"}")
                                    } }
                                }
                            }
                        }
                        Action(stringResource(R.string.ms_close), Modifier.fillMaxWidth(), click = ::back)
                    },
                ) {
                    val status = when {
                        !editable -> R.string.ms_firewall_system_managed
                        busy -> R.string.ms_firewall_checking
                        rule == true -> R.string.ms_firewall_blocked
                        rule == false -> R.string.ms_firewall_allowed
                        chain == false -> R.string.ms_firewall_hint
                        else -> R.string.ms_firewall_unavailable
                    }
                    Label(stringResource(status), 15, muted())
                    if (shared) Label(stringResource(R.string.ms_firewall_shared_uid), 13, muted())
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appLoadJob?.cancel()
        loadingApps = true
        appLoadFailed = false
        appLoadJob = lifecycleScope.launch {
            try {
                apps = withContext(Dispatchers.IO) {
                    val packages = runCatching { AuthorizationManager.getInstalledPackages(!firewall) }
                        .getOrElse { packageManager.getInstalledPackages(PackageManager.GET_PERMISSIONS) }
                    packages.distinctBy { it.applicationInfo?.uid to it.packageName }
                        .filter { info ->
                            val uid = info.applicationInfo?.uid ?: return@filter false
                            UserHandle.getUserHandleForUid(uid) == Process.myUserHandle() &&
                                (!firewall || isFirewallPackage(info.packageName))
                        }
                        .map { info -> App(runCatching {
                            info.applicationInfo?.loadLabel(packageManager)?.toString()
                        }.getOrNull() ?: info.packageName, info) }
                        .distinctBy { it.info.packageName }
                        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                }
                loadingApps = false
                if (firewall) refreshFirewall(apps.firstOrNull {
                    it.info.packageName == activePackage && canControlNetworking(it.info)
                }?.info?.packageName)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                appLoadFailed = true
                loadingApps = false
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(EXTRA_PACKAGE, activePackage)
        super.onSaveInstanceState(outState)
    }

    private fun runtimePermissions(info: PackageInfo): List<Triple<String, String, Boolean>> =
        info.requestedPermissions.orEmpty().mapIndexedNotNull { index, name ->
            val permission = runCatching { packageManager.getPermissionInfo(name, 0) }.getOrNull() ?: return@mapIndexedNotNull null
            if (permission.protection != PermissionInfo.PROTECTION_DANGEROUS) return@mapIndexedNotNull null
            val flags = info.requestedPermissionsFlags?.getOrNull(index) ?: 0
            Triple(permission.loadLabel(packageManager).toString(), name,
                flags and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0)
        }

    private fun openAppSettings(pkg: String) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)))
    }

    private fun changeRuntimePermission(target: PackageInfo, permission: String, grant: Boolean) {
        if (busy) return
        val pkg = target.packageName
        if (pkg == packageName || !PACKAGE.matches(pkg) || !PACKAGE.matches(permission)) return
        busy = true
        lifecycleScope.launch {
            try {
                val current = withContext(Dispatchers.IO) {
                    val binder = checkNotNull(MonetSU.getBinder())
                    val before = currentPackage(pkg)
                    val uid = checkNotNull(before.applicationInfo).uid
                    check(uid == target.applicationInfo?.uid && before.firstInstallTime == target.firstInstallTime)
                    check(UserHandle.getUserHandleForUid(uid) == Process.myUserHandle())
                    val status = runtimePermissions(before).first { it.second == permission }
                    if (status.third != grant) {
                        val action = if (grant) "grant" else "revoke"
                        val result = runShell(IShizukuService.Stub.asInterface(binder),
                            "/system/bin/pm $action --user ${UserHandleCompat.myUserId()} $pkg $permission",
                            allowRoot = true)
                        check(result.exitCode == 0)
                    }
                    currentPackage(pkg)
                }
                apps = apps.map { if (it.info.packageName == pkg) it.copy(info = current) else it }
                check(runtimePermissions(current).any { it.second == permission && it.third == grant })
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(this@AppControlsActivity, R.string.ms_permission_update_failed, Toast.LENGTH_SHORT).show()
            } finally {
                busy = false
            }
        }
    }

    private fun currentPackage(name: String): PackageInfo =
        try {
            packageManager.getPackageInfo(name, PackageManager.GET_PERMISSIONS)
        } catch (_: PackageManager.NameNotFoundException) {
            AuthorizationManager.getInstalledPackages(requestedPermissions = true).first { it.packageName == name }
        }

    private fun isFirewallPackage(pkg: String): Boolean =
        pkg != packageName && (pkg == "android" || PACKAGE.matches(pkg))

    private fun canControlNetworking(info: PackageInfo): Boolean {
        val uid = info.applicationInfo?.uid ?: return false
        // The connectivity command resolves packages in the device owner user and targets UIDs.
        return UserHandleCompat.myUserId() == 0 && uid in Process.FIRST_APPLICATION_UID..Process.LAST_APPLICATION_UID &&
            isFirewallPackage(info.packageName)
    }

    private fun refreshFirewall(pkg: String?) = changeFirewall(pkg) { }

    private fun enableFirewall(pkg: String? = null) = changeFirewall(pkg) { command ->
        check(command("get-chain3-enabled") == "chain:disabled")
        command("set-chain3-enabled true")
    }

    private fun changeFirewall(pkg: String? = null, change: suspend (suspend (String) -> String) -> Unit) {
        if (busy) return
        busy = true
        error = 0
        denied = null
        lifecycleScope.launch {
            try {
                val binder = checkNotNull(MonetSU.getBinder())
                val command: suspend (String) -> String = { args ->
                    val result = runShell(IShizukuService.Stub.asInterface(binder), "/system/bin/cmd connectivity $args")
                    check(result.exitCode == 0)
                    result.output.trim()
                }
                change(command)
                chain = when (command("get-chain3-enabled")) {
                    "chain:enabled" -> true
                    "chain:disabled" -> false
                    else -> null
                }
                check(chain != null)
                if (pkg != null && isFirewallPackage(pkg) && chain == true) {
                    denied = when (command("get-package-networking-enabled $pkg")) {
                        "$pkg:deny" -> true
                        "$pkg:allow" -> false
                        else -> null
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                chain = null
                error = R.string.ms_firewall_unavailable
            } finally {
                busy = false
            }
        }
    }

    companion object {
        const val EXTRA_FIREWALL = "firewall"
        const val EXTRA_PACKAGE = "package"
        private val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    }
}
