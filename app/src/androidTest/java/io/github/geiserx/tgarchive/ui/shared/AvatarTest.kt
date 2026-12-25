package io.github.geiserx.tgarchive.ui.shared

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.network.HttpException
import coil3.network.NetworkResponse
import coil3.request.CachePolicy
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.ui.navigation.ProvideSessionImageLoader
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.io.IOException
import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AvatarTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val requests: MutableList<MediaRequest.Avatar> = Collections.synchronizedList(mutableListOf())

    /** A session loader that answers every avatar request with a photo, or fails each one. */
    private fun loader(color: () -> Int = { Color.RED }, failure: () -> Exception? = { null }) = ImageLoader.Builder(context)
        // As the session's loader: a request itself never reads the memory cache.
        .memoryCachePolicy(CachePolicy.DISABLED)
        .components {
            add(Fetcher.Factory<MediaRequest.Avatar> { data, _, _ ->
                Fetcher {
                    requests += data
                    failure()?.let { throw it }
                    ImageFetchResult(
                        image = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color()) }.asImage(),
                        isSampled = false,
                        dataSource = DataSource.NETWORK,
                    )
                }
            })
        }
        .build()

    private fun show(loader: ImageLoader?, enabled: Boolean = true, fontScale: Float = 1f) {
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale)) {
                TGArchiveTheme(dynamicColor = false) {
                    ProvideSessionImageLoader(loader) {
                        Avatar(ref = "C9uWzfb7", title = "Weekend Hikers", messageId = 41L, enabled = enabled)
                    }
                }
            }
        }
    }

    @Test
    fun loadsThePhotoThroughTheSessionLoaderWithTheAvatarRequest() {
        show(loader())
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(AvatarTags.IMAGE).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(AvatarTags.INITIALS).assertDoesNotExist()
        assertEquals(listOf(MediaRequest.Avatar("C9uWzfb7", 41L)), requests.toList())
    }

    @Test
    fun keepsTheInitialsWhenThePhotoFails() {
        show(loader { IOException("denied") })
        compose.waitUntil(5_000) { requests.isNotEmpty() }
        compose.waitForIdle()
        compose.onNodeWithTag(AvatarTags.INITIALS).assertExists()
        compose.onNodeWithTag(AvatarTags.IMAGE).assertDoesNotExist()
    }

    @Test
    fun sendsNoRequestWithoutAnAvatarUrl() {
        show(loader(), enabled = false)
        compose.waitForIdle()
        compose.onNodeWithTag(AvatarTags.INITIALS).assertExists()
        assertEquals(emptyList<MediaRequest.Avatar>(), requests.toList())
    }

    @Test
    fun showsInitialsOutsideASession() {
        show(loader = null)
        compose.onNodeWithTag(AvatarTags.INITIALS).assertExists()
        compose.onNodeWithTag(AvatarTags.IMAGE).assertDoesNotExist()
    }

    @Test
    fun isTheIosSizeAtTheDefaultFont() {
        show(loader = null)
        compose.onNodeWithTag(AvatarTags.AVATAR).assertWidthIsEqualTo(AvatarDefaultSize).assertHeightIsEqualTo(AvatarDefaultSize)
    }

    @Test
    fun atTwiceTheFontTheAvatarIsCappedAt80Dp() {
        show(loader = null, fontScale = 2f)
        compose.onNodeWithTag(AvatarTags.AVATAR).assertWidthIsEqualTo(AvatarMaxSize).assertHeightIsEqualTo(AvatarMaxSize)
    }

    /** Shows the avatar once with its photo, then again as a new row, while the server gives [failure]. */
    private fun showAgain(failure: Exception) {
        var now: Exception? = null
        val visible = mutableStateOf(true)
        val loader = loader { now }
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                ProvideSessionImageLoader(loader) {
                    if (visible.value) Avatar(ref = "C9uWzfb7", title = "Weekend Hikers", messageId = 41L, enabled = true)
                }
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(AvatarTags.IMAGE).fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { now = failure; visible.value = false }
        compose.waitForIdle()
        compose.runOnIdle { visible.value = true }
        compose.waitUntil(5_000) { requests.size == 2 }
        // The failure arrives on the main thread a moment after the request.
        Thread.sleep(300)
        compose.waitForIdle()
    }

    @Test
    fun aPhotoThatShowedOnceStaysWhenTheServerFails() {
        showAgain(IOException("offline"))
        compose.onNodeWithTag(AvatarTags.IMAGE).assertExists()
        compose.onNodeWithTag(AvatarTags.INITIALS).assertDoesNotExist()
    }

    @Test
    fun aPhotoTheServerRefusesGoes() {
        showAgain(HttpException(NetworkResponse(code = 403)))
        compose.onNodeWithTag(AvatarTags.INITIALS).assertExists()
        compose.onNodeWithTag(AvatarTags.IMAGE).assertDoesNotExist()
    }

    @Test
    fun aRefusalReachesTheOtherAvatarsOfTheSamePhoto() = refuseBesideAShownPhoto(dropped = false)

    @Test
    fun aRefusalReachesThemAlsoWhenTheCacheDroppedThePhoto() = refuseBesideAShownPhoto(dropped = true)

    @Test
    fun aRefusalReachesAnAvatarThatLoadedThePhotoAndANewLoadBringsTheNewPhotoToAll() {
        var now: Exception? = null
        var color = Color.RED
        val avatars = mutableStateOf(1)
        val loader = loader({ color }) { now }
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                ProvideSessionImageLoader(loader) {
                    Column {
                        repeat(avatars.value) { Avatar(ref = "C9uWzfb7", title = "Weekend Hikers", messageId = 41L, enabled = true) }
                        Avatar(ref = "other", title = "Book Club", messageId = 7L, enabled = true)
                    }
                }
            }
        }
        fun count(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size
        compose.waitUntil(5_000) { count(AvatarTags.IMAGE) == 2 }
        // The first avatar stays on screen, as the list beside an open chat.
        compose.runOnIdle { now = HttpException(NetworkResponse(code = 403)); avatars.value = 2 }
        compose.waitUntil(5_000) { count(AvatarTags.INITIALS) == 2 }
        assertEquals("another photo stays", 1, count(AvatarTags.IMAGE))
        assertEquals("a refusal starts no load", 3, requests.size)
        // The server has another photo by then. The two older avatars load it too, instead of showing what they had.
        compose.runOnIdle { now = null; color = Color.BLUE; avatars.value = 3 }
        compose.waitUntil(5_000) { requests.size == 6 && count(AvatarTags.IMAGE) == 4 }
        compose.waitForIdle()
        for (place in 0..2) {
            val image = compose.onAllNodesWithTag(AvatarTags.IMAGE)[place].captureToImage().toPixelMap()
            assertTrue("avatar $place shows the new photo", image[image.width / 2, image.height / 2].blue > 0.9f)
        }
        assertEquals("and that ends there", 6, requests.size)
    }

    /** Two avatars show photos they kept. Then the server refuses one of the photos to a third avatar. */
    private fun refuseBesideAShownPhoto(dropped: Boolean) {
        var now: Exception? = null
        val shown = mutableStateOf(true)
        val third = mutableStateOf(false)
        val loader = loader { now }
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) {
                ProvideSessionImageLoader(loader) {
                    Column {
                        if (shown.value) {
                            Avatar(ref = "C9uWzfb7", title = "Weekend Hikers", messageId = 41L, enabled = true)
                            Avatar(ref = "other", title = "Book Club", messageId = 7L, enabled = true)
                        }
                        if (third.value) Avatar(ref = "C9uWzfb7", title = "Weekend Hikers", messageId = 41L, enabled = true)
                    }
                }
            }
        }
        fun count(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size
        compose.waitUntil(5_000) { count(AvatarTags.IMAGE) == 2 }
        // They come back while the server is away, and show the photos they kept.
        compose.runOnIdle { now = IOException("offline"); shown.value = false }
        compose.waitForIdle()
        compose.runOnIdle { shown.value = true }
        compose.waitUntil(5_000) { requests.size == 4 }
        Thread.sleep(300)
        compose.waitForIdle()
        assertEquals(2, count(AvatarTags.IMAGE))
        compose.runOnIdle {
            if (dropped) loader.memoryCache!!.clear()
            now = HttpException(NetworkResponse(code = 404))
            third.value = true
        }
        compose.waitUntil(5_000) { count(AvatarTags.INITIALS) == 2 }
        // The other photo stays, and a refusal asks the server for nothing more.
        assertEquals(1, count(AvatarTags.IMAGE))
        assertEquals(5, requests.size)
    }
}
