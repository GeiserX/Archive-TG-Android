package io.github.geiserx.tgarchive.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ThemeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun withoutDynamicColourTheTealSchemesFollowLightAndDark() {
        var light: ColorScheme? = null
        var dark: ColorScheme? = null
        compose.setContent {
            TGArchiveTheme(darkTheme = false, dynamicColor = false) { light = MaterialTheme.colorScheme }
            TGArchiveTheme(darkTheme = true, dynamicColor = false) { dark = MaterialTheme.colorScheme }
        }
        compose.waitForIdle()
        // The iOS AccentColor: teal 700 in light mode, teal 400 in dark mode.
        val lightScheme = checkNotNull(light)
        val darkScheme = checkNotNull(dark)
        assertEquals(Color(0xFF0F766E), lightScheme.primary)
        assertEquals(Color(0xFF2DD4BF), darkScheme.primary)
        // A real dark scheme: the icon plate, not a dimmed light background.
        assertEquals(Color(0xFF0E1621), darkScheme.background)
    }

    @Test
    fun archiveColoursAreOpaqueAndFollowTheScheme() {
        var light: ArchiveColors? = null
        var dark: ArchiveColors? = null
        compose.setContent {
            TGArchiveTheme(darkTheme = false, dynamicColor = false) { light = ArchiveTheme.colors }
            TGArchiveTheme(darkTheme = true, dynamicColor = false) { dark = ArchiveTheme.colors }
        }
        compose.waitForIdle()
        val lightColors = checkNotNull(light)
        val darkColors = checkNotNull(dark)
        for (colors in listOf(lightColors, darkColors)) {
            // Composited over the surface, so a bubble never shows what is behind it.
            assertEquals(1f, colors.bubbleOutgoing.alpha)
            assertEquals(1f, colors.selectedRow.alpha)
            assertNotEquals(colors.bubbleOutgoing, colors.bubbleIncoming)
        }
        assertNotEquals(lightColors.bubbleOutgoing, darkColors.bubbleOutgoing)
    }

    @Test
    fun theThemeUsesTheDesignedCornerRadii() {
        var shapes: Shapes? = null
        compose.setContent {
            TGArchiveTheme(dynamicColor = false) { shapes = MaterialTheme.shapes }
        }
        compose.waitForIdle()
        // Written out here, not read from Shape.kt, so a changed radius fails.
        val expected = Shapes(
            extraSmall = RoundedCornerShape(4.dp),
            small = RoundedCornerShape(6.dp),
            medium = RoundedCornerShape(12.dp),
            large = RoundedCornerShape(18.dp),
            extraLarge = RoundedCornerShape(28.dp),
        )
        assertEquals(expected, shapes)
    }
}
