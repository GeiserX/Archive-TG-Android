package io.github.geiserx.tgarchive.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * The app's own language, apart from the device's. AppCompat stores the choice
 * (the manifest's `autoStoreLocales` service below Android 13, the system from
 * 13 on) and recreates the activity, so every screen switches at once.
 */
object AppLanguage {
    /** The languages the app ships, as in `res/xml/locales_config.xml`. Null is the device's language. */
    val choices: List<String?> = listOf(null, "en", "es")

    /** The language tag in use, or null when the app follows the device. */
    fun current(): String? {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty) return null
        val language = locales[0]?.language ?: return null
        return choices.firstOrNull { it == language }
    }

    fun select(tag: String?) {
        val locales = if (tag == null) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    /** A language's own name in that language ("English", "Español"), so a reader always finds theirs. */
    fun nativeName(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    }
}
