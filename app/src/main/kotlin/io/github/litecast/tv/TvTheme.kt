/*
 * Copyright (C) 2026 LiteCast contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.litecast.tv

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Tv {
    val Background = Color(0xFF091322)
    val BackgroundTop = Color(0xFF152B49)
    val Surface = Color(0xFF14243A)
    val SurfaceRaised = Color(0xFF223B58)
    val Stroke = Color(0xFF354E6A)
    val TextPrimary = Color(0xFFF2F7FF)
    val TextSecondary = Color(0xFFC5D5E8)
    val TextTertiary = Color(0xFF9CAFC6)
    val LabelColor = Color(0xFFD0DDF0)
    val Focus = Color(0xFFB4E3FF)
    val Accent = Color(0xFF75DEB3)
    val AccentSoft = Color(0x2475DEB3)
    val Brand = Color(0xFF83C8FF)
    val BrandSoft = Color(0x2183C8FF)
    val Warning = Color(0xFFF6C35B)
    val WarningSoft = Color(0x1FF6C35B)
    val Error = Color(0xFFFF6B6B)
    val Scrim = Color(0xB3000000)

    val Display = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, letterSpacing = 0.sp)
    val Title = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
    val Body = TextStyle(fontSize = 18.sp, color = TextSecondary, lineHeight = 26.sp)
    val Label = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = TextPrimary)
    val Caption = TextStyle(fontSize = 15.sp, color = TextTertiary)
}

/** Cached, dithered native shaders; no screen-sized bitmap, even on a 4K receiver. */
internal fun Modifier.graphite(albumTint: Color = Color.Transparent, standby: Boolean = false): Modifier = drawWithCache {
    val w = size.width.coerceAtLeast(1f)
    val h = size.height.coerceAtLeast(1f)
    val edge = Tv.Background.toArgb()
    val clear = Tv.Background.copy(alpha = 0f).toArgb()
    fun ellipse(x: Float, y: Float, rx: Float, ry: Float, colors: IntArray, stops: FloatArray): Shader =
        RadialGradient(0f, 0f, 1f, colors, stops, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(w * rx, h * ry); postTranslate(w * x, h * y) })
        }
    val shaders = if (standby) mutableListOf(
        ellipse(.24f, .18f, .94f, 1.20f, intArrayOf(0xFF243C65.toInt(), 0xFF12253E.toInt(), edge),
            floatArrayOf(0f, .48f, 1f)),
    ) else mutableListOf(
        ellipse(.14f, .40f, .80f, .84f, intArrayOf(Tv.BackgroundTop.toArgb(), edge), floatArrayOf(0f, 1f)),
        LinearGradient(0f, 0f, .14f * w, 0f, edge, clear, Shader.TileMode.CLAMP),
        LinearGradient(0f, 0f, 0f, h, intArrayOf(edge, clear, clear, edge),
            floatArrayOf(0f, .39f, .47f, 1f), Shader.TileMode.CLAMP),
    )
    if (albumTint.alpha > 0f) {
        shaders += ellipse(.23f, .50f, .77f, 1.02f,
            intArrayOf(albumTint.copy(alpha = .34f).toArgb(), albumTint.copy(alpha = .21f).toArgb(),
                albumTint.copy(alpha = 0f).toArgb()), floatArrayOf(0f, .44f, .96f))
    }
    val paint = Paint(Paint.DITHER_FLAG)
    onDrawBehind {
        drawIntoCanvas { canvas ->
            for (shader in shaders) {
                paint.shader = shader
                canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint)
            }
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
