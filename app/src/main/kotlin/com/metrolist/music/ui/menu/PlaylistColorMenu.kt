package com.metrolist.music.ui.menu

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.metrolist.music.R
import com.metrolist.music.ui.component.DefaultDialog
import com.metrolist.music.ui.component.Material3MenuItemData
import com.metrolist.music.ui.component.SongColorOptions
import com.metrolist.music.ui.theme.LocalSongColor
import com.metrolist.music.utils.PlaylistColorChoice
import com.metrolist.music.utils.rememberPlaylistColor
import com.metrolist.music.utils.setPlaylistColor
import kotlinx.coroutines.launch

@Composable
internal fun playlistColorMenuItem(playlistId: String): Material3MenuItemData {
    val selected = rememberPlaylistColor(playlistId)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var opened by remember(playlistId) { mutableStateOf(false) }
    var draft by remember(playlistId) { mutableStateOf(PlaylistColorChoice()) }
    var failed by remember(playlistId) { mutableStateOf(false) }
    var saving by remember(playlistId) { mutableStateOf(false) }
    if (opened) DefaultDialog(
        onDismiss = { if (!saving) opened = false },
        title = { Text(stringResource(R.string.playlist_main_color)) },
        buttons = {
            TextButton(enabled = !saving, onClick = { opened = false }) { Text(stringResource(android.R.string.cancel)) }
            TextButton(enabled = !saving, onClick = {
                saving = true
                scope.launch {
                    try { if (setPlaylistColor(context, playlistId, draft.custom, draft.fromSong)) opened = false else failed = true }
                    finally { saving = false }
                }
            }) { Text(stringResource(R.string.sourcify_edit_save)) }
        },
    ) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            if (failed) Text(stringResource(R.string.playlist_color_save_failed), color = MaterialTheme.colorScheme.error)
            val seed = LocalSongColor.current.toArgb()
            var manualColor by remember { mutableIntStateOf(draft.custom ?: seed) }
            SongColorOptions(draft.custom, { color ->
                if (color != null) {
                    manualColor = color
                    draft = PlaylistColorChoice(custom = color)
                }
            }, enabled = !saving) {
                Column(Modifier.selectableGroup()) {
                    ColorSource(R.string.s811_color_automatic, draft == PlaylistColorChoice(), !saving) {
                        draft = PlaylistColorChoice()
                    }
                    ColorSource(R.string.playlist_color_song, draft.fromSong, !saving) {
                        draft = PlaylistColorChoice(fromSong = true)
                    }
                    ColorSource(R.string.playlist_color_manual, draft.custom != null, !saving) {
                        draft = PlaylistColorChoice(custom = manualColor)
                    }
                }
            }
        }
    }
    return Material3MenuItemData(
        title = { Text(stringResource(R.string.playlist_main_color)) },
        description = {
            Text(stringResource(when {
                selected.fromSong -> R.string.playlist_color_song
                selected.custom != null -> R.string.playlist_color_manual
                else -> R.string.s811_color_automatic
            }))
        },
        icon = { Icon(painterResource(R.drawable.palette), null) },
        onClick = { draft = selected; failed = false; opened = true },
    )
}

@Composable
private fun ColorSource(label: Int, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, enabled, Role.RadioButton, onClick = onSelect).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected, onClick = null, enabled = enabled)
        Column {
            Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
            if (label == R.string.playlist_color_song) {
                Text(stringResource(R.string.playlist_color_song_description),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
