package com.metrolist.music.playback

import android.app.Application
import android.net.Uri
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DownloadFlowCacheTest {
    @Test fun startupSnapshotCannotReplaceLiveProgressOrAnIncomingDownload() {
        fun item(id: String, state: Int) = Download(DownloadRequest.Builder(id, Uri.parse("https://example.com/$id")).build(), state, 0, 0, 100, 0, 0)
        val saved = mapOf("a" to item("a", Download.STATE_QUEUED), "b" to item("b", Download.STATE_COMPLETED))
        val live = mapOf("a" to item("a", Download.STATE_COMPLETED), "c" to item("c", Download.STATE_DOWNLOADING))
        assertSame(saved, mergeInitialDownloads(saved, emptyMap()))
        val merged = mergeInitialDownloads(saved, live)
        assertSame(live["a"], merged["a"])
        assertSame(saved["b"], merged["b"])
        assertSame(live["c"], merged["c"])
    }

    @Test fun repeatedRowReadsReuseTheFlowAndTheCacheRemainsBounded() {
        val cache = DownloadFlowCache(MutableStateFlow(emptyMap()))
        val first = cache.get("song")
        assertSame(first, cache.get("song"))
        repeat(129) { cache.get("other-$it") }
        assertNotSame(first, cache.get("song"))
    }
    @Test fun unrelatedUpdatesAreSkippedWhileOwnStateChangesAndRemovalArrive() = runBlocking {
        val source = MutableStateFlow<Map<String, Download>>(emptyMap())
        val values = mutableListOf<Download?>()
        fun item(id: String, state: Int) = Download(DownloadRequest.Builder(id, Uri.parse("https://example.com/$id")).build(), state, 0, 0, 100, 0, 0)
        val cache = DownloadFlowCache(source)
        val work = launch(Dispatchers.Unconfined) { cache.get("song").collect { values.add(it) } }
        try {
            source.value = mapOf("other" to item("other", Download.STATE_QUEUED))
            assertEquals(1, values.size)
            val queued = item("song", Download.STATE_QUEUED)
            source.value = mapOf("song" to queued)
            assertSame(queued, values.last())
            source.value = source.value + ("other" to item("other", Download.STATE_COMPLETED))
            assertEquals(2, values.size)
            val completed = item("song", Download.STATE_COMPLETED)
            source.value = mapOf("song" to completed)
            assertSame(completed, values.last())
            source.value = emptyMap()
            assertNull(values.last())
            assertEquals(4, values.size)
        } finally { work.cancelAndJoin() }
    }
}
