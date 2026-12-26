package com.monetcarlos.monetsu.manager

import android.app.LocaleManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.widget.Toast
import androidx.activity.ComponentActivity

internal enum class AppLanguage(val tag: String, private val nativeName: String = "") {
    SYSTEM(""),
    CHINESE_SIMPLIFIED("zh-Hans", "简体中文"),
    ENGLISH("en", "English"),
    CHINESE_TRADITIONAL("zh-Hant", "繁體中文"),
    TIBETAN("bo", "བོད་སྐད།"),
    TURKISH("tr", "Türkçe"),
    ARABIC("ar", "العربية"),
    INDONESIAN("id", "Bahasa Indonesia"),
    RUSSIAN("ru", "Русский"),
    JAPANESE("ja", "日本語"),
    KOREAN("ko", "한국어"),
    UYGHUR("ug", "ئۇيغۇرچە"),
    HINDI("hi", "हिन्दी");

    fun displayName(systemLabel: String): String = nativeName.ifEmpty { systemLabel }

    fun applyTo(activity: ComponentActivity) {
        val locales = LocaleList.forLanguageTags(tag)
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales = locales
        } else {
            MonetSUSettings.getPreferences().edit().putString(MonetSUSettings.LANGUAGE, tag).apply()
            activity.recreate()
        }
    }

    companion object {
        fun current(context: Context): AppLanguage {
            return if (Build.VERSION.SDK_INT >= 33) {
                val locale = context.getSystemService(LocaleManager::class.java).applicationLocales[0]
                val directMatch = entries.firstOrNull { it.tag == locale?.toLanguageTag() }
                directMatch ?: when (locale?.language) {
                    "zh" -> if (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")) {
                        CHINESE_TRADITIONAL
                    } else {
                        CHINESE_SIMPLIFIED
                    }
                    null -> SYSTEM
                    else -> entries.firstOrNull { it.tag == locale.language } ?: SYSTEM
                }
            } else {
                MonetSUSettings.initialize(context)
                val savedTag = MonetSUSettings.getPreferences().getString(MonetSUSettings.LANGUAGE, "")
                entries.firstOrNull { it.tag == savedTag } ?: SYSTEM
            }
        }

        fun localizedContext(context: Context): Context {
            if (Build.VERSION.SDK_INT >= 33) return context
            val language = current(context)
            if (language == SYSTEM) return context
            val override = Configuration().apply {
                fontScale = 0f
                setLocales(LocaleList.forLanguageTags(language.tag))
            }
            return context.createConfigurationContext(override)
        }
    }
}

open class LocalizedActivity : ComponentActivity() {
    internal val identity by lazy { IdentityProtection(this) }

    override fun onDestroy() {
        identity.dispose()
        super.onDestroy()
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.localizedContext(newBase))
    }

    protected fun openWebLink(uri: Uri, label: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText(label, uri.toString()))
            Toast.makeText(this, R.string.ms_copied_link, Toast.LENGTH_SHORT).show()
        }
    }
}
