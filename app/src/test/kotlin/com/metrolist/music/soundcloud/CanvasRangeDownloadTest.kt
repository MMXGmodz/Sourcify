package com.metrolist.music.soundcloud

import android.app.Application
import android.net.Uri
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import com.metrolist.music.utils.CanvasRemoteDataSource
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CanvasRangeDownloadTest {
    @Test fun seekingNearTheEndDoesNotDownloadAllPrecedingBytes() {
        val bytes = ByteArray(1024 * 1024) { (it % 127).toByte() }
        val requested = mutableListOf<Long>()
        val factory = DataSource.Factory {
            val source = ByteArrayDataSource(bytes)
            object : DataSource by source {
                override fun open(spec: androidx.media3.datasource.DataSpec): Long {
                    requested += spec.position
                    return source.open(spec)
                }
            }
        }
        CanvasRemoteDataSource(factory, Uri.parse("https://example.test/clip.mp4?clen=${bytes.size}"), null,
            { true }, maxBytes = 32).use { source ->
            assertEquals(bytes.size.toLong(), source.size)
            val target = ByteArray(8)
            val offset = bytes.size - target.size
            assertEquals(8, source.readAt(offset.toLong(), target, 0, target.size))
            assertArrayEquals(bytes.copyOfRange(offset, bytes.size), target)
            assertEquals(listOf(offset.toLong()), requested)
            assertEquals(-1, source.readAt(bytes.size.toLong(), target, 0, 1))
        }
    }

    @Test fun switchingToADisallowedNetworkStopsFurtherReads() {
        var allowed = true
        val factory = DataSource.Factory { ByteArrayDataSource(ByteArray(64)) }
        CanvasRemoteDataSource(factory, Uri.parse("https://example.test/clip.mp4?clen=64"), null, { allowed }).use { source ->
            assertEquals(4, source.readAt(0, ByteArray(4), 0, 4))
            allowed = false
            assertThrows(IOException::class.java) { source.readAt(4, ByteArray(4), 0, 4) }
        }
    }

    @Test fun theTotalTransferBudgetAlsoAppliesAcrossSeeks() {
        val factory = DataSource.Factory { ByteArrayDataSource(ByteArray(64)) }
        CanvasRemoteDataSource(factory, Uri.parse("https://example.test/clip.mp4?clen=64"), null, { true }, maxBytes = 4).use { source ->
            assertEquals(4, source.readAt(0, ByteArray(4), 0, 4))
            assertThrows(IOException::class.java) { source.readAt(32, ByteArray(4), 0, 4) }
        }
    }
}
