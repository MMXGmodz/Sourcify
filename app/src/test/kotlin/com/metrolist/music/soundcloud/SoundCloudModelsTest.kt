package com.metrolist.music.soundcloud

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class SoundCloudModelsTest {
    @Test fun clientIdUsesPageHydrationBeforeDownloadingScripts() {
        val id = "a".repeat(32)
        assertEquals(id, soundCloudClientId("""window.__sc_hydration=[{"hydratable":"apiClient","data":{"id":"$id"}}];"""))
        assertEquals(id, soundCloudClientId("""client_id:"$id""""))
        assertNull(soundCloudClientId("client_id:'short'"))
    }
    @Test fun namespacesAndAuthNeverAcceptLookalikeHosts() {
        assertTrue(isSoundCloudId("soundcloud:123"))
        listOf("123", "local:123", "soundcloud:0", "soundcloud:12/x", "soundcloud:-1").forEach { assertFalse(isSoundCloudId(it)) }
        assertTrue(soundCloudAuthHost("secure.soundcloud.com"))
        assertTrue(soundCloudAuthHost("accounts.google.com"))
        assertFalse(soundCloudAuthHost("soundcloud.com.evil.test"))
        assertFalse(soundCloudAuthHost("accounts.google.com.evil.test"))
        val token = "a".repeat(32)
        assertEquals(token, soundCloudOAuthHeader("api-v2.soundcloud.com", "https", "OAuth $token"))
        assertNull(soundCloudOAuthHeader("evil.test", "https", "OAuth $token"))
        assertNull(soundCloudOAuthHeader("api-v2.soundcloud.com", "http", "OAuth $token"))
        assertNull(soundCloudOAuthHeader("api-v2.soundcloud.com", "https", "Bearer $token"))
    }

    @Test fun publicSearchAndAccountLikesKeepTheSameTrackIdentity() {
        val track = """{"id":42,"title":"Track","duration":123456,"user":{"username":"Artist"},"artwork_url":null}"""
        val public = parseSoundCloudPage(JSONObject("""{"collection":[$track,$track,{"id":9}]}"""))
        val likes = parseSoundCloudPage(JSONObject("""{"collection":[{"track":$track}]}"""))
        assertEquals(public.tracks, likes.tracks)
        assertEquals(1, public.tracks.size)
        assertEquals("soundcloud:42", public.tracks.single().id)
        assertEquals(123, public.tracks.single().duration)
        assertNull(public.tracks.single().artwork)
    }

    @Test fun publisherExplicitFlagsReachTheSharedSearchAndPlayerMetadata() {
        val page = parseSoundCloudPage(JSONObject("""{"collection":[{"id":42,"title":"Track","publisher_metadata":{"explicit":true}}]}"""))
        assertTrue(page.tracks.single().metadata().toYTItem().explicit)
    }

    @Test fun paginationAndStreamsRejectCredentialLeaks() {
        listOf("http://api-v2.soundcloud.com/tracks", "https://evil.test/tracks", "https://api-v2.soundcloud.com.evil.test/").forEach { url ->
            assertThrows(SoundCloudException::class.java) { soundCloudApiUrl(url) }
        }
        assertThrows(SoundCloudException::class.java) {
            parseSoundCloudPage(JSONObject("""{"collection":[],"next_href":"https://evil.test/collect"}"""))
        }
        assertThrows(SoundCloudException::class.java) { soundCloudStreamUrl("https://evil.test/audio.mp3") }
        assertEquals("https://cf-hls-media.sndcdn.com/song", soundCloudStreamUrl("https://cf-hls-media.sndcdn.com/song"))
        assertEquals("https://playback.media-streaming.soundcloud.cloud/song", soundCloudStreamUrl("https://playback.media-streaming.soundcloud.cloud/song"))
        assertThrows(SoundCloudException::class.java) { soundCloudStreamUrl("https://playback.media-streaming.soundcloud.cloud.evil.test/song") }
    }

    private fun track(policy: String = "ALLOW", streamable: Boolean = true) = JSONObject("""
        {"policy":"$policy","streamable":$streamable,"media":{"transcodings":[
        {"url":"https://api-v2.soundcloud.com/mp3","quality":"sq","format":{"protocol":"hls","mime_type":"audio/mpeg"}},
        {"url":"https://api-v2.soundcloud.com/opus","quality":"sq","format":{"protocol":"hls","mime_type":"audio/ogg; codecs=opus"}},
        {"url":"https://api-v2.soundcloud.com/preview","snipped":true,"format":{"protocol":"hls","mime_type":"audio/mpeg"}},
        {"url":"https://api-v2.soundcloud.com/drm","preset":"aac_encrypted","format":{"protocol":"hls","mime_type":"audio/mp4"}}
        ]}}
    """.trimIndent())

    @Test fun mobilePrefersSmallAudioAndSkipsPreviewAndEncryptedFormats() {
        val mobile = soundCloudHlsCandidates(track(), true)
        assertEquals(2, mobile.size)
        assertTrue(mobile.first().endsWith("/opus"))
        assertTrue(soundCloudHlsCandidates(track(), false).first().endsWith("/mp3"))
        assertThrows(SoundCloudException::class.java) { soundCloudHlsCandidates(track("SNIP"), true) }
        assertThrows(SoundCloudException::class.java) { soundCloudHlsCandidates(track(streamable = false), true) }
    }

    @Test fun modernAacHlsUsesLowQualityOnMobileAndStandardQualityOnWifi() {
        val track = JSONObject("""{"streamable":true,"policy":"MONETIZE","media":{"transcodings":[
            {"url":"https://api-v2.soundcloud.com/aac-sq","quality":"sq","preset":"aac_160k","format":{"protocol":"hls","mime_type":"audio/mp4; codecs=mp4a.40.2"}},
            {"url":"https://api-v2.soundcloud.com/aac-lq","quality":"lq","preset":"aac_96k","format":{"protocol":"hls","mime_type":"audio/mp4; codecs=mp4a.40.2"}}
        ]}}""")
        assertTrue(soundCloudHlsCandidates(track, true).first().endsWith("/aac-lq"))
        assertTrue(soundCloudHlsCandidates(track, false).first().endsWith("/aac-sq"))
    }
}
