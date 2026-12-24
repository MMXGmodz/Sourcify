package com.metrolist.music.playback

import android.app.Application
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.models.PersistPlayerState
import com.metrolist.music.models.PersistQueue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ObjectOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class QueuePersistenceTest {
    @get:Rule val folder = TemporaryFolder()

    private val songs = List(500) { MediaMetadata("track-$it", "Song $it", emptyList(), 180) }
    private val queue = PersistQueue("Saved", songs, 4, 1200)
    private val mix = PersistQueue("Mix", songs.takeLast(1), 0, 0)

    @Test fun rapidSavesAndImmediateRestartKeepLatestQueueAndPosition() = runBlocking {
        val directory = folder.newFolder()
        val finished = CountDownLatch(1)
        val caller = Thread.currentThread()
        var storageThread: Thread? = null
        QueuePersistence.save(directory, mix, mix)
        QueuePersistence.save(directory, queue, mix)
        QueuePersistence.saveState(directory, PersistPlayerState(false, 0, false, .6f, 2300, 8, 1, Long.MAX_VALUE))
        QueuePersistence.afterWrites { storageThread = Thread.currentThread(); finished.countDown() }
        val restored = requireNotNull(QueuePersistence.restore(directory))
        assertTrue(finished.await(1, TimeUnit.SECONDS))
        assertNotSame(caller, storageThread)
        val status = restored.queue.getInitialStatus()
        assertEquals("Saved", status.title)
        assertEquals(songs.map { it.id }, status.items.map { it.mediaId })
        assertEquals(8, status.mediaItemIndex)
        assertEquals(2300L, status.position)
        assertEquals(.6f, restored.volume)
        assertEquals("track-499", restored.automix.single().mediaId)
    }

    @Test fun olderStateAndDamagedMixCannotOverrideAnExistingQueue() = runBlocking {
        val directory = folder.newFolder()
        ObjectOutputStream(directory.resolve(MusicService.PERSISTENT_QUEUE_FILE).outputStream()).use { it.writeObject(queue) }
        directory.resolve(MusicService.PERSISTENT_AUTOMIX_FILE).writeText("incomplete")
        QueuePersistence.saveState(directory, PersistPlayerState(false, 0, false, 1f, 5000, 1, 1, 0L))
        val restored = requireNotNull(QueuePersistence.restore(directory))
        val status = restored.queue.getInitialStatus()
        assertEquals(4, status.mediaItemIndex)
        assertEquals(1200L, status.position)
        assertTrue(restored.automix.isEmpty())
    }
}
