package io.github.geiserx.tgarchive.feature.thread

import io.github.geiserx.tgarchive.api.ArchiveDecoder
import io.github.geiserx.tgarchive.api.model.*
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class MessageContentTest {
    private val message = Message(1, Instant.EPOCH, text = "caption", rawData = RawData(contact = Contact()))

    @Test fun mediaOverridesRawData() {
        val expected = mapOf(
            "photo" to MessageContent.Photo::class,
            "video" to MessageContent.Video::class,
            "animation" to MessageContent.Animation::class,
            "video_note" to MessageContent.VideoNote::class,
            "voice" to MessageContent.Voice::class,
            "audio" to MessageContent.Audio::class,
            "document" to MessageContent.Document::class,
            "sticker" to MessageContent.Sticker::class,
            "contact" to MessageContent.ContactCard::class,
            "poll" to MessageContent.PollCard::class,
            "webpage" to MessageContent.None::class,
        )
        for ((kind, type) in expected) {
            assertEquals(kind, type, message.copy(media = MessageMedia(type = kind)).content()::class)
        }
        for (kind in listOf("geo", "venue", "geo_live")) {
            val media = MessageMedia(type = kind)
            assertEquals(MessageContent.Location(kind, message.rawData, media), message.copy(media = media).content())
        }
        for (kind in listOf("dice", "game", "invoice", "story", "giveaway", "giveaway_results", "future")) {
            assertEquals(MessageContent.Unsupported(kind), message.copy(media = MessageMedia(type = kind)).content())
        }
        assertEquals(MessageContent.None, message.copy(rawData = null).content())
    }

    @Test fun bothWireVersionsKeepStructuredMessagesWithoutFiles() {
        for (version in listOf("v9", "v10")) {
            val json = checkNotNull(javaClass.getResource("/fixtures/$version/messages.json")).readText()
            val messages = ArchiveDecoder.messages(json).messages.associateBy(Message::id)
            assertTrue(messages.getValue(29).content() is MessageContent.Voice)
            assertNotNull((messages.getValue(28).content() as MessageContent.PollCard).poll)
            assertEquals(listOf("geo", "venue", "geo_live"), listOf(27L, 26L, 25L).map {
                (messages.getValue(it).content() as MessageContent.Location).kind
            })
            assertNotNull((messages.getValue(24).content() as MessageContent.ContactCard).contact)
        }
    }

    @Test fun resultOnlySnapshotKeepsOriginalQuestion() {
        val raw = Poll(question = "?", answers = listOf(PollAnswer("A")), closed = true)
        val update = Poll(results = PollResults(3), closed = false)
        val poll = message.copy(rawData = RawData(poll = raw), snapshots = Snapshots(poll = Snapshot(update)))
        assertEquals(MessageContent.PollCard(raw.copy(results = update.results, closed = false)), poll.content())
        assertEquals(MessageContent.PollCard(update), poll.copy(rawData = null).content())
    }
}
