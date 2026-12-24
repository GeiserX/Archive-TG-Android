package io.github.geiserx.tgarchive.feature.thread

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.geiserx.tgarchive.ui.theme.ArchiveShape

/** A run's bubbles sit closer and share tighter corners on the sender's side. */
internal fun bubbleShape(outgoing: Boolean, first: Boolean, last: Boolean): RoundedCornerShape {
    val top = if (first) ArchiveShape.bubbleRadius else ArchiveShape.bubbleJoinedRadius
    val bottom = if (last) ArchiveShape.bubbleRadius else ArchiveShape.bubbleJoinedRadius
    val outer = ArchiveShape.bubbleRadius
    return if (outgoing) RoundedCornerShape(topStart = outer, topEnd = top, bottomEnd = bottom, bottomStart = outer)
    else RoundedCornerShape(topStart = top, topEnd = outer, bottomEnd = outer, bottomStart = bottom)
}

/** Marks a [BubbleColumn] child that reaches the bubble's edges: a picture. It sets the bubble's width. */
internal fun Modifier.bubbleEdge(): Modifier = layoutId(BubbleSlot.EDGE)

/** Marks a [BubbleColumn] child that is as wide as the bubble turns out: a reply quote. */
internal fun Modifier.bubbleStretch(): Modifier = layoutId(BubbleSlot.STRETCH)

private enum class BubbleSlot { EDGE, STRETCH }

/**
 * The inside of a bubble. Everything is padded except a [bubbleEdge] child,
 * which touches the sides, and the top or bottom when it is the first or last
 * child. The last child is at least as wide as the rest, so the time it ends
 * with always stands at the bubble's end.
 */
@Composable
internal fun BubbleColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { children, constraints ->
        val side = 12.dp.roundToPx()
        val edge = 8.dp.roundToPx()
        val gap = 6.dp.roundToPx()
        val max = constraints.maxWidth
        val placed = arrayOfNulls<Placeable>(children.size)
        val picture = children.indexOfFirst { it.layoutId == BubbleSlot.EDGE }
        if (picture >= 0) placed[picture] = children[picture].measure(Constraints(maxWidth = max))
        val limit = placed.getOrNull(picture)?.width ?: max
        val inner = if (limit == Constraints.Infinity) limit else (limit - 2 * side).coerceAtLeast(0)
        // The picture decides; without one, the widest child does.
        var width = if (picture >= 0) inner else (constraints.minWidth - 2 * side).coerceAtLeast(0)
        children.forEachIndexed { i, child ->
            if (i == picture || i == children.lastIndex && child.layoutId != BubbleSlot.STRETCH) return@forEachIndexed
            width = maxOf(width, if (child.layoutId == BubbleSlot.STRETCH) child.maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(inner)
            else child.measure(Constraints(maxWidth = inner)).also { placed[i] = it }.width)
        }
        val last = children.lastIndex
        if (last >= 0 && placed[last] == null && children[last].layoutId != BubbleSlot.STRETCH) {
            placed[last] = children[last].measure(Constraints(minWidth = width, maxWidth = inner)).also { width = maxOf(width, it.width) }
        }
        children.forEachIndexed { i, child -> if (placed[i] == null) placed[i] = child.measure(Constraints.fixedWidth(width)) }

        val tops = IntArray(children.size)
        var y = if (picture == 0) 0 else edge
        placed.forEachIndexed { i, child ->
            if (i > 0) y += if (i == picture || i - 1 == picture) edge else gap
            tops[i] = y
            y += child?.height ?: 0
        }
        if (children.isNotEmpty() && picture != last) y += edge
        layout(width + 2 * side, y) {
            placed.forEachIndexed { i, child -> child?.placeRelative(if (i == picture) 0 else side, tops[i]) }
        }
    }
}

/** Items that wrap onto lines, with [footer] at the end of the last line, or under it when it does not fit. */
@Composable
internal fun FlowWithFooter(
    footer: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    gap: Dp = 4.dp,
    content: @Composable () -> Unit,
) {
    Layout(listOf(content, footer ?: {}), modifier) { (items, ends), constraints ->
        val space = gap.roundToPx()
        val max = constraints.maxWidth
        val loose = Constraints(maxWidth = max)
        val end = ends.map { it.measure(loose) }.firstOrNull()
        val lines = mutableListOf<MutableList<Placeable>>()
        var used = 0
        for (item in items) {
            val child = item.measure(loose)
            if (lines.isEmpty() || used + space + child.width > max) {
                lines += mutableListOf(child)
                used = child.width
            } else {
                lines.last() += child
                used += space + child.width
            }
        }
        val inline = end != null && lines.isNotEmpty() && used + 2 * space + end.width <= max
        val widest = lines.maxOfOrNull { line -> line.sumOf { it.width } + space * (line.size - 1) } ?: 0
        val width = maxOf(constraints.minWidth, widest, if (inline) used + 2 * space + end.width else end?.width ?: 0)
        val heights = lines.map { line -> line.maxOf { it.height } }.toMutableList()
        if (inline) heights[heights.lastIndex] = maxOf(heights.last(), end.height)
        val body = heights.sum() + space * (heights.size - 1).coerceAtLeast(0)
        val height = if (end == null || inline) body else body + (if (lines.isEmpty()) 0 else space) + end.height
        layout(width, height) {
            var y = 0
            lines.forEachIndexed { i, line ->
                var x = 0
                for (child in line) {
                    child.placeRelative(x, y + (heights[i] - child.height) / 2)
                    x += child.width + space
                }
                y += heights[i] + space
            }
            end?.placeRelative(width - end.width, height - end.height)
        }
    }
}

/** What the text under [TextWithFooter] measured to. Written while it is measured, read right after. */
internal class LastLine {
    var result: TextLayoutResult? = null
}

/**
 * A message's text and its time. The time stands on the last line when there
 * is room after the words and it is no taller than that line, otherwise under it.
 */
@Composable
internal fun TextWithFooter(
    footer: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    text: @Composable (LastLine) -> Unit,
) {
    val lastLine = remember { LastLine() }
    Layout(listOf({ text(lastLine) }, footer), modifier) { (words, ends), constraints ->
        val gap = 10.dp.roundToPx()
        val loose = Constraints(maxWidth = constraints.maxWidth)
        val body = words.first().measure(loose)
        val end = ends.first().measure(loose)
        val result = lastLine.result
        val used = result?.lastLineWidth(layoutDirection) ?: constraints.maxWidth
        val inline = used <= constraints.maxWidth - gap - end.width && (result == null || end.height <= result.lastLineHeight())
        val width = maxOf(constraints.minWidth, body.width, if (inline) used + gap + end.width else end.width)
        val height = if (inline) maxOf(body.height, end.height) else body.height + end.height
        layout(width, height) {
            body.placeRelative(0, 0)
            end.placeRelative(width - end.width, height - end.height)
        }
    }
}

private fun TextLayoutResult.lastLineHeight(): Int {
    val line = lineCount - 1
    return if (line < 0) Int.MAX_VALUE else kotlin.math.ceil(getLineBottom(line) - getLineTop(line)).toInt()
}

/** How far the last line reaches from the side the text starts at. A paragraph always runs the way the layout does. */
private fun TextLayoutResult.lastLineWidth(direction: LayoutDirection): Int {
    val line = lineCount - 1
    if (line < 0) return 0
    val width = if (direction == LayoutDirection.Rtl) size.width - getLineLeft(line) else getLineRight(line)
    return kotlin.math.ceil(width).toInt()
}
