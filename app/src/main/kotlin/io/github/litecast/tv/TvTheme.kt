package io.github.litecast.tv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import io.github.jqssun.airplay.R
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object Tv {
    val Background = Color(0xFF050609)
    val BackgroundTop = Color(0xFF101823)
    val Surface = Color(0xF2080C14)
    val SurfaceRaised = Color(0xF2111A28)
    val Stroke = Color(0x4DFFFFFF)
    val TextPrimary = Color(0xFFF4F8FF)
    val TextSecondary = Color(0xFFD2E1F2)
    val TextTertiary = Color(0xFF9FB2C9)
    val LabelColor = Color(0xFFDCE8F7)
    val Focus = Color(0xFFFFE3E7)
    val Accent = Color(0xFF6FEBC0)
    val AccentSoft = Color(0x246FEBC0)
    val Brand = Color(0xFFFF2F45)
    val BrandSoft = Color(0x24FF2F45)
    val Warning = Color(0xFFF7C86A)
    val WarningSoft = Color(0x24F7C86A)
    val Error = Color(0xFFFF8A8A)
    val Scrim = Color(0xB3000000)

    /** Frosted-glass fill: translucent white over the tech backdrop. */
    val Glass = Color(0xFFFFFFFF)
    /** Cyan / violet rim light used to keep the glass edges readable on a TV panel. */
    val GlassCyan = Color(0xFF7CD8FF)
    val GlassViolet = Color(0xFF9DB4FF)

    val Display = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, letterSpacing = 0.sp)
    val Title = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
    val Body = TextStyle(fontSize = 18.sp, color = TextSecondary, lineHeight = 26.sp)
    val Label = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
    val Caption = TextStyle(fontSize = 15.sp, color = TextTertiary)
}

/**
 * Tech backdrop: deep-space gradient, two rim lights, a perspective grid, a horizon glow and a
 * vignette. Everything is baked into a single bitmap, because four full-screen gradients plus
 * 25 grid lines per frame is fill-rate bound on a TV GPU - and the playback clock recomposes
 * this screen five times a second, which showed up on real hardware as flicker.
 */
internal fun Modifier.graphite(albumTint: Color = Color.Transparent, standby: Boolean = false,
                                photo: Bitmap? = null): Modifier = drawWithCache {
    val w = size.width.coerceAtLeast(1f)
    val h = size.height.coerceAtLeast(1f)
    val edge = Tv.Background.toArgb()
    val clear = Tv.Background.copy(alpha = 0f).toArgb()
    fun ellipse(x: Float, y: Float, rx: Float, ry: Float, colors: IntArray, stops: FloatArray): Shader =
        RadialGradient(0f, 0f, 1f, colors, stops, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(w * rx, h * ry); postTranslate(w * x, h * y) })
        }
    // With a photo backdrop the procedural base layers are dropped: the photo is the base.
    val shaders = when {
        photo != null -> mutableListOf<Shader>()
        standby -> mutableListOf(
            ellipse(.24f, .18f, .94f, 1.20f, intArrayOf(0xFF1B3355.toInt(), 0xFF0A1424.toInt(), edge),
                floatArrayOf(0f, .48f, 1f)),
        )
        else -> mutableListOf(
            // deep space base: navy at the top, near-black at the bottom
            LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF0B1B31.toInt(), Tv.Background.toArgb()),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP),
            // cyan glow top-left, violet glow bottom-right, faint horizon glow
            ellipse(.18f, .12f, .85f, .90f, intArrayOf(
                Tv.GlassCyan.copy(alpha = .20f).toArgb(), Tv.GlassCyan.copy(alpha = .07f).toArgb(), clear),
                floatArrayOf(0f, .45f, 1f)),
            ellipse(.86f, .90f, .80f, .85f, intArrayOf(
                Tv.GlassViolet.copy(alpha = .18f).toArgb(), Tv.GlassViolet.copy(alpha = .05f).toArgb(), clear),
                floatArrayOf(0f, .50f, 1f)),
            ellipse(.52f, .60f, 1.10f, .34f, intArrayOf(
                Tv.Brand.copy(alpha = .12f).toArgb(), clear), floatArrayOf(0f, 1f)),
        )
    }
    if (albumTint.alpha > 0f) {
        shaders += ellipse(.23f, .50f, .77f, 1.02f,
            intArrayOf(albumTint.copy(alpha = .30f).toArgb(), albumTint.copy(alpha = .18f).toArgb(),
                albumTint.copy(alpha = 0f).toArgb()), floatArrayOf(0f, .44f, .96f))
    }

    // Perspective grid: lines fan out from a vanishing point above the horizon.
    val horizon = h * .56f
    val vanishX = w * .5f
    val rows = 8
    val columns = 17
    val spread = w * 1.9f
    // quadratic spacing so rows compress toward the horizon
    val horizontal = FloatArray(rows) { i -> horizon + (h - horizon) * ((i + 1f) / rows).pow(2.0f) }
    val gridAlpha = if (photo != null) .05f else if (standby) .05f else .12f

    val imageGradient = if (standby) null else RadialGradient(
        0f, 0f, 1f, intArrayOf(clear, clear, 0xFF03060C.toInt()), floatArrayOf(.52f, .82f, 1f),
        Shader.TileMode.CLAMP,
    ).apply { setLocalMatrix(Matrix().apply { setScale(w * 1.05f, h * 1.05f); postTranslate(w * .5f, h * .5f) }) }

    // Cap the bake at ~3.6 MP (8 MB) and let the blit scale it up on 4K panels.
    val pixels = w * h
    val scale = if (pixels > 3_600_000f) sqrt(3_600_000f / pixels) else 1f
    val bitmap = Bitmap.createBitmap(
        (w * scale).roundToInt().coerceAtLeast(1),
        (h * scale).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    val canvas = Canvas(bitmap)
    canvas.scale(scale, scale)
    val paint = Paint(Paint.DITHER_FLAG)
    if (photo != null) {
        // Cover the screen with the photo, then darken it so text and glass stay readable.
        val cover = maxOf(w / photo.width, h / photo.height)
        val shader = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(cover, cover)
                postTranslate((w - photo.width * cover) / 2f, (h - photo.height * cover) / 2f)
            })
        }
        val base = Paint(Paint.FILTER_BITMAP_FLAG)
        base.shader = shader
        canvas.drawRect(0f, 0f, w, h, base)
        paint.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(
            0x66000000, 0x8C000000.toInt(), 0xA6000000.toInt()), floatArrayOf(0f, .55f, 1f),
            Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
    }
    for (shader in shaders) {
        paint.shader = shader
        canvas.drawRect(0f, 0f, w, h, paint)
    }
    val grid = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f / scale
        isAntiAlias = false
    }
    for (y in horizontal) {
        val fade = 1f - ((y - horizon) / (h - horizon)).coerceIn(0f, 1f)
        grid.color = Color.White.copy(alpha = gridAlpha * (.35f + fade * .65f)).toArgb()
        canvas.drawLine(0f, y, w, y, grid)
    }
    for (i in 0 until columns) {
        val t = (i / (columns - 1f) - .5f) * 2f
        grid.color = Color.White.copy(alpha = gridAlpha * .55f).toArgb()
        canvas.drawLine(vanishX + t * spread * .06f, horizon, vanishX + t * spread, h, grid)
    }
    if (imageGradient != null) {
        paint.shader = imageGradient
        canvas.drawRect(0f, 0f, w, h, paint)
    }
    val image = bitmap.asImageBitmap()
    val dst = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
    onDrawBehind { drawImage(image, dstSize = dst, filterQuality = FilterQuality.Low) }
}

/**
 * Backdrop as a standalone composable so screens that tick (playback clock, progress) can skip
 * recomposing it: only a tint change rebuilds the baked bitmap.
 */
@Composable
internal fun TechBackdrop(tint: Color = Color.Transparent, standby: Boolean = false) {
    val photo = rememberBackdropPhoto()
    Box(Modifier.fillMaxSize().graphite(tint, standby, photo))
}

/** The photo shipped as the app backdrop, decoded once and reused. */
@Composable
private fun rememberBackdropPhoto(): Bitmap? {
    val resources = LocalContext.current.resources
    return remember(resources) {
        runCatching {
            BitmapFactory.decodeResource(resources, R.drawable.theme_backdrop,
                BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
        }.getOrNull()
    }
}

/**
 * Frosted glass surface: translucent white sheen, specular top edge and a light rim.
 * Focus lifts opacity and adds a cyan rim, matching the remote-control focus colour.
 */
internal fun Modifier.glass(
    shape: RoundedCornerShape,
    focused: Boolean = false,
    strong: Boolean = false,
    tint: Color = Tv.Glass,
): Modifier {
    // Kept deliberately low: on a TV panel a 20% white wash reads as grey plastic, so the
    // panes are barely tinted and the rim does the work of defining the surface.
    val topAlpha = when {
        focused -> .17f
        strong -> .085f
        else -> .05f
    }
    val bottomAlpha = when {
        focused -> .07f
        strong -> .035f
        else -> .018f
    }
    val rim = when {
        focused -> Tv.Focus.copy(alpha = .62f)
        strong -> tint.copy(alpha = .26f)
        else -> tint.copy(alpha = .14f)
    }
    return this
        .clip(shape)
        .background(Brush.verticalGradient(listOf(tint.copy(alpha = topAlpha), tint.copy(alpha = bottomAlpha))), shape)
        .border(1.dp, rim, shape)
        .drawWithContent {
            drawContent()
            val inset = size.width * .06f
            val y = 1.dp.toPx()
            if (size.width > inset * 3f) {
                drawLine(
                    color = Color.White.copy(alpha = if (focused) .60f else if (strong) .42f else .26f),
                    start = Offset(inset, y),
                    end = Offset(size.width - inset, y),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
}

@Composable
fun LiteCastTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Tv.Focus,
            onPrimary = Tv.Background,
            secondary = Tv.Accent,
            background = Tv.Background,
            onBackground = Tv.TextPrimary,
            surface = Tv.Surface,
            onSurface = Tv.TextPrimary,
            surfaceVariant = Tv.SurfaceRaised,
            onSurfaceVariant = Tv.TextSecondary,
            outline = Tv.Stroke,
            error = Tv.Error,
        ),
        content = content,
    )
}
