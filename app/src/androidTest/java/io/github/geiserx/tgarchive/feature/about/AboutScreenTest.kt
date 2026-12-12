package io.github.geiserx.tgarchive.feature.about

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.BuildConfig
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.feature.settings.SettingsLinks
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AboutScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val links = mutableListOf<String>()
    private var backs = 0

    private fun show(dark: Boolean = false, noBrowser: Boolean = false) {
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                override fun openUri(uri: String) {
                    if (noBrowser) throw IllegalArgumentException("no browser")
                    links += uri
                }
            }) {
                TGArchiveTheme(darkTheme = dark, dynamicColor = false) { AboutScreen(onBack = { backs++ }) }
            }
        }
    }

    private fun scrollTo(tag: String) =
        compose.onNodeWithTag(AboutTags.LIST).performScrollToNode(hasTestTag(tag))

    @Test fun showsVersionDisclosureAndGoesBack() {
        show()
        val version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        compose.onNodeWithTag(AboutTags.VERSION).assertTextContains(context.getString(R.string.about_version, version))
        compose.onNodeWithTag(AboutTags.DISCLAIMER).assertIsDisplayed()
        compose.onNodeWithTag(AboutTags.BACK).performClick()
        compose.runOnIdle { assertEquals(1, backs) }
    }

    @Test fun privacySourceLicenseAndEveryLibraryOpenTheirPages() {
        show(dark = true)
        for ((tag, url) in listOf(
            AboutTags.PRIVACY to SettingsLinks.PRIVACY,
            AboutTags.SOURCE to SettingsLinks.SOURCE,
            AboutTags.LICENSE to SettingsLinks.LICENSE,
        )) {
            scrollTo(tag)
            compose.onNodeWithTag(tag).performClick()
            compose.runOnIdle { assertEquals(url, links.last()) }
        }
        assertTrue(About.libraries.isNotEmpty())
        for (library in About.libraries) {
            val tag = AboutTags.LIBRARY + library.name
            scrollTo(tag)
            compose.onNodeWithTag(tag).assertTextContains(library.license, substring = true).performClick()
            compose.runOnIdle { assertEquals(library.url, links.last()) }
        }
    }

    @Test fun aLinkWithNoBrowserSaysSoInsteadOfCrashing() {
        show(noBrowser = true)
        scrollTo(AboutTags.LICENSE)
        compose.onNodeWithTag(AboutTags.LICENSE).performClick()
        compose.onNodeWithText(context.getString(R.string.settings_link_no_app)).assertIsDisplayed()
        compose.runOnIdle { assertTrue(links.isEmpty()) }
    }
}
