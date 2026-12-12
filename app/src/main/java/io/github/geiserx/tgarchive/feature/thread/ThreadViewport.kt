package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlin.math.abs

internal fun IntSize.changedFrom(other: IntSize, density: Float): Boolean =
    width > 0 && height > 0 && (abs(width - other.width) > density || abs(height - other.height) > density)

/** Save ID and pixel offset only. The window itself stays in the route's ViewModel. */
internal class ThreadViewport(
    manual: Boolean = false,
    var top: Long? = null,
    var offset: Int = 0,
) : NestedScrollConnection {
    var manual by mutableStateOf(manual)
        private set
    val manualTop: Long? get() = if (manual) top else null
    var ready by mutableStateOf(false)
    var measured by mutableStateOf(IntSize.Zero)
    var takeover by mutableIntStateOf(0)
        private set

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y != 0f) {
            if (!manual || !ready) takeover++
            manual = true
            ready = true
        }
        return Offset.Zero
    }

    companion object {
        val Saver = listSaver<ThreadViewport, Any>(
            save = { listOf(it.manual, it.top != null, it.top ?: 0L, it.offset) },
            restore = { ThreadViewport(it[0] as Boolean, if (it[1] as Boolean) it[2] as Long else null, it[3] as Int) },
        )
    }
}

/** Placement is driven by navigation and measured size, never by the list's scroll offset. */
@Composable
internal fun rememberThreadViewport(
    list: LazyListState,
    placement: Placement,
    window: MessageWindow,
): ThreadViewport {
    val viewport = rememberSaveable(placement.serial, saver = ThreadViewport.Saver) { ThreadViewport() }
    val density = LocalDensity.current.density
    val latest by rememberUpdatedState(window)
    LaunchedEffect(list, viewport, density) {
        var handled = viewport.takeover
        snapshotFlow { list.layoutInfo.viewportSize to viewport.takeover }
            .filter { (size, _) -> size.width > 0 && size.height > 0 }
            .collectLatest { (size, takeover) ->
                if (handled != takeover) {
                    handled = takeover
                    viewport.measured = size
                    viewport.ready = true
                    return@collectLatest
                }
                val manual = viewport.manual
                if (viewport.ready && !size.changedFrom(viewport.measured, density)) return@collectLatest
                viewport.ready = false
                // Cancel this placement on another size change and keep the original target.
                withFrameNanos { }
                snapshotFlow { list.layoutInfo.totalItemsCount == latest.messages.size }.first { it }
                val rows = latest
                val id = if (manual) viewport.top else placement.anchor
                val index = id?.let(rows::indexOf)?.takeIf { it >= 0 }
                if (manual) {
                    if (index != null) list.scrollToItem(index, viewport.offset)
                } else {
                    list.place(index ?: rows.messages.lastIndex, center = index != null)
                }
                viewport.measured = size
                viewport.ready = true
            }
    }
    LaunchedEffect(list, viewport, density) {
        snapshotFlow {
            val info = list.layoutInfo
            val top = info.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }
            if (!viewport.ready || info.viewportSize.changedFrom(viewport.measured, density) || top == null) null
            else (top.key as? Long)?.let { it to list.firstVisibleItemScrollOffset }
        }.collect { position ->
            if (position != null) {
                viewport.top = position.first
                viewport.offset = position.second
            }
        }
    }
    return viewport
}

private suspend fun LazyListState.place(index: Int, center: Boolean) {
    if (index < 0) return
    scrollToItem(index)
    // Measure the actual row, including its day header and any variable-height caption.
    repeat(2) {
        withFrameNanos { }
        val info = layoutInfo
        val row = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        val space = info.viewportSize.height - row.size
        val desired = if (center) (space / 2).coerceAtLeast(0) else space
        val delta = row.offset - desired
        if (abs(delta) <= 1 || abs(scrollBy(delta.toFloat())) < 1f) return
    }
}
