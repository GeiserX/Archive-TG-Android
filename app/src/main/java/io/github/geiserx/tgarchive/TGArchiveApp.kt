package io.github.geiserx.tgarchive

import android.app.Application
import io.github.geiserx.tgarchive.feature.settings.AppLanguage
import io.github.geiserx.tgarchive.ui.theme.AppTheme

/**
 * The process-wide entry point. It owns the [AppContainer], so every screen
 * reaches shared objects through `(application as TGArchiveApp).container`.
 */
class TGArchiveApp : Application() {
    lateinit var container: AppContainer
        internal set // tests swap in a container with a fake vault

    override fun onCreate() {
        super.onCreate()
        // Before any activity: the first frame already has the reader's light or dark choice.
        AppTheme.applyStored(this)
        AppLanguage.keepSystemChoice(this)
        container = AppContainer(this).also(AppContainer::start)
    }
}
