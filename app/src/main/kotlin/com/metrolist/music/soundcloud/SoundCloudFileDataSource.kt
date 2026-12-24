package com.metrolist.music.soundcloud

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.*
import com.metrolist.music.utils.DownloadStorage
import java.io.IOException

internal fun soundCloudFileDataSource(
    context: Context,
    store: SoundCloudAudioStore,
    documents: DownloadStorage = DownloadStorage.get(context),
): DataSource.Factory {
    val local = DefaultDataSource.Factory(context)
    return DataSource.Factory {
        object : DataSource {
            private val listeners = mutableListOf<TransferListener>()
            private var source: DataSource? = null
            private var id: String? = null
            override fun addTransferListener(listener: TransferListener) { listeners += listener; source?.addTransferListener(listener) }
            override fun open(spec: DataSpec): Long {
                check(source == null)
                val key = spec.key ?: spec.uri.toString()
                documents.acquireRead(key); id = key
                return try {
                    val uri = documents.record(key)?.takeIf { documents.isReadable(key) }?.uri
                        ?: store.file(key)?.file?.let(Uri::fromFile)
                        ?: throw IOException("Downloaded audio file is unavailable")
                    val delegate = local.createDataSource()
                    listeners.forEach(delegate::addTransferListener)
                    source = delegate
                    delegate.open(spec.withUri(uri))
                } catch (error: Throwable) { close(); throw error }
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = checkNotNull(source).read(buffer, offset, length)
            override fun getUri(): Uri? = source?.uri
            override fun getResponseHeaders(): Map<String, List<String>> = source?.responseHeaders ?: emptyMap()
            override fun close() {
                try { source?.close() } finally {
                    source = null
                    id?.let { key ->
                        documents.releaseRead(key)
                        documents.whenNoActiveReads(key) { if (documents.isReadable(key)) store.discardPrivateCopy(key) }
                    }
                    id = null
                }
            }
        }
    }
}
