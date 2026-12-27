package io.github.geiserx.tgarchive.media

/**
 * The players of the full-screen viewer. A page makes its own and releases it when it goes; the end of a session must not
 * wait for that, so [MediaCleanup] stops them here first. Main thread only, where the players live.
 */
internal class PagePlayers {
    private val stops = mutableMapOf<Any, Pair<Long, () -> Unit>>()

    /** [stop] ends the sound and the loading of [player], which belongs to the session of [generation]. */
    fun add(player: Any, generation: Long, stop: () -> Unit) {
        stops[player] = generation to stop
    }

    /** The page is gone, and released it. */
    fun remove(player: Any) {
        stops -= player
    }

    fun end(generation: Long) {
        for ((of, stop) in stops.values.toList()) if (of == generation) stop()
    }

    companion object {
        /** Those of the app. */
        val shared = PagePlayers()
    }
}
