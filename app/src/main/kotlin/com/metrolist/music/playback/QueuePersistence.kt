package com.metrolist.music.playback

import android.util.AtomicFile
import androidx.media3.common.MediaItem
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.extensions.toQueue
import com.metrolist.music.models.PersistPlayerState
import com.metrolist.music.models.PersistQueue
import com.metrolist.music.playback.queues.Queue
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.Serializable
import java.util.concurrent.Executors

internal data class RestoredPlayback(val queue: Queue, val automix: List<MediaItem>, val volume: Float?)

// One FIFO across service instances: a quick restart must see the preceding service's last save.
internal object QueuePersistence {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "Sourcify queue storage") }
    private val dispatcher = worker.asCoroutineDispatcher()

    fun save(directory: File, queue: PersistQueue, automix: PersistQueue) = worker.execute {
        write(directory.resolve(MusicService.PERSISTENT_QUEUE_FILE), queue)
        write(directory.resolve(MusicService.PERSISTENT_AUTOMIX_FILE), automix)
    }

    fun saveState(directory: File, state: PersistPlayerState) = worker.execute {
        write(directory.resolve(MusicService.PERSISTENT_PLAYER_STATE_FILE), state)
    }

    fun afterWrites(action: () -> Unit) = worker.execute(action)

    suspend fun restore(directory: File): RestoredPlayback? = withContext(dispatcher) {
        val file = directory.resolve(MusicService.PERSISTENT_QUEUE_FILE)
        val saved = read<PersistQueue>(file) ?: return@withContext null
        if (saved.items.isEmpty()) return@withContext null
        val state = read<PersistPlayerState>(directory.resolve(MusicService.PERSISTENT_PLAYER_STATE_FILE))
        val position = state?.takeIf {
            it.timestamp >= file.lastModified() && it.currentMediaItemIndex in saved.items.indices
        }
        val queue = saved.copy(
            mediaItemIndex = position?.currentMediaItemIndex ?: saved.mediaItemIndex.coerceIn(saved.items.indices),
            position = position?.currentPosition ?: saved.position,
        ).toQueue()
        val automix = read<PersistQueue>(directory.resolve(MusicService.PERSISTENT_AUTOMIX_FILE))
        RestoredPlayback(queue, automix?.items.orEmpty().map { it.toMediaItem() }, state?.volume)
    }

    private inline fun <reified T> read(file: File): T? {
        if (!file.exists()) return null
        return try {
            ObjectInputStream(AtomicFile(file).openRead().buffered()).use { it.readObject() as T }
        } catch (error: Exception) {
            Timber.w(error, "Could not restore %s", file.name)
            null
        }
    }

    private fun write(file: File, value: Serializable) {
        val atomic = AtomicFile(file)
        try {
            val stream = atomic.startWrite()
            try {
                ObjectOutputStream(stream.buffered()).apply { writeObject(value); flush() }
                atomic.finishWrite(stream)
            } catch (error: Exception) {
                atomic.failWrite(stream)
                throw error
            }
        } catch (error: Exception) {
            Timber.w(error, "Could not save %s", file.name)
        }
    }
}
