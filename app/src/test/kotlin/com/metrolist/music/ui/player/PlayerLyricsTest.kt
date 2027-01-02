package com.metrolist.music.ui.player

import org.junit.Assert.*
import org.junit.Test

class PlayerLyricsTest {
    @Test fun lookupMatchesLinearScanAcrossRepeatedTimesAndSeeks() {
        val times = List(400) { (it / 2 + 1) * 500L }
        for (position in 102_000L downTo -1L step 100) {
            assertEquals(times.indexOfLast { it <= position }, activeLyricsLine(times, position))
        }
        assertEquals(-1, activeLyricsLine(emptyList(), 50L))
    }

    @Test fun coverAndPreviewFollowTheSameTimelineAfterBackwardSeek() {
        val lyrics = PlayerLyrics("[00:01.00]First\n[00:03.00]Second\n[00:05.00]Third")
        for (position in listOf(1_000L, 3_900L, 6_000L, 2_500L, 0L)) {
            val preview = lyrics.preview(lyrics.active(position))
            assertEquals(lyrics.cover(position), preview.lines.getOrNull(preview.activeLine))
        }
        assertEquals("First", lyrics.cover(1_000))
        assertEquals("Third", lyrics.cover(5_000))
    }

    @Test fun unsyncedTextHasNoMovingHighlight() {
        val lyrics = PlayerLyrics("First\n\nSecond")
        assertNull(lyrics.cover(5_000))
        assertEquals(-1, lyrics.active(5_000))
        assertEquals(listOf("First", "Second"), lyrics.preview(-1).lines)
        assertTrue(PlayerLyrics.Empty.preview(-1).lines.isEmpty())
    }
}
