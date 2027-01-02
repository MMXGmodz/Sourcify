package com.metrolist.music.soundcloud

import android.content.Context
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.metrolist.music.utils.downloadFileKey
import com.metrolist.music.utils.readDownloadJson
import com.metrolist.music.utils.writeDownloadJson
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.locks.ReentrantLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.withLock

internal data class SoundCloudAudioFile(
    val file: File,
    val mime: String,
    val size: Long,
    val sampleMime: String,
    val sampleRate: Int,
    val codecs: String,
)

internal class SoundCloudAudioStore(val directory: File) {
    private val locks = ConcurrentHashMap<String, ReentrantLock>()
    private fun lock(id: String) = locks.computeIfAbsent(id) { ReentrantLock() }
    private val revision = AtomicLong()
    @Volatile private var sizeCache = -1L to 0L
    private fun metadata(id: String) = File(directory, "${downloadFileKey(id)}.json")
    fun record(id: String): SoundCloudAudioFile? = runCatching {
        val json = readDownloadJson(metadata(id), 16384) ?: return null
        require(json.getString("id") == id)
        val mime = json.getString("mime")
        require(mime in setOf("audio/mpeg", "audio/mp4"))
        val extension = if (mime == "audio/mpeg") "mp3" else "m4a"
        val size = json.getLong("size").also { require(it > 0) }
        SoundCloudAudioFile(File(directory, "${downloadFileKey(id)}.$extension"), mime, size,
            json.getString("sampleMime"), json.optInt("sampleRate", -1), json.optString("codecs"))
    }.getOrNull()

    fun file(id: String): SoundCloudAudioFile? = record(id)?.takeIf { it.file.isFile && it.file.length() == it.size }

    fun prepare(id: String, checkActive: () -> Unit, create: (File) -> Format): SoundCloudAudioFile = lock(id).withLock {
        checkActive()
        file(id)?.let { return it }
        check(directory.isDirectory || directory.mkdirs())
        val prefix = ".${downloadFileKey(id)}."
        directory.listFiles().orEmpty().filter { it.name.startsWith(prefix) }.forEach { it.delete() }
        val temporary = File.createTempFile(prefix, ".partial", directory)
        try {
            val format = create(temporary)
            checkActive()
            require(temporary.length() > 0)
            RandomAccessFile(temporary, "rw").use { it.fd.sync() }
            val mime = if (format.sampleMimeType == MimeTypes.AUDIO_MPEG) "audio/mpeg" else "audio/mp4"
            val extension = if (mime == "audio/mpeg") "mp3" else "m4a"
            val output = File(directory, "${downloadFileKey(id)}.$extension")
            check(temporary.renameTo(output))
            revision.incrementAndGet()
            try {
                checkActive()
                writeDownloadJson(metadata(id), JSONObject().put("id", id).put("mime", mime).put("size", output.length())
                    .put("sampleMime", format.sampleMimeType).put("sampleRate", format.sampleRate).put("codecs", format.codecs.orEmpty()))
                checkNotNull(file(id))
            } catch (error: Throwable) { output.delete(); throw error }
        } finally { temporary.delete(); revision.incrementAndGet() }
    }

    fun remove(id: String) = lock(id).withLock {
        metadata(id).delete()
        File(directory, "${downloadFileKey(id)}.mp3").delete()
        File(directory, "${downloadFileKey(id)}.m4a").delete()
        revision.incrementAndGet()
    }

    fun discardPrivateCopy(id: String) = lock(id).withLock { file(id)?.file?.delete(); revision.incrementAndGet(); Unit }
    fun storedBytes(): Long {
        val stamp = revision.get()
        sizeCache.takeIf { it.first == stamp }?.let { return it.second }
        val size = directory.listFiles().orEmpty().filter { it.extension in setOf("mp3", "m4a") }.sumOf { it.length() }
        if (stamp == revision.get()) sizeCache = stamp to size
        return size
    }

    companion object {
        @Volatile private var instance: SoundCloudAudioStore? = null
        fun get(context: Context): SoundCloudAudioStore = instance ?: synchronized(this) {
            instance ?: SoundCloudAudioStore(File(context.applicationContext.filesDir, "soundcloud-audio")).also { instance = it }
        }
    }
}
