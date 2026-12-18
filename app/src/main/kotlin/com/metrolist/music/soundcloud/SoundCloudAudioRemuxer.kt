package com.metrolist.music.soundcloud

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UriUtil
import androidx.media3.datasource.*
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.hls.playlist.*
import androidx.media3.exoplayer.upstream.ParsingLoadable
import androidx.media3.extractor.*
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Mp4Muxer
import java.io.*
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Demuxes encoded audio packets; no decoder, encoder or network source is involved. */
internal fun remuxSoundCloudAudio(
    cache: Cache,
    id: String,
    output: File,
    checkActive: () -> Unit = {},
): Format {
    val factory = CacheDataSource.Factory().setCache(cache).setCacheWriteDataSinkFactory(null)
        .setUpstreamDataSourceFactory(PlaceholderDataSource.FACTORY)
    fun load(uri: android.net.Uri) = ParsingLoadable.load(factory.createDataSource(), HlsPlaylistParser(), uri, C.DATA_TYPE_MANIFEST)
    val root = load(android.net.Uri.parse(id))
    val playlist = when (root) {
        is HlsMediaPlaylist -> root
        is HlsMultivariantPlaylist -> {
            val uri = root.audios.firstOrNull { it.url != null }?.url ?: root.variants.firstOrNull()?.url
                ?: throw IOException("No audio playlist")
            load(uri) as? HlsMediaPlaylist ?: throw IOException("No media playlist")
        }
        else -> throw IOException("Unsupported playlist")
    }
    if (!playlist.hasEndTag || playlist.segments.isEmpty() || playlist.protectionSchemes != null) throw IOException("Incomplete or protected audio")
    val joined = File.createTempFile("soundcloud-hls-", ".input", output.parentFile)
    try {
        var written = 0L
        fun append(segment: HlsMediaPlaylist.Segment, target: OutputStream) {
            checkActive()
            val uri = UriUtil.resolveToUri(playlist.baseUri, segment.url)
            val spec = DataSpec.Builder().setUri(uri).setPosition(segment.byteRangeOffset).setLength(segment.byteRangeLength).build()
            val raw = DataSourceInputStream(factory.createDataSource(), spec)
            val input = segment.fullSegmentEncryptionKeyUri?.let { keyUrl ->
                val key = DataSourceInputStream(factory.createDataSource(), DataSpec(UriUtil.resolveToUri(playlist.baseUri, keyUrl)))
                    .use { it.readBytesLimited(16) }
                if (key.size != 16) throw IOException("Unsupported HLS key")
                val ivText = requireNotNull(segment.encryptionIV).removePrefix("0x").padStart(32, '0')
                if (!ivText.matches(Regex("[0-9a-fA-F]{32}"))) throw IOException("Invalid HLS IV")
                val iv = ByteArray(16) { ivText.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
                CipherInputStream(raw, cipher)
            } ?: raw
            input.use {
                val buffer = ByteArray(65536)
                while (true) {
                    checkActive()
                    val count = it.read(buffer)
                    if (count < 0) break
                    written += count
                    if (written > 2_147_483_647L) throw IOException("Audio is too large")
                    target.write(buffer, 0, count)
                }
            }
        }
        FileOutputStream(joined).use { target ->
            val initialization = playlist.segments.first().initializationSegment
            initialization?.let { append(it, target) }
            playlist.segments.forEach { segment ->
                val current = segment.initializationSegment
                if (current?.url != initialization?.url || current?.byteRangeOffset != initialization?.byteRangeOffset ||
                    current?.byteRangeLength != initialization?.byteRangeLength) throw IOException("Audio initialization changes within track")
                append(segment, target)
            }
        }
        return remuxAudioFile(joined, output, checkActive)
    } finally { joined.delete() }
}

private fun InputStream.readBytesLimited(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(limit + 1)
    while (true) {
        val count = read(buffer, 0, minOf(buffer.size, limit + 1 - out.size()))
        if (count < 0) return out.toByteArray()
        out.write(buffer, 0, count)
        if (out.size() > limit) throw IOException("Audio key is too large")
    }
}

internal fun remuxAudioFile(input: File, output: File, checkActive: () -> Unit = {}): Format {
    var source = FileDataSource()
    source.open(DataSpec(android.net.Uri.fromFile(input)))
    var reader = DefaultExtractorInput(source, 0, input.length())
    val extractor = DefaultExtractorsFactory().createExtractors().firstOrNull { candidate ->
        try { candidate.sniff(reader) } finally { reader.resetPeekPosition() }
    } ?: run { source.close(); throw IOException("Unsupported audio container") }
    val packets = AudioPackets(output, checkActive)
    extractor.init(object : ExtractorOutput {
        private var selected: Int? = null
        override fun track(id: Int, type: Int): TrackOutput {
            if (type != C.TRACK_TYPE_AUDIO) return DummyTrackOutput()
            if (selected == null) selected = id
            return if (selected == id) packets else DummyTrackOutput()
        }
        override fun endTracks() {}
        override fun seekMap(seekMap: SeekMap) {}
    })
    try {
        val position = PositionHolder()
        while (true) {
            checkActive()
            when (extractor.read(reader, position)) {
                Extractor.RESULT_END_OF_INPUT -> break
                Extractor.RESULT_SEEK -> {
                    source.close()
                    source = FileDataSource()
                    source.open(DataSpec.Builder().setUri(android.net.Uri.fromFile(input)).setPosition(position.position).build())
                    reader = DefaultExtractorInput(source, position.position, input.length())
                }
            }
        }
        if (packets.samples == 0) throw IOException("No audio samples")
        return requireNotNull(packets.audioFormat)
    } finally { try { packets.close() } finally { extractor.release(); source.close() } }
}

private class AudioPackets(private val file: File, private val checkActive: () -> Unit) : TrackOutput, AutoCloseable {
    var audioFormat: Format? = null
    var samples = 0
    private val pending = ByteArrayOutputStream()
    private var stream: FileOutputStream? = null
    private var muxer: Mp4Muxer? = null
    private var track = -1
    private var firstTime = C.TIME_UNSET
    override fun format(format: Format) {
        val previous = audioFormat
        if (previous != null) {
            if (previous.sampleMimeType != format.sampleMimeType || previous.sampleRate != format.sampleRate ||
                previous.channelCount != format.channelCount) throw IOException("Audio format changes within track")
            return
        }
        if (format.drmInitData != null) throw IOException("Protected audio cannot be exported")
        audioFormat = format
        stream = FileOutputStream(file)
        if (format.sampleMimeType != MimeTypes.AUDIO_MPEG) {
            if (format.sampleMimeType !in Mp4Muxer.SUPPORTED_AUDIO_SAMPLE_MIME_TYPES) throw IOException("Unsupported audio codec")
            muxer = Mp4Muxer.Builder(stream!!).build().also { track = it.addTrack(format) }
        }
    }
    override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
        checkActive()
        val buffer = ByteArray(minOf(length, 65536))
        val count = input.read(buffer, 0, buffer.size)
        if (count < 0) { if (allowEndOfInput) return C.RESULT_END_OF_INPUT else throw EOFException() }
        pending.write(buffer, 0, count)
        if (pending.size() > 2 * 1024 * 1024) throw IOException("Audio sample is too large")
        return count
    }
    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        checkActive()
        if (pending.size() + length > 2 * 1024 * 1024) throw IOException("Audio sample is too large")
        val bytes = ByteArray(length); data.readBytes(bytes, 0, length); pending.write(bytes)
    }
    override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
        checkActive()
        if (cryptoData != null) throw IOException("Protected audio cannot be exported")
        val bytes = pending.toByteArray()
        val start = bytes.size - offset - size
        if (start < 0 || size <= 0) throw IOException("Invalid audio sample")
        val sample = bytes.copyOfRange(start, start + size)
        pending.reset(); pending.write(bytes, bytes.size - offset, offset)
        if (firstTime == C.TIME_UNSET) firstTime = timeUs
        if (muxer == null) checkNotNull(stream).write(sample) else {
            muxer!!.writeSampleData(track, ByteBuffer.wrap(sample), BufferInfo((timeUs - firstTime).coerceAtLeast(0), size, flags))
        }
        samples++
    }
    override fun close() { try { muxer?.close() } finally { stream?.close() } }
}
