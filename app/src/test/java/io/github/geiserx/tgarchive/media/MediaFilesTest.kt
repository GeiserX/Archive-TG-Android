package io.github.geiserx.tgarchive.media

import io.github.geiserx.tgarchive.api.ArchiveRepository
import io.github.geiserx.tgarchive.api.HttpArchiveApi
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.ServerAddress
import io.github.geiserx.tgarchive.session.Session
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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
        assertTrue(staged.file.canonicalPath.startsWith(File(root, "g5").canonicalPath))
        assertFalse(File(staged.file.parentFile, "report.pdf.part").exists())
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

    private object AssetRepository : ArchiveRepository by MediaRepository() {
        override fun source(request: MediaRequest): MediaSource = when (request) {
            is MediaRequest.Original -> MediaSource.Asset("/DemoArchive/media/${request.key}")
            else -> MediaSource.Missing
        }
    }
}
