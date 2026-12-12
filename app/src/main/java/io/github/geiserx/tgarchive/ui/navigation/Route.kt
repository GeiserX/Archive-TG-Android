package io.github.geiserx.tgarchive.ui.navigation

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/**
 * Every screen the signed-in shell can show. Values only: a route carries the
 * opaque chat `ref` and numeric IDs, never a title, a message or a credential,
 * so it is safe to save in the activity's state and survives rotation and
 * process death. Titles live in screen state (docs/DESIGN.md, "Shared Kotlin
 * contracts").
 *
 * Data-class equality is the selection rule: two thread routes are the same
 * screen when ref, topic and anchor match, whatever title the list shows now.
 */
@Serializable
sealed interface Route {
    @Serializable data object Chats : Route
    @Serializable data object Archived : Route
    @Serializable data class Topics(val ref: String) : Route
    @Serializable data class Thread(val ref: String, val topicId: Long? = null,
                                    val anchor: Long? = null) : Route
    @Serializable data class Viewer(val ref: String, val messageId: Long, val key: String) : Route
    @Serializable data object Search : Route
    @Serializable data object Settings : Route
    @Serializable data object About : Route
}

/**
 * Turns routes into strings and back, for saved state (a Bundle cannot hold a
 * [Route] directly). A string that is not a route decodes to null, so a state
 * saved by an older build is dropped instead of crashing the restore.
 */
object RouteCodec {
    private val routeSerializer: KSerializer<Route> = serializer<Route>()

    fun encode(route: Route): String = Json.encodeToString(routeSerializer, route)

    fun decode(text: String): Route? = try {
        Json.decodeFromString(routeSerializer, text)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun encodeAll(routes: List<Route>): ArrayList<String> = routes.mapTo(ArrayList(), ::encode)

    /** Decodes a saved stack. Any entry that no longer decodes drops the whole stack. */
    fun decodeAll(texts: List<String>): List<Route>? {
        return texts.map { decode(it) ?: return null }
    }
}
