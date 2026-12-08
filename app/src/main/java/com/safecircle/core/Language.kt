package com.safecircle.core

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * App language. English and Bengali ship in v5.0.0; the string tables are ordinary
 * Android resources (`values/`, `values-bn/`) so a contributor can add a language by
 * dropping in one `values-<code>/strings.xml` — see docs/CONTRIBUTING_LANGUAGE.md.
 */
enum class AppLanguage(val code: String) {
    ENGLISH("en"),
    BENGALI("bn");

    fun locale(): Locale = Locale.forLanguageTag(code)

    fun label(context: Context): String = when (this) {
        ENGLISH -> "English"
        BENGALI -> "বাংলা (Bengali)"
    }

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

/**
 * Bilingual copy for code paths that must speak in both languages at once
 * (the coach script and the urge moment). UI labels come from string resources
 * so they follow the device language; the coach deliberately says *both* so a
 * user who reads Bengali still gets the calm English line and vice versa.
 */
data class Bi(val en: String, val bn: String) {
    /** Picks the line for the current app language, with the other as a soft fallback. */
    fun text(lang: AppLanguage): String = when (lang) {
        AppLanguage.ENGLISH -> if (en.isBlank()) bn else en
        AppLanguage.BENGALI -> if (bn.isBlank()) en else bn
    }

    /** "English line\nবাংলা line" for the coach's calm dual-language display. */
    fun dual(): String = if (bn.isBlank()) en else "$en\n$bn"

    fun bothLines(): List<String> = listOfNotNull(en.takeIf { it.isNotBlank() }, bn.takeIf { it.isNotBlank() })
}

/**
 * Applies a language app-wide (used from the Application). Activities re-apply it in
 * attachBaseContext so a change takes effect on the next recreate without a restart.
 */
fun applyAppLanguage(context: Context, language: AppLanguage) {
    Locale.setDefault(language.locale())
    val config = Configuration(context.resources.configuration)
    config.setLocale(language.locale())
    @Suppress("DEPRECATION")
    context.resources.updateConfiguration(config, context.resources.displayMetrics)
}

/** Applies an explicit language override to a context (used from Application/Activity). */
fun Context.withLanguage(language: AppLanguage): Context {
    val locale = language.locale()
    Locale.setDefault(locale)
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    return createConfigurationContext(config)
}
