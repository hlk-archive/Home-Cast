/* Home Cast maximum source quality policy (2026). SPDX-License-Identifier: GPL-3.0-only. */
package io.github.jqssun.airplay.renderer

import androidx.media3.common.TrackSelectionParameters

/** Keep the source's maximum supported variant rather than downselecting for the UI viewport.
 * Media3 still checks the renderer/codec capabilities, and direct URLs remain untouched. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun maximumVideoQuality(params: TrackSelectionParameters): TrackSelectionParameters =
    params.buildUpon()
        .clearVideoSizeConstraints()
        .clearViewportSizeConstraints()
        .setMaxVideoBitrate(Int.MAX_VALUE)
        .setMaxVideoFrameRate(Int.MAX_VALUE)
        .setForceLowestBitrate(false)
        .setForceHighestSupportedBitrate(true)
        .build()
