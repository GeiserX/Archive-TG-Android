package io.github.geiserx.tgarchive.feature.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import kotlin.math.min

/**
 * The zoom of one photo in the viewer, as iOS `ZoomingScrollView` does it:
 * zoom 1 fits the whole photo and centres it, a pinch zooms up to the photo's
 * own pixels (at least 4x), a pan stays inside the photo, and a double tap
 * toggles between fit and 2.5x at the tapped point.
 *
 * [offset] moves the photo from the centre of the container, in pixels.
 */
data class Zoom(val scale: Float = 1f, val offset: Offset = Offset.Zero) {
    val zoomed: Boolean get() = scale > 1.001f
}

object ZoomMath {
    const val DOUBLE_TAP_SCALE = 2.5f
    const val MIN_MAX_SCALE = 4f

    /** The photo's size at zoom 1: as large as fits [container], keeping its shape. */
    fun fitted(image: Size, container: Size): Size {
        if (!image.isUsable() || !container.isUsable()) return Size.Zero
        val scale = min(container.width / image.width, container.height / image.height)
        return Size(image.width * scale, image.height * scale)
    }

    /** At least 4x, and more when the photo has more pixels than the fitted size shows. */
    fun maxScale(image: Size, container: Size): Float {
        val fit = fitted(image, container)
        if (!fit.isUsable()) return MIN_MAX_SCALE
        return max(MIN_MAX_SCALE, image.width / fit.width)
    }

    /** Keeps the photo's edges from leaving the screen; a side smaller than the container stays centred. */
    fun clamp(zoom: Zoom, image: Size, container: Size): Zoom {
        val fit = fitted(image, container)
        val scale = zoom.scale.coerceIn(1f, maxScale(image, container))
        if (!fit.isUsable()) return Zoom(scale, Offset.Zero)
        val limitX = max(0f, (fit.width * scale - container.width) / 2)
        val limitY = max(0f, (fit.height * scale - container.height) / 2)
        return Zoom(scale, Offset(zoom.offset.x.coerceIn(-limitX, limitX), zoom.offset.y.coerceIn(-limitY, limitY)))
    }

    /**
     * A pinch by [factor] around [centroid] plus a drag by [pan]. The point under
     * the fingers stays under them. [centroid] is relative to the container's top left.
     */
    fun transform(zoom: Zoom, centroid: Offset, pan: Offset, factor: Float, image: Size, container: Size): Zoom {
        val centre = Offset(container.width / 2, container.height / 2)
        val target = (zoom.scale * factor).coerceIn(1f, maxScale(image, container))
        val applied = target / zoom.scale
        val point = centroid - centre
        val offset = point - (point - zoom.offset) * applied + pan
        return clamp(Zoom(target, offset), image, container)
    }

    /** Fit again when zoomed, otherwise 2.5x (or the maximum, if lower) with [tap] staying where it was. */
    fun doubleTap(zoom: Zoom, tap: Offset, image: Size, container: Size): Zoom {
        if (zoom.zoomed) return Zoom()
        val factor = min(DOUBLE_TAP_SCALE, maxScale(image, container))
        return transform(Zoom(), tap, Offset.Zero, factor, image, container)
    }

    private fun Size.isUsable() = width > 0f && height > 0f && width.isFinite() && height.isFinite()
}
