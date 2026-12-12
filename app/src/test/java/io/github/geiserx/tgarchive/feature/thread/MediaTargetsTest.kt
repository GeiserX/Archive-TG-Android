package io.github.geiserx.tgarchive.feature.thread

import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.media.MediaTarget
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaTargetsTest {
    @Test fun theViewerGetsEveryLoadedMediaItemInThreadOrder() {
        val photo = MessageMedia("1_photo", type = "photo", downloaded = true)
        val video = MessageMedia("3_video", type = "video", downloaded = true)
        val messages = listOf(
            Message(1, Instant.EPOCH, media = photo),
            Message(2, Instant.EPOCH, text = "no media"),
            Message(3, Instant.EPOCH, media = video),
        )
        assertEquals(
            listOf(MediaTarget("chat", 1, photo), MediaTarget("chat", 3, video)),
            messages.mediaTargets("chat"),
        )
    }
}
