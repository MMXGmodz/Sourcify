package com.metrolist.music.soundcloud

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.ui.component.ExpandableBottomSheet
import com.metrolist.music.utils.makeTimeString
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

internal class CommentFeed(private val fetch: suspend (String?) -> SoundCloudComments) {
    val comments = mutableStateListOf<SoundCloudComment>()
    private val seen = mutableSetOf<Long>()
    private val pages = mutableSetOf<String>()
    var next by mutableStateOf<String?>(null)
        private set
    private var loaded by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<SoundCloudFailure?>(null)
        private set
    val hasMore get() = !loaded || next != null

    suspend fun load() {
        if (busy || !hasMore) return
        busy = true
        error = null
        try {
            val page = fetch(next)
            next?.let(pages::add)
            comments.addAll(page.comments.filter { seen.add(it.id) })
            next = page.next?.takeUnless { it in pages }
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
internal fun SoundCloudCommentsCard(song: MediaMetadata, count: Long?) = key(song.id) {
    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val feed = remember { CommentFeed { SoundCloudRepository.get(context).comments(song.id, it) } }
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    val seek: (Long) -> Unit = { time ->
        if (player?.mediaMetadata?.value?.id == song.id) {
            player.seekTo(if (song.duration > 0) time.coerceAtMost(song.duration * 1000L) else time)
        }
    }
    LaunchedEffect(visible) { if (visible) feed.load() }
    Surface(
        modifier = Modifier.onGloballyPositioned { if (!visible && !it.boundsInWindow().isEmpty) visible = true },
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
            CommentHeading(count)
            feed.comments.take(3).forEach { SoundCloudCommentRow(it, seek, preview = true) }
            val failure = feed.error
            when {
                feed.comments.isNotEmpty() || (visible && !feed.busy && feed.error == null && feed.hasMore) ->
                    TextButton(onClick = { all = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.sc_all_comments))
                        Icon(painterResource(R.drawable.navigate_next), null)
                    }
                feed.busy -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 16.dp))
                failure != null -> CommentRetry(failure) { scope.launch { feed.load() } }
                visible -> Text(stringResource(R.string.sc_no_comments), Modifier.padding(top = 12.dp))
            }
        }
    }
    if (all) {
        val colors = MaterialTheme.colorScheme
        ExpandableBottomSheet(
            onDismissRequest = { all = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
            containerBrush = Brush.verticalGradient(listOf(colors.surfaceContainerHigh, colors.surfaceContainerLow)),
            contentColor = colors.onSurface,
        ) {
            SoundCloudCommentsList(feed, count, seek) { all = false }
        }
    }
}

@Composable
private fun CommentHeading(count: Long?, onClose: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (onClose != null) Text(stringResource(R.string.sc_title), color = commentAccent(),
                style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.sc_comments), style = MaterialTheme.typography.titleLarge)
        }
        if (count != null && count > 0) {
            Text(java.text.NumberFormat.getIntegerInstance().format(count),
                Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 5.dp), style = MaterialTheme.typography.labelLarge)
        }
        if (onClose != null) IconButton(onClick = onClose) {
            Icon(painterResource(R.drawable.close), stringResource(R.string.close))
        }
    }
}

@Composable
internal fun SoundCloudCommentsList(feed: CommentFeed, count: Long?, seek: (Long) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(start = 20.dp, end = 8.dp, bottom = 12.dp)) { CommentHeading(count, onClose) }
        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f))
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 28.dp),
        ) {
            items(feed.comments, key = { it.id }) { SoundCloudCommentRow(it, seek) }
            if (feed.hasMore) item(key = "more") {
                val failure = feed.error
                if (failure != null) {
                    CommentRetry(failure) { scope.launch { feed.load() } }
                } else {
                    LaunchedEffect(feed.next) { feed.load() }
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }
            } else if (feed.comments.isEmpty()) item {
                Text(stringResource(R.string.sc_no_comments), Modifier.padding(top = 16.dp))
            }
        }
    }
}

@Composable
private fun CommentRetry(failure: SoundCloudFailure, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(soundCloudError(failure), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = retry) { Text(stringResource(R.string.sc_retry)) }
    }
}

@Composable
private fun commentAccent() = if (MaterialTheme.colorScheme.surface.luminance() < .5f) Color(0xFFFFAB79) else Color(0xFFA53E00)

@Composable
private fun SoundCloudCommentRow(comment: SoundCloudComment, seek: (Long) -> Unit, preview: Boolean = false) {
    val author = comment.author?.name ?: stringResource(R.string.sc_title)
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SoundCloudAvatar(comment.author?.artwork, author, 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(author, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    if (comment.created.isNotBlank()) {
                        val date = remember(comment.created) {
                            val raw = comment.created.take(10)
                            runCatching { LocalDate.parse(raw).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }.getOrDefault(raw)
                        }
                        Text(date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                comment.timestampMs?.let { time ->
                    val accent = commentAccent()
                    Surface(onClick = { seek(time) }, shape = CircleShape, color = accent.copy(alpha = .12f), contentColor = accent) {
                        Text(makeTimeString(time), Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Text(comment.body, style = MaterialTheme.typography.bodyLarge,
                maxLines = if (preview) 3 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
        }
    }
}
