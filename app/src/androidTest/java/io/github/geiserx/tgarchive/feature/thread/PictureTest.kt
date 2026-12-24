package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ColorImage
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.network.NetworkResponse
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.Dimension
import coil3.size.Size
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.api.MediaSource
import io.github.geiserx.tgarchive.api.model.Message
import io.github.geiserx.tgarchive.api.model.MessageMedia
import io.github.geiserx.tgarchive.api.model.RawData
import io.github.geiserx.tgarchive.feature.thread.cells.CellContext
import io.github.geiserx.tgarchive.ui.navigation.ProvideSessionImageLoader
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Which files a photo loads, at what size, and how a picture bubble is laid out. */
class PictureTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val loads = CopyOnWriteArrayList<Pair<String, Size>>()
    private val photo = MessageMedia(id = "a", type = "photo", downloaded = true, width = 1280, height = 853)

    private fun loader(thumbWidth: Int, thumbHeight: Int, originalError: Throwable?) = ImageLoader.Builder(context)
        .diskCache(null).memoryCachePolicy(CachePolicy.DISABLED)
        .components {
            add(object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                    val name = chain.request.data.toString().substringAfterLast('/')
                    loads += name to chain.size
                    if (name.startsWith("original") && originalError != null) return ErrorResult(null, chain.request, originalError)
                    val thumb = name.startsWith("thumb")
                    return SuccessResult(ColorImage(0xff00ff00.toInt(), if (thumb) thumbWidth else 960, if (thumb) thumbHeight else 640), chain.request, DataSource.DISK)
                }
            })
        }.build()

    private fun show(
        messages: List<Message>, noDownload: Boolean = false, thumbWidth: Int = 100, thumbHeight: Int = thumbWidth * 2 / 3,
        originalError: Throwable? = null,
    ) {
        val cells = CellContext("ref", noDownload, { request ->
            when (request) {
                is MediaRequest.Thumb -> MediaSource.Asset("thumb-${request.key}")
                is MediaRequest.Original -> MediaSource.Asset("original-${request.key}")
                else -> MediaSource.Missing
            }
        }, FakePlayback(), {})
        val row = messages.threadRows(ZoneOffset.UTC, noDownload).rows.last()
        compose.setContent {
            TGArchiveTheme(darkTheme = true, dynamicColor = false) {
                ProvideSessionImageLoader(loader(thumbWidth, thumbHeight, originalError)) {
                    Box(Modifier.size(360.dp, 600.dp).testTag("root")) { MessageRow(row, cells, null, false, null) {} }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun message(id: Long = 1, media: MessageMedia = photo, text: String? = null, group: String? = null) =
        Message(id, Instant.EPOCH, text = text, media = media, rawData = RawData(groupedId = group))

    private fun names() = loads.map { it.first }

    @Test fun theOriginalFollowsTheThumbnailAtTheCellsOwnSize() {
        show(listOf(message()))
        compose.waitUntil(5_000) { loads.size == 2 }
        assertEquals(listOf("thumb-a", "original-a"), names())
        val cell = compose.onNodeWithTag("message.1").fetchSemanticsNode().size
        assertEquals(Dimension(cell.width), loads.last().second.width)
        assertEquals(Dimension(cell.height), loads.last().second.height)
    }

    @Test fun aThumbnailThatIsSharpEnoughIsTheOnlyRequest() {
        show(listOf(message()), thumbWidth = 4_000)
        assertEquals(listOf("thumb-a"), names())
    }

    @Test fun aWideThumbnailTooLowForTheCellIsReplacedToo() {
        show(listOf(message(media = photo.copy(width = 8_000, height = 2_000))), thumbWidth = 4_000, thumbHeight = 10)
        compose.waitUntil(5_000) { loads.size == 2 }
        assertEquals(listOf("thumb-a", "original-a"), names())
    }

    @Test fun aRefusedOriginalSaysSoOverTheThumbnail() {
        show(listOf(message()), originalError = HttpException(NetworkResponse(code = 403)))
        compose.waitUntil(5_000) { loads.size == 2 }
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.media_downloads_off), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun anUnknownServiceActionHasAGlyphAndAKnownOneItsSentence() {
        val service = Message(1, Instant.EPOCH, rawData = RawData(actionType = "new_action"))
        var message by mutableStateOf(service)
        compose.setContent { TGArchiveTheme { ServiceRow(message) } }
        compose.onNodeWithTag("service.glyph", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.chat_service)).assertIsDisplayed()
        message = service.copy(text = "Esme joined")
        compose.onNodeWithText("Esme joined").assertIsDisplayed()
        compose.onNodeWithTag("service.glyph", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun aVideoKeepsItsThumbnail() {
        show(listOf(message(media = photo.copy(type = "video"))))
        assertEquals(listOf("thumb-a"), names())
    }

    @Test fun aFailedOriginalLeavesTheThumbnailWithoutAnError() {
        show(listOf(message()), originalError = IllegalStateException())
        compose.waitUntil(5_000) { loads.size == 2 }
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.media_failed)).assertDoesNotExist()
        val pixel = compose.onNodeWithTag("message.1").captureToImage().let { it.toPixelMap()[it.width / 2, it.height / 2] }
        assertEquals("the thumbnail's green", 1f, pixel.green, 0.02f)
    }

    @Test fun restrictedPhotosRequestNothing() {
        show(listOf(message()), noDownload = true)
        compose.onNodeWithText(context.getString(R.string.media_downloads_off)).assertIsDisplayed()
        assertEquals(emptyList<String>(), names())
    }

    @Test fun anAlbumIsOneGridWithEveryPictureInIt() {
        show((1L..4L).map { message(it, photo.copy(id = "p$it"), text = if (it == 1L) "Caption" else null, group = "g") })
        val tiles = (1L..4L).map { compose.onNodeWithTag("message.$it").assertHasClickAction().fetchSemanticsNode().boundsInRoot }
        assertEquals("two on the first row", tiles[0].top, tiles[1].top)
        assertTrue("two under them", tiles[2].top >= tiles[0].bottom)
        assertEquals("the rows are equally wide", tiles[1].right, tiles[3].right)
        assertTrue(compose.onNodeWithText("Caption").fetchSemanticsNode().boundsInRoot.top >= tiles[2].bottom)
    }

    @Test fun thePictureReachesTheEdgesAndTheTimeStandsOnItOrAfterTheCaption() {
        show(listOf(message(text = "Hi")))
        val bubble = compose.onNodeWithTag("message.1").fetchSemanticsNode().boundsInRoot
        val picture = compose.onNodeWithContentDescription(context.getString(R.string.preview_kind_photo), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(bubble.left, picture.left)
        assertEquals(bubble.right, picture.right)
        assertEquals(bubble.top, picture.top)
        val caption = compose.onNodeWithText("Hi", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val time = time()
        assertTrue("one line: caption $caption, time $time", time.top < caption.bottom && time.left > caption.right)
    }

    @Test fun withoutACaptionTheTimeIsOnThePicture() {
        show(listOf(message()))
        val picture = compose.onNodeWithTag("message.1").fetchSemanticsNode().boundsInRoot
        val time = time()
        assertTrue(time.top > picture.top && time.bottom < picture.bottom && time.right < picture.right)
    }

    private fun time() = compose.onAllNodes(hasText(":", substring = true), useUnmergedTree = true)
        .fetchSemanticsNodes().last().boundsInRoot
}
