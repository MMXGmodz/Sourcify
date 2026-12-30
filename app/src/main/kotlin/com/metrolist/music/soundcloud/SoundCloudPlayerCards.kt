package com.metrolist.music.soundcloud

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.ui.component.ExpandableBottomSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
private fun rememberSoundCloudDetails(song: MediaMetadata): Pair<SoundCloudDetails?, SoundCloudFailure?> {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val result by produceState<Pair<SoundCloudDetails?, SoundCloudFailure?>>(null to null, song.id) {
        value = try {
            val details = SoundCloudRepository.get(context).details(song.id)
            saveSoundCloudMetadata(database, com.metrolist.music.utils.SongEditStore.apply(details.track.metadata()), details.track.artistArtwork)
            details to null
        } catch (cancel: CancellationException) { throw cancel }
        catch (failure: SoundCloudException) { null to failure.reason }
    }
    return result
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoundCloudSongInfoSheet(song: MediaMetadata, onDismiss: () -> Unit) {
    val (details, error) = rememberSoundCloudDetails(song)
    ExpandableBottomSheet(onDismissRequest = onDismiss, containerBrush = com.metrolist.music.ui.theme.screenHeaderBrush(),
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.details), style = MaterialTheme.typography.headlineSmall)
            AsyncImage(details?.track?.artwork ?: song.thumbnailUrl, null, Modifier.size(112.dp), contentScale = ContentScale.Crop)
            Text(details?.track?.title ?: song.title, style = MaterialTheme.typography.titleLarge)
            Text(details?.track?.artist ?: song.artists.joinToString { it.name })
            Text(stringResource(R.string.sc_title), color = SoundCloudOrange)
            val duration = details?.track?.duration ?: song.duration
            Text(stringResource(R.string.sc_duration, "%d:%02d".format(duration.coerceAtLeast(0) / 60, duration.coerceAtLeast(0) % 60)))
            if (details == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(soundCloudError(it), color = MaterialTheme.colorScheme.error) }
            details?.let { info ->
                val numbers = java.text.NumberFormat.getIntegerInstance()
                Text(stringResource(R.string.sc_plays, numbers.format(info.plays)))
                Text(stringResource(R.string.sc_likes_count, numbers.format(info.likes)))
                Text(stringResource(R.string.sc_comments_count, numbers.format(info.commentCount)))
                if (info.genre.isNotBlank()) Text(stringResource(R.string.sc_genre, info.genre))
                if (info.released.isNotBlank()) Text(stringResource(R.string.sc_uploaded, info.released.take(10)))
                if (info.license.isNotBlank()) Text(stringResource(R.string.sc_license, info.license))
                if (info.description.isNotBlank()) { HorizontalDivider(); Text(info.description) }
            }
        }
    }
}

@Composable
internal fun SoundCloudPlayerContextCards(song: MediaMetadata, onNavigate: (String) -> Unit,
    beforeSongInfo: @Composable () -> Unit, informationOnly: Boolean, onDismissInformation: () -> Unit) {
    if (informationOnly) { SoundCloudSongInfoSheet(song, onDismissInformation); return }
    val (details, error) = rememberSoundCloudDetails(song)
    val context = LocalContext.current
    var showInfo by remember(song.id) { mutableStateOf(false) }
    val artistId = details?.track?.artistId ?: song.artists.firstOrNull()?.id?.takeIf(::isSoundCloudArtistId)
    val artist by produceState<SoundCloudArtist?>(null, artistId) {
        value = null
        if (artistId != null) try { value = SoundCloudRepository.get(context).artist(artistId) }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { }
    }
    val related by produceState<List<SoundCloudArtist>>(emptyList(), artistId) {
        value = emptyList()
        if (artistId != null) try { value = SoundCloudRepository.get(context).relatedArtists(artistId).artists }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        artistId?.let { id ->
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().clickable { onNavigate("artist/${Uri.encode(id)}") }.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.player_about_artist), style = MaterialTheme.typography.titleLarge)
                    AsyncImage(artist?.artwork ?: details?.track?.artistArtwork, null, Modifier.fillMaxWidth().height(220.dp), contentScale = ContentScale.Crop)
                    Text(artist?.name ?: details?.track?.artist ?: song.artists.joinToString { it.name }, style = MaterialTheme.typography.headlineSmall)
                    artist?.let { Text(stringResource(R.string.sc_followers, java.text.NumberFormat.getIntegerInstance().format(it.followers)), color = SoundCloudOrange) }
                    TextButton(onClick = { onNavigate("artist/${Uri.encode(id)}") }) { Text(stringResource(R.string.sc_artist_profile)) }
                }
            }
        }
        SoundCloudArtistSuggestions(related) { onNavigate("artist/${Uri.encode(it)}") }
        SoundCloudCommentsCard(song)
        beforeSongInfo()
        Surface(onClick = { showInfo = true }, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.details), style = MaterialTheme.typography.titleLarge)
                Text(song.title)
                details?.genre?.takeIf { it.isNotBlank() }?.let { Text(it, color = SoundCloudOrange) }
                error?.let { Text(soundCloudError(it), color = MaterialTheme.colorScheme.error) }
                Text(stringResource(R.string.player_more), color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    if (showInfo) SoundCloudSongInfoSheet(song) { showInfo = false }
}

@Composable
private fun SoundCloudCommentRow(comment: SoundCloudComment, song: MediaMetadata) {
    val player = LocalPlayerConnection.current
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AsyncImage(comment.author?.artwork, null, Modifier.size(36.dp), contentScale = ContentScale.Crop)
            Text(comment.author?.name ?: stringResource(R.string.sc_title), style = MaterialTheme.typography.titleSmall)
            comment.timestampMs?.let { time ->
                val stamp = "%d:%02d".format(time / 60000, time / 1000 % 60)
                Text(stamp, color = SoundCloudOrange, modifier = Modifier.clickable {
                    if (player?.mediaMetadata?.value?.id == song.id) player.seekTo(time.coerceIn(0, song.duration.coerceAtLeast(0).toLong() * 1000))
                })
            }
        }
        Text(comment.body)
        if (comment.created.isNotBlank()) Text(comment.created.take(10), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SoundCloudCommentsCard(song: MediaMetadata) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewport = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    var visible by remember(song.id) { mutableStateOf(false) }
    var comments by remember(song.id) { mutableStateOf(emptyList<SoundCloudComment>()) }
    var next by remember(song.id) { mutableStateOf<String?>(null) }
    var busy by remember(song.id) { mutableStateOf(false) }
    var error by remember(song.id) { mutableStateOf<SoundCloudFailure?>(null) }
    var all by remember(song.id) { mutableStateOf(false) }
    val pages = remember(song.id) { mutableSetOf<String>() }
    fun load(more: Boolean = false) {
        if (busy) return
        val cursor = if (more) next ?: return else null
        busy = true; error = null
        scope.launch {
            try {
                val page = SoundCloudRepository.get(context).comments(song.id, cursor)
                comments = (if (more) comments + page.comments else page.comments).distinctBy { it.id }
                cursor?.let(pages::add)
                next = page.next?.takeUnless { it in pages }
            } catch (cancel: CancellationException) { throw cancel }
            catch (failure: SoundCloudException) { error = failure.reason }
            finally { busy = false }
        }
    }
    LaunchedEffect(song.id, visible) { if (visible) load() }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.onGloballyPositioned { position ->
            val bounds = position.boundsInWindow()
            if (bounds.top < viewport && bounds.bottom > 0) visible = true
        }) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text(stringResource(R.string.sc_comments), style = MaterialTheme.typography.titleLarge)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
            comments.take(3).forEach { SoundCloudCommentRow(it, song) }
            if (visible && !busy && comments.isEmpty() && error == null) Text(stringResource(R.string.sc_no_comments), Modifier.padding(vertical = 12.dp))
            error?.let { Text(soundCloudError(it)); TextButton(onClick = { load() }) { Text(stringResource(R.string.sc_retry)) } }
            if (comments.isNotEmpty()) TextButton(onClick = { all = true }) { Text(stringResource(R.string.sc_all_comments)) }
        }
    }
    if (all) ExpandableBottomSheet(onDismissRequest = { all = false }, containerBrush = com.metrolist.music.ui.theme.screenHeaderBrush(), contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxHeight(.85f).padding(24.dp)) {
            Text(stringResource(R.string.sc_comments), style = MaterialTheme.typography.headlineSmall)
            LazyColumn(Modifier.weight(1f)) {
                items(comments, key = { it.id }) { SoundCloudCommentRow(it, song); HorizontalDivider() }
                if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                error?.let { failure -> item { Text(soundCloudError(failure)); TextButton(onClick = { load(next != null) }) { Text(stringResource(R.string.sc_retry)) } } }
                if (next != null && !busy) item { TextButton(onClick = { load(true) }) { Text(stringResource(R.string.sc_more)) } }
            }
        }
    }
}

internal class CommentTimeline(comments: List<SoundCloudComment>) {
    private val timed = comments.filter { it.timestampMs != null }.sortedBy { it.timestampMs }
        .distinctBy { it.timestampMs }

    fun at(position: Long): SoundCloudComment? {
        val result = timed.binarySearch { it.timestampMs!!.compareTo(position) }
        val index = if (result >= 0) result else -result - 2
        return timed.getOrNull(index)?.takeIf { position - it.timestampMs!! in 0L until 3000L }
    }
}

@Composable
internal fun TimedSoundCloudComment(id: String, position: () -> Long) {
    val context = LocalContext.current
    val timeline by produceState<CommentTimeline?>(null, id) {
        try {
            value = CommentTimeline(SoundCloudRepository.get(context).comments(id).comments)
        } catch (_: SoundCloudException) {
            // The full comments card provides a retry action.
        }
    }
    val comment by remember(id, position) { derivedStateOf { timeline?.at(position()) } }
    val active = comment ?: return
    Row(Modifier.wrapContentHeight(unbounded = true).padding(horizontal = 16.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Surface(shape = androidx.compose.foundation.shape.CircleShape, color = androidx.compose.ui.graphics.Color.DarkGray) {
            AsyncImage(active.author?.artwork, active.author?.name, Modifier.size(24.dp),
                fallback = androidx.compose.ui.res.painterResource(R.drawable.music_note),
                contentScale = ContentScale.Crop)
        }
        Surface(shape = MaterialTheme.shapes.medium, color = androidx.compose.ui.graphics.Color(0xCC222222)) {
            Text(active.body, Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}
