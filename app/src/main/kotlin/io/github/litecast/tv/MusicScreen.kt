package io.github.litecast.tv

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.core.graphics.scale
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jqssun.airplay.Prefs
import io.github.jqssun.airplay.get
import io.github.jqssun.airplay.observe
import io.github.jqssun.airplay.R
import io.github.jqssun.airplay.audio.TrackInfo
import io.github.jqssun.airplay.service.AirPlayService
import io.github.jqssun.airplay.service.VideoPlaybackInfo
import io.github.litecast.diagnostics.Diagnostics
import io.github.litecast.lyrics.LrcParser
import io.github.litecast.lyrics.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

@Composable
internal fun AirPlayMusic(svc: AirPlayService, onBack: () -> Unit) {
    val track = svc.trackInfo.collectOr(TrackInfo())
    val duration = svc.durationMs.collectOr(0L)
    val playing = svc.playing.collectOr(true)
    val position by produceState(svc.currentPositionMs(), svc) {
        while (true) { value = svc.currentPositionMs(); delay(200) }
    }
    val prefs = LocalContext.current.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE)
    val name by remember(prefs) { prefs.observe { this[Prefs.SERVER_NAME] } }.collectAsState(prefs[Prefs.SERVER_NAME])
    BackHandler(onBack = onBack)
    // AirPlay audio metadata carries title, artist, album and artwork - never lyrics.
    MusicWithLyrics(track, position, duration, playing, stringResource(R.string.lc_player_music, name), false, onBack)
}

@Composable
internal fun DlnaMusic(svc: AirPlayService, title: String, info: VideoPlaybackInfo, onBack: () -> Unit) {
    val metadata = svc.dlnaMediaMetadata.collectOr(null)
    val snapshot = svc.dlnaDescriptions.collectOr(null)?.takeIf { it.loadId == svc.dlnaLoadId }
    val credits = snapshot?.tags
    // A sender can revise DIDL without reloading the URL. Embedded radio titles can also advance
    // independently of the sender's initial station title.
    val embeddedTitle = metadata?.title?.toString().orEmpty()
    val senderRetitled = !credits?.title.isNullOrBlank() && credits?.title != svc.dlnaLoadTitle
    val embeddedTrack = !senderRetitled && embeddedTitle.isNotBlank() && embeddedTitle != svc.dlnaLoadTitle
    fun credit(sender: String?, embedded: CharSequence?): String {
        val tag = embedded?.toString().orEmpty()
        return if (embeddedTrack) tag.ifBlank { sender.orEmpty() } else sender.orEmpty().ifBlank { tag }
    }
    val trackTitle = credit(credits?.title, embeddedTitle).ifBlank { title }
    // On a reused stream the previous track's embedded picture may outlive its DIDL description.
    val embeddedArt = metadata?.takeIf { !senderRetitled || embeddedTitle.equals(credits?.title, ignoreCase = true) }
    val bytes = embeddedArt?.artworkData
    val artUri = credit(credits?.albumArtUri, embeddedArt?.artworkUri?.toString())
    val artwork = remember { DlnaArtwork(Diagnostics::appendDlna) }
    val cover by key(snapshot, trackTitle, artUri, bytes) {
        produceState<Bitmap?>(null) {
            if (snapshot != null) value = artwork.load(artUri, snapshot.mediaUri, bytes, preferEmbedded = embeddedTrack)
        }
    }
    val track = TrackInfo(
        title = trackTitle,
        artist = credit(credits?.artist, metadata?.artist),
        album = credit(credits?.album, metadata?.albumTitle),
        coverArt = cover,
    )
    MusicWithLyrics(track, info.positionMs, info.durationMs, info.playing, stringResource(R.string.lc_music_dlna),
        true, onBack, senderLyrics = credits?.lyrics.orEmpty())
}

@Composable
private fun MusicWithLyrics(track: TrackInfo, position: Long, duration: Long, playing: Boolean,
                            source: String, dlna: Boolean, onBack: () -> Unit, senderLyrics: String = "") {
    // The title column always shows the track name; only the lyric column carries lyrics.
    val lyricsText = senderLyrics
    // Only the lyrics the sender ships with the cast are shown: nothing is looked up online.
    val timed = remember(lyricsText) {
        if (lyricsText.isBlank() || !lyricsText.contains("[")) emptyList() else LrcParser.parse(lyricsText)
    }
    val plain = remember(lyricsText, timed) {
        if (timed.isNotEmpty()) emptyList()
        else lyricsText.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    }
    MusicContent(track, position, duration, playing, source, dlna, timed, plain, onBack)
}

@Composable
internal fun MusicContent(
    track: TrackInfo, position: Long, duration: Long, playing: Boolean,
    source: String, dlna: Boolean = false, lines: List<LyricLine> = emptyList(),
    plainLyrics: List<String> = emptyList(), onBack: () -> Unit = {},
) {
    val art = track.coverArt
    val brightness by animateFloatAsState(if (playing) 1f else .9f, tween(120), label = "musicBrightness")
    // Keep the backdrop stable: a sender that re-sends artwork must not re-bake it every packet.
    var tint by remember { mutableStateOf(Color.Transparent) }
    LaunchedEffect(art) {
        if (art == null) return@LaunchedEffect
        val next = withContext(Dispatchers.Default) { coverTint(art) }
        if (next.alpha > 0f && rgbDistance(next, tint) > .08f) tint = next
    }
    val clock by produceState("") {
        while (true) {
            val now = System.currentTimeMillis()
            value = DateFormat.format("HH:mm", now).toString()
            delay(60_000L - now % 60_000L)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Backdrop is its own composable: the 200 ms playback clock must not rebuild it.
        TechBackdrop(tint)
        val width = maxWidth
        val height = maxHeight
        val mono = Tv.Caption.copy(fontFamily = FontFamily.Monospace, fontSize = (width.value * .0125f).sp)
        Row(Modifier.fillMaxWidth().padding(start = width * .06f, end = width * .06f, top = height * .0595f),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(if (dlna) TvSymbols.Cast else TvSymbols.AirPlayAudio, null,
                Modifier.size(width * .015f), tint = Tv.TextTertiary)
            Spacer(Modifier.width(width * .0068f))
            Text(source, style = Tv.Caption.copy(fontSize = mono.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            PillButton(stringResource(R.string.hc_back), TvSymbols.Back, labelSize = mono.fontSize, onClick = onBack)
            Spacer(Modifier.width(width * .0155f))
            Text(clock, style = mono)
        }
        // Always the same split: sleeve + credits on the left, lyrics column on the right.
        val side = width * .055f
        Row(Modifier.fillMaxSize().padding(start = side, end = side, top = height * .135f, bottom = height * .145f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(width * .026f)) {
            Column(Modifier.width(width * .88f * .37f),
                horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.Center) {
                Sleeve(art, minOf(width * .238f, height * .44f), brightness)
                Spacer(Modifier.height(width * .0115f))
                TrackCredits(track, width, compact = true)
            }
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                when {
                    lines.isNotEmpty() -> LyricViewport(lines, position, duration, brightness, width,
                        Modifier.fillMaxSize().padding(start = width * .012f))
                    plainLyrics.isNotEmpty() -> PlainLyrics(plainLyrics, brightness, width)
                    else -> TrackSubtitle(track, width)
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .padding(start = width * .06f, end = width * .06f, bottom = height * .0595f)) {
            val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
            val progressLabel = stringResource(R.string.lc_music_progress)
            Box(Modifier.fillMaxWidth().height(maxOf(1.dp, width * .00105f)).background(Tv.Stroke)
                .semantics { contentDescription = progressLabel; progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(Tv.Brand))
            }
            Spacer(Modifier.height(width * .0056f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(position), style = mono.copy(color = Tv.LabelColor))
                Spacer(Modifier.width(width * .011f))
                Icon(if (playing) TvSymbols.Play else TvSymbols.Pause, null,
                    Modifier.size(width * .011f), tint = Tv.TextTertiary)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(if (playing) R.string.lc_music_playing else R.string.lc_music_paused),
                    style = Tv.Caption.copy(fontSize = mono.fontSize))
                Spacer(Modifier.weight(1f))
                Text(if (duration > 0) formatTime(duration) else "—", style = mono)
            }
        }
    }
}

/** Untimed lyrics a sender shipped: they scroll as plain text, no karaoke fill. */
@Composable
private fun PlainLyrics(lines: List<String>, brightness: Float, width: Dp) {
    Column(Modifier.fillMaxSize().padding(start = width * .012f, end = width * .03f),
        verticalArrangement = Arrangement.Center) {
        for (line in lines.take(14)) {
            Text(line, style = Tv.Body.copy(fontSize = (width.value * .0175f).sp,
                lineHeight = (width.value * .026f).sp,
                color = Tv.TextPrimary.copy(alpha = .72f * brightness)),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(width * .0055f))
        }
    }
}

private fun rgbDistance(a: Color, b: Color): Float {
    val dr = a.red - b.red
    val dg = a.green - b.green
    val db = a.blue - b.blue
    return sqrt(dr * dr + dg * dg + db * db)
}

/** Under the sleeve the artist/album line goes; the track name sits in the right column. */
@Composable
private fun TrackCredits(track: TrackInfo, width: Dp, compact: Boolean) {
    val titleSize = (width.value * if (compact) .0265f else .048f).sp
    val info = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ")
        .ifBlank { track.title }
    Column(Modifier.padding(end = if (compact) width * .03f else 0.dp)) {
        Text(info, style = Tv.Title.copy(fontSize = titleSize, lineHeight = titleSize * 1.2f,
            fontWeight = FontWeight.Normal), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Right column when the sender shipped no lyrics: the track name goes there. */
@Composable
private fun TrackSubtitle(track: TrackInfo, width: Dp) {
    Column(Modifier.padding(start = width * .012f, end = width * .03f)) {
        Text(track.title, style = Tv.Title.copy(fontSize = (width.value * .0235f).sp, fontWeight = FontWeight.Normal,
            color = Tv.TextPrimary.copy(alpha = .82f), lineHeight = (width.value * .032f).sp),
            maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Sleeve(art: Bitmap?, side: Dp, brightness: Float) {
    val shape = RoundedCornerShape(side * .045f)
    Box(Modifier.size(side).shadow(12.dp, shape).glass(shape, strong = true)) {
        if (art != null) Image(art.asImageBitmap(), stringResource(R.string.lc_music_art),
            Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else RecordSleeve()
        if (brightness < 1f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 1f - brightness)))
    }
}

@Composable
private fun RecordSleeve() {
    Box(Modifier.fillMaxSize().drawWithCache {
        val radius = size.minDimension * .379f
        val sleeve = Brush.linearGradient(listOf(Color(0xFF29353D), Color(0xFF151D23)))
        val vinyl = Brush.sweepGradient(listOf(Color(0xFF10161B), Color(0xFF35414A), Color(0xFF12171C),
            Color(0xFF29343D), Color(0xFF10161B)))
        val groove = Stroke(width = (radius * .006f).coerceAtLeast(1f))
        val grooves = floatArrayOf(1f, .89f, .78f, .67f)
        onDrawBehind {
            drawRect(sleeve)
            drawCircle(vinyl, radius)
            for (fraction in grooves) {
                drawCircle(Color.White.copy(alpha = .115f), radius * fraction, style = groove)
            }
            drawCircle(Color(0xFF78868D), radius * .215f)
            drawCircle(Color(0xFF20282F), radius * .035f)
        }
    })
}

/** A 16×16 sample quantized into 512 RGB buckets. No large copy of the session artwork. */
private fun coverTint(art: Bitmap): Color = runCatching {
    val sample = art.scale(16, 16)
    try {
        val counts = IntArray(512)
        val pixels = IntArray(256)
        sample.getPixels(pixels, 0, 16, 0, 0, 16, 16)
        fun bucket(pixel: Int) = ((pixel ushr 15) and 448) or ((pixel ushr 10) and 56) or ((pixel ushr 5) and 7)
        for (pixel in pixels) if (pixel ushr 24 >= 128) counts[bucket(pixel)]++
        val winner = counts.indices.maxByOrNull { counts[it] } ?: return@runCatching Color.Transparent
        val n = counts[winner]
        if (n == 0) return@runCatching Color.Transparent
        var red = 0
        var green = 0
        var blue = 0
        for (pixel in pixels) if (pixel ushr 24 >= 128 && bucket(pixel) == winner) {
            red += pixel ushr 16 and 255
            green += pixel ushr 8 and 255
            blue += pixel and 255
        }
        Color(red / n, green / n, blue / n)
    } finally {
        if (sample !== art) sample.recycle()
    }
}.getOrDefault(Color.Transparent)
