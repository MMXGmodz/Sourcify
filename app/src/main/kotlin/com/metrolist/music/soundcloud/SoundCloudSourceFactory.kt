package com.metrolist.music.soundcloud

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import com.metrolist.music.R
import com.metrolist.music.utils.DataSaverPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.IOException

internal class SoundCloudSourceFactory(
    context: Context,
    private val youtube: MediaSource.Factory,
    private val onResolve: (String) -> Unit,
) : MediaSource.Factory by youtube {
    private val app = context.applicationContext
    // No YouTube cookies or SoundCloud account tokens are sent to audio CDN hosts.
    private val source = ResolvingDataSource.Factory(DefaultHttpDataSource.Factory().setUserAgent("Sourcify")) { spec ->
        if (spec.uri.scheme != "soundcloud") spec else {
            val id = spec.uri.toString()
            onResolve(id)
            try {
                val url = runBlocking(Dispatchers.IO) {
                    SoundCloudRepository.get(app).resolve(id,
                        DataSaverPolicy.get(app).audioQuality.value == com.metrolist.music.constants.AudioQuality.LOW)
                }
                spec.withUri(android.net.Uri.parse(url))
            } catch (error: SoundCloudException) {
                throw IOException(app.getString(when (error.reason) {
                    SoundCloudFailure.AUTH -> R.string.sc_error_auth
                    SoundCloudFailure.VERIFY -> R.string.sc_error_verify
                    SoundCloudFailure.UNAVAILABLE -> R.string.sc_error_unavailable
                    SoundCloudFailure.NETWORK -> R.string.sc_error_network
                }), error)
            }
        }
    }
    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        if (!isSoundCloudId(mediaItem.mediaId)) return youtube.createMediaSource(mediaItem)
        val item = mediaItem.buildUpon().setUri(mediaItem.mediaId).setMimeType(MimeTypes.APPLICATION_M3U8)
            .setCustomCacheKey(null).build()
        return HlsMediaSource.Factory(source).createMediaSource(item)
    }
}
