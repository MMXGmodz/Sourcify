package com.metrolist.music.playback

import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class DownloadFlowCache(private val downloads: Flow<Map<String, Download>>) {
    private val cache = android.util.LruCache<String, Flow<Download?>>(128)
    @Synchronized fun get(id: String): Flow<Download?> = cache.get(id)
        ?: downloads.map { it[id] }.distinctUntilChanged().also { cache.put(id, it) }
}
