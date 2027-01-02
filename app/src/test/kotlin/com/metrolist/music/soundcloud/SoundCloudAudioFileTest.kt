package com.metrolist.music.soundcloud

import android.content.Context
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.*
import androidx.media3.datasource.cache.*
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.*
import androidx.test.core.app.ApplicationProvider
import com.metrolist.music.models.MediaMetadata
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class SoundCloudAudioFileTest {
    @get:Rule val temporary = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun fixture(name: String): ByteArray = Base64.getMimeDecoder().decode(javaClass.getResourceAsStream("/audio/soundcloud/$name.base64")!!.readBytes())
    private fun playlist(name: String) = "#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXTINF:1.0,\n$name\n#EXT-X-ENDLIST\n".toByteArray()

    @Test fun mp3AacAndOpusBecomeCompleteFilesWithoutChangingEncodedAudioAndWithoutLeavingHlsChunks() {
        val database = StandaloneDatabaseProvider(context)
        val cache = SimpleCache(temporary.newFolder(), NoOpCacheEvictor(), database)
        val resources = mutableMapOf<String, ByteArray>()
        val requests = listOf("sample.mp3", "sample.ts", "sample.ogg").mapIndexed { index, name ->
            val id = "soundcloud:${7000 + index}"
            val base = "https://cf-hls-media.sndcdn.com/${7000 + index}/"
            resources[base + "index.m3u8"] = playlist(name)
            resources[base + name] = fixture(name)
            songDownloadRequest(MediaMetadata(id, "Test", emptyList(), 1, null))
        }
        resources["youtube-id"] = fixture("sample.mp3")
        var online = true
        var resolves = 0
        val upstream = soundCloudResolvingDataSource(fixtureSource { uri ->
            check(online) { "Offline playback attempted the network" }
            resources[uri] ?: error("Unexpected URL $uri")
        }) { id -> resolves++; "https://cf-hls-media.sndcdn.com/${id.substringAfter(':')}/index.m3u8" }
        val factory = SoundCloudFileDownloaderFactory(context, database, cache, upstream)
        val store = SoundCloudAudioStore.get(context)
        try {
            requests.forEachIndexed { index, request ->
                var progress = -1f
                factory.createDownloader(request).download { _, _, value -> progress = value }
                assertEquals(100f, progress, .01f)
                val saved = requireNotNull(store.file(request.id))
                val source = temporary.newFile().apply { writeBytes(fixture(listOf("sample.mp3", "sample.ts", "sample.ogg")[index])) }
                val original = packets(source)
                val result = packets(saved.file)
                assertEquals("Encoded sample bytes must survive remuxing unchanged", original, result)
                assertEquals(if (index == 0) "audio/mpeg" else "audio/mp4", saved.mime)
                val zip = ByteArrayOutputStream()
                kotlinx.coroutines.runBlocking {
                    val track = com.metrolist.music.utils.PlaylistArchiveTrack(request.id, "Test", "Artist", 1)
                    val plan = com.metrolist.music.utils.planPlaylistArchive("SC playlist", listOf(track)) {
                        com.metrolist.music.utils.ArchiveAudio(saved.size) { saved.file.inputStream() }
                    }
                    assertEquals(1, plan.available)
                    com.metrolist.music.utils.writePlaylistArchive(plan, zip) { _, _ -> }
                }
                java.util.zip.ZipInputStream(zip.toByteArray().inputStream()).use {
                    val entry = it.nextEntry
                    assertTrue(entry.name.endsWith(if (index == 0) ".mp3" else ".m4a"))
                    assertArrayEquals(saved.file.readBytes(), it.readBytes())
                }
                val mediaSource = SoundCloudSourceFactory(context, DefaultMediaSourceFactory(context), cache, store) {}.createMediaSource(request.toMediaItem())
                assertEquals(saved.mime, mediaSource.mediaItem.localConfiguration!!.mimeType)
                online = false
                DataSourceInputStream(soundCloudFileDataSource(context, store).createDataSource(),
                    DataSpec.Builder().setUri(request.id).setKey(request.id).setPosition(100).setLength(128).build()).use {
                    assertArrayEquals(saved.file.readBytes().copyOfRange(100, 228), it.readBytes())
                }
                factory.createDownloader(request).download(null)
                online = true
            }
            assertEquals(requests.size, resolves)
            assertTrue("SC downloads must not put manifests in the normal audio cache", cache.keys.isEmpty())
            assertEquals("Staging HLS segments must be removed after the files are committed", store.storedBytes(), factory.storedBytes())
            val youtube = songDownloadRequest(MediaMetadata("youtube-id", "YT", emptyList(), 1, null))
            factory.createDownloader(youtube).download(null)
            assertTrue(cache.isCached("youtube-id", 0, resources.getValue("youtube-id").size.toLong()))
            factory.createDownloader(youtube).remove()
            requests.forEach { factory.createDownloader(it).remove(); assertNull(store.record(it.id)) }
            assertEquals(0L, factory.storedBytes())
        } finally { factory.close(); cache.release(); database.close() }
    }

    @Test fun fragmentedMp4InitializationAndEverySegmentBecomeOnePlayableAudioFile() {
        val resources = mutableMapOf<String, ByteArray>()
        val base = "https://cf-hls-media.sndcdn.com/7777/"
        resources[base + "index.m3u8"] = javaClass.getResourceAsStream("/audio/soundcloud/fmp4/playlist.m3u8")!!.readBytes()
        listOf("init.mp4", "playlist0.m4s", "playlist1.m4s", "playlist2.m4s", "playlist3.m4s", "playlist4.m4s").forEach {
            resources[base + it] = fixture("fmp4/$it")
        }
        val database = StandaloneDatabaseProvider(context)
        val cache = SimpleCache(temporary.newFolder(), NoOpCacheEvictor(), database)
        val upstream = soundCloudResolvingDataSource(fixtureSource { resources.getValue(it) }) { base + "index.m3u8" }
        val factory = SoundCloudFileDownloaderFactory(context, database, cache, upstream)
        val request = songDownloadRequest(MediaMetadata("soundcloud:7777", "FMP4", emptyList(), 1, null))
        try {
            factory.createDownloader(request).download(null)
            val file = requireNotNull(SoundCloudAudioStore.get(context).file(request.id)).file
            val original = temporary.newFile().apply {
                outputStream().use { out ->
                    out.write(resources.getValue(base + "init.mp4"))
                    repeat(5) { out.write(resources.getValue(base + "playlist$it.m4s")) }
                }
            }
            assertEquals(packets(original), packets(file))
            factory.createDownloader(request).remove()
        } finally { factory.close(); cache.release(); database.close() }
    }

    @Test fun cancelledConversionNeverPublishesPartialAudio() {
        val input = temporary.newFile().apply { writeBytes(fixture("sample.mp3")) }
        val store = SoundCloudAudioStore(temporary.newFolder())
        var reads = 0
        try {
            store.prepare("soundcloud:8000", { if (++reads > 3) throw InterruptedException() }) { remuxAudioFile(input, it) { if (++reads > 3) throw InterruptedException() } }
            fail("Cancelled conversion must not commit")
        } catch (_: InterruptedException) {}
        assertNull(store.record("soundcloud:8000"))
        assertTrue(store.directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun standardAesHlsTransportIsRemovedWhileOriginalAudioPacketsArePreserved() {
        val key = ByteArray(16) { (it + 1).toByte() }
        val iv = ByteArray(16) { 0 }
        val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), javax.crypto.spec.IvParameterSpec(iv))
        val encoded = cipher.doFinal(fixture("sample.mp3"))
        val base = "https://cf-hls-media.sndcdn.com/7800/"
        val resources = mapOf(base + "index.m3u8" to
            "#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXT-X-KEY:METHOD=AES-128,URI=\"key\",IV=0x00000000000000000000000000000000\n#EXTINF:1.0,\nsegment\n#EXT-X-ENDLIST\n".toByteArray(),
            base + "key" to key, base + "segment" to encoded)
        val database = StandaloneDatabaseProvider(context)
        val cache = SimpleCache(temporary.newFolder(), NoOpCacheEvictor(), database)
        val upstream = soundCloudResolvingDataSource(fixtureSource { resources.getValue(it) }) { base + "index.m3u8" }
        val factory = SoundCloudFileDownloaderFactory(context, database, cache, upstream)
        val request = songDownloadRequest(MediaMetadata("soundcloud:7800", "AES transport", emptyList(), 1, null))
        try {
            factory.createDownloader(request).download(null)
            val source = temporary.newFile().apply { writeBytes(fixture("sample.mp3")) }
            assertEquals(packets(source), packets(requireNotNull(SoundCloudAudioStore.get(context).file(request.id)).file))
            factory.createDownloader(request).remove()
        } finally { factory.close(); cache.release(); database.close() }
    }

    private data class Packets(val mime: String?, val rate: Int, val channels: Int, val count: Int, val sha: String)
    private fun packets(file: File): Packets {
        var source = FileDataSource()
        source.open(DataSpec(Uri.fromFile(file)))
        var input = DefaultExtractorInput(source, 0, file.length())
        val extractor = DefaultExtractorsFactory().createExtractors().first { try { it.sniff(input) } finally { input.resetPeekPosition() } }
        var format: Format? = null
        var count = 0
        val digest = MessageDigest.getInstance("SHA-256")
        var selected: Int? = null
        val output = object : TrackOutput {
            override fun format(value: Format) { format = value }
            override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
                val bytes = ByteArray(minOf(length, 65536)); val n = input.read(bytes, 0, bytes.size)
                if (n > 0) digest.update(bytes, 0, n)
                return n
            }
            override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
                val bytes = ByteArray(length); data.readBytes(bytes, 0, length); digest.update(bytes)
            }
            override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) { if (size > 0) count++ }
        }
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput {
                if (type != C.TRACK_TYPE_AUDIO) return DummyTrackOutput()
                if (selected == null) selected = id
                return if (selected == id) output else DummyTrackOutput()
            }
            override fun endTracks() {}
            override fun seekMap(seekMap: SeekMap) {}
        })
        try {
            val position = PositionHolder()
            while (true) when (extractor.read(input, position)) {
                Extractor.RESULT_END_OF_INPUT -> break
                Extractor.RESULT_SEEK -> {
                    source.close(); source = FileDataSource()
                    source.open(DataSpec.Builder().setUri(Uri.fromFile(file)).setPosition(position.position).build())
                    input = DefaultExtractorInput(source, position.position, file.length())
                }
            }
        } finally { extractor.release(); source.close() }
        return Packets(format!!.sampleMimeType, format!!.sampleRate, format!!.channelCount, count, digest.digest().joinToString("") { "%02x".format(it) })
    }

    private fun fixtureSource(bytes: (String) -> ByteArray) = DataSource.Factory {
        object : DataSource {
            private var source: ByteArrayDataSource? = null
            override fun addTransferListener(listener: TransferListener) {}
            override fun open(spec: DataSpec): Long { source = ByteArrayDataSource(bytes(spec.uri.toString())); return source!!.open(spec) }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = source!!.read(buffer, offset, length)
            override fun getUri(): Uri? = source?.uri
            override fun close() { source?.close(); source = null }
        }
    }
}
