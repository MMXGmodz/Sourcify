package com.metrolist.music.soundcloud

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.IOException

internal fun isSoundCloudId(id: String?): Boolean = id?.matches(Regex("soundcloud:[1-9][0-9]{0,18}")) == true
internal fun soundCloudTrackId(id: String): String {
    require(isSoundCloudId(id))
    return id.substringAfter(':')
}

internal fun soundCloudClientId(page: String): String? =
    Regex("""["']?client_id["']?\s*[=:]\s*["']([a-zA-Z0-9]{32})["']""").find(page)?.groupValues?.get(1)
        ?: Regex(""""hydratable"\s*:\s*"apiClient"\s*,\s*"data"\s*:\s*\{\s*"id"\s*:\s*"([a-zA-Z0-9]{32})"""")
            .find(page)?.groupValues?.get(1)

internal data class SoundCloudTrack(val id: String, val title: String, val artist: String, val duration: Int, val artwork: String?, val explicit: Boolean = false,
    val artistId: String? = null, val artistArtwork: String? = null)
internal data class SoundCloudPage(val tracks: List<SoundCloudTrack>, val next: String?)
internal enum class SoundCloudFailure { NETWORK, AUTH, UNAVAILABLE, VERIFY }
internal class SoundCloudException(val reason: SoundCloudFailure) : IOException("SoundCloud: ${reason.name}")

internal fun soundCloudApiUrl(value: String) = value.toHttpUrlOrNull()?.takeIf {
    it.scheme == "https" && it.host == "api-v2.soundcloud.com" && it.port == 443 && it.username.isEmpty() && it.password.isEmpty()
} ?: throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)

internal fun soundCloudStreamUrl(value: String): String {
    val url = value.toHttpUrlOrNull()?.takeIf {
        it.scheme == "https" && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() &&
            (it.host == "sndcdn.com" || it.host.endsWith(".sndcdn.com") ||
                it.host.endsWith(".media-streaming.soundcloud.cloud"))
    } ?: throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
    return url.toString()
}

internal fun parseSoundCloudPage(json: JSONObject, repostsOnly: Boolean = false): SoundCloudPage {
    val collection = json.optJSONArray("collection") ?: throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
    val tracks = (0 until collection.length()).mapNotNull { index ->
        val item = collection.optJSONObject(index) ?: return@mapNotNull null
        if (repostsOnly && item.optString("type", "track-repost") != "track-repost") return@mapNotNull null
        val track = item.optJSONObject("track") ?: if (repostsOnly) return@mapNotNull null else item
        parseSoundCloudTrack(track)
    }.distinctBy { it.id }
    val next = json.optString("next_href").takeIf { it.isNotBlank() && it != "null" }?.let { soundCloudApiUrl(it).toString() }
    return SoundCloudPage(tracks, next)
}

internal fun parseSoundCloudTrack(track: JSONObject): SoundCloudTrack? {
    val id = track.optLong("id").takeIf { it > 0 } ?: return null
    val title = track.optString("title").takeIf { it.isNotBlank() } ?: return null
    val artist = track.optJSONObject("user")?.let(::parseSoundCloudArtist)
    return SoundCloudTrack("soundcloud:$id", title, artist?.name ?: track.optJSONObject("user")?.optString("username").orEmpty(),
        (track.optLong("duration").coerceAtLeast(0) / 1000).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        soundCloudArtwork(track.optString("artwork_url").takeIf { it.startsWith("https://") }) ?: artist?.artwork,
        track.optBoolean("explicit") || track.optJSONObject("publisher_metadata")?.optBoolean("explicit") == true || track.optString("content_rating") == "explicit",
        artist?.id, artist?.artwork)
}

internal fun soundCloudHlsCandidates(track: JSONObject, lowData: Boolean): List<String> {
    if (!track.optBoolean("streamable") || track.optString("policy") !in listOf("ALLOW", "MONETIZE"))
        throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
    val transcodings = track.optJSONObject("media")?.optJSONArray("transcodings")
        ?: throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
    return (0 until transcodings.length()).mapNotNull { transcodings.optJSONObject(it) }
        .filter { item ->
            val format = item.optJSONObject("format")
            format?.optString("protocol") == "hls" && !item.optBoolean("snipped") &&
                item.optString("quality") != "hq" && !item.optString("preset").contains("encrypted", true) &&
                format.optString("mime_type").substringBefore(';') in listOf("audio/mpeg", "audio/ogg", "audio/mp4", "audio/mpegurl", "application/vnd.apple.mpegurl")
        }
        .sortedBy {
            val mime = it.optJSONObject("format")?.optString("mime_type").orEmpty().substringBefore(';')
            if (lowData) when {
                it.optString("quality") == "lq" -> 0
                mime == "audio/ogg" -> 1
                mime == "audio/mpeg" -> 2
                else -> 3
            } else when {
                it.optString("quality") == "lq" -> 4
                mime == "audio/mp4" -> 0
                mime == "audio/mpeg" -> 1
                else -> 2
            }
        }
        .map { soundCloudApiUrl(it.getString("url")).toString() }
}

internal fun soundCloudAuthHost(host: String?): Boolean = host != null &&
    (host == "soundcloud.com" || host.endsWith(".soundcloud.com") || host == "accounts.google.com" ||
        host == "captcha-delivery.com" || host.endsWith(".captcha-delivery.com"))

internal fun soundCloudOAuthHeader(host: String?, scheme: String?, value: String?): String? =
    value?.takeIf { scheme == "https" && host == "api-v2.soundcloud.com" && it.startsWith("OAuth ") }
        ?.removePrefix("OAuth ")?.takeIf { it.length in 21..4096 && it.none(Char::isWhitespace) }
