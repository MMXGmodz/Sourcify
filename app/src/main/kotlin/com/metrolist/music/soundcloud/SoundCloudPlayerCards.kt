package com.metrolist.music.soundcloud

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.metrolist.music.utils.rememberSongEdits
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.metrolist.music.LocalDatabase
import com.metrolist.music.R
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.ui.component.ExpandableBottomSheet
import kotlinx.coroutines.CancellationException

@Composable
private fun rememberSoundCloudDetails(song: MediaMetadata): Pair<SoundCloudDetails?, SoundCloudFailure?> {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val result by produceState<Pair<SoundCloudDetails?, SoundCloudFailure?>>(null to null, song.id) {
        value = try {
            val details = SoundCloudRepository.get(context).details(song.id)
            saveSoundCloudMetadata(database, details.track.metadata(), details.track.artistArtwork)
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
    val source = details?.track?.metadata() ?: song
    val display = rememberSongEdits(source.id, source) { it } ?: source
    ExpandableBottomSheet(onDismissRequest = onDismiss, containerBrush = com.metrolist.music.ui.theme.screenHeaderBrush(),
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.details), style = MaterialTheme.typography.headlineSmall)
            AsyncImage(display.thumbnailUrl, null, Modifier.size(112.dp), contentScale = ContentScale.Crop)
            Text(display.title, style = MaterialTheme.typography.titleLarge)
            Text(display.artists.joinToString { it.name })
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
            SoundCloudArtistCard(
                name = artist?.name ?: details?.track?.artist ?: song.artists.joinToString { it.name },
                avatar = artist?.artwork ?: details?.track?.artistArtwork,
                followers = artist?.followers,
                onClick = { onNavigate("artist/${Uri.encode(id)}") },
            )
        }
        SoundCloudArtistSuggestions(related) { onNavigate("artist/${Uri.encode(it)}") }
        SoundCloudCommentsCard(song, details?.commentCount)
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
internal fun SoundCloudAvatar(url: String?, name: String, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(SoundCloudOrange.copy(alpha = .14f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.trim().take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
        if (!url.isNullOrBlank()) {
            AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
internal fun SoundCloudArtistCard(name: String, avatar: String?, followers: Long?, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.sc_artist_heading), style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SoundCloudAvatar(avatar, name, 80.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                    followers?.let {
                        Text(stringResource(R.string.sc_followers, java.text.NumberFormat.getIntegerInstance().format(it)),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(stringResource(R.string.sc_artist_profile), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                }
                Icon(painterResource(R.drawable.navigate_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
