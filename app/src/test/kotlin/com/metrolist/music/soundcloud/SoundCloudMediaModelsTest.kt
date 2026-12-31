package com.metrolist.music.soundcloud

import com.metrolist.innertube.pages.SearchSummaryPage
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class SoundCloudMediaModelsTest {
    @Test fun listArtUsesBoundedSizesAndRetainsTheOriginalAsLastResort() {
        val url = "https://i1.sndcdn.com/artworks-123-original.jpg?x=1"
        assertEquals(listOf("t500x500", "t200x200", "large", "original").map { url.replace("original", it) },
            artworkCandidates(url, compact = true))
        assertEquals(url, artworkCandidates(url).first())
        assertEquals(4, artworkCandidates(url).distinct().size)
        for (other in listOf("https://example.org/song-large.jpg", "file:///music/art.jpg",
            "https://i1.sndcdn.com/banner.jpg", "https://i1.sndcdn.com.example.org/art-large.jpg")) {
            assertEquals(listOf(other), artworkCandidates(other))
        }
    }

    @Test fun interceptorFallsBackToTheProvidedLargeCoverWhenOtherSizesFail() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val source = "https://i1.sndcdn.com/artworks-123-original.jpg"
        val seen = mutableListOf<String>()
        val chain = object : coil3.intercept.Interceptor.Chain {
            override var request = coil3.request.ImageRequest.Builder(context).data(source).build()
            override val size = coil3.size.Size(144, 144)
            override fun withSize(size: coil3.size.Size) = this
            override fun withRequest(request: coil3.request.ImageRequest): coil3.intercept.Interceptor.Chain {
                this.request = request
                return this
            }
            override suspend fun proceed(): coil3.request.ImageResult {
                seen += request.data.toString()
                return coil3.request.ErrorResult(null, request, java.io.IOException())
            }
        }
        kotlinx.coroutines.runBlocking { SoundCloudArtworkInterceptor().intercept(chain) }
        assertEquals(artworkCandidates(source, compact = true), seen)
    }

    @Test fun artistSharingUsesTheProviderProfileLinkAndRejectsOtherDestinations() {
        fun artist(link: String?) = parseSoundCloudArtist(JSONObject().put("id", 12).put("username", "Artist")
            .put("permalink_url", link))!!
        assertEquals("https://soundcloud.com/artist", artist("https://soundcloud.com/artist").shareUrl)
        assertNull(artist(null).shareUrl)
        listOf("https://evil.test/artist", "http://soundcloud.com/artist", "https://soundcloud.com.evil.test/artist",
            "https://user:password@soundcloud.com/artist", "https://soundcloud.com:8443/artist").forEach {
            assertNull(artist(it).shareUrl)
        }
    }

    @Test fun smallCoversAndAvatarsBecomeOriginalsWithAnAvailableFallback() {
        assertEquals("https://i1.sndcdn.com/artworks-123-original.jpg?x=1", soundCloudArtwork("https://i1.sndcdn.com/artworks-123-large.jpg?x=1"))
        assertEquals("https://i1.sndcdn.com/artworks-123-t500x500.jpg", soundCloudArtwork("https://i1.sndcdn.com/artworks-123-original.jpg", false))
        assertEquals("https://other.example/cover-large.jpg", soundCloudArtwork("https://other.example/cover-large.jpg"))
        assertEquals("file:///local/cover.jpg", soundCloudArtwork("file:///local/cover.jpg"))
    }

    @Test fun trackArtistIdentityAndInfoUseSoundCloudNamespaces() {
        val details = parseSoundCloudDetails(JSONObject("""{"id":42,"title":"Track","duration":180000,"description":"Description","genre":"Rap",
            "playback_count":1234,"likes_count":50,"comment_count":3,"user":{"id":12,"username":"Artist","avatar_url":"https://i1.sndcdn.com/user-large.jpg"}}"""))
        assertEquals("soundcloud:artist:12", details.track.metadata().artists.single().id)
        assertEquals("soundcloud:42", details.track.id)
        assertEquals("Description", details.description)
        assertEquals(1234L, details.plays)
        assertTrue(isSoundCloudArtistId(details.track.artistId))
        assertFalse(isSoundCloudId(details.track.artistId))
        assertFalse(isSoundCloudArtistId("soundcloud:artist:0"))
    }

    @Test fun commentsPreserveZeroTimestampsAndSkipMalformedEntries() {
        val page = parseSoundCloudComments(JSONObject("""{"collection":[
            {"id":1,"body":"First","timestamp":0,"user":{"id":12,"username":"Person"}},
            {"id":2,"body":"Untimed","timestamp":null},
            {"id":3,"body":"Negative","timestamp":-1},
            {"id":4,"body":""},{"body":"No id"}
        ],"next_href":"https://api-v2.soundcloud.com/tracks/42/comments?cursor=next"}"""))
        assertEquals(listOf(1L, 2L, 3L), page.comments.map { it.id })
        assertEquals(0L, page.comments.first().timestampMs)
        assertNull(page.comments[1].timestampMs)
        assertNull(page.comments[2].timestampMs)
        assertEquals("Person", page.comments.first().author?.name)
        assertNotNull(page.next)
        assertThrows(SoundCloudException::class.java) {
            parseSoundCloudComments(JSONObject("""{"collection":[],"next_href":"https://evil.test/"}"""))
        }
    }

    @Test fun artistSearchShowsProfilesWithoutInventingYouTubeRadioEndpoints() {
        val artists = parseSoundCloudArtists(JSONObject("""{"collection":[{"id":12,"username":"Artist","followers_count":40,"track_count":2}]}"""))
        val item = artists.artists.single().toSearchItem()
        assertEquals("soundcloud:artist:12", item.id)
        assertNull(item.radioEndpoint)
        assertNull(item.shuffleEndpoint)
        val result = mergeSoundCloudSummary(SearchSummaryPage(emptyList()), emptyList(), listOf(item))!!
        assertEquals("Artists", result.summaries.single().title)
        assertEquals(item, result.summaries.single().items.single())
    }

    @Test fun timedCommentsFollowPlaybackAndSeekingWithoutRepeatingOldMessages() {
        fun message(id: Long, ms: Long?) = SoundCloudComment(id, "message", null, ms, "")
        val timeline = CommentTimeline(listOf(message(4, 6200), message(1, null), message(2, 0), message(3, 5000)))
        assertNull(timeline.at(-1))
        assertEquals(2L, timeline.at(0)?.id)
        assertNull(timeline.at(3000))
        assertEquals(3L, timeline.at(5000)?.id)
        assertEquals(4L, timeline.at(6200)?.id)
        assertNull(timeline.at(9200))
        assertEquals(3L, timeline.at(6199)?.id)
        assertNull(CommentTimeline(emptyList()).at(0))
    }

    @Test fun longCommentsGetExtraReadingTimeUntilTheNextComment() {
        val long = SoundCloudComment(11, "a".repeat(150), null, 1000, "")
        val next = SoundCloudComment(12, "Hi", null, 5800, "")
        val timeline = CommentTimeline(listOf(long, next))
        assertEquals(long, timeline.at(5799))
        assertEquals(next, timeline.at(5800))
        assertNull(timeline.at(8800))
        assertNull(CommentTimeline(listOf(long)).at(7000))
    }

    @Test fun repostsKeepOriginalArtistAndExcludeUploadsAndPlaylists() {
        val page = parseSoundCloudPage(JSONObject("""{"collection":[
            {"type":"track-repost","track":{"id":7,"title":"Track","user":{"id":12,"username":"Artist","avatar_url":"https://i1.sndcdn.com/avatar-large.jpg"}}},
            {"type":"track-repost","track":{"id":7,"title":"Duplicate"}},
            {"type":"playlist-repost","playlist":{"id":8,"title":"Set"}},
            {"type":"track","track":{"id":9,"title":"Own upload"}},
            {"type":"track-repost","id":10,"title":"Unavailable"}
        ],"next_href":"https://api-v2.soundcloud.com/stream/users/1/reposts?cursor=2"}"""), repostsOnly = true)
        val track = page.tracks.single()
        assertEquals("soundcloud:7", track.id)
        assertEquals("soundcloud:artist:12", track.artistId)
        assertEquals("https://i1.sndcdn.com/avatar-original.jpg", track.artwork)
        assertTrue(page.next!!.endsWith("cursor=2"))
    }
}
