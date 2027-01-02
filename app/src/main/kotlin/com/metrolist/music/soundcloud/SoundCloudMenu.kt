package com.metrolist.music.soundcloud

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalDownloadUtil
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.models.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadService
import com.metrolist.music.playback.ExoDownloadService

@Composable
internal fun SoundCloudMenu(metadata: MediaMetadata, onDismiss: () -> Unit, scrollable: Boolean = true) {
    val database = LocalDatabase.current
    val connection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val display = com.metrolist.music.utils.rememberSongEdits(metadata.id, metadata) { it } ?: metadata
    val downloadUtil = LocalDownloadUtil.current
    val download by remember(metadata.id) { downloadUtil.getDownload(metadata.id) }
        .collectAsStateWithLifecycle(initialValue = null)
    val song by database.song(metadata.id).collectAsStateWithLifecycle(initialValue = null)
    var playlist by remember(metadata.id) { mutableStateOf(false) }
    var sharing by remember(metadata.id) { mutableStateOf(false) }
    var info by remember(metadata.id) { mutableStateOf(false) }
    if (info) SoundCloudSongInfoSheet(metadata) { info = false }
    com.metrolist.music.ui.menu.AddToPlaylistDialog(isVisible = playlist, allowSyncing = false,
        onGetSong = { database.withTransaction { insert(metadata) }; listOf(metadata.id) },
        onGetSongIds = { listOf(metadata.id) }, onDismiss = { playlist = false })
    val scroll = if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier
    Column(Modifier.fillMaxWidth().then(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(display.title, style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.sc_title), color = SoundCloudOrange)
        com.metrolist.music.ui.component.SongEditAction(metadata, onDismiss)
        val downloading = download?.state in listOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING)
        TextButton(enabled = download?.state != Download.STATE_REMOVING, onClick = {
            if (downloading || download?.state == Download.STATE_COMPLETED) {
                DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, metadata.id, false)
            } else downloadUtil.download(metadata)
        }) {
            if (downloading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            else Icon(painterResource(if (download?.state == Download.STATE_COMPLETED) R.drawable.offline else R.drawable.download), null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(when {
                downloading -> R.string.downloading
                download?.state == Download.STATE_COMPLETED -> R.string.remove_download
                else -> R.string.action_download
            }))
        }
        com.metrolist.music.ui.menu.DownloadExtrasAction(metadata.id)
        com.metrolist.music.ui.menu.Mp3ExportAction(metadata, onDismiss)
        TextButton(onClick = { info = true }) {
            Icon(painterResource(R.drawable.info), null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.details))
        }
        TextButton(onClick = {
            scope.launch {
                withContext(Dispatchers.IO) {
                    if (song == null) database.insert(metadata)
                    database.update((song?.song ?: metadata.toSongEntity()).toggleLike(syncToYouTube = false))
                }
                onDismiss()
            }
        }) {
            Icon(painterResource(R.drawable.favorite), null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(if (song?.song?.liked == true) R.string.tv_unfavorite else R.string.tv_favorite))
        }
        TextButton(onClick = { connection.playNext(metadata.toMediaItem()); onDismiss() }) {
            Icon(painterResource(R.drawable.queue_music), null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.play_next))
        }
        TextButton(onClick = { connection.addToQueue(metadata.toMediaItem()); onDismiss() }) {
            Icon(painterResource(R.drawable.queue_music), null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.add_to_queue))
        }
        TextButton(onClick = { playlist = true }) {
            Icon(painterResource(R.drawable.playlist_add), null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.add_to_playlist))
        }
        TextButton(enabled = !sharing, onClick = {
            sharing = true
            scope.launch {
                try {
                    val url = SoundCloudRepository.get(context).permalink(metadata.id)
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(android.content.Intent.EXTRA_TEXT, url)
                    context.startActivity(android.content.Intent.createChooser(intent, null))
                    onDismiss()
                } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (_: Exception) { android.widget.Toast.makeText(context, R.string.sc_error_network, android.widget.Toast.LENGTH_LONG).show() }
                finally { sharing = false }
            }
        }) {
            Icon(painterResource(R.drawable.share), null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.share))
        }
    }
}
