package com.metrolist.music.soundcloud

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.metrolist.music.db.InternalDatabase
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.db.entities.ArtistEntity
import com.metrolist.music.db.entities.Event
import com.metrolist.music.db.entities.SongArtistMap
import com.metrolist.music.db.entities.SongEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SoundCloudHistoryTest {
    @Test fun soundCloudHistoryStatsAndLegacyArtistRepairKeepExistingListeningData() = runBlocking {
        val room = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), InternalDatabase::class.java)
            .allowMainThreadQueries().build()
        val database = MusicDatabase(room)
        try {
            val now = LocalDateTime.now()
            database.insert(SongEntity("soundcloud:42", "Old title", liked = true, thumbnailUrl = "https://i1.sndcdn.com/art-large.jpg"))
            database.insert(ArtistEntity("LA-old", "Artist"))
            database.insert(SongArtistMap("soundcloud:42", "LA-old", 0))
            database.insert(Event(songId = "soundcloud:42", timestamp = now.minusMinutes(1), playTime = 45000))
            val track = SoundCloudTrack("soundcloud:42", "Title", "Artist", 180, "https://i1.sndcdn.com/art-original.jpg",
                artistId = "soundcloud:artist:12", artistArtwork = "https://i1.sndcdn.com/avatar-original.jpg")
            saveSoundCloudMetadata(database, track.metadata(), track.artistArtwork)
            val song = database.song(track.id).first()!!
            assertTrue(song.song.liked)
            assertEquals("soundcloud:artist:12", song.artists.single().id)
            assertNull(song.artists.single().channelId)
            assertEquals("https://i1.sndcdn.com/art-original.jpg", song.thumbnailUrl)
            val stats = database.mostPlayedArtists(now.minusDays(1), limit = 10, toTimeStamp = now).first()
            assertEquals("soundcloud:artist:12", stats.single().id)
            assertEquals(45000, stats.single().timeListened)
            assertEquals("soundcloud:42", database.mostPlayedSongs(now.minusDays(1), limit = 10, toTimeStamp = now).first().single().id)
            assertEquals(1, database.getUniqueArtistCountInRange(now.minusDays(1), now).first())
        } finally { room.close() }
    }
}
