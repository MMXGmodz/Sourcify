package com.metrolist.music.playback.queues

import androidx.media3.common.MediaItem
import com.metrolist.music.models.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class MappedListQueue<T>(
    private val title: String?,
    private val items: List<T>,
    private val startIndex: Int = 0,
    private val position: Long = 0,
    private val shuffle: Boolean = false,
    private val toMediaItem: (T) -> MediaItem,
) : Queue {
    override val preloadItem: MediaMetadata? = null
    override suspend fun getInitialStatus(): Queue.Status = withContext(Dispatchers.Default) {
        val source = if (shuffle) items.shuffled() else items
        val mapped = source.map {
            currentCoroutineContext().ensureActive()
            toMediaItem(it)
        }
        Queue.Status(title, mapped, startIndex, position)
    }
    override fun hasNextPage() = false
    override suspend fun nextPage(): List<MediaItem> = throw UnsupportedOperationException()
}
