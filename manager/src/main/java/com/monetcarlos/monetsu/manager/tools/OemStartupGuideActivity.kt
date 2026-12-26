package com.monetcarlos.monetsu.manager.tools

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.monetcarlos.monetsu.manager.*
import com.monetcarlos.monetsu.manager.R
import java.util.Locale

/** Optional OEM settings candidates, not guaranteed APIs. Never grants or changes permissions. */
internal object OemStartupNavigation {
    enum class Family(@param:StringRes val guide: Int) {
        MIUI(R.string.ms_oem_guide_xiaomi),
        HONOR(R.string.ms_oem_guide_huawei),
        HUAWEI(R.string.ms_oem_guide_huawei),
        OPPO(R.string.ms_oem_guide_oplus),
        ONEPLUS(R.string.ms_oem_guide_oplus),
        REALME(R.string.ms_oem_guide_oplus),
        VIVO(R.string.ms_oem_guide_vivo),
        SAMSUNG(R.string.ms_oem_guide_samsung),
        ASUS(R.string.ms_oem_guide_asus),
        MEIZU(R.string.ms_oem_guide_meizu),
        TRANSSION(R.string.ms_oem_guide_transsion),
        LETV(R.string.ms_oem_autostart_manual),
        NOKIA(R.string.ms_oem_autostart_manual),
        GENERIC(R.string.ms_oem_autostart_manual)
    }

    private fun classify(name: String): Family? {
        val normalized = name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ").trim()
        val words = normalized.split(' ').toSet()
        fun has(vararg names: String) = names.any { it in words || normalized == it }
        return when {
            has("xiaomi", "redmi", "poco", "blackshark") || normalized == "black shark" -> Family.MIUI
            has("honor", "hihonor") -> Family.HONOR
            has("huawei") -> Family.HUAWEI
            has("oneplus") || normalized == "one plus" -> Family.ONEPLUS
            has("realme") -> Family.REALME
            has("oppo", "oplus", "heytap") -> Family.OPPO
            has("vivo", "iqoo") -> Family.VIVO
            has("samsung") -> Family.SAMSUNG
            has("asus", "asustek") -> Family.ASUS
            has("meizu") -> Family.MEIZU
            has("tecno", "infinix", "itel", "transsion") -> Family.TRANSSION
            has("letv", "leeco", "lemobile") -> Family.LETV
            has("nokia", "hmd") -> Family.NOKIA
            else -> null
        }
    }

    // Brand wins for rebranded devices: Honor may report Huawei as manufacturer,
    // and realme/OnePlus may report OPPO.
    fun family(brand: String = Build.BRAND, manufacturer: String = Build.MANUFACTURER): Family =
        classify(brand) ?: classify(manufacturer) ?: Family.GENERIC

    private fun component(pkg: String, name: String) = Intent().setComponent(ComponentName(pkg, name))
    private fun huawei(pkg: String) = listOf(
        component(pkg, "$pkg.startupmgr.ui.StartupNormalAppListActivity"),
        component(pkg, "$pkg.appcontrol.activity.StartupAppControlActivity"),
        component(pkg, "$pkg.optimize.process.ProtectActivity"),
    )

    private fun oplus() = listOf(
        component("com.oplus.safecenter", "com.oplus.safecenter.startupapp.view.StartupAppListActivity"),
        component("com.oplus.safe", "com.oplus.safe.permission.startup.StartupAppListActivity"),
        component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        component("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
        component("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        component("com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"),
    )

    private fun candidates(family: Family): List<Intent> = when (family) {
        Family.MIUI -> listOf(
            component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            Intent("miui.intent.action.OP_AUTO_START").setPackage("com.miui.securitycenter"),
        )
        Family.HONOR -> huawei("com.hihonor.systemmanager") + listOf(
            component("com.hihonor.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        ) + huawei("com.huawei.systemmanager")
        Family.HUAWEI -> huawei("com.huawei.systemmanager")
        Family.OPPO -> oplus()
        Family.ONEPLUS -> listOf(
            component("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
        ) + oplus() + Intent("com.android.settings.action.BACKGROUND_OPTIMIZE").setPackage("com.android.settings")
        Family.REALME -> listOf(
            component("com.realme.security", "com.realme.security.permission.startup.StartupAppListActivity"),
        ) + oplus()
        Family.VIVO -> listOf(
            component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            component("com.vivo.abe", "com.vivo.abe.ui.ExcessivePowerManagerActivity"),
        )
        Family.SAMSUNG -> listOf(
            component("com.samsung.android.sm_cn", "com.samsung.android.sm.ui.ram.AutoRunActivity"),
            component("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            component("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            component("com.samsung.android.sm", "com.samsung.android.sm.ui.battery.BatteryActivity"),
        )
        Family.ASUS -> listOf(component("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"))
        Family.MEIZU -> listOf(
            component("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"),
            component("com.meizu.safe", "com.meizu.safe.powerui.PowerAppPermissionActivity"),
        )
        Family.TRANSSION -> listOf(
            component("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
            component("com.transsion.phonemaster", "com.transsion.phonemaster.startupmanager.StartupManagerActivity"),
        )
        Family.LETV -> listOf(component("com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity"))
        Family.NOKIA -> listOf(component("com.evenwell.powersaving.g3", "com.evenwell.powersaving.g3.exception.PowerSaverExceptionActivity"))
        Family.GENERIC -> emptyList()
    }

    fun openVendorSettings(context: Context, family: Family = family()): Boolean =
        candidates(family).any { openSystemSettings(context, it) }

    fun openSystemSettings(context: Context, intent: Intent): Boolean = runCatching {
        val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_SYSTEM_ONLY)?.activityInfo
            ?: return false
        if (!info.exported || !info.enabled || !info.applicationInfo.enabled ||
            info.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) return false
        val permission = info.permission
        if (!permission.isNullOrBlank() && context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return false
        context.startActivity(Intent(intent).setComponent(ComponentName(info.packageName, info.name)))
        true
    }.getOrDefault(false)
}

class OemStartupGuideActivity : SubpageActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val family = OemStartupNavigation.family()
        showSubpage {
            Page(stringResource(R.string.ms_oem_autostart), ::returnToParent) {
                Block {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Label(stringResource(R.string.ms_device_manufacturer, Build.BRAND), 14, muted())
                        Label(stringResource(family.guide), 16)
                        Label(stringResource(R.string.ms_oem_guide_fallback), 13, muted())
                    }
                }
                Block {
                    Line(stringResource(R.string.ms_owner_open_app_info)) {
                        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    }
                    Rule()
                    Line(stringResource(R.string.ms_battery_exemption)) {
                        // Open the native settings list; the user chooses whether to exempt MonetSU.
                        if (!OemStartupNavigation.openSystemSettings(this@OemStartupGuideActivity,
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
                            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                        }
                    }
                    Rule()
                    Line(stringResource(R.string.ms_oem_guide_open_settings)) {
                        open(Intent(Settings.ACTION_SETTINGS))
                    }
                }
            }
        }
    }

    private fun open(intent: Intent) {
        if (!OemStartupNavigation.openSystemSettings(this, intent)) {
            Toast.makeText(this, R.string.ms_system_settings_unavailable, Toast.LENGTH_SHORT).show()
        }
    }
}
