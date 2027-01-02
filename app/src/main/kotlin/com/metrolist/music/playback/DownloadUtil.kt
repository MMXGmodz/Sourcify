/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.playback

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.core.content.getSystemService
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadService
import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.music.constants.AudioQuality
import com.metrolist.music.constants.AudioQualityKey
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.db.entities.AlbumEntity
import com.metrolist.music.db.entities.FormatEntity
import com.metrolist.music.db.entities.Song
import com.metrolist.music.db.entities.SongEntity
import com.metrolist.music.di.DownloadCache
import com.metrolist.music.di.PlayerCache
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.soundcloud.isSoundCloudId
import com.metrolist.music.soundcloud.songDownloadRequest
import com.metrolist.music.soundcloud.soundCloudResolvingDataSource
import com.metrolist.music.soundcloud.usesDirectDownloadSource
import com.metrolist.music.soundcloud.SoundCloudRepository
import com.metrolist.music.models.toMediaMetadata
import com.metrolist.music.utils.InnerTubeXPlayer
import com.metrolist.music.utils.DownloadArtworkStore
import com.metrolist.music.utils.DownloadCompanionStore
import com.metrolist.music.utils.DownloadStorage
import com.metrolist.music.utils.enumPreference
import com.metrolist.music.utils.dataStore
import com.metrolist.music.utils.DownloadNetworkPolicy
import com.metrolist.music.utils.downloadNetworkRequirements
import com.metrolist.music.utils.downloadPolicyStopReason
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.exoplayer.scheduler.Requirements
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import timber.log.Timber
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadUtil
@Inject
constructor(
    @ApplicationContext private val context: Context,
    val database: MusicDatabase,
    val databaseProvider: DatabaseProvider,
    @DownloadCache val downloadCache: Cache,
    @PlayerCache val playerCache: Cache,
) {
    private val TAG = "DownloadUtil"
    private val connectivityManager = context.getSystemService<ConnectivityManager>()!!
    private val extraDownloadPolicy = DownloadNetworkPolicy.get(context)
    private val initialDownloadPolicy = extraDownloadPolicy.currentRules()
    @Volatile private var backgroundAllowed = initialDownloadPolicy.second
    @Volatile private var appForeground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    private val audioQuality by enumPreference(context, AudioQualityKey, AudioQuality.AUTO)
    private val songUrlCache = StreamUrlCache()
    private val streamHttpClient =
        OkHttpClient.Builder()
            .proxy(YouTube.proxy)
            .proxyAuthenticator { _, response ->
                YouTube.proxyAuth?.let { auth ->
                    response.request.newBuilder()
                        .header("Proxy-Authorization", auth)
                        .build()
                } ?: response.request
            }
            .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadPreparations = Semaphore(3)
    private val failedSoundCloudRestart = Mutex()
    private val removalTasks = java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val companionStore = DownloadCompanionStore.get(context)
    private val companionMutex = Mutex()
    private val companionPreparer by lazy { DownloadCompanionPreparer(context, database, downloadCache) { downloadManager.downloadIndex.getDownload(it) } }
    @Volatile private var syncingOfflineId: String? = null
    private val audioStorage = DownloadStorage.get(context)
    private val companionSignal = Channel<Unit>(Channel.CONFLATED)
    private val companionQueue = java.util.concurrent.ConcurrentLinkedDeque<String>()
    private val companionPending = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val companionForced = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val deferredCompanions = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val extraChanges = MutableStateFlow(0L)
    private val artworkStore = DownloadArtworkStore.getInstance(context.filesDir)
    private val artworkRequests = Semaphore(2)
    private val artworkRepairs = Channel<Unit>(Channel.CONFLATED)
    private val artworkHttpClient = streamHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    val downloads = MutableStateFlow<Map<String, Download>>(emptyMap())
    private val downloadFlows = DownloadFlowCache(downloads)

    private val dataSourceFactory =
        ResolvingDataSource.Factory(
            CacheDataSource
                .Factory()
                .setCache(playerCache)
                .setCacheWriteDataSinkFactory(null)
                .setUpstreamDataSourceFactory(
                    soundCloudResolvingDataSource(extraDownloadPolicy.guard(OkHttpDataSource.Factory(streamHttpClient))) { id ->
                        if (!extraDownloadPolicy.mayDownload()) throw IOException("Download paused by data/background settings")
                        runBlocking(Dispatchers.IO) { SoundCloudRepository.get(context).resolve(id,
                            com.metrolist.music.utils.DataSaverPolicy.get(context).audioQuality.value == AudioQuality.LOW) }
                    },
                ),
        ) { dataSpec ->
            if (usesDirectDownloadSource(dataSpec)) return@Factory dataSpec
            val mediaId = dataSpec.key ?: error("No media id")
            val length = if (dataSpec.length >= 0) dataSpec.length else 1

            if (playerCache.isCached(mediaId, dataSpec.position, length)) {
                return@Factory dataSpec
            }

            if (!extraDownloadPolicy.mayDownload()) throw java.io.IOException("Download paused by data/background settings")

            songUrlCache[mediaId]?.let { cachedStream ->
                return@Factory dataSpec.withResolvedStream(cachedStream)
            }
            val cacheGeneration = songUrlCache.generation(mediaId)

            val playbackData = runBlocking(Dispatchers.IO) {
                val song = database.songEntity(mediaId)
                InnerTubeXPlayer.playerResponseForPlayback(
                    mediaId,
                    audioQuality = audioQuality,
                    connectivityManager = connectivityManager,
                    contentHints = ContentHints(
                        isExplicit = song?.explicit,
                        isUploaded = song?.isUploaded,
                    ),
                    allowBoundedRange = false,
                )
            }.getOrThrow()
            val format = playbackData.format

            val actualContentLength =
                format.contentLength?.takeIf { it > 0L } ?: run {
                    val request = okhttp3.Request.Builder()
                        .get()
                        .url(playbackData.streamUrl)
                        .apply {
                            playbackData.streamHeaders.forEach { (name, value) ->
                                header(name, value)
                            }
                        }
                        .header("Range", "bytes=0-0")
                        .build()
                    if (!extraDownloadPolicy.mayDownload()) throw IOException("Download paused by data/background settings")
                    try {
                        streamHttpClient.newCall(request).execute().use { response ->
                            downloadContentLength(
                                statusCode = response.code,
                                contentRange = response.header("Content-Range"),
                                contentLength = response.header("Content-Length"),
                            )
                        }
                    } catch (_: IOException) {
                        null
                    }
                }

            database.query {
                if (actualContentLength != null) {
                    upsert(
                        FormatEntity(
                            id = mediaId,
                            itag = format.itag,
                            mimeType = format.mimeType.substringBefore(";"),
                            codecs =
                                format.mimeType
                                    .substringAfter("codecs=", missingDelimiterValue = "")
                                    .substringBefore(";")
                                    .trim()
                                    .removeSurrounding("\""),
                            bitrate = format.bitrate,
                            sampleRate = format.audioSampleRate,
                            contentLength = actualContentLength,
                            loudnessDb = playbackData.audioConfig?.loudnessDb,
                            perceptualLoudnessDb = playbackData.audioConfig?.perceptualLoudnessDb,
                            playbackUrl = playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                        ),
                    )
                } else {
                    deleteFormat(mediaId)
                }

                // Metadata registration only — dateDownload is intentionally NOT set here.
                // It belongs solely to onDownloadChanged()'s STATE_COMPLETED branch below,
                // which only fires once the download has actually finished. Setting it here
                // (at URL-resolve time, i.e. the moment the download merely *starts*) would
                // mark the song as "cached" before a single byte is written.
                val existing = getSongByIdBlocking(mediaId)?.song
                val updatedSong = existing ?: SongEntity(
                    id = mediaId,
                    title = playbackData.videoDetails?.title ?: "Unknown",
                    duration = playbackData.videoDetails?.lengthSeconds?.toIntOrNull() ?: 0,
                    thumbnailUrl = playbackData.videoDetails?.thumbnail?.thumbnails?.lastOrNull()?.url,
                    dateDownload = null,
                    isDownloaded = false
                )

                upsert(updatedSong)
            }

            val streamUrl = playbackData.streamUrl

            songUrlCache.put(
                mediaId = mediaId,
                url = streamUrl,
                requestHeaders = playbackData.streamHeaders,
                clientName = playbackData.streamClient,
                expiresInSeconds = playbackData.streamExpiresInSeconds,
                requireBoundedRange = playbackData.requireBoundedRange,
                rangeChunkSizeBytes = playbackData.rangeChunkSizeBytes,
                useRangeChunks = playbackData.useRangeChunks,
                expectedGeneration = cacheGeneration,
            )
            dataSpec.withResolvedStream(
                CachedStreamUrl(
                    url = streamUrl,
                    requestHeaders = playbackData.streamHeaders,
                    clientName = playbackData.streamClient,
                    requireBoundedRange = playbackData.requireBoundedRange,
                    rangeChunkSizeBytes = playbackData.rangeChunkSizeBytes,
                    useRangeChunks = playbackData.useRangeChunks,
                ),
            )
        }

    val downloadNotificationHelper =
        DownloadNotificationHelper(context, ExoDownloadService.CHANNEL_ID)

    private val downloaderFactory = com.metrolist.music.soundcloud.SoundCloudFileDownloaderFactory(context, databaseProvider, downloadCache, dataSourceFactory)
    fun additionalStoredBytes(): Long = downloaderFactory.storedBytes()

    @OptIn(DelicateCoroutinesApi::class)
    val downloadManager: DownloadManager =
        DownloadManager(
            context,
            DefaultDownloadIndex(databaseProvider),
            downloaderFactory,
        ).apply {
            maxParallelDownloads = 3
            setRequirements(Requirements(downloadNetworkRequirements(initialDownloadPolicy.first)))
            addListener(
                object : DownloadManager.Listener {
                    override fun onInitialized(downloadManager: DownloadManager) { applyBackgroundPolicy(downloadManager) }
                    override fun onDownloadChanged(
                        downloadManager: DownloadManager,
                        download: Download,
                        finalException: Exception?,
                    ) {
                        applyBackgroundPolicy(downloadManager)
                        if (download.state == Download.STATE_FAILED && finalException.isExpiredStreamError()) {
                            songUrlCache.invalidate(download.request.id)
                        }

                        downloads.update { map ->
                            map.toMutableMap().apply {
                                set(download.request.id, download)
                            }
                        }

                        scope.launch {
                            when (download.state) {
                                Download.STATE_COMPLETED -> {
                                    removeFromPlayerCache(download.request.id)
                                    database.updateDownloadedInfo(download.request.id, true, LocalDateTime.now())
                                    artworkRepairs.trySend(Unit)
                                    enqueueCompanions(download.request.id, true)
                                }
                                Download.STATE_FAILED,
                                Download.STATE_STOPPED,
                                Download.STATE_REMOVING -> {
                                    database.updateDownloadedInfo(download.request.id, false, null)
                                }
                                else -> {
                                }
                            }
                        }
                    }

                    override fun onDownloadRemoved(
                        downloadManager: DownloadManager,
                        download: Download,
                    ) {
                        val downloadId = download.request.id
                        songUrlCache.invalidate(downloadId)
                        val removal = CompletableDeferred<Unit>()
                        removalTasks[downloadId] = removal
                        scope.launch {
                            try {
                                runCatching { companionStore.remove(downloadId) }.onFailure { Timber.tag(TAG).w("Could not remove download extras") }
                                runCatching { audioStorage.remove(downloadId) }.onFailure { Timber.tag(TAG).w("Could not remove exported audio") }
                                runCatching { artworkStore.remove(downloadId) }.onFailure { Timber.tag(TAG).w("Could not remove download artwork") }
                                runCatching { database.updateDownloadedInfo(downloadId, false, null) }
                                    .onFailure { Timber.tag(TAG).e(it, "Failed to update database for removed download") }
                            } finally {
                                // Publish removal only after cleanup: a new request must not lose its fresh ownership files.
                                initialIndex.await()
                                downloads.update { map -> map - downloadId }
                                deferredCompanions.remove(downloadId)
                                removalTasks.remove(downloadId, removal)
                                removal.complete(Unit)
                            }
                        }
                    }
                }
            )
        }

    private fun applyBackgroundPolicy(manager: DownloadManager) {
        var resumed = false
        manager.currentDownloads.filter { it.state in listOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_STOPPED) }.forEach {
            val target = downloadPolicyStopReason(it.stopReason, backgroundAllowed, appForeground)
            if (target != it.stopReason) { manager.setStopReason(it.request.id, target); if (target == 0) resumed = true }
        }
        if (resumed && appForeground) runCatching { DownloadService.start(context, ExoDownloadService::class.java) }
    }

    // Media3 can send live updates while the cursor is open. They win over the disk
    // snapshot, and final removals wait for publication so a stale row cannot return.
    private val initialIndex: kotlinx.coroutines.Deferred<Boolean> = scope.async {
        val saved = mutableMapOf<String, Download>()
        try {
            downloadManager.downloadIndex.getDownloads().use { cursor ->
                while (cursor.moveToNext()) {
                    val download = cursor.download
                    saved[download.request.id] = download
                }
            }
        } catch (error: IOException) {
            Timber.tag(TAG).w(error, "Could not read download index")
            return@async false
        }
        downloads.update { live -> mergeInitialDownloads(saved, live) }
        true
    }

    internal suspend fun loadedDownloads(): Map<String, Download> {
        initialIndex.await()
        return downloads.value
    }

    init {
        scope.launch(Dispatchers.Main.immediate) {
            combine(context.dataStore.data, ProcessLifecycleOwner.get().lifecycle.currentStateFlow) { prefs, state ->
                Triple(com.metrolist.music.utils.mobileDownloadsAllowed(prefs), com.metrolist.music.utils.backgroundDownloadsAllowed(prefs), state.isAtLeast(Lifecycle.State.STARTED))
            }.distinctUntilChanged().collect { (mobile, background, foreground) ->
                backgroundAllowed = background; appForeground = foreground
                downloadManager.setRequirements(Requirements(downloadNetworkRequirements(mobile)))
                applyBackgroundPolicy(downloadManager)
            }
        }
        scope.launch {
            val loaded = initialIndex.await()
            val result = downloads.value
            if (loaded) companionStore.retainOnly(result.keys)
            result.keys.forEach(companionStore::retain)
            result.values.filter { it.state == Download.STATE_COMPLETED }.forEach { enqueueCompanions(it.request.id, false) }
            val repairs = DownloadRepairSchedule(SystemClock.elapsedRealtime())
            launch {
                extraDownloadPolicy.allowed.collect { allowed ->
                    if (!allowed) return@collect
                    if (repairs.fullScanDue(SystemClock.elapsedRealtime())) {
                        artworkRepairs.trySend(Unit)
                        downloads.value.values.filter { it.state == Download.STATE_COMPLETED }
                            .forEach { enqueueCompanions(it.request.id, false) }
                    }
                    deferredCompanions.forEach { id ->
                        if (deferredCompanions.remove(id)) enqueueCompanions(id, false)
                    }
                }
            }
            for (ignored in companionSignal) {
                while (true) {
                    val id = companionQueue.pollFirst() ?: break
                    var deferred = false
                    try {
                        deferred = !companionMutex.withLock { companionPreparer.prepare(id, companionForced.remove(id)) }
                    } catch (error: kotlinx.coroutines.CancellationException) { throw error }
                    catch (_: Exception) { Timber.tag(TAG).w("Could not finish optional download files") }
                    finally {
                        companionPending.remove(id)
                        if (companionForced.contains(id)) enqueueCompanions(id, true)
                        else if (deferred) {
                            deferredCompanions.add(id)
                            if (extraDownloadPolicy.allowed.value && deferredCompanions.remove(id)) enqueueCompanions(id, false)
                        }
                        updateExtraDownloads()
                    }
                }
            }
        }
        scope.launch {
            val loaded = initialIndex.await()
            val result = downloads.value
            if (loaded) runCatching { artworkStore.retainOnly(result.keys) }
                .onFailure { Timber.tag(TAG).w("Could not clean download artwork") }
            result.values
                .filter { it.state == Download.STATE_COMPLETED }
                .forEach { removeFromPlayerCache(it.request.id) }
            artworkRepairs.trySend(Unit)
            for (ignored in artworkRepairs) {
                for (download in downloads.value.values.filter { it.state == Download.STATE_COMPLETED }) {
                    currentCoroutineContext().ensureActive()
                    if (!extraDownloadPolicy.allowed.value) extraDownloadPolicy.allowed.first { it }
                    val songId = download.request.id
                    if (downloads.value[songId]?.state != Download.STATE_COMPLETED) continue
                    runCatching {
                        database.getSongByIdBlocking(songId)?.let { song ->
                            storeDownloadArtwork(songId, downloadArtworkUrls(song.thumbnailUrl, song.album?.thumbnailUrl))
                        }
                    }.onFailure { Timber.tag(TAG).w("Could not repair downloaded artwork") }
                }
            }
        }
    }

    fun getDownload(songId: String): Flow<Download?> = downloadFlows.get(songId)

    fun download(song: Song) = download(song.toMediaMetadata())

    fun download(song: SongItem) = download(song.toMediaMetadata())

    fun download(mediaMetadata: MediaMetadata) {
        if (mediaMetadata.id.startsWith("local:")) return
        scope.launch {
            initialIndex.await()
            downloadPreparations.withPermit {
                downloads.first { map -> map[mediaMetadata.id]?.state.let { it != Download.STATE_REMOVING && it != Download.STATE_RESTARTING } }
                removalTasks[mediaMetadata.id]?.await()
                if (isSoundCloudId(mediaMetadata.id)) failedSoundCloudRestart.withLock {
                    if (downloads.value[mediaMetadata.id]?.state == Download.STATE_FAILED) {
                        // Failed HLS manifests can contain expired segment URLs; remove them before resolving again.
                        DownloadService.sendRemoveDownload(context, ExoDownloadService::class.java, mediaMetadata.id, false)
                        downloads.first { mediaMetadata.id !in it }
                    }
                }
                if (!shouldPrepareDownload(downloads.value[mediaMetadata.id]?.state)) {
                    artworkRepairs.trySend(Unit)
                    requestCompanionDownload(mediaMetadata.id)
                    return@withPermit
                }

                mediaMetadata.album?.let { album ->
                    if (database.albumEntity(album.id) == null) {
                        database.insert(
                            AlbumEntity(
                                id = album.id,
                                title = album.title,
                                thumbnailUrl = mediaMetadata.thumbnailUrl,
                                songCount = 0,
                                duration = 0,
                            ),
                        )
                    }
                }

                val existing = database.getSongByIdBlocking(mediaMetadata.id)
                if (existing == null) {
                    database.insert(mediaMetadata)
                } else {
                    database.update(
                        existing,
                        mediaMetadata,
                        overwriteTitle = false,
                        overwriteArtists = false,
                    )
                }

                if (!shouldPrepareDownload(downloadManager.downloadIndex.getDownload(mediaMetadata.id)?.state)) {
                    return@withPermit
                }

                audioStorage.plan(mediaMetadata.id)
                companionStore.retain(mediaMetadata.id)
                val request = songDownloadRequest(mediaMetadata)
                DownloadService.sendAddDownload(
                    context,
                    ExoDownloadService::class.java,
                    request,
                    false,
                )

                val albumArtwork = database.getSongByIdBlocking(mediaMetadata.id)?.album?.thumbnailUrl
                runCatching {
                    storeDownloadArtwork(mediaMetadata.id, downloadArtworkUrls(mediaMetadata.thumbnailUrl, albumArtwork))
                }.onFailure { Timber.tag(TAG).w("Could not save download artwork; will retry when online") }
            }
        }
    }

    fun download(songId: String) {
        if (songId.startsWith("local:")) return
        scope.launch {
            database.getSongByIdBlocking(songId)?.let { song ->
                download(song)
            }
        }
    }

    fun requestCompanionDownload(id: String) {
        if (id.startsWith("local:") || downloads.value[id]?.state != Download.STATE_COMPLETED) return
        companionForced.add(id)
        enqueueCompanions(id, true)
    }

    private fun enqueueCompanions(id: String, urgent: Boolean) {
        if (id.startsWith("local:") || !companionPending.add(id)) return
        if (urgent) companionQueue.addFirst(id) else companionQueue.addLast(id)
        updateExtraDownloads()
        companionSignal.trySend(Unit)
    }

    private fun updateExtraDownloads() {
        extraChanges.update { it + 1 }
    }

    fun extraDownloadPending(id: String): Flow<Boolean> =
        extraChanges.map { id in companionPending || id == syncingOfflineId }.distinctUntilChanged()

    suspend fun syncOfflineDataOnWifi(): Boolean = extraDownloadPolicy.runOfflineSync {
        val saved = loadedDownloads().values.filter { it.state == Download.STATE_COMPLETED }
            .sortedBy { companionStore.lastAttempt(it.request.id, wifiSync = true) }
        for (download in saved) {
            currentCoroutineContext().ensureActive()
            val id = download.request.id
            if (System.currentTimeMillis() - companionStore.lastAttempt(id, wifiSync = true) < 86_400_000) continue
            companionMutex.withLock {
                if (!extraDownloadPolicy.maySyncOfflineData()) return@runOfflineSync false
                if (downloadManager.downloadIndex.getDownload(id)?.state != Download.STATE_COMPLETED) return@withLock
                companionStore.retain(id)
                syncingOfflineId = id
                updateExtraDownloads()
                try {
                    database.getSongByIdBlocking(id)?.let { song ->
                        storeDownloadArtwork(id, downloadArtworkUrls(song.thumbnailUrl, song.album?.thumbnailUrl), wifiSync = true)
                    }
                    if (!companionPreparer.prepare(id, false, wifiSync = true)) return@runOfflineSync false
                } finally {
                    syncingOfflineId = null
                    updateExtraDownloads()
                }
            }
        }
        true
    } ?: false

    fun release() {
        companionSignal.close()
        artworkRepairs.close()
        scope.cancel()
    }

    private fun hasArtworkNetwork(wifiSync: Boolean = false): Boolean =
        if (wifiSync) extraDownloadPolicy.maySyncOfflineData() else extraDownloadPolicy.mayDownload()

    private suspend fun storeDownloadArtwork(songId: String, urls: List<String>, wifiSync: Boolean = false) {
        artworkStore.retain(songId, urls)
        val allowed = if (wifiSync) extraDownloadPolicy.offlineSyncAllowed else extraDownloadPolicy.allowed
        com.metrolist.music.utils.runDownloadWork(allowed) {
        for (url in urls) {
            currentCoroutineContext().ensureActive()
            if (artworkStore.fileFor(url) != null || !hasArtworkNetwork(wifiSync)) continue
            artworkRequests.withPermit {
                if (artworkStore.fileFor(url) != null) return@withPermit
                for (candidate in com.metrolist.music.soundcloud.artworkCandidates(url)) {
                    currentCoroutineContext().ensureActive()
                    if (!hasArtworkNetwork(wifiSync) || artworkStore.fileFor(url) != null) break
                    runCatching {
                        val request = okhttp3.Request.Builder().url(candidate).get().build()
                        val call = artworkHttpClient.newCall(request)
                        kotlinx.coroutines.coroutineScope {
                        val watcher = launch { try { allowed.first { !it } } finally { call.cancel() } }
                        try { call.execute().use { response ->
                            if (response.isSuccessful) {
                                response.body?.let { body ->
                                    val guarded = object : java.io.FilterInputStream(body.byteStream()) {
                                        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                                            if (!hasArtworkNetwork(wifiSync)) throw IOException("Offline data paused by network settings")
                                            return super.read(buffer, offset, length)
                                        }
                                    }
                                    artworkStore.save(url, body.contentType()?.toString(), body.contentLength(), guarded)
                                }
                            }
                        } } finally { watcher.cancel(); call.cancel() }
                        }
                    }.onFailure { Timber.tag(TAG).w("Could not fetch downloaded artwork") }
                }
            }
        }
        }
        if (downloads.value[songId]?.state == Download.STATE_REMOVING ||
            downloadManager.downloadIndex.getDownload(songId) == null
        ) artworkStore.remove(songId)
    }

    private fun removeFromPlayerCache(songId: String) {
        if (audioStorage.hasActiveReads(songId)) return
        runCatching { playerCache.removeResource(songId) }
            .onFailure { Timber.tag(TAG).w(it, "Failed to remove downloaded song $songId from player cache") }
    }

    private fun Throwable?.isExpiredStreamError(): Boolean {
        var current = this
        while (current != null) {
            if (current is HttpDataSource.InvalidResponseCodeException &&
                (current.responseCode == 403 || current.responseCode == 410 || current.responseCode == 416)
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }
}

internal fun mergeInitialDownloads(saved: Map<String, Download>, live: Map<String, Download>): Map<String, Download> =
    if (live.isEmpty()) saved else saved + live

internal class DownloadRepairSchedule(private var lastScanMs: Long) {
    fun fullScanDue(nowMs: Long): Boolean {
        if (nowMs - lastScanMs < 15 * 60_000L) return false
        lastScanMs = nowMs
        return true
    }
}

internal fun shouldPrepareDownload(downloadState: Int?): Boolean = downloadState != Download.STATE_COMPLETED

internal fun downloadArtworkUrls(
    songArtwork: String?,
    albumArtwork: String?,
): List<String> = listOfNotNull(songArtwork, albumArtwork).filter(String::isNotBlank).distinct()

internal fun downloadContentLength(
    statusCode: Int,
    contentRange: String?,
    contentLength: String?,
): Long? {
    val rangePattern =
        when (statusCode) {
            206 -> PARTIAL_CONTENT_RANGE
            416 -> UNSATISFIED_CONTENT_RANGE
            else -> null
        }
    if (rangePattern != null) {
        return contentRange
            ?.trim()
            ?.let(rangePattern::matchEntire)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull()
            ?.takeIf { it > 0L }
    }
    return if (statusCode == 200) contentLength?.toLongOrNull()?.takeIf { it > 0L } else null
}

private val PARTIAL_CONTENT_RANGE = Regex("""bytes\s+0-0/(\d+)""", RegexOption.IGNORE_CASE)
private val UNSATISFIED_CONTENT_RANGE = Regex("""bytes\s+\*/(\d+)""", RegexOption.IGNORE_CASE)
