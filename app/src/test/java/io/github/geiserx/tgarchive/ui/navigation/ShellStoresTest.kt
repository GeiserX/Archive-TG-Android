package io.github.geiserx.tgarchive.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ShellStoresTest {
    @Test fun theOldShellsDisposalKeepsTheNewLoginsStores() {
        val stores = ShellStores()
        stores.storeFor("old", "chats")
        // The new login composes first; the old shell's onDispose runs after.
        val fresh = stores.storeFor("new", "chats")
        stores.clearFor("old")
        assertEquals(setOf("chats"), stores.keys())
        assertSame(fresh, stores.storeFor("new", "chats"))
        stores.clearFor("new")
        assertEquals(emptySet<String>(), stores.keys())
    }
}
