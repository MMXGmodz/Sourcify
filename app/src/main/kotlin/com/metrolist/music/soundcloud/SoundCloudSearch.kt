package com.metrolist.music.soundcloud

import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.YTItem
import com.metrolist.innertube.models.WatchEndpoint
import com.metrolist.innertube.pages.SearchSummary
import com.metrolist.innertube.pages.SearchSummaryPage
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.models.toMediaMetadata
import com.metrolist.music.playback.queues.ListQueue
import com.metrolist.music.playback.queues.Queue
import com.metrolist.music.playback.queues.YouTubeQueue

internal fun searchSongQueue(song: SongItem, autoRadio: Boolean): Queue =
    if (autoRadio && !isSoundCloudId(song.id)) YouTubeQueue(WatchEndpoint(videoId = song.id), song.toMediaMetadata())
    else ListQueue(title = song.title, items = listOf(song.toMediaItem()))

internal fun mergeSoundCloudSongs(youtube: List<YTItem>, soundcloud: List<YTItem>): List<YTItem> =
    buildList {
        // Keep each source's relevance order without burying the additional source after a full page.
        repeat(maxOf(youtube.size, soundcloud.size)) { index ->
            youtube.getOrNull(index)?.let(::add)
            soundcloud.getOrNull(index)?.let(::add)
        }
    }.distinctBy { it.id }

internal fun SoundCloudArtist.toSearchItem() = com.metrolist.innertube.models.ArtistItem(
    id = id, title = name, thumbnail = artwork, shuffleEndpoint = null, radioEndpoint = null,
)

internal fun mergeSoundCloudSummary(page: SearchSummaryPage?, songs: List<SongItem>,
    artists: List<com.metrolist.innertube.models.ArtistItem> = emptyList()): SearchSummaryPage? {
    if (songs.isEmpty() && artists.isEmpty()) return page
    val summaries = page?.summaries.orEmpty().toMutableList()
    fun merge(title: String, items: List<YTItem>) {
        if (items.isEmpty()) return
        val index = summaries.indexOfFirst { it.title == title }
        if (index < 0) summaries += SearchSummary(title, items)
        else summaries[index] = summaries[index].copy(items = mergeSoundCloudSongs(summaries[index].items, items))
    }
    merge("Songs", songs)
    merge("Artists", artists.take(5))
    return SearchSummaryPage(summaries)
}
