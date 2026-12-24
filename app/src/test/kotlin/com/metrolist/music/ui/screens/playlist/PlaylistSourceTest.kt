package com.metrolist.music.ui.screens.playlist

import org.junit.Assert.*
import org.junit.Test

class PlaylistSourceTest {
    @Test fun sourcesAreExclusiveAndAllPreservesOrder() {
        val songs = listOf("abcdefghijk" to false, "soundcloud:123" to false,
            "12345678901" to true, "local:example" to false)
        val filters = listOf(PlaylistSource.MUSIC, PlaylistSource.SOUNDCLOUD, PlaylistSource.VIDEO, PlaylistSource.LOCAL)
        assertEquals(songs, songs.filter { PlaylistSource.ALL.matches(it.first, it.second) })
        songs.forEachIndexed { index, (id, video) ->
            assertEquals(listOf(filters[index]), filters.filter { it.matches(id, video) })
        }
    }

    @Test fun localAndSoundCloudTakePrecedenceOverVideoMetadata() {
        assertTrue(PlaylistSource.LOCAL.matches("import", true, true))
        assertFalse(PlaylistSource.VIDEO.matches("soundcloud:1", true))
        assertTrue(PlaylistSource.SOUNDCLOUD.matches("soundcloud:1", true))
    }
}
