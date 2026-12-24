package com.metrolist.music.extensions

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class PlayerQueueTest {
    @Test fun indexAndWindowsStayInPlaybackOrderWhenShuffleChanges() {
        val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()
        try {
            assertEquals(C.INDEX_UNSET, player.getCurrentQueueIndex())
            assertTrue(player.getQueueWindows().isEmpty())
            val items = (0..3).map { MediaItem.Builder().setMediaId("song$it").setUri("file:///$it.mp3").build() }
            player.setMediaItems(items)
            player.seekToDefaultPosition(3)
            assertEquals(3, player.getCurrentQueueIndex())
            assertEquals(items, player.getQueueWindows().map { it.mediaItem })
            val order = intArrayOf(2, 0, 3, 1)
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, 1L))
            player.shuffleModeEnabled = true
            assertEquals(2, player.getCurrentQueueIndex())
            assertEquals(order.map { items[it] }, player.getQueueWindows().map { it.mediaItem })
            player.shuffleModeEnabled = false
            assertEquals(3, player.getCurrentQueueIndex())
        } finally {
            player.release()
        }
    }
}
