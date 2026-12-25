package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.api.*
import io.github.geiserx.tgarchive.api.model.*
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.ui.navigation.Route
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.time.Instant
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * What the reader looks at stays where it was when a slow page brings rows
 * above it: the message a thread is opened at, or the middle row after a scroll.
 * The IDs run topic by topic while the dates mix, as in a forum, so the page
 * after the target by ID holds rows from before it.
 */
class HeldTargetTest {
    @get:Rule val compose = createComposeRule()
    private val repo = DatedThread()
    private val session = Session(7, repo, null, null, Role.VIEWER, false, true)
    private val playback = FakePlayback()

    private fun render(anchor: Long?, topic: Long? = null) = compose.setContent {
        TGArchiveTheme(darkTheme = true, dynamicColor = false) {
            Box(Modifier.size(340.dp, 520.dp)) {
                ThreadScreen(
                    session, Route.Thread("chat", topicId = topic, anchor = anchor), {}, null, {}, playback,
                )
            }
        }
    }

    private fun shown(id: Long) = compose.onAllNodesWithTag("message.$id").fetchSemanticsNodes().isNotEmpty()

    /** Where the bubble ends: a day header can come or go above it. */
    private fun bottom(id: Long): Dp = compose.onNodeWithTag("message.$id").getUnclippedBoundsInRoot().bottom

    private fun assertHeldWhile(id: Long, gate: CompletableDeferred<Unit>) {
        compose.waitUntil(5_000) { shown(id) && repo.waiting }
        compose.waitForIdle()
        compose.onNodeWithTag("message.$id").assertIsDisplayed()
        val before = bottom(id)
        gate.complete(Unit)
        compose.waitUntil(5_000) { !repo.waiting }
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
        compose.onNodeWithTag("message.$id").assertIsDisplayed()
        val after = bottom(id)
        assertTrue("the target moved from $before to $after", abs(before.value - after.value) <= 2f)
    }

    /** The page did arrive: its last older row is the one right above the target. */
    private fun assertNewRowStandsAbove() {
        compose.onNodeWithTag("message.130").assertIsDisplayed()
        assertTrue(bottom(130) < bottom(100))
    }

    /** Rows 101 to 150 are newer by ID. The ones up to 130 are older by date. */
    private fun mixed(unit: Long = 1, topic: Long? = null, change: (Message) -> Message = { it }) {
        repo.all = (1L..150L).map { id ->
            val date = when (id) {
                51L -> 1010L
                52L -> 1020L
                in 101L..150L -> 705 + (id - 101) * 10
                else -> id * 10
            }
            change(Message(id, Instant.ofEpochSecond(date * unit), text = "Row $id", senderName = "A", replyToTopId = topic))
        }
    }

    private fun slowNewer() = CompletableDeferred<Unit>().also { repo.newer = it }

    @Test fun aSlowNewerPageWithOlderDatesDoesNotPushTheHitAway() {
        mixed()
        val gate = slowNewer()
        render(anchor = 100)
        assertHeldWhile(100, gate)
        assertNewRowStandsAbove()
    }

    @Test fun theHitStaysWhenItsDayHeaderMovesToANewRow() {
        // 15 hours between rows: 100 starts a day, until 130 comes in on the same day.
        mixed(unit = 5_400)
        val gate = slowNewer()
        render(anchor = 100)
        assertHeldWhile(100, gate)
        assertNewRowStandsAbove()
    }

    @Test fun theHitStaysBesideATallMessageAndAnAlbum() {
        mixed { message ->
            when (message.id) {
                99L -> message.copy(text = (1..40).joinToString("\n") { "Line $it" })
                in 128L..130L -> message.copy(
                    // One moment, so nothing stands between the pictures.
                    date = Instant.ofEpochSecond(995), text = null, rawData = RawData(groupedId = "g"),
                    media = MessageMedia("m${message.id}", type = "photo", downloaded = true, width = 600, height = 1200),
                )
                else -> message
            }
        }
        val gate = slowNewer()
        render(anchor = 100)
        assertHeldWhile(100, gate)
        assertNewRowStandsAbove()
    }

    @Test fun theHitStaysInATopic() {
        mixed(topic = 8)
        // Another topic's rows, which must not come in at all.
        repo.all += (151L..160L).map { Message(it, Instant.ofEpochSecond(996), text = "Other", senderName = "A", replyToTopId = 9) }
        val gate = slowNewer()
        render(anchor = 100, topic = 8)
        assertHeldWhile(100, gate)
        assertNewRowStandsAbove()
        assertTrue("only the topic's rows", compose.onAllNodesWithText("Other").fetchSemanticsNodes().isEmpty())
    }

    @Test fun aSlowOlderPageDoesNotMoveAHitAtTheTop() {
        // By date the hit is the first row of its page. It loses its day header when the older page comes.
        repo.all = (1L..100L).map { id ->
            val date = when {
                id <= 50 -> id * 10
                id == 100L -> 995L
                else -> 1_000 + id * 10
            }
            Message(id, Instant.ofEpochSecond(date), text = "Row $id", senderName = "A")
        }
        val gate = CompletableDeferred<Unit>().also { repo.older = it }
        render(anchor = 100)
        assertHeldWhile(100, gate)
        compose.onNodeWithTag("thread.list").performScrollToKey(50L)
        compose.onNodeWithTag("message.50").assertIsDisplayed()
    }

    @Test fun afterAScrollTheRowInTheMiddleStays() {
        mixed()
        val gate = slowNewer()
        render(anchor = 100)
        compose.waitUntil(5_000) { shown(100) && repo.waiting }
        compose.waitForIdle()
        // Slow and without a fling: the list rests when the page comes.
        compose.onNodeWithTag("thread.list").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, 12.dp.toPx())) }
            repeat(3) { advanceEventTime(100); move() }
            up()
        }
        compose.waitForIdle()
        val middle = compose.onNodeWithTag("thread.list").getUnclippedBoundsInRoot().let { (it.top + it.bottom) / 2 }
        val row = (53L..100L).last { shown(it) && compose.onNodeWithTag("message.$it").getUnclippedBoundsInRoot().top <= middle }
        assertHeldWhile(row, gate)
    }

    @Test fun aReplyTargetStaysToo() {
        mixed()
        repo.all += (151L..200L).map { id ->
            Message(
                id, Instant.ofEpochSecond(id * 100), text = "Row $id", senderName = "A",
                replyToMsgId = 100L.takeIf { id == 200L }, replyToText = "Row 100".takeIf { id == 200L },
            )
        }
        render(anchor = null)
        compose.waitUntil(5_000) { shown(200) }
        val gate = slowNewer()
        compose.onNodeWithTag("reply.100").performClick()
        assertHeldWhile(100, gate)
        assertNewRowStandsAbove()
    }
}

/** Answers from a list as the server does: by date, except the two cursors that go by ID. */
private class DatedThread : ArchiveRepository {
    @Volatile var all = emptyList<Message>()
    @Volatile var older: CompletableDeferred<Unit>? = null
    @Volatile var newer: CompletableDeferred<Unit>? = null

    /** A page stands at its gate. */
    @Volatile var waiting = false

    override suspend fun chat(ref: String) = Chat(ref, "supergroup", title = "Group")

    override suspend fun messages(ref: String, limit: Int, cursor: Cursor, topicId: Long?): MessagePage {
        val gate = when (cursor) {
            is Cursor.Before -> older
            is Cursor.After -> newer
            else -> null
        }
        if (gate != null) {
            waiting = true
            gate.await()
            waiting = false
        }
        val rows = all.filter { topicId == null || (it.replyToTopId ?: 1L) == topicId }
        val newest = rows.sortedWith(compareByDescending(Message::date).thenByDescending(Message::id))
        val page = when (cursor) {
            Cursor.Newest -> newest
            is Cursor.Before -> newest.filter { it.date < cursor.date || it.date == cursor.date && it.id < cursor.id }
            is Cursor.BeforeId -> rows.filter { it.id < cursor.id }.sortedByDescending(Message::id)
            is Cursor.After -> rows.filter { it.id > cursor.id }.sortedBy(Message::id)
        }
        return MessagePage(page.take(limit), 0)
    }

    override suspend fun chats(limit: Int, offset: Int, search: String?, archived: Boolean?, folderId: Long?) = error("unused")
    override suspend fun folders() = error("unused")
    override suspend fun archivedCount() = error("unused")
    override suspend fun topics(ref: String) = emptyList<Topic>()
    override suspend fun search(query: String, limit: Int, offset: Int) = error("unused")
    override suspend fun stats() = error("unused")
    override fun source(request: MediaRequest) = MediaSource.Missing
}
