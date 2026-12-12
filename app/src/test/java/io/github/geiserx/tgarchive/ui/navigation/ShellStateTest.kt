package io.github.geiserx.tgarchive.ui.navigation

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellStateTest {
    private val threadA = Route.Thread("a")
    private val threadB = Route.Thread("b", topicId = 3)
    private val viewer = Route.Viewer("a", 10, "photo")

    @Test
    fun aThreadReplacesTheDetailAndKeepsTheListStack() {
        val state = ShellState()
        state.open(Route.Archived)
        state.open(Route.Topics("f"))
        state.open(threadA)
        state.open(threadB)
        assertEquals(listOf(Route.Chats, Route.Archived, Route.Topics("f")), state.chatsStack)
        assertEquals(threadB, state.chatsDetail)
    }

    @Test
    fun backUndoesViewerThenThreadThenStackThenTab() {
        val state = ShellState()
        state.open(Route.Archived)
        state.open(threadA)
        state.open(viewer)
        state.selectTab(ShellTab.CHATS) // reselecting pops the list stack only
        assertEquals(listOf(Route.Chats), state.chatsStack)
        state.open(Route.Archived)

        assertTrue(state.goBack())
        assertNull(state.viewer)
        assertEquals(threadA, state.chatsDetail)
        assertTrue(state.goBack())
        assertNull(state.chatsDetail)
        assertEquals(listOf(Route.Chats, Route.Archived), state.chatsStack)
        assertTrue(state.goBack())
        assertEquals(listOf(Route.Chats), state.chatsStack)
        assertFalse(state.canGoBack())
        assertFalse(state.goBack())
    }

    @Test
    fun anotherTabGoesBackToChatsLast() {
        val state = ShellState()
        state.open(Route.About)
        assertEquals(ShellTab.SETTINGS, state.tab)
        assertTrue(state.goBack())
        assertEquals(listOf(Route.Settings), state.settingsStack)
        assertTrue(state.goBack())
        assertEquals(ShellTab.CHATS, state.tab)
        assertFalse(state.canGoBack())
    }

    @Test
    fun searchKeepsItsOwnDetail() {
        val state = ShellState()
        state.open(threadA)
        state.selectTab(ShellTab.SEARCH)
        state.open(threadB)
        assertEquals(threadB, state.searchDetail)
        assertEquals(threadA, state.chatsDetail)
        assertTrue(state.goBack())
        assertNull(state.searchDetail)
        assertEquals(ShellTab.SEARCH, state.tab)
        assertTrue(state.goBack())
        assertEquals(ShellTab.CHATS, state.tab)
        assertEquals(threadA, state.chatsDetail)
    }

    @Test
    fun openingTheSameListTwiceDoesNotStackIt() {
        val state = ShellState()
        state.open(Route.Archived)
        state.open(Route.Archived)
        assertEquals(listOf(Route.Chats, Route.Archived), state.chatsStack)
    }

    @Test
    fun liveKeysDropClosedScreens() {
        val state = ShellState()
        state.open(Route.Archived)
        state.open(threadA)
        val chatsThread = routeKey(ShellSlot.detail(ShellTab.CHATS), threadA)
        assertTrue(chatsThread in state.liveKeys())
        state.goBack()
        state.goBack()
        assertFalse(chatsThread in state.liveKeys())
        assertFalse(routeKey(ShellSlot.CHATS, Route.Archived) in state.liveKeys())
    }

    @Test
    fun liveKeysTellTheTwoSlotsOfOneThreadApart() {
        val state = ShellState()
        state.open(threadA)
        state.selectTab(ShellTab.SEARCH)
        state.open(threadA)
        state.closeDetail(ShellTab.SEARCH)
        assertTrue(routeKey(ShellSlot.detail(ShellTab.CHATS), threadA) in state.liveKeys())
        assertFalse(routeKey(ShellSlot.detail(ShellTab.SEARCH), threadA) in state.liveKeys())
    }

    @Test
    fun reselectingChatsDropsTheListsBehindTheThread() {
        val state = ShellState()
        state.open(Route.Topics("f"))
        state.open(threadA)
        state.selectTab(ShellTab.CHATS)
        assertFalse(routeKey(ShellSlot.CHATS, Route.Topics("f")) in state.liveKeys())
        assertTrue(routeKey(ShellSlot.detail(ShellTab.CHATS), threadA) in state.liveKeys())
    }

    @Test
    fun savedStateComesBackForTheSameSessionOnly() {
        val state = ShellState()
        state.open(Route.Topics("f"))
        state.open(threadB)
        state.open(viewer)
        state.selectTab(ShellTab.SEARCH)
        state.open(threadA)
        val saver = ShellState.saver("session-1")
        val saved = checkNotNull(with(saver) { AcceptAll.save(state) })

        val restored = checkNotNull(ShellState.restore("session-1", saved))
        assertEquals(ShellTab.SEARCH, restored.tab)
        assertEquals(listOf(Route.Chats, Route.Topics("f")), restored.chatsStack)
        assertEquals(threadB, restored.chatsDetail)
        assertEquals(threadA, restored.searchDetail)
        assertEquals(viewer, restored.viewer)

        // Another login must not reopen these chats.
        assertNull(ShellState.restore("session-2", saved))
    }

    @Test
    fun aDamagedSavedStateStartsAfresh() {
        val good = arrayListOf<Any>("s", "CHATS", arrayListOf(RouteCodec.encode(Route.Chats)), "", "",
            arrayListOf(RouteCodec.encode(Route.Settings)), "")
        assertNotNull(ShellState.restore("s", good))
        // Positive control above; each damaged copy below must be refused.
        assertNull(ShellState.restore("s", ArrayList(good).also { it[1] = "NOPE" }))
        assertNull(ShellState.restore("s", ArrayList(good).also { it[2] = arrayListOf("garbage") }))
        // A thread cannot sit in the list stack.
        assertNull(ShellState.restore("s", ArrayList(good).also {
            it[2] = arrayListOf(RouteCodec.encode(Route.Chats), RouteCodec.encode(threadA))
        }))
        assertNull(ShellState.restore("s", ArrayList(good).also { it[5] = arrayListOf(RouteCodec.encode(Route.Chats)) }))
        assertNull(ShellState.restore("s", good.dropLast(1)))
        assertNull(ShellState.restore("s", "not a list"))
    }
}

private object AcceptAll : SaverScope {
    override fun canBeSaved(value: Any) = true
}
