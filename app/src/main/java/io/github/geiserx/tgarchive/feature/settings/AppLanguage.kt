package io.github.geiserx.tgarchive.feature.settings

import android.app.LocaleManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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

    /**
     * Keeps a language the reader chose in Android's own settings before the first start. Call it before the
     * first activity starts.
     *
     * On its first start on Android 13 or later, AppCompat copies the choice an older Android left with it to the
     * system. It asks too early whether the system has one already, hears no, and writes its own empty choice over
     * it. The enabled service is AppCompat's own mark that this copy is done.
     */
    fun keepSystemChoice(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val mark = ComponentName(context, "androidx.appcompat.app.AppLocalesMetadataHolderService")
        val packages = context.packageManager
        // From the second start on, this one read is all.
        if (packages.getComponentEnabledSetting(mark) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return
        if (context.getSystemService(LocaleManager::class.java).applicationLocales.isEmpty) return
        packages.setComponentEnabledSetting(mark, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
    }

    /** A language's own name in that language ("English", "Español"), so a reader always finds theirs. */
    fun nativeName(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    }
}
