package io.github.geiserx.tgarchive.ui.shared

import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.ArchiveDecoder
import io.github.geiserx.tgarchive.api.model.Chat
import io.github.geiserx.tgarchive.api.model.ChatsPage
import io.github.geiserx.tgarchive.api.model.Preview
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewTextTest {
    private fun preview(
        text: String? = null,
        sender: String? = null,
        kind: String?,
        outgoing: Boolean = false,
        action: String? = null,
        actionTitle: String? = null,
    ) = Preview(7, Instant.parse("2026-10-07T13:48:00Z"), text, sender, kind, outgoing, action, actionTitle)

    private fun line(preview: Preview) = checkNotNull(PreviewLine.of(preview))

    @Test fun aGroupMessageShowsItsSenderAndTextWithoutAGlyph() {
        assertEquals(
            PreviewLine(Words.Verbatim("Esme"), null, null, Words.Verbatim("Perfect, save me a seat")),
            line(preview(text = "Perfect, save me a seat", sender = "Esme", kind = "text")),
        )
    }

    @Test fun theOwnersMessageReadsAsTheLocalizedYouOnlyWhenOutgoing() {
        assertEquals(Words.Res(R.string.preview_you), line(preview("On it.", "You", "text", outgoing = true)).sender)
        // Someone really called "You" in an incoming row keeps the name.
        assertEquals(Words.Verbatim("You"), line(preview("Hi", "You", "text")).sender)
        assertNull(line(preview("Hi", "  ", "text")).sender)
    }

    @Test fun aMediaKindWithoutTextIsAGlyphAndALabel() {
        assertEquals(
            PreviewLine(null, R.drawable.ic_kind_voice, R.string.preview_kind_voice, Words.Res(R.string.preview_kind_voice)),
            line(preview(kind = "voice")),
        )
        val place = line(preview(text = "   ", kind = "geo"))
        assertEquals(R.drawable.ic_kind_location, place.icon)
        assertEquals(Words.Res(R.string.preview_kind_location), place.text)
    }

    @Test fun aCaptionedVideoAndAPollKeepTheirTextAndGetTheGlyph() {
        assertEquals(
            PreviewLine(null, R.drawable.ic_kind_video, R.string.preview_kind_video, Words.Verbatim("The clip from the ferry")),
            line(preview(text = "The clip from the ferry", kind = "video")),
        )
        val poll = line(preview(text = "Which book?", sender = "Noor", kind = "poll"))
        assertEquals(Words.Verbatim("Noor"), poll.sender)
        assertEquals(R.drawable.ic_kind_poll, poll.icon)
        assertEquals(Words.Verbatim("Which book?"), poll.text)
    }

    @Test fun everyDocumentedKindHasAGlyphAndALabelAndTextKindsHaveNone() {
        assertEquals(21, MediaKindLabel.KNOWN_KINDS.size)
        for (kind in MediaKindLabel.KNOWN_KINDS) assertNotNull("no label for $kind", MediaKindLabel.of(kind))
        // Distinct labels except the documented pairs that share one.
        val titles = MediaKindLabel.KNOWN_KINDS.mapNotNull { MediaKindLabel.of(it)?.title }.toSet()
        assertEquals(20, titles.size)
        assertNull(MediaKindLabel.of("text"))
        assertNull(MediaKindLabel.of("message"))
        assertNull(MediaKindLabel.of("hologram"))
        assertNull(MediaKindLabel.of(null))
    }

    @Test fun aMessageWithNoTextOrMediaOrOfAnUnknownKindReadsAsMessage() {
        assertEquals(
            PreviewLine(null, null, null, Words.Res(R.string.preview_kind_message)),
            line(preview(kind = "message")),
        )
        assertEquals(Words.Res(R.string.preview_kind_message), line(preview(kind = null)).text)
        assertEquals(Words.Res(R.string.preview_kind_message), line(preview(kind = "hologram")).text)
    }

    @Test fun aServiceRowWithAStoredSentenceShowsItWithNoSender() {
        assertEquals(
            PreviewLine(null, ServiceText.ICON, R.string.chat_service, Words.Verbatim("Esme joined the group"), isService = true),
            line(preview(text = "Esme joined the group", sender = "Esme", kind = "service")),
        )
    }

    @Test fun anOldServiceRowIsWordedFromActionAndTitle() {
        val renamed = line(preview(kind = "service", action = "chat_edit_title", actionTitle = "Trail crew"))
        assertTrue(renamed.isService)
        assertEquals(Words.Res(R.string.service_edit_title, listOf("Trail crew")), renamed.text)
        val byActor = line(preview(kind = "service", sender = "Esme", action = "chat_create", actionTitle = "Hikers"))
        assertEquals(Words.Res(R.string.service_chat_create_actor, listOf("Esme", "Hikers")), byActor.text)
        assertNull(byActor.sender)
        val unmapped = line(preview(kind = "service", action = "chat_migrate_to"))
        assertEquals(PreviewLine(null, ServiceText.ICON, R.string.chat_service, Words.Verbatim(""), isService = true), unmapped)
    }

    @Test fun everyServerActionIsWordedWithAndWithoutTheActor() {
        for (action in ServiceText.KNOWN_ACTIONS) for (actor in listOf("Esme", null)) for (title in listOf("Hikers", null)) {
            val sentence = ServiceText.sentence(action, title, actor)
            assertNotNull("$action $actor $title", sentence)
            // Every argument a string asks for is supplied: one per name it shows.
            assertTrue(sentence!!.args.all { it.isNotBlank() })
        }
        // The affected user is not stored, so these never name anyone.
        assertEquals(Words.Res(R.string.service_add_user), ServiceText.sentence("chat_add_user", null, "Esme"))
        assertEquals(Words.Res(R.string.service_delete_user), ServiceText.sentence("chat_delete_user", "x", "Esme"))
        assertEquals(Words.Res(R.string.service_edit_title_unknown), ServiceText.sentence("chat_edit_title", " ", null))
        assertNull(ServiceText.sentence("chat_migrate_to", null, "Esme"))
        assertNull(ServiceText.sentence(null, null, null))
    }

    @Test fun noPreviewNoLine() {
        assertNull(PreviewLine.of(null))
    }

    @Test fun theDemoFixtureRowGetsANonEmptyLine() {
        val body = checkNotNull(javaClass.getResource("/fixtures/v9/chats.json")).readText()
        val page = ArchiveDecoder.decode<ChatsPage>(body)
        for (chat in page.chats) {
            val text = checkNotNull(PreviewLine.of(chat.preview), { "no preview for ${chat.ref}" }).text
            assertFalse(text is Words.Verbatim && text.text.isEmpty())
        }
    }
}

class ChatTitleTest {
    private fun chat(json: String) = ArchiveDecoder.decode<Chat>("""{"ref": "a", "type": "private"$json}""")

    @Test fun titleThenNamesThenUsernameThenDeletedAccount() {
        assertEquals(Words.Verbatim("Book Club"), ChatTitle.make("Book Club", "x", null, "y"))
        assertEquals(Words.Verbatim("Juniper Vale"), ChatTitle.make(null, "Juniper", "Vale", "jv"))
        assertEquals(Words.Verbatim("Juniper"), ChatTitle.make(" ", "Juniper", null, null))
        assertEquals(Words.Verbatim("Vale"), ChatTitle.make(null, "", "Vale", null))
        assertEquals(Words.Verbatim("@orsonquill"), ChatTitle.make(null, null, null, "orsonquill"))
        assertEquals(Words.Res(R.string.chat_deleted_account), ChatTitle.make(null, null, null, null))
    }

    @Test fun aDeletedAccountKeepsItsNameWithAMarkerAndWithNoNameReadsDeletedAccount() {
        val gone = """, "account_deleted_at": "2026-09-24T09:30:00""""
        val kept = chat(""", "first_name": "Wren", "last_name": "Oakhollow"$gone""")
        assertEquals(Words.Verbatim("Wren Oakhollow"), kept.displayTitle)
        assertTrue(kept.showsDeletedAccountMarker)
        val byUsername = chat(""", "username": "wren_oak"$gone""")
        assertEquals(Words.Verbatim("@wren_oak"), byUsername.displayTitle)
        assertTrue(byUsername.showsDeletedAccountMarker)
        for (fields in listOf(gone, "")) {
            val nameless = chat(fields)
            assertEquals(Words.Res(R.string.chat_deleted_account), nameless.displayTitle)
            assertFalse(nameless.showsDeletedAccountMarker)
        }
        assertFalse(chat(""", "first_name": "Wren", "account_deleted_at": null""").showsDeletedAccountMarker)
        assertFalse(chat(""", "first_name": "Wren"""").showsDeletedAccountMarker)
    }
}

class AvatarTest {
    @Test fun initialsTakeTheFirstLetterOfTheFirstTwoWords() {
        assertEquals("WH", AvatarInitials.of("Weekend Hikers"))
        assertEquals("HT", AvatarInitials.of("harbor town weekly"))
        assertEquals("O", AvatarInitials.of("@orsonquill"))
        assertEquals("?", AvatarInitials.of("  "))
        assertEquals("?", AvatarInitials.of(""))
        assertEquals("ÉO", AvatarInitials.of("élodie  ortiz"))
        // A whole emoji, never half a surrogate pair.
        assertEquals("🌲T", AvatarInitials.of("🌲 trail"))
    }

    @Test fun theColourIsFixedPerRefAndMatchesIos() {
        assertEquals(AvatarPalette.index("C9uWzfb7MCkzaP28_9kOKA"), AvatarPalette.index("C9uWzfb7MCkzaP28_9kOKA"))
        // FNV-1a of "a" is 0xE40C292C; with eight colours that is index 4, as the iOS test pins.
        assertEquals((0xE40C292CL % 8).toInt(), AvatarPalette.index("a"))
        val spread = listOf("a", "b", "c", "d", "e", "f", "g", "h").map(AvatarPalette::index).toSet()
        assertTrue(spread.size > 1)
        // Non-ASCII refs hash their UTF-8 bytes, not UTF-16 units.
        assertTrue(AvatarPalette.index("ñ") in 0 until AvatarPalette.SIZE)
    }
}
