package io.github.geiserx.tgarchive.feature.media

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A photo that fits the screen, zooms with a pinch or a double tap, and pans
 * while zoomed. At zoom 1 a one-finger drag is left to the pager, so a swipe
 * moves to the next item. A new container size (a rotation, a fold) fits the
 * photo again, so a turned photo is never stranded off screen.
 */
@Composable
fun ZoomableImage(
    painter: Painter,
    contentDescription: String,
    onZoomChange: (Boolean) -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var container by remember { mutableStateOf(Size.Zero) }
    var zoom by remember { mutableStateOf(Zoom()) }
    val animation = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // The double-tap animation; a new size or a pinch takes over from it.
    var animating by remember { mutableStateOf<Job?>(null) }
    val image = painter.intrinsicSize.takeIf { it.usable() } ?: container
    val zoomChanged by rememberUpdatedState(onZoomChange)
    val tapped by rememberUpdatedState(onTap)

    LaunchedEffect(zoom.zoomed) { zoomChanged(zoom.zoomed) }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged {
                val size = it.toSize()
                if (size != container) {
                    animating?.cancel()
                    container = size
                    zoom = Zoom()
                }
            }
            .pointerInput(image, container) {
                detectTapGestures(
                    onTap = { tapped() },
                    onDoubleTap = { tap ->
                        val from = zoom
                        val to = ZoomMath.doubleTap(from, tap, image, container)
                        animating?.cancel()
                        animating = scope.launch {
                            animation.snapTo(0f)
                            animation.animateTo(1f) {
                                zoom = Zoom(
                                    scale = from.scale + (to.scale - from.scale) * value,
                                    offset = from.offset + (to.offset - from.offset) * value,
                                )
                            }
                        }
                    },
                )
            }
            .pointerInput(image, container) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        // One finger at zoom 1 belongs to the pager.
                        if (fingers >= 2 || zoom.zoomed) {
                            animating?.cancel()
                            val factor = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (factor != 1f || pan != Offset.Zero) {
                                zoom = ZoomMath.transform(zoom, centroid.takeIf { it.isValid() } ?: Offset.Zero,
                                    pan, factor, image, container)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        Image(
            painter = painter,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .semantics { role = Role.Image }
                .testTag(MediaViewerTags.PHOTO)
                .graphicsLayer {
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    translationX = zoom.offset.x
                    translationY = zoom.offset.y
                },
        )
    }
}

private fun Size.usable() = isSpecified && width > 0f && height > 0f
