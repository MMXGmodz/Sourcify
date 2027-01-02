package com.metrolist.music.soundcloud

import androidx.core.net.toUri
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.offline.DownloadRequest
import com.metrolist.music.models.MediaMetadata

internal fun songDownloadRequest(song: MediaMetadata): DownloadRequest =
    DownloadRequest.Builder(song.id, song.id.toUri())
        .setMimeType(if (isSoundCloudId(song.id)) MimeTypes.APPLICATION_M3U8 else null)
        .setCustomCacheKey(if (isSoundCloudId(song.id)) null else song.id)
        .setData(song.title.toByteArray())
        .build()

internal fun usesDirectDownloadSource(spec: DataSpec): Boolean {
    val key = spec.key ?: spec.uri.toString()
    return isSoundCloudId(key) || key.startsWith("https://") || key.startsWith("http://")
}

internal fun soundCloudResolvingDataSource(
    upstream: DataSource.Factory,
    resolve: (String) -> String,
): DataSource.Factory = ResolvingDataSource.Factory(upstream) { spec ->
    val id = spec.uri.toString()
    if (isSoundCloudId(id)) spec.withUri(resolve(id).toUri()) else spec
}

internal fun soundCloudPlaybackDataSource(
    cache: Cache?,
    upstream: DataSource.Factory,
    resolve: (String) -> String,
    onResolve: (String) -> Unit = {},
): DataSource.Factory {
    val remote = soundCloudResolvingDataSource(upstream, resolve)
    // Keep the manifest under the stable song ID so offline playback never needs a fresh signed URL.
    val cached = if (cache == null) remote else CacheDataSource.Factory().setCache(cache)
        .setCacheWriteDataSinkFactory(null).setUpstreamDataSourceFactory(remote)
    return ResolvingDataSource.Factory(cached) { spec ->
        if (isSoundCloudId(spec.uri.toString())) onResolve(spec.uri.toString())
        spec
    }
}
