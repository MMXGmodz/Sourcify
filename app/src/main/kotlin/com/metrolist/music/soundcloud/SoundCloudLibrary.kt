package com.metrolist.music.soundcloud

import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.db.entities.ArtistEntity
import com.metrolist.music.models.MediaMetadata
import kotlinx.coroutines.flow.first

internal suspend fun saveSoundCloudMetadata(database: MusicDatabase, metadata: MediaMetadata, artistArtwork: String? = null) {
    require(isSoundCloudId(metadata.id))
    database.withTransaction {
        insert(metadata)
        val old = songEntity(metadata.id)
        if (old != null) update(old.copy(thumbnailUrl = when {
            old.thumbnailUrl.isNullOrBlank() -> metadata.thumbnailUrl
            old.thumbnailUrl.contains(".sndcdn.com/") && !metadata.thumbnailUrl.isNullOrBlank() ->
                soundCloudArtwork(metadata.thumbnailUrl)
            else -> old.thumbnailUrl
        },
            duration = metadata.duration.takeIf { it > 0 } ?: old.duration))
        val artists = metadata.artists.filter { isSoundCloudArtistId(it.id) }.map { credit ->
            val id = requireNotNull(credit.id)
            val previous = artistEntity(id)
            previous?.copy(name = credit.name, thumbnailUrl = artistArtwork ?: previous.thumbnailUrl, channelId = null)
                ?: ArtistEntity(id, credit.name, thumbnailUrl = artistArtwork)
        }
        if (artists.isNotEmpty()) {
            artists.forEach { insert(it); update(it) }
            replaceSongArtists(metadata.id, artists)
        }
    }
}

internal suspend fun repairSoundCloudHistory(context: android.content.Context, database: MusicDatabase) {
    val network = com.metrolist.music.utils.DataSaverPolicy.get(context)
    if (!network.currentConnection().unmeteredLan) return
    val songs = database.soundCloudSongsMissingArtists().filter { isSoundCloudId(it.id) }
    for (song in songs) {
        if (!network.currentConnection().unmeteredLan) break
        try {
            val details = SoundCloudRepository.get(context).details(song.id)
            saveSoundCloudMetadata(database, com.metrolist.music.utils.SongEditStore.apply(details.track.metadata()), details.track.artistArtwork)
        } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch (_: SoundCloudException) { break }
    }
}
