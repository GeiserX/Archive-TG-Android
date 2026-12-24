package io.github.geiserx.tgarchive.ui.navigation

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import coil3.EventListener
import coil3.Image
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.HttpArchiveApi
import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.api.model.RawData
import io.github.geiserx.tgarchive.feature.thread.FakePlayback
import io.github.geiserx.tgarchive.feature.thread.MessageRow
import io.github.geiserx.tgarchive.feature.thread.cells.CellContext
import io.github.geiserx.tgarchive.feature.thread.threadRows
import io.github.geiserx.tgarchive.session.Role
import io.github.geiserx.tgarchive.session.ServerAddress
import io.github.geiserx.tgarchive.session.Session
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The session's image loader against a real server: what it downloads, how much at once, and when it stops. */
class SessionImagesTest {
    @get:Rule val compose = createComposeRule()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = MockWebServer()
    private val cache = File(app.cacheDir, "session-images-test")
    private val originals = CopyOnWriteArrayList<RecordedRequest>()
    private val decoded = CopyOnWriteArrayList<Pair<String, Image>>()
    private lateinit var api: HttpArchiveApi
    private var savesData = false
    private var preview = true
    private val images = SessionImages(app) { savesData }
    private var original: () -> MockResponse = { error("no original expected") }

    @Before fun start() {
        cache.deleteRecursively()
        val thumb = jpeg(320, 32)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if ("/thumb/" in request.url.encodedPath) {
                    return if (preview) MockResponse.Builder().body(thumb.clone()).build() else MockResponse(code = 404)
                }
                originals += request
                return original()
            }
        }
        server.start()
        api = HttpArchiveApi(ServerAddress.parse("http://127.0.0.1:${server.port}"), cache)
    }

    @After fun stop() {
        api.close()
        server.close()
        cache.deleteRecursively()
    }

    private fun jpeg(width: Int, height: Int): Buffer {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val out = Buffer()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out.outputStream())
        return out
    }

    private fun loader() = images.loaderFor(Session(1, api, null, null, Role.VIEWER, false, false))
        // What the decoder really returned, whatever size was asked for.
        .newBuilder().eventListener(object : EventListener() {
            override fun decodeEnd(request: ImageRequest, decoder: Decoder, options: Options, result: DecodeResult?) {
                if (result != null) decoded += request.data.toString() to result.image
            }
        }).build()

    private var visible by mutableStateOf(true)

    private fun show(count: Int, media: MessageMedia = MessageMedia(type = "photo", downloaded = true, width = 1600, height = 1200)) {
        val messages = (1L..count).map {
            Message(it, Instant.EPOCH, media = media.copy(id = "p$it"), rawData = RawData(groupedId = "g"))
        }
        val cells = CellContext("ref", false, api::source, FakePlayback(), {})
        val row = messages.threadRows(ZoneOffset.UTC, false).rows.last()
        val loader = loader()
        compose.setContent {
            TGArchiveTheme(darkTheme = true, dynamicColor = false) {
                ProvideSessionImageLoader(loader) {
                    Box(Modifier.width(360.dp)) { if (visible) MessageRow(row, cells, null, false, null) {} }
                }
            }
        }
    }

    private fun until(condition: () -> Boolean) = compose.waitUntil(20_000) { condition() }

    @Test fun anAlbumLoadsThreeOriginalsAtATime() {
        val gate = CountDownLatch(1)
        val body = jpeg(1600, 1200)
        original = {
            gate.await(20, TimeUnit.SECONDS)
            MockResponse.Builder().body(body.clone()).build()
        }
        show(10)
        until { originals.size >= 3 }
        Thread.sleep(1_000)
        assertEquals("while none has finished", 3, originals.size)
        gate.countDown()
        until { decoded.count { "/thumb/" !in it.first } == 10 }
        assertEquals(10, originals.map { it.url }.distinct().size)
    }

    @Test fun aPictureThatLeavesTheScreenStopsItsDownload() {
        // Headers at once, then a megabyte at 1 KB per 100 ms: under way for over a minute.
        original = { MockResponse.Builder().body(Buffer().write(ByteArray(1 shl 20))).throttleBody(1024, 100, TimeUnit.MILLISECONDS).build() }
        show(1)
        until { originals.size == 1 }
        val pool = api.client.connectionPool
        fun busy() = pool.connectionCount() - pool.idleConnectionCount()
        Thread.sleep(500) // past the headers, into the body
        assertEquals("the body is on its way", 1, busy())
        visible = false
        compose.waitForIdle()
        val end = System.currentTimeMillis() + 3_000
        while (busy() > 0 && System.currentTimeMillis() < end) Thread.sleep(50)
        assertEquals("the call ended", 0, busy())
    }

    @Test fun oneFileDownloadsOnceForEveryPictureThatWantsIt() = runBlocking {
        val body = jpeg(400, 300)
        val sent = CopyOnWriteArrayList<Int>()
        original = {
            Thread.sleep(300)
            val again = originals.last().headers["If-None-Match"] != null
            sent += if (again) 304 else 200
            MockResponse.Builder().code(sent.last()).addHeader("ETag", "\"v1\"")
                .apply { if (!again) body(body.clone()) }.build()
        }
        val loader = loader()
        val request = ImageRequest.Builder(app).data("http://127.0.0.1:${server.port}/media/ref/same").build()
        val results = List(3) { async { loader.execute(request) } }.awaitAll()
        assertTrue(results.joinToString { (it as? ErrorResult)?.throwable.toString() }, results.all { it is SuccessResult })
        assertEquals("one body; the others ask whether it may still show", listOf(200, 304, 304), sent.sorted())
    }

    @Test fun aPanoramaIsDecodedNearTheSizeOfItsCell() {
        val body = jpeg(4_000, 400)
        original = { MockResponse.Builder().body(body.clone()).build() }
        show(1, MessageMedia(type = "photo", downloaded = true, width = 4_000, height = 400))
        until { decoded.any { "/thumb/" !in it.first } }
        val image = decoded.first { "/thumb/" !in it.first }.second
        val cell = compose.onNodeWithTag("message.1").fetchSemanticsNode().size
        assertTrue("${image.width} px decoded for a cell of ${cell.width}", image.width in 321..cell.width * 2)
    }

    @Test fun aFileTooBigForAListStaysOnItsThumbnail() {
        show(1, MessageMedia(type = "photo", downloaded = true, width = 9_000, height = 9_000, fileSize = 6L shl 20))
        until { decoded.isNotEmpty() }
        compose.waitForIdle()
        Thread.sleep(500)
        assertEquals(0, originals.size)
    }

    private val open get() = compose.onAllNodesWithText(app.getString(R.string.media_open), useUnmergedTree = true).fetchSemanticsNodes()

    /** A picture that decodes, in a file of 8 MB. */
    private fun big() = jpeg(1600, 1200).apply { write(ByteArray(8 shl 20)) }

    @Test fun aFileThatProvesTooBigIsNotRead() {
        preview = false
        original = { MockResponse.Builder().body(big()).build() }
        show(1, MessageMedia(type = "photo", downloaded = true, fileSize = 1_000))
        until { open.isNotEmpty() }
        assertEquals(1, originals.size)
        assertEquals(0, decoded.size)
    }

    @Test fun aFileOfUnknownSizeStopsAtTheLimit() {
        preview = false
        original = { MockResponse.Builder().chunkedBody(big(), 64 * 1024).build() }
        show(1, MessageMedia(type = "photo", downloaded = true))
        until { open.isNotEmpty() }
        assertEquals(1, originals.size)
        assertEquals(0, decoded.size)
    }

    @Test fun nothingThatWaitedStartsAfterClear() {
        val gate = CountDownLatch(1)
        val body = jpeg(1600, 1200)
        original = {
            gate.await(20, TimeUnit.SECONDS)
            MockResponse.Builder().body(body.clone()).build()
        }
        show(10)
        until { originals.size == 3 }
        images.clear()
        gate.countDown()
        Thread.sleep(1_500)
        assertEquals(3, originals.size)
        assertEquals("nor does one under way finish", 0, decoded.count { "/thumb/" !in it.first })
    }

    @Test fun dataSaverLeavesOriginalsToTheViewer() = runBlocking {
        savesData = true
        val body = jpeg(1600, 1200)
        original = { MockResponse.Builder().body(body.clone()).build() }
        show(1)
        until { decoded.isNotEmpty() }
        compose.waitForIdle()
        Thread.sleep(500)
        assertEquals(0, originals.size)
        val opened = loader().execute(ImageRequest.Builder(app).data("http://127.0.0.1:${server.port}/media/ref/p1").build())
        assertTrue("$opened", opened is SuccessResult)
    }
}
