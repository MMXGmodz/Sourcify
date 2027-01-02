package com.metrolist.music.ui.screens.search

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.metrolist.music.R
import com.metrolist.music.constants.SearchSource
import com.metrolist.music.soundcloud.SoundCloudOrange

internal val SearchSource.label get() = when (this) {
    SearchSource.ONLINE -> R.string.playlist_filter_all
    SearchSource.MUSIC -> R.string.sc_youtube_music
    SearchSource.SOUNDCLOUD -> R.string.playlist_filter_sc
    SearchSource.VIDEO -> R.string.playlist_filter_video
    SearchSource.LOCAL -> R.string.filter_library
    SearchSource.FILES -> R.string.playlist_filter_local
}

@Composable
internal fun SearchSourceButton(source: SearchSource, hideVideos: Boolean, onSelect: (SearchSource) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val tint = when (source) {
        SearchSource.SOUNDCLOUD -> SoundCloudOrange
        SearchSource.MUSIC, SearchSource.VIDEO -> Color(0xFFFF5252)
        SearchSource.ONLINE -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }
    Box {
        IconButton(onClick = { open = true }) {
            BadgedBox(badge = { if (source != SearchSource.ONLINE) Badge(containerColor = tint) }) {
                Icon(painterResource(R.drawable.tune),
                    stringResource(R.string.playlist_filter) + ", " + stringResource(source.label), tint = tint)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SearchSource.entries.filter { it.available(hideVideos) == it }.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.label)) },
                    leadingIcon = { RadioButton(selected = option == source, onClick = null) },
                    onClick = {
                        open = false
                        if (source != option) onSelect(option)
                    },
                )
            }
        }
    }
}
