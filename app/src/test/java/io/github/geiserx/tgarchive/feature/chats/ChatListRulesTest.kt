package io.github.geiserx.tgarchive.feature.chats

import io.github.geiserx.tgarchive.api.model.Folder
import io.github.geiserx.tgarchive.ui.navigation.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatListRulesTest {
    @Test fun aForumOpensItsTopicsAndAnyOtherChatItsThread() {
        assertEquals(Route.Topics("f"), routeFor(chat("f", forum = true)))
        assertEquals(Route.Thread("c"), routeFor(chat("c")))
    }

    @Test fun aRowIsSelectedOnlyForTheSameThreadWithoutTopicOrAnchor() {
        val row = Route.Thread("c")
        assertTrue(row.isSameScreen(Route.Thread("c")))
        assertFalse(row.isSameScreen(null))
        assertFalse(row.isSameScreen(Route.Thread("d")))
        assertFalse(row.isSameScreen(Route.Thread("c", topicId = 3)))
        assertFalse(row.isSameScreen(Route.Thread("c", anchor = 9)))
    }

    @Test fun aFolderReadsAsItsEmoticonAndTitle() {
        assertEquals("💼 Work", folderLabel(Folder(1, "Work", "💼")))
        assertEquals("Work", folderLabel(Folder(1, "Work", " ")))
        assertEquals("💼", folderLabel(Folder(1, null, "💼")))
    }
}
