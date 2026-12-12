package io.github.geiserx.tgarchive

import android.content.Context

/**
 * Manual dependency injection: the one place that builds the app's shared
 * objects. Each object is a `val` (or `by lazy`) here, created once per
 * process and passed to whatever needs it. No DI framework.
 *
 * Empty until the features land: the HTTP client, the server settings store,
 * the archive repository and the media cache are added here by their lanes.
 */
class AppContainer(val context: Context)
