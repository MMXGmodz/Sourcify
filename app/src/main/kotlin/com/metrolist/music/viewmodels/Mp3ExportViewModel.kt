package com.metrolist.music.viewmodels

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metrolist.music.R
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.playback.DownloadUtil
import com.metrolist.music.utils.ArchiveAudioSources
import com.metrolist.music.utils.SongEditStore
import com.metrolist.music.utils.exportMp3
import com.metrolist.music.utils.mp3FileName
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
internal class Mp3ExportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    downloads: DownloadUtil,
    private val state: SavedStateHandle,
) : ViewModel() {
    var fileName by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    private var job: Job? = null
    private val sources by lazy { ArchiveAudioSources(context, downloads) }

    fun prepare(song: MediaMetadata) {
        if (busy || fileName != null) return
        runExport {
            val name = withContext(Dispatchers.IO) {
                val audio = sources.resolve(song.id)
                if (audio == null || audio.size !in 1..Int.MAX_VALUE.toLong()) return@withContext null
                val display = SongEditStore.get(context).resolve(song)
                mp3FileName(display.artists.joinToString { it.name }, display.title)
            }
            if (name == null) {
                notifyUser(R.string.export_mp3_offline)
            } else {
                state["songId"] = song.id
                fileName = name
            }
        }
    }

    fun pickerOpened() { fileName = null }

    fun save(uri: Uri?) {
        val id = state.remove<String>("songId") ?: return
        if (uri == null) return
        runExport {
            withContext(Dispatchers.IO) { exportMp3(context, id, uri, sources::resolve) }
            notifyUser(R.string.export_mp3_complete)
        }
    }

    fun cancel() { job?.cancel() }

    private fun runExport(action: suspend () -> Unit) {
        busy = true
        job = viewModelScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notifyUser(R.string.export_mp3_failed)
            } finally {
                busy = false
            }
        }
    }

    private fun notifyUser(message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}
