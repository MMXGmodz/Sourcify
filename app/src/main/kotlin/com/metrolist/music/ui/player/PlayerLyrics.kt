package com.metrolist.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.db.entities.LyricsEntity
import com.metrolist.music.lyrics.LyricsEntry
import com.metrolist.music.lyrics.LyricsUtils
import com.metrolist.music.lyrics.lyricsTextLooksSynced
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The parser returns sorted lines. Equal timestamps select the last line, also after a backward seek.
internal fun activeLyricsLine(times: List<Long>, position: Long): Int {
    var start = 0
    var end = times.size
    while (start < end) {
        val middle = (start + end) ushr 1
        if (times[middle] <= position) start = middle + 1 else end = middle
    }
    return start - 1
}

internal class PlayerLyrics(raw: String?) {
    val synced = lyricsTextLooksSynced(raw)
    private val lines = when {
        raw.isNullOrBlank() || raw == LyricsEntity.LYRICS_NOT_FOUND -> emptyList()
        synced -> LyricsUtils.parseLyrics(raw)
        else -> raw.lineSequence().filter(String::isNotBlank).map { LyricsEntry(0, it) }.toList()
    }
    private val times = lines.map { it.time }
    val entries = lines.filter { it.text.isNotBlank() }
    private val visibleTimes = if (entries.size == lines.size) times else entries.map { it.time }

    fun cover(position: Long): String? = if (!synced) null else
        lines.getOrNull(activeLyricsLine(times, position))?.text?.takeIf(String::isNotBlank)

    fun active(position: Long): Int = if (synced) activeLyricsLine(visibleTimes, position) else -1

    fun preview(active: Int): LyricsPreviewWindow {
        val start = (active - 1).coerceAtLeast(0)
        val text = entries.subList(start, minOf(start + 5, entries.size)).map { it.text }
        return LyricsPreviewWindow(text, if (active < 0) -1 else active - start, start)
    }

    companion object {
        val Empty = PlayerLyrics(null)
    }
}

@Composable
internal fun rememberPlayerLyrics(id: String?): PlayerLyrics {
    if (id == null || !rememberSongLyricsVisible(id)) return PlayerLyrics.Empty
    val connection = LocalPlayerConnection.current ?: return PlayerLyrics.Empty
    val lyrics by connection.currentLyrics.collectAsStateWithLifecycle()
    val raw = lyrics?.takeIf { it.id == id }?.lyrics ?: return PlayerLyrics.Empty
    return key(id, raw) {
        produceState(PlayerLyrics.Empty) {
            value = withContext(Dispatchers.Default) { PlayerLyrics(raw) }
        }.value
    }
}
