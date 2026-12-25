package io.github.geiserx.tgarchive.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit

/** What the reader chose under Settings, Appearance. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * The app's own light or dark setting, for phones whose system setting never
 * reaches apps (Android 9 and older have none, and some vendor skins report
 * light). It lives in its own preferences file, so sign-out and Clear Cache
 * leave it alone.
 *
 * Android 12 and later keep a night mode per app, which also colours the
 * splash screen the system draws before the process runs. Below that,
 * AppCompat applies the mode when the activity attaches, and the launch theme
 * shows no preview window, because the system would paint it in its own mode.
 * Either way a change recreates the activity, so Compose, the window
 * background and the system bars all follow at once.
 */
object AppTheme {
    private const val FILE = "appearance"
    private const val KEY = "theme"

    fun current(context: Context): ThemeMode {
        val stored = preferences(context).getString(KEY, null)
        return ThemeMode.entries.firstOrNull { it.name == stored } ?: ThemeMode.SYSTEM
    }

    fun select(context: Context, mode: ThemeMode) {
        preferences(context).edit { putString(KEY, mode.name) }
        apply(context, mode)
    }

    /** Applies the stored mode. Call it before the first activity starts. */
    fun applyStored(context: Context) = apply(context, current(context))

    private fun apply(context: Context, mode: ThemeMode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(UiModeManager::class.java).setApplicationNightMode(
                when (mode) {
                    // For one app, AUTO means "no override": it follows the system.
                    ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                    ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                },
            )
        } else {
            AppCompatDelegate.setDefaultNightMode(
                when (mode) {
                    ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                    ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
                },
            )
        }
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
