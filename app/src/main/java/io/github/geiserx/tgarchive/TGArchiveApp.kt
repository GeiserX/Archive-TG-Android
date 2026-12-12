package io.github.geiserx.tgarchive

import android.app.Application

/**
 * The process-wide entry point. It owns the [AppContainer], so every screen
 * reaches shared objects through `(application as TGArchiveApp).container`.
 */
class TGArchiveApp : Application() {
    lateinit var container: AppContainer
        internal set // tests swap in a container with a fake vault

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this).also(AppContainer::start)
    }
}
