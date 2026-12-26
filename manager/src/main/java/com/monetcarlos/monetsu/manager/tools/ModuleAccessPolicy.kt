package com.monetcarlos.monetsu.manager.tools

import androidx.annotation.StringRes
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.R

internal enum class ModuleEntry(val path: String, @param:StringRes val label: Int) {
    ACTION("action.sh", R.string.ms_module_run_action),
    SERVICE("service.sh", R.string.ms_module_run_service)
}

internal enum class ModuleAccessMode(@param:StringRes val label: Int, @param:StringRes val hint: Int) {
    SAFE(R.string.ms_module_mode_safe, R.string.ms_module_mode_safe_hint),
    CUSTOM(R.string.ms_module_mode_custom, R.string.ms_module_mode_custom_hint),
    FULL(R.string.ms_module_mode_full, R.string.ms_module_mode_full_hint)
}

/** This gates only MonetSU's existing, manually initiated, bounded Shell-UID module runner.
 * No WebView bridge or background command request endpoint is exposed. */
internal object ModuleAccessPolicy {
    private const val MODE = "module_access_mode"
    private const val ACTION = "module_custom_action"
    private const val SERVICE = "module_custom_service"
    private const val BACKGROUND = "module_background_continuation"
    private const val CONFIRM_ACTION = "module_confirm_action"
    private val prefs get() = MonetSUSettings.getPreferences()

    fun mode() = ModuleAccessMode.entries.firstOrNull { it.name == prefs.getString(MODE, null) }
        ?: ModuleAccessMode.CUSTOM // Preserve the previous manual, confirmed behavior.
    fun setMode(value: ModuleAccessMode) { prefs.edit().putString(MODE, value.name).apply() }
    fun customAllowed(entry: ModuleEntry) = prefs.getBoolean(if (entry == ModuleEntry.ACTION) ACTION else SERVICE, true)
    fun setCustom(entry: ModuleEntry, value: Boolean) {
        prefs.edit().putBoolean(if (entry == ModuleEntry.ACTION) ACTION else SERVICE, value).apply()
    }
    fun allows(entry: ModuleEntry): Boolean = when (mode()) {
        ModuleAccessMode.SAFE -> false
        ModuleAccessMode.CUSTOM -> customAllowed(entry)
        ModuleAccessMode.FULL -> true
    }
    fun backgroundPreference() = prefs.getBoolean(BACKGROUND, false)
    fun setBackground(value: Boolean) { prefs.edit().putBoolean(BACKGROUND, value).apply() }
    fun allowsBackground() = mode() == ModuleAccessMode.FULL && backgroundPreference()
    fun confirmAction() = prefs.getBoolean(CONFIRM_ACTION, true)
    fun setConfirmAction(value: Boolean) { prefs.edit().putBoolean(CONFIRM_ACTION, value).apply() }
    fun requiresConfirm(entry: ModuleEntry) = entry == ModuleEntry.SERVICE || confirmAction()
}
