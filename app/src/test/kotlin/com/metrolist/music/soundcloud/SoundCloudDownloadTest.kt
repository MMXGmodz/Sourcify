package com.metrolist.music.soundcloud

import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.datasource.*
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.hls.offline.HlsDownloader
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import androidx.media3.exoplayer.upstream.ParsingLoadable
import androidx.test.core.app.ApplicationProvider
import com.metrolist.music.models.MediaMetadata
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Duration
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class SoundCloudDownloadTest {
    @get:Rule val temporary = TemporaryFolder()
    private val id = "soundcloud:42"
    private val root = "https://cf-hls-media.sndcdn.com/song/index.m3u8?Signature=old"
    private val playlist = """
        #EXTM3U
        #EXT-X-VERSION:3
        #EXT-X-TARGETDURATION:4
        #EXT-X-MEDIA-SEQUENCE:0
        #EXTINF:4.0,
        first.mp3
        #EXTINF:4.0,
        second.mp3
        #EXT-X-ENDLIST
    """.trimIndent().toByteArray()
    private val first = ByteArray(1500) { it.toByte() }
    private val second = ByteArray(2100) { (it * 3).toByte() }
    private fun song(mediaId: String = id) = MediaMetadata(mediaId, "Track", emptyList(), 8, null)

    @Test fun expiredYoutubeRedirectsStillUseYoutubeResolutionWhileHlsSegmentsDoNot() {
        assertFalse(usesDirectDownloadSource(DataSpec.Builder().setUri(root).setKey("youtube-id").build()))
        assertFalse(usesDirectDownloadSource(DataSpec.Builder().setUri("youtube-id").setKey("youtube-id").build()))
        assertTrue(usesDirectDownloadSource(DataSpec.Builder().setUri(id).build()))
        assertTrue(usesDirectDownloadSource(DataSpec.Builder().setUri(root).setKey(id).build()))
        assertTrue(usesDirectDownloadSource(DataSpec.Builder().setUri(root).setKey(root).build()))
        assertTrue(usesDirectDownloadSource(DataSpec.Builder().setUri(root).build()))
    }

    @Test fun downloadRequestsKeepSoundCloudAsHlsAndYouTubeAsProgressive() {
        val request = songDownloadRequest(song())
        assertEquals(id, request.id)
        assertEquals(id, request.uri.toString())
        assertEquals(MimeTypes.APPLICATION_M3U8, request.mimeType)
        assertNull(request.customCacheKey)
        assertEquals("Track", request.data.decodeToString())
        val youtube = songDownloadRequest(song("youtube-id"))
        assertEquals("youtube-id", youtube.customCacheKey)
        assertNull(youtube.mimeType)
    }

    @Test fun downloadedPlaylistAndSegmentsPlayOfflineWithoutResolvingOrLoggingInAndCanBeRemoved() {
        withCache { cache ->
            var resolves = 0
            var networkReads = 0
            val upstream = fixtureSource { url ->
                networkReads++
                when (url) {
                    root -> playlist
                    "https://cf-hls-media.sndcdn.com/song/first.mp3" -> first
                    "https://cf-hls-media.sndcdn.com/song/second.mp3" -> second
                    else -> throw IOException("Unexpected fixture URL: $url")
                }
            }
            val network = soundCloudResolvingDataSource(upstream) {
                assertEquals(id, it); resolves++; root
            }
            val downloader = HlsDownloader(songDownloadRequest(song()).toMediaItem(),
                CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(network), Executor(Runnable::run))
            var percent = -1f
            downloader.download { _, _, progress -> percent = progress }
            assertEquals(1, resolves)
            val readsAfterDownload = networkReads
            assertEquals(100f, percent, 0.01f)
            assertTrue(cache.keys.contains(id))
            var notified = 0
            val offline = soundCloudPlaybackDataSource(cache, fixtureSource { error("Offline playback touched the network") },
                { error("Offline playback requested authentication/a new URL") }, { assertEquals(id, it); notified++ })
            val saved = ParsingLoadable.load(offline.createDataSource(), HlsPlaylistParser(), Uri.parse(id), C.DATA_TYPE_MANIFEST) as HlsMediaPlaylist
            assertEquals(1, notified)
            assertEquals(root, saved.baseUri)
            assertEquals(2, saved.segments.size)
            saved.segments.zip(listOf(first, second)).forEach { (segment, bytes) ->
                val uri = androidx.media3.common.util.UriUtil.resolveToUri(saved.baseUri, segment.url)
                DataSourceInputStream(offline.createDataSource(), DataSpec.Builder().setUri(uri).build()).use {
                    assertArrayEquals(bytes, it.readBytes())
                }
            }
            assertEquals(1, resolves)
            DataSourceInputStream(offline.createDataSource(), DataSpec.Builder().setUri(root).build()).use {
                assertArrayEquals(playlist, it.readBytes())
            }
            val source = HlsMediaSource.Factory(offline).createMediaSource(songDownloadRequest(song()).toMediaItem())
            var timeline: Timeline? = null
            val caller = MediaSource.MediaSourceCaller { _, value -> timeline = value }
            source.prepareSource(caller, null, PlayerId.UNSET)
            try {
                val window = Timeline.Window()
                fun duration() = timeline?.takeIf { it.windowCount > 0 }?.getWindow(0, window)?.durationUs
                val deadline = System.nanoTime() + 10_000_000_000L
                while (duration() != 8_000_000L && System.nanoTime() < deadline) {
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
                    source.maybeThrowSourceInfoRefreshError()
                    Thread.sleep(5)
                }
                assertEquals("The actual HLS player source must prepare its VOD timeline offline", 8_000_000L, duration())
            } finally { source.releaseSource(caller) }
            assertEquals(readsAfterDownload, networkReads)
            downloader.remove()
            assertTrue("Removing a download must remove manifests and every audio segment", cache.keys.isEmpty())
        }
    }

    @Test fun interruptedDownloadCanResumeAndRetryAfterExpiredUrlsUsesFreshManifest() {
        withCache { cache ->
            var interrupted = true
            var fresh = false
            var resolutions = 0
            var firstReads = 0
            val network = soundCloudResolvingDataSource(fixtureSource { url ->
                when {
                    url.endsWith("index.m3u8?Signature=old") -> playlist
                    url.endsWith("index.m3u8?Signature=new") -> playlist
                    url.endsWith("first.mp3") -> { firstReads++; first }
                    url.endsWith("second.mp3") -> if (interrupted) throw IOException("Interrupted") else second
                    else -> throw IOException("Unexpected fixture URL")
                }
            }) { resolutions++; if (fresh) root.replace("old", "new") else root }
            val factory = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(network)
            fun downloader() = HlsDownloader(songDownloadRequest(song()).toMediaItem(), factory, Executor(Runnable::run))
            try { downloader().download(null); fail("Expected a partial download") } catch (_: IOException) { }
            assertTrue(cache.keys.contains(id))
            interrupted = false
            downloader().download(null)
            assertEquals("Resume must reuse the completed first segment", 1, firstReads)
            assertEquals("Resume must use the saved manifest", 1, resolutions)
            downloader().remove()
            fresh = true
            downloader().download(null)
            assertEquals("A fresh retry must resolve the root URL again", 2, resolutions)
            assertEquals(2, firstReads)
        }
    }

    private fun fixtureSource(bytes: (String) -> ByteArray) = DataSource.Factory {
        object : DataSource {
            private var source: ByteArrayDataSource? = null
            override fun addTransferListener(listener: TransferListener) {}
            override fun open(spec: DataSpec): Long {
                source = ByteArrayDataSource(bytes(spec.uri.toString()))
                return source!!.open(spec)
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = source!!.read(buffer, offset, length)
            override fun getUri(): Uri? = source?.uri
            override fun close() { source?.close(); source = null }
        }
    }

    private fun withCache(block: (SimpleCache) -> Unit) {
        val database = StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext())
        val cache = SimpleCache(temporary.newFolder(), NoOpCacheEvictor(), database)
        try { block(cache) } finally { cache.release(); database.close() }
    }
}
