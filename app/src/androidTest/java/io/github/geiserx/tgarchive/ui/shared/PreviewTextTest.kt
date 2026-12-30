package io.github.geiserx.tgarchive.ui.shared

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.geiserx.tgarchive.R
import io.github.geiserx.tgarchive.api.model.Preview
import io.github.geiserx.tgarchive.ui.theme.TGArchiveTheme
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PreviewTextTest {
    @get:Rule
    val compose = createComposeRule()

    private val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources

    private fun show(preview: Preview?) {
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) { PreviewText(PreviewLine.of(preview)) }
        }
    }

    private fun preview(text: String?, sender: String?, kind: String, outgoing: Boolean = false, action: String? = null) =
        Preview(1, Instant.parse("2026-10-07T13:48:00Z"), text, sender, kind, outgoing, action)

    @Test
    fun aSenderComesFirstThenTheGlyphReadAsItsKindThenTheText() {
        show(preview("The clip from the ferry", "Esme", "video"))
        val video = resources.getString(R.string.preview_kind_video)
        compose.onNodeWithTag(PreviewTextTags.PREVIEW).assertTextEquals("Esme: $video The clip from the ferry")
    }

    @Test
    fun theOwnersMessageSaysYou() {
        show(preview("On it now.", "You", "text", outgoing = true))
        val you = resources.getString(R.string.preview_you)
        compose.onNodeWithTag(PreviewTextTags.PREVIEW).assertTextEquals("$you: On it now.")
    }

    @Test
    fun aServiceRowIsOneSentenceWithItsGlyph() {
        show(preview(null, "Esme", "service", action = "chat_edit_title"))
        val event = resources.getString(R.string.chat_service)
        val sentence = resources.getString(R.string.service_edit_title_unknown_actor, "Esme")
        compose.onNodeWithTag(PreviewTextTags.PREVIEW).assertTextEquals("$event $sentence")
    }

    @Test
    fun noPreviewReadsNoMessages() {
        show(null)
        compose.onNodeWithTag(PreviewTextTags.PREVIEW).assertTextEquals(resources.getString(R.string.chats_preview_empty))
    }

    @Test
    fun icuWritesListDatesInTheReadersLanguage() {
        val date = ZonedDateTime.of(2026, 9, 30, 9, 0, 0, 0, ZoneOffset.UTC)
        val spanish = RelativeDate.icu(Locale.forLanguageTag("es-ES"), RelativeDate.Skeleton.DAY_MONTH, date)
        assertTrue(spanish, spanish.startsWith("30") && spanish.contains("sept"))
        assertEquals("Sep 30", RelativeDate.icu(Locale.US, RelativeDate.Skeleton.DAY_MONTH, date))
        val time = RelativeDate.icu(Locale.US, RelativeDate.Skeleton.TIME_24, date)
        assertEquals("09:00", time)
    }

    @Test
    fun aKindWithoutTextIsReadOnce() {
        val shown = mutableStateOf(preview(null, null, "voice"))
        compose.setContent { TGArchiveTheme(dynamicColor = false) { PreviewText(PreviewLine.of(shown.value)) } }
        for (kind in MediaKindLabel.KNOWN_KINDS) for (sender in listOf(null, "Esme")) {
            compose.runOnIdle { shown.value = preview(null, sender, kind) }
            val label = resources.getString(checkNotNull(MediaKindLabel.of(kind)).title)
            val said = compose.onNodeWithTag(PreviewTextTags.PREVIEW).fetchSemanticsNode().config
                .getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ")
            assertEquals("$kind from $sender: $said", 1, said.split(label).size - 1)
        }
    }
}
