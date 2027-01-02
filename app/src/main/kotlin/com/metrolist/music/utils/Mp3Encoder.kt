package com.metrolist.music.utils

import android.media.AudioFormat
import de.sciss.jump3r.mp3.*
import de.sciss.jump3r.mpg.MPGLib
import java.io.Closeable
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Jump3r's high-level wrapper requires Java Sound, which Android doesn't ship.
private fun createLame(): Lame {
    val lame = Lame()
    val gain = GainAnalysis()
    val bits = BitStream()
    val presets = Presets()
    val quantizePvt = QuantizePVT()
    val quantize = Quantize()
    val vbr = VBRTag()
    val version = Version()
    val tags = ID3Tag()
    val reservoir = Reservoir()
    val takehiro = Takehiro()
    val mpg = MPGLib()
    lame.setModules(gain, bits, presets, quantizePvt, quantize, vbr, version, tags, mpg)
    bits.setModules(gain, mpg, version, vbr)
    tags.setModules(bits, version)
    presets.setModules(lame)
    quantize.setModules(bits, reservoir, quantizePvt, takehiro)
    quantizePvt.setModules(takehiro, reservoir, lame.enc.psy)
    reservoir.setModules(bits)
    takehiro.setModules(quantizePvt)
    vbr.setModules(lame, bits, version)
    return lame
}

internal class Mp3Encoder(
    private val output: OutputStream,
    private val channels: Int,
    rate: Int,
    private val encoding: Int,
) : Closeable {
    private val bytesPerSample = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> 1
        AudioFormat.ENCODING_PCM_16BIT -> 2
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
        else -> error("Unsupported PCM encoding")
    }
    private val left = IntArray(4096)
    private val right = IntArray(left.size)
    private val encoded = ByteArray(16 * 1024)
    private val lame = createLame()
    private val flags = lame.lame_init()
    private var hasAudio = false

    init {
        require(channels in 1..2 && rate in 8000..192000)
        flags.num_channels = channels
        flags.in_samplerate = rate
        flags.brate = when {
            rate < 16000 -> 64
            channels == 1 || rate < 32000 -> 96
            else -> 192
        }
        flags.quality = 5
        flags.bWriteVbrTag = false
        flags.write_id3tag_automatic = false
        check(lame.lame_init_params(flags) >= 0)
    }

    // lame_encode_buffer_int expects signed samples aligned to the most significant bit.
    private fun ByteBuffer.sample(): Int = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> ((get().toInt() and 255) - 128) shl 24
        AudioFormat.ENCODING_PCM_16BIT -> short.toInt() shl 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> ((get().toInt() and 255) shl 8) or (short.toInt() shl 16)
        AudioFormat.ENCODING_PCM_FLOAT -> (float.coerceIn(-1f, 1f) * Int.MAX_VALUE).toInt()
        else -> int
    }

    fun write(pcm: ByteBuffer) {
        pcm.order(ByteOrder.LITTLE_ENDIAN)
        val frameSize = bytesPerSample * channels
        require(pcm.remaining() % frameSize == 0)
        while (pcm.hasRemaining()) {
            val count = minOf(left.size, pcm.remaining() / frameSize)
            for (i in 0 until count) {
                left[i] = pcm.sample()
                if (channels == 2) right[i] = pcm.sample()
            }
            emit(lame.lame_encode_buffer_int(flags, left, right, count, encoded, 0, encoded.size))
            hasAudio = true
        }
    }

    fun finish() {
        check(hasAudio)
        emit(lame.lame_encode_flush(flags, encoded, 0, encoded.size))
    }

    private fun emit(size: Int) {
        check(size >= 0)
        output.write(encoded, 0, size)
    }

    override fun close() {
        lame.lame_close(flags)
    }
}
