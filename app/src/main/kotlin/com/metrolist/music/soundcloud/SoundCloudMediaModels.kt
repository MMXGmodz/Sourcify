package com.metrolist.music.soundcloud

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

internal fun isSoundCloudArtistId(id: String?): Boolean = id?.matches(Regex("soundcloud:artist:[1-9][0-9]{0,18}")) == true
internal fun soundCloudUserId(id: String): String {
    require(isSoundCloudArtistId(id))
    return id.substringAfterLast(':')
}

private val artworkSuffix = Regex("-(?:large|small|badge|tiny|t[0-9]+x[0-9]+|crop|original)(?=\\.[A-Za-z0-9]+$)")

internal fun soundCloudArtwork(url: String?, original: Boolean = true): String? =
    url?.let { artworkVariant(it, if (original) "original" else "t500x500") }

private fun artworkVariant(url: String, suffix: String): String {
    val parsed = url.toHttpUrlOrNull() ?: return url
    if (parsed.scheme != "https" || !parsed.host.endsWith(".sndcdn.com")) return url
    val path = parsed.encodedPath.replace(artworkSuffix, "-$suffix")
    return if (path == parsed.encodedPath) url else parsed.newBuilder().encodedPath(path).build().toString()
}

// Some tracks only expose the CDN's generated JPEGs. Avoid fetching full originals for list rows.
internal fun artworkCandidates(url: String, compact: Boolean = false): List<String> {
    if (!url.contains(".sndcdn.com/")) return listOf(url)
    val sizes = if (compact) listOf("t500x500", "t200x200", "large", "original")
        else listOf("original", "t500x500", "t200x200", "large")
    return (sizes.map { artworkVariant(url, it) } + url).distinct()
}

internal data class SoundCloudArtist(val id: String, val name: String, val artwork: String?,
    val biography: String = "", val followers: Long = 0, val tracks: Long = 0, val banner: String? = null,
    val shareUrl: String? = null)
internal data class SoundCloudArtistPage(val artists: List<SoundCloudArtist>, val next: String?)
internal data class SoundCloudDetails(val track: SoundCloudTrack, val description: String, val genre: String,
    val released: String, val plays: Long, val likes: Long, val commentCount: Long, val license: String)
internal data class SoundCloudComment(val id: Long, val body: String, val author: SoundCloudArtist?,
    val timestampMs: Long?, val created: String)
internal data class SoundCloudComments(val comments: List<SoundCloudComment>, val next: String?)

internal fun parseSoundCloudArtist(json: JSONObject): SoundCloudArtist? {
    val id = json.optLong("id").takeIf { it > 0 } ?: return null
    val name = json.optString("username").takeIf { it.isNotBlank() } ?: return null
    val visuals = json.optJSONObject("visuals")?.optJSONArray("visuals")
    val banner = visuals?.optJSONObject(0)?.optString("visual_url")?.takeIf { it.startsWith("https://") }
    val shareUrl = json.optString("permalink_url").toHttpUrlOrNull()?.takeIf {
        it.scheme == "https" && it.host == "soundcloud.com" && it.port == 443 &&
            it.username.isEmpty() && it.password.isEmpty()
    }?.toString()
    return SoundCloudArtist("soundcloud:artist:$id", name,
        soundCloudArtwork(json.optString("avatar_url").takeIf { it.startsWith("https://") }),
        json.optString("description").takeUnless { it == "null" }.orEmpty().take(64000),
        json.optLong("followers_count").coerceAtLeast(0), json.optLong("track_count").coerceAtLeast(0), banner, shareUrl)
}

internal fun soundCloudNext(json: JSONObject): String? = json.optString("next_href")
    .takeIf { it.isNotBlank() && it != "null" }?.let { soundCloudApiUrl(it).toString() }

internal fun parseSoundCloudArtists(json: JSONObject): SoundCloudArtistPage {
    val items = json.optJSONArray("collection") ?: throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
    return SoundCloudArtistPage((0 until items.length()).mapNotNull { items.optJSONObject(it)?.let(::parseSoundCloudArtist) }
        .distinctBy { it.id }, soundCloudNext(json))
}

internal fun parseSoundCloudDetails(json: JSONObject): SoundCloudDetails {
    val track = parseSoundCloudTrack(json) ?: throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
    fun text(key: String) = json.optString(key).takeUnless { it == "null" }.orEmpty()
    return SoundCloudDetails(track, text("description").take(64000), text("genre"), text("display_date").ifBlank { text("created_at") },
        json.optLong("playback_count").coerceAtLeast(0), json.optLong("likes_count").coerceAtLeast(0),
        json.optLong("comment_count").coerceAtLeast(0), text("license"))
}

internal fun parseSoundCloudComments(json: JSONObject): SoundCloudComments {
    val items = json.optJSONArray("collection") ?: throw SoundCloudException(SoundCloudFailure.UNAVAILABLE)
    val comments = (0 until items.length()).mapNotNull { i ->
        val item = items.optJSONObject(i) ?: return@mapNotNull null
        val id = item.optLong("id").takeIf { it > 0 } ?: return@mapNotNull null
        val body = item.optString("body").takeIf { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
        val timestamp = if (item.has("timestamp") && !item.isNull("timestamp")) item.optLong("timestamp").takeIf { it >= 0 } else null
        SoundCloudComment(id, body, item.optJSONObject("user")?.let(::parseSoundCloudArtist), timestamp,
            item.optString("created_at").takeUnless { it == "null" }.orEmpty())
    }.distinctBy { it.id }
    return SoundCloudComments(comments, soundCloudNext(json))
}
