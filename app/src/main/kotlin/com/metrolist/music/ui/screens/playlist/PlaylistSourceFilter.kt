package com.metrolist.music.ui.screens.playlist

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.metrolist.music.R
import com.metrolist.music.db.entities.SongEntity

internal enum class PlaylistSource(val label: Int) {
    ALL(R.string.playlist_filter_all),
    MUSIC(R.string.sc_youtube_music),
    SOUNDCLOUD(R.string.playlist_filter_sc),
    VIDEO(R.string.playlist_filter_video),
    LOCAL(R.string.playlist_filter_local);

    fun matches(song: SongEntity) = matches(song.id, song.isVideo, song.isLocal)

    fun matches(id: String, video: Boolean, local: Boolean = false): Boolean {
        if (this == ALL) return true
        return this == when {
            local || id.startsWith("local:") -> LOCAL
            id.startsWith("soundcloud:") -> SOUNDCLOUD
            video -> VIDEO
            else -> MUSIC
        }
    }
}

@Composable
internal fun PlaylistSourceFilter(
    source: PlaylistSource,
    onChange: (PlaylistSource) -> Unit,
    youtubeOnly: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(end = 8.dp)) {
        FilterChip(
            selected = source != PlaylistSource.ALL,
            onClick = { open = true },
            leadingIcon = { Icon(painterResource(R.drawable.tune), null, Modifier.size(18.dp)) },
            label = { Text(stringResource(if (source == PlaylistSource.ALL) R.string.playlist_filter else source.label), maxLines = 1) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            PlaylistSource.entries.forEach { option ->
                if (youtubeOnly && (option == PlaylistSource.LOCAL || option == PlaylistSource.SOUNDCLOUD)) return@forEach
                DropdownMenuItem(
                    text = { Text(stringResource(option.label)) },
                    leadingIcon = { RadioButton(selected = source == option, onClick = null) },
                    onClick = { open = false; onChange(option) },
                )
            }
        }
    }
}

@Composable
internal fun EmptyPlaylistFilter() {
    Text(stringResource(R.string.playlist_filter_empty), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}
