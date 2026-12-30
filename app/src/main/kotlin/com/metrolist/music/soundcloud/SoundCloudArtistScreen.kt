package com.metrolist.music.soundcloud

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.metrolist.music.playback.queues.MappedListQueue
import com.metrolist.music.ui.component.LocalMenuState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.metrolist.music.LocalArtistNameAliases
import com.metrolist.music.LocalListenTogetherManager
import com.metrolist.music.constants.AppBarHeight
import com.metrolist.music.constants.ShowArtistDescriptionKey
import com.metrolist.music.constants.ShowArtistSubscriberCountKey
import com.metrolist.music.ui.component.ExpandableText
import com.metrolist.music.ui.component.YouTubeListItem
import com.metrolist.music.ui.component.NavigationTitle
import com.metrolist.music.ui.screens.artist.*
import com.metrolist.music.ui.utils.backToMain
import com.metrolist.music.utils.ArtistNameAliases
import com.metrolist.music.utils.artistFavoriteSongs
import com.metrolist.music.utils.rememberPreference
import com.metrolist.music.ui.theme.screenHeaderBrush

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
internal fun SoundCloudTrackRow(
    track: SoundCloudTrack,
    isActive: Boolean,
    isPlaying: Boolean,
    enabled: Boolean,
    onPlay: () -> Unit,
) {
    val menu = LocalMenuState.current
    val metadata = remember(track) { track.metadata() }
    val item = remember(metadata) { metadata.toYTItem() }
    YouTubeListItem(
        item = item,
        fallbackArtwork = track.artistArtwork,
        isSwipeable = enabled,
        isActive = isActive,
        isPlaying = isPlaying,
        modifier = Modifier.clickable(enabled = enabled, onClick = onPlay),
        trailingContent = {
            IconButton(onClick = { menu.show { SoundCloudMenu(metadata, menu::dismiss) } }) {
                Icon(painterResource(R.drawable.more_vert), stringResource(R.string.more_content))
            }
        },
    )
}

private class ArtistFeed(private val fetch: suspend (String?) -> SoundCloudPage) {
    var tracks by mutableStateOf(emptyList<SoundCloudTrack>())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<SoundCloudFailure?>(null)
        private set
    private var next by mutableStateOf<String?>(null)
    private var loaded by mutableStateOf(false)
    val canLoad get() = !loaded || next != null

    suspend fun load() {
        if (busy || !canLoad) return
        busy = true
        error = null
        try {
            val page = fetch(next)
            tracks = (tracks + page.tracks).distinctBy { it.id }
            next = page.next?.takeIf { it != next }
            loaded = true
        } catch (failure: SoundCloudException) {
            error = failure.reason
        } finally {
            busy = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoundCloudArtistScreen(id: String, navController: NavController) {
    val context = LocalContext.current
    val repository = remember(context) { SoundCloudRepository.get(context) }
    val database = LocalDatabase.current
    val connection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val manager = LocalListenTogetherManager.current
    val guest = manager?.isInRoom == true && !manager.isHost
    val saved by remember(id) { database.artist(id) }.collectAsStateWithLifecycle(initialValue = null)
    val liked by remember(id) {
        database.likedSongsByCreateDateAsc().map { artistFavoriteSongs(it, id) }
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val metadata by connection?.mediaMetadata?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val isPlaying by connection?.isEffectivelyPlaying?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) }
    val aliases = LocalArtistNameAliases.current
    val showDescription by rememberPreference(ShowArtistDescriptionKey, true)
    val showFollowers by rememberPreference(ShowArtistSubscriberCountKey, true)
    var artist by remember(id) { mutableStateOf<SoundCloudArtist?>(null) }
    val uploads = remember(id) { ArtistFeed { repository.artistTracks(id, it) } }
    val reposts = remember(id) { ArtistFeed { repository.reposts(id, it) } }
    val tracks = uploads.tracks
    var top by remember(id) { mutableStateOf(emptyList<SoundCloudTrack>()) }
    var showReposts by rememberSaveable(id) { mutableStateOf(false) }
    var related by remember(id) { mutableStateOf(emptyList<SoundCloudArtist>()) }
    var attempt by remember(id) { mutableIntStateOf(0) }
    val feed = if (showReposts) reposts else uploads
    LaunchedEffect(id) { uploads.load() }
    LaunchedEffect(id, showReposts) {
        if (showReposts && reposts.tracks.isEmpty()) reposts.load()
    }
    LaunchedEffect(id, attempt) {
        try { top = repository.topTracks(id) }
        catch (_: SoundCloudException) { }
    }
    var options by rememberSaveable(id) { mutableStateOf(false) }
    var eventsSelected by rememberSaveable(id) { mutableStateOf(false) }
    val originalName = artist?.name ?: saved?.artist?.name ?: tracks.firstOrNull()?.artist.orEmpty()
    val name = ArtistNameAliases.resolve(aliases, id, originalName)
    val followed = saved?.artist?.bookmarkedAt != null
    val list = rememberLazyListState()
    val density = LocalDensity.current
    val topPadding = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
    val headerOffset = with(density) { -(topPadding + AppBarHeight).roundToPx() }
    var headerHeight by remember(id) { mutableIntStateOf(0) }
    val fadeDistance = with(density) { 112.dp.roundToPx() }
    val collapse by remember(list, fadeDistance) {
        derivedStateOf {
            if (list.firstVisibleItemIndex > 0) 1f else
                artistHeaderCollapseProgress(list.firstVisibleItemScrollOffset, headerHeight, fadeDistance)
        }
    }
    val tabsPinned by remember(list) {
        derivedStateOf {
            val tabs = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "artist_content_tabs" }
            tabs?.let { it.offset <= 0 } ?: (list.firstVisibleItemIndex > 1)
        }
    }
    val toggleFollow: () -> Unit = {
        scope.launch {
            withContext(Dispatchers.IO) {
                val value = saved?.artist ?: ArtistEntity(id, originalName, artist?.artwork)
                database.insert(value)
                database.update(value.localToggleLike())
            }
        }
    }
    fun play(index: Int, shuffle: Boolean, queue: List<SoundCloudTrack> = tracks) {
        if (!guest && queue.isNotEmpty()) connection?.playQueue(
            MappedListQueue(name, queue, startIndex = index, shuffle = shuffle) { it.metadata().toMediaItem() }
        )
    }
    val concerts: () -> Unit = {
        if (originalName.isBlank()) eventsSelected = true
        else navController.navigate("concerts?artist=${Uri.encode(originalName)}")
    }
    if (options) ArtistOptions(name, id, followed, toggleFollow, concerts, { options = false }, artist?.shareUrl)

    LaunchedEffect(id, attempt) {
        try { artist = repository.artist(id) }
        catch (_: SoundCloudException) { }
    }
    LaunchedEffect(id) {
        try { related = repository.relatedArtists(id).artists }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { }
    }
    val avatar = artist?.artwork ?: saved?.artist?.thumbnailUrl ?: tracks.firstOrNull()?.artistArtwork
    val banner = artist?.banner ?: avatar
    var bannerFailed by remember(banner) { mutableStateOf(false) }
    val headerUrl = if (bannerFailed) avatar else banner
    // Keep the decoded header alive when LazyColumn disposes its first item.
    val headerPainter = coil3.compose.rememberAsyncImagePainter(
        model = remember(headerUrl) {
            coil3.request.ImageRequest.Builder(context).data(headerUrl).size(1200, 1200).build()
        },
        onError = { if (banner != avatar) bannerFailed = true },
    )
    ArtistBackdrop(
        title = name,
        showTitle = collapse > 0f,
        collapseProgress = collapse,
        onOptions = { options = true },
        onNavigateUp = { navController.navigateUp() },
        onBackToMain = navController::backToMain,
    ) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        ) {
            item(key = "header") {
                ArtistProfileHeader(
                    name = name.ifBlank { stringResource(R.string.sc_title) },
                    thumbnail = headerUrl,
                    painter = headerPainter,
                    collapseProgress = collapse,
                    scrollOffset = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset else 0,
                    headerOffset = headerOffset,
                    modifier = Modifier.onSizeChanged { headerHeight = it.height },
                ) {
                    SoundCloudArtistControls(
                        followed = followed,
                        canFollow = originalName.isNotBlank(),
                        canPlay = tracks.isNotEmpty() && connection != null && !guest,
                        onFollow = toggleFollow,
                        onOptions = { options = true },
                        onPlay = { play(0, false) },
                        onShuffle = { play(0, true) },
                    )
                }
            }
            item(key = "artist_content_tabs") { ArtistContentTabs(eventsSelected, { eventsSelected = it }) }
            if (eventsSelected) {
                item(key = "artist_events") { ArtistEventsSection(originalName, concerts) }
            } else {
                item(key = "artist_highlights") {
                    tracks.firstOrNull()?.let { latest ->
                        ArtistHighlightRows(name, 0, latest.title, latest.artwork, true, !guest && connection != null,
                            onLatest = { play(0, false) }, onLiked = {})
                    }
                    ArtistHighlights(name, liked, null, guest, navController)
                }
                item(key = "about_artist") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.sc_title), color = SoundCloudOrange, style = MaterialTheme.typography.labelMedium)
                        if (showDescription && artist?.biography?.isNotBlank() == true) {
                            Text(stringResource(R.string.about_artist), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        if (showFollowers && artist != null) Text(
                            stringResource(R.string.sc_followers, java.text.NumberFormat.getIntegerInstance().format(artist!!.followers)),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        if (showDescription && artist?.biography?.isNotBlank() == true) {
                            ExpandableText(text = artist!!.biography, collapsedMaxLines = 3)
                        }
                    }
                }
                if (top.isNotEmpty()) {
                    item(key = "top_title") { NavigationTitle(stringResource(R.string.sc_top_songs)) }
                    itemsIndexed(top, key = { _, t -> "top:${t.id}" }) { index, track ->
                        SoundCloudTrackRow(track, metadata?.id == track.id, isPlaying, !guest && connection != null) {
                            play(index, false, top)
                        }
                    }
                }
                item(key = "track_filters") {
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FilterChip(!showReposts, { showReposts = false }, { Text(stringResource(R.string.queue_all_songs)) })
                        FilterChip(showReposts, { showReposts = true }, { Text(stringResource(R.string.sc_reposts)) })
                    }
                }
                val rows = feed.tracks
                itemsIndexed(rows, key = { _, t -> "list:${t.id}" }) { index, track ->
                    SoundCloudTrackRow(track, metadata?.id == track.id, isPlaying, !guest && connection != null) {
                        play(index, false, rows)
                    }
                }
                item(key = "list_state") {
                    val failure = feed.error
                    when {
                        feed.busy -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
                        failure != null -> Column(Modifier.padding(16.dp)) {
                            Text(soundCloudError(failure), color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = {
                                if (artist == null || top.isEmpty()) attempt++
                                scope.launch { feed.load() }
                            }) { Text(stringResource(R.string.sc_retry)) }
                        }
                        feed.canLoad -> TextButton(onClick = { scope.launch { feed.load() } }) {
                            Text(stringResource(R.string.sc_more))
                        }
                        rows.isEmpty() -> Text(stringResource(R.string.no_results_found), Modifier.padding(16.dp))
                    }
                }
                if (related.isNotEmpty()) item(key = "related") {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        SoundCloudArtistSuggestions(related) { navController.navigate("artist/${Uri.encode(it)}") }
                    }
                }
            }
        }
        if (tabsPinned) {
            ArtistContentTabs(eventsSelected, { eventsSelected = it },
                Modifier.padding(top = topPadding + AppBarHeight).background(screenHeaderBrush()))
        }
    }
}

@Composable
internal fun SoundCloudArtistControls(
    followed: Boolean,
    canFollow: Boolean,
    canPlay: Boolean,
    onFollow: () -> Unit,
    onOptions: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
            onClick = onFollow,
            enabled = canFollow,
            colors = ButtonDefaults.outlinedButtonColors(containerColor = if (followed)
                MaterialTheme.colorScheme.surface else Color.Transparent),
            shape = RoundedCornerShape(50),
            modifier = Modifier.height(40.dp).widthIn(max = 140.dp),
        ) {
            Text(stringResource(if (followed) R.string.sc_unsave_artist else R.string.sc_save_artist),
                fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (!followed) MaterialTheme.colorScheme.error else LocalContentColor.current)
        }
        IconButton(onClick = { onOptions() }) {
            Icon(painterResource(R.drawable.more_horiz), stringResource(R.string.s80_artist_options))
        }
        Spacer(Modifier.weight(1f))
        IconButton(enabled = canPlay, onClick = { onPlay() }) {
            Icon(painterResource(R.drawable.play), stringResource(R.string.sc_play_artist))
        }
        IconButton(
            enabled = canPlay,
            onClick = { onShuffle() },
            modifier = Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
        ) {
            Icon(painterResource(R.drawable.shuffle), stringResource(R.string.shuffle),
                tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
        }
    }
}
