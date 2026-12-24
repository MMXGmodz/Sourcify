package com.metrolist.music.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueHistoryTest {
    @Test fun threePreviousSongsAndEveryUpcomingSongRemainReachable() {
        val queue = (0 until 80).shuffled()
        for (index in queue.indices) {
            val start = queueHistoryStart(index, queue.size)
            val shown = queue.drop(start)
            assertEquals(minOf(3, index), shown.indexOf(queue[index]))
            assertEquals(queue.drop(index), shown.drop(index - start))
        }
    }

    @Test fun noHistoryHiddenWithoutAnActiveSong() {
        assertEquals(0, queueHistoryStart(-1, 0))
        assertEquals(0, queueHistoryStart(-1, 100))
        assertEquals(0, queueHistoryStart(80, 10))
    }
}
