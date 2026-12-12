package io.github.geiserx.tgarchive.feature.media

import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.media.MediaTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewerTargetsTest {
    private fun item(id: Long, type: String = "photo") =
        MediaTarget("chat", id, MessageMedia(id = "${id}_$type", type = type, downloaded = true))

    @Test fun keepsTheViewableNeighboursInOrder() {
        val targets = ViewerTargets()
        val photo = item(2)
        targets.open(photo, listOf(item(1, "video"), item(5, "voice"), photo, item(3, "document"), item(4, "animation"), photo))
        val items = targets.items("chat", 2, "2_photo")!!
        assertEquals(listOf(1L, 2L, 4L), items.all.map { it.messageId })
        assertEquals(photo, items.selected)
    }

    @Test fun aSelectionOutsideTheNeighboursOpensAlone() {
        val targets = ViewerTargets()
        val photo = item(9)
        targets.open(photo, listOf(item(1)))
        assertEquals(listOf(photo), targets.items("chat", 9, "9_photo")!!.all)
    }

    @Test fun swipingMovesTheSelectionAndAnyItemFindsTheSet() {
        val targets = ViewerTargets()
        targets.open(item(1), listOf(item(1), item(2)))
        targets.select(item(2))
        assertEquals(2L, targets.items("chat", 1, "1_photo")!!.selected.messageId)
        targets.select(item(7))
        assertEquals(2L, targets.items("chat", 2, "2_photo")!!.selected.messageId)
    }

    @Test fun unknownRoutesAndClosedViewersFindNothing() {
        val targets = ViewerTargets()
        assertNull(targets.items("chat", 1, "1_photo"))
        targets.open(item(1))
        assertNull(targets.items("chat", 1, "other"))
        assertNull(targets.items("other", 1, "1_photo"))
        targets.close()
        assertNull(targets.items("chat", 1, "1_photo"))
    }
}
