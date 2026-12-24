package io.github.litecast.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import io.github.litecast.lyrics.LyricLine
import io.github.litecast.lyrics.activeLyric

@Composable
internal fun LyricViewport(lines: List<LyricLine>, position: Long, screenWidth: Dp, modifier: Modifier) {
    val active = activeLyric(lines, position)
    // Fire TV / older Android GPU paths can flicker when a scrolling LazyColumn is
    // rendered to an offscreen texture and blended through DstIn each frame.
    BoxWithConstraints(modifier.clipToBounds()) {
        val list = rememberLazyListState()
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val inset = screenWidth * .0048f
        val minimum = screenWidth * .0525f
        val textWidth = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
        val activeSize = (screenWidth.value * .03488f).sp
        val quietSize = (screenWidth.value * .0218f).sp
        val accent = Tv.Title.copy(fontSize = activeSize, lineHeight = activeSize * 1.35f,
            lineBreak = LineBreak.Heading, fontWeight = FontWeight.Bold, color = Color.White)
        val quiet = Tv.Title.copy(fontSize = quietSize, lineHeight = quietSize * 1.35f, color = Color.White.copy(alpha = .38f))

        val activeText = lines.getOrNull(active)?.text.orEmpty()
        val highlighted = remember(activeText, accent, textWidth, measurer) {
            measurer.fitLyric(activeText, accent, textWidth, highlighted = true)
        }

        LazyColumn(Modifier.fillMaxSize(), state = list, userScrollEnabled = false,
            contentPadding = PaddingValues(vertical = maxHeight / 2)) {
            itemsIndexed(lines) { index, cue ->
                val current = index == active
                val (text, style) = if (current) highlighted else remember(cue.text, quiet, textWidth, measurer) {
                    measurer.fitLyric(cue.text, quiet, textWidth, highlighted = false)
                }
                Box(Modifier.fillMaxWidth().heightIn(min = minimum).padding(vertical = inset)
                    .semantics { selected = current }, contentAlignment = Alignment.CenterStart) {
                    Text(text, Modifier.fillMaxWidth(), style = style, textAlign = TextAlign.Left)
                }
            }
        }

        LaunchedEffect(lines, active, highlighted, textWidth, maxHeight, density) {
            if (active < 0) {
                list.scrollToItem(0)
            } else {
                val (text, style) = highlighted
                val height = measurer.measure(text, style = style,
                    constraints = Constraints(maxWidth = textWidth)).size.height
                val half = with(density) { maxOf(minimum.roundToPx(), height + 2 * inset.roundToPx()) / 2 }
                list.scrollToItem(active, half)
            }
        }
    }
}

private fun TextMeasurer.fitLyric(
    text: String, style: TextStyle, width: Int, highlighted: Boolean,
): Pair<String, TextStyle> {
    // Keep a bound on single-line measurement for malformed LRC documents.
    if (text.length > 512 || text.none { it in '\u3400'..'\u9fff' }) return text to style
    val original = measure(text, style, softWrap = false)
    if (original.size.width <= width) return text to style

    val size = if (highlighted) style.fontSize * .92f else style.fontSize
    val multiline = style.copy(fontSize = size, lineHeight = size * 1.48f, lineBreak = LineBreak.Heading)
    val layout = if (highlighted) measure(text, multiline, softWrap = false) else original
    val balanced = balanceLyric(text, width) { layout.getHorizontalPosition(it, usePrimaryDirection = true) }
    return balanced to multiline
}
