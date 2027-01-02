package com.metrolist.music.playback.queues

import android.app.Application
import androidx.media3.common.MediaItem
import com.metrolist.music.extensions.metadata
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.extensions.toPersistQueue
import com.metrolist.music.extensions.toQueue
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.models.QueueType
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MappedListQueueTest {
    @Test fun shuffleAlsoPreparesOffTheCallerWithoutLosingOrDuplicatingSongs() = runBlocking {
        val caller = Thread.currentThread()
        var converted = 0
        val queue = MappedListQueue("Shuffle", (0 until 5000).toList(), shuffle = true) {
            assertNotSame(caller, Thread.currentThread())
            converted++
            MediaItem.Builder().setMediaId("song-$it").build()
        }
        assertEquals(0, converted)
        val status = queue.getInitialStatus()
        assertEquals(5000, converted)
        assertEquals(5000, status.items.size)
        assertEquals((0 until 5000).map { "song-$it" }.toSet(), status.items.map { it.mediaId }.toSet())
        assertEquals(0, status.mediaItemIndex)
    }

    @Test fun preparedQueueStillPersistsAndRestoresOrderSelectionAndSeekPosition() = runBlocking {
        val songs = listOf(MediaMetadata("a", "A", emptyList(), 180), MediaMetadata("b", "B", emptyList(), 190))
        val queue = MappedListQueue("Saved", songs, 1, 4500L) { it.toMediaItem() }
        val status = queue.getInitialStatus()
        val saved = queue.toPersistQueue(status.title, status.items.map { requireNotNull(it.metadata) }, status.mediaItemIndex, status.position)
        assertEquals(QueueType.LIST, saved.queueType)
        val restored = saved.toQueue().getInitialStatus()
        assertEquals(listOf("a", "b"), restored.items.map { it.mediaId })
        assertEquals(1, restored.mediaItemIndex)
        assertEquals(4500L, restored.position)
    }

    @Test fun constructionDoesNoWorkAndPreparationRunsOffTheCallerKeepingOrderAndPosition() = runBlocking {
        val caller = Thread.currentThread()
        var converted = 0
        val queue = MappedListQueue("Playlist", (0 until 5000).toList(), 1234, 987L) {
            assertNotSame(caller, Thread.currentThread())
            converted++
            MediaItem.Builder().setMediaId("song-$it").build()
        }
        assertEquals(0, converted)
        val status = queue.getInitialStatus()
        assertEquals(5000, converted)
        assertEquals("Playlist", status.title)
        assertEquals(1234, status.mediaItemIndex)
        assertEquals(987L, status.position)
        assertEquals((0 until 5000).map { "song-$it" }, status.items.map { it.mediaId })
        assertFalse(queue.hasNextPage())
    }

    @Test fun replacingAnInFlightQueueCancelsItsRemainingConversions() = runBlocking {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val converted = AtomicInteger()
        val queue = MappedListQueue("Old", (0 until 1000).toList()) {
            converted.incrementAndGet()
            started.countDown()
            release.await(3, TimeUnit.SECONDS)
            MediaItem.Builder().setMediaId("song-$it").build()
        }
        val work = launch { queue.getInitialStatus() }
        yield()
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS))
            work.cancel()
        } finally { release.countDown(); work.cancelAndJoin() }
        assertEquals(1, converted.get())
    }
}
