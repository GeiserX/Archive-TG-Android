package io.github.geiserx.tgarchive.api

import io.github.geiserx.tgarchive.api.model.*
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class ArchiveDecoderTest {
    private fun fixture(version: String, name: String) =
        checkNotNull(javaClass.getResource("/fixtures/$version/$name.json")).readText()

    private inline fun <reified T> pair(name: String): T {
        val expected = ArchiveDecoder.decode<T>(fixture("v9", name))
        assertEquals(expected, ArchiveDecoder.decode<T>(fixture("v10", name)))
        return expected
    }

    @Test fun equivalentModelsAcrossServers() {
        assertEquals("connected", pair<Health>("health").database)
        assertTrue(pair<AuthCheck>("auth-check-signed-out").authRequired)
        assertEquals(true, pair<LoginResponse>("login").success)
        assertTrue(pair<LogoutResponse>("logout").success)
        assertEquals(1L, pair<ArchivedCount>("archived-count").count)
        assertEquals(6L, pair<FoldersResponse>("folders").folders.first().chatCount)
        assertTrue(pair<TopicsResponse>("topics").topics.single().isPinned)
        val chat = pair<ChatsPage>("chats").chats.single()
        assertEquals(1275L, chat.preview?.messageId)
        assertEquals(listOf(1L), chat.accounts)
        assertEquals(chat.ref, pair<SearchPage>("search").results.single().chat.ref)
        assertEquals(true, pair<ArchiveStats>("stats").showStats)

        val page = ArchiveDecoder.messages(fixture("v9", "messages"))
        assertEquals(page, ArchiveDecoder.messages(fixture("v10", "messages")))
        assertEquals(0, page.dropped)
        val (first, poll, point, venue, live) = page.messages
        assertEquals("009_voice", first.media?.id)
        assertEquals("Hi", first.media?.transcripts?.single()?.text)
        assertEquals(7000001L, first.reactions?.single()?.userIds?.single())
        assertEquals(1L, first.removedReactions?.single()?.countBefore)
        assertEquals("listener", first.reactionHistory?.single()?.source)
        assertEquals("9007199254740993", first.rawData?.entities?.single()?.documentId)
        assertEquals("9007199254740993", first.rawData?.groupedId)
        assertEquals(3L, first.rawData?.forwardOrigin?.messageId)
        assertEquals("News", first.rawData?.webpage?.title)
        assertEquals("🌻", first.rawData?.sticker?.emoji)
        assertEquals("Updated", first.snapshots?.preview?.payload?.title)
        assertEquals("Now", poll.rawData?.poll?.answers?.single()?.text)
        assertEquals(true, poll.snapshots?.poll?.payload?.results?.results?.single()?.correct)
        assertNotNull(point.rawData?.geo?.lat)
        assertEquals("0007", venue.rawData?.venue?.venueId)
        assertNotNull(live.rawData?.geoLive?.earlier?.single()?.at)
        assertEquals(42L, page.messages.last().rawData?.contact?.userId)
    }

    @Test fun mixedEditHideKeepsAllFourRowsAndTheDifferenceBetweenFalseAndAbsent() {
        val page = ArchiveDecoder.messages("""[
            {"id":4,"date":0,"edit_hide":true,"is_outgoing":-7},
            {"id":3,"date":0,"edit_hide":1,"is_pinned":" TrUe "},
            {"id":2,"date":0,"edit_hide":null,"is_deleted":null},
            {"id":1,"date":0,"unknown":{}}
        ]""")
        assertEquals(0, page.dropped)
        assertEquals(listOf(true, true, null, null), page.messages.map { it.editHide })
        assertTrue(page.messages.first().isOutgoing)
        assertTrue(page.messages[1].isPinned)
        assertFalse(page.messages[2].isDeleted)
        for (value in listOf("false", "0", "\"0\"", "\"false\"")) {
            assertEquals(false, ArchiveDecoder.decode<Message>("""{"id":1,"date":0,"edit_hide":$value}""").editHide)
        }
    }

    @Test fun badAccessFlagsCannotGrantAccess() {
        val auth = ArchiveDecoder.decode<AuthCheck>(
            """{"authenticated":"1","auth_required":"0","no_download":" TRUE "}"""
        )
        assertEquals(true, auth.noDownload)
        assertTrue(auth.authenticated)
        assertFalse(auth.authRequired)
        listOf("{}", """{"authenticated":null,"auth_required":true}""",
            """{"authenticated":true,"auth_required":false,"no_download":2}""",
            """{"authenticated":true,"auth_required":false,"no_download":"private"}"""
        ).forEach { input ->
            val error = assertThrows(ArchiveException::class.java) { ArchiveDecoder.decode<AuthCheck>(input) }
            assertEquals(ApiError.Decoding, error.error)
            assertFalse(error.toString().contains("private"))
            assertNull(error.cause)
        }
    }

    @Test fun utcFractionsOffsetsAndEpochsAreExact() {
        fun date(value: String) = ArchiveDecoder.decode<Message>("""{"id":1,"date":$value}""").date
        listOf("1970-01-01 00:00", "1970-01-01T00:00:00z", "1970-01-01T01:00+0100",
            "1969-12-31T19:00:00-05:00").forEach { assertEquals(Instant.EPOCH, date("\"$it\"")) }
        assertEquals(Instant.ofEpochSecond(-1, 900000000), date("-0.1"))
        assertEquals(Instant.ofEpochMilli(100000000000), date("100000000000"))
        assertEquals(Instant.ofEpochMilli(-100000000000), date("-100000000000"))
        assertEquals(date("\"1970-01-01T00:00:01.123456789\""), date("1.123456789"))
    }

    @Test fun invalidChildrenAreIsolatedAndInvalidRowsCountTowardsPaging() {
        val page = ArchiveDecoder.messages("""[
            {"id":"9007199254740993","date":1,"text":"  keep  ","edit_date":"bad",
             "raw_data":{"entities":[{},{"type":"bold","offset":0,"length":"1"}],"geo":[]},
             "reactions":[42,{"emoji":"!","count":1}],"snapshots":{"poll":[],"preview":{"count":1}},
             "media":{"id":9007199254740993,"type":"future","transcripts":[false,{"text":"ok"}]}},
            {"id":1.5,"date":1},{"id":"9223372036854775808","date":1},{"id":1,"date":"bad"},
            null
        ]""")
        assertEquals(4, page.dropped)
        val row = page.messages.single()
        assertEquals(9007199254740993L, row.id)
        assertEquals("  keep  ", row.text)
        assertNull(row.editDate)
        assertNull(row.rawData?.geo)
        assertEquals(1, row.rawData?.entities?.single()?.length)
        assertEquals("!", row.reactions?.single()?.emoji)
        assertNull(row.snapshots?.poll)
        assertEquals(1L, row.snapshots?.preview?.count)
        assertEquals("9007199254740993", row.media?.id)
        assertEquals("future", row.media?.type)
        assertEquals("ok", row.media?.transcripts?.single()?.text)
        assertThrows(ArchiveException::class.java) { ArchiveDecoder.messages("{}") }
        assertNull(ArchiveDecoder.decode<Chat>("""{"ref":2,"preview":{}}""").preview)
    }

    @Test fun badPollAndLocationEntriesKeepTheirSiblings() {
        val raw = ArchiveDecoder.decode<Message>("""{"id":1,"date":0,"raw_data":{
            "poll":{"question":"Q","answers":[false,{"text":"A"}],"results":[]},
            "geo_live":{"lat":1,"long":2,"earlier":[false,{"lat":3,"long":4}]}}}""").rawData
        assertEquals("Q", raw?.poll?.question)
        assertEquals("A", raw?.poll?.answers?.single()?.text)
        assertNull(raw?.poll?.results)
        assertEquals(2.0, raw?.geoLive?.long)
        assertEquals(3.0, raw?.geoLive?.earlier?.single()?.lat)
        val results = ArchiveDecoder.decode<Message>("""{"id":1,"date":0,"raw_data":{"poll":{"question":"Q",
            "results":{"total_voters":2,"results":[7,{"option":"0","voters":2}]}}}}""").rawData?.poll?.results
        assertEquals(2L, results?.totalVoters)
        assertEquals(2L, results?.results?.single()?.voters)
    }

    @Test fun aMalformedAttachmentFieldKeepsTheMessageAndMakesTheAttachmentUnavailable() {
        val page = ArchiveDecoder.messages("""[
            {"id":1,"date":1,"text":"keep","sender_name":"Ann","reply_to_msg_id":7,
             "media":{"id":"k1","type":"photo","downloaded":true,"width":"wide","file_name":"a.jpg"}},
            {"id":2,"date":1,"text":"also","media":{"id":"k2","type":"video","downloaded":true,"duration":"long"}},
            {"id":3,"date":1,"text":"flag","media":{"id":"k3","type":"document","downloaded":"maybe"}},
            {"id":4,"date":1,"text":"junk","media":[]},
            {"id":5,"date":1,"text":"restricted","media":{"id":"k5","type":"photo","downloaded":true,"no_download":"maybe"}},
            {"id":6,"date":1,"text":"poll","media":{"type":7,"width":"wide"},"raw_data":{"poll":{"question":"Q"}}}
        ]""")
        assertEquals(0, page.dropped)
        val (photo, video, document, junk, restricted) = page.messages
        val poll = page.messages[5]
        assertEquals("keep", photo.text)
        assertEquals("Ann", photo.senderName)
        assertEquals(7L, photo.replyToMsgId)
        // The kind still shows; nothing the row says about its file is trusted.
        assertEquals("photo", photo.media?.type)
        assertEquals("a.jpg", photo.media?.fileName)
        assertNull(photo.media?.id)
        assertFalse(photo.media!!.downloaded)
        assertEquals("video", video.media?.type)
        assertFalse(video.media!!.downloaded)
        assertEquals("document", document.media?.type)
        assertNull(document.media?.id)
        assertEquals("junk", junk.text)
        assertNull(junk.media)
        // A bad no_download must never enable a file action (docs/API.md).
        assertEquals("restricted", restricted.text)
        assertNull(restricted.media?.id)
        assertFalse(restricted.media!!.downloaded)
        // Nothing usable left: no attachment, so the raw_data card shows, as on iOS.
        assertNull(poll.media)
        assertEquals("Q", poll.rawData?.poll?.question)
    }
}
