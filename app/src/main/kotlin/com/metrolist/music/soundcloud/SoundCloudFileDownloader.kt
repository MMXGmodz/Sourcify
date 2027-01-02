package com.metrolist.music.soundcloud

import android.content.Context
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.*
import com.metrolist.music.utils.DownloadStorage
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

internal class SoundCloudFileDownloaderFactory(
    context: Context,
    database: DatabaseProvider,
    private val cache: Cache,
    upstream: DataSource.Factory,
) : DownloaderFactory, AutoCloseable {
    private val store = SoundCloudAudioStore.get(context)
    private val documents = DownloadStorage.get(context)
    private val staging: Cache = SimpleCache(File(context.filesDir, "soundcloud-download-staging"), NoOpCacheEvictor(), database)
    private val original = DefaultDownloaderFactory(CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream), Executor(Runnable::run))
    private val hls = DefaultDownloaderFactory(CacheDataSource.Factory().setCache(staging).setUpstreamDataSourceFactory(upstream), Executor(Runnable::run))

    override fun createDownloader(request: DownloadRequest): Downloader {
        if (!isSoundCloudId(request.id)) return original.createDownloader(request)
        val source = hls.createDownloader(request)
        val cancelled = AtomicBoolean(false)
        return object : Downloader {
            private fun checkActive() {
                if (cancelled.get() || Thread.currentThread().isInterrupted) throw InterruptedException("Audio download cancelled")
            }
            override fun download(progressListener: Downloader.ProgressListener?) {
                checkActive()
                val ready = store.record(request.id)
                if (ready != null && (store.file(request.id) != null || documents.isReadable(request.id))) {
                    progressListener?.onProgress(ready.size, ready.size, 100f)
                    return
                }
                var total = -1L
                var bytes = 0L
                source.download { contentLength, downloadedBytes, percent ->
                    total = contentLength; bytes = downloadedBytes
                    progressListener?.onProgress(contentLength, downloadedBytes, if (percent < 0) percent else percent * .9f)
                }
                checkActive()
                store.prepare(request.id, ::checkActive) { output -> remuxSoundCloudAudio(staging, request.id, output, ::checkActive) }
                checkActive()
                source.remove()
                progressListener?.onProgress(total, bytes, 100f)
            }
            override fun cancel() { cancelled.set(true); source.cancel() }
            override fun remove() {
                source.remove()
                // Older app versions saved HLS in the main cache. Its manifests own those segments.
                original.createDownloader(request).remove()
                store.remove(request.id)
            }
        }
    }

    fun storedBytes(): Long = staging.cacheSpace + store.storedBytes()
    override fun close() { staging.release() }
}
