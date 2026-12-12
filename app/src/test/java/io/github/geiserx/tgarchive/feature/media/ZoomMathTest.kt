package io.github.geiserx.tgarchive.feature.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomMathTest {
    // A 4000 x 3000 photo on a 1000 x 2000 portrait screen fits at 1000 x 750.
    private val photo = Size(4000f, 3000f)
    private val portrait = Size(1000f, 2000f)

    private fun assertOffset(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 0.01f)
        assertEquals(expected.y, actual.y, 0.01f)
    }

    @Test fun fitsKeepingTheShape() {
        assertEquals(Size(1000f, 750f), ZoomMath.fitted(photo, portrait))
        val landscape = ZoomMath.fitted(photo, Size(2000f, 1000f))
        assertEquals(1333.33f, landscape.width, 0.01f)
        assertEquals(1000f, landscape.height, 0.01f)
        assertEquals(Size.Zero, ZoomMath.fitted(Size.Zero, portrait))
    }

    @Test fun zoomsToThePhotosOwnPixelsButAtLeastFourTimes() {
        assertEquals(4f, ZoomMath.maxScale(photo, portrait))
        assertEquals(8f, ZoomMath.maxScale(Size(8000f, 6000f), portrait))
        assertEquals(4f, ZoomMath.maxScale(Size(100f, 100f), portrait))
    }

    @Test fun panStaysInsideThePhoto() {
        // At 2x the photo is 2000 x 1500: 500 px of slack each side across, none down (1500 < 2000).
        val clamped = ZoomMath.clamp(Zoom(2f, Offset(900f, 300f)), photo, portrait)
        assertOffset(Offset(500f, 0f), clamped.offset)
        assertEquals(1f, ZoomMath.clamp(Zoom(0.2f, Offset(50f, 50f)), photo, portrait).scale)
        assertEquals(4f, ZoomMath.clamp(Zoom(10f), photo, portrait).scale)
    }

    @Test fun aPinchKeepsThePointUnderTheFingers() {
        val centroid = Offset(800f, 1000f)
        val zoom = ZoomMath.transform(Zoom(), centroid, Offset.Zero, 2f, photo, portrait)
        assertEquals(2f, zoom.scale)
        // The point 300 px right of centre moves to 600 px, so the photo shifts 300 px left.
        assertOffset(Offset(-300f, 0f), zoom.offset)
        val panned = ZoomMath.transform(zoom, centroid, Offset(100f, 0f), 1f, photo, portrait)
        assertOffset(Offset(-200f, 0f), panned.offset)
    }

    @Test fun doubleTapTogglesBetweenFitAndTwoAndAHalfAtThePoint() {
        val zoomed = ZoomMath.doubleTap(Zoom(), Offset(700f, 1000f), photo, portrait)
        assertEquals(2.5f, zoomed.scale)
        assertTrue(zoomed.zoomed)
        assertOffset(Offset(-300f, 0f), zoomed.offset)
        val back = ZoomMath.doubleTap(zoomed, Offset(10f, 10f), photo, portrait)
        assertEquals(Zoom(), back)
        assertFalse(back.zoomed)
    }

    @Test fun anEmptyContainerNeverMoves() {
        val zoom = ZoomMath.transform(Zoom(), Offset(5f, 5f), Offset(40f, 40f), 2f, photo, Size.Zero)
        assertEquals(Offset.Zero, zoom.offset)
    }
}
