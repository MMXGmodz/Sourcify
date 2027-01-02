package com.metrolist.music.utils

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.datastore.preferences.core.stringPreferencesKey

internal fun playlistColorKey(playlistId: String) = stringPreferencesKey("playlist_main_color_" + when (playlistId) {
    "LP_LIKED" -> "auto:liked"
    "LP_DOWNLOADED" -> "auto:downloaded"
    "LP_TOP" -> "auto:top"
    "LP_CACHED" -> "auto:cache"
    "LP_UPLOADED" -> "auto:uploaded"
    else -> playlistId.removePrefix("VL")
})
private const val FROM_SONG = "song"

internal data class PlaylistColorChoice(val custom: Int? = null, val fromSong: Boolean = false)

internal fun readPlaylistColor(value: String?): Int? = value?.toIntOrNull()?.or(0xFF000000.toInt())

@Composable
internal fun rememberPlaylistColor(playlistId: String): PlaylistColorChoice = key(playlistId) {
    val value = rememberPreference(playlistColorKey(playlistId), "").value
    PlaylistColorChoice(readPlaylistColor(value), value == FROM_SONG)
}

internal suspend fun setPlaylistColor(context: Context, playlistId: String, color: Int?, fromSong: Boolean = false): Boolean =
    context.safeDataStoreEdit { prefs ->
        val key = playlistColorKey(playlistId)
        when {
            fromSong -> prefs[key] = FROM_SONG
            color != null -> prefs[key] = (color or 0xFF000000.toInt()).toString()
            else -> prefs.remove(key)
        }
    }
