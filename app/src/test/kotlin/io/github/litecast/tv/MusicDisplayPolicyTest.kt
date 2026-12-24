/* SPDX-License-Identifier: GPL-3.0-only */
package io.github.litecast.tv

import org.junit.Assert.*
import org.junit.Test

class MusicDisplayPolicyTest {
    @Test fun audioPageSurvivesTemporaryEmptySelection() {
        assertTrue(musicPageForTracks(true, false, false))
        assertTrue(musicPageForTracks(false, true, false))
        assertFalse(musicPageForTracks(true, false, true))
        assertFalse(musicPageForTracks(false, false, false))
    }

    @Test fun reissuedArtworkUsesSameEffectKey() {
        val a = ArtworkContentKey(byteArrayOf(1, 2, 3))
        val b = ArtworkContentKey(byteArrayOf(1, 2, 3))
        val c = ArtworkContentKey(byteArrayOf(1, 2, 4))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
    }
}
