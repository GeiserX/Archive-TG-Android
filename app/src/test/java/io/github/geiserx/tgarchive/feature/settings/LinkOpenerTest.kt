package io.github.geiserx.tgarchive.feature.settings

import androidx.compose.ui.platform.UriHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkOpenerTest {
    private fun handler(failure: RuntimeException? = null, opened: MutableList<String> = mutableListOf()) =
        object : UriHandler {
            override fun openUri(uri: String) {
                failure?.let { throw it }
                opened += uri
            }
        }

    @Test fun anOpenedLinkReportsSuccess() {
        val opened = mutableListOf<String>()
        assertTrue(openLink(handler(opened = opened), SettingsLinks.SOURCE))
        assertEquals(listOf(SettingsLinks.SOURCE), opened)
    }

    @Test fun noBrowserReportsFailureInsteadOfCrashing() {
        // Compose's Android handler turns a missing activity into IllegalArgumentException.
        assertFalse(openLink(handler(IllegalArgumentException("no activity")), SettingsLinks.PRIVACY))
        assertFalse(openLink(handler(SecurityException("blocked")), SettingsLinks.PRIVACY))
    }
}
