package com.metrolist.music.soundcloud

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class SoundCloudSourceFactoryTest {
    @Test fun soundCloudQueueIdentitySurvivesHlsWithoutUsingYouTubeResolver() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val delegate = DefaultMediaSourceFactory(context)
        var youtubeCalls = 0
        val youtube = object : MediaSource.Factory by delegate {
            override fun createMediaSource(mediaItem: MediaItem): MediaSource {
                youtubeCalls++
                return delegate.createMediaSource(mediaItem)
            }
        }
        val factory = SoundCloudSourceFactory(context, youtube) { }
        val tag = Any()
        val item = MediaItem.Builder().setMediaId("soundcloud:42").setUri("soundcloud:42")
            .setCustomCacheKey("soundcloud:42").setTag(tag).build()
        val source = factory.createMediaSource(item)
        assertEquals(0, youtubeCalls)
        assertEquals(item.mediaId, source.mediaItem.mediaId)
        assertSame(tag, source.mediaItem.localConfiguration?.tag)
        assertNull(source.mediaItem.localConfiguration?.customCacheKey)
        assertEquals(MimeTypes.APPLICATION_M3U8, source.mediaItem.localConfiguration?.mimeType)
        factory.createMediaSource(MediaItem.fromUri("https://example.com/audio.mp3"))
        assertEquals(1, youtubeCalls)
    }
}
