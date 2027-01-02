package com.metrolist.music.ui.screens.playlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.music.ui.component.ArtworkPage
import com.metrolist.music.ui.theme.LocalPlayingSongColor
import com.metrolist.music.utils.rememberPlaylistColor
import com.metrolist.music.utils.rememberSongEditColor
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun <T> PlaylistArtworkPage(
    playlistId: String,
    songs: StateFlow<List<T>>,
    id: (T) -> String,
    thumbnail: (T) -> String?,
    cover: String? = null,
    content: @Composable () -> Unit,
) {
    val choice = rememberPlaylistColor(playlistId)
    val items = if (choice.fromSong || (choice.custom == null && cover == null)) {
        songs.collectAsStateWithLifecycle().value
    } else emptyList()
    val first = items.firstOrNull()
    val firstCover = first?.let(thumbnail)?.takeIf(String::isNotBlank)
    val url = if (choice.fromSong) firstCover ?: cover else cover ?: firstCover
    val accent = if (choice.fromSong) {
        val playing = LocalPlayingSongColor.current?.value
        remember(items, playing) {
            playing?.takeIf { (songId, _) -> items.any { id(it) == songId } }?.second
        } ?: rememberSongEditColor(first?.let(id))?.let { Color(it) }
    } else choice.custom?.let { Color(it) }

    ArtworkPage(url, colorOverride = accent, animateColors = choice.fromSong, content = content)
}
