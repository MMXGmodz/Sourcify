package com.metrolist.music.utils

import android.app.Application
import android.media.AudioFormat
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class Mp3ExportTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun suggestedNameUsesOneExtensionAndNoPathComponents() {
        assertEquals("Artist - Song.mp3", mp3FileName("Artist", "Song.MP3"))
        assertEquals("Song.mp3", mp3FileName("", "Song.flac"))
        assertEquals("AC_DC - Test_.mp3", mp3FileName("AC/DC", "Test?"))
        assertEquals("Audio.mp3", mp3FileName(" ", ""))
    }

    @Test fun standaloneMp3IsCopiedExactlyWithTags() = runBlocking {
        val content = "ID3".toByteArray() + encode(2, 44100, AudioFormat.ENCODING_PCM_16BIT)
        val file = temporary.newFile().apply { writeBytes(content) }
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(file.path),
            MediaFormat.createAudioFormat("audio/mpeg", 44100, 2), content)
        val output = ByteArrayOutputStream()
        writeMp3(file, output)
        assertArrayEquals(content, output.toByteArray())
    }

    @Test fun mismatchedMimeOrContainerCannotBePassedThrough() {
        assertFalse(isStandaloneMp3("audio/mp4a-latm", "ID3".toByteArray()))
        assertFalse(isStandaloneMp3("audio/mpeg", "0000ftyp".toByteArray()))
        assertFalse(isStandaloneMp3("audio/mpeg", byteArrayOf(0xff.toByte(), 0xf1.toByte())))
    }

    @Test fun rawPcmFromExtractorIsEncodedInBlocks() = runBlocking {
        val file = temporary.newFile().apply { writeBytes("RIFF0000WAVE".toByteArray()) }
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(file.path),
            MediaFormat.createAudioFormat("audio/raw", 48000, 2), ByteArray(48000 * 4 * 2))
        val output = ByteArrayOutputStream()
        writeMp3(file, output)
        val mp3 = output.toByteArray()
        assertEquals("mp3", archiveAudioExtension(mp3))
        assertEquals(0xfb, mp3[1].toInt() and 0xff)
        assertEquals(11, (mp3[2].toInt() and 0xff) ushr 4) // MPEG-1 Layer III, 192 kb/s
        assertTrue(mp3.size in 48000..50000)
    }

    @Test fun compressedTrackDrainsDecoderToEndOfStreamAndIgnoresVideo() = runBlocking {
        val file = temporary.newFile().apply { writeBytes("0000ftyp".toByteArray()) }
        val source = DataSource.toDataSource(file.path)
        ShadowMediaExtractor.addTrack(source, MediaFormat.createVideoFormat("video/avc", 640, 480), ByteArray(16))
        // Robolectric's pass-through codec takes already decoded PCM as its fixture.
        ShadowMediaExtractor.addTrack(source, MediaFormat.createAudioFormat("audio/mp4a-latm", 44100, 2),
            ByteArray(44100 * 4))
        val output = ByteArrayOutputStream()
        writeMp3(file, output)
        assertEquals("mp3", archiveAudioExtension(output.toByteArray()))
        assertTrue(output.size() in 24000..26000)
    }

    @Test fun monoAndFloatPcmEncodeWithoutDiscardingTheFinalBlock() {
        val mono = encode(1, 44100, AudioFormat.ENCODING_PCM_FLOAT)
        assertEquals("mp3", archiveAudioExtension(mono))
        assertEquals(3, (mono[3].toInt() and 0xff) ushr 6)
        assertTrue(mono.size in 12000..13500)
    }

    @Test fun emptyOrTruncatedPcmDoesNotProduceAnExport() {
        Mp3Encoder(ByteArrayOutputStream(), 2, 48000, AudioFormat.ENCODING_PCM_16BIT).use {
            assertThrows(IllegalArgumentException::class.java) { it.write(ByteBuffer.allocate(3)) }
            assertThrows(IllegalStateException::class.java) { it.finish() }
        }
    }

    private fun encode(channels: Int, rate: Int, encoding: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val float = encoding == AudioFormat.ENCODING_PCM_FLOAT
        val pcm = ByteBuffer.allocate(channels * rate * (if (float) 4 else 2)).order(ByteOrder.LITTLE_ENDIAN)
        repeat(channels * rate) { if (float) pcm.putFloat(0.125f) else pcm.putShort(512) }
        pcm.flip()
        Mp3Encoder(output, channels, rate, encoding).use {
            it.write(pcm)
            it.finish()
        }
        return output.toByteArray()
    }
}
