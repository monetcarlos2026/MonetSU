package com.monetcarlos.monetsu.manager.tools

import android.annotation.TargetApi
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TetheringInterface
import android.net.TetheringManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.provider.Settings
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Reports local network state; system Settings owns hotspot control and provisioning. */
class WifiShareActivity : SubpageActivity() {
    private data class Status(
        val concurrent: Boolean? = null,
        val wifi: Boolean? = null,
        val mobileData: Boolean? = null,
        val restricted: Boolean = false,
    )
    private var status by mutableStateOf(Status())
    private var hotspot by mutableStateOf<Boolean?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSubpage {
            Page(stringResource(R.string.ms_wifi_share_title), ::returnToParent) {
                Label(stringResource(R.string.ms_wifi_share_intro), 14, muted())
                Block {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        StateRow(R.string.ms_wifi_share_concurrency, status.concurrent,
                            R.string.ms_wifi_share_supported, R.string.ms_wifi_share_unsupported)
                        Rule()
                        StateRow(R.string.ms_wifi_share_wifi, status.wifi,
                            R.string.ms_wifi_share_connected, R.string.ms_wifi_share_disconnected)
                        Rule()
                        StateRow(R.string.ms_wifi_share_hotspot, hotspot, R.string.ms_wifi_share_on, R.string.ms_wifi_share_off)
                        Rule()
                        StateRow(R.string.ms_wifi_share_mobile, status.mobileData, R.string.ms_wifi_share_on, R.string.ms_wifi_share_off)
                    }
                }
                Label(stringResource(R.string.ms_wifi_share_notice), 14, muted())
                if (status.restricted) {
                    Label(stringResource(R.string.ms_wifi_share_restricted), 14, muted())
                } else if (status.concurrent != false) {
                    Action(stringResource(R.string.ms_wifi_share_open_hotspot), Modifier.fillMaxWidth(), primary = true) {
                        openSettings("android.settings.TETHER_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS)
                    }
                }
                Block {
                    Line(stringResource(R.string.ms_wifi_share_open_wifi)) {
                        openSettings(Settings.ACTION_WIFI_SETTINGS)
                    }
                    Rule()
                    Line(stringResource(R.string.ms_wifi_share_open_data)) {
                        openSettings(Settings.ACTION_DATA_USAGE_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
                    }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                hotspot = null
                val registration = if (Build.VERSION.SDK_INT >= 36) {
                    runCatching { TetherObserver.register(this@WifiShareActivity) { hotspot = it } }.getOrNull()
                } else null
                try {
                    while (true) {
                        status = readStatus()
                        delay(1500)
                    }
                } finally {
                    registration?.close()
                }
            }
        }
    }

    @Composable
    private fun StateRow(@StringRes title: Int, state: Boolean?, @StringRes positive: Int, @StringRes negative: Int) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Label(stringResource(title), 15, modifier = Modifier.weight(1f))
            Label(stringResource(when (state) {
                true -> positive
                false -> negative
                null -> R.string.ms_wifi_share_unknown
            }), 14, if (state == true) accent() else muted(), FontWeight.Medium)
        }
    }

    @Suppress("DEPRECATION")
    private fun readStatus(): Status {
        val wifi = applicationContext.getSystemService(WifiManager::class.java)
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val telephony = getSystemService(TelephonyManager::class.java)
        val supportsConcurrency = runCatching { wifi?.isStaApConcurrencySupported }.getOrNull()
        val hasWifiNetwork = runCatching {
            connectivity?.allNetworks?.any { network ->
                val caps = connectivity.getNetworkCapabilities(network)
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
        }.getOrNull()
        val mobileData = runCatching {
            if (!packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) null
            else telephony?.isDataEnabled
        }.getOrNull()
        val restricted = runCatching {
            getSystemService(UserManager::class.java).hasUserRestriction(UserManager.DISALLOW_CONFIG_TETHERING)
        }.getOrDefault(false)
        return Status(supportsConcurrency, hasWifiNetwork, mobileData, restricted)
    }

    private fun openSettings(vararg actions: String) {
        for (action in actions) {
            val intent = Intent(action)
            val result = runCatching {
                packageManager.resolveActivity(intent, PackageManager.MATCH_SYSTEM_ONLY)
            }.getOrNull()?.activityInfo ?: continue
            try {
                startActivity(intent.setComponent(ComponentName(result.packageName, result.name)))
                return
            } catch (_: Exception) {
                // Try the next system settings screen.
            }
        }
        Toast.makeText(this, R.string.ms_wifi_share_settings_unavailable, Toast.LENGTH_SHORT).show()
    }

    @TargetApi(36)
    private object TetherObserver {
        fun register(context: Context, changed: (Boolean) -> Unit): AutoCloseable? {
            val manager = context.getSystemService(TetheringManager::class.java) ?: return null
            val callback = object : TetheringManager.TetheringEventCallback {
                override fun onTetheredInterfacesChanged(interfaces: MutableSet<TetheringInterface>) {
                    changed(interfaces.any { it.type == TetheringManager.TETHERING_WIFI })
                }
            }
            manager.registerTetheringEventCallback(context.mainExecutor, callback)
            return AutoCloseable { runCatching { manager.unregisterTetheringEventCallback(callback) } }
        }
    }
}
