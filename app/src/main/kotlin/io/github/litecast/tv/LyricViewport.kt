package io.github.litecast.tv

import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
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
import kotlin.math.abs

@Composable
internal fun LyricViewport(lines: List<LyricLine>, position: Long, duration: Long, brightness: Float,
                           screenWidth: Dp, modifier: Modifier) {
    val active = activeLyric(lines, position)
    BoxWithConstraints(modifier.graphicsLayer {
        alpha = brightness
        compositingStrategy = CompositingStrategy.Offscreen
        clip = true
    }.drawWithCache {
        val fade = Brush.verticalGradient(0f to Color.Transparent, .21f to Color.Black,
            .79f to Color.Black, 1f to Color.Transparent)
        onDrawWithContent { drawContent(); drawRect(fade, blendMode = BlendMode.DstIn) }
    }) {
        val list = rememberLazyListState()
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val inset = screenWidth * .0048f
        val minimum = screenWidth * .0525f
        val textWidth = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
        val activeSize = (screenWidth.value * .0305f).sp
        val quietSize = (screenWidth.value * .0206f).sp
        val accent = Tv.Title.copy(fontSize = activeSize, lineHeight = activeSize * 1.35f,
            lineBreak = LineBreak.Heading, fontWeight = FontWeight.SemiBold, color = Color.White)
        // Sung lines fade back, unsung lines sit dimmest, exactly like a phone karaoke view.
        val past = Tv.Title.copy(fontSize = quietSize, lineHeight = quietSize * 1.35f,
            color = Color.White.copy(alpha = .30f))
        val quiet = Tv.Title.copy(fontSize = quietSize, lineHeight = quietSize * 1.35f,
            color = Color.White.copy(alpha = .19f))

        val activeText = lines.getOrNull(active)?.text.orEmpty()
        val highlighted = remember(activeText, accent, textWidth, measurer) {
            measurer.fitLyric(activeText, accent, textWidth, highlighted = true)
        }
        // Karaoke fill: the current line is brightened left-to-right between its own timestamp
        // and the next one, so the not-yet-sung tail stays pale.
        val fill = if (active >= 0) {
            val start = lines[active].timeMs
            val end = lines.getOrNull(active + 1)?.timeMs?.takeIf { it > start }
                ?: duration.takeIf { it > start } ?: (start + 4_000L)
            ((position - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
        } else 0f

        LazyColumn(Modifier.fillMaxSize(), state = list, userScrollEnabled = false,
            contentPadding = PaddingValues(vertical = maxHeight / 2)) {
            itemsIndexed(lines) { index, cue ->
                val current = index == active
                val style = when {
                    current -> highlighted.second
                    index < active -> past
                    else -> quiet
                }
                val text = if (current) highlighted.first else remember(cue.text, style, textWidth, measurer) {
                    measurer.fitLyric(cue.text, style, textWidth, highlighted = false).first
                }
                Box(Modifier.fillMaxWidth().heightIn(min = minimum).padding(vertical = inset)
                    .semantics { selected = current }, contentAlignment = Alignment.CenterStart) {
                    if (current) {
                        KaraokeLine(text, style, fill)
                    } else {
                        Text(text, Modifier.fillMaxWidth(), style = style, textAlign = TextAlign.Left)
                    }
                }
            }
        }

        var previous by remember(lines) { mutableIntStateOf(-1) }
        LaunchedEffect(lines, active, highlighted, textWidth, maxHeight, density) {
            if (active < 0) {
                list.scrollToItem(0)
            } else {
                val (text, style) = highlighted
                val height = measurer.measure(text, style = style,
                    constraints = Constraints(maxWidth = textWidth)).size.height
                val half = with(density) { maxOf(minimum.roundToPx(), height + 2 * inset.roundToPx()) / 2 }
                withFrameNanos { }
                val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == active }
                if (row != null && previous >= 0 && abs(active - previous) == 1) {
                    list.animateScrollBy((row.offset + half).toFloat(), tween(180))
                }
                list.scrollToItem(active, half)
            }
            previous = active
        }
    }
}

/** Current line drawn twice: a pale base plus a bright copy clipped to the sung fraction.
 *  Long lines wrap, so the fill advances row by row instead of across the whole box. */
@Composable
private fun KaraokeLine(text: String, style: TextStyle, progress: Float) {
    val rows = text.count { it == '\n' } + 1
    Box {
        Text(text, Modifier.fillMaxWidth(), style = style.copy(color = Color.White.copy(alpha = .26f)),
            textAlign = TextAlign.Left)
        Text(text, Modifier.fillMaxWidth().drawWithContent {
            if (progress >= 1f) {
                drawContent()
            } else {
                val rowHeight = size.height / rows
                val sung = progress * rows
                for (row in 0 until rows) {
                    val part = (sung - row).coerceIn(0f, 1f)
                    if (part <= 0f) continue
                    clipRect(0f, rowHeight * row, size.width * part, rowHeight * (row + 1)) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
        }, style = style.copy(color = Color.White), textAlign = TextAlign.Left)
    }
}

private fun TextMeasurer.fitLyric(    text: String, style: TextStyle, width: Int, highlighted: Boolean,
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
