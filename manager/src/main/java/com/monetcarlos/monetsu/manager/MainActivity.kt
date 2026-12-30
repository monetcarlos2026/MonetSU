package com.monetcarlos.monetsu.manager

import com.monetcarlos.monetsu.manager.lsposed.LsposedStartupActivity
import com.monetcarlos.monetsu.manager.lsposed.LsposedStartupGate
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
import androidx.core.content.edit
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.selection.toggleable
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioTextField
import io.github.neoruaa.glasmio.ui.glasmioGroupedListBackground
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioNavigationScrollState
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.*
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.MonetSUApiConstants
import com.monetcarlos.monetsu.manager.adb.*
import com.monetcarlos.monetsu.manager.tools.SHELL_UID
import com.monetcarlos.monetsu.manager.tools.ToolsPanels
import com.monetcarlos.monetsu.manager.tools.TermuxCommandPolicy
import com.monetcarlos.monetsu.manager.starter.WirelessRootPolicy
import com.monetcarlos.monetsu.manager.starter.RootAdbFallbackPolicy
import com.monetcarlos.monetsu.manager.starter.SmartReconnect
import com.monetcarlos.monetsu.manager.tools.BackgroundProtectionActivity
import com.monetcarlos.monetsu.manager.tools.SystemInformationActivity
import com.monetcarlos.monetsu.manager.tools.DeveloperApiGuideActivity
import com.monetcarlos.monetsu.manager.shell.LegacyRishKeepAliveService
import com.monetcarlos.monetsu.manager.tools.SystemToolsActivity
import com.monetcarlos.monetsu.manager.tools.WifiShareActivity
import com.monetcarlos.monetsu.manager.authorization.AuthorizationManager
import com.monetcarlos.monetsu.manager.authorization.AppAuthorizationDiagnostics
import com.monetcarlos.monetsu.manager.authorization.AppPermission
import com.monetcarlos.monetsu.manager.authorization.AppInventoryUnavailable
import com.monetcarlos.monetsu.manager.authorization.isManagerRejection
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
import com.monetcarlos.monetsu.manager.diagnostics.StartupCrashPolicy
import com.monetcarlos.monetsu.manager.diagnostics.StartupCrashRecovery
import com.monetcarlos.monetsu.manager.diagnostics.CrashLogActivity
import com.monetcarlos.monetsu.manager.diagnostics.Diagnostics
import com.monetcarlos.monetsu.manager.diagnostics.RuntimeLogsActivity
import com.monetcarlos.monetsu.manager.freeze.FreezeAppsActivity
import com.monetcarlos.monetsu.manager.tools.NfcToolsActivity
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
import kotlinx.coroutines.flow.collectLatest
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
private const val SETUP_COMPLETED_FOR_KEY = "setup_completed_for_update"
private const val FIRST_OPENED_AT_KEY = "first_opened_at"
private const val FIRST_USE_HELP_SEEN_KEY = "first_use_help_seen_v1"
private const val MILLIS_PER_DAY = 86_400_000L

private enum class Sheet(@StringRes val title: Int) {
    GESTURES(R.string.ms_gestures),
    APPEARANCE(R.string.ms_appearance),
    ACCENT_COLOR(R.string.ms_accent_color),
    TRACK_COLOR(R.string.ms_track_color),
    APP_ICON(R.string.ms_app_icon),
    APP_ICON_PIN(R.string.ms_app_icon_pin_title),
    UPDATES(R.string.ms_update_title),
    BOOT_MODE(R.string.ms_boot_modes),
    WIRELESS_ROOT_OPT_IN(R.string.ms_wireless_root_title),
    TCP_AUTO_OPT_IN(R.string.ms_tcp_auto_after_wireless_title),
    LANGUAGE(R.string.ms_language),
    INITIAL_SETUP(R.string.ms_setup_title),
    FIRST_USE_HELP(R.string.ms_first_use_help),
    SERVICE_SUBJECT_GENDER(R.string.ms_gender_personalization),
    DOCK_TABS(R.string.ms_dock_tabs),
    CLEAR_CACHE(R.string.ms_clear_cache),
    RESTORE_DEFAULTS(R.string.ms_restore_defaults),
    STOP(R.string.ms_stop_service),
    STOP_ACCESSIBILITY(R.string.ms_stop_service),
    COMPUTER(R.string.ms_computer_start),
    ROOT(R.string.ms_root_start),
    WIRELESS_PORT(R.string.ms_wireless_port),
    STARTUP_OPTIONS(R.string.ms_start_methods),
    DEBUG_STATUS(R.string.ms_debug_status),
    HUAWEI_COMPAT(R.string.ms_huawei_compat_title),
    LEGACY_TCP(R.string.ms_tcp_legacy_title),
    CAESAR_MODE(R.string.ms_caesar_title),
    CAESAR_USB(R.string.ms_caesar_usb_title),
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

private val Sheet.isColorPicker get() = this == Sheet.ACCENT_COLOR || this == Sheet.TRACK_COLOR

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

// The header and list use the same transition. Each page travels exactly
// one viewport width, so even a paused back gesture never blends text.
@Composable
private fun Transition<Int>.TabPages(sliding: Boolean, content: @Composable (Int) -> Unit) {
    AnimatedContent(
        transitionSpec = {
            if (sliding) {
                val direction = if (targetState == DockTab.HOME.page) 1 else -1
                val spec = tween<IntOffset>(250, easing = LinearEasing)
                (slideInHorizontally(spec) { -direction * it } togetherWith
                    slideOutHorizontally(spec) { direction * it }).using(null)
            } else {
                (fadeIn(tween()) togetherWith fadeOut(tween())).using(null)
            }
        },
    ) { page ->
        Box(Modifier.fillMaxWidth().graphicsLayer { clip = sliding }) { content(page) }
    }
}

class MainActivity : LocalizedActivity() {
    private var tab by mutableIntStateOf(0)
    private var homePreview by mutableStateOf<Float?>(null)
    private val tabBack = object : OnBackPressedCallback(true) {
        override fun handleOnBackStarted(backEvent: BackEventCompat) {
            if (tab != DockTab.HOME.page && selection == null) {
                homePreview = 0f
            }
        }

        override fun handleOnBackProgressed(backEvent: BackEventCompat) {
            if (homePreview != null) homePreview = backEvent.progress.coerceIn(0f, 1f)
        }

        override fun handleOnBackCancelled() { homePreview = null }

        override fun handleOnBackPressed() {
            homePreview = null
            when {
                tab == DockTab.APPS.page && selection != null -> selection = null
                tab != DockTab.HOME.page -> tab = DockTab.HOME.page
                else -> finish()
            }
        }
    }
    private var hiddenDockTabs by mutableStateOf(emptySet<String>())
    private var firstInstalledAt = 0L
    private var installedUpdate = 0L
    private var cacheUsage by mutableStateOf<AppCache.Scan?>(null)
    private var cacheClearing by mutableStateOf(false)
    private var resettingSettings by mutableStateOf(false)
    private val toolsDelegate = lazy { ToolsPanels(this, lifecycleScope) }
    private val tools by toolsDelegate
    private var localNetworkGranted by mutableStateOf<Boolean?>(null)
    private var pendingWirelessStart: Boolean? = null
    private var localNetworkPromptInFlight = false
    private var statusRefresh: Job? = null
    private val requestLocalNetwork = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        localNetworkPromptInFlight = false
        statusRefresh?.cancel()
        localNetworkGranted = optionalStatus("local-network") { LocalNetworkAccess.granted(this) }
        val restart = pendingWirelessStart
        pendingWirelessStart = null
        if (restart != null && localNetworkGranted == true && !isFinishing && !isDestroyed) {
            startWirelessActivity(restart)
        }
    }
    private val requestStopNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                ServiceStatusNotification.syncFromForeground(this)
                LegacyRishKeepAliveService.syncFromForeground(this)
            }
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
    private var updateDetectionDisabled by mutableStateOf(false)
    private var updateGeneration = 0L
    private var checkingUpdate by mutableStateOf(false)
    private var availableUpdate by mutableStateOf<UpdateFeed.Release?>(null)
    private var updateJob: Job? = null
    private var shortcutPhoto by mutableStateOf<Bitmap?>(null)
    private var shortcutPinRequested by mutableStateOf(false)
    private var launcherIconJob: Job? = null
    private val iconPreferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        lifecycleScope.launch {
            if (key == LauncherIcons.STYLE_KEY) {
                iconStyle = LauncherIcons.current()
                withContext(Dispatchers.IO) { LauncherDestination.publish(this@MainActivity) }
            }
            if (key == LauncherIcons.PENDING_PIN && detailPage?.sheet == Sheet.APP_ICON_PIN &&
                !LauncherIcons.hasPendingPin()) {
                val page = detailPage
                val pinned = withContext(Dispatchers.IO) {
                    optionalStatus("launcher-icon-pin") { LauncherIcons.hasPinnedIcon(this@MainActivity) } == true
                }
                if (pinned && detailPage === page && !LauncherIcons.hasPendingPin()) dismissSheet()
            }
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
    private var bootMode by mutableStateOf(BootMode.DEFAULT)
    private var wirelessRootEnabled by mutableStateOf(false)
    private var autoTcpEnabled by mutableStateOf(false)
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
    private var settingsQuery by mutableStateOf("")
    private var appScope by mutableStateOf(AppScope.SUPPORTED)
    private var appFilter by mutableStateOf(AppFilter.ALL)
    private var selection by mutableStateOf<Set<Int>?>(null)
    private var updatingPermissions by mutableStateOf(false)
    private var pendingGrant by mutableStateOf<Pair<Int, Boolean>?>(null)
    private var refreshJob:Job? = null
    private var initialResume = true
    private var diagnosticRedirect = false
    private var recoveredStartupCrash = false
    private var suppressInitialBootRecovery = false
    private var foregroundReconnectJob: Job? = null
    private val markStartupHealthy = Runnable {
        StartupCrashRecovery.healthyOrStopped(this)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && foregroundReconnectJob?.isActive != true) foregroundReconnectJob = lifecycleScope.launch {
            optionalStatus("wireless-restore") { DebuggingPreferences.sync(this@MainActivity) }
            if (suppressInitialBootRecovery) {
                // Restoring preferences must not itself trigger a new service start.
                suppressInitialBootRecovery = false
                return@launch
            }
            try {
                // Let a permitted local-only foreground attempt take priority
                // over a Wi-Fi boot job. When SmartReconnect is disabled, Root
                // was last used, the user stopped the service, or other gates
                // reject it, the original boot recovery remains unchanged.
                val stillForeground = { lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
                if (!SmartReconnect.reconnectOnForeground(this@MainActivity, localOnly = true,
                        stillForeground = stillForeground) &&
                    !BootStartupJob.recoverWirelessOnForeground(this@MainActivity)) {
                    SmartReconnect.reconnectOnForeground(this@MainActivity,
                        stillForeground = stillForeground)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("MonetSUStartup", "foreground-boot: ${error.javaClass.simpleName}")
            }
        }
    }
    private var lsposedStartupReady by mutableStateOf(false)
    private var lsposedStatusJob: Job? = null
    private var firstUseHelpSeen by mutableStateOf(false)
    private var debugSettingsAllowed by mutableStateOf(false)
    private var batteryExempt by mutableStateOf<Boolean?>(null)
    private var tcpReadyPort by mutableStateOf<Int?>(null)
    private var caesarModeEnabled by mutableStateOf(false)
    private var discoveringTcp by mutableStateOf(false)
    private val connected = MonetSU.OnBinderReceivedListener {
        RuntimeLog.add("Service connected")
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            LegacyRishKeepAliveService.syncFromForeground(this)
        }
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
            } catch (error: Exception) {
                clients = emptyList()
                clientLoadError = if (error is AppInventoryUnavailable || error.isManagerRejection()) {
                    R.string.ms_app_inventory_restart
                } else R.string.ms_load_failed
            } finally {
                if (isActive) loadingClients = false
            }
        }
    }

    override fun onCreate(state:Bundle?) {
        val diagnosticShortcut = LauncherDestination.resolve(intent) == LauncherDestination.CRASH_LOG
        if (!diagnosticShortcut) recoveredStartupCrash = StartupCrashRecovery.begin(this)
        super.onCreate(state)
        if (diagnosticShortcut) {
            diagnosticRedirect = true
            startActivity(Intent(this, com.monetcarlos.monetsu.manager.diagnostics.StartupDiagnosticsActivity::class.java))
            finish()
            return
        }
        enableEdgeToEdge()
        // ScrollViewport already consumes the animated IME insets.
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        tab = state?.getInt("tab") ?: 0
        suppressInitialBootRecovery = state?.getBoolean("suppress_initial_boot_recovery") == true
        val preferences = MonetSUSettings.getPreferences()
        firstUseHelpSeen = preferences.getBoolean(FIRST_USE_HELP_SEEN_KEY, false)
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
        wirelessRootEnabled = preferences.getBoolean(WirelessRootPolicy.ENABLED, WirelessRootPolicy.DEFAULT)
        autoTcpEnabled = TcpDebugging.autoEnableAfterWirelessStart()
        caesarModeEnabled = CaesarMode.enabled()
        appearance = Appearance.entries.first { it.nightMode == MonetSUSettings.getNightMode() }
        val savedGender = preferences.getString(SERVICE_SUBJECT_GENDER_KEY, null)
        serviceSubjectGender = ServiceSubjectGender.fromStored(savedGender)
        if (savedGender != null && savedGender != serviceSubjectGender.name) {
            preferences.edit().putString(SERVICE_SUBJECT_GENDER_KEY, serviceSubjectGender.name).apply()
        }
        iconStyle = LauncherIcons.current()
        configuredWirelessPort = MonetSUSettings.getWirelessPort()
        updateChannel = UpdateFeed.channel()
        autoUpdates = MonetSUSettings.getPreferences().getBoolean(UpdateFeed.AUTO, true)
        updateDetectionDisabled = UpdateFeed.isDisabled()
        MonetSUSettings.getPreferences().registerOnSharedPreferenceChangeListener(iconPreferenceListener)
        onBackPressedDispatcher.addCallback(this, tabBack)
        setContentView(ComposeView(this).apply { setContent {
            CompositionLocalProvider(LocalGlassHdr provides hdr, LocalSliderHdr provides hdr) { MonetScreen { Screen() } }
            GlassRenderProbe()
        } })
        MonetSU.addBinderReceivedListenerSticky(connected)
        MonetSU.addBinderDeadListener(disconnected)
        openLauncherDestination(intent)
        // A replacement APK can have the same version code. Keep setup separate from
        // the gender preference so upgrades preserve the selection, including "Not set".
        installedUpdate = installedPackage?.lastUpdateTime?.takeIf { it > 0L } ?: BuildConfig.VERSION_CODE.toLong()
        if (detailPage == null && preferences.getLong(SETUP_COMPLETED_FOR_KEY, 0L) != installedUpdate) {
            openSheet(Sheet.INITIAL_SETUP)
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
            LauncherDestination.CRASH_LOG -> startActivity(Intent(this, com.monetcarlos.monetsu.manager.diagnostics.StartupDiagnosticsActivity::class.java))
        }
    }
    override fun onSaveInstanceState(state:Bundle) {
        state.putInt("tab", tab)
        state.putBoolean("suppress_initial_boot_recovery", suppressInitialBootRecovery)
        super.onSaveInstanceState(state)
    }
    override fun onResume() {
        super.onResume()
        if (diagnosticRedirect) return
        optionalStatus("compat-plugin-status") { refreshShizukuCompat() }
        optionalStatus("launcher-shortcuts") { LauncherDestination.publish(this) }
        hasSuperMonet = optionalStatus("portfolio") { packageManager.getLaunchIntentForPackage(superMonet) != null } == true
        hdr.applyPreferences()
        optionalStatus("recents") { applyRecentsPreference() }
        // No permission dialogs, network discovery, foreground service, or TCP/boot
        // queries on the first home frame. Only explicit operations or opted-in
        // settings refresh them. Existing service authorization is unchanged.
        if (tab == DockTab.SETTINGS.page) refreshOptionalStatus()
        ServiceStatusNotification.syncFromForeground(this)
        LegacyRishKeepAliveService.syncFromForeground(this)
        if (initialResume || MonetSUSettings.getPreferences().getBoolean(DebuggingPreferences.REFRESH_ON_RESUME, true)) {
            reload()
        }
        initialResume = false
        lsposedStatusJob?.cancel()
        lsposedStartupReady = false
        // Avoid an optional package lookup on the first frame unless the user
        // explicitly enabled the independent module's startup entry.
        if (LsposedStartupGate.optedIn()) lsposedStatusJob = lifecycleScope.launch {
            lsposedStartupReady = withContext(Dispatchers.IO) {
                LsposedStartupGate.allowed(this@MainActivity, requestedExplicitly = true)
            }
        }
        checkForUpdate(manual = false)
        window.decorView.removeCallbacks(markStartupHealthy)
        window.decorView.postDelayed(markStartupHealthy, StartupCrashPolicy.SETTLE_MS)
        if (recoveredStartupCrash) {
            recoveredStartupCrash = false
            toast(getString(R.string.ms_glass_startup_recovered))
        }
    }
    private inline fun <T> optionalStatus(stage: String, read: () -> T): T? =
        try {
            read()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("MonetSUStartup", "$stage: ${e.javaClass.simpleName}")
            null
        } catch (e: LinkageError) {
            android.util.Log.w("MonetSUStartup", "$stage: ${e.javaClass.simpleName}")
            null
        }

    private fun refreshOptionalStatus() {
        statusRefresh?.cancel()
        statusRefresh = lifecycleScope.launch {
            val states = withContext(Dispatchers.IO) {
                Triple(
                    optionalStatus("local-network") { LocalNetworkAccess.granted(this@MainActivity) },
                    optionalStatus("battery-optimization") {
                        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
                    },
                    optionalStatus("tcp-status") { TcpDebugging.selectedPort() },
                )
            }
            localNetworkGranted = states.first
            batteryExempt = states.second
            tcpReadyPort = states.third
            debugSettingsAllowed = optionalStatus("debug-settings") { DebuggingPreferences.hasPermission(this@MainActivity) } == true
        }
    }

    private fun promptLocalNetwork(): Boolean {
        if (localNetworkPromptInFlight) return true
        if (optionalStatus("local-network-required") { LocalNetworkAccess.required(this) } != true ||
            optionalStatus("local-network") { LocalNetworkAccess.granted(this) } == true) return false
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
        val granted = optionalStatus("local-network") { LocalNetworkAccess.granted(this) }
        if (granted == null || granted ||
            (MonetSUSettings.getPreferences().getBoolean(LocalNetworkAccess.REQUESTED, false) &&
                optionalStatus("local-network-rationale") { shouldShowRequestPermissionRationale(LocalNetworkAccess.PERMISSION) } != true)) {
            openAppSettings()
        } else if (!promptLocalNetwork()) openAppSettings()
    }

    override fun onPause() {
        SmartReconnect.cancelWifiWait()
        super.onPause()
    }

    override fun onStop() {
        window.decorView.removeCallbacks(markStartupHealthy)
        StartupCrashRecovery.healthyOrStopped(this)
        if (diagnosticRedirect) { super.onStop(); return }
        if (toolsDelegate.isInitialized()) tools.onBackground()
        hdr.stop()
        super.onStop()
    }
    override fun onDestroy() {
        if (diagnosticRedirect) { super.onDestroy(); return }
        detailPage?.back?.dispose()
        MonetSUSettings.getPreferences().unregisterOnSharedPreferenceChangeListener(iconPreferenceListener)
        MonetSU.removeBinderReceivedListener(connected)
        MonetSU.removeBinderDeadListener(disconnected)
        super.onDestroy()
    }

    @Composable private fun Screen() {
        val titles = listOf(R.string.app_name, R.string.ms_authorization, R.string.ms_settings,
            R.string.ms_tools_addons, R.string.ms_tools_terminal)
        val guides = listOf(R.string.ms_guide_home, R.string.ms_guide_apps, R.string.ms_guide_settings,
            R.string.ms_tools_modules_hint, R.string.ms_guide_terminal)
        val lists = titles.map { rememberLazyListState() }
        val shellAvailable = service?.uid == SHELL_UID
        LaunchedEffect(tab) {
            if (tab == DockTab.SETTINGS.page && !cacheClearing) {
                refreshOptionalStatus()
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
        val settings = LocalInterfaceSettings.current
        // At the root only Android can reveal the launcher behind this activity.
        SideEffect { tabBack.isEnabled = tab != DockTab.HOME.page }
        val tabs = remember { SeekableTransitionState(tab) }
        val transition = rememberTransition(tabs, label = "tabs")
        var sliding by remember { mutableStateOf(false) }
        LaunchedEffect(tabs) {
            snapshotFlow { tab to homePreview }.collectLatest { (page, progress) ->
                if (progress != null) {
                    // Finish any tap animation before starting a system preview.
                    if (!sliding && (tabs.currentState != page || tabs.targetState != page)) tabs.snapTo(page)
                    sliding = true
                    tabs.seekTo(progress, DockTab.HOME.page)
                } else {
                    // Keep the same slide through both commit and cancellation.
                    tabs.animateTo(page)
                    sliding = false
                }
            }
        }
        val alwaysExpand = settings.alwaysExpand
        val dockScroll = rememberGlasmioNavigationScrollState(listState = lists[tab], enabled = !alwaysExpand)
        LaunchedEffect(alwaysExpand, tab) { dockScroll.expand() }
        ModalHost(titles[tab], guides[tab], shellAvailable) {
            ScrollViewport(
                header = {
                    // Both pages are measured until the last frame. Reserve the same
                    // toolbar height for every localized title, including Latin-only tabs.
                    val names = titles.map { stringResource(it) }
                    val measurer = rememberTextMeasurer()
                    val titleHeight = remember(names, measurer) {
                        val style = TextStyle(fontSize = 34.sp, lineHeight = (34 * 1.36f).sp, fontWeight = FontWeight.Bold)
                        names.maxOf { measurer.measure(it, style, maxLines = 1).size.height }
                    }
                    val toolbarHeight = with(LocalDensity.current) { maxOf(48.dp, titleHeight.toDp()) }
                    transition.TabPages(sliding) { page ->
                        SearchHeader(
                            query = when (page) {
                                1 -> query
                                2 -> settingsQuery
                                else -> ""
                            },
                            onQueryChange = {
                                if (page == 2) settingsQuery = it else query = it
                                lists[page].requestScrollToItem(0)
                            },
                            modifier = Modifier.padding(start = 21.dp, end = 17.dp, bottom = 3.dp)
                                .heightIn(min = toolbarHeight),
                            placeholder = if (page == 2) R.string.ms_settings_search else R.string.ms_search_apps,
                            searchable = page == 2 || (page == 1 && service != null),
                            actions = if (page != 1) null else ({
                                if (service != null) {
                                    val selecting = selection != null
                                    PageHeaderIconButton(
                                        label = stringResource(if (selecting) R.string.ms_close else R.string.ms_batch_select),
                                        icon = if (selecting) "close" else "filter",
                                    ) {
                                        if (selection != null) selection = null
                                        else if (!updatingPermissions) selection = emptySet()
                                    }
                                }
                                RefreshIconButton(::reload)
                            }),
                        ) {
                            Label(names[page],
                                34, weight = FontWeight.Bold, modifier = Modifier.weight(1f), lines = 1)
                        }
                    }
                },
                dock = { backdrop, bottom ->
                    PageDock(tab, hiddenDockTabs, backdrop, dockScroll, bottom) {
                        tab = it
                        if (it != DockTab.APPS.page) selection = null
                    }
                }
            ) { top, bottom ->
                transition.TabPages(sliding) { page ->
                    // Keep draft text and in-flight actions alive when the TCP card scrolls off screen.
                    val tcpPanel = remember { lazy { TcpPanelState() } }
                    LazyColumn(
                        Modifier.fillMaxSize().nestedScroll(dockScroll.nestedScrollConnection), state = lists[page],
                        contentPadding = PaddingValues(start = 17.dp, top = top, end = 17.dp, bottom = bottom),
                        verticalArrangement = appListArrangement(
                            page == DockTab.APPS.page && loadingClients && (service == null || clients.isEmpty()),
                            if (page == DockTab.SETTINGS.page) 16.dp else 15.dp,
                        )
                    ) {
                        when (page) {
                            0 -> item { Home() }
                            1 -> apps()
                            2 -> preferences(tcpPanel)
                            3 -> with(tools) {
                                Modules(shellAvailable = shellAvailable, serviceRunning = service != null) {
                                    identity.run {
                                        modulePicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                                    }
                                }
                            }
                            4 -> item { tools.Terminal(service?.uid) }
                        }
                    }
                }
            }
        }
    }

    // Reading the presentation state here lets Compose skip the list, dock and
    // search header when a modal opens, closes or replaces another one.
    @Composable private fun ModalHost(
        title: Int, guide: Int, shellAvailable: Boolean,
        content: @Composable BoxScope.() -> Unit,
    ) {
        val detail = detailPage
        val moduleVisible = tab == 3 && tools.hasModuleSelection && detail == null
        val modal = detail != null || moduleVisible
        ShakeGuide(lifecycle, title, guide, available = !modal)
        val dialogBackdrop = rememberLayerBackdrop()
        // Decode and enqueue the texture upload while Settings is visible.
        val aboutIcon = produceState<ImageBitmap?>(null, tab == DockTab.SETTINGS.page, GlasmioTheme.colors.isDark) {
            if (tab == DockTab.SETTINGS.page) value = withContext(Dispatchers.IO) {
                android.graphics.BitmapFactory.decodeResource(resources, R.drawable.ic_launcher)
                    ?.also { it.prepareToDraw() }?.asImageBitmap()
            }
        }
        Box(Modifier.fillMaxSize()) {
            // A released control should remain behind the new sheet and its dim layer.
            // Keep the same layer owner and coordinates across the first frame of a dialog.
            // Capture the live, flattened page only while a modal needs it.
            LiftedControlHost(Modifier.fillMaxSize()
                .conditionalLayerBackdrop(dialogBackdrop, captureEnabled = modal, reuseContent = true)
                .trackBackdropPosition(dialogBackdrop)
                .graphicsLayer {
                    compositingStrategy = if (modal) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                }
                .behindModal(modal)) {
                PageSwipeBack(
                    enabled = !modal && tab != DockTab.HOME.page && homePreview == null,
                    onBack = { if (!modal && tab != DockTab.HOME.page) onBackPressedDispatcher.onBackPressed() },
                    // Recreate remembered renderers when their compositing path changes.
                    content = { key(GlassCompatibility.enabled) { content() } },
                )
            }
            if (detail != null) Detail(detail, dialogBackdrop, aboutIcon.value)
            if (moduleVisible) tools.ModuleDetails(shellAvailable, dialogBackdrop)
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
                    Modifier.fillMaxWidth().padding(horizontal = ListRowInset, vertical = 16.dp),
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
                        if (enable && caesarModeEnabled) {
                            if (StartMode.last() == StartMode.WIRELESS &&
                                optionalStatus("caesar-route") { CaesarMode.localRoute(this@MainActivity) } != null) {
                                launchOfflineStarter()
                            } else openSheet(Sheet.CAESAR_MODE)
                        } else if (enable && optionalStatus("tcp-status") { TcpDebugging.selectedPort() } != null && StartMode.last() == StartMode.WIRELESS) {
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
                Rule()
                Line(stringResource(R.string.ms_debug_status), stringResource(R.string.ms_debug_status_hint)) {
                    openSheet(Sheet.DEBUG_STATUS)
                }
                if (caesarModeEnabled) {
                    Rule()
                    Line(stringResource(R.string.ms_caesar_title), stringResource(R.string.ms_caesar_hint)) {
                        openSheet(Sheet.CAESAR_MODE)
                    }
                }
            }
            // A dismissible card, not a second onboarding dialog. The existing
            // personalization flow keeps sole priority on first launch/update.
            if (!firstUseHelpSeen && detailPage?.sheet != Sheet.INITIAL_SETUP) {
                Block {
                    Line(stringResource(R.string.ms_first_use_help), stringResource(R.string.ms_first_use_help_hint),
                        click = ::openFirstUseHelp)
                    Rule()
                    Column(Modifier.padding(horizontal = ListRowInset, vertical = 10.dp)) {
                        Action(stringResource(R.string.ms_first_use_help_hide), Modifier.fillMaxWidth(), click = ::hideFirstUseHelp)
                    }
                }
            }
            if (activeService == null) {
                Block {
                    Column(Modifier.padding(horizontal = ListRowInset, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                Rule()
                Line(stringResource(R.string.ms_nfc_title), stringResource(R.string.ms_nfc_home_hint)) {
                    startActivity(Intent(this@MainActivity, NfcToolsActivity::class.java))
                }
                Rule()
                Line(stringResource(R.string.ms_system_information_title), stringResource(R.string.ms_system_information_hint)) {
                    startActivity(Intent(this@MainActivity, SystemInformationActivity::class.java))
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
        Description(stringResource(R.string.ms_adb_activation_hint))
        InputFrame { GlasmioTextField(packageName, { packageName = it }, placeholder = placeholder) }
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
            Description(stringResource(R.string.ms_adb_auto_activation_hint))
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
                                Description(if (status == IndependentAdbAutoStart.Status.WAITING) description
                                    else stringResource(R.string.ms_adb_auto_activation_last_result, description))
                            } else Description(stringResource(R.string.ms_accessibility_disabled))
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
        val tcpPort = tcpReadyPort
        val offlineReady = !serviceRunning && offline != null && OfflineAccess.canStart()
        Label(stringResource(R.string.ms_wireless_debugging), 19, weight = FontWeight.SemiBold)
        if (tcpPort != null) Description(stringResource(R.string.ms_tcp_connecting, tcpPort))
        else if (!serviceRunning) Description(stringResource(if (offlineReady) R.string.ms_offline_hint else R.string.ms_wireless_hint))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Action(stringResource(R.string.ms_pair), Modifier.weight(1f)) {
                dismissSheet()
                startActivity(Intent(this@MainActivity, AdbPairingTutorialActivity::class.java))
            }
            val action = if (serviceRunning) R.string.ms_restart else R.string.ms_start
            Action(stringResource(action), Modifier.weight(1f), true) {
                if (!serviceRunning && optionalStatus("tcp-status") { TcpDebugging.selectedPort() } == null && OfflineAccess.canStart()) launchOfflineStarter()
                else launchWirelessStarter(replaceRunning = serviceRunning)
            }
        }
        Action(stringResource(R.string.ms_pair_manual_title), Modifier.fillMaxWidth()) {
            dismissSheet()
            startActivity(Intent(this@MainActivity, AdbPairingTutorialActivity::class.java)
                .putExtra(AdbPairingTutorialActivity.EXTRA_MANUAL, true))
        }
        if (!serviceRunning && !offlineReady && tcpPort == null) {
            if (discoveringTcp) Description(stringResource(R.string.ms_tcp_discovering))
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
        // The startup choice appears only in the verified, actually loaded,
        // explicitly enabled host process. A missing module never blocks Root.
        if (lsposedStartupReady) {
            Rule()
            Line(stringResource(R.string.ms_lsposed_start_title), stringResource(R.string.ms_lsposed_start_hint), click = ::openLsposedStartup)
        }
    }

    private fun openLsposedStartup() {
        dismissSheet()
        startActivity(Intent(this, LsposedStartupActivity::class.java))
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
            Modifier.fillMaxWidth().padding(start = ListRowInset, end = ListRowInset, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Description(stringResource(R.string.ms_app_version, BuildConfig.VERSION_NAME))
            Description(stringResource(R.string.ms_android_version, Build.VERSION.RELEASE, Build.VERSION.SDK_INT))
            val manufacturer = Build.MANUFACTURER
            if (!manufacturer.isNullOrBlank() && !manufacturer.equals(Build.UNKNOWN, ignoreCase = true)) {
                Description(stringResource(R.string.ms_device_manufacturer, manufacturer))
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
                Description(pluralStringResource(R.plurals.ms_days_in_use, days, days))
            }
            Description(mode)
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
                Description(stringResource(R.string.ms_compat_api, apiLabel))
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
                    AppListProgress()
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
        item { AppScopeSelector() }
        val scoped = clients.filter(appScope::includes)
        val list = scoped.filter {
            appFilter.includes(it) && (it.name.contains(query, true) || it.pkg.contains(query, true))
        }
        val selected = selection
        val serviceMode = service?.launchMode
        item {
            GlassFilterRow(Modifier.fillMaxWidth().padding(start = 6.dp)) {
                if (loadingClients && clients.isEmpty()) {
                    Spacer(Modifier.weight(1f))
                } else if (loadingClients) {
                    AppListProgress(Modifier.weight(1f))
                } else {
                    val summary = clientLoadError?.let { stringResource(it) }
                        ?: stringResource(R.string.ms_authorization_summary, scoped.count { it.hasActiveAccess }, scoped.size)
                    MonetButton(onClick = ::reload, modifier = Modifier.weight(1f, fill = false),
                        size = GlasmioButtonSize.Medium) {
                        Label(summary, 14, ink(), FontWeight.Medium, lines = 2)
                    }
                }
                AppStatusFilterButton()
            }
            if (!selected.isNullOrEmpty()) {
                Box(Modifier.fillMaxWidth().padding(top = ControlGap), contentAlignment = Alignment.CenterEnd) {
                    Action(stringResource(R.string.ms_batch_revoke_count, selected.size), danger = true) {
                        if (!updatingPermissions) openSheet(Sheet.BATCH_REVOKE)
                    }
                }
            }
        }
        if (loadingClients && clients.isEmpty()) item { AppListProgress() }
        if (list.isEmpty() && clientLoadError == null && !loadingClients) item {
            val emptyMessage = if (query.isBlank() && appFilter == AppFilter.ALL && appScope == AppScope.SUPPORTED) {
                R.string.ms_clients_empty
            } else R.string.ms_search_empty
            Description(stringResource(emptyMessage), modifier = Modifier.padding(8.dp))
        }
        items(list,key={"${it.uid}/${it.pkg}"}) { c ->
            val isSelected = c.granted && selected?.contains(c.uid) == true
            val placement = if (appFilter == AppFilter.ALL) Modifier else Modifier.animateItem()
            val row = placement.fillMaxWidth().glasmioGroupedListBackground()
                .background(if (isSelected) accent().copy(alpha = .12f) else Color.Transparent)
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
                            Description(stringResource(R.string.ms_app_authorization_unsupported))
                        } else if (serviceMode != null) {
                            AnimatedVisibility(
                                visible = c.granted,
                                enter = expandVertically(tween(210), expandFrom = Alignment.Top) + fadeIn(tween(150)),
                                exit = shrinkVertically(tween(190), shrinkTowards = Alignment.Top) + fadeOut(tween(120)),
                            ) {
                                Column {
                                    Label(stringResource(R.string.ms_app_authorization_source, serviceMode), 12, accent())
                                    if (c.permission == AppPermission.SESSION) {
                                        Label(stringResource(R.string.ms_temporary_grant), 12, accent())
                                    }
                                }
                            }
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
                        MonetButton(
                            onClick = { setAppAccess(c, true) },
                            enabled = !updatingPermissions,
                            modifier = Modifier.widthIn(max = 136.dp),
                        ) {
                            Label(stringResource(R.string.ms_app_access_try), 13, color, FontWeight.Medium)
                        }
                    }
                } else if (selected != null) {
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                        if (isSelected) Glyph("check", accent(), 20)
                        else Box(Modifier.size(20.dp).border(1.5.dp, muted().copy(alpha = if (c.granted) 1f else .3f), CircleShape))
                    }
                } else Switch(
                    c.granted, c.name, optimistic = false,
                    pendingChecked = pendingGrant?.takeIf { it.first == c.uid }?.second,
                ) { enabled ->
                    if (!updatingPermissions) setAppAccess(c, enabled)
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
        // Only start the visual transition once identity protection has accepted
        // the request. Labels, filters and counts wait for the service readback.
        pendingGrant = client.uid to enabled
        lifecycleScope.launch {
            var needsReload = true
            try {
                val permission = withContext(Dispatchers.IO) {
                    if (AuthorizationManager.setGranted(binder, client.uid, client.pkg, enabled)) {
                        AuthorizationManager.status(client.uid)
                    } else null
                }
                check(MonetSU.getBinder() == binder && binder.isBinderAlive)
                if (permission != null) {
                    if (client.supportsAuthorization && refreshJob?.isActive != true) {
                        // Permission is per UID, including packages sharing that UID.
                        clients = clients.map {
                            if (it.uid == client.uid && it.supportsAuthorization) it.copy(permission = permission) else it
                        }
                        if (!permission.granted) selection = selection?.minus(client.uid)
                        needsReload = false
                    }
                    if (permission.granted != enabled) toast(getString(R.string.ms_permission_update_failed))
                } else {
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
                pendingGrant = null
                updatingPermissions = false
                if (needsReload && isActive) reload()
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
            Description(stringResource(R.string.ms_zarchiver_permissions_hint))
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
            Description(stringResource(error ?: R.string.ms_loading_apps))
        }
        if (details?.permission?.granted == true) {
            if (details.connectedAt == 0L) Description(stringResource(R.string.ms_authorization_reconnect_hint))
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
        var pending by remember(service) { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(service) {
            state = withContext(Dispatchers.IO) { runCatching { AuthorizationManager.allowlistOnly() }.getOrNull() }
        }
        state?.let { enabled ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Label(stringResource(R.string.ms_auth_allowlist), 17, weight = FontWeight.Medium)
                    Description(stringResource(R.string.ms_auth_allowlist_hint))
                }
                Switch(enabled, stringResource(R.string.ms_auth_allowlist),
                    optimistic = false, pendingChecked = pending) { checked ->
                    if (pending != null) return@Switch
                    pending = checked
                    lifecycleScope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { AuthorizationManager.allowlistOnly(checked) }.getOrNull()
                            }
                            if (result != null) state = result else toast(getString(R.string.ms_permission_update_failed))
                        } finally {
                            pending = null
                        }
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
            Description(stringResource(if (plugin == CompatibilityPlugin.DHIZUKU) R.string.ms_dhizuku_conflict
                else R.string.ms_shizuku_compat_conflict_hint))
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
            Description(stringResource(R.string.ms_shizuku_compat_unavailable))
        }
        if (state == CompatibilityPlugin.State.INSTALLED) {
            Action(stringResource(R.string.ms_shizuku_compat_uninstall), Modifier.fillMaxWidth(), primary = true, danger = true) {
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

    private fun applyUpdateDetectionPreference(disabled: Boolean) {
        MonetSUSettings.getPreferences().edit().putBoolean(UpdateFeed.DISABLED, disabled).apply()
        updateDetectionDisabled = disabled
        if (disabled) {
            updateGeneration++
            updateJob?.cancel()
            updateJob = null
            checkingUpdate = false
            availableUpdate = null
        }
    }

    private fun checkForUpdate(manual: Boolean) {
        if (!UpdateCheckPolicy.allowed(updateDetectionDisabled || UpdateFeed.isDisabled(), autoUpdates, checkingUpdate, manual)) return
        val prefs = MonetSUSettings.getPreferences()
        val channel = updateChannel
        val checkedKey = "update_last_checked_${channel.name}"
        val failedKey = "update_last_failure_${channel.name}"
        val now = System.currentTimeMillis()
        if (!manual && (now - prefs.getLong(checkedKey, 0L) in 0 until UpdateFeed.DAY_MS ||
                now - prefs.getLong(failedKey, 0L) in 0 until 30 * 60_000L)
        ) return
        checkingUpdate = true
        val generation = ++updateGeneration
        updateJob = lifecycleScope.launch {
            try {
                val release = withContext(Dispatchers.IO) { UpdateFeed.check(channel, BuildConfig.VERSION_NAME) }
                if (generation != updateGeneration || channel != updateChannel ||
                    updateDetectionDisabled || UpdateFeed.isDisabled() || (!manual && !autoUpdates)) return@launch
                prefs.edit().putLong(checkedKey, System.currentTimeMillis()).remove(failedKey).apply()
                availableUpdate = release?.takeIf { it.newer }
                if (availableUpdate != null) {
                    if (detailPage == null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) openSheet(Sheet.UPDATES)
                } else if (manual) toast(getString(R.string.ms_update_latest))
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                if (generation != updateGeneration || channel != updateChannel ||
                    updateDetectionDisabled || UpdateFeed.isDisabled()) return@launch
                prefs.edit().putLong(failedKey, System.currentTimeMillis()).apply()
                availableUpdate = null
                if (manual) {
                    val message = if (error is UpdateFeed.MissingApk) {
                        getString(R.string.ms_update_apk_pending, error.version)
                    } else getString(R.string.ms_update_error)
                    toast(message)
                }
            } finally {
                if (generation == updateGeneration && channel == updateChannel) checkingUpdate = false
            }
        }
    }

    private fun LazyListScope.preferences(tcpPanel: Lazy<TcpPanelState>) {
        val query = settingsQuery.trim()
        val terms = if (query.isEmpty()) emptyList() else query.split(Regex("\\s+"))
        var hasResults = false

        // A group is one rounded card. Only compose and measure cards near the viewport.
        fun group(standalone: Boolean = false, build: MutableList<SettingsSearchEntry>.() -> Unit) {
            val entries = mutableListOf<SettingsSearchEntry>().apply(build)
            if (entries.isEmpty()) return
            hasResults = true
            if (standalone) {
                // Each self-contained card needs its own lazy item so the list's
                // section spacing applies between cards, even during search.
                entries.forEach { entry ->
                    item(key = entry.id) { entry.content() }
                }
            } else {
                item(key = entries.first().id) {
                    Block {
                        entries.forEachIndexed { index, entry ->
                            if (index > 0) Rule()
                            key(entry.id) { entry.content() }
                        }
                    }
                }
            }
        }
        fun MutableList<SettingsSearchEntry>.setting(
            @StringRes vararg labels: Int,
            extra: () -> String = { "" },
            content: @Composable () -> Unit,
        ) {
            // Avoid resolving the entire localized search index on a tab switch.
            if (terms.isNotEmpty()) {
                val text = labels.map { getString(it) } + extra()
                if (!terms.all { term -> text.any { it.contains(term, ignoreCase = true) } }) return
            }
            add(SettingsSearchEntry(labels.first(), content))
        }
        group {
            setting(R.string.ms_first_use_help, R.string.ms_first_use_help_hint,
                R.string.ms_help_wireless, R.string.ms_help_root, R.string.ms_help_tcp,
                R.string.ms_help_independent, R.string.ms_help_compat, R.string.ms_help_modules) {
                Line(stringResource(R.string.ms_first_use_help), stringResource(R.string.ms_first_use_help_hint),
                    click = ::openFirstUseHelp)
            }
            setting(R.string.ms_developer_api_title, R.string.ms_developer_api_hint) {
                Line(stringResource(R.string.ms_developer_api_title), stringResource(R.string.ms_developer_api_hint)) {
                    startActivity(Intent(this@MainActivity, DeveloperApiGuideActivity::class.java))
                }
            }
        }
        group {
            setting(
                R.string.ms_gestures, R.string.ms_gestures_hint, R.string.ms_shake_guide, R.string.ms_shake_guide_hint,
                R.string.ms_predictive_back, R.string.ms_predictive_back_hint,
            ) {
                Line(stringResource(R.string.ms_gestures), stringResource(R.string.ms_gestures_hint)) {
                    openSheet(Sheet.GESTURES)
                }
            }
        }
        group {
            setting(
                R.string.ms_appearance, R.string.ms_settings_appearance_hint, appearance.label,
                R.string.ms_accent_color, R.string.ms_accent_hint,
                R.string.ms_track_color, R.string.ms_track_color_hint, R.string.ms_bold_text, R.string.ms_bold_text_hint,
                R.string.ms_glass_compatibility, R.string.ms_glass_compatibility_hint,
                R.string.ms_display_mode, R.string.ms_mode_normal, R.string.ms_mode_compatible,
                extra = { AccentPreference.entries.joinToString(" ") { it.hex.orEmpty() } },
            ) {
                Line(stringResource(R.string.ms_appearance), stringResource(R.string.ms_settings_appearance_hint),
                    value = stringResource(appearance.label)) { openSheet(Sheet.APPEARANCE) }
            }
            setting(R.string.ms_app_icon, R.string.ms_settings_app_icon_hint, extra = { getString(iconStyle.label) }) {
                Line(stringResource(R.string.ms_app_icon), stringResource(R.string.ms_settings_app_icon_hint),
                    value = stringResource(iconStyle.label)) { openSheet(Sheet.APP_ICON) }
            }
            setting(R.string.ms_dock_tabs, R.string.ms_settings_dock_tabs_hint,
                R.string.ms_expand_dock, R.string.ms_expand_dock_hint) {
                Line(stringResource(R.string.ms_dock_tabs), stringResource(R.string.ms_settings_dock_tabs_hint)) {
                    openSheet(Sheet.DOCK_TABS)
                }
            }
            setting(R.string.ms_language, R.string.ms_settings_language_hint, extra = { AppLanguage.current(this@MainActivity).displayName(getString(R.string.ms_follow_system)) }) {
                val language = AppLanguage.current(this@MainActivity)
                Line(stringResource(R.string.ms_language), stringResource(R.string.ms_settings_language_hint),
                    value = language.displayName(stringResource(R.string.ms_follow_system))) {
                    openSheet(Sheet.LANGUAGE)
                }
            }
            setting(R.string.ms_gender_personalization, R.string.ms_settings_gender_hint, extra = { getString(serviceSubjectGender.label) }) {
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
            setting(R.string.ms_liquid_glass, R.string.ms_glass_clear, R.string.ms_glass_default, R.string.ms_glass_tinted) {
                GlassDiffusionSetting()
            }
            setting(R.string.ms_reduce_transparency, R.string.ms_reduce_transparency_hint) {
                PreferenceFlag(InterfaceSettings.REDUCE, false, R.string.ms_reduce_transparency,
                    R.string.ms_reduce_transparency_hint, hdr::applyPreferences)
            }
            setting(
                R.string.ms_hdr_settings, R.string.ms_hdr_settings_hint,
                R.string.ms_hdr_glass, R.string.ms_hdr_glass_hint, R.string.ms_hdr_button_brightness,
                R.string.ms_hdr_header_brightness, R.string.ms_hdr_header_edge_brightness,
                R.string.ms_hdr_dock_brightness, R.string.ms_hdr_sliders, R.string.ms_hdr_sliders_hint,
                R.string.ms_hdr_slider_brightness, R.string.ms_hdr_options, R.string.ms_hdr_options_hint,
            ) {
                Line(stringResource(R.string.ms_hdr_settings), stringResource(R.string.ms_hdr_settings_hint)) {
                    startActivity(Intent(this@MainActivity, HdrSettingsActivity::class.java))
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
            setting(R.string.ms_system_tools, R.string.ms_system_tools_hint, R.string.ms_power_tools,
                R.string.ms_power_reboot, R.string.ms_reboot_recovery, R.string.ms_power_bootloader,
                R.string.ms_power_shutdown, R.string.ms_power_sleep,
                R.string.ms_charge_bypass, R.string.ms_charge_limit) {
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
                        stringResource(when (localNetworkGranted) { true -> R.string.ms_local_network_granted; false -> R.string.ms_local_network_needed; null -> R.string.ms_debug_unknown }),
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
            setting(R.string.ms_pair_numeric_title, R.string.ms_pair_numeric_hint) {
                PreferenceFlag(AdbPairingTutorialActivity.NUMERIC_KEYBOARD, true,
                    R.string.ms_pair_numeric_title, R.string.ms_pair_numeric_hint)
            }
            setting(R.string.ms_pair_prefer_manual_title, R.string.ms_pair_prefer_manual_hint) {
                PreferenceFlag(AdbPairingTutorialActivity.PREFER_MANUAL_PAIRING, false,
                    R.string.ms_pair_prefer_manual_title, R.string.ms_pair_prefer_manual_hint)
            }
            setting(R.string.ms_start_after_pair, R.string.ms_start_after_pair_hint) {
                PreferenceFlag(PairingStatus.START_AFTER_PAIR, false,
                    R.string.ms_start_after_pair, R.string.ms_start_after_pair_hint)
            }
            setting(R.string.ms_caesar_title, R.string.ms_caesar_hint, R.string.ms_caesar_guide) {
                PreferenceSwitch(R.string.ms_caesar_title, R.string.ms_caesar_hint, caesarModeEnabled) {
                    setCaesarMode(it)
                }
                Line(stringResource(R.string.ms_caesar_guide), stringResource(R.string.ms_caesar_first_authorization)) {
                    openSheet(Sheet.CAESAR_MODE)
                }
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
            // Always expose the setup guide in Settings; the actual startup
            // action stays hidden until the optional module is loaded/verified.
            setting(R.string.ms_lsposed_start_title, R.string.ms_lsposed_start_hint, R.string.ms_lsposed_setup_guide) {
                Line(stringResource(R.string.ms_lsposed_start_title), stringResource(R.string.ms_lsposed_start_hint), click = ::openLsposedStartup)
            }
        }
        group {
            setting(R.string.ms_boot_modes, R.string.ms_settings_boot_hint, extra = { getString(bootMode.label) }) {
                Line(stringResource(R.string.ms_boot_modes), stringResource(R.string.ms_settings_boot_hint),
                    value = stringResource(bootMode.label)) {
                    openSheet(Sheet.BOOT_MODE)
                }
            }
            setting(R.string.ms_recovery, R.string.ms_recovery_hint) {
                var recovery by remember { mutableStateOf(ServiceRecovery.isEnabled()) }
                PreferenceSwitch(R.string.ms_recovery, R.string.ms_recovery_hint, recovery) { enabled ->
                    ServiceRecovery.setEnabled(enabled)
                    recovery = enabled
                }
            }
            setting(R.string.ms_smart_reconnect_title, R.string.ms_smart_reconnect_hint) {
                PreferenceFlag(SmartReconnect.ENABLED, SmartReconnect.DEFAULT,
                    R.string.ms_smart_reconnect_title, R.string.ms_smart_reconnect_hint)
            }
            setting(R.string.ms_wait_wifi_title, R.string.ms_wait_wifi_hint) {
                PreferenceFlag(SmartReconnect.WAIT_WIFI, SmartReconnect.DEFAULT_WAIT_WIFI,
                    R.string.ms_wait_wifi_title, R.string.ms_wait_wifi_hint)
            }
            setting(R.string.ms_offline_start, R.string.ms_offline_hint) {
                var offline by remember { mutableStateOf(OfflineAccess.isEnabled()) }
                PreferenceSwitch(R.string.ms_offline_start, R.string.ms_offline_hint, offline) { enabled ->
                    OfflineAccess.setEnabled(enabled)
                    offline = enabled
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
            setting(R.string.ms_legacy_rish_keepalive, R.string.ms_legacy_rish_keepalive_hint) {
                PreferenceFlag(LegacyRishKeepAliveService.KEY, false,
                    R.string.ms_legacy_rish_keepalive, R.string.ms_legacy_rish_keepalive_hint) {
                    if (MonetSUSettings.getPreferences().getBoolean(LegacyRishKeepAliveService.KEY, false) &&
                        Build.VERSION.SDK_INT >= 33 &&
                        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        requestStopNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else LegacyRishKeepAliveService.syncFromForeground(this@MainActivity)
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
                    stringResource(when (batteryExempt) { true -> R.string.ms_battery_exempted; false -> R.string.ms_battery_not_exempt; null -> R.string.ms_debug_unknown })) {
                    requestBatteryExemption()
                }
            }
            setting(R.string.ms_background_protection_title, R.string.ms_background_protection_hint,
                R.string.ms_termux_power_title, R.string.ms_phantom_title) {
                Line(stringResource(R.string.ms_background_protection_title), stringResource(R.string.ms_background_protection_hint)) {
                    startActivity(Intent(this@MainActivity, BackgroundProtectionActivity::class.java))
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
                extra = { TcpDebugging.configuredPort().toString() }) {
                TcpDebuggingPanel(tcpPanel.value)
            }
            setting(R.string.ms_tcp_auto_after_wireless_title, R.string.ms_tcp_auto_after_wireless_description) {
                Block {
                    PreferenceSwitch(R.string.ms_tcp_auto_after_wireless_title, R.string.ms_tcp_auto_after_wireless_description, autoTcpEnabled) { enabled ->
                        if (enabled) openSheet(Sheet.TCP_AUTO_OPT_IN)
                        else {
                            MonetSUSettings.getPreferences().edit().putBoolean(TcpDebugging.AUTO_ENABLE_AFTER_WIRELESS_START, false).apply()
                            autoTcpEnabled = false
                        }
                    }
                }
            }
        }
        group {
            setting(R.string.ms_restore_wireless_debugging, R.string.ms_restore_wireless_debugging_hint) {
                PreferenceFlag(DebuggingPreferences.RESTORE_WIRELESS, DebuggingPreferences.DEFAULT_RESTORE_WIRELESS, R.string.ms_restore_wireless_debugging,
                    R.string.ms_restore_wireless_debugging_hint) {
                    optionalStatus("wireless-restore") { DebuggingPreferences.sync(this@MainActivity) }
                    if (DebuggingPreferences.restoreWirelessEnabled() &&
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
                    Column(Modifier.padding(horizontal = ListRowInset, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Description(stringResource(R.string.ms_debug_settings_permission_missing))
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
            setting(R.string.ms_wireless_root_title, R.string.ms_wireless_root_hint) {
                PreferenceSwitch(R.string.ms_wireless_root_title, R.string.ms_wireless_root_hint, wirelessRootEnabled) { enabled ->
                    if (enabled) openSheet(Sheet.WIRELESS_ROOT_OPT_IN)
                    else {
                        MonetSUSettings.getPreferences().edit().putBoolean(WirelessRootPolicy.ENABLED, false).apply()
                        wirelessRootEnabled = false
                    }
                }
            }
            setting(R.string.ms_root_adb_fallback_title, R.string.ms_root_adb_fallback_hint) {
                PreferenceFlag(RootAdbFallbackPolicy.ENABLED, RootAdbFallbackPolicy.DEFAULT,
                    R.string.ms_root_adb_fallback_title, R.string.ms_root_adb_fallback_hint)
            }
            setting(R.string.ms_adb_authorization_expiry_title, R.string.ms_adb_authorization_expiry_hint) {
                Line(stringResource(R.string.ms_adb_authorization_expiry_title),
                    stringResource(R.string.ms_adb_authorization_expiry_hint)) {
                    if (!openSystemSettings(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)))
                        toast(getString(R.string.ms_system_settings_unavailable))
                }
            }
            setting(R.string.ms_starter_command_title, R.string.ms_starter_command_hint) {
                Line(stringResource(R.string.ms_starter_command_title), stringResource(R.string.ms_starter_command_hint)) {
                    openSheet(Sheet.COMPUTER)
                }
            }
            setting(R.string.ms_root_drop, R.string.ms_root_drop_hint) {
                PreferenceFlag(MonetSUSettings.ROOT_DROP_TO_SHELL, false, R.string.ms_root_drop, R.string.ms_root_drop_hint)
            }
            setting(R.string.ms_process_guard, R.string.ms_process_guard_hint) {
                var guard by remember { mutableStateOf(ServiceRecovery.isGuardEnabled()) }
                PreferenceSwitch(R.string.ms_process_guard, R.string.ms_process_guard_hint, guard) { enabled ->
                    ServiceRecovery.setGuardEnabled(enabled)
                    guard = enabled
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
                setting(R.string.ms_wireless_port, R.string.ms_wireless_port_hint, extra = { configuredWirelessPort?.toString() ?: getString(R.string.ms_wireless_port_auto) }) {
                    Line(
                        stringResource(R.string.ms_wireless_port),
                        stringResource(R.string.ms_wireless_port_hint),
                        value = configuredWirelessPort?.toString() ?: stringResource(R.string.ms_wireless_port_auto),
                    ) { openSheet(Sheet.WIRELESS_PORT) }
                }
            }
        }
        group {
            setting(R.string.ms_termux_default_rish, R.string.ms_termux_default_rish_hint) {
                PreferenceFlag(TermuxCommandPolicy.DEFAULT_RISH_KEY, false,
                    R.string.ms_termux_default_rish, R.string.ms_termux_default_rish_hint)
            }
        }
        group {
            setting(R.string.ms_fps_counter, R.string.ms_fps_counter_hint) {
                PreferenceFlag(InterfaceSettings.FPS, false, R.string.ms_fps_counter, R.string.ms_fps_counter_hint)
            }
            setting(R.string.ms_live_log_toggle, R.string.ms_settings_live_log_hint) {
                PreferenceSwitch(R.string.ms_live_log_toggle, R.string.ms_settings_live_log_hint, loggingEnabled) { enabled ->
                    Diagnostics.setLoggingEnabled(enabled)
                    loggingEnabled = enabled
                    lifecycleScope.launch(Dispatchers.IO) { Diagnostics.readServiceLog() }
                }
            }
            setting(R.string.ms_crash_log, R.string.ms_settings_crash_log_hint) {
                Line(stringResource(R.string.ms_crash_log), stringResource(R.string.ms_settings_crash_log_hint)) {
                    startActivity(Intent(this@MainActivity, CrashLogActivity::class.java))
                }
            }
            setting(R.string.ms_clear_cache, R.string.ms_cache_clear_hint, extra = { cacheSizeLabel() }) {
                Line(stringResource(R.string.ms_clear_cache), stringResource(R.string.ms_cache_clear_hint),
                    value = cacheSizeLabel()) { openSheet(Sheet.CLEAR_CACHE) }
            }
            setting(R.string.ms_backup, R.string.ms_backup_hint) {
                Line(stringResource(R.string.ms_backup), stringResource(R.string.ms_backup_hint)) {
                    backupSettings.launch(Intent(this@MainActivity, BackupActivity::class.java))
                }
            }
            setting(R.string.ms_restore_defaults, R.string.ms_restore_defaults_hint) {
                Line(stringResource(R.string.ms_restore_defaults), stringResource(R.string.ms_restore_defaults_hint)) {
                    openSheet(Sheet.RESTORE_DEFAULTS)
                }
            }
        }
        group {
            setting(R.string.ms_update_title, R.string.ms_settings_updates_hint, extra = { updateChannel.label }) {
                Line(stringResource(R.string.ms_update_title), stringResource(R.string.ms_settings_updates_hint),
                    value = updateChannel.label) { openSheet(Sheet.UPDATES) }
            }
            setting(R.string.ms_update_detection_disabled, R.string.ms_update_detection_disabled_hint) {
                PreferenceSwitch(R.string.ms_update_detection_disabled, R.string.ms_update_detection_disabled_hint,
                    updateDetectionDisabled, ::applyUpdateDetectionPreference)
            }
            setting(R.string.ms_about, R.string.ms_settings_about_hint, extra = { BuildConfig.VERSION_NAME }) {
                Line(stringResource(R.string.ms_about), stringResource(R.string.ms_settings_about_hint),
                    value = BuildConfig.VERSION_NAME) { openSheet(Sheet.ABOUT) }
            }
            setting(R.string.ms_licenses, R.string.ms_settings_licenses_hint) {
                Line(stringResource(R.string.ms_licenses), stringResource(R.string.ms_settings_licenses_hint)) {
                    openSheet(Sheet.LICENSES)
                }
            }
        }

        if (!hasResults) item {
            Description(stringResource(R.string.ms_settings_search_empty),
                modifier = Modifier.padding(horizontal = ListRowInset, vertical = 16.dp))
        }
    }

    private data class SettingsSearchEntry(
        val id: Int,
        val content: @Composable () -> Unit,
    )

    private fun cacheSizeLabel(): String {
        val usage = cacheUsage
        return when {
            cacheClearing || usage == null -> getString(R.string.ms_cache_calculating)
            !usage.complete -> getString(R.string.ms_cache_size_unavailable)
            else -> Formatter.formatShortFileSize(this, usage.bytes)
        }
    }

    private fun restoreDefaults() {
        if (resettingSettings) return
        if (toolsDelegate.isInitialized() && tools.hasActiveTerminal) {
            toast(getString(R.string.ms_tools_running))
            return
        }
        resettingSettings = true
        lifecycleScope.launch {
            try {
                val wasSystemLanguage = optionalStatus("reset-language") { AppLanguage.current(this@MainActivity) == AppLanguage.SYSTEM } ?: true
                if (!SettingsDefaults.restore()) {
                    toast(getString(R.string.ms_restore_defaults_failed))
                    return@launch
                }
                LegacyRishKeepAliveService.syncFromForeground(this@MainActivity)
                toast(getString(R.string.ms_restore_defaults_success))
                suppressInitialBootRecovery = true
                dismissSheet()
                // App presentation only; do not stop/start the service, clear
                // authorization state, or write to Android debugging settings.
                optionalStatus("reset-night-mode") { MonetSUSettings.applyNightMode(this@MainActivity) }
                optionalStatus("reset-recents") { applyRecentsPreference() }
                optionalStatus("reset-hdr") { hdr.applyPreferences() }
                if (!wasSystemLanguage) {
                    if (optionalStatus("reset-language") { AppLanguage.SYSTEM.applyTo(this@MainActivity); true } != true) recreate()
                } else recreate()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                toast(getString(R.string.ms_restore_defaults_failed))
            } finally {
                resettingSettings = false
            }
        }
    }

    private fun clearCache() {
        if (cacheClearing || cacheUsage?.let { it.bytes == 0L && it.complete } == true) return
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

    private fun hideFirstUseHelp() {
        firstUseHelpSeen = true
        MonetSUSettings.getPreferences().edit { putBoolean(FIRST_USE_HELP_SEEN_KEY, true) }
    }

    private fun openFirstUseHelp() {
        hideFirstUseHelp()
        openSheet(Sheet.FIRST_USE_HELP)
    }

    private fun openSheet(sheet: Sheet, document: String? = null, app: Client? = null) {
        val replacesDialog = detailPage != null
        detailPage?.back?.dispose()
        // Register as soon as the dialog opens, including a swipe before its first frame.
        val back = BackMotion(animateEntrance = true) {
            when {
                document != null -> openSheet(sheet)
                sheet.isColorPicker -> openSheet(Sheet.APPEARANCE)
                else -> dismissSheet()
            }
        }
        detailPage = DetailPage(sheet, document, replacesDialog, back, app)
        onBackPressedDispatcher.addCallback(this, back)
    }

    private fun dismissSheet() {
        if (detailPage?.sheet == Sheet.INITIAL_SETUP) {
            MonetSUSettings.getPreferences().edit().putLong(SETUP_COMPLETED_FOR_KEY, installedUpdate).apply()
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
        if (launcherIconJob?.isActive == true) return
        val page = detailPage
        launcherIconJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    LauncherIcons.applyPhoto(this@MainActivity, photo)
                } catch (_: IllegalStateException) {
                    LauncherIcons.PhotoResult.UNAVAILABLE
                } catch (_: SecurityException) {
                    LauncherIcons.PhotoResult.UNAVAILABLE
                }
            }
            if (detailPage !== page || shortcutPhoto !== photo) return@launch
            if (result == LauncherIcons.PhotoResult.UPDATED) {
                dismissSheet()
            } else {
                shortcutPinRequested = result == LauncherIcons.PhotoResult.REQUESTED
            }
        }
    }

    private fun selectBuiltInLauncherIcon(style: LauncherIconStyle) {
        if (launcherIconJob?.isActive == true) return
        val page = detailPage
        launcherIconJob = lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { LauncherIcons.setBuiltIn(this@MainActivity, style) }
                if (detailPage === page) dismissSheet()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (detailPage === page) toast(getString(R.string.ms_app_icon_error))
            }
        }
    }

    private fun openShortcutPermissionSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null)))
        } catch (_: ActivityNotFoundException) {
            toast(getString(R.string.ms_app_icon_error))
        }
    }

    private class TcpPanelState(initialPort: Int = TcpDebugging.configuredPort()) {
        var portText by mutableStateOf(initialPort.toString())
        var random by mutableStateOf(TcpDebugging.random())
        var recorded by mutableStateOf(runCatching { TcpDebugging.recordedPort() }.getOrNull())
        var selected by mutableStateOf(runCatching { TcpDebugging.selectedPort() }.getOrNull())
        var owned by mutableStateOf(runCatching { TcpDebugging.owned() }.getOrDefault(false))
        var persisted by mutableStateOf(PersistentTcpDebugging.recordedPort())
        var persistVerified by mutableStateOf(PersistentTcpDebugging.lastVerified())
        var action by mutableStateOf(0)
        var busy by mutableStateOf(false)
        var result by mutableStateOf<Int?>(null)
    }

    @Composable
    private fun TcpDebuggingPanel(state: TcpPanelState, legacyOnly: Boolean = false) = with(state) {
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
                            TcpDebugging.useExisting(chosen, allowEnrollment = legacyOnly)
                            TcpDebugging.setConfiguration(chosen, if (legacyOnly) false else random)
                        }
                        3 -> TcpDebugging.deactivate()
                        4 -> if (!TcpDebugging.verify()) result = R.string.ms_tcp_unverified
                        5 -> {
                            val found = TcpDebugging.discoverExisting(enteredPort = port)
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
            Column(Modifier.padding(horizontal = ListRowInset, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label(stringResource(R.string.ms_tcp_mode), 18, weight = FontWeight.SemiBold)
                Description(stringResource(if (legacyOnly) R.string.ms_tcp_legacy_help else R.string.ms_tcp_warning))
                val current = recorded
                Label(if (current == null) stringResource(R.string.ms_tcp_off)
                    else if (selected == null) stringResource(R.string.ms_tcp_pending, current)
                    else stringResource(if (owned) R.string.ms_tcp_active_owned else R.string.ms_tcp_active_existing, current), 15, accent())
                if (busy) Description(stringResource(R.string.ms_waiting_service))
                result?.let { Description(stringResource(it)) }
                if (!busy && current == null) {
                    if (!legacyOnly) ToolAction(stringResource(R.string.ms_tcp_discover)) { action = 5 }
                    Label(stringResource(R.string.ms_tcp_fixed_port), 15)
                    InputFrame {
                        GlasmioTextField(portText, { portText = it.filter(Char::isDigit).take(5) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                    if (!legacyOnly) Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(stringResource(R.string.ms_tcp_random), 15, modifier = Modifier.weight(1f))
                        Switch(random, stringResource(R.string.ms_tcp_random)) { random = it }
                    }
                    if (validPort != null) {
                        if (!legacyOnly) ToolAction(stringResource(R.string.ms_tcp_open)) { action = 1 }
                        ToolAction(stringResource(R.string.ms_tcp_use_existing)) { action = 2 }
                    } else Description(stringResource(R.string.ms_tcp_invalid_port))
                } else if (!busy && current != null) {
                    if (legacyOnly && selected != null && service == null) {
                        Action(stringResource(R.string.ms_start_service), Modifier.fillMaxWidth(), primary = true) {
                            if (caesarModeEnabled) launchOfflineStarter()
                            else launchWirelessStarter(replaceRunning = false)
                        }
                    }
                    Action(stringResource(R.string.ms_refresh), Modifier.fillMaxWidth()) { perform(4) }
                    if (persisted == null) {
                        Action(stringResource(if (owned) R.string.ms_tcp_close else R.string.ms_tcp_unselect), Modifier.fillMaxWidth(), danger = owned) { action = 3 }
                    }
                }
                if (!legacyOnly) {
                    Rule()
                    Label(stringResource(R.string.ms_tcp_persist), 18, weight = FontWeight.SemiBold)
                    Description(stringResource(R.string.ms_tcp_persist_hint))
                    val persistentPort = persisted
                    if (persistentPort != null) {
                        Label(stringResource(if (persistVerified) R.string.ms_tcp_persist_recorded else R.string.ms_tcp_persist_pending, persistentPort), 15, accent())
                        if (!busy) Action(stringResource(R.string.ms_tcp_persist_disable), Modifier.fillMaxWidth(), danger = true) { action = 7 }
                    } else if (!busy && owned && selected != null) {
                        Action(stringResource(R.string.ms_tcp_persist_enable), Modifier.fillMaxWidth()) { action = 6 }
                    } else if (!busy) {
                        Description(stringResource(R.string.ms_tcp_persist_owned_required))
                    }
                }
            }
        }
        if (action != 0) AnimatedGlassDialog(onDismissRequest = { action = 0 }) { entrance, closeDialog ->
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
                        DismissAction(click = closeDialog)
                    },
                ) {
                    Description(stringResource(when (action) {
                        1 -> R.string.ms_tcp_open_confirm
                        2 -> if (legacyOnly) R.string.ms_tcp_legacy_confirm else R.string.ms_tcp_existing_confirm
                        5 -> R.string.ms_tcp_discover_hint
                        6 -> R.string.ms_tcp_persist_warning
                        7 -> R.string.ms_tcp_persist_disable_confirm
                        else -> if (owned) R.string.ms_tcp_close_confirm else R.string.ms_tcp_unselect_confirm
                    }))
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
            else if (tcp != null || optionalStatus("caesar-route") {
                    CaesarMode.localRoute(this@MainActivity)
                } != null) launchOfflineStarter()
            else if (caesarModeEnabled) openSheet(Sheet.CAESAR_MODE)
            else discoverTcpAndStart()
        }
    }

    private fun setCaesarMode(enabled: Boolean) {
        MonetSUSettings.getPreferences().edit().putBoolean(CaesarMode.ENABLED, enabled).apply()
        caesarModeEnabled = enabled
    }

    @Composable
    private fun CaesarStartup() {
        val context = this@MainActivity
        val helper by OfflineAccess.connection.collectAsState()
        val route by produceState<CaesarRoutePolicy.Route?>(null, helper, tcpReadyPort, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (isActive) {
                    value = withContext(Dispatchers.IO) { CaesarMode.localRoute(context) }
                    delay(2500)
                }
            }
        }
        OptionNote(stringResource(R.string.ms_caesar_first_authorization))
        Block {
            PreferenceSwitch(R.string.ms_caesar_title, R.string.ms_caesar_hint, caesarModeEnabled) {
                setCaesarMode(it)
            }
            Rule()
            Line(stringResource(R.string.ms_caesar_status), stringResource(when {
                service != null -> R.string.ms_no_wifi_running
                route == CaesarRoutePolicy.Route.HELPER -> R.string.ms_no_wifi_ready
                route == CaesarRoutePolicy.Route.TCP -> R.string.ms_caesar_tcp_candidate
                else -> R.string.ms_caesar_no_route
            }))
            if (service == null) {
                Rule()
                if (route != null) {
                    Line(stringResource(R.string.ms_caesar_existing_start), click = ::launchOfflineStarter)
                } else if (discoveringTcp) {
                    Description(stringResource(R.string.ms_tcp_discovering), modifier = Modifier.padding(16.dp))
                } else {
                    Line(stringResource(R.string.ms_tcp_discover_start),
                        stringResource(R.string.ms_tcp_discover_hint)) { discoverTcpAndStart(existingOnly = true) }
                }
            }
        }
        Block {
            Line(stringResource(R.string.ms_caesar_usb_title), stringResource(R.string.ms_caesar_usb_hint)) {
                openSheet(Sheet.CAESAR_USB)
            }
            Rule()
            Line(stringResource(R.string.ms_root_start), stringResource(R.string.ms_caesar_root_hint)) {
                openSheet(Sheet.ROOT)
            }
            Rule()
            Line(stringResource(R.string.ms_tcp_legacy_title), stringResource(R.string.ms_caesar_tcp_hint)) {
                openSheet(Sheet.LEGACY_TCP)
            }
            Rule()
            Line(stringResource(R.string.ms_caesar_hotspot_title), stringResource(R.string.ms_caesar_hotspot_hint)) {
                if (!openSystemSettings(Intent(Settings.ACTION_WIFI_SETTINGS)) &&
                    !openSystemSettings(Intent(Settings.ACTION_WIRELESS_SETTINGS))) {
                    toast(getString(R.string.ms_system_settings_unavailable))
                }
            }
            Rule()
            Line(stringResource(R.string.ms_developer_options), stringResource(R.string.ms_developer_hint)) {
                developerOptions()
            }
            Rule()
            Line(stringResource(R.string.ms_pair_title), stringResource(R.string.ms_pair_safe_hint)) {
                dismissSheet()
                startActivity(Intent(this@MainActivity, AdbPairingTutorialActivity::class.java))
            }
        }
    }

    private fun discoverTcpAndStart() = discoverTcpAndStart(existingOnly = false)

    private fun discoverTcpAndStart(existingOnly: Boolean) = identity.run {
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
                        .putExtra(StarterActivity.EXTRA_OFFLINE, existingOnly)
                        .putExtra(StarterActivity.EXTRA_REPLACE_RUNNING, false))
                } else {
                    toast(getString(R.string.ms_tcp_discover_none))
                    openSheet(if (existingOnly) Sheet.CAESAR_MODE else Sheet.STARTUP_OPTIONS)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: TcpFailure) {
                toast(getString(error.label))
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                    openSheet(if (existingOnly) Sheet.CAESAR_MODE else Sheet.STARTUP_OPTIONS)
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
        batteryExempt = optionalStatus("battery-optimization") { power.isIgnoringBatteryOptimizations(packageName) }
        if (batteryExempt == false && openSystemSettings(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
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
        val port = optionalStatus("tcp-status") {
            TcpDebugging.selectedPort() ?: TcpDebugging.rememberedPort().takeIf { TcpDebugging.hasAuthorization() }
        }
        if (com.monetcarlos.monetsu.manager.diagnostics.StartupInitializationPolicy.needsDiscoveryPermission(
                port, MonetSUSettings.getWirelessPort(),
                optionalStatus("local-network-required") { LocalNetworkAccess.required(this) },
                optionalStatus("local-network") { LocalNetworkAccess.granted(this) },
            )) {
            pendingWirelessStart = replaceRunning
            if (!promptLocalNetwork()) {
                pendingWirelessStart = null
                manageLocalNetworkPermission()
            }
        } else startWirelessActivity(replaceRunning)
    }

    private fun startWirelessActivity(replaceRunning: Boolean) {
        dismissSheet()
        startActivity(Intent(this, StarterActivity::class.java)
            .putExtra(StarterActivity.EXTRA_IS_ROOT, false)
            .putExtra(StarterActivity.EXTRA_REPLACE_RUNNING, replaceRunning))
    }

    private fun developerOptions() {
        try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key","toggle_adb_wireless")) }
        catch(e:ActivityNotFoundException) { toast(getString(R.string.ms_enable_developer)) }
    }

    @Composable private fun RepositoryLink(channel: UpdateChannel, inLicenses: Boolean = false) {
        val repository = stringResource(R.string.ms_repository, channel.label)
        val title = if (inLicenses) stringResource(R.string.app_name) else repository
        val description = if (inLicenses) repository else stringResource(R.string.ms_about_repository_detail)
        Line(title, description, leading = { Glyph("code", accent()) }) {
            openWebLink(android.net.Uri.parse(channel.repositoryUrl), title)
        }
    }

    @Composable private fun Detail(page: DetailPage, dialogBackdrop: Backdrop, aboutIcon: ImageBitmap?) {
        val current = page.sheet
        val document = page.document
        val detailBack = page.back
        val close = detailBack::close
        key(page) {
            PageGlassDialog(dialogBackdrop, detailBack,
                replacing = page.replacesDialog, keepDim = document != null || current.isColorPicker) {
                FixedDialogLayout(
                    padding = 20.dp, spacing = 15.dp,
                    header = { DialogHeading(document ?: stringResource(current.title)) },
                    footer = {
                        when (current) {
                            Sheet.UPDATES -> availableUpdate?.let { release ->
                                Action(stringResource(R.string.ms_update_download), Modifier.fillMaxWidth(), primary = true) {
                                    openWebLink(android.net.Uri.parse(release.apkUrl), getString(R.string.ms_update_download))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Action(stringResource(R.string.ms_update_open), Modifier.weight(1f)) {
                                        openWebLink(android.net.Uri.parse(release.pageUrl), getString(R.string.ms_update_open))
                                    }
                                    Action(stringResource(R.string.ms_close), Modifier.weight(1f), click = close)
                                }
                            }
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
                            Sheet.WIRELESS_ROOT_OPT_IN -> {
                                Action(stringResource(R.string.ms_wireless_root_title), Modifier.fillMaxWidth(), primary = true) {
                                    MonetSUSettings.getPreferences().edit().putBoolean(WirelessRootPolicy.ENABLED, true).apply()
                                    wirelessRootEnabled = true
                                    close()
                                }
                            }
                            Sheet.TCP_AUTO_OPT_IN -> {
                                Action(stringResource(R.string.ms_tcp_auto_after_wireless_title), Modifier.fillMaxWidth(), primary = true) {
                                    MonetSUSettings.getPreferences().edit().putBoolean(TcpDebugging.AUTO_ENABLE_AFTER_WIRELESS_START, true).apply()
                                    autoTcpEnabled = true
                                    close()
                                }
                            }
                            Sheet.RESTORE_DEFAULTS -> {
                                if (!resettingSettings) Action(stringResource(R.string.ms_restore_defaults), Modifier.fillMaxWidth(),
                                    danger = true, click = ::restoreDefaults)
                            }
                            Sheet.CLEAR_CACHE -> {
                                // Keep the gap inside the collapsing group so the close button
                                // and panel don't snap another 15dp on the final frame.
                                Column(Modifier.fillMaxWidth()) {
                                    UnclippedActionVisibility(
                                        visible = !cacheClearing && cacheUsage?.let { it.bytes > 0 || !it.complete } == true,
                                    ) {
                                        Box(Modifier.padding(bottom = 15.dp)) {
                                            Action(stringResource(R.string.ms_clear_cache), Modifier.fillMaxWidth(), danger = true,
                                                click = ::clearCache)
                                        }
                                    }
                                    DismissAction(click = close)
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
                            Sheet.CAESAR_USB -> {
                                Action(stringResource(R.string.ms_copy_command), Modifier.fillMaxWidth(), primary = true) {
                                    getSystemService(ClipboardManager::class.java).setPrimaryClip(
                                        ClipData.newPlainText("MonetSU", Starter.caesarUsbCommand()))
                                    toast(getString(R.string.ms_command_copied))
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
                        if (current != Sheet.CLEAR_CACHE && (current != Sheet.UPDATES || availableUpdate == null)) DismissAction(
                            stringResource(when {
                                current == Sheet.INITIAL_SETUP -> R.string.ms_setup_done
                                current == Sheet.ADB_STOP -> R.string.ms_adb_service_keep
                                current.isColorPicker -> R.string.ms_back
                                else -> R.string.ms_close
                            }),
                            click = close,
                        )
                    },
                ) {
                    when(current) {
                        Sheet.UPDATES -> {
                            Label(stringResource(R.string.ms_update_channel), 15, muted())
                            SegmentedOptions(UpdateChannel.entries, updateChannel, { it.label }) { channel ->
                                if (channel != updateChannel) {
                                    updateGeneration++
                                    updateJob?.cancel()
                                    checkingUpdate = false
                                    availableUpdate = null
                                    updateChannel = channel
                                    MonetSUSettings.getPreferences().edit().putString(UpdateFeed.CHANNEL, channel.name).apply()
                                }
                            }
                            if (updateDetectionDisabled) {
                                Description(stringResource(R.string.ms_update_detection_disabled_hint))
                            } else Block {
                                Row(Modifier.fillMaxWidth().padding(horizontal = ListRowInset, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Glyph("update", accent())
                                    Label(stringResource(R.string.ms_update_auto), modifier = Modifier.weight(1f))
                                    Switch(autoUpdates, stringResource(R.string.ms_update_auto)) { enabled ->
                                        autoUpdates = enabled
                                        MonetSUSettings.getPreferences().edit().putBoolean(UpdateFeed.AUTO, enabled).apply()
                                    }
                                }
                            }
                            if (!updateDetectionDisabled) Action(stringResource(if (checkingUpdate) R.string.ms_update_checking else R.string.ms_update_check),
                                Modifier.fillMaxWidth(), primary = true) { checkForUpdate(manual = true) }
                            availableUpdate?.let { release ->
                                Label(stringResource(R.string.ms_update_available, release.version), weight = FontWeight.Bold)
                                if (release.notes.isNotBlank()) Description(release.notes)
                            }
                        }
                        Sheet.APP_ICON -> {
                            MenuShortcuts(
                                LauncherIconStyle.entries.filter { it != LauncherIconStyle.CUSTOM },
                                iconStyle, label = { stringResource(it.label) },
                                icon = { Image(painterResource(it.icon), null, Modifier.size(38.dp)) },
                            ) { style -> selectBuiltInLauncherIcon(style) }
                            Block {
                                Line(stringResource(LauncherIconStyle.CUSTOM.label),
                                    stringResource(R.string.ms_app_icon_custom_hint),
                                    leading = { Glyph("works", accent()) }) {
                                    try {
                                        chooseShortcutPhoto()
                                    } catch (_: Exception) {
                                        toast(getString(R.string.ms_app_icon_error))
                                    }
                                }
                            }
                        }
                        Sheet.APP_ICON_PIN -> {
                            Description(stringResource(if (shortcutPinRequested) R.string.ms_app_icon_pin_confirm
                                else R.string.ms_app_icon_pin_permission))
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
                            OptionNote(stringResource(bootMode.hint))
                            val wirelessBoot = bootMode == BootMode.WIRELESS || bootMode == BootMode.WARMUP ||
                                (bootMode == BootMode.BROADCAST && StartMode.last() == StartMode.WIRELESS && PairingStatus.isPaired())
                            if (wirelessBoot && !debugSettingsAllowed) {
                                val grant = "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
                                Block {
                                    Column(Modifier.padding(horizontal = ListRowInset, vertical = 16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Description(stringResource(R.string.ms_debug_settings_permission_missing))
                                        Label(grant, 13, accent())
                                        Action(stringResource(R.string.ms_copy_command), Modifier.fillMaxWidth()) {
                                            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MonetSU", grant))
                                            toast(getString(R.string.ms_command_copied))
                                        }
                                    }
                                }
                            }
                        }
                        Sheet.APP_ACCESS -> page.app?.let { AppAccessOptions(it, close) }
                        Sheet.AUTHORIZATION_DIAGNOSTICS -> page.app?.let { AuthorizationDiagnostics(it) }
                        Sheet.SHIZUKU_COMPAT -> {
                            Block {
                                Column(Modifier.padding(horizontal = ListRowInset, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Label(stringResource(R.string.ms_shizuku_compat), 17, weight = FontWeight.SemiBold)
                                    Label("moe.shizuku.privileged.api", 13, muted())
                                    Description(stringResource(R.string.ms_shizuku_compat_hint))
                                    CompatibilityOptions(CompatibilityPlugin.SHIZUKU)
                                }
                            }
                            Block {
                                Column(Modifier.padding(horizontal = ListRowInset, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Label(stringResource(R.string.ms_dhizuku_name), 17, weight = FontWeight.SemiBold)
                                    Label("com.rosan.dhizuku", 13, muted())
                                    Description(stringResource(R.string.ms_dhizuku_bridge_hint))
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
                            Description(stringResource(R.string.ms_adb_service_stop_hint, target.name))
                        }
                        Sheet.APP_ACCESS_UNAVAILABLE -> {
                            val target = page.app
                            target?.let { Label(it.name, 17, weight = FontWeight.Medium) }
                            if (target?.independentAdb != null) {
                                Description(stringResource(R.string.ms_adb_activation_unsupported))
                                Action(stringResource(R.string.ms_adb_activation_open_app), Modifier.fillMaxWidth()) {
                                    if (openAccessManager(packageManager.getLaunchIntentForPackage(target.pkg),
                                            R.string.ms_adb_activation_failed)) close()
                                }
                            } else {
                                Description(stringResource(R.string.ms_app_access_try_unavailable))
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
                            Description(stringResource(R.string.ms_batch_revoke_hint, selection.orEmpty().size))
                        }
                        Sheet.GESTURES -> Block {
                            PreferenceFlag(SHAKE_GUIDE_KEY, false, R.string.ms_shake_guide, R.string.ms_shake_guide_hint)
                            Rule()
                            PreferenceFlag(InterfaceSettings.PREDICTIVE_BACK, false, R.string.ms_predictive_back,
                                R.string.ms_predictive_back_hint)
                        }
                        Sheet.APPEARANCE -> {
                            MenuShortcuts(
                                Appearance.entries, appearance, label = { stringResource(it.label) },
                                icon = { choice ->
                                    Glyph(when (choice) {
                                        Appearance.LIGHT -> "sun"
                                        Appearance.DARK -> "moon"
                                        Appearance.SYSTEM -> "theme"
                                    }, accent())
                                },
                            ) { option ->
                                dismissSheet()
                                if (option != appearance) {
                                    appearance = option
                                    MonetSUSettings.setNightMode(this@MainActivity, option.nightMode)
                                }
                            }
                            Block {
                                Line(stringResource(R.string.ms_accent_color), stringResource(R.string.ms_accent_hint),
                                    value = AccentPreference.Interface.hex ?: stringResource(R.string.ms_glass_default),
                                    trailing = { AccentSample(accent()) }) {
                                    openSheet(Sheet.ACCENT_COLOR)
                                }
                                Rule()
                                Line(stringResource(R.string.ms_track_color), stringResource(R.string.ms_track_color_hint),
                                    value = AccentPreference.Tracks.hex ?: stringResource(R.string.ms_glass_default),
                                    trailing = { AccentSample(trackColor()) }) {
                                    openSheet(Sheet.TRACK_COLOR)
                                }
                                Rule()
                                PreferenceFlag(InterfaceSettings.BOLD_TEXT, false, R.string.ms_bold_text, R.string.ms_bold_text_hint)
                                Rule()
                                PreferenceSwitch(
                                    R.string.ms_glass_compatibility, R.string.ms_glass_compatibility_hint,
                                    GlassCompatibility.enabled, GlassCompatibility::update,
                                )
                                if (!GlassCompatibility.automatic) {
                                    Rule()
                                    Line(stringResource(R.string.ms_glass_restore_auto), click = GlassCompatibility::restoreAuto)
                                }
                            }
                        }
                        Sheet.ACCENT_COLOR -> AccentColorOptions(AccentPreference.Interface, close)
                        Sheet.TRACK_COLOR -> AccentColorOptions(AccentPreference.Tracks, close)
                        Sheet.LANGUAGE -> {
                            val current = AppLanguage.current(this@MainActivity)
                            ChoiceOptions(AppLanguage.entries, current, { it.displayName(stringResource(R.string.ms_follow_system)) }) { option ->
                                dismissSheet()
                                if (option != current) option.applyTo(this@MainActivity)
                            }
                        }
                        Sheet.INITIAL_SETUP -> {
                            Label(stringResource(R.string.ms_display_mode), 17, weight = FontWeight.SemiBold)
                            // Observe the live probe result. Only an explicit choice overrides future probes.
                            SegmentedOptions(
                                options = listOf(false, true),
                                selection = GlassCompatibility.enabled,
                                label = { compatible ->
                                    stringResource(if (compatible) R.string.ms_mode_compatible else R.string.ms_mode_normal)
                                },
                                onSelect = GlassCompatibility::update,
                            )
                            OptionNote(stringResource(R.string.ms_display_mode_hint))
                            Label(stringResource(R.string.ms_gender_first_title), 17, weight = FontWeight.SemiBold)
                            ChoiceOptions(ServiceSubjectGender.entries, serviceSubjectGender,
                                label = { stringResource(it.label) }, onSelect = ::saveServiceSubjectGender)
                            OptionNote(stringResource(R.string.ms_gender_first_hint))
                        }
                        Sheet.SERVICE_SUBJECT_GENDER -> {
                            ChoiceOptions(ServiceSubjectGender.entries, serviceSubjectGender,
                                label = { stringResource(it.label) }
                            ) { option ->
                                saveServiceSubjectGender(option)
                                dismissSheet()
                            }
                        }
                        Sheet.DOCK_TABS -> {
                            Block {
                                PreferenceFlag(InterfaceSettings.EXPAND, true, R.string.ms_expand_dock, R.string.ms_expand_dock_hint)
                            }
                            Block {
                                DockTab.entries.filter { it != DockTab.SETTINGS }.forEachIndexed { index, item ->
                                    if (index > 0) Rule()
                                    val label = stringResource(item.label)
                                    Row(Modifier.fillMaxWidth().padding(horizontal = ListRowInset, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Glyph(item.icon, accent())
                                        Label(label, modifier = Modifier.weight(1f))
                                        Switch(item.name !in hiddenDockTabs, label) { visible ->
                                            hiddenDockTabs = if (visible) hiddenDockTabs - item.name else hiddenDockTabs + item.name
                                            MonetSUSettings.getPreferences().edit()
                                                .putStringSet(HIDDEN_DOCK_TABS_KEY, hiddenDockTabs).apply()
                                        }
                                    }
                                }
                            }
                            OptionNote(stringResource(R.string.ms_dock_tabs_settings_hint))
                        }
                        Sheet.WIRELESS_ROOT_OPT_IN -> Description(stringResource(R.string.ms_wireless_root_confirm))
                        Sheet.TCP_AUTO_OPT_IN -> Description(stringResource(R.string.ms_tcp_auto_after_wireless_confirmation))
                        Sheet.RESTORE_DEFAULTS -> {
                            Description(stringResource(R.string.ms_restore_defaults_confirm))
                        }
                        Sheet.CLEAR_CACHE -> {
                            AnimatedContent(
                                targetState = cacheSizeLabel(),
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                                label = "cache-size",
                            ) { size ->
                                Label(size, 22, weight = FontWeight.SemiBold)
                            }
                            Description(stringResource(R.string.ms_cache_clear_hint))
                        }
                        Sheet.STOP_ACCESSIBILITY -> {
                            Description(stringResource(R.string.ms_accessibility_mode_stop))
                        }
                        Sheet.STOP -> {
                            Description(stringResource(R.string.ms_stop_hint))
                        }
                        Sheet.COMPUTER -> {
                            Description(stringResource(R.string.ms_computer_details))
                            Label(Starter.adbCommand,14,accent())
                        }
                        Sheet.ROOT -> {
                            Description(stringResource(R.string.ms_root_details))
                        }
                        Sheet.CAESAR_USB -> {
                            Description(stringResource(R.string.ms_caesar_usb_hint))
                            Description(stringResource(R.string.ms_caesar_usb_prepare_hint))
                            Label(Starter.caesarUsbCommand(), 14, accent())
                            Action(stringResource(R.string.ms_developer_options), Modifier.fillMaxWidth(), click = ::developerOptions)
                        }
                        Sheet.CAESAR_MODE -> CaesarStartup()
                        Sheet.DEBUG_STATUS -> DebugStatus(lifecycle)
                        Sheet.FIRST_USE_HELP -> {
                            val sections = listOf(
                                R.string.ms_wireless_debugging to R.string.ms_help_wireless,
                                R.string.ms_root_start to R.string.ms_help_root,
                                R.string.ms_tcp_mode to R.string.ms_help_tcp,
                                R.string.ms_huawei_compat_title to R.string.ms_tcp_legacy_help,
                                R.string.ms_adb_activation to R.string.ms_help_independent,
                                R.string.ms_compat_plugins to R.string.ms_help_compat,
                                R.string.ms_tools_addons to R.string.ms_help_modules,
                            )
                            sections.forEach { (title, detail) ->
                                Block {
                                    Column(Modifier.padding(horizontal = ListRowInset, vertical = 15.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Label(stringResource(title), 17, weight = FontWeight.SemiBold)
                                        Description(stringResource(detail))
                                    }
                                }
                            }
                            Block {
                                Line(stringResource(R.string.ms_developer_api_title), stringResource(R.string.ms_developer_api_hint)) {
                                    close()
                                    startActivity(Intent(this@MainActivity, DeveloperApiGuideActivity::class.java))
                                }
                            }
                        }
                        Sheet.STARTUP_OPTIONS -> {
                            WirelessStartup(serviceRunning = service != null)
                            Rule()
                            Block {
                                Line(stringResource(R.string.ms_caesar_title), stringResource(R.string.ms_caesar_hint)) {
                                    openSheet(Sheet.CAESAR_MODE)
                                }
                                Rule()
                                ComputerAndRoot()
                                Rule()
                                Line("TCP · 5555", stringResource(R.string.ms_tcp_legacy_help)) {
                                    openSheet(Sheet.LEGACY_TCP)
                                }
                                Rule()
                                Line(stringResource(R.string.ms_accessibility_mode), click = ::openAccessibilityMode)
                                Rule()
                                Line(stringResource(R.string.ms_huawei_compat_title), stringResource(R.string.ms_huawei_compat_hint)) {
                                    openSheet(Sheet.HUAWEI_COMPAT)
                                }
                            }
                        }
                        Sheet.HUAWEI_COMPAT -> {
                            Description(stringResource(R.string.ms_huawei_compat_hint), color = ink())
                            Description(stringResource(R.string.ms_huawei_compat_detail))
                            Block {
                                Line(stringResource(R.string.ms_tcp_legacy_title), stringResource(R.string.ms_tcp_legacy_help)) {
                                    openSheet(Sheet.LEGACY_TCP)
                                }
                                Rule()
                                if (service != null) {
                                    Description(stringResource(R.string.ms_no_wifi_running),
                                        modifier = Modifier.padding(16.dp))
                                } else if (discoveringTcp) {
                                    Description(stringResource(R.string.ms_tcp_discovering),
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
                        Sheet.LEGACY_TCP -> {
                            val legacyPanel = remember { TcpPanelState(TcpDebugging.rememberedPort() ?: 5555) }
                            TcpDebuggingPanel(legacyPanel, legacyOnly = true)
                        }
                        Sheet.WIRELESS_PORT -> {
                            var input by remember(page) { mutableStateOf(configuredWirelessPort?.toString().orEmpty()) }
                            var invalid by remember(page) { mutableStateOf(false) }
                            Description(stringResource(R.string.ms_wireless_port_hint))
                            val portLabel = stringResource(R.string.dialog_adb_port)
                            Label(portLabel, 15)
                            InputFrame {
                                GlasmioTextField(
                                    value = input,
                                    onValueChange = { value ->
                                        input = value.mapNotNull(Char::digitToIntOrNull).joinToString("")
                                        invalid = false
                                    },
                                    modifier = Modifier.semantics { contentDescription = portLabel },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                )
                            }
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
                            val icon = Modifier.align(Alignment.CenterHorizontally).size(64.dp)
                            if (aboutIcon != null) Image(aboutIcon, null, icon)
                            else Image(painterResource(R.drawable.ic_launcher), null, icon)
                            Label("MonetSU  ${BuildConfig.VERSION_NAME}", 17)
                            Description(stringResource(R.string.ms_about_details))
                            Block {
                                val author = stringResource(R.string.app_author)
                                Line(author, stringResource(R.string.ms_about_author_detail), leading = { Glyph("person", accent()) }) {
                                    openWebLink(android.net.Uri.parse("https://www.coolapk.com/u/9021855"), author)
                                }
                                Rule()
                                RepositoryLink(UpdateChannel.GITHUB)
                                Rule()
                                RepositoryLink(UpdateChannel.GITEE)
                            }
                        }
                        Sheet.LICENSES -> {
                            if (document == null) {
                                Description(stringResource(R.string.ms_license_intro))
                                Label("Glasmio 0.1.7 · NEORUAA · Apache-2.0", 14, muted())
                                Block {
                                    RepositoryLink(UpdateChannel.GITHUB, inLicenses = true)
                                    listOf("NOTICE", "Apache-2.0", "API-MIT", "AndroidLiquidGlass", "LumaGlass-MIT").forEach { id ->
                                        Rule()
                                        Line(id, leading = { Glyph("file", accent()) }) { openSheet(Sheet.LICENSES, id) }
                                    }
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
