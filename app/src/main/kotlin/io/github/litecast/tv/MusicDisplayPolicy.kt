/* Home Cast music display stability (2026). SPDX-License-Identifier: GPL-3.0-only. */
package io.github.litecast.tv

internal const val MUSIC_DISPLAY_GRACE_MS = 1_500L

/** An empty selection during preparation or retry leaves the last page intact. */
internal fun musicPageForTracks(previous: Boolean, audioOnly: Boolean, videoSelected: Boolean): Boolean =
    when {
        videoSelected -> false
        audioOnly -> true
        else -> previous
    }

/** Stable effect key for the same picture received in a fresh byte array. */
internal class ArtworkContentKey(private val bytes: ByteArray) {
    private val hash = bytes.contentHashCode()
    override fun hashCode(): Int = hash
    override fun equals(other: Any?): Boolean =
        this === other || (other is ArtworkContentKey && hash == other.hash && bytes.contentEquals(other.bytes))
}
