/*
 * Home Cast adaptation and subsequent modifications (2026).
 * SPDX-License-Identifier: GPL-3.0-only
 * Existing copyright and license notices remain applicable.
 */

/*
 * Copyright (C) 2026 LiteCast contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.litecast.tv

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import io.github.litecast.diagnostics.QrCode
import kotlin.math.floor

@Composable
internal fun QrCodeCanvas(matrix: QrCode.Matrix, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val quietZone = 4
        val totalModules = matrix.size + quietZone * 2
        val sidePx = minOf(size.width, size.height)
        val modulePx = floor(sidePx / totalModules).coerceAtLeast(1f)
        val gridPx = modulePx * totalModules
        val originX = floor((size.width - gridPx) / 2f)
        val originY = floor((size.height - gridPx) / 2f)

        drawRect(color = Color.White, size = size)
        val cell = Size(modulePx, modulePx)
        for (r in 0 until matrix.size) {
            val y = originY + (r + quietZone) * modulePx
            for (c in 0 until matrix.size) {
                if (matrix[r, c]) {
                    val x = originX + (c + quietZone) * modulePx
                    drawRect(color = Color.Black, topLeft = Offset(x, y), size = cell)
                }
            }
        }
    }
}

