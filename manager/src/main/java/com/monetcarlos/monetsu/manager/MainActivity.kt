package com.monetcarlos.monetsu.manager

import android.app.ActivityManager
import android.content.*
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Parcel
import android.os.PowerManager
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.*
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import com.monetcarlos.monetsu.manager.adb.*
import com.monetcarlos.monetsu.manager.tools.SHELL_UID
import com.monetcarlos.monetsu.manager.tools.ToolsPanels
import com.monetcarlos.monetsu.manager.tools.SystemToolsActivity
import com.monetcarlos.monetsu.manager.tools.WifiShareActivity
import com.monetcarlos.monetsu.manager.authorization.AuthorizationManager
import com.monetcarlos.monetsu.manager.authorization.AppAuthorizationDiagnostics
import com.monetcarlos.monetsu.manager.authorization.AppPermission
import com.monetcarlos.monetsu.manager.authorization.AppInventoryUnavailable
import com.monetcarlos.monetsu.manager.accessibility.AccessibilityManagerActivity
import com.monetcarlos.monetsu.manager.accessibility.AccessibilityModeActivity
import com.monetcarlos.monetsu.manager.accessibility.MonetSUAccessibilityService
import com.monetcarlos.monetsu.manager.automation.AutomationActivity
import com.monetcarlos.monetsu.manager.tools.AppControlsActivity
import com.monetcarlos.monetsu.manager.tools.BackupActivity
import com.monetcarlos.monetsu.manager.tools.DeviceOwnerActivity
import com.monetcarlos.monetsu.manager.tools.DebugPauseActivity
import com.monetcarlos.monetsu.manager.authorization.CompatibilityPlugin
import com.monetcarlos.monetsu.manager.dhizuku.DhizukuBridge
import com.monetcarlos.monetsu.RuntimeLog
import com.monetcarlos.monetsu.manager.diagnostics.CrashLogActivity
import com.monetcarlos.monetsu.manager.diagnostics.Diagnostics
import com.monetcarlos.monetsu.manager.diagnostics.RuntimeLogsActivity
import com.monetcarlos.monetsu.manager.freeze.FreezeAppsActivity
import com.monetcarlos.monetsu.manager.glass.*
import com.monetcarlos.monetsu.manager.ktx.*
import com.monetcarlos.monetsu.manager.receiver.BootStartupJob
import com.monetcarlos.monetsu.manager.receiver.BootMode
import com.monetcarlos.monetsu.manager.shell.ShellTutorialActivity
import com.monetcarlos.monetsu.manager.starter.*
import com.monetcarlos.monetsu.server.ClientProvider
import com.monetcarlos.monetsu.server.IndependentAdbApp
import com.monetcarlos.monetsu.server.ServerConstants
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

private data class Client(
    val name: String,
    val app: ApplicationInfo,
    val permission: AppPermission?,
    val shizukuCompatible: Boolean,
    val independentAdb: IndependentAdbApp?,
    val independentAdbRunning: Boolean?,
) {
    val pkg get() = app.packageName
    val uid get() = app.uid
    val supportsAuthorization get() = permission != null
    val granted get() = permission?.granted == true
    val hasActiveAccess get() = granted || independentAdbRunning == true
    val isSystemApp get() = app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
}

private enum class AppScope(@StringRes val label: Int) {
    SUPPORTED(R.string.ms_scope_supported),
    ALL(R.string.ms_scope_all),
    SYSTEM(R.string.ms_scope_system);

    fun includes(client: Client) = when (this) {
        SUPPORTED -> client.supportsAuthorization || client.independentAdbRunning == true
        ALL -> true
        SYSTEM -> client.isSystemApp
    }
}

private enum class AppFilter(@StringRes val label: Int) {
    ALL(R.string.ms_filter_all),
    GRANTED(R.string.ms_filter_granted),
    NOT_GRANTED(R.string.ms_filter_not_granted);

    fun includes(client: Client) = when (this) {
        ALL -> true
        GRANTED -> client.hasActiveAccess
        NOT_GRANTED -> client.supportsAuthorization && !client.hasActiveAccess
    }
}
private enum class Appearance(@StringRes val label: Int, val nightMode: Int) {
    LIGHT(R.string.ms_light, AppCompatDelegate.MODE_NIGHT_NO),
    DARK(R.string.ms_dark, AppCompatDelegate.MODE_NIGHT_YES),
    SYSTEM(R.string.ms_follow_system, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
}

private const val SERVICE_SUBJECT_GENDER_KEY = "service_subject_gender"
private const val HIDDEN_DOCK_TABS_KEY = "hidden_dock_tabs"
private const val FIRST_OPENED_AT_KEY = "first_opened_at"
private const val MILLIS_PER_DAY = 86_400_000L

private enum class ServiceSubjectGender(@StringRes val label: Int) {
    FEMALE(R.string.ms_gender_female),
    MALE(R.string.ms_gender_male),
    INTERSEX(R.string.ms_gender_intersex),
    OTHER(R.string.ms_gender_other),
    UNSET(R.string.ms_gender_unset)
}

private enum class Sheet(@StringRes val title: Int) {
    APPEARANCE(R.string.ms_appearance),
    ACCENT_COLOR(R.string.ms_accent_color),
    APP_ICON(R.string.ms_app_icon),
    APP_ICON_PIN(R.string.ms_app_icon_pin_title),
    UPDATES(R.string.ms_update_title),
    BOOT_MODE(R.string.ms_boot_modes),
    LANGUAGE(R.string.ms_language),
    INITIAL_GENDER(R.string.ms_gender_first_title),
    SERVICE_SUBJECT_GENDER(R.string.ms_gender_personalization),
    DOCK_TABS(R.string.ms_dock_tabs),
    CLEAR_CACHE(R.string.ms_clear_cache),
    STOP(R.string.ms_stop_service),
    STOP_ACCESSIBILITY(R.string.ms_stop_service),
    COMPUTER(R.string.ms_computer_start),
    ROOT(R.string.ms_root_start),
    WIRELESS_PORT(R.string.ms_wireless_port),
    STARTUP_OPTIONS(R.string.ms_start_methods),
    HUAWEI_COMPAT(R.string.ms_huawei_compat_title),
    ABOUT(R.string.ms_about),
    LICENSES(R.string.ms_licenses),
    APP_STATUS_FILTER(R.string.ms_app_status_filter),
    APP_ACCESS(R.string.ms_app_access_options),
    AUTHORIZATION_DIAGNOSTICS(R.string.ms_authorization_diagnostics),
    SHIZUKU_COMPAT(R.string.ms_compat_plugins),
    APP_ACCESS_UNAVAILABLE(R.string.ms_app_authorization_unsupported),
    ADB_ACTIVATION(R.string.ms_adb_activation),
    ADB_STOP(R.string.ms_adb_service_stop),
    BATCH_REVOKE(R.string.ms_batch_revoke)
}

private val CompatibilityPlugin.State.label: Int get() = when (this) {
    CompatibilityPlugin.State.ABSENT -> R.string.ms_shizuku_compat_absent
    CompatibilityPlugin.State.INSTALLED -> R.string.ms_shizuku_compat_installed
    CompatibilityPlugin.State.CONFLICT -> R.string.ms_shizuku_compat_conflict
}

private class DetailPage(
    val sheet: Sheet,
    val document: String?,
    val replacesDialog: Boolean,
    val back: BackMotion,
    val app: Client?,
)

private data class RunningService(
    val uid: Int,
    val pid: Int?,
    val apiVersion: Int,
    val apiPatch: Int,
    val rootDropped: Boolean,
) {
    val launchMode: String
        get() = when (uid) {
            0 -> "Root"
            2000 -> if (rootDropped) "Shell" else "ADB"
            else -> "UID $uid"
        }
}

class MainActivity : LocalizedActivity() {
    private var tab by mutableIntStateOf(0)
    private var hiddenDockTabs by mutableStateOf(emptySet<String>())
    private var firstInstalledAt = 0L
    private var cacheUsage by mutableStateOf<AppCache.Scan?>(null)
    private var cacheClearing by mutableStateOf(false)
    private val toolsDelegate = lazy { ToolsPanels(this, lifecycleScope) }
    private val tools by toolsDelegate
    private var localNetworkGranted by mutableStateOf(false)
    private var localNetworkPromptInFlight = false
    private val requestLocalNetwork = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        localNetworkPromptInFlight = false
        localNetworkGranted = LocalNetworkAccess.granted(this)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) requestDefaultNotificationPermissionOnce()
    }
    private val requestStopNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) ServiceStatusNotification.syncFromForeground(this)
        }
    private val backupSettings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) recreate()
    }

    private val modulePicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) tools.importModules(uris)
    }
    private var loggingEnabled by mutableStateOf(true)
    private var appearance by mutableStateOf(Appearance.SYSTEM)
    private var iconStyle by mutableStateOf(LauncherIconStyle.SYSTEM)
    private var configuredWirelessPort by mutableStateOf<Int?>(null)
    private var updateChannel by mutableStateOf(UpdateChannel.GITHUB)
    private var autoUpdates by mutableStateOf(true)
    private var checkingUpdate by mutableStateOf(false)
    private var availableUpdate by mutableStateOf<UpdateFeed.Release?>(null)
    private var updateJob: Job? = null
    private var shortcutPhoto by mutableStateOf<Bitmap?>(null)
    private var shortcutPinRequested by mutableStateOf(false)
    private val iconPreferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == LauncherIcons.STYLE_KEY) {
            iconStyle = LauncherIcons.current()
            LauncherDestination.publish(this)
        }
        if (key == LauncherIcons.PENDING_PIN && detailPage?.sheet == Sheet.APP_ICON_PIN &&
            !LauncherIcons.hasPendingPin() && LauncherIcons.hasPinnedIcon(this)) {
            dismissSheet()
        }
    }
    private val pickIcon = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) lifecycleScope.launch {
            try {
                val photo = withContext(Dispatchers.IO) { LauncherIcons.readPhoto(this@MainActivity, uri) }
                shortcutPhoto = photo
                openSheet(Sheet.APP_ICON_PIN)
                requestShortcutIcon(photo)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast(getString(R.string.ms_app_icon_error))
            }
        }
    }
    private var bootMode by mutableStateOf(BootMode.OFF)
    private var serviceSubjectGender by mutableStateOf(ServiceSubjectGender.UNSET)
    private val pluginStatus = mutableStateMapOf<CompatibilityPlugin, CompatibilityPlugin.PluginStatus>()
    private var compatInstalling by mutableStateOf(false)
    private var compatCanInstall by mutableStateOf(false)
    private var detailPage by mutableStateOf<DetailPage?>(null)
    private var service by mutableStateOf<RunningService?>(null)
    private var clients by mutableStateOf<List<Client>>(emptyList())
    private var clientLoadError by mutableStateOf<Int?>(null)
    private var loadingClients by mutableStateOf(false)
    private var query by mutableStateOf("")
    private var appScope by mutableStateOf(AppScope.SUPPORTED)
    private var appFilter by mutableStateOf(AppFilter.ALL)
    private var selection by mutableStateOf<Set<Int>?>(null)
    private var updatingPermissions by mutableStateOf(false)
    private var refreshJob:Job? = null
    private var initialResume = true
    private var debugSettingsAllowed by mutableStateOf(false)
    private var batteryExempt by mutableStateOf(false)
    private var tcpReadyPort by mutableStateOf<Int?>(null)
    private var discoveringTcp by mutableStateOf(false)
    private val connected = MonetSU.OnBinderReceivedListener {
        RuntimeLog.add("Service connected")
        reload()
    }
    private val disconnected = MonetSU.OnBinderDeadListener {
        RuntimeLog.add(RuntimeLog.Level.WARNING, "Service disconnected")
        selection = null
        when (detailPage?.sheet) {
            Sheet.BATCH_REVOKE, Sheet.APP_ACCESS, Sheet.ADB_STOP -> dismissSheet()
            else -> Unit
        }
        reload()
    }
    private val hdr by lazy { GlassHdr(this) }

    private val superMonet = "com.monetcarlos.supermonet"
    private val releases = android.net.Uri.parse("https://gitee.com/monetcarlos/super-monet-catalog/releases")
    private var hasSuperMonet by mutableStateOf(false)
    private var activatingAdb by mutableStateOf(false)
    private var stoppingAdb by mutableStateOf(false)

    private fun openSuperMonet() {
        val launch = packageManager.getLaunchIntentForPackage(superMonet)
        if (launch == null) {
            openWebLink(releases, getString(R.string.ms_gitee_releases))
            return
        }
        try {
            startActivity(launch)
        } catch (_: ActivityNotFoundException) {
            toast(getString(R.string.ms_super_open_failed))
        }
    }

    private fun toast(s:String) = Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun reload() {
        refreshJob?.cancel()
        val scope = appScope
        loadingClients = true
        clientLoadError = null
        refreshJob = lifecycleScope.launch {
            try {
                service = withContext(Dispatchers.IO) {
                    if (!MonetSU.pingBinder()) return@withContext null
                    val uid = MonetSU.getUid()
                    val startupIdentity = StartMode.readStartupIdentity()
                    RunningService(
                        uid, startupIdentity?.pid, MonetSU.getVersion(), MonetSU.getServerPatchVersion(),
                        uid == 2000 && startupIdentity?.rootDropped == true,
                    )
                }
                if (service == null) {
                    clients = emptyList()
                    return@launch
                }
                clients = withContext(Dispatchers.IO) {
                    Diagnostics.readServiceLog()
                    val packages = AuthorizationManager.getPackages()
                    val supported = packages.mapNotNull { it.applicationInfo }
                    val permissions = supported.map { it.uid }.distinct().associateWith(AuthorizationManager::status)
                    val supportedKeys = supported.map { it.uid to it.packageName }.toSet()
                    val shizukuKeys = packages.filter(ClientProvider.SHIZUKU::isDeclaredBy).mapNotNull {
                        it.applicationInfo?.let { app -> app.uid to app.packageName }
                    }.toSet()
                    val additionalApps = if (scope == AppScope.SUPPORTED) {
                        IndependentAdbApp.values().mapNotNull { app ->
                            try {
                                packageManager.getApplicationInfo(app.packageName, 0)
                            } catch (_: PackageManager.NameNotFoundException) {
                                null
                            }
                        }
                    } else {
                        AuthorizationManager.getInstalledPackages().mapNotNull { it.applicationInfo }
                    }
                    (supported + additionalApps).distinctBy { it.uid to it.packageName }.map { app ->
                        val permission = permissions[app.uid].takeIf { (app.uid to app.packageName) in supportedKeys }
                        val name = runCatching { app.loadLabel(packageManager).toString() }
                            .getOrDefault(app.packageName)
                        val independent = if (UserHandle.getUserHandleForUid(app.uid) == Process.myUserHandle()) {
                            IndependentAdbApp.forPackage(app.packageName)
                        } else null
                        Client(
                            name,
                            app,
                            permission,
                            (app.uid to app.packageName) in shizukuKeys,
                            independent,
                            independent?.let(::readIndependentAdbStatus),
                        )
                    }.sortedBy { it.name.lowercase() }
                }
                selection = selection?.intersect(clients.filter { it.granted }.map { it.uid }.toSet())
            } catch (e: CancellationException) {
                throw e
            } catch (_: AppInventoryUnavailable) {
                clients = emptyList()
                clientLoadError = R.string.ms_app_inventory_restart
            } catch (_: Exception) {
                clients = emptyList()
                clientLoadError = R.string.ms_load_failed
            } finally {
                if (isActive) loadingClients = false
            }
        }
    }

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        tab = state?.getInt("tab") ?: 0
        val preferences = MonetSUSettings.getPreferences()
        hiddenDockTabs = preferences.getStringSet(HIDDEN_DOCK_TABS_KEY, null).orEmpty().toSet()
        val installedPackage = try {
            packageManager.getPackageInfo(packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        firstInstalledAt = installedPackage?.firstInstallTime ?: 0L
        if (firstInstalledAt <= 0L) {
            firstInstalledAt = preferences.getLong(FIRST_OPENED_AT_KEY, 0L).takeIf { it > 0L }
                ?: System.currentTimeMillis().also { preferences.edit().putLong(FIRST_OPENED_AT_KEY, it).apply() }
        }
        loggingEnabled = Diagnostics.isLoggingEnabled()
        bootMode = BootStartupJob.currentMode(this)
        appearance = Appearance.entries.first { it.nightMode == MonetSUSettings.getNightMode() }
        val savedGender = preferences.getString(SERVICE_SUBJECT_GENDER_KEY, null)
        serviceSubjectGender = ServiceSubjectGender.entries.firstOrNull { it.name == savedGender }
            ?: ServiceSubjectGender.UNSET
        iconStyle = LauncherIcons.current()
        configuredWirelessPort = MonetSUSettings.getWirelessPort()
        updateChannel = UpdateFeed.channel()
        autoUpdates = MonetSUSettings.getPreferences().getBoolean(UpdateFeed.AUTO, true)
        MonetSUSettings.getPreferences().registerOnSharedPreferenceChangeListener(iconPreferenceListener)
        onBackPressedDispatcher.addCallback(this) {
            when {
                tab == 1 && selection != null -> selection = null
                tab != 0 -> tab = 0
                else -> finish()
            }
        }
        setContentView(ComposeView(this).apply { setContent {
            CompositionLocalProvider(LocalGlassHdr provides hdr) { Screen() }
        } })
        MonetSU.addBinderReceivedListenerSticky(connected)
        MonetSU.addBinderDeadListener(disconnected)
        openLauncherDestination(intent)
        if (detailPage == null && savedGender == null && firstInstalledAt == installedPackage?.lastUpdateTime) {
            openSheet(Sheet.INITIAL_GENDER)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openLauncherDestination(intent)
    }

    private fun openLauncherDestination(intent: Intent) {
        if (intent.action == ServiceStatusNotification.ACTION_OPEN_CONTROLS) {
            intent.action = Intent.ACTION_MAIN
            tab = DockTab.HOME.page
            openSheet(Sheet.STARTUP_OPTIONS)
            return
        }
        val destination = LauncherDestination.resolve(intent) ?: return
        intent.action = Intent.ACTION_MAIN
        dismissSheet()
        when (destination) {
            LauncherDestination.SUPER_TOOLS -> openSuperMonet()
            LauncherDestination.AUTHORIZATION -> tab = 1
            LauncherDestination.DEVELOPER_OPTIONS -> developerOptions()
            LauncherDestination.CRASH_LOG -> startActivity(Intent(this, CrashLogActivity::class.java))
        }
    }
    override fun onSaveInstanceState(state:Bundle) { state.putInt("tab",tab); super.onSaveInstanceState(state) }
    override fun onResume() {
        super.onResume()
        refreshShizukuCompat()
        LauncherDestination.publish(this)
        hasSuperMonet = packageManager.getLaunchIntentForPackage(superMonet) != null
        hdr.applyPreferences()
        applyRecentsPreference()
        ServiceStatusNotification.syncFromForeground(this)
        localNetworkGranted = LocalNetworkAccess.granted(this)
        if (!requestLocalNetworkOnce()) requestDefaultNotificationPermissionOnce()
        debugSettingsAllowed = DebuggingPreferences.hasPermission(this)
        batteryExempt = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        tcpReadyPort = TcpDebugging.selectedPort()
        DebuggingPreferences.sync(this)
        if (initialResume || MonetSUSettings.getPreferences().getBoolean(DebuggingPreferences.REFRESH_ON_RESUME, true)) {
            reload()
        }
        initialResume = false
        checkForUpdate(manual = false)
    }
    private fun requestLocalNetworkOnce(): Boolean {
        if (localNetworkPromptInFlight) return true
        if (!LocalNetworkAccess.required(this) || LocalNetworkAccess.granted(this)) return false
        val prefs = MonetSUSettings.getPreferences()
        if (prefs.getBoolean(LocalNetworkAccess.REQUESTED, false)) return false
        return promptLocalNetwork()
    }

    private fun promptLocalNetwork(): Boolean {
        if (localNetworkPromptInFlight) return true
        if (!LocalNetworkAccess.required(this) || LocalNetworkAccess.granted(this)) return false
        val prefs = MonetSUSettings.getPreferences()
        localNetworkPromptInFlight = true
        return runCatching {
            prefs.edit().putBoolean(LocalNetworkAccess.REQUESTED, true).apply()
            requestLocalNetwork.launch(LocalNetworkAccess.PERMISSION)
            true
        }.getOrElse {
            localNetworkPromptInFlight = false
            false
        }
    }

    private fun manageLocalNetworkPermission() {
        if (LocalNetworkAccess.granted(this) ||
            (MonetSUSettings.getPreferences().getBoolean(LocalNetworkAccess.REQUESTED, false) &&
                !shouldShowRequestPermissionRationale(LocalNetworkAccess.PERMISSION))) {
            openAppSettings()
        } else if (!promptLocalNetwork()) openAppSettings()
    }

    // Defaults do not grant Android's notification permission. Ask once for
    // the newly default-enabled features; preserve explicit user preferences.
    private fun requestDefaultNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        val permission = android.Manifest.permission.POST_NOTIFICATIONS
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return
        val preferences = MonetSUSettings.getPreferences()
        val prompted = "default_service_notification_permission_prompted"
        if (preferences.getBoolean(prompted, false)) return
        val newDefault = !preferences.contains(ServiceRecovery.STOP_NOTIFICATIONS) ||
            !preferences.contains(ServiceStatusNotification.KEY)
        val enabled = preferences.getBoolean(ServiceRecovery.STOP_NOTIFICATIONS,
            ServiceRecovery.DEFAULT_STOP_NOTIFICATIONS) || ServiceStatusNotification.enabled()
        if (!newDefault || !enabled) return
        preferences.edit().putBoolean(prompted, true).apply()
        if (!shouldShowRequestPermissionRationale(permission)) {
            requestStopNotifications.launch(permission)
        }
    }

    override fun onStop() { if (toolsDelegate.isInitialized()) tools.onBackground(); hdr.stop(); super.onStop() }
    override fun onDestroy() {
        detailPage?.back?.dispose()
        MonetSUSettings.getPreferences().unregisterOnSharedPreferenceChangeListener(iconPreferenceListener)
        MonetSU.removeBinderReceivedListener(connected)
        MonetSU.removeBinderDeadListener(disconnected)
        super.onDestroy()
    }

    @Composable private fun Screen() {
        val detail = detailPage
        val titles = listOf(R.string.app_name, R.string.ms_authorization, R.string.ms_settings,
            R.string.ms_tools_addons, R.string.ms_tools_terminal)
        val guides = listOf(R.string.ms_guide_home, R.string.ms_guide_apps, R.string.ms_guide_settings,
            R.string.ms_tools_modules_hint, R.string.ms_guide_terminal)
        ShakeGuide(lifecycle, titles[tab], guides[tab], available = detail == null)
        val lists = titles.map { rememberLazyListState() }
        val shellAvailable = service?.uid == SHELL_UID
        val dockTabs = remember(hiddenDockTabs) {
            DockTab.entries.filter { it == DockTab.SETTINGS || it.name !in hiddenDockTabs }
        }
        LaunchedEffect(tab) {
            if (tab == DockTab.SETTINGS.page && !cacheClearing) {
                cacheUsage = withContext(Dispatchers.IO) { AppCache.scan(this@MainActivity) }
            }
        }
        LaunchedEffect(tab, service) {
            if (tab != 1 || service == null) return@LaunchedEffect
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(2000)
                    if (refreshJob?.isActive == true || updatingPermissions || !MonetSU.pingBinder()) continue
                    val shown = clients
                    val refreshed = withContext(Dispatchers.IO) {
                        val permissions = shown.filter { it.supportsAuthorization }.map { it.uid }.distinct()
                            .associateWith { runCatching { AuthorizationManager.status(it) }.getOrNull() }
                        shown.map {
                            if (it.supportsAuthorization) it.copy(permission = permissions[it.uid] ?: it.permission)
                            else it
                        }
                    }
                    if (clients === shown && !updatingPermissions && refreshJob?.isActive != true) {
                        clients = refreshed
                        selection = selection?.intersect(refreshed.filter { it.granted }.map { it.uid }.toSet())
                    }
                }
            }
        }
        val dialogBackdrop = rememberLayerBackdrop()
        Box(Modifier.fillMaxSize()) {
            Box(if (detail == null) Modifier.fillMaxSize()
                else Modifier.fillMaxSize().layerBackdrop(dialogBackdrop).semantics { hideFromAccessibility() }) {
                ScrollViewport(
                    dock = { backdrop, bottom ->
                    Dock(tab, dockTabs, { tab = it; if (it != 1) selection = null }, backdrop, Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = bottom + 12.dp)
                            .widthIn(max = (dockTabs.size * 79).coerceAtLeast(96).dp)
                            .fillMaxWidth(.94f))
                    }
                ) { top, bottom ->
                    Crossfade(tab, label = "tabs") { page ->
                        LazyColumn(
                            Modifier.fillMaxSize(), state = lists[page],
                            contentPadding = PaddingValues(start = 17.dp, top = top + 18.dp, end = 17.dp, bottom = bottom),
                            verticalArrangement = Arrangement.spacedBy(15.dp)
                        ) {
                            item {
                                Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Label(stringResource(titles[page]),
                                        34, weight = FontWeight.Bold, modifier = Modifier.weight(1f), lines = 1)
                                    if (page == 1) {
                                        val scene = canvasColor()
                                        val backdrop = rememberCanvasBackdrop { drawRect(scene) }
                                        val dark = isSystemInDarkTheme()
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (service != null) {
                                                val selecting = selection != null
                                                LiquidIconButton(backdrop,
                                                    stringResource(if (selecting) R.string.ms_close else R.string.ms_batch_select),
                                                    dark, {
                                                        if (selection != null) selection = null
                                                        else if (!updatingPermissions) selection = emptySet()
                                                    }
                                                ) { Glyph(if (selecting) "close" else "filter", if (selecting) accent() else ink()) }
                                            }
                                            RefreshIconButton(::reload)
                                        }
                                    }
                                }
                            }
                            when (page) {
                                0 -> item { Home() }
                                1 -> apps()
                                2 -> item { Preferences() }
                                3 -> with(tools) {
                                    Modules(shellAvailable = shellAvailable, serviceRunning = service != null) {
                                        identity.run {
                                            modulePicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                                        }
                                    }
                                }
                                4 -> item { tools.Terminal(shellAvailable) }
                            }
                        }
                    }
                }
            }
            if (detail != null) key(detail) {
                CompositionLocalProvider(LocalDialogContent provides true) { Detail(detail, dialogBackdrop) }
            }
            if (tab == 3 && detail == null) tools.ModuleDetails(shellAvailable)
        }
    }

    @Composable private fun Home() {
        val activeService = service
        val offlineStarter by OfflineAccess.connection.collectAsState()
        val accessibility by MonetSUAccessibilityService.connection.collectAsState()
        val accessibilityConnected = accessibility != null
        var accessibilityRunning by remember { mutableStateOf(accessibilityConnected) }
        LaunchedEffect(accessibilityConnected) {
            // Android can briefly unbind the service while reconnecting it.
            if (accessibilityRunning && !accessibilityConnected) delay(1_000L)
            accessibilityRunning = accessibilityConnected
        }
        val running = activeService != null || accessibilityRunning
        Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Block {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Label(
                        stringResource(if (running) R.string.ms_running else R.string.ms_stopped),
                        21,
                        weight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    val action = if (running) R.string.ms_stop_service else R.string.ms_start_service
                    Switch(running, stringResource(action), optimistic = false) { enable ->
                        if (enable && TcpDebugging.selectedPort() != null && StartMode.last() == StartMode.WIRELESS) {
                            launchWirelessStarter(replaceRunning = false)
                        } else if (enable && offlineStarter != null && OfflineAccess.canStart() &&
                            StartMode.last() == StartMode.WIRELESS) {
                            // A successful authorized ADB start prepared the local
                            // starter. Stop pauses recovery, not manual restarts.
                            launchOfflineStarter()
                        } else {
                            val sheet = when {
                                enable -> Sheet.STARTUP_OPTIONS
                                activeService != null -> Sheet.STOP
                                else -> Sheet.STOP_ACCESSIBILITY
                            }
                            openSheet(sheet)
                        }
                    }
                }
                ServiceDetails(activeService, accessibilityRunning)
                if (accessibilityRunning) {
                    Rule()
                    Line(stringResource(R.string.ms_accessibility_mode), stringResource(R.string.ms_running),
                        click = ::openAccessibilityMode)
                }
                Rule()
                val authorizationSummary = when {
                    activeService != null -> stringResource(R.string.ms_authorized_count, clients.count { it.hasActiveAccess })
                    accessibilityRunning -> stringResource(R.string.ms_accessibility_authorization_hint)
                    else -> stringResource(R.string.ms_manage_after_start)
                }
                Line(stringResource(R.string.ms_authorization), authorizationSummary) { tab = 1 }
            }
            if (activeService == null) {
                Block {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        WirelessStartup(serviceRunning = false)
                    }
                    if (!accessibilityRunning) {
                        Rule()
                        Line(stringResource(R.string.ms_accessibility_mode), click = ::openAccessibilityMode)
                    }
                }
            } else {
                Block {
                    Line(stringResource(R.string.ms_start_methods), stringResource(R.string.ms_start_methods_detail)) {
                        openSheet(Sheet.STARTUP_OPTIONS)
                    }
                }
            }
            Block {
                if (activeService == null) {
                    ComputerAndRoot()
                    Rule()
                }
                Line(stringResource(R.string.ms_wifi_share_title), stringResource(R.string.ms_wifi_share_home_hint)) {
                    startActivity(Intent(this@MainActivity, WifiShareActivity::class.java))
                }
                Rule()
                Line(stringResource(R.string.ms_terminal),stringResource(R.string.ms_terminal_subtitle)) { startActivity(Intent(this@MainActivity,ShellTutorialActivity::class.java)) }
                Rule()
                Line(stringResource(R.string.ms_super_tools),if(hasSuperMonet) stringResource(R.string.ms_open_super) else stringResource(R.string.ms_download_super), click = ::openSuperMonet)
                if (activeService != null) {
                    Rule()
                    Line(stringResource(R.string.ms_freeze_apps), stringResource(R.string.ms_freeze_home_detail)) {
                        startActivity(Intent(this@MainActivity, FreezeAppsActivity::class.java))
                    }
                }
                if (loggingEnabled) {
                    Rule()
                    Line(stringResource(R.string.ms_live_log)) {
                        startActivity(Intent(this@MainActivity, RuntimeLogsActivity::class.java))
                    }
                }
            }
        }
    }

    @Composable
    private fun AdbActivationOptions() {
        var packageName by remember { mutableStateOf("") }
        val placeholder = stringResource(R.string.ms_adb_activation_package)
        Label(stringResource(R.string.ms_adb_activation_hint), 15, muted())
        BasicTextField(
            value = packageName,
            onValueChange = { packageName = it },
            modifier = Modifier.fillMaxWidth().dialogInputSurface()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            textStyle = TextStyle(color = ink(), fontSize = 16.sp),
            cursorBrush = SolidColor(accent()),
            singleLine = true,
            decorationBox = { field ->
                if (packageName.isBlank()) Label(placeholder, 16, muted())
                field()
            },
        )
        Action(
            stringResource(if (activatingAdb) R.string.ms_adb_activation_starting else R.string.ms_start),
            Modifier.fillMaxWidth(),
            primary = true,
        ) {
            val app = IndependentAdbApp.forPackage(packageName.trim())
            if (app != null) {
                lifecycleScope.launch { activateAdbApp(app) }
            } else {
                toast(getString(R.string.ms_adb_activation_unregistered))
            }
        }
        if (UserHandle.getUserHandleForUid(Process.myUid()) == UserHandle.getUserHandleForUid(0)) {
            Label(stringResource(R.string.ms_adb_auto_activation), 18, weight = FontWeight.SemiBold)
            Label(stringResource(R.string.ms_adb_auto_activation_hint), 14, muted())
            val enabledApps by IndependentAdbAutoStart.selected.collectAsState()
            val statuses by IndependentAdbAutoStart.statuses.collectAsState()
            Block {
                IndependentAdbApp.values().forEachIndexed { index, app ->
                    if (index > 0) Rule()
                    val enabled = app in enabledApps
                    val status = statuses[app] ?: IndependentAdbAutoStart.Status.WAITING
                    val name = when (app) {
                        IndependentAdbApp.SCENE -> "Scene"
                        IndependentAdbApp.BREVENT -> "Brevent"
                    }
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Label(name, 17, weight = FontWeight.Medium)
                            Label(app.packageName, 13, muted())
                            if (enabled) {
                                val description = stringResource(status.label)
                                Label(if (status == IndependentAdbAutoStart.Status.WAITING) description
                                    else stringResource(R.string.ms_adb_auto_activation_last_result, description), 13, muted())
                            } else Label(stringResource(R.string.ms_accessibility_disabled), 13, muted())
                        }
                        Switch(enabled, name, optimistic = false) { value ->
                            val change: () -> Unit = {
                                if (!IndependentAdbAutoStart.setEnabled(app, value))
                                    toast(getString(R.string.ms_permission_update_failed))
                            }
                            if (value) identity.run(action = change) else change()
                        }
                    }
                }
            }
        }
    }

    private suspend fun activateAdbApp(app: IndependentAdbApp, client: Client? = null) {
        if (activatingAdb || stoppingAdb) return
        if (service?.uid != 2000) {
            toast(getString(R.string.ms_adb_activation_needs_shell))
            return
        }
        activatingAdb = true
        try {
            val result = withContext(Dispatchers.IO) {
                IndependentAdbAutoStart.runManualOperation {
                    adbAppRequest(app, ServerConstants.BINDER_TRANSACTION_START_ADB_APP) {
                        IndependentAdbApp.Result.valueOf(checkNotNull(it.readString()))
                    } ?: IndependentAdbApp.Result.FAILED
                }
            }
            when (result) {
                IndependentAdbApp.Result.STARTED -> toast(getString(R.string.ms_adb_service_running))
                IndependentAdbApp.Result.NEEDS_ADB -> toast(getString(R.string.ms_adb_activation_needs_shell))
                IndependentAdbApp.Result.NOT_INSTALLED -> toast(getString(R.string.ms_adb_activation_not_installed))
                IndependentAdbApp.Result.UNSUPPORTED -> {
                    if (client != null && tab == 1 && detailPage == null) {
                        openSheet(Sheet.APP_ACCESS_UNAVAILABLE, app = client)
                    } else {
                        toast(getString(R.string.ms_adb_activation_unsupported))
                    }
                }
                IndependentAdbApp.Result.FAILED -> toast(getString(R.string.ms_adb_activation_failed))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            toast(getString(R.string.ms_adb_activation_failed))
        } finally {
            activatingAdb = false
            if (client == null) reload()
        }
    }

    private fun readIndependentAdbStatus(app: IndependentAdbApp): Boolean? {
        return runCatching {
            adbAppRequest(app, ServerConstants.BINDER_TRANSACTION_ADB_APP_STATUS) {
                when (it.readInt()) {
                    0 -> false
                    1 -> true
                    else -> null
                }
            }
        }.getOrNull()
    }

    private fun stopIndependentAdb(app: IndependentAdbApp) = identity.run { stopAdbService(app) }

    private fun stopAdbService(app: IndependentAdbApp) {
        if (activatingAdb || stoppingAdb) return
        IndependentAdbAutoStart.skipForCurrentService(app)
        stoppingAdb = true
        val confirmation = detailPage
        lifecycleScope.launch {
            try {
                val stopped = withContext(Dispatchers.IO) {
                    IndependentAdbAutoStart.runManualOperation {
                        adbAppRequest(app, ServerConstants.BINDER_TRANSACTION_STOP_ADB_APP, Parcel::readBoolean)
                    }
                }
                if (stopped == true) {
                    if (detailPage === confirmation) dismissSheet()
                    toast(getString(R.string.ms_adb_service_stopped))
                } else {
                    toast(getString(R.string.ms_adb_service_stop_failed))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast(getString(R.string.ms_adb_service_stop_failed))
            } finally {
                stoppingAdb = false
                reload()
            }
        }
    }

    private fun <T> adbAppRequest(app: IndependentAdbApp, transaction: Int, read: (Parcel) -> T): T? {
        val binder = MonetSU.getBinder() ?: return null
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(MonetSUApiConstants.BINDER_DESCRIPTOR)
            data.writeString(app.packageName)
            if (!binder.transact(transaction, data, reply, 0)) return null
            reply.readException()
            read(reply)
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    @Composable
    private fun WirelessStartup(serviceRunning: Boolean) {
        val offline by OfflineAccess.connection.collectAsState()
        val tcpPort = TcpDebugging.selectedPort()
        val offlineReady = !serviceRunning && offline != null && OfflineAccess.canStart()
        Label(stringResource(R.string.ms_wireless_debugging), 19, weight = FontWeight.SemiBold)
        if (tcpPort != null) Label(stringResource(R.string.ms_tcp_connecting, tcpPort), 15, muted())
        else if (!serviceRunning) Label(stringResource(if (offlineReady) R.string.ms_offline_hint else R.string.ms_wireless_hint), 15, muted())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Action(stringResource(R.string.ms_pair), Modifier.weight(1f)) {
                dismissSheet()
                startActivity(Intent(this@MainActivity, AdbPairingTutorialActivity::class.java))
            }
            val action = if (serviceRunning) R.string.ms_restart else R.string.ms_start
            Action(stringResource(action), Modifier.weight(1f), true) {
                if (!serviceRunning && tcpPort == null && OfflineAccess.canStart()) launchOfflineStarter()
                else launchWirelessStarter(replaceRunning = serviceRunning)
            }
        }
        if (!serviceRunning && !offlineReady && tcpPort == null) {
            if (discoveringTcp) Label(stringResource(R.string.ms_tcp_discovering), 14, muted())
            else Action(stringResource(R.string.ms_tcp_discover_start), Modifier.fillMaxWidth()) {
                discoverTcpAndStart()
            }
        }
        if (offlineReady) {
            // Keep the explicit network path available for users who want to
            // refresh the wireless connection rather than use the local helper.
            if (tcpPort != null) {
                Action(stringResource(R.string.ms_offline_start), Modifier.fillMaxWidth()) { launchOfflineStarter() }
            } else {
                Action(stringResource(R.string.ms_wireless_start), Modifier.fillMaxWidth()) {
                    launchWirelessStarter(replaceRunning = false)
                }
            }
        }
    }

    @Composable
    private fun ComputerAndRoot() {
        Line(stringResource(R.string.ms_computer_start), stringResource(R.string.ms_computer_subtitle)) {
            openSheet(Sheet.COMPUTER)
        }
        Rule()
        Line(stringResource(R.string.ms_root_start), stringResource(R.string.ms_root_subtitle)) {
            openSheet(Sheet.ROOT)
        }
    }

    private fun openAccessibilityMode() {
        dismissSheet()
        startActivity(Intent(this, AccessibilityModeActivity::class.java))
    }

    @Composable
    private fun ServiceDetails(activeService: RunningService?, accessibilityRunning: Boolean) {
        val official = (application as MonetSUApplication).signatureStatus == AppSignature.MONETCARLOS
        val mode = if (activeService != null) {
            stringResource(R.string.ms_service_mode, activeService.launchMode)
        } else if (accessibilityRunning) {
            stringResource(R.string.ms_service_mode, stringResource(R.string.ms_accessibility_mode))
        } else {
            when (MonetSUSettings.getLastLaunchMode()) {
                MonetSUSettings.LaunchMethod.ROOT -> stringResource(R.string.ms_service_mode_last, "Root")
                MonetSUSettings.LaunchMethod.ADB -> stringResource(R.string.ms_service_mode_last, "ADB")
                else -> stringResource(R.string.ms_service_mode_idle)
            }
        }
        val dark = isSystemInDarkTheme()
        val signatureColor = when {
            official && dark -> Color(0xFF86E0AA)
            official -> Color(0xFF187344)
            dark -> Color(0xFFFFB36B)
            else -> Color(0xFFA34B00)
        }
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Label(stringResource(R.string.ms_app_version, BuildConfig.VERSION_NAME), 14, muted())
            Label(stringResource(R.string.ms_android_version, Build.VERSION.RELEASE, Build.VERSION.SDK_INT), 14, muted())
            val manufacturer = Build.MANUFACTURER
            if (!manufacturer.isNullOrBlank() && !manufacturer.equals(Build.UNKNOWN, ignoreCase = true)) {
                Label(stringResource(R.string.ms_device_manufacturer, manufacturer), 14, muted())
            }
            if (activeService != null) {
                var days by remember { mutableIntStateOf(daysInUse()) }
                LaunchedEffect(Unit) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        while (true) {
                            val now = System.currentTimeMillis()
                            days = daysInUse(now)
                            val nextDay = firstInstalledAt + days * MILLIS_PER_DAY
                            delay((nextDay - now).coerceIn(1L, 60_000L))
                        }
                    }
                }
                Label(pluralStringResource(R.plurals.ms_days_in_use, days, days), 14, muted())
            }
            Label(mode, 14, muted())
            if (activeService != null && serviceSubjectGender != ServiceSubjectGender.UNSET) {
                Label(
                    stringResource(R.string.ms_service_subject_gender, stringResource(serviceSubjectGender.label)),
                    14, muted(),
                )
            }
            val api = activeService?.apiVersion ?: MonetSUApiConstants.SERVER_VERSION
            val apiPatch = activeService?.apiPatch ?: MonetSUApiConstants.SERVER_PATCH_VERSION
            val apiLabel = if (apiPatch >= 0) "$api.$apiPatch" else api.toString()
            if (activeService != null || !accessibilityRunning) {
                Label(stringResource(R.string.ms_compat_api, apiLabel), 14, muted())
            }
            if (activeService != null || accessibilityRunning) {
                // Accessibility runs in this app process. Prioritize the Binder service when both are active.
                val uid = activeService?.uid ?: Process.myUid()
                val pid = if (activeService != null) activeService.pid else Process.myPid()
                Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    Column {
                        Label("UID", 12, muted())
                        Label(uid.toString(), 16, weight = FontWeight.Medium)
                    }
                    Column {
                        Label("PID", 12, muted())
                        Label(pid?.toString() ?: "—", 16, weight = FontWeight.Medium)
                    }
                }
            }
            Label(
                stringResource(if (official) R.string.ms_signature_safe else R.string.ms_signature_third_party),
                14,
                signatureColor,
                FontWeight.Medium
            )
        }
    }

    private fun daysInUse(now: Long = System.currentTimeMillis()): Int =
        ((now - firstInstalledAt).coerceAtLeast(0L) / MILLIS_PER_DAY + 1).toInt()

    private fun LazyListScope.apps() {
        if (service == null) {
            item {
                if (loadingClients) {
                    AppListProgress(Modifier.padding(horizontal = 6.dp))
                } else {
                    Block {
                        Line(stringResource(R.string.ms_stopped), stringResource(R.string.ms_return_choose_start)) {
                            tab = 0
                        }
                    }
                }
            }
            return
        }
        item {
            AppSearchField(query) { query = it }
        }
        item { AppScopeSelector() }
        val scoped = clients.filter(appScope::includes)
        val list = scoped.filter {
            appFilter.includes(it) && (it.name.contains(query, true) || it.pkg.contains(query, true))
        }
        val selected = selection
        val serviceMode = service?.launchMode
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (loadingClients) {
                    AppListProgress(Modifier.weight(1f))
                } else {
                    val summary = clientLoadError?.let { stringResource(it) }
                        ?: stringResource(R.string.ms_authorization_summary, scoped.count { it.hasActiveAccess }, scoped.size)
                    Label(summary, 14, muted(), modifier = Modifier.weight(1f).clip(optionShape).clickable { reload() })
                }
                AppStatusFilterButton()
            }
            if (!selected.isNullOrEmpty()) {
                Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.CenterEnd) {
                    Action(stringResource(R.string.ms_batch_revoke_count, selected.size), danger = true) {
                        if (!updatingPermissions) openSheet(Sheet.BATCH_REVOKE)
                    }
                }
            }
        }
        if (list.isEmpty() && clientLoadError == null && !loadingClients) item {
            val emptyMessage = if (query.isBlank() && appFilter == AppFilter.ALL && appScope == AppScope.SUPPORTED) {
                R.string.ms_clients_empty
            } else R.string.ms_search_empty
            Label(stringResource(emptyMessage), 16, muted(), modifier = Modifier.padding(8.dp))
        }
        items(list,key={"${it.uid}/${it.pkg}"}) { c ->
            val isSelected = c.granted && selected?.contains(c.uid) == true
            val row = Modifier.fillMaxWidth().clip(cardShape)
                .background(if (isSelected) accent().copy(alpha = .12f) else paper())
                .then(if (isSelected) Modifier else Modifier.hdrOptionFill(LocalGlassHdr.current))
            val rowInteraction = if (selected != null && c.supportsAuthorization) {
                row.toggleable(isSelected, enabled = c.granted, role = Role.Checkbox) { enabled ->
                    selection = selection?.let { if (enabled) it + c.uid else it - c.uid }
                }
            } else row
            Row(rowInteraction.padding(16.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                val appInfo = Modifier.weight(1f)
                val appInfoInteraction = if (selected == null) {
                    val accessSheet = when {
                        c.supportsAuthorization -> Sheet.APP_ACCESS
                        c.independentAdbRunning == true -> Sheet.ADB_STOP
                        else -> null
                    }
                    val diagnosticLabel = stringResource(R.string.ms_authorization_diagnostics)
                    val longPressLabel = accessSheet?.let { stringResource(it.title) }
                    appInfo.clip(optionShape).combinedClickable(
                        onClickLabel = diagnosticLabel,
                        onClick = { openSheet(Sheet.AUTHORIZATION_DIAGNOSTICS, app = c) },
                        onLongClickLabel = longPressLabel,
                        onLongClick = accessSheet?.let { sheet -> { openSheet(sheet, app = c) } },
                    )
                } else appInfo
                Row(appInfoInteraction, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppRowIcon(c.app, accent())
                    Column {
                        Label(c.name,17,weight=FontWeight.Medium,lines=1)
                        Label(c.pkg,12,muted(),lines=2)
                        if (!c.supportsAuthorization) {
                            Label(stringResource(R.string.ms_app_authorization_unsupported), 12, muted())
                        } else if (c.granted && serviceMode != null) {
                            Label(stringResource(R.string.ms_app_authorization_source, serviceMode), 12, accent())
                            if (c.permission == AppPermission.SESSION) Label(stringResource(R.string.ms_temporary_grant), 12, accent())
                        }
                        if (c.independentAdb != null) {
                            val status = when (c.independentAdbRunning) {
                                true -> R.string.ms_adb_service_running
                                false -> R.string.ms_adb_service_stopped
                                null -> R.string.ms_adb_service_unknown
                            }
                            Label(stringResource(status), 12, if (c.independentAdbRunning == true) accent() else muted())
                        }
                        if(c.uid/100000!=0) Label(stringResource(R.string.ms_user_number, c.uid / 100000),12,accent())
                    }
                }
                if (!c.supportsAuthorization) {
                    if (selected == null) {
                        val color = if (updatingPermissions) muted() else accent()
                        Box(
                            Modifier.widthIn(max = 136.dp).heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(color.copy(alpha = .10f))
                                .clickable(enabled = !updatingPermissions, role = Role.Button) {
                                    setAppAccess(c, true)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Label(stringResource(R.string.ms_app_access_try), 13, color, FontWeight.Medium)
                        }
                    }
                } else if (selected != null) {
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                        if (isSelected) Glyph("check", accent(), 20)
                        else Box(Modifier.size(20.dp).border(1.5.dp, muted().copy(alpha = if (c.granted) 1f else .3f), CircleShape))
                    }
                } else Switch(c.granted, c.name) { enabled ->
                    setAppAccess(c, enabled)
                }
            }
        }
    }

    private fun setAppAccess(client: Client, enabled: Boolean) = identity.run {
        changeAppAccess(client, enabled)
    }

    private fun changeAppAccess(client: Client, enabled: Boolean) {
        if (updatingPermissions) return
        val binder = MonetSU.getBinder() ?: run {
            toast(getString(R.string.ms_permission_update_failed))
            return
        }
        updatingPermissions = true
        lifecycleScope.launch {
            try {
                val updated = withContext(Dispatchers.IO) {
                    AuthorizationManager.setGranted(binder, client.uid, client.pkg, enabled)
                }
                if (!updated) {
                    if (!client.supportsAuthorization && tab == 1 && detailPage == null) {
                        val independent = client.independentAdb
                        if (independent != null) activateAdbApp(independent, client)
                        else openSheet(Sheet.APP_ACCESS_UNAVAILABLE, app = client)
                    } else {
                        toast(getString(R.string.ms_permission_update_failed))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast(getString(R.string.ms_permission_update_failed))
            } finally {
                updatingPermissions = false
                reload()
            }
        }
    }

    @Composable
    private fun AuthorizationDiagnostics(target: Client) {
        var result by remember { mutableStateOf<AppAuthorizationDiagnostics?>(null) }
        var error by remember { mutableStateOf<Int?>(null) }
        var revision by remember { mutableIntStateOf(0) }
        var reconnecting by remember { mutableStateOf(false) }
        LaunchedEffect(target.uid, target.pkg, service, revision) {
            result = null
            error = null
            if (!MonetSU.pingBinder()) {
                error = R.string.ms_stopped
                return@LaunchedEffect
            }
            try {
                result = withContext(Dispatchers.IO) { AuthorizationManager.diagnostics(target.uid, target.pkg) }
                if (result == null) error = R.string.ms_authorization_diag_restart
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: PackageManager.NameNotFoundException) {
                error = R.string.ms_adb_activation_not_installed
            } catch (_: Exception) {
                error = R.string.ms_load_failed
            }
        }
        Label(target.name, 18, weight = FontWeight.Medium)
        Label(target.pkg, 13, muted())
        if (target.pkg == "ru.zdevs.zarchiver" || target.pkg == "ru.zdevs.zarchiver.pro") {
            Label(stringResource(R.string.ms_zarchiver_permissions_hint), 15, muted())
        }
        val details = result
        if (details != null) {
            val state = when {
                details.permission == AppPermission.PERMANENT -> R.string.ms_filter_granted
                details.permission == AppPermission.SESSION -> R.string.ms_temporary_grant
                details.denied -> R.string.ms_authorization_diag_denied
                else -> R.string.ms_filter_not_granted
            }
            val locale = resources.configuration.locales[0]
            val formatter = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM, locale)
            val unseen = stringResource(R.string.ms_authorization_diag_unseen)
            Label(stringResource(R.string.ms_app_status_filter), 14, muted())
            Label(stringResource(state), 16)
            Label(stringResource(R.string.ms_authorization_diag_connected), 14, muted())
            Label(if (details.connectedAt > 0) formatter.format(Date(details.connectedAt)) else unseen, 16)
            Label(stringResource(R.string.ms_authorization_diag_requested), 14, muted())
            Label(if (details.requestedAt > 0) formatter.format(Date(details.requestedAt)) else unseen, 16)
        } else {
            Label(stringResource(error ?: R.string.ms_loading_apps), 15, muted())
        }
        if (details?.permission?.granted == true) {
            if (details.connectedAt == 0L) Label(stringResource(R.string.ms_authorization_reconnect_hint), 14, muted())
            Action(stringResource(if (reconnecting) R.string.ms_loading_apps else R.string.ms_authorization_reconnect),
                Modifier.fillMaxWidth(), primary = true) {
                if (!reconnecting) {
                    lifecycleScope.launch {
                        reconnecting = true
                        try {
                            val requested = withContext(Dispatchers.IO) {
                                runCatching { AuthorizationManager.reconnect(target.uid, target.pkg) }.getOrDefault(false)
                            }
                            toast(getString(if (requested) R.string.ms_authorization_reconnect_requested
                                else R.string.ms_permission_update_failed))
                            revision++
                        } finally {
                            reconnecting = false
                        }
                    }
                }
            }
        }
        Action(stringResource(R.string.ms_refresh), Modifier.fillMaxWidth()) { revision++ }
    }

    @Composable
    private fun AuthorizationAllowlist() {
        var state by remember(service) { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(service) {
            state = withContext(Dispatchers.IO) { runCatching { AuthorizationManager.allowlistOnly() }.getOrNull() }
        }
        state?.let { enabled ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Label(stringResource(R.string.ms_auth_allowlist), 17, weight = FontWeight.Medium)
                    Label(stringResource(R.string.ms_auth_allowlist_hint), 13, muted())
                }
                Switch(enabled, stringResource(R.string.ms_auth_allowlist)) { checked ->
                    lifecycleScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching { AuthorizationManager.allowlistOnly(checked) }.getOrNull()
                        }
                        if (result != null) state = result else toast(getString(R.string.ms_permission_update_failed))
                    }
                }
            }
        }
    }

    private fun refreshShizukuCompat() {
        for (plugin in CompatibilityPlugin.entries) pluginStatus[plugin] = plugin.status(this)
        compatCanInstall = packageManager.canRequestPackageInstalls()
    }

    private fun openShizukuCompat() {
        refreshShizukuCompat()
        openSheet(Sheet.SHIZUKU_COMPAT)
    }

    @Composable
    private fun CompatibilityOptions(plugin: CompatibilityPlugin) {
        val installed = pluginStatus[plugin] ?: return
        var bundleChecked by remember(plugin) { mutableStateOf(false) }
        val bundled by produceState<Long?>(null, plugin) {
            value = withContext(Dispatchers.IO) { plugin.bundledVersion(this@MainActivity) }
            bundleChecked = true
        }
        val state = installed.state
        val version = installed.version
        val status = if (state == CompatibilityPlugin.State.INSTALLED && !version.isNullOrBlank()) {
            stringResource(R.string.ms_compat_installed_version, version)
        } else stringResource(state.label)
        Label(status, 16, weight = FontWeight.Medium)
        if (state == CompatibilityPlugin.State.CONFLICT) {
            Label(stringResource(if (plugin == CompatibilityPlugin.DHIZUKU) R.string.ms_dhizuku_conflict
                else R.string.ms_shizuku_compat_conflict_hint), 15, muted())
            return
        }
        val bundledVersion = bundled
        val hasUpdate = bundledVersion != null && bundledVersion > installed.versionCode
        if (bundledVersion != null && (state == CompatibilityPlugin.State.ABSENT || hasUpdate)) {
            val label = when {
                !compatCanInstall -> R.string.ms_shizuku_compat_allow
                state == CompatibilityPlugin.State.INSTALLED -> R.string.ms_compat_update
                else -> R.string.ms_shizuku_compat_install
            }
            Action(stringResource(label), Modifier.fillMaxWidth(), primary = true) {
                identity.run {
                    if (compatInstalling) return@run
                    lifecycleScope.launch {
                        compatInstalling = true
                        try {
                            val intent = withContext(Dispatchers.IO) { plugin.installIntent(this@MainActivity) }
                            startActivity(intent)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            pluginStatus[plugin] = plugin.status(this@MainActivity)
                            toast(getString(R.string.ms_shizuku_compat_error))
                        } finally {
                            compatInstalling = false
                        }
                    }
                }
            }
        } else if (bundleChecked && state == CompatibilityPlugin.State.ABSENT) {
            Label(stringResource(R.string.ms_shizuku_compat_unavailable), 15, muted())
        }
        if (state == CompatibilityPlugin.State.INSTALLED) {
            Action(stringResource(R.string.ms_shizuku_compat_uninstall), Modifier.fillMaxWidth(), danger = true) {
                identity.run {
                    try {
                        startActivity(plugin.uninstallIntent(this))
                    } catch (_: Exception) {
                        pluginStatus[plugin] = plugin.status(this)
                        toast(getString(R.string.ms_shizuku_compat_error))
                    }
                }
            }
        }
    }

    @Composable
    private fun AppAccessOptions(target: Client, close: () -> Unit) {
        val client = clients.firstOrNull { it.pkg == target.pkg && it.uid == target.uid }
        val rootManagers = remember {
            listOf("com.topjohnwu.magisk", "me.weishu.kernelsu", "me.bmax.apatch")
                .mapNotNull(packageManager::getLaunchIntentForPackage)
        }
        Column {
            Label(target.name, 17, weight = FontWeight.Medium)
            Label(target.pkg, 13, muted())
        }
        Block {
            Line(stringResource(R.string.ms_authorization_diagnostics)) {
                openSheet(Sheet.AUTHORIZATION_DIAGNOSTICS, app = target)
            }
            Rule()
            if (client?.supportsAuthorization == true) {
                val title = if (client.shizukuCompatible) stringResource(R.string.ms_app_access_compat) else "MonetSU"
                Line(title, stringResource(if (client.granted) R.string.ms_app_access_revoke else R.string.ms_app_access_grant)) {
                    if (!updatingPermissions) {
                        setAppAccess(client, !client.granted)
                        close()
                    }
                }
                Rule()
            }
            if (client?.independentAdbRunning == true) {
                Line(stringResource(R.string.ms_adb_service_stop)) { openSheet(Sheet.ADB_STOP, app = client) }
                Rule()
            }
            Line("Root", stringResource(R.string.ms_app_access_root)) {
                val launch = when (rootManagers.size) {
                    0 -> null
                    1 -> rootManagers.single()
                    else -> Intent.createChooser(rootManagers.first(), getString(R.string.ms_app_access_options))
                        .putExtra(Intent.EXTRA_INITIAL_INTENTS, rootManagers.drop(1).toTypedArray())
                }
                if (openAccessManager(launch, R.string.ms_app_access_root_missing)) close()
            }
        }
    }

    private fun openAccessManager(launch: Intent?, failure: Int): Boolean {
        if (launch != null) {
            try {
                startActivity(launch)
                return true
            } catch (_: ActivityNotFoundException) {
                // The manager may have been removed while the sheet was open.
            } catch (_: SecurityException) {
                // A work profile can block launching an external manager.
            }
        }
        toast(getString(failure))
        return false
    }

    private fun revokeSelection() {
        val uids = selection.orEmpty()
        val binder = MonetSU.getBinder() ?: return
        val targets = clients.filter { it.supportsAuthorization && it.uid in uids }.groupBy { it.uid }
            .mapValues { (_, sameUid) -> sameUid.map { it.pkg }.toSet() }
        if (targets.isEmpty() || updatingPermissions) return
        selection = null
        dismissSheet()
        updatingPermissions = true
        lifecycleScope.launch {
            try {
                val revoked = withContext(Dispatchers.IO) {
                    AuthorizationManager.revokeSelected(binder, targets)
                }
                toast(getString(R.string.ms_batch_revoke_result, revoked, targets.size))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast(getString(R.string.ms_permission_update_failed))
            } finally {
                updatingPermissions = false
                reload()
            }
        }
    }

    private fun applyRecentsPreference() {
        val exclude = MonetSUSettings.getPreferences().getBoolean(MonetSUSettings.HIDE_FROM_RECENTS, false)
        getSystemService(ActivityManager::class.java).appTasks.firstOrNull { task ->
            runCatching { task.taskInfo?.taskId == taskId }.getOrDefault(false)
        }?.let { task -> runCatching { task.setExcludeFromRecents(exclude) } }
    }

    private fun checkForUpdate(manual: Boolean) {
        if (checkingUpdate || (!manual && !autoUpdates)) return
        val prefs = MonetSUSettings.getPreferences()
        val channel = updateChannel
        val checkedKey = "update_last_checked_${channel.name}"
        val failedKey = "update_last_failure_${channel.name}"
        val now = System.currentTimeMillis()
        if (!manual && (now - prefs.getLong(checkedKey, 0L) in 0 until UpdateFeed.DAY_MS ||
                now - prefs.getLong(failedKey, 0L) in 0 until 30 * 60_000L)
        ) return
        checkingUpdate = true
        updateJob = lifecycleScope.launch {
            try {
                val release = withContext(Dispatchers.IO) { UpdateFeed.check(channel, BuildConfig.VERSION_NAME) }
                if (channel != updateChannel || (!manual && !autoUpdates)) return@launch
                prefs.edit().putLong(checkedKey, System.currentTimeMillis()).remove(failedKey).apply()
                availableUpdate = release?.takeIf { it.newer }
                if (availableUpdate != null) {
                    if (detailPage == null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) openSheet(Sheet.UPDATES)
                } else if (manual) toast(getString(R.string.ms_update_latest))
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                if (channel != updateChannel) return@launch
                prefs.edit().putLong(failedKey, System.currentTimeMillis()).apply()
                availableUpdate = null
                if (manual) {
                    val message = if (error is UpdateFeed.MissingApk) {
                        getString(R.string.ms_update_apk_pending, error.version)
                    } else getString(R.string.ms_update_error)
                    toast(message)
                }
            } finally {
                if (channel == updateChannel) checkingUpdate = false
            }
        }
    }

    @Composable private fun Preferences() {
        var recovery by remember { mutableStateOf(ServiceRecovery.isEnabled()) }
        var offline by remember { mutableStateOf(OfflineAccess.isEnabled()) }
        var guard by remember { mutableStateOf(ServiceRecovery.isGuardEnabled()) }

        var query by remember { mutableStateOf("") }
        val currentCacheLabel = cacheSizeLabel()
        val groups = mutableListOf<SettingsSearchGroup>()
        fun group(standalone: Boolean = false, build: MutableList<SettingsSearchEntry>.() -> Unit) {
            groups += SettingsSearchGroup(mutableListOf<SettingsSearchEntry>().apply(build), standalone)
        }
        fun MutableList<SettingsSearchEntry>.setting(
            @StringRes vararg labels: Int,
            extra: String = "",
            content: @Composable () -> Unit,
        ) {
            add(SettingsSearchEntry(labels.first(), labels.map { getString(it) } + extra, content))
        }
        val terms = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        group {
            setting(R.string.ms_shake_guide, R.string.ms_shake_guide_hint) {
                PreferenceFlag(SHAKE_GUIDE_KEY, false, R.string.ms_shake_guide, R.string.ms_shake_guide_hint)
            }
        }
        group {
            setting(R.string.ms_appearance, R.string.ms_settings_appearance_hint, extra = getString(appearance.label)) {
                Line(stringResource(R.string.ms_appearance), stringResource(R.string.ms_settings_appearance_hint),
                    value = stringResource(appearance.label)) { openSheet(Sheet.APPEARANCE) }
            }
            setting(R.string.ms_accent_color, R.string.ms_accent_hint, extra = AccentPreference.hex ?: getString(R.string.ms_accent_default)) {
                Line(stringResource(R.string.ms_accent_color), stringResource(R.string.ms_accent_hint),
                    value = AccentPreference.hex ?: stringResource(R.string.ms_accent_default)) {
                    openSheet(Sheet.ACCENT_COLOR)
                }
            }
            setting(R.string.ms_app_icon, R.string.ms_settings_app_icon_hint, extra = getString(iconStyle.label)) {
                Line(stringResource(R.string.ms_app_icon), stringResource(R.string.ms_settings_app_icon_hint),
                    value = stringResource(iconStyle.label)) { openSheet(Sheet.APP_ICON) }
            }
            setting(R.string.ms_dock_tabs, R.string.ms_settings_dock_tabs_hint) {
                Line(stringResource(R.string.ms_dock_tabs), stringResource(R.string.ms_settings_dock_tabs_hint)) {
                    openSheet(Sheet.DOCK_TABS)
                }
            }
            setting(R.string.ms_language, R.string.ms_settings_language_hint, extra = AppLanguage.current(this@MainActivity).displayName(getString(R.string.ms_follow_system))) {
                val language = AppLanguage.current(this@MainActivity)
                Line(stringResource(R.string.ms_language), stringResource(R.string.ms_settings_language_hint),
                    value = language.displayName(stringResource(R.string.ms_follow_system))) {
                    openSheet(Sheet.LANGUAGE)
                }
            }
            setting(R.string.ms_gender_personalization, R.string.ms_settings_gender_hint, extra = getString(serviceSubjectGender.label)) {
                Line(stringResource(R.string.ms_gender_personalization), stringResource(R.string.ms_settings_gender_hint),
                    value = stringResource(serviceSubjectGender.label)) {
                    openSheet(Sheet.SERVICE_SUBJECT_GENDER)
                }
            }
        }
        group {
            setting(R.string.ms_security, R.string.ms_security_hint) {
                Line(stringResource(R.string.ms_security), stringResource(R.string.ms_security_hint)) {
                    startActivity(Intent(this@MainActivity, SecurityActivity::class.java))
                }
            }
        }
        group {
            setting(R.string.ms_hdr_glass, R.string.ms_hdr_glass_hint) {
                PreferenceFlag(MonetSUSettings.GLASS_HDR_HIGHLIGHTS, true, R.string.ms_hdr_glass, R.string.ms_hdr_glass_hint, hdr::applyPreferences)
            }
            setting(R.string.ms_hdr_options, R.string.ms_hdr_options_hint) {
                PreferenceFlag(MonetSUSettings.HDR_OPTION_BACKGROUNDS, MonetSUSettings.DEFAULT_HDR_OPTION_BACKGROUNDS,
                    R.string.ms_hdr_options, R.string.ms_hdr_options_hint, hdr::applyPreferences)
                if (!hdr.supported()) {
                    Label(stringResource(R.string.ms_hdr_unavailable), 13, muted(),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
                }
            }
        }
        group {
            setting(R.string.ms_adb_activation, R.string.ms_adb_activation_hint) {
                Line(stringResource(R.string.ms_adb_activation), stringResource(R.string.ms_adb_activation_hint)) {
                    openSheet(Sheet.ADB_ACTIVATION)
                }
            }
            setting(R.string.ms_device_owner, R.string.ms_device_owner_hint) {
                Line(stringResource(R.string.ms_device_owner), stringResource(R.string.ms_device_owner_hint)) {
                    startActivity(Intent(this@MainActivity, DeviceOwnerActivity::class.java))
                }
            }
            setting(R.string.ms_runtime_permissions, R.string.ms_runtime_permissions_hint) {
                Line(stringResource(R.string.ms_runtime_permissions), stringResource(R.string.ms_runtime_permissions_hint)) {
                    startActivity(Intent(this@MainActivity, AppControlsActivity::class.java))
                }
            }
            setting(R.string.ms_system_tools, R.string.ms_system_tools_hint) {
                Line(stringResource(R.string.ms_system_tools), stringResource(R.string.ms_system_tools_hint)) {
                    startActivity(Intent(this@MainActivity, SystemToolsActivity::class.java))
                }
            }
            setting(R.string.ms_firewall, R.string.ms_firewall_hint) {
                Line(stringResource(R.string.ms_firewall), stringResource(R.string.ms_firewall_hint)) {
                    startActivity(Intent(this@MainActivity, AppControlsActivity::class.java)
                        .putExtra(AppControlsActivity.EXTRA_FIREWALL, true))
                }
            }
            setting(R.string.ms_automation, R.string.ms_automation_home_hint) {
                Line(stringResource(R.string.ms_automation), stringResource(R.string.ms_automation_home_hint)) {
                    startActivity(Intent(this@MainActivity, AutomationActivity::class.java))
                }
            }
            setting(R.string.ms_accessibility_mode, R.string.ms_accessibility_mode_description) {
                Line(stringResource(R.string.ms_accessibility_mode),
                    stringResource(R.string.ms_accessibility_mode_description), click = ::openAccessibilityMode)
            }
            setting(R.string.ms_accessibility_manager, R.string.ms_accessibility_hint) {
                Line(stringResource(R.string.ms_accessibility_manager), stringResource(R.string.ms_accessibility_hint)) {
                    startActivity(Intent(this@MainActivity, AccessibilityManagerActivity::class.java))
                }
            }
            setting(R.string.ms_compat_plugins, R.string.ms_compat_plugins_hint) {
                Line(stringResource(R.string.ms_compat_plugins), stringResource(R.string.ms_compat_plugins_hint),
                    click = ::openShizukuCompat)
            }
        }
        group {
            if (LocalNetworkAccess.required(this@MainActivity)) {
                setting(R.string.ms_local_network_permission, R.string.ms_local_network_granted, R.string.ms_local_network_needed) {
                    Line(stringResource(R.string.ms_local_network_permission),
                        stringResource(if (localNetworkGranted) R.string.ms_local_network_granted else R.string.ms_local_network_needed),
                        click = ::manageLocalNetworkPermission)
                }
            }
            setting(R.string.ms_wireless_start, R.string.ms_wireless_hint) {
                Line(stringResource(R.string.ms_wireless_start), stringResource(R.string.ms_wireless_hint)) {
                    openSheet(Sheet.STARTUP_OPTIONS)
                }
            }
            setting(R.string.ms_pair_title, R.string.ms_pair_safe_hint) {
                Line(stringResource(R.string.ms_pair_title), stringResource(R.string.ms_pair_safe_hint)) {
                    startActivity(Intent(this@MainActivity, AdbPairingTutorialActivity::class.java))
                }
            }
            setting(R.string.ms_start_after_pair, R.string.ms_start_after_pair_hint) {
                PreferenceFlag(PairingStatus.START_AFTER_PAIR, false,
                    R.string.ms_start_after_pair, R.string.ms_start_after_pair_hint)
            }
            setting(R.string.ms_no_wifi_start, R.string.ms_no_wifi_running, R.string.ms_no_wifi_ready, R.string.ms_no_wifi_tcp_ready, R.string.ms_tcp_discovering, R.string.ms_tcp_discover_hint) {
                OfflineStartupRow()
            }
            setting(R.string.ms_huawei_compat_title, R.string.ms_huawei_compat_hint) {
                Line(stringResource(R.string.ms_huawei_compat_title), stringResource(R.string.ms_huawei_compat_hint)) {
                    openSheet(Sheet.HUAWEI_COMPAT)
                }
            }
            setting(R.string.ms_computer_start, R.string.ms_computer_subtitle) {
                Line(stringResource(R.string.ms_computer_start), stringResource(R.string.ms_computer_subtitle)) {
                    openSheet(Sheet.COMPUTER)
                }
            }
            setting(R.string.ms_root_start, R.string.ms_root_subtitle) {
                Line(stringResource(R.string.ms_root_start), stringResource(R.string.ms_root_subtitle)) {
                    openSheet(Sheet.ROOT)
                }
            }
        }
        group {
            setting(R.string.ms_boot_modes, R.string.ms_settings_boot_hint, extra = getString(bootMode.label)) {
                Line(stringResource(R.string.ms_boot_modes), stringResource(R.string.ms_settings_boot_hint),
                    value = stringResource(bootMode.label)) {
                    openSheet(Sheet.BOOT_MODE)
                }
            }
            setting(R.string.ms_recovery, R.string.ms_recovery_hint) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Label(stringResource(R.string.ms_recovery), 17, weight = FontWeight.Medium)
                        Label(stringResource(R.string.ms_recovery_hint), 13, muted())
                    }
                    Switch(recovery, stringResource(R.string.ms_recovery)) { enabled ->
                        ServiceRecovery.setEnabled(enabled)
                        recovery = enabled
                    }
                }
            }
            setting(R.string.ms_offline_start, R.string.ms_offline_hint) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Label(stringResource(R.string.ms_offline_start), 17, weight = FontWeight.Medium)
                        Label(stringResource(R.string.ms_offline_hint), 13, muted())
                    }
                    Switch(offline, stringResource(R.string.ms_offline_start)) { enabled ->
                        OfflineAccess.setEnabled(enabled)
                        offline = enabled
                    }
                }
            }
            setting(R.string.ms_stop_notice, R.string.ms_stop_notice_hint) {
                PreferenceFlag(ServiceRecovery.STOP_NOTIFICATIONS, ServiceRecovery.DEFAULT_STOP_NOTIFICATIONS,
                    R.string.ms_stop_notice, R.string.ms_stop_notice_hint) {
                    if (MonetSUSettings.getPreferences().getBoolean(ServiceRecovery.STOP_NOTIFICATIONS, ServiceRecovery.DEFAULT_STOP_NOTIFICATIONS)) {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            requestStopNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    } else ServiceRecovery.clearStopNotice()
                }
            }
            setting(R.string.ms_service_status_notification, R.string.ms_service_status_notification_hint) {
                PreferenceFlag(ServiceStatusNotification.KEY, ServiceStatusNotification.DEFAULT_ENABLED, R.string.ms_service_status_notification,
                    R.string.ms_service_status_notification_hint) {
                    if (ServiceStatusNotification.enabled() && Build.VERSION.SDK_INT >= 33 &&
                        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        requestStopNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else ServiceStatusNotification.syncFromForeground(this@MainActivity)
                }
            }
            setting(R.string.ms_refresh_on_resume, R.string.ms_refresh_on_resume_hint) {
                PreferenceFlag(DebuggingPreferences.REFRESH_ON_RESUME, true, R.string.ms_refresh_on_resume,
                    R.string.ms_refresh_on_resume_hint) {
                    if (MonetSUSettings.getPreferences().getBoolean(DebuggingPreferences.REFRESH_ON_RESUME, true)) reload()
                }
            }
            setting(R.string.ms_keep_screen_on_start, R.string.ms_keep_screen_on_start_hint) {
                PreferenceFlag(StarterActivity.KEEP_SCREEN_ON_START, false,
                    R.string.ms_keep_screen_on_start, R.string.ms_keep_screen_on_start_hint)
            }
            setting(R.string.ms_developer_options, R.string.ms_developer_hint) {
                Line(stringResource(R.string.ms_developer_options),stringResource(R.string.ms_developer_hint)) { developerOptions() }
            }
            setting(R.string.ms_battery_exemption, R.string.ms_battery_exempted, R.string.ms_battery_not_exempt) {
                Line(stringResource(R.string.ms_battery_exemption),
                    stringResource(if (batteryExempt) R.string.ms_battery_exempted else R.string.ms_battery_not_exempt)) {
                    requestBatteryExemption()
                }
            }
            setting(R.string.ms_oem_autostart, R.string.ms_oem_autostart_hint) {
                Line(stringResource(R.string.ms_oem_autostart), stringResource(R.string.ms_oem_autostart_hint)) {
                    openOemStartupSettings()
                }
            }
        }
        group(standalone = true) {
            setting(R.string.ms_tcp_mode, R.string.ms_tcp_warning, R.string.ms_tcp_fixed_port,
                R.string.ms_tcp_random, R.string.ms_tcp_open, R.string.ms_tcp_use_existing,
                R.string.ms_tcp_close, R.string.ms_tcp_unselect, R.string.ms_tcp_discover,
                R.string.ms_tcp_persist, R.string.ms_tcp_persist_hint, R.string.ms_tcp_persist_enable,
                R.string.ms_tcp_persist_disable, R.string.ms_tcp_off,
                extra = TcpDebugging.configuredPort().toString()) {
                TcpDebuggingPanel()
            }
        }
        group {
            setting(R.string.ms_restore_wireless_debugging, R.string.ms_restore_wireless_debugging_hint) {
                PreferenceFlag(DebuggingPreferences.RESTORE_WIRELESS, false, R.string.ms_restore_wireless_debugging,
                    R.string.ms_restore_wireless_debugging_hint) {
                    DebuggingPreferences.sync(this@MainActivity)
                    if (MonetSUSettings.getPreferences().getBoolean(DebuggingPreferences.RESTORE_WIRELESS, false) &&
                        !DebuggingPreferences.hasPermission(this@MainActivity)) toast(getString(R.string.ms_debug_settings_permission_missing))
                }
            }
            setting(R.string.ms_usb_at_manual_start, R.string.ms_usb_at_manual_start_hint) {
                PreferenceFlag(DebuggingPreferences.USB_ON_MANUAL_START, false,
                    R.string.ms_usb_at_manual_start, R.string.ms_usb_at_manual_start_hint) {
                    if (MonetSUSettings.getPreferences().getBoolean(DebuggingPreferences.USB_ON_MANUAL_START, false) &&
                        !DebuggingPreferences.hasPermission(this@MainActivity)) toast(getString(R.string.ms_debug_settings_permission_missing))
                }
            }
            setting(R.string.ms_disable_usb_at_boot, R.string.ms_disable_usb_at_boot_hint) {
                PreferenceFlag(DebuggingPreferences.DISABLE_USB_AT_BOOT, false, R.string.ms_disable_usb_at_boot,
                    R.string.ms_disable_usb_at_boot_hint) {
                    if (MonetSUSettings.getPreferences().getBoolean(DebuggingPreferences.DISABLE_USB_AT_BOOT, false) &&
                        !DebuggingPreferences.hasPermission(this@MainActivity)) toast(getString(R.string.ms_debug_settings_permission_missing))
                }
                if (!debugSettingsAllowed) {
                    val grant = "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Label(stringResource(R.string.ms_debug_settings_permission_missing), 13, muted())
                        Label(grant, 13, accent())
                        Action(stringResource(R.string.ms_copy_command), Modifier.fillMaxWidth()) {
                            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MonetSU", grant))
                            toast(getString(R.string.ms_command_copied))
                        }
                    }
                }
            }
            setting(R.string.ms_pause_usb_debugging, R.string.ms_pause_usb_debugging_hint) {
                Line(stringResource(R.string.ms_pause_usb_debugging), stringResource(R.string.ms_pause_usb_debugging_hint)) {
                    startActivity(Intent(this@MainActivity, DebugPauseActivity::class.java)
                        .putExtra(DebugPauseActivity.EXTRA_DEVELOPER_OPTIONS, false))
                }
            }
            setting(R.string.ms_pause_developer_options, R.string.ms_pause_developer_options_hint) {
                Line(stringResource(R.string.ms_pause_developer_options), stringResource(R.string.ms_pause_developer_options_hint)) {
                    startActivity(Intent(this@MainActivity, DebugPauseActivity::class.java)
                        .putExtra(DebugPauseActivity.EXTRA_DEVELOPER_OPTIONS, true))
                }
            }
        }
        group {
            setting(R.string.ms_root_drop, R.string.ms_root_drop_hint) {
                PreferenceFlag(MonetSUSettings.ROOT_DROP_TO_SHELL, false, R.string.ms_root_drop, R.string.ms_root_drop_hint)
            }
            setting(R.string.ms_process_guard, R.string.ms_process_guard_hint) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Label(stringResource(R.string.ms_process_guard), 17, weight = FontWeight.Medium)
                        Label(stringResource(R.string.ms_process_guard_hint), 13, muted())
                    }
                    Switch(guard, stringResource(R.string.ms_process_guard)) { enabled ->
                        ServiceRecovery.setGuardEnabled(enabled)
                        guard = enabled
                    }
                }
            }
            setting(R.string.ms_disable_usb_after_start, R.string.ms_disable_usb_after_start_hint) {
                PreferenceFlag(ServiceStartup.DISABLE_USB_AFTER_START, false,
                    R.string.ms_disable_usb_after_start, R.string.ms_disable_usb_after_start_hint)
            }
            setting(R.string.ms_hide_recents, R.string.ms_hide_recents_hint) {
                PreferenceFlag(MonetSUSettings.HIDE_FROM_RECENTS, false, R.string.ms_hide_recents,
                    R.string.ms_hide_recents_hint, ::applyRecentsPreference)
                }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setting(R.string.ms_wireless_port, R.string.ms_wireless_port_hint, extra = configuredWirelessPort?.toString() ?: getString(R.string.ms_wireless_port_auto)) {
                    Line(
                        stringResource(R.string.ms_wireless_port),
                        stringResource(R.string.ms_wireless_port_hint),
                        value = configuredWirelessPort?.toString() ?: stringResource(R.string.ms_wireless_port_auto),
                    ) { openSheet(Sheet.WIRELESS_PORT) }
                }
            }
        }
        group {
            setting(R.string.ms_live_log_toggle, R.string.ms_settings_live_log_hint) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Label(stringResource(R.string.ms_live_log_toggle), 17, weight = FontWeight.Medium)
                        Label(stringResource(R.string.ms_settings_live_log_hint), 13, muted())
                    }
                    Switch(loggingEnabled, stringResource(R.string.ms_live_log_toggle)) { enabled ->
                        Diagnostics.setLoggingEnabled(enabled)
                        loggingEnabled = enabled
                        lifecycleScope.launch(Dispatchers.IO) { Diagnostics.readServiceLog() }
                    }
                }
            }
            setting(R.string.ms_crash_log, R.string.ms_settings_crash_log_hint) {
                Line(stringResource(R.string.ms_crash_log), stringResource(R.string.ms_settings_crash_log_hint)) {
                    startActivity(Intent(this@MainActivity, CrashLogActivity::class.java))
                }
            }
            setting(R.string.ms_clear_cache, R.string.ms_cache_clear_hint, extra = currentCacheLabel) {
                Line(stringResource(R.string.ms_clear_cache), stringResource(R.string.ms_cache_clear_hint),
                    value = cacheSizeLabel()) { openSheet(Sheet.CLEAR_CACHE) }
            }
            setting(R.string.ms_backup, R.string.ms_backup_hint) {
                Line(stringResource(R.string.ms_backup), stringResource(R.string.ms_backup_hint)) {
                    backupSettings.launch(Intent(this@MainActivity, BackupActivity::class.java))
                }
            }
        }
        group {
            setting(R.string.ms_update_title, R.string.ms_settings_updates_hint, extra = updateChannel.label) {
                Line(stringResource(R.string.ms_update_title), stringResource(R.string.ms_settings_updates_hint),
                    value = updateChannel.label) { openSheet(Sheet.UPDATES) }
            }
            setting(R.string.ms_about, R.string.ms_settings_about_hint, extra = BuildConfig.VERSION_NAME) {
                Line(stringResource(R.string.ms_about), stringResource(R.string.ms_settings_about_hint),
                    value = BuildConfig.VERSION_NAME) { openSheet(Sheet.ABOUT) }
            }
            setting(R.string.ms_licenses, R.string.ms_settings_licenses_hint) {
                Line(stringResource(R.string.ms_licenses), stringResource(R.string.ms_settings_licenses_hint)) {
                    openSheet(Sheet.LICENSES)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AppSearchField(query, R.string.ms_settings_search) { query = it }
            var hasResults = false
            groups.forEach { group ->
                val visible = group.entries.filter { entry ->
                    terms.all { term -> entry.searchText.any { it.contains(term, ignoreCase = true) } }
                }
                if (visible.isNotEmpty()) {
                    hasResults = true
                    key(group.entries.first().id) {
                        if (group.standalone) {
                            visible.forEach { it.content() }
                        } else {
                            Block {
                                visible.forEachIndexed { index, entry ->
                                    if (index > 0) Rule()
                                    key(entry.id) { entry.content() }
                                }
                            }
                        }
                    }
                }
            }
            if (!hasResults) {
                Label(stringResource(R.string.ms_settings_search_empty), 14, muted(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp))
            }
        }
    }

    private data class SettingsSearchEntry(
        val id: Int,
        val searchText: List<String>,
        val content: @Composable () -> Unit,
    )

    private data class SettingsSearchGroup(
        val entries: List<SettingsSearchEntry>,
        val standalone: Boolean,
    )

    @Composable
    private fun cacheSizeLabel(): String {
        val usage = cacheUsage
        return when {
            cacheClearing || usage == null -> stringResource(R.string.ms_cache_calculating)
            !usage.complete -> stringResource(R.string.ms_cache_size_unavailable)
            else -> Formatter.formatShortFileSize(this, usage.bytes)
        }
    }

    private fun clearCache() {
        if (cacheClearing) return
        cacheClearing = true
        lifecycleScope.launch {
            try {
                val (cleared, current) = withContext(Dispatchers.IO) {
                    val cleared = AppCache.scan(this@MainActivity, clear = true)
                    cleared to AppCache.scan(this@MainActivity)
                }
                cacheUsage = current
                if (!cleared.complete) toast(getString(R.string.ms_cache_clear_failed))
            } finally {
                cacheClearing = false
            }
        }
    }

    @Composable
    private fun PreferenceFlag(
        key: String,
        defaultValue: Boolean,
        @StringRes title: Int,
        @StringRes hint: Int,
        onChanged: () -> Unit = {},
    ) {
        val preferences = MonetSUSettings.getPreferences()
        var enabled by remember(key) { mutableStateOf(preferences.getBoolean(key, defaultValue)) }
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Label(stringResource(title), 17, weight = FontWeight.Medium)
                Label(stringResource(hint), 13, muted())
            }
            Switch(enabled, stringResource(title)) { value ->
                preferences.edit().putBoolean(key, value).apply()
                enabled = value
                onChanged()
            }
        }
    }

    @Composable
    private fun AppScopeSelector() {
        SegmentedOptions(AppScope.entries, appScope, { stringResource(it.label) }) { scope ->
            if (scope != appScope) {
                appScope = scope
                appFilter = AppFilter.ALL
                selection = null
                clients = emptyList()
                reload()
            }
        }
    }

    @Composable
    private fun AppStatusFilterButton() {
        val active = appFilter != AppFilter.ALL
        val title = stringResource(R.string.ms_app_status_filter)
        StatusFilterButton(
            label = if (active) stringResource(appFilter.label) else title,
            active = active,
            description = title.takeIf { active },
        ) { openSheet(Sheet.APP_STATUS_FILTER) }
    }

    private fun openSheet(sheet: Sheet, document: String? = null, app: Client? = null) {
        val replacesDialog = detailPage != null
        detailPage?.back?.dispose()
        // Register as soon as the dialog opens, including a swipe before its first frame.
        val back = BackMotion(animateEntrance = true) {
            if (document == null) dismissSheet() else openSheet(sheet)
        }
        detailPage = DetailPage(sheet, document, replacesDialog, back, app)
        onBackPressedDispatcher.addCallback(this, back)
    }

    private fun dismissSheet() {
        if (detailPage?.sheet == Sheet.INITIAL_GENDER &&
            !MonetSUSettings.getPreferences().contains(SERVICE_SUBJECT_GENDER_KEY)) {
            saveServiceSubjectGender(ServiceSubjectGender.UNSET)
        }
        if (detailPage?.sheet == Sheet.APP_ICON_PIN) {
            shortcutPhoto = null
            shortcutPinRequested = false
        }
        detailPage?.back?.dispose()
        detailPage = null
    }

    private fun saveServiceSubjectGender(option: ServiceSubjectGender) {
        serviceSubjectGender = option
        MonetSUSettings.getPreferences().edit().putString(SERVICE_SUBJECT_GENDER_KEY, option.name).apply()
    }

    private fun chooseShortcutPhoto() {
        if (!LauncherIcons.canCustomize(this)) {
            if (detailPage?.sheet != Sheet.APP_ICON_PIN) openSheet(Sheet.APP_ICON_PIN)
            return
        }
        dismissSheet()
        pickIcon.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun requestShortcutIcon(photo: Bitmap) {
        val result = try {
            LauncherIcons.applyPhoto(this, photo)
        } catch (_: IllegalStateException) {
            LauncherIcons.PhotoResult.UNAVAILABLE
        } catch (_: SecurityException) {
            LauncherIcons.PhotoResult.UNAVAILABLE
        }
        if (result == LauncherIcons.PhotoResult.UPDATED) {
            dismissSheet()
        } else {
            shortcutPinRequested = result == LauncherIcons.PhotoResult.REQUESTED
        }
    }

    private fun openShortcutPermissionSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null)))
        } catch (_: ActivityNotFoundException) {
            toast(getString(R.string.ms_app_icon_error))
        }
    }

    @Composable
    private fun TcpDebuggingPanel() {
        var portText by remember { mutableStateOf(TcpDebugging.configuredPort().toString()) }
        var random by remember { mutableStateOf(TcpDebugging.random()) }
        var recorded by remember { mutableStateOf(TcpDebugging.recordedPort()) }
        var selected by remember { mutableStateOf(TcpDebugging.selectedPort()) }
        var owned by remember { mutableStateOf(TcpDebugging.owned()) }
        var persisted by remember { mutableStateOf(PersistentTcpDebugging.recordedPort()) }
        var persistVerified by remember { mutableStateOf(PersistentTcpDebugging.lastVerified()) }
        var action by remember { mutableStateOf(0) }
        var busy by remember { mutableStateOf(false) }
        var result by remember { mutableStateOf<Int?>(null) }
        fun refreshState() {
            recorded = TcpDebugging.recordedPort()
            selected = TcpDebugging.selectedPort()
            tcpReadyPort = selected
            owned = TcpDebugging.owned()
            persisted = PersistentTcpDebugging.recordedPort()
            persistVerified = PersistentTcpDebugging.lastVerified()
        }
        val validPort = portText.toIntOrNull()?.takeIf { it in 1024..65535 }
        fun perform(which: Int) {
            if (busy) return
            val port = validPort
            if (which in 1..2 && port == null) return
            action = 0
            busy = true
            result = null
            lifecycleScope.launch {
                try {
                    when (which) {
                        1 -> {
                            val chosen = requireNotNull(port)
                            TcpDebugging.setConfiguration(chosen, random)
                            TcpDebugging.activate(chosen, random)
                        }
                        2 -> {
                            val chosen = requireNotNull(port)
                            TcpDebugging.setConfiguration(chosen, random)
                            TcpDebugging.useExisting(chosen)
                        }
                        3 -> TcpDebugging.deactivate()
                        4 -> if (!TcpDebugging.verify()) result = R.string.ms_tcp_unverified
                        5 -> {
                            val found = TcpDebugging.discoverExisting()
                            if (found == null) result = R.string.ms_tcp_discover_none
                            else portText = found.toString()
                        }
                        6 -> PersistentTcpDebugging.enable()
                        7 -> PersistentTcpDebugging.disable()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: TcpFailure) {
                    result = error.label
                } catch (_: Exception) {
                    result = R.string.ms_tcp_unverified
                } finally {
                    refreshState()
                    busy = false
                }
            }
        }
        Block {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label(stringResource(R.string.ms_tcp_mode), 18, weight = FontWeight.SemiBold)
                Label(stringResource(R.string.ms_tcp_warning), 13, muted())
                val current = recorded
                Label(if (current == null) stringResource(R.string.ms_tcp_off)
                    else if (selected == null) stringResource(R.string.ms_tcp_pending, current)
                    else stringResource(if (owned) R.string.ms_tcp_active_owned else R.string.ms_tcp_active_existing, current), 15, accent())
                if (busy) Label(stringResource(R.string.ms_waiting_service), 14, muted())
                result?.let { Label(stringResource(it), 14, muted()) }
                if (!busy && current == null) {
                    Action(stringResource(R.string.ms_tcp_discover), Modifier.fillMaxWidth()) { action = 5 }
                    Label(stringResource(R.string.ms_tcp_fixed_port), 15)
                    BasicTextField(portText, { portText = it.filter(Char::isDigit).take(5) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(color = ink(), fontSize = 18.sp),
                        modifier = Modifier.fillMaxWidth().background(paper(), RoundedCornerShape(12.dp)).padding(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(stringResource(R.string.ms_tcp_random), 15, modifier = Modifier.weight(1f))
                        Switch(random, stringResource(R.string.ms_tcp_random)) { random = it }
                    }
                    if (validPort != null) {
                        Action(stringResource(R.string.ms_tcp_open), Modifier.fillMaxWidth()) { action = 1 }
                        Action(stringResource(R.string.ms_tcp_use_existing), Modifier.fillMaxWidth()) { action = 2 }
                    } else Label(stringResource(R.string.ms_tcp_invalid_port), 13, muted())
                } else if (!busy && current != null) {
                    Action(stringResource(R.string.ms_refresh), Modifier.fillMaxWidth()) { perform(4) }
                    if (persisted == null) {
                        Action(stringResource(if (owned) R.string.ms_tcp_close else R.string.ms_tcp_unselect), Modifier.fillMaxWidth(), danger = owned) { action = 3 }
                    }
                }
                Rule()
                Label(stringResource(R.string.ms_tcp_persist), 18, weight = FontWeight.SemiBold)
                Label(stringResource(R.string.ms_tcp_persist_hint), 13, muted())
                val persistentPort = persisted
                if (persistentPort != null) {
                    Label(stringResource(if (persistVerified) R.string.ms_tcp_persist_recorded else R.string.ms_tcp_persist_pending, persistentPort), 15, accent())
                    if (!busy) Action(stringResource(R.string.ms_tcp_persist_disable), Modifier.fillMaxWidth(), danger = true) { action = 7 }
                } else if (!busy && owned && selected != null) {
                    Action(stringResource(R.string.ms_tcp_persist_enable), Modifier.fillMaxWidth()) { action = 6 }
                } else if (!busy) {
                    Label(stringResource(R.string.ms_tcp_persist_owned_required), 13, muted())
                }
            }
        }
        if (action != 0) Dialog(onDismissRequest = { action = 0 }) {
            val entrance = rememberDialogEntrance()
            GlassDialogPanel(Modifier.dialogEntrance(entrance)) {
                FixedDialogLayout(
                    header = {
                        Label(stringResource(when (action) {
                            1 -> R.string.ms_tcp_open
                            2 -> R.string.ms_tcp_use_existing
                            5 -> R.string.ms_tcp_discover
                            6 -> R.string.ms_tcp_persist_enable
                            7 -> R.string.ms_tcp_persist_disable
                            else -> if (owned) R.string.ms_tcp_close else R.string.ms_tcp_unselect
                        }), 20, weight = FontWeight.Bold)
                    },
                    footer = {
                        Action(stringResource(R.string.ms_continue_start), Modifier.fillMaxWidth(), primary = true) {
                            val which = action
                            identity.run { perform(which) }
                        }
                        Action(stringResource(R.string.ms_close), Modifier.fillMaxWidth()) { action = 0 }
                    },
                ) {
                    Label(stringResource(when (action) {
                        1 -> R.string.ms_tcp_open_confirm
                        2 -> R.string.ms_tcp_existing_confirm
                        5 -> R.string.ms_tcp_discover_hint
                        6 -> R.string.ms_tcp_persist_warning
                        7 -> R.string.ms_tcp_persist_disable_confirm
                        else -> if (owned) R.string.ms_tcp_close_confirm else R.string.ms_tcp_unselect_confirm
                    }), 14, muted())
                }
            }
        }
    }

    @Composable
    private fun OfflineStartupRow() {
        val offline by OfflineAccess.connection.collectAsState()
        val tcp = tcpReadyPort
        val ready = offline != null && OfflineAccess.canStart()
        val hint = when {
            service != null -> R.string.ms_no_wifi_running
            ready -> R.string.ms_no_wifi_ready
            tcp != null -> R.string.ms_no_wifi_tcp_ready
            discoveringTcp -> R.string.ms_tcp_discovering
            else -> R.string.ms_tcp_discover_hint
        }
        Line(stringResource(R.string.ms_no_wifi_start), stringResource(hint)) {
            if (service != null) toast(getString(R.string.ms_no_wifi_running))
            else if (ready) launchOfflineStarter()
            else if (tcp != null) launchWirelessStarter(replaceRunning = false)
            else discoverTcpAndStart()
        }
    }

    private fun discoverTcpAndStart() = identity.run {
        if (discoveringTcp || service != null) return@run
        discoveringTcp = true
        lifecycleScope.launch {
            try {
                val port = TcpDebugging.discoverExisting()
                tcpReadyPort = TcpDebugging.selectedPort()
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || isFinishing || isDestroyed) return@launch
                if (port != null) {
                    dismissSheet()
                    startActivity(Intent(this@MainActivity, StarterActivity::class.java)
                        .putExtra(StarterActivity.EXTRA_IS_ROOT, false)
                        .putExtra(StarterActivity.EXTRA_REPLACE_RUNNING, false))
                } else {
                    toast(getString(R.string.ms_tcp_discover_none))
                    openSheet(Sheet.STARTUP_OPTIONS)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: TcpFailure) {
                toast(getString(error.label))
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) openSheet(Sheet.STARTUP_OPTIONS)
            } catch (_: Exception) {
                toast(getString(R.string.ms_tcp_discover_none))
            } finally {
                discoveringTcp = false
            }
        }
    }

    private fun openSystemSettings(intent: Intent): Boolean = runCatching {
        val info = packageManager.resolveActivity(intent, PackageManager.MATCH_SYSTEM_ONLY)?.activityInfo
            ?: return false
        if (!info.exported || info.applicationInfo.flags and
            (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) return false
        intent.component = ComponentName(info.packageName, info.name)
        startActivity(intent)
        true
    }.getOrDefault(false)

    private fun openAppSettings() {
        if (!openSystemSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", packageName, null)))) {
            toast(getString(R.string.ms_system_settings_unavailable))
        }
    }

    private fun requestBatteryExemption() {
        val power = getSystemService(PowerManager::class.java)
        batteryExempt = power.isIgnoringBatteryOptimizations(packageName)
        if (!batteryExempt && openSystemSettings(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                android.net.Uri.fromParts("package", packageName, null)))) return
        if (!openSystemSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) openAppSettings()
    }

    private fun openOemStartupSettings() {
        if (com.monetcarlos.monetsu.manager.tools.OemStartupNavigation.openVendorSettings(this)) return
        startActivity(Intent(this, com.monetcarlos.monetsu.manager.tools.OemStartupGuideActivity::class.java))
    }

    private fun launchOfflineStarter() = identity.run {
        dismissSheet()
        startActivity(Intent(this, StarterActivity::class.java)
            .putExtra(StarterActivity.EXTRA_IS_ROOT, false)
            .putExtra(StarterActivity.EXTRA_OFFLINE, true))
    }

    private fun launchWirelessStarter(replaceRunning: Boolean) = identity.run {
        dismissSheet()
        startActivity(Intent(this, StarterActivity::class.java)
            .putExtra(StarterActivity.EXTRA_IS_ROOT, false)
            .putExtra(StarterActivity.EXTRA_REPLACE_RUNNING, replaceRunning))
    }

    private fun developerOptions() {
        try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key","toggle_adb_wireless")) }
        catch(e:ActivityNotFoundException) { toast(getString(R.string.ms_enable_developer)) }
    }

    @Composable private fun Detail(page: DetailPage, dialogBackdrop: Backdrop) {
        val current = page.sheet
        val document = page.document
        val detailBack = page.back
        LaunchedEffect(detailBack) { detailBack.enter() }
        val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
        val close = { detailBack.close(if (rtl) -1f else 1f) }
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize()
                .drawBehind {
                    val dim = if (page.replacesDialog) 1f else detailBack.entrance
                    val opacity = DIALOG_DIM * dim * if (document != null) 1f else (1f - detailBack.progress)
                    drawRect(Color.Black, alpha = opacity)
                }
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = close)
                .semantics { hideFromAccessibility() })
            Box(
                Modifier.align(Alignment.Center).systemBarsPadding().imePadding().padding(24.dp)
                    .widthIn(max = 480.dp).fillMaxWidth().graphicsLayer {
                        val progress = detailBack.progress
                        applyDialogEntrance(detailBack.entrance)
                        translationX = 22.dp.toPx() * detailBack.offset
                        scaleX *= 1f - .08f * progress
                        scaleY = scaleX
                        alpha *= 1f - ((progress - .65f) / .35f).coerceIn(0f, 1f)
                    }.dialogGlass(dialogBackdrop).hdrOptionFill(hdr)
                    .pointerInput(Unit) {
                        awaitPointerEventScope { while (true) awaitPointerEvent() }
                    }
            ) {
                FixedDialogLayout(
                    spacing = 15.dp,
                    header = { Label(document ?: stringResource(current.title), 22, weight = FontWeight.Bold) },
                    footer = {
                        when (current) {
                            Sheet.ADB_STOP -> {
                                page.app?.independentAdb?.let { app ->
                                    Action(stringResource(R.string.ms_stop), Modifier.fillMaxWidth(), danger = true) {
                                        stopIndependentAdb(app)
                                    }
                                }
                            }
                            Sheet.BATCH_REVOKE -> {
                                Action(stringResource(R.string.ms_batch_revoke), Modifier.fillMaxWidth(), danger = true) { identity.run(action = ::revokeSelection) }
                            }
                            Sheet.CLEAR_CACHE -> {
                                if (!cacheClearing && cacheUsage?.let { it.bytes > 0 || !it.complete } == true) {
                                    Action(stringResource(R.string.ms_clear_cache), Modifier.fillMaxWidth(), danger = true,
                                        click = ::clearCache)
                                }
                            }
                            Sheet.STOP_ACCESSIBILITY -> {
                                Action(stringResource(R.string.ms_stop), Modifier.fillMaxWidth(), danger = true) {
                                    dismissSheet()
                                    MonetSUAccessibilityService.connection.value?.disableSelf()
                                }
                            }
                            Sheet.STOP -> {
                                Action(stringResource(R.string.ms_stop), Modifier.fillMaxWidth(), danger = true) {
                                    identity.run {
                                        dismissSheet()
                                        ServiceRecovery.pauseForStop()
                                        runCatching { MonetSU.exit() }.onFailure {
                                            if (MonetSU.pingBinder()) toast(getString(R.string.ms_stop_failed))
                                        }
                                    }
                                }
                            }
                            Sheet.COMPUTER -> {
                                Action(stringResource(R.string.ms_copy_command),Modifier.fillMaxWidth(),true) {
                                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MonetSU",Starter.adbCommand))
                                    toast(getString(R.string.ms_command_copied)); dismissSheet()
                                }
                            }
                            Sheet.ROOT -> {
                                Action(stringResource(R.string.ms_continue_start),Modifier.fillMaxWidth(),true) {
                                    identity.run {
                                        dismissSheet()
                                        startActivity(Intent(this@MainActivity, StarterActivity::class.java)
                                            .putExtra(StarterActivity.EXTRA_IS_ROOT, true)
                                            .putExtra(StarterActivity.EXTRA_REPLACE_RUNNING, service != null))
                                    }
                                }
                            }
                            else -> Unit
                        }
                        Action(
                            stringResource(if (current == Sheet.ADB_STOP) R.string.ms_adb_service_keep else R.string.ms_close),
                            Modifier.fillMaxWidth(),
                            click = close,
                        )
                    },
                ) {
                    when(current) {
                        Sheet.UPDATES -> {
                            Label(stringResource(R.string.ms_update_channel), 15, muted())
                            SegmentedOptions(UpdateChannel.entries, updateChannel, { it.label }) { channel ->
                                if (channel != updateChannel) {
                                    updateJob?.cancel()
                                    checkingUpdate = false
                                    availableUpdate = null
                                    updateChannel = channel
                                    MonetSUSettings.getPreferences().edit().putString(UpdateFeed.CHANNEL, channel.name).apply()
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Label(stringResource(R.string.ms_update_auto), modifier = Modifier.weight(1f))
                                Switch(autoUpdates, stringResource(R.string.ms_update_auto)) { enabled ->
                                    autoUpdates = enabled
                                    MonetSUSettings.getPreferences().edit().putBoolean(UpdateFeed.AUTO, enabled).apply()
                                }
                            }
                            Action(stringResource(if (checkingUpdate) R.string.ms_update_checking else R.string.ms_update_check),
                                Modifier.fillMaxWidth(), primary = true) { checkForUpdate(manual = true) }
                            availableUpdate?.let { release ->
                                Label(stringResource(R.string.ms_update_available, release.version), weight = FontWeight.Bold)
                                if (release.notes.isNotBlank()) Label(release.notes, 14, muted())
                                Action(stringResource(R.string.ms_update_download), Modifier.fillMaxWidth(), primary = true) {
                                    openWebLink(android.net.Uri.parse(release.apkUrl), getString(R.string.ms_update_download))
                                }
                                Action(stringResource(R.string.ms_update_open), Modifier.fillMaxWidth()) {
                                    openWebLink(android.net.Uri.parse(release.pageUrl), getString(R.string.ms_update_open))
                                }
                            }
                        }
                        Sheet.APP_ICON -> {
                            ChoiceOptions(LauncherIconStyle.entries, iconStyle, { stringResource(it.label) }) { style ->
                                try {
                                    if (style == LauncherIconStyle.CUSTOM) {
                                        chooseShortcutPhoto()
                                    } else {
                                        LauncherIcons.setBuiltIn(this@MainActivity, style)
                                        dismissSheet()
                                    }
                                } catch (_: Exception) {
                                    toast(getString(R.string.ms_app_icon_error))
                                }
                            }
                            Label(stringResource(R.string.ms_app_icon_custom_hint), 15, muted())
                        }
                        Sheet.APP_ICON_PIN -> {
                            Label(stringResource(if (shortcutPinRequested) R.string.ms_app_icon_pin_confirm
                                else R.string.ms_app_icon_pin_permission), 15, muted())
                            val photo = shortcutPhoto
                            if (photo != null) {
                                Action(stringResource(R.string.ms_app_icon_pin_retry), Modifier.fillMaxWidth()) {
                                    requestShortcutIcon(photo)
                                }
                            } else {
                                Action(stringResource(R.string.ms_app_icon_pick_photo), Modifier.fillMaxWidth()) {
                                    chooseShortcutPhoto()
                                }
                            }
                            Action(stringResource(R.string.ms_app_icon_pin_settings), Modifier.fillMaxWidth()) {
                                openShortcutPermissionSettings()
                            }
                        }
                        Sheet.BOOT_MODE -> {
                            ChoiceOptions(BootMode.entries, bootMode, { stringResource(it.label) }) { mode ->
                                BootStartupJob.setMode(this@MainActivity, mode)
                                bootMode = mode
                            }
                            Label(stringResource(bootMode.hint), 15, muted())
                        }
                        Sheet.APP_ACCESS -> page.app?.let { AppAccessOptions(it, close) }
                        Sheet.AUTHORIZATION_DIAGNOSTICS -> page.app?.let { AuthorizationDiagnostics(it) }
                        Sheet.SHIZUKU_COMPAT -> {
                            Block {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Label(stringResource(R.string.ms_shizuku_compat), 17, weight = FontWeight.SemiBold)
                                    Label("moe.shizuku.privileged.api", 13, muted())
                                    Label(stringResource(R.string.ms_shizuku_compat_hint), 15, muted())
                                    CompatibilityOptions(CompatibilityPlugin.SHIZUKU)
                                }
                            }
                            Block {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Label(stringResource(R.string.ms_dhizuku_name), 17, weight = FontWeight.SemiBold)
                                    Label("com.rosan.dhizuku", 13, muted())
                                    Label(stringResource(R.string.ms_dhizuku_bridge_hint), 15, muted())
                                    CompatibilityOptions(CompatibilityPlugin.DHIZUKU)
                                    if (pluginStatus[CompatibilityPlugin.DHIZUKU]?.state == CompatibilityPlugin.State.CONFLICT) {
                                        packageManager.getLaunchIntentForPackage(DhizukuBridge.PACKAGE)?.let { launch ->
                                            Action(stringResource(R.string.ms_dhizuku_open), Modifier.fillMaxWidth()) {
                                                openAccessManager(launch, R.string.ms_dhizuku_open_failed)
                                            }
                                        }
                                    }
                                    Action(stringResource(R.string.ms_device_owner), Modifier.fillMaxWidth()) {
                                        startActivity(Intent(this@MainActivity, DeviceOwnerActivity::class.java))
                                    }
                                }
                            }
                        }
                        Sheet.ADB_ACTIVATION -> AdbActivationOptions()
                        Sheet.ADB_STOP -> page.app?.let { target ->
                            Label(stringResource(R.string.ms_adb_service_stop_hint, target.name), 15, muted())
                        }
                        Sheet.APP_ACCESS_UNAVAILABLE -> {
                            val target = page.app
                            target?.let { Label(it.name, 17, weight = FontWeight.Medium) }
                            if (target?.independentAdb != null) {
                                Label(stringResource(R.string.ms_adb_activation_unsupported), 15, muted())
                                Action(stringResource(R.string.ms_adb_activation_open_app), Modifier.fillMaxWidth()) {
                                    if (openAccessManager(packageManager.getLaunchIntentForPackage(target.pkg),
                                            R.string.ms_adb_activation_failed)) close()
                                }
                            } else {
                                Label(stringResource(R.string.ms_app_access_try_unavailable), 15, muted())
                            }
                            if (target != null) {
                                if (UserHandle.getUserHandleForUid(target.uid) == Process.myUserHandle()) {
                                    Action(stringResource(R.string.ms_runtime_permissions), Modifier.fillMaxWidth()) {
                                        startActivity(Intent(this@MainActivity, AppControlsActivity::class.java)
                                            .putExtra(AppControlsActivity.EXTRA_PACKAGE, target.pkg))
                                    }
                                }
                                Action(stringResource(R.string.ms_authorization_diagnostics), Modifier.fillMaxWidth()) {
                                    openSheet(Sheet.AUTHORIZATION_DIAGNOSTICS, app = target)
                                }
                            }
                        }
                        Sheet.APP_STATUS_FILTER -> {
                            AuthorizationAllowlist()
                            ChoiceOptions(AppFilter.entries, appFilter, { stringResource(it.label) }) { filter ->
                                appFilter = filter
                                close()
                            }
                        }
                        Sheet.BATCH_REVOKE -> {
                            Label(stringResource(R.string.ms_batch_revoke_hint, selection.orEmpty().size), 15, muted())
                        }
                        Sheet.APPEARANCE -> ChoiceOptions(
                            Appearance.entries, appearance,
                            label = { stringResource(it.label) }
                        ) { option ->
                            dismissSheet()
                            if (option != appearance) {
                                appearance = option
                                MonetSUSettings.setNightMode(this@MainActivity, option.nightMode)
                            }
                        }
                        Sheet.ACCENT_COLOR -> AccentColorOptions(::dismissSheet)
                        Sheet.LANGUAGE -> {
                            val current = AppLanguage.current(this@MainActivity)
                            ChoiceOptions(AppLanguage.entries, current, { it.displayName(stringResource(R.string.ms_follow_system)) }) { option ->
                                dismissSheet()
                                if (option != current) option.applyTo(this@MainActivity)
                            }
                        }
                        Sheet.INITIAL_GENDER, Sheet.SERVICE_SUBJECT_GENDER -> {
                            if (current == Sheet.INITIAL_GENDER) {
                                Label(stringResource(R.string.ms_gender_first_hint), 15, muted())
                            }
                            ChoiceOptions(ServiceSubjectGender.entries, serviceSubjectGender,
                                label = { stringResource(it.label) }
                            ) { option ->
                                saveServiceSubjectGender(option)
                                dismissSheet()
                            }
                        }
                        Sheet.DOCK_TABS -> {
                            for (item in DockTab.entries) {
                                val label = stringResource(item.label)
                                if (item == DockTab.SETTINGS) {
                                    Label(stringResource(R.string.ms_dock_tabs_settings_hint), 14, muted())
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Label(label, modifier = Modifier.weight(1f))
                                        Switch(item.name !in hiddenDockTabs, label) { visible ->
                                            hiddenDockTabs = if (visible) hiddenDockTabs - item.name else hiddenDockTabs + item.name
                                            MonetSUSettings.getPreferences().edit()
                                                .putStringSet(HIDDEN_DOCK_TABS_KEY, hiddenDockTabs).apply()
                                        }
                                    }
                                }
                            }
                        }
                        Sheet.CLEAR_CACHE -> {
                            Label(cacheSizeLabel(), 22, weight = FontWeight.SemiBold)
                            Label(stringResource(R.string.ms_cache_clear_hint), 14, muted())
                        }
                        Sheet.STOP_ACCESSIBILITY -> {
                            Label(stringResource(R.string.ms_accessibility_mode_stop), 15, muted())
                        }
                        Sheet.STOP -> {
                            Label(stringResource(R.string.ms_stop_hint),15,muted())
                        }
                        Sheet.COMPUTER -> {
                            Label(stringResource(R.string.ms_computer_details),15,muted())
                            Label(Starter.adbCommand,14,accent())
                        }
                        Sheet.ROOT -> {
                            Label(stringResource(R.string.ms_root_details),15,muted())
                        }
                        Sheet.STARTUP_OPTIONS -> {
                            WirelessStartup(serviceRunning = service != null)
                            Rule()
                            Block {
                                ComputerAndRoot()
                                Rule()
                                Line(stringResource(R.string.ms_accessibility_mode), click = ::openAccessibilityMode)
                                Rule()
                                Line(stringResource(R.string.ms_huawei_compat_title), stringResource(R.string.ms_huawei_compat_hint)) {
                                    openSheet(Sheet.HUAWEI_COMPAT)
                                }
                            }
                        }
                        Sheet.HUAWEI_COMPAT -> {
                            Label(stringResource(R.string.ms_huawei_compat_hint), 15)
                            Label(stringResource(R.string.ms_huawei_compat_detail), 14, muted())
                            Block {
                                if (service != null) {
                                    Label(stringResource(R.string.ms_no_wifi_running), 14, muted(),
                                        modifier = Modifier.padding(16.dp))
                                } else if (discoveringTcp) {
                                    Label(stringResource(R.string.ms_tcp_discovering), 14, muted(),
                                        modifier = Modifier.padding(16.dp))
                                } else {
                                    Line(stringResource(R.string.ms_tcp_discover_start),
                                        stringResource(R.string.ms_tcp_discover_hint), click = ::discoverTcpAndStart)
                                }
                                Rule()
                                Line(stringResource(R.string.ms_pair_title), stringResource(R.string.ms_pair_safe_hint)) {
                                    dismissSheet()
                                    startActivity(Intent(this@MainActivity, AdbPairingTutorialActivity::class.java))
                                }
                                Rule()
                                Line(stringResource(R.string.ms_computer_start), stringResource(R.string.ms_computer_subtitle)) {
                                    openSheet(Sheet.COMPUTER)
                                }
                            }
                        }
                        Sheet.WIRELESS_PORT -> {
                            var input by remember(page) { mutableStateOf(configuredWirelessPort?.toString().orEmpty()) }
                            var invalid by remember(page) { mutableStateOf(false) }
                            Label(stringResource(R.string.ms_wireless_port_hint), 15, muted())
                            val portLabel = stringResource(R.string.dialog_adb_port)
                            Label(portLabel, 15)
                            BasicTextField(
                                value = input,
                                onValueChange = { value ->
                                    input = value.mapNotNull(Char::digitToIntOrNull).joinToString("")
                                    invalid = false
                                },
                                modifier = Modifier.fillMaxWidth()
                                    .dialogInputSurface()
                                    .semantics { contentDescription = portLabel }
                                    .padding(14.dp),
                                singleLine = true,
                                textStyle = TextStyle(color = ink(), fontSize = 17.sp),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                cursorBrush = SolidColor(accent()),
                            )
                            if (invalid) Label(stringResource(R.string.dialog_adb_invalid_port), 14, ink())
                            Action(stringResource(R.string.ms_wireless_port_save), Modifier.fillMaxWidth(), primary = true) {
                                val port = input.toIntOrNull()?.takeIf { it in 1..65535 }
                                if (port == null) invalid = true
                                else {
                                    MonetSUSettings.setWirelessPort(port)
                                    configuredWirelessPort = port
                                    dismissSheet()
                                }
                            }
                            Action(stringResource(R.string.ms_wireless_port_auto), Modifier.fillMaxWidth()) {
                                MonetSUSettings.setWirelessPort(0)
                                configuredWirelessPort = null
                                dismissSheet()
                            }
                        }
                        Sheet.ABOUT -> {
                            Image(
                                painterResource(R.drawable.ic_launcher),
                                contentDescription = null,
                                modifier = Modifier.align(Alignment.CenterHorizontally).size(64.dp)
                            )
                            Label("MonetSU  ${BuildConfig.VERSION_NAME}", 17)
                            Label(stringResource(R.string.ms_about_details),15,muted())
                            Block {
                                val author = stringResource(R.string.app_author)
                                Line(author, stringResource(R.string.ms_about_author_detail)) {
                                    openWebLink(android.net.Uri.parse("https://www.coolapk.com/u/9021855"), author)
                                }
                                Rule()
                                val repository = stringResource(R.string.ms_github)
                                Line(repository, stringResource(R.string.ms_about_github_detail)) {
                                    openWebLink(android.net.Uri.parse("https://github.com/monetcarlos2026/MonetSU"), repository)
                                }
                            }
                        }
                        Sheet.LICENSES -> {
                            if (document == null) {
                                Label(stringResource(R.string.ms_license_intro), 15, muted())
                                listOf("NOTICE", "Apache-2.0", "API-MIT", "AndroidLiquidGlass").forEach { id ->
                                    Action(id, Modifier.fillMaxWidth()) { openSheet(Sheet.LICENSES, id) }
                                }
                            } else {
                                Label(remember(document) {
                                    assets.open("licenses/$document.txt").bufferedReader().use { it.readText() }
                                }, 13)
                            }
                        }
                    }
                }
            }
        }
    }
}
