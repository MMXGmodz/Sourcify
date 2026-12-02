package com.metrolist.music.soundcloud

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalNavController
import com.metrolist.music.LocalPlayerAwareWindowInsets
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.db.entities.ArtistEntity
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.playback.queues.ListQueue
import com.metrolist.music.ui.component.LocalMenuState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val SoundCloudOrange = Color(0xFFFF7700)
internal val YouTubeMusicRed = Color(0xFFFF3B30)

@Composable
internal fun SoundCloudArtistMenu(id: String, name: String, artwork: String?, onDismiss: () -> Unit) {
    val database = LocalDatabase.current
    val nav = LocalNavController.current
    val scope = rememberCoroutineScope()
    val saved by database.artist(id).collectAsStateWithLifecycle(initialValue = null)
    Column(Modifier.fillMaxWidth().padding(24.dp)) {
        Text(name, style = MaterialTheme.typography.titleLarge)
        TextButton(onClick = { onDismiss(); nav.navigate("artist/${Uri.encode(id)}") }) {
            Icon(painterResource(R.drawable.account), null); Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.sc_artist_profile))
        }
        TextButton(onClick = { scope.launch {
            withContext(Dispatchers.IO) {
                val artist = saved?.artist ?: ArtistEntity(id, name, artwork)
                database.insert(artist)
                database.update(artist.localToggleLike())
            }
            onDismiss()
        } }) {
            Icon(painterResource(R.drawable.favorite), null); Spacer(Modifier.width(8.dp))
            Text(stringResource(if (saved?.artist?.bookmarkedAt == null) R.string.sc_save_artist else R.string.sc_unsave_artist))
        }
    }
}

@Composable
internal fun SoundCloudArtistSuggestions(artists: List<SoundCloudArtist>, onArtist: (String) -> Unit) {
    if (artists.isEmpty()) return
    Text(stringResource(R.string.sc_discover_artists), style = MaterialTheme.typography.titleLarge)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(artists, key = { it.id }) { artist ->
            Column(Modifier.width(120.dp).clickable { onArtist(artist.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                AsyncImage(artist.artwork, artist.name, Modifier.size(112.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                Text(artist.name, Modifier.padding(top = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun SoundCloudTrackRow(track: SoundCloudTrack, onPlay: () -> Unit) {
    val menu = LocalMenuState.current
    ListItem(headlineContent = { Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { AsyncImage(track.artwork, null, Modifier.size(56.dp), contentScale = ContentScale.Crop) },
        trailingContent = { IconButton(onClick = { menu.show { SoundCloudMenu(track.metadata(), menu::dismiss) } }) {
            Icon(painterResource(R.drawable.more_vert), stringResource(R.string.more_content))
        } }, modifier = Modifier.clickable(onClick = onPlay),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoundCloudArtistScreen(id: String, navController: NavController) {
    val context = LocalContext.current
    val repository = remember { SoundCloudRepository.get(context) }
    val connection = LocalPlayerConnection.current
    val menu = LocalMenuState.current
    val scope = rememberCoroutineScope()
    var artist by remember(id) { mutableStateOf<SoundCloudArtist?>(null) }
    var tracks by remember(id) { mutableStateOf(emptyList<SoundCloudTrack>()) }
    var related by remember(id) { mutableStateOf(emptyList<SoundCloudArtist>()) }
    var next by remember(id) { mutableStateOf<String?>(null) }
    var busy by remember(id) { mutableStateOf(false) }
    var error by remember(id) { mutableStateOf<SoundCloudFailure?>(null) }
    var attempt by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, attempt) {
        busy = true; error = null
        try {
            artist = repository.artist(id)
            val page = repository.artistTracks(id)
            tracks = page.tracks; next = page.next
        } catch (cancel: CancellationException) { throw cancel }
        catch (failure: SoundCloudException) { error = failure.reason }
        finally { busy = false }
    }
    LaunchedEffect(id) {
        try { related = repository.relatedArtists(id).artists }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { }
    }
    Scaffold(modifier = Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current), topBar = {
        TopAppBar(title = { Text(artist?.name ?: stringResource(R.string.sc_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = { navController.navigateUp() }) {
                Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.back))
            } }, actions = { artist?.let { value -> IconButton(onClick = {
                menu.show { SoundCloudArtistMenu(value.id, value.name, value.artwork, menu::dismiss) }
            }) { Icon(painterResource(R.drawable.more_vert), stringResource(R.string.more_content)) } } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            artist?.let { value -> item(key = "artist") {
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(SoundCloudOrange.copy(alpha = .22f), Color.Transparent))).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    AsyncImage(value.banner ?: value.artwork, value.name, Modifier.fillMaxWidth().height(220.dp), contentScale = ContentScale.Crop)
                    Text(value.name, style = MaterialTheme.typography.headlineLarge)
                    Text(stringResource(R.string.sc_followers, java.text.NumberFormat.getIntegerInstance().format(value.followers)), color = SoundCloudOrange)
                    if (value.biography.isNotBlank()) Text(value.biography, style = MaterialTheme.typography.bodyMedium)
                    Button(enabled = tracks.isNotEmpty() && connection != null, onClick = {
                        connection?.playQueue(ListQueue(value.name, tracks.map { it.metadata().toMediaItem() }))
                    }) { Icon(painterResource(R.drawable.play), null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.sc_play_artist)) }
                }
            } }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) }
            error?.let { failure -> item {
                Column(Modifier.padding(16.dp)) {
                    Text(soundCloudError(failure), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.sc_retry)) }
                }
            } }
            items(tracks, key = { it.id }) { track -> SoundCloudTrackRow(track) {
                connection?.playQueue(ListQueue(artist?.name, tracks.map { it.metadata().toMediaItem() }, tracks.indexOf(track)))
            } }
            next?.let { continuation -> item(key = "more") {
                TextButton(enabled = !busy, onClick = { busy = true; scope.launch {
                    try {
                        val page = repository.artistTracks(id, continuation)
                        tracks = (tracks + page.tracks).distinctBy { it.id }; next = page.next?.takeIf { it != continuation }
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (failure: SoundCloudException) { error = failure.reason }
                    finally { busy = false }
                } }) { Text(stringResource(R.string.sc_more)) }
            } }
            if (related.isNotEmpty()) item(key = "related") {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SoundCloudArtistSuggestions(related) { navController.navigate("artist/${Uri.encode(it)}") }
                }
            }
        }
    }
}
