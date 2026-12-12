package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import io.github.geiserx.tgarchive.api.model.Entity
import org.junit.Assert.*
import org.junit.Test

class EntityTextTest {
    @Test fun preservesUtf16OffsetsAndOverlappingStyles() {
        val text = " ⭐🚀 XY "
        val result = entityText(text, listOf(
            Entity("bold", 2, 5), Entity("italic", 5, 2), Entity("code", 5, 1),
            Entity("bold", 2, 1), Entity("bold", 3, 2), Entity("pre", -1, 3),
            Entity("mention", 1, Int.MAX_VALUE), Entity("future", 0, 1), Entity("custom_emoji", 2, 2),
        ), Color.Blue)
        assertEquals(text, result.text)
        assertEquals(3, result.spanStyles.size)
        assertEquals(FontWeight.Bold, result.spanStyles[0].item.fontWeight)
        assertEquals(FontStyle.Italic, result.spanStyles[1].item.fontStyle)
        assertEquals(FontFamily.Monospace, result.spanStyles[2].item.fontFamily)
    }

    @Test fun linksAreOptInAndSpoilersHideLinkTargets() {
        val entities = listOf(Entity("spoiler", 0, 2), Entity("text_url", 0, 2, "example.org"))
        val masked = entityText("go", entities, Color.Blue) {}
        assertEquals("██", masked.text)
        assertTrue(masked.getLinkAnnotations(0, 2).single().item is LinkAnnotation.Clickable)
        val shown = entityText("go", entities, Color.Blue)
        assertEquals("https://example.org", (shown.getLinkAnnotations(0, 2).single().item as LinkAnnotation.Url).url)
        assertEquals("https://example.org/a", safeLink("example.org/a"))
        assertEquals("mailto:a@example.org", safeLink("mailto:a@example.org"))
        for (bad in listOf("tg://open", "javascript:alert(1)", "http:///a", "a b", "file:///tmp", "https://a..b")) {
            assertNull(bad, safeLink(bad))
        }
    }
}
