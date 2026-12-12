package io.github.geiserx.tgarchive.ui.shared

import android.graphics.Bitmap
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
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
import io.github.geiserx.tgarchive.api.MediaRequest
import io.github.geiserx.tgarchive.ui.navigation.ProvideSessionImageLoader
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.util.Collections
import org.junit.Assert.assertEquals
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
    private fun loader(fail: Boolean = false) = ImageLoader.Builder(context)
        .components {
            add(Fetcher.Factory<MediaRequest.Avatar> { data, _, _ ->
                Fetcher {
                    requests += data
                    if (fail) error("denied")
                    ImageFetchResult(
                        image = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImage(),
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
        show(loader(fail = true))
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
}
