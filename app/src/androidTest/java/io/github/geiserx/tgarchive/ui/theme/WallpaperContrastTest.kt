package io.github.geiserx.tgarchive.ui.theme

import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** `ArchiveColorsTest` for the colours this device takes from its wallpaper: a link card and a reply quote, 4.5:1. */
@RunWith(AndroidJUnit4::class)
class WallpaperContrastTest {
    private fun contrast(a: Color, b: Color): Float {
        val (high, low) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (high + 0.05f) / (low + 0.05f)
    }

    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.S)
    @Test
    fun aQuoteAndACardAreReadableInBothBubbles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (dark in listOf(false, true)) {
            val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            val colors = archiveColorsFor(scheme, dark)
            for ((bubble, back) in listOf("outgoing" to colors.bubbleOutgoing, "incoming" to colors.bubbleIncoming)) {
                val inset = colors.bubbleInset.compositeOver(back)
                for ((words, front) in listOf("name" to colors.insetAccent, "text" to scheme.onSurface)) {
                    val ratio = contrast(front, inset)
                    assertTrue("dark=$dark: $words on $bubble is $ratio", ratio >= 4.5f)
                }
            }
        }
    }
}
