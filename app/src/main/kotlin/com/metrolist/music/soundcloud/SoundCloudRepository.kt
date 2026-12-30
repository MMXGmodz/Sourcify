package com.metrolist.music.soundcloud

import android.content.Context
import com.metrolist.innertube.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

// SoundCloud's website API, as used by Resona (https://github.com/savo-o/resona).
// shortcut: the unofficial web API may change; replace with registered OAuth when available.
internal class SoundCloudRepository private constructor(context: Context) {
    private val detailsCache = android.util.LruCache<String, SoundCloudDetails>(50)
    private val artistCache = android.util.LruCache<String, SoundCloudArtist>(50)
    private val session = SoundCloudSession(context.applicationContext)
    private val prefs = context.getSharedPreferences("soundcloud_public", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private var lastAttempt = 0L
    private val client = OkHttpClient.Builder().proxy(YouTube.proxy).followRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()

    fun accountName(): String? = session.read()?.optString("name")
    fun disconnect() = session.clear()

    suspend fun details(id: String): SoundCloudDetails = withContext(Dispatchers.IO) {
        detailsCache.get(id) ?: parseSoundCloudDetails(api("https://api-v2.soundcloud.com/tracks/${soundCloudTrackId(id)}"))
            .also { detailsCache.put(id, it) }
    }

    suspend fun artist(id: String): SoundCloudArtist = withContext(Dispatchers.IO) {
        artistCache.get(id) ?: (parseSoundCloudArtist(api("https://api-v2.soundcloud.com/users/${soundCloudUserId(id)}", token = null))
            ?: throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)).also { artistCache.put(id, it) }
    }

    suspend fun topTracks(id: String): List<SoundCloudTrack> = withContext(Dispatchers.IO) {
        parseSoundCloudPage(api("https://api-v2.soundcloud.com/users/${soundCloudUserId(id)}/toptracks?limit=5&linked_partitioning=true", token = null)).tracks.take(5)
    }

    suspend fun reposts(id: String, next: String? = null): SoundCloudPage = withContext(Dispatchers.IO) {
        val url = next ?: "https://api-v2.soundcloud.com/stream/users/${soundCloudUserId(id)}/reposts?limit=25&linked_partitioning=true"
        parseSoundCloudPage(api(url, token = null), repostsOnly = true)
    }

    suspend fun artistTracks(id: String, next: String? = null): SoundCloudPage = withContext(Dispatchers.IO) {
        parseSoundCloudPage(api(next ?: "https://api-v2.soundcloud.com/users/${soundCloudUserId(id)}/tracks?limit=25&linked_partitioning=true", token = null))
    }

    suspend fun relatedArtists(id: String): SoundCloudArtistPage = withContext(Dispatchers.IO) {
        parseSoundCloudArtists(api("https://api-v2.soundcloud.com/users/${soundCloudUserId(id)}/relatedartists?limit=12", token = null))
    }

    suspend fun searchArtists(query: String, next: String? = null): SoundCloudArtistPage = withContext(Dispatchers.IO) {
        val url = next ?: "https://api-v2.soundcloud.com/search/users".toHttpUrl().newBuilder()
            .addQueryParameter("q", query.trim().take(200)).addQueryParameter("limit", "20")
            .addQueryParameter("linked_partitioning", "true").build().toString()
        parseSoundCloudArtists(api(url, token = null))
    }

    private val firstComments = android.util.LruCache<String, Pair<Long, SoundCloudComments>>(4)
    private val commentsLock = Mutex()

    suspend fun comments(id: String, next: String? = null): SoundCloudComments = withContext(Dispatchers.IO) {
        if (next != null) return@withContext parseSoundCloudComments(api(next))
        commentsLock.withLock {
            val now = android.os.SystemClock.elapsedRealtime()
            firstComments.get(id)?.takeIf { now - it.first < 60_000 }?.second ?:
                parseSoundCloudComments(api("https://api-v2.soundcloud.com/tracks/${soundCloudTrackId(id)}/comments?threaded=0&filter_replies=0&limit=100&linked_partitioning=true"))
                    .also { firstComments.put(id, now to it) }
        }
    }

    private fun read(url: HttpUrl, token: String? = null, maxBytes: Int = 2 * 1024 * 1024): String {
        val request = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0")
        if (token != null) {
            soundCloudApiUrl(url.toString())
            request.header("Authorization", "OAuth $token")
        }
        try {
            return client.newCall(request.build()).execute().use { response ->
                if (!response.isSuccessful) throw SoundCloudException(when (response.code) {
                    401 -> SoundCloudFailure.AUTH
                    403, 429 -> SoundCloudFailure.VERIFY
                    400, 404 -> SoundCloudFailure.UNAVAILABLE
                    else -> SoundCloudFailure.NETWORK
                })
                val body = response.body ?: throw SoundCloudException(SoundCloudFailure.NETWORK)
                if (body.contentLength() > maxBytes) throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                val input = body.byteStream()
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > maxBytes) throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
                    output.write(buffer, 0, count)
                }
                output.toString("UTF-8")
            }
        } catch (error: SoundCloudException) { throw error }
        catch (_: IOException) { throw SoundCloudException(SoundCloudFailure.NETWORK) }
    }

    private suspend fun clientId(force: Boolean = false): String = mutex.withLock {
        val cached = prefs.getString("client_id", null)
        if (!force && cached != null) return@withLock cached
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastAttempt != 0L && now - lastAttempt < 30000) throw SoundCloudException(SoundCloudFailure.VERIFY)
        lastAttempt = now
        val home = read("https://soundcloud.com/".toHttpUrl())
        var id = soundCloudClientId(home)
        if (id == null) {
            val scripts = Regex("""https://a-v2\.sndcdn\.com/assets/[^"'<>\s]+\.js""").findAll(home)
                .map { it.value }.distinct().toList().takeLast(6).reversed()
            for (script in scripts) {
                currentCoroutineContext().ensureActive()
                id = soundCloudClientId(read(script.toHttpUrl(), maxBytes = 4 * 1024 * 1024))
                if (id != null) break
            }
        }
        val found = id ?: throw SoundCloudException(SoundCloudFailure.VERIFY)
        prefs.edit().putString("client_id", found).apply()
        found
    }

    private suspend fun api(url: String, token: String? = session.read()?.optString("token")): JSONObject {
        val original = soundCloudApiUrl(url)
        suspend fun fetch(id: String): JSONObject {
            currentCoroutineContext().ensureActive()
            return try { JSONObject(read(original.newBuilder().setQueryParameter("client_id", id).build(), token)) }
            catch (error: org.json.JSONException) { throw SoundCloudException(SoundCloudFailure.UNAVAILABLE) }
        }
        return try { fetch(clientId()) } catch (error: SoundCloudException) {
            if (error.reason != SoundCloudFailure.AUTH) throw error
            val refreshed = try { clientId(force = true) } catch (_: SoundCloudException) { throw error }
            fetch(refreshed)
        }
    }

    suspend fun search(query: String, next: String? = null): SoundCloudPage = withContext(Dispatchers.IO) {
        val url = next ?: "https://api-v2.soundcloud.com/search/tracks".toHttpUrl().newBuilder()
            .addQueryParameter("q", query.trim().take(200)).addQueryParameter("limit", "25")
            .addQueryParameter("linked_partitioning", "true").build().toString()
        parseSoundCloudPage(api(url, token = null))
    }

    suspend fun connect(token: String): String = withContext(Dispatchers.IO) {
        require(token.length in 21..4096 && token.none(Char::isWhitespace))
        val user = api("https://api-v2.soundcloud.com/me", token)
        val id = user.optLong("id").takeIf { it > 0 } ?: throw SoundCloudException(SoundCloudFailure.AUTH)
        val name = user.optString("username").takeIf { it.isNotBlank() } ?: throw SoundCloudException(SoundCloudFailure.AUTH)
        session.save(token, name, id)
        name
    }

    suspend fun likes(next: String? = null): SoundCloudPage = withContext(Dispatchers.IO) {
        val account = session.read() ?: throw SoundCloudException(SoundCloudFailure.AUTH)
        val url = next ?: "https://api-v2.soundcloud.com/users/${account.getLong("id")}/likes?limit=25&linked_partitioning=true"
        parseSoundCloudPage(api(url))
    }

    suspend fun permalink(id: String): String = withContext(Dispatchers.IO) {
        val url = api("https://api-v2.soundcloud.com/tracks/${soundCloudTrackId(id)}").optString("permalink_url")
        val parsed = runCatching { url.toHttpUrl() }.getOrNull()
        if (parsed == null || parsed.scheme != "https" || parsed.host != "soundcloud.com" ||
            parsed.port != 443 || parsed.username.isNotEmpty() || parsed.password.isNotEmpty())
            throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
        parsed.toString()
    }

    suspend fun resolve(id: String, lowData: Boolean): String = withContext(Dispatchers.IO) {
        val track = api("https://api-v2.soundcloud.com/tracks/${soundCloudTrackId(id)}")
        detailsCache.put(id, parseSoundCloudDetails(track))
        val candidates = soundCloudHlsCandidates(track, lowData)
        for (candidate in candidates) {
            val url = soundCloudApiUrl(candidate).newBuilder()
            track.optString("track_authorization").takeIf { it.isNotBlank() && it != "null" }
                ?.let { url.addQueryParameter("track_authorization", it) }
            try { return@withContext soundCloudStreamUrl(api(url.build().toString()).optString("url")) }
            catch (error: SoundCloudException) { if (error.reason != SoundCloudFailure.UNAVAILABLE) throw error }
        }
        throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
    }

    companion object {
        @Volatile private var instance: SoundCloudRepository? = null
        fun get(context: Context): SoundCloudRepository = instance ?: synchronized(this) {
            instance ?: SoundCloudRepository(context.applicationContext).also { instance = it }
        }
    }
}
