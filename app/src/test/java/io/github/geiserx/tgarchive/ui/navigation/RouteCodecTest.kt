package io.github.geiserx.tgarchive.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteCodecTest {
    /** One of every route, with the optional fields both set and absent. */
    private val everyRoute: List<Route> = listOf(
        Route.Chats,
        Route.Archived,
        Route.Topics(ref = "0012ab"),
        Route.Thread(ref = "-1001234567890"),
        Route.Thread(ref = "u42", topicId = 7L, anchor = Long.MAX_VALUE),
        Route.Viewer(ref = "c9", messageId = 9_007_199_254_740_993L, key = "photo_01"),
        Route.Search,
        Route.Settings,
        Route.About,
    )

    @Test
    fun everyRouteSurvivesARoundTrip() {
        for (route in everyRoute) {
            assertEquals(route, RouteCodec.decode(RouteCodec.encode(route)))
        }
    }

    @Test
    fun everyRouteTypeIsCovered() {
        // Adding a route without adding it above fails to compile here.
        val kinds = everyRoute.map {
            when (it) {
                Route.Chats -> "chats"
                Route.Archived -> "archived"
                is Route.Topics -> "topics"
                is Route.Thread -> "thread"
                is Route.Viewer -> "viewer"
                Route.Search -> "search"
                Route.Settings -> "settings"
                Route.About -> "about"
            }
        }.toSet()
        assertEquals(8, kinds.size)
    }

    @Test
    fun aStackSurvivesARoundTripInOrder() {
        val stack = listOf(Route.Chats, Route.Archived, Route.Topics("f1"))
        assertEquals(stack, RouteCodec.decodeAll(RouteCodec.encodeAll(stack)))
    }

    @Test
    fun idsAboveDoublePrecisionKeepEveryDigit() {
        // 2^53 + 1 is the first Long a Double cannot hold.
        val route = Route.Viewer(ref = "r", messageId = 9_007_199_254_740_993L, key = "k")
        val decoded = RouteCodec.decode(RouteCodec.encode(route)) as Route.Viewer
        assertEquals(9_007_199_254_740_993L, decoded.messageId)
    }

    @Test
    fun selectionIgnoresNothingButTitles() {
        // Routes carry no title, so equality is ref + topic + anchor.
        assertEquals(Route.Thread("a", 1, 2), Route.Thread("a", 1, 2))
        assertNotEquals(Route.Thread("a", 1, 2), Route.Thread("a", 1, null))
        assertNotEquals(Route.Thread("a", null, null), Route.Thread("b", null, null))
    }

    @Test
    fun textThatIsNotARouteDecodesToNull() {
        assertNull(RouteCodec.decode(""))
        assertNull(RouteCodec.decode("not json"))
        assertNull(RouteCodec.decode("""{"type":"no.such.Route"}"""))
        // A thread without its required ref.
        val thread = RouteCodec.encode(Route.Thread("a"))
        assertNull(RouteCodec.decode(thread.replace("\"ref\":\"a\"", "\"rf\":\"a\"")))
    }

    @Test
    fun oneBadEntryDropsTheWholeStack() {
        val good = RouteCodec.encode(Route.Archived)
        assertNull(RouteCodec.decodeAll(listOf(good, "garbage")))
    }
}
