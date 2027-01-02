package com.metrolist.music.soundcloud

import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.pages.SearchSummary
import com.metrolist.innertube.pages.SearchSummaryPage
import com.metrolist.music.extensions.metadata
import com.metrolist.music.constants.SearchSource
import com.metrolist.music.models.ItemsPage
import com.metrolist.music.utils.SearchRoutes
import com.metrolist.music.viewmodels.sourcePage
import com.metrolist.music.playback.queues.ListQueue
import com.metrolist.music.playback.queues.YouTubeQueue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class SoundCloudSearchTest {
    private fun song(id: String) = SongItem(id, "Same title", emptyList(), duration = 180, thumbnail = "")

    @Test fun sourceFiltersKeepOnlyTheirOwnResultsAndPagination() {
        val audio = song("audio")
        val video = song("video").copy(musicVideoType = "MUSIC_VIDEO_TYPE_OMV")
        val cloud = listOf(song("soundcloud:123"))
        val page = ItemsPage(listOf(audio, video), "next")
        assertEquals(ItemsPage(cloud, null), sourcePage(SearchSource.SOUNDCLOUD, page, cloud))
        assertEquals(ItemsPage(emptyList(), null), sourcePage(SearchSource.SOUNDCLOUD, null, emptyList()))
        assertEquals(ItemsPage(listOf(audio), "next"), sourcePage(SearchSource.MUSIC, page, cloud))
        assertNull(sourcePage(SearchSource.MUSIC, null, cloud))
        assertEquals(listOf(audio, cloud.first(), video), sourcePage(SearchSource.ONLINE, page, cloud)?.items)
        assertFalse(SearchSource.FILES.includesSoundCloud)
        assertFalse(SearchSource.LOCAL.includesYouTube)
        assertEquals(SearchSource.ONLINE, SearchSource.VIDEO.available(hideVideoSongs = true))
    }

    @Test fun routeKeepsSpecialCharactersSeparateFromSource() {
        val query = "Künstler / beats?source=VIDEO & %2F"
        val uri = android.net.Uri.parse(SearchRoutes.resultRoute(query, SearchSource.SOUNDCLOUD))
        assertEquals(query, SearchRoutes.decodeQuery(uri.lastPathSegment!!))
        assertEquals(SearchSource.SOUNDCLOUD, SearchRoutes.source(uri.getQueryParameter("source")))
        assertEquals(SearchSource.ONLINE, SearchRoutes.source(null))
        assertEquals(SearchSource.ONLINE, SearchRoutes.source("obsolete"))
    }

    @Test fun songsFromBothSourcesKeepTheirOrderAndIdentity() {
        val result = mergeSoundCloudSongs(listOf(song("yt1"), song("yt2"), song("yt3")),
            listOf(song("soundcloud:1"), song("soundcloud:2"), song("soundcloud:2")))
        assertEquals(listOf("yt1", "soundcloud:1", "yt2", "soundcloud:2", "yt3"), result.map { it.id })
    }

    @Test fun allResultsReuseTheExistingSongsCategory() {
        val top = SearchSummary("Top result", listOf(song("top")))
        val page = SearchSummaryPage(listOf(top, SearchSummary("Songs", listOf(song("yt1")))))
        val result = mergeSoundCloudSummary(page, listOf(song("soundcloud:1")))!!
        assertEquals(2, result.summaries.size)
        assertEquals(top, result.summaries.first())
        assertEquals(listOf("yt1", "soundcloud:1"), result.summaries.last().items.map { it.id })
    }

    @Test fun soundCloudResultsAreAvailableWithoutWaitingForYouTube() {
        val result = mergeSoundCloudSummary(null, listOf(song("soundcloud:1")))!!
        assertEquals("Songs", result.summaries.single().title)
        assertEquals("soundcloud:1", result.summaries.single().items.single().id)
        val youtubeOnly = SearchSummaryPage(listOf(SearchSummary("Songs", listOf(song("yt1")))))
        assertSame(youtubeOnly, mergeSoundCloudSummary(youtubeOnly, emptyList()))
        assertNull(mergeSoundCloudSummary(null, emptyList()))
    }

    @Test fun pagingUpdatesTheSameSongCategoryInsteadOfDuplicatingSections() {
        val initial = SearchSummaryPage(listOf(SearchSummary("Albums", emptyList())))
        val songs = listOf(song("soundcloud:1"), song("soundcloud:2"))
        val result = mergeSoundCloudSummary(initial, songs)!!
        assertEquals(listOf("Albums", "Songs"), result.summaries.map { it.title })
        assertEquals(songs, result.summaries.last().items)
    }

    @Test fun clickingSoundCloudWithAutomaticRadioEnabledKeepsItsNativePlaybackId() = runBlocking {
        val queue = searchSongQueue(song("soundcloud:42"), autoRadio = true)
        assertTrue(queue is ListQueue)
        val item = queue.getInitialStatus().items.single()
        assertEquals("soundcloud:42", item.mediaId)
        assertEquals("soundcloud:42", item.metadata?.id)
        assertFalse(queue.hasNextPage())
        assertTrue(searchSongQueue(song("abcdefghijk"), autoRadio = true) is YouTubeQueue)
        assertTrue(searchSongQueue(song("abcdefghijk"), autoRadio = false) is ListQueue)
    }
}
