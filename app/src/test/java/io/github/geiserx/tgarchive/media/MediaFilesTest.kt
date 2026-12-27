package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.api.HttpArchiveApi
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.ServerAddress
import io.github.geiserx.tgarchive.session.Session
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MediaFilesTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer().apply { start() }
    private val api by lazy { HttpArchiveApi(ServerAddress.parse(server.url("/archive").toString()), folder.newFolder()) }
    private val root by lazy { File(folder.root, "media-files") }
    private val assets = mutableMapOf<String, ByteArray>()
    private val files by lazy {
        MediaFiles(root, { path -> ByteArrayInputStream(assets[path] ?: throw FileNotFoundException(path)) },
            { if (it == "pdf") "application/pdf" else null }, Dispatchers.IO)
    }

    @After fun close() = server.close()

    private fun remote(generation: Long = 5, noDownload: Boolean = false) =
        Session(generation, api, "archive.test", "reader", Role.VIEWER, noDownload, isDemo = false)

    private val document = MediaTarget("chat/1", 3,
        media(id = "3_document", type = "document", fileName = "1700000000_../report.pdf", mimeType = null))

    private suspend fun failure(block: suspend () -> Unit): FileFailure? = try {
        block()
        null
    } catch (e: MediaFileException) {
        e.failure
    }

    @Test fun stagesTheOriginalUnderGeneratedDirectories() = runBlocking {
        server.enqueue(MockResponse(200, headersOf("ETag", "\"v1\""), "PDF bytes"))
        val session = remote()
        val staged = files.stage(session, document) { session }
        assertEquals("/archive/media/chat%2F1/3_document", server.takeRequest(3, TimeUnit.SECONDS)!!.url.encodedPath)
        assertEquals("report.pdf", staged.file.name)
        assertEquals("application/pdf", staged.mimeType)
        assertEquals("report.pdf", staged.displayName)
        assertEquals("PDF bytes", staged.file.readText())
        assertTrue(staged.file.canonicalPath.startsWith(files.folder(5).canonicalPath))
        assertEquals(listOf("report.pdf"), staged.file.parentFile!!.list()!!.toList())
    }

    @Test fun r3AFileOfAnEarlierProcessNeverStandsInTheFolderOfANewSession() {
        val another = MediaFiles(root, { throw FileNotFoundException(it) }, { null }, Dispatchers.IO, live = { null })
        assertNotEquals(files.folder(5), another.folder(5))
    }

    @Test fun aSecondStageRevalidatesAndReplacesTheCopy() = runBlocking {
        server.enqueue(MockResponse(200, headersOf("ETag", "\"v1\""), "first"))
        server.enqueue(MockResponse(304, headersOf("ETag", "\"v1\""), ""))
        val session = remote()
        files.stage(session, document) { session }
        server.takeRequest(3, TimeUnit.SECONDS)
        val again = files.stage(session, document) { session }
        assertEquals("\"v1\"", server.takeRequest(3, TimeUnit.SECONDS)!!.headers["If-None-Match"])
        assertEquals("first", again.file.readText())
    }

    @Test fun aSaveAfterEveryConnectionDiedWorksAtTheFirstTry() = runBlocking {
        val bytes = ByteArray(300_000) { (it * 31).toByte() }
        val together = CountDownLatch(5)
        val dying = java.util.concurrent.atomic.AtomicBoolean(true)
        server.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest): MockResponse {
                if (!dying.get()) return MockResponse.Builder().body(Buffer().write(bytes)).build()
                together.countDown()
                together.await(10, TimeUnit.SECONDS)
                return MockResponse.Builder().body("old").onResponseEnd(mockwebserver3.SocketEffect.ShutdownConnection).build()
            }
        }
        val session = remote()
        // Five downloads at once leave five connections, which the server closes while the picker is open.
        List(5) { n -> async(Dispatchers.IO) { files.stage(session, document.copy(messageId = n + 10L), own = true) { session } } }.forEach { it.await() }
        delay(200)
        assertEquals(5, api.client.connectionPool.idleConnectionCount())
        dying.set(false)
        val saved = ByteArrayOutputStream()
        files.export(PendingSave(session.generation, document), { session }, { saved }, {})
        assertArrayEquals(bytes, saved.toByteArray())
    }

    @Test fun serverAnswersBecomeReasonsAndLeaveNoFile() = runBlocking {
        val session = remote()
        for ((code, expected) in listOf(403 to FileFailure.DOWNLOADS_OFF, 404 to FileFailure.MISSING,
            401 to FileFailure.SESSION_ENDED, 503 to FileFailure.FAILED)) {
            server.enqueue(MockResponse(code, headersOf(), "no"))
            assertEquals(expected, failure { files.stage(session, document) { session } })
        }
        assertTrue(root.walk().none { it.isFile })
    }

    @Test fun restrictedItemsAreRefusedWithoutARequest() = runBlocking {
        val blocked = remote(noDownload = true)
        assertEquals(FileFailure.DOWNLOADS_OFF, failure { files.stage(blocked, document) { blocked } })
        val session = remote()
        val forbidden = document.copy(media = document.media.copy(noDownload = true))
        assertEquals(FileFailure.DOWNLOADS_OFF, failure { files.stage(session, forbidden) { session } })
        assertEquals(0, server.requestCount)
    }

    @Test fun anEndedOrChangedSessionGetsNothing() = runBlocking {
        val session = remote()
        assertEquals(FileFailure.SESSION_ENDED, failure { files.stage(session, document) { null } })
        assertEquals(FileFailure.SESSION_ENDED, failure { files.stage(session, document) { remote(generation = 6) } })
        assertEquals(0, server.requestCount)
        // Downloads turned off while the file was on its way: the copy is dropped.
        server.enqueue(MockResponse(200, headersOf(), "late"))
        var checks = 0
        val result = failure { files.stage(session, document) { if (++checks == 1) session else remote(noDownload = true) } }
        assertEquals(FileFailure.DOWNLOADS_OFF, result)
        assertTrue(root.walk().none { it.isFile })
    }

    @Test fun cancellingRemovesThePartialFile() = runBlocking {
        val body = Buffer().write(ByteArray(256 * 1024))
        server.enqueue(MockResponse.Builder().code(200).body(body).throttleBody(16 * 1024, 1, TimeUnit.SECONDS).build())
        val session = remote()
        val started = CompletableDeferred<Unit>()
        val job = async(Dispatchers.IO) {
            started.complete(Unit)
            files.stage(session, document) { session }
        }
        started.await()
        server.takeRequest(3, TimeUnit.SECONDS)
        withTimeout(5_000) { files.cancelAll() }
        assertTrue(job.isCancelled)
        assertTrue(root.walk().none { it.isFile })
    }

    @Test fun stagedOriginalsStayWithinTheBudgetOldestFirst() = runBlocking {
        val small = MediaFiles(root, { path -> ByteArrayInputStream(assets[path] ?: throw FileNotFoundException(path)) },
            { null }, Dispatchers.IO, budget = 12)
        val demo = Session(1, AssetRepository, null, null, Role.ANONYMOUS, false, isDemo = true)
        fun item(n: Int) = MediaTarget("chat", n.toLong(), media(id = "${n}_document", type = "document", fileName = "f$n.bin"))
        fun stage(n: Int) = runBlocking {
            assets["DemoArchive/media/${n}_document"] = ByteArray(6) { n.toByte() }
            small.stage(demo, item(n)) { demo }.file.also { it.setLastModified(1_000_000L * n) }
        }
        val first = stage(1)
        // A transfer still writing: the oldest file of all, never counted and never deleted.
        val writing = File(first.parentFile, ".transfer-inflight.part").apply { writeBytes(ByteArray(6)); setLastModified(1L) }
        val second = stage(2)
        assertTrue("12 bytes fit a 12-byte budget", first.exists() && second.exists())
        val third = stage(3)
        // 18 bytes: only the oldest goes, and the two newest fit again.
        assertFalse(first.exists())
        assertTrue(second.exists())
        assertTrue(third.exists())
        assertTrue(writing.exists())
        // One file larger than the whole budget still stages: the reader asked for it.
        assets["DemoArchive/media/4_document"] = ByteArray(32)
        assertTrue(small.stage(demo, item(4)) { demo }.file.exists())
        assertFalse(second.exists())
        assertFalse(third.exists())
        assertTrue(writing.exists())
    }

    @Test fun demoFilesCopyFromTheAssets() = runBlocking {
        assets["DemoArchive/media/3_document"] = byteArrayOf(1, 2, 3)
        val demo = Session(1, AssetRepository, null, null, Role.ANONYMOUS, false, isDemo = true)
        val staged = files.stage(demo, document) { demo }
        assertArrayEquals(byteArrayOf(1, 2, 3), staged.file.readBytes())
        val missing = document.copy(media = document.media.copy(id = "9_document"))
        assertEquals(FileFailure.MISSING, failure { files.stage(demo, missing) { demo } })
    }

    @Test fun wipeDeletesEveryStagedFile() = runBlocking {
        server.enqueue(MockResponse(200, headersOf(), "bytes"))
        val session = remote()
        files.stage(session, document) { session }
        files.wipe()
        assertFalse(root.exists())
    }

    @Test fun cleanupStopsPlaybackAndWipes() = runBlocking {
        server.enqueue(MockResponse(200, headersOf(), "bytes"))
        val session = remote()
        files.stage(session, document) { session }
        var cleared = 0
        MediaCleanup(playback = null, files = files, clearImages = { cleared++ }, main = Dispatchers.Unconfined)(5, true)
        assertFalse(root.exists())
        assertEquals(1, cleared)
        assertNull(root.listFiles())
    }

    // Save As: the picker can return after the session changed.

    private class Destination : OutputStream() {
        val bytes = ByteArrayOutputStream()
        var opened = 0
        @Volatile var discarded = 0
        var failWrites = false
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (failWrites) throw IOException("ENOSPC")
            bytes.write(b, off, len)
        }
    }

    private suspend fun export(save: PendingSave, to: Destination, current: () -> Session?) =
        files.export(save, current, output = { to.opened++; to }, discard = { to.discarded++ })

    @Test fun aSaveAsChecksTheSessionTheAppHasNotTheOneAClosedScreenSaw() = runBlocking {
        val session = remote()
        // The app signed out; the screen that started the copy still holds the old session.
        val checked = MediaFiles(root, { throw FileNotFoundException(it) }, { null }, Dispatchers.IO, live = { null })
        val save = checked.takeSave(checked.holdSave(session.generation, document))!!
        val to = Destination()
        checked.startExport(save, { session }, output = { to.opened++; to }, discard = { to.discarded++ })!!.join()
        assertEquals(FileFailure.SESSION_ENDED, checked.exporting?.failure)
        assertEquals(0, to.opened)
        assertEquals(1, to.discarded)
        assertEquals(0, server.requestCount)
    }

    @Test fun dismissingAStagingFailureKeepsASaveAsFailureNotYetShown() = runBlocking {
        val session = remote()
        val checked = MediaFiles(root, { throw FileNotFoundException(it) }, { null }, Dispatchers.IO, live = { null })
        // An Open fails while a Save As copy runs; the copy then fails too.
        checked.fail(session.generation, FileFailure.NO_APP)
        val save = checked.takeSave(checked.holdSave(session.generation, document))!!
        checked.startExport(save, { session }, output = { null }, discard = {})!!.join()
        assertEquals(FileFailure.NO_APP, checked.failure(session.generation))
        // Dismissing the shown one brings up the other, never both at once.
        checked.dismissFailure()
        assertEquals(FileFailure.SESSION_ENDED, checked.failure(session.generation))
        checked.dismissFailure()
        assertNull(checked.failure(session.generation))
    }

    @Test fun aFinishedSaveAsTellsTheNameOfTheFile() = runBlocking {
        repeat(3) { server.enqueue(MockResponse(200, headersOf(), "bytes")) }
        val session = remote()
        suspend fun save(name: () -> String?): String? {
            val save = files.takeSave(files.holdSave(session.generation, document))!!
            files.startExport(save, { session }, output = { Destination() }, discard = {}, name = name)!!.join()
            assertFalse(files.exportBusy)
            assertNull(files.failure(session.generation))
            return files.notice(session.generation)?.saved
        }
        assertEquals("plan (1).pdf", save { "plan (1).pdf" })
        // The reader can rename the file in the picker, so our own name could be wrong.
        assertNull(save { null })
        // The bytes are written, whatever the provider does afterwards.
        assertNull(save { throw SecurityException("gone") })
        assertNull(files.notice(session.generation)!!.failure)
        // A notice that is no longer the one shown closes nothing.
        val old = files.notice(session.generation)!!
        files.fail(session.generation, FileFailure.NO_APP)
        files.dismiss(session.generation, old)
        assertEquals(FileFailure.NO_APP, files.failure(session.generation))
    }

    @Test fun aProviderThatNeverNamesTheFileHoldsNothingUp() = runBlocking {
        server.enqueue(MockResponse(200, headersOf(), "bytes"))
        val session = remote()
        val never = CountDownLatch(1)
        val asked = CountDownLatch(1)
        try {
            val job = files.startExport(files.takeSave(files.holdSave(session.generation, document))!!, { session },
                output = { Destination() }, discard = {}, name = { asked.countDown(); never.await(); "late.pdf" })!!
            assertTrue(asked.await(5, TimeUnit.SECONDS))
            // Clear Cache and sign-out do not wait for it.
            withTimeout(5_000) { files.cancelAll() }
            assertTrue(job.isCompleted)
        } finally {
            never.countDown()
        }
    }

    @Test fun aHungNameIsNotAskedForAgainUntilItsProviderAnswers() = runBlocking {
        val session = remote()
        val never = CountDownLatch(1)
        val asked = AtomicInteger()
        suspend fun save(): FileNotice {
            server.enqueue(MockResponse(200, headersOf(), "bytes"))
            files.startExport(files.takeSave(files.holdSave(session.generation, document))!!, { session },
                output = { Destination() }, discard = {}, name = { asked.incrementAndGet(); never.await(); "plan.pdf" })!!.join()
            return files.notice(session.generation)!!
        }
        try {
            withTimeout(10_000) {
                repeat(3) { assertNull(save().let { it.saved ?: it.failure }) }
                assertEquals("one thread waits, however many files are saved", 1, asked.get())
                never.countDown()
                // Once the provider answers, the next save has its name again.
                while (save().saved != "plan.pdf") delay(20)
            }
        } finally {
            never.countDown()
        }
    }

    @Test fun aSavedNoticeComesBackAfterAFailureOnlyIfNobodySawIt() = runBlocking {
        repeat(2) { server.enqueue(MockResponse(200, headersOf(), "bytes")) }
        val session = remote()
        for (seen in listOf(false, true)) {
            files.startExport(files.takeSave(files.holdSave(session.generation, document))!!, { session },
                output = { Destination() }, discard = {}, name = { "plan.pdf" })!!.join()
            val saved = files.notice(session.generation)!!
            if (seen) saved.shown = FileNotice.Shown("thread", 0)
            files.fail(session.generation, FileFailure.NO_APP)
            assertEquals(FileFailure.NO_APP, files.failure(session.generation))
            files.dismissFailure()
            assertEquals(saved.takeUnless { seen }, files.notice(session.generation))
            files.dismissFailures()
        }
    }

    @Test fun aProviderThatHangsDoesNotHoldUpSignOut() = runBlocking {
        val session = remote()
        for (hangs in listOf("open", "write", "discard")) {
            server.enqueue(MockResponse(200, headersOf(), Buffer().write(ByteArray(300_000)).readUtf8()))
            val release = CountDownLatch(1)
            val reached = CountDownLatch(1)
            fun hang(at: String) { if (at == hangs) { reached.countDown(); release.await(20, TimeUnit.SECONDS) } }
            val written = AtomicInteger()
            val closed = CountDownLatch(1)
            val to = object : OutputStream() {
                override fun write(b: Int) = error("in blocks")
                override fun write(b: ByteArray, off: Int, len: Int) {
                    hang("write")
                    // "discard" hangs only after a failed copy.
                    if (hangs == "discard") throw IOException("ENOSPC")
                    written.addAndGet(len)
                }
                override fun close() = closed.countDown()
            }
            val discarded = CountDownLatch(1)
            val job = files.startExport(files.takeSave(files.holdSave(session.generation, document))!!, { session },
                output = { hang("open"); to }, discard = { hang("discard"); discarded.countDown() })!!
            try {
                assertTrue(hangs, reached.await(5, TimeUnit.SECONDS))
                withTimeout(6_000) { files.cancelAll() }
                assertTrue(hangs, job.isCompleted)
                assertNull(hangs, files.exporting)
                assertEquals("$hangs: the document goes only once the provider lets go", 1L, discarded.count)
            } finally {
                release.countDown()
            }
            // Then the copy stops: at most the block the provider already had.
            assertTrue(hangs, closed.await(5, TimeUnit.SECONDS))
            assertTrue(hangs, discarded.await(5, TimeUnit.SECONDS))
            assertTrue("$hangs: ${written.get()} bytes", written.get() <= if (hangs == "write") 64 * 1024 else 0)
        }
    }

    @Test fun cancelAllRightAfterASaveAsStartsStopsIt() = runBlocking {
        server.enqueue(MockResponse(200, headersOf(), "bytes"))
        val session = remote()
        // The copy's thread is busy, so the copy has not begun when cancelAll runs.
        val thread = Executors.newSingleThreadExecutor()
        val hold = CountDownLatch(1)
        thread.execute { hold.await(5, TimeUnit.SECONDS) }
        try {
            val queued = MediaFiles(root, { throw FileNotFoundException(it) }, { null }, Dispatchers.IO,
                exports = CoroutineScope(SupervisorJob() + thread.asCoroutineDispatcher()))
            val save = queued.takeSave(queued.holdSave(session.generation, document))!!
            val to = Destination()
            val job = queued.startExport(save, { session }, output = { to.opened++; to }, discard = { to.discarded++ })!!
            withTimeout(5_000) {
                // Unconfined: cancelAll cancels what it knows of before this line returns.
                val cancelling = async(Dispatchers.Unconfined) { queued.cancelAll() }
                hold.countDown()
                cancelling.await()
                job.join()
            }
            assertTrue(job.isCancelled)
            assertEquals(0, to.opened)
            assertEquals(0, server.requestCount)
            assertNull(queued.exporting)
            // The document the picker created is deleted even though the copy never began.
            withTimeout(5_000) { while (to.discarded == 0) delay(10) }
            assertEquals(1, to.discarded)
        } finally {
            hold.countDown()
            thread.shutdown()
        }
    }

    @Test fun aSecondSaveAsStartsNothingWhileTheFirstRuns() = runBlocking {
        repeat(2) { server.enqueue(MockResponse(200, headersOf(), "first")) }
        val session = remote()
        val release = CountDownLatch(1)
        val first = Destination()
        val running = files.startExport(files.takeSave(files.holdSave(session.generation, document))!!, { session },
            output = { release.await(5, TimeUnit.SECONDS); first.opened++; first }, discard = { first.discarded++ })!!
        assertTrue(files.exportBusy)
        val picked = files.stage(session, document, own = true) { session }
        val second = Destination()
        val refused = files.startExport(files.takeSave(files.holdSave(session.generation, document, picked.file))!!,
            { session }, output = { second.opened++; second }, discard = { second.discarded++ })
        assertNull(refused)
        // The refused copy's document and staged file go; the first copy keeps its status.
        withTimeout(5_000) { while (second.discarded == 0 || picked.file.exists()) delay(10) }
        assertEquals(0, second.opened)
        assertNull(files.exporting?.failure)
        release.countDown()
        running.join()
        assertEquals("first", first.bytes.toString())
        assertFalse(files.exportBusy)
    }

    @Test fun aSaveAsCancelledAsItsFileStagesStillReleasesIt() = runBlocking {
        server.enqueue(MockResponse(200, headersOf(), "bytes"))
        val session = remote()
        val save = files.takeSave(files.holdSave(session.generation, document))!!
        val to = Destination()
        val job = launch(Dispatchers.IO) {
            val self = coroutineContext[kotlinx.coroutines.Job]!!
            var checks = 0
            // The third check runs after the transfer, before the rename: the stage then
            // completes, but its result never reaches the export.
            export(save, to) { if (++checks == 3) self.cancel(); session }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(0, to.opened)
        assertEquals(emptyList<File>(), root.walkTopDown().filter { it.isFile }.toList())
    }

    @Test fun aFinishedSaveAsLeavesAShareOfTheSameItemInPlace() = runBlocking {
        repeat(3) { server.enqueue(MockResponse(200, headersOf(), "PDF bytes")) }
        val session = remote()
        val shared = files.stage(session, document) { session }
        // A Save As picker that closed, then one that copied: neither touches the shared file.
        val picked = files.stage(session, document, own = true) { session }
        files.dropSave(files.holdSave(session.generation, document, picked.file))!!.join()
        assertFalse(picked.file.exists())
        val to = Destination()
        export(files.takeSave(files.holdSave(session.generation, document))!!, to) { session }
        assertEquals("PDF bytes", to.bytes.toString())
        assertTrue(shared.file.exists())
        assertEquals(listOf(shared.file), root.walkTopDown().filter { it.isFile }.toList())
    }

    @Test fun aSaveAsCopiesAfterRevalidatingWithTheSameSession() = runBlocking {
        server.enqueue(MockResponse(200, headersOf("ETag", "\"v1\""), "PDF bytes"))
        server.enqueue(MockResponse(304, headersOf("ETag", "\"v1\""), ""))
        val session = remote()
        files.stage(session, document) { session }
        val save = files.takeSave(files.holdSave(session.generation, document))!!
        val to = Destination()
        export(save, to) { session }
        server.takeRequest(3, TimeUnit.SECONDS)
        assertEquals("\"v1\"", server.takeRequest(3, TimeUnit.SECONDS)!!.headers["If-None-Match"])
        assertEquals("PDF bytes", to.bytes.toString())
        assertEquals(0, to.discarded)
    }

    @Test fun aSaveAsIsTakenOnceAndForgottenBySignOut() = runBlocking {
        val token = files.holdSave(5, document)
        assertNull(files.takeSave("other"))
        assertNull(files.takeSave(null))
        val kept = files.holdSave(5, document)
        assertEquals(document, files.takeSave(token)!!.target)
        assertNull(files.takeSave(token))
        files.cancelAll()
        assertNull("sign-out and Clear Cache forget a pending Save As", files.takeSave(kept))
    }

    @Test fun aSaveAsWritesNothingWhenThePickerReturnsToAnotherSessionOrNoDownloads() = runBlocking {
        val save = files.takeSave(files.holdSave(5, document))!!
        for (now in listOf(null, remote(generation = 6))) {
            val to = Destination()
            assertEquals(FileFailure.SESSION_ENDED, failure { export(save, to) { now } })
            assertEquals(0, to.opened)
            assertEquals(1, to.discarded)
        }
        val blocked = remote(noDownload = true)
        val to = Destination()
        assertEquals(FileFailure.DOWNLOADS_OFF, failure { export(save, to) { blocked } })
        assertEquals(0, to.opened)
        assertEquals(1, to.discarded)
        assertEquals(0, server.requestCount)
    }

    @Test fun aSaveAsTheServerNowRefusesWritesNothing() = runBlocking {
        server.enqueue(MockResponse(403, headersOf(), "no"))
        val session = remote()
        val save = files.takeSave(files.holdSave(session.generation, document))!!
        val to = Destination()
        assertEquals(FileFailure.DOWNLOADS_OFF, failure { export(save, to) { session } })
        assertEquals(0, to.opened)
        assertEquals(1, to.discarded)
    }

    @Test fun signOutCancelsASaveAsCopyInFlightAndDiscardsTheDocument() = runBlocking {
        val body = Buffer().write(ByteArray(256 * 1024))
        server.enqueue(MockResponse.Builder().code(200).body(body).throttleBody(16 * 1024, 1, TimeUnit.SECONDS).build())
        val session = remote()
        val save = files.takeSave(files.holdSave(session.generation, document))!!
        val to = Destination()
        val job = launch(Dispatchers.IO) { export(save, to) { session } }
        server.takeRequest(3, TimeUnit.SECONDS)
        withTimeout(5_000) { files.cancelAll() }
        assertTrue(job.isCancelled)
        assertEquals(1, to.discarded)
        assertEquals(0, to.opened)
        assertTrue(root.walk().none { it.isFile })
    }

    @Test fun aFullDestinationIsAFailureNotACrash() = runBlocking {
        server.enqueue(MockResponse(200, headersOf(), "bytes"))
        val session = remote()
        val save = files.takeSave(files.holdSave(session.generation, document))!!
        val to = Destination().apply { failWrites = true }
        assertEquals(FileFailure.FAILED, failure { export(save, to) { session } })
        assertEquals(1, to.discarded)
    }

    @Test fun aStagingDirectoryThatCannotBeWrittenIsAFailureNotACrash() = runBlocking {
        // The server answers; only the disk can fail.
        server.enqueue(MockResponse(200, headersOf(), "bytes"))
        val session = remote()
        val directory = files.folder(5).resolve(MediaFileNames.directory(document.ref))
            .resolve(MediaFileNames.directory(document.key!!))
        assertTrue(directory.mkdirs())
        assertTrue(directory.setWritable(false))
        try {
            assertEquals(FileFailure.FAILED, failure { files.stage(session, document) { session } })
        } finally {
            directory.setWritable(true)
        }
    }

    @Test fun aLongMultibyteNameStages() = runBlocking {
        server.enqueue(MockResponse(200, headersOf(), "bytes"))
        val session = remote()
        val long = document.copy(media = document.media.copy(fileName = "é".repeat(300) + ".pdf"))
        val staged = files.stage(session, long) { session }
        assertTrue(staged.file.name.endsWith(".pdf"))
        assertEquals("bytes", staged.file.readText())
    }

    @Test fun cancellingAStalledResponseEndsTheCallAtOnce() = runBlocking {
        val session = remote()
        // Headers that never come in time, then a body that stops after its first bytes.
        server.enqueue(MockResponse.Builder().code(200).body("late").headersDelay(20, TimeUnit.SECONDS).build())
        server.enqueue(MockResponse.Builder().code(200).body(Buffer().write(ByteArray(64 * 1024)))
            .throttleBody(1024, 20, TimeUnit.SECONDS).build())
        for (stall in listOf("headers", "body")) {
            val job = async(Dispatchers.IO) { files.stage(session, document) { session } }
            server.takeRequest(3, TimeUnit.SECONDS)
            Thread.sleep(300)
            val started = System.nanoTime()
            withTimeout(2_000) { files.cancelAll() }
            val tookMs = (System.nanoTime() - started) / 1_000_000
            assertTrue("$stall: cancelled", job.isCancelled)
            assertTrue("$stall: cleanup took $tookMs ms", tookMs < 2_000)
        }
        assertTrue(root.walk().none { it.isFile })
    }

    @Test fun twoTransfersOfOneItemKeepTheirOwnFiles() = runBlocking {
        val slow = ByteArray(64 * 1024) { 1 }
        server.enqueue(MockResponse.Builder().code(200).body(Buffer().write(slow)).throttleBody(16 * 1024, 300, TimeUnit.MILLISECONDS).build())
        server.enqueue(MockResponse(200, headersOf(), "fast"))
        val session = remote()
        val first = async(Dispatchers.IO) { files.stage(session, document) { session } }
        server.takeRequest(3, TimeUnit.SECONDS)
        val second = files.stage(session, document) { session }
        assertEquals("report.pdf", second.file.name)
        // The second finished first; the first still completes with its own bytes.
        val done = withTimeout(10_000) { first.await() }
        assertArrayEquals(slow, done.file.readBytes())
        assertEquals(listOf("report.pdf"), done.file.parentFile!!.list()!!.toList())
    }

    private object AssetRepository : ArchiveRepository by MediaRepository() {
        override fun source(request: MediaRequest): MediaSource = when (request) {
            is MediaRequest.Original -> MediaSource.Asset("/DemoArchive/media/${request.key}")
            else -> MediaSource.Missing
        }
    }
}
