package com.metrolist.music.utils

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun mp3FileName(artist: String, title: String): String {
    val name = title.trim().replace(Regex("(?i)\\.(mp3|wav|flac|ogg|opus|m4a|aac|webm|mp4)$"), "")
    val base = listOf(artist.trim(), name).filter { it.isNotBlank() }.joinToString(" - ")
    return safeArchiveName(base.ifBlank { "Audio" }) + ".mp3"
}

internal suspend fun exportMp3(
    context: Context,
    id: String,
    uri: Uri,
    resolve: suspend (String) -> ArchiveAudio?,
) {
    val resolver = context.contentResolver
    var temporary: File? = null
    try {
        // MediaExtractor needs a seekable input. A complete cache entry may span many files.
        val source = LocalAudioStore.get(context).fileForId(id) ?: run {
            val audio = checkNotNull(resolve(id))
            require(audio.size in 1..Int.MAX_VALUE.toLong())
            val file = File.createTempFile("mp3-source-", ".tmp", context.cacheDir)
            temporary = file
            audio.open().use { input ->
                file.outputStream().use { copyDownloadedOriginal(input, it, audio.size) }
            }
            file
        }
        checkNotNull(resolver.openOutputStream(uri, "wt")).buffered(64 * 1024).use {
            writeMp3(source, it)
            currentCoroutineContext().ensureActive()
        }
    } catch (failure: Throwable) {
        runCatching { DocumentsContract.deleteDocument(resolver, uri) }
        throw failure
    } finally {
        temporary?.delete()
    }
}

internal fun isStandaloneMp3(mime: String, header: ByteArray): Boolean =
    mime == MediaFormat.MIMETYPE_AUDIO_MPEG && archiveAudioExtension(header) == "mp3"

internal suspend fun writeMp3(file: File, output: OutputStream) {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(file.absolutePath)
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        val format = extractor.getTrackFormat(track)
        val mime = checkNotNull(format.getString(MediaFormat.KEY_MIME))
        extractor.selectTrack(track)
        check(extractor.sampleTrackIndex == track && extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
        val header = ByteArray(64)
        file.inputStream().use { it.read(header) }
        when {
            isStandaloneMp3(mime, header) ->
                file.inputStream().use { copyDownloadedOriginal(it, output, file.length()) }
            mime == MediaFormat.MIMETYPE_AUDIO_RAW -> format.encoder(output).use { encoder ->
                val buffer = ByteBuffer.allocateDirect(256 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    buffer.position(0).limit(size)
                    encoder.write(buffer)
                    if (!extractor.advance()) break
                }
                encoder.finish()
            }
            else -> extractor.transcode(format, mime, output)
        }
    } finally {
        extractor.release()
    }
}

private fun MediaFormat.encoder(output: OutputStream) = Mp3Encoder(
    output,
    getInteger(MediaFormat.KEY_CHANNEL_COUNT),
    getInteger(MediaFormat.KEY_SAMPLE_RATE),
    if (containsKey(MediaFormat.KEY_PCM_ENCODING)) getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT,
)

private suspend fun MediaExtractor.transcode(format: MediaFormat, mime: String, output: OutputStream) {
    val decoder = MediaCodec.createDecoderByType(mime)
    var encoder: Mp3Encoder? = null
    try {
        decoder.configure(format, null, null, 0)
        decoder.start()
        val info = MediaCodec.BufferInfo()
        var inputEnded = false
        var lastProgress = SystemClock.elapsedRealtime()
        while (true) {
            currentCoroutineContext().ensureActive()
            check(SystemClock.elapsedRealtime() - lastProgress < 15_000)
            if (!inputEnded) {
                val index = decoder.dequeueInputBuffer(10_000)
                if (index >= 0) {
                    val buffer = checkNotNull(decoder.getInputBuffer(index))
                    buffer.clear()
                    val size = readSampleData(buffer, 0)
                    if (size < 0) {
                        decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputEnded = true
                    } else {
                        check(sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0)
                        decoder.queueInputBuffer(index, 0, size, sampleTime.coerceAtLeast(0), 0)
                        advance()
                    }
                    lastProgress = SystemClock.elapsedRealtime()
                }
            }
            val index = decoder.dequeueOutputBuffer(info, 10_000)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && encoder != null) {
                error("Audio format changed during export")
            }
            if (index < 0) continue
            try {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val pcm = checkNotNull(decoder.getOutputBuffer(index))
                    pcm.position(info.offset).limit(info.offset + info.size)
                    val target = encoder ?: decoder.outputFormat.encoder(output).also { encoder = it }
                    target.write(pcm)
                }
                lastProgress = SystemClock.elapsedRealtime()
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            } finally {
                decoder.releaseOutputBuffer(index, false)
            }
        }
        checkNotNull(encoder).finish()
    } finally {
        decoder.release()
        encoder?.close()
    }
}
