package io.github.geiserx.tgarchive.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import io.github.geiserx.tgarchive.feature.thread.cells.CapsuleScrim
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG AA, 4.5:1, for every text the app sets on its own surfaces. */
class ArchiveColorsTest {
    private fun contrast(a: Color, b: Color): Float {
        val (high, low) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (high + 0.05f) / (low + 0.05f)
    }

    @Test fun textIsReadableOnEverySurface() {
        for ((name, scheme) in listOf("light" to LightColors, "dark" to DarkColors)) {
            val colors = archiveColorsFor(scheme, darkTheme = name == "dark")
            val surfaces = mapOf(
                "incoming" to colors.bubbleIncoming, "outgoing" to colors.bubbleOutgoing,
                "thread" to colors.threadBackground, "header" to colors.threadHeader,
                "page" to colors.page, "card" to colors.card, "field" to colors.field,
                "capsule" to colors.serviceCapsule, "selected row" to colors.selectedRow,
                "quote on incoming" to colors.bubbleInset.compositeOver(colors.bubbleIncoming),
                "quote on outgoing" to colors.bubbleInset.compositeOver(colors.bubbleOutgoing),
            )
            for ((surface, back) in surfaces) for (text in listOf("text", "secondary", "accent")) {
                val front = when {
                    text == "text" -> scheme.onSurface
                    text == "secondary" -> scheme.onSurfaceVariant
                    surface.startsWith("quote") -> colors.insetAccent
                    else -> scheme.primary
                }
                if (text == "accent" && surface in setOf("field", "capsule", "selected row")) continue // never set there
                val ratio = contrast(front, back)
                assertTrue("$name: $text on $surface is $ratio", ratio >= 4.5f)
            }
        }
    }

    @Test fun theTimeIsReadableOnAnyPicture() {
        for (picture in listOf(Color.White, Color.Black, Color.Yellow)) {
            assertTrue(contrast(Color.White, CapsuleScrim.compositeOver(picture)) >= 4.5f)
        }
    }

    @Test fun bubblesStandOutFromTheThread() {
        for (scheme in listOf(LightColors, DarkColors)) {
            val colors = archiveColorsFor(scheme, darkTheme = scheme === DarkColors)
            assertTrue(colors.bubbleIncoming != colors.threadBackground && colors.bubbleOutgoing != colors.bubbleIncoming)
        }
    }
}
