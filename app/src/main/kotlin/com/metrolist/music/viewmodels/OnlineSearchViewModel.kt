/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.YTItem
import com.metrolist.innertube.models.filterExplicit
import com.metrolist.innertube.models.filterVideoSongs
import com.metrolist.innertube.models.filterYoutubeShorts
import com.metrolist.innertube.pages.SearchSummaryPage
import com.metrolist.music.constants.HideExplicitKey
import com.metrolist.music.constants.HideVideoSongsKey
import com.metrolist.music.constants.HideYoutubeShortsKey
import com.metrolist.music.constants.PauseSearchHistoryKey
import com.metrolist.music.models.ItemsPage
import com.metrolist.music.utils.SearchRoutes
import com.metrolist.music.constants.SearchSource
import com.metrolist.music.utils.dataStore
import com.metrolist.music.utils.get
import com.metrolist.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.metrolist.music.soundcloud.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnlineSearchViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val query = SearchRoutes.decodeQuery(savedStateHandle.get<String>("query").orEmpty())
    val source = SearchRoutes.source(savedStateHandle.get<String>("source"))
    val filter = MutableStateFlow(when (source) {
        SearchSource.VIDEO -> YouTube.SearchFilter.FILTER_VIDEO
        SearchSource.MUSIC, SearchSource.SOUNDCLOUD -> YouTube.SearchFilter.FILTER_SONG
        else -> null
    })
    private var youtubeSummaryPage by mutableStateOf<SearchSummaryPage?>(null)
    val viewStateMap = mutableStateMapOf<String, ItemsPage?>()

    private var soundCloudTracks by mutableStateOf<List<SongItem>>(emptyList())
    private var soundCloudNext by mutableStateOf<String?>(null)
    private val soundCloudSeenPages = mutableSetOf<String>()
    private var soundCloudTracksLoading by mutableStateOf(false)
    private var soundCloudTracksError by mutableStateOf<SoundCloudFailure?>(null)
    val failedYouTubeFilters = mutableStateMapOf<String, Boolean>()
    private val loadingYouTubePages = mutableSetOf<String>()
    private var hideExplicitSoundCloud by mutableStateOf(true)
    private val visibleSoundCloudTracks get() = soundCloudTracks.filterExplicit(hideExplicitSoundCloud).filterIsInstance<SongItem>()
    val summaryPage get() = mergeSoundCloudSummary(youtubeSummaryPage, visibleSoundCloudTracks, soundCloudArtists)
    private var soundCloudArtists by mutableStateOf<List<com.metrolist.innertube.models.ArtistItem>>(emptyList())
    private var soundCloudArtistNext by mutableStateOf<String?>(null)
    private var soundCloudArtistsLoading by mutableStateOf(false)
    private var soundCloudArtistsError by mutableStateOf<SoundCloudFailure?>(null)
    private val artistPages = mutableSetOf<String>()
    val soundCloudLoading get() = when (filter.value) {
        YouTube.SearchFilter.FILTER_ARTIST -> soundCloudArtistsLoading
        null -> soundCloudTracksLoading || soundCloudArtistsLoading
        else -> soundCloudTracksLoading
    }
    internal val soundCloudError get() = when (filter.value) {
        YouTube.SearchFilter.FILTER_ARTIST -> soundCloudArtistsError
        null -> soundCloudTracksError ?: soundCloudArtistsError
        else -> soundCloudTracksError
    }
    val hasMoreSoundCloud get() = if (filter.value == YouTube.SearchFilter.FILTER_ARTIST) soundCloudArtistNext != null else soundCloudNext != null

    private fun searchSoundCloudArtists(more: Boolean = false) {
        if (soundCloudArtistsLoading || query.isBlank()) return
        val cursor = if (more) soundCloudArtistNext ?: return else null
        soundCloudArtistsLoading = true; soundCloudArtistsError = null
        viewModelScope.launch {
            try {
                val page = SoundCloudRepository.get(context).searchArtists(query, cursor)
                soundCloudArtists = (if (more) soundCloudArtists + page.artists.map { it.toSearchItem() } else page.artists.map { it.toSearchItem() }).distinctBy { it.id }
                cursor?.let(artistPages::add)
                soundCloudArtistNext = page.next?.takeUnless { it in artistPages }
            } catch (cancel: CancellationException) { throw cancel }
            catch (failure: SoundCloudException) { soundCloudArtistsError = failure.reason }
            catch (_: Exception) { soundCloudArtistsError = SoundCloudFailure.NETWORK }
            finally { soundCloudArtistsLoading = false }
        }
    }

    fun filteredItemsPage(currentFilter: YouTube.SearchFilter?): ItemsPage? {
        val page = currentFilter?.value?.let { viewStateMap[it] }
        if (currentFilter != YouTube.SearchFilter.FILTER_SONG && currentFilter != YouTube.SearchFilter.FILTER_ARTIST) return page
        val songs = if (currentFilter == YouTube.SearchFilter.FILTER_ARTIST) soundCloudArtists else visibleSoundCloudTracks
        return sourcePage(source, page, songs)
    }

    fun searchSoundCloud(more: Boolean = false) {
        if (filter.value == YouTube.SearchFilter.FILTER_ARTIST ||
            !more && filter.value == null && soundCloudTracksError == null && soundCloudArtistsError != null) {
            searchSoundCloudArtists(more); return
        }
        if (soundCloudTracksLoading || query.isBlank()) return
        val next = if (more) soundCloudNext ?: return else null
        soundCloudTracksLoading = true
        soundCloudTracksError = null
        viewModelScope.launch {
            try {
                val result = SoundCloudRepository.get(context).search(query, next)
                hideExplicitSoundCloud = context.dataStore.get(HideExplicitKey, false)
                val songs = result.tracks.map { it.metadata().toYTItem() }
                soundCloudTracks = (if (more) soundCloudTracks + songs else songs).distinctBy { it.id }
                next?.let { soundCloudSeenPages += it }
                soundCloudNext = result.next?.takeUnless { it in soundCloudSeenPages }
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: SoundCloudException) { soundCloudTracksError = error.reason }
            catch (_: Exception) { soundCloudTracksError = SoundCloudFailure.NETWORK }
            finally { soundCloudTracksLoading = false }
        }
    }

    private suspend fun resolveSearchMetadata(items: List<YTItem>): List<YTItem> =
        coroutineScope {
            val knownDurations =
                items
                    .filterIsInstance<SongItem>()
                    .mapNotNull { song -> song.duration?.let { song.id to it } }
                    .toMap()
            val missingDurationIds =
                items
                    .filterIsInstance<SongItem>()
                    .filter { it.duration == null && it.id !in knownDurations }
                    .map { it.id }
                    .distinct()
            val resolvedArtists = async { YouTube.resolveArtistIds(items) }
            val fetchedDurations =
                async {
                    if (missingDurationIds.isEmpty()) {
                        emptyMap()
                    } else {
                        YouTube
                            .queue(videoIds = missingDurationIds)
                            .getOrDefault(emptyList())
                            .mapNotNull { song -> song.duration?.let { song.id to it } }
                            .toMap()
                    }
                }
            val durations = knownDurations + fetchedDurations.await()

            resolvedArtists.await().map { item ->
                if (item is SongItem && item.duration == null) {
                    item.copy(duration = durations[item.id])
                } else {
                    item
                }
            }
        }

    private suspend fun loadSummaryPage() {
        if (youtubeSummaryPage == null) {
            YouTube
                .searchSummary(query, recordSearchHistory = !context.dataStore.get(PauseSearchHistoryKey, false))
                .onSuccess { page ->
                    failedYouTubeFilters[""] = false
                    val resolvedItems = resolveSearchMetadata(page.summaries.flatMap { it.items })
                    var offset = 0
                    val resolvedSummaries =
                        page.summaries.map { summary ->
                            val nextOffset = offset + summary.items.size
                            val resolvedSummary = summary.copy(items = resolvedItems.subList(offset, nextOffset))
                            offset = nextOffset
                            resolvedSummary
                        }
                    val resolvedPage = page.copy(summaries = resolvedSummaries)
                    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                    val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
                    youtubeSummaryPage =
                        resolvedPage
                            .filterExplicit(hideExplicit)
                            .filterVideoSongs(hideVideoSongs)
                            .filterYoutubeShorts(hideYoutubeShorts)
                }.onFailure {
                    failedYouTubeFilters[""] = true
                    reportException(it)
                }
        }
    }

    init {
        if (source.includesSoundCloud) {
            searchSoundCloud()
            searchSoundCloudArtists()
        }
        if (source.includesYouTube) viewModelScope.launch {
            filter.collect { filter ->
                if (filter == null) {
                    loadSummaryPage()
                } else if (filter == YouTube.SearchFilter.FILTER_EPISODE) {
                    // The FILTER_EPISODE API returns episodes in a format that differs from the
                    // summary search: playlistItemData is absent and the subtitle structure is
                    // different, making reliable isEpisode detection fail for many items.
                    // Reuse the "Episodes" section from the summary page instead — it is already
                    // parsed correctly by fromMusicResponsiveListItemRenderer and guaranteed to
                    // show the same results as the episodes section in the "All" filter.
                    if (viewStateMap[filter.value] == null) {
                        loadSummaryPage()
                        youtubeSummaryPage?.let { page ->
                            val episodes = page.summaries
                                .firstOrNull { it.title == "Episodes" }
                                ?.items
                                .orEmpty()
                            viewStateMap[filter.value] = ItemsPage(episodes, null)
                        }
                        if (youtubeSummaryPage == null && failedYouTubeFilters[""] == true) failedYouTubeFilters[filter.value] = true
                    }
                } else {
                    if (viewStateMap[filter.value] == null) {
                        YouTube
                            .search(query, filter, recordSearchHistory = !context.dataStore.get(PauseSearchHistoryKey, false))
                            .onSuccess { result ->
                                failedYouTubeFilters[filter.value] = false
                                val resolvedItems = resolveSearchMetadata(result.items)
                                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
                                viewStateMap[filter.value] =
                                    ItemsPage(
                                        resolvedItems
                                            .distinctBy { it.id }
                                            .filterExplicit(hideExplicit)
                                            .filterVideoSongs(hideVideoSongs)
                                            .filterYoutubeShorts(hideYoutubeShorts),
                                        result.continuation,
                                    )
                            }.onFailure {
                                failedYouTubeFilters[filter.value] = true
                                reportException(it)
                            }
                    }
                }
            }
        }
    }

    fun loadMore() {
        if (!source.includesYouTube) return
        val currentFilter = filter.value
        val filterValue = currentFilter?.value ?: return
        if (!loadingYouTubePages.add(filterValue)) return
        viewModelScope.launch {
            try {
                val viewState = viewStateMap[filterValue] ?: return@launch
                val continuation = viewState.continuation ?: return@launch
                val searchResult =
                    YouTube.searchContinuation(
                        continuation,
                        recordSearchHistory = !context.dataStore.get(PauseSearchHistoryKey, false),
                    ).getOrNull() ?: return@launch
                val resolvedItems = resolveSearchMetadata(searchResult.items)
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
                val newItems = resolvedItems
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .filterYoutubeShorts(hideYoutubeShorts)
                viewStateMap[filterValue] = ItemsPage(
                    (viewState.items + newItems).distinctBy { it.id },
                    searchResult.continuation
                )
            } finally { loadingYouTubePages.remove(filterValue) }
        }
    }
}


internal fun sourcePage(source: SearchSource, youtube: ItemsPage?, soundCloud: List<YTItem>): ItemsPage? =
    when (source) {
        SearchSource.SOUNDCLOUD -> ItemsPage(soundCloud, null)
        SearchSource.MUSIC -> youtube?.copy(items = youtube.items.filterNot { it is SongItem && it.isVideoSong })
        SearchSource.ONLINE -> if (youtube == null && soundCloud.isEmpty()) null else
            ItemsPage(mergeSoundCloudSongs(youtube?.items.orEmpty(), soundCloud), youtube?.continuation)
        SearchSource.VIDEO -> youtube
        SearchSource.LOCAL, SearchSource.FILES -> null
    }
