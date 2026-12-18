package com.metrolist.music.utils

import android.media.MediaDataSource
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.metrolist.music.playback.CachedStreamUrl
import com.metrolist.music.playback.withResolvedStream
import java.io.IOException

/** Lets MediaExtractor seek to the selected clip without downloading the preceding music video. */
internal class CanvasRemoteDataSource(
    private val factory: DataSource.Factory,
    private val uri: Uri,
    private val stream: CachedStreamUrl?,
    private val allowed: () -> Boolean,
    private val checkCancellation: () -> Unit = {},
    private val maxBytes: Long = 32L * 1024 * 1024,
) : MediaDataSource() {
    private var source: DataSource? = null
    private var position = -1L
    private var remaining = 0L
    private var transferred = 0L
    private var length = uri.getQueryParameter("clen")?.toLongOrNull()?.takeIf { it > 0 } ?: -1L
    private var closed = false
    private fun checkAllowed() {
        checkCancellation()
        if (closed || !allowed()) throw IOException("Canvas download paused")
    }
    private val listener = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) { checkAllowed() }
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) { checkAllowed() }
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) { }
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            checkAllowed()
            transferred += bytesTransferred
            if (transferred > maxBytes) throw IOException("Canvas transfer is too large")
        }
    }

    private fun openAt(offset: Long): Boolean {
        source?.close(); source = null
        checkAllowed()
        if (length >= 0 && offset >= length) return false
        var spec = DataSpec.Builder().setUri(uri).setPosition(offset)
            .setLength(if (length >= 0) minOf(64 * 1024L, length - offset) else 64 * 1024L).build()
        stream?.let { spec = spec.withResolvedStream(it) }
        val next = factory.createDataSource()
        next.addTransferListener(listener)
        try {
            val opened = next.open(spec)
            val total = next.responseHeaders.entries.firstOrNull { it.key.equals("Content-Range", true) }
                ?.value?.firstOrNull()?.substringAfterLast('/')?.toLongOrNull()
            if (total != null && total >= 0) length = total
            remaining = if (opened >= 0) minOf(opened, spec.length) else spec.length
            position = offset
            source = next
            return true
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            next.close()
            val total = error.headerFields.entries.firstOrNull { it.key.equals("Content-Range", true) }
                ?.value?.firstOrNull()?.substringAfterLast('/')?.toLongOrNull()
            if (error.responseCode == 416 && total != null && offset >= total) { length = total; return false }
            throw error
        } catch (error: Throwable) { next.close(); throw error }
    }

    @Synchronized override fun getSize(): Long {
        checkAllowed()
        if (length < 0 && source == null) openAt(0)
        return length
    }

    @Synchronized override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        require(position >= 0 && offset >= 0 && size >= 0 && offset <= buffer.size - size)
        checkAllowed()
        if (size == 0) return 0
        if (length >= 0 && position >= length) return -1
        if (this.position != position || remaining <= 0 || source == null) if (!openAt(position)) return -1
        val count = requireNotNull(source).read(buffer, offset, minOf(size.toLong(), remaining).toInt())
        if (count == C.RESULT_END_OF_INPUT) return -1
        this.position += count; remaining -= count
        return count
    }

    @Synchronized override fun close() {
        closed = true
        try { source?.close() } finally { source = null }
    }
}
