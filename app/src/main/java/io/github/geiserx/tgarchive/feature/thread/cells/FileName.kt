package io.github.geiserx.tgarchive.feature.thread.cells

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints

/** A line can break here, and nothing shows. */
private const val BREAK = "\u200B"

/** The ending of a file name, dot included, or null when what follows the last dot is no ending. */
internal fun fileEnding(name: String): String? {
    val dot = name.lastIndexOf('.')
    return name.substring(dot.coerceAtLeast(0)).takeIf { dot > 0 && it.length in 2..8 && it.drop(1).all(Char::isLetterOrDigit) }
}

/** A file name on two lines at most. Its ending never breaks, and a longer name gives way before it. */
@Composable
internal fun FileName(name: String, style: TextStyle, modifier: Modifier = Modifier) {
    val ending = fileEnding(name) ?: return Text(name, modifier, maxLines = 2, overflow = TextOverflow.Ellipsis, style = style)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val shown = remember(name, style, width, measurer) {
            val stem = name.removeSuffix(ending)
            fun fits(text: String) = !measurer.measure(text, style, maxLines = 2, constraints = Constraints(maxWidth = width)).hasVisualOverflow
            fun cut(length: Int) = stem.take(length).trimEnd { it.isWhitespace() || it.isHighSurrogate() } + "…" + BREAK + ending
            val whole = stem + BREAK + ending
            if (fits(whole)) whole else {
                var low = 0
                var high = stem.length - 1
                while (low < high) {
                    val middle = (low + high + 1) / 2
                    if (fits(cut(middle))) low = middle else high = middle - 1
                }
                cut(low)
            }
        }
        // TalkBack reads the name itself.
        Text(shown, Modifier.semantics { text = AnnotatedString(name) }, maxLines = 2, style = style)
    }
}
