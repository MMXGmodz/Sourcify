package com.metrolist.music.ui.screens.playlist

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import com.metrolist.music.ui.theme.LocalPlayingSongColor
import com.metrolist.music.ui.theme.LocalSongColor
import com.metrolist.music.utils.LocalPreferences
import com.metrolist.music.utils.playlistColorKey
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class PlaylistColorRenderTest {
    @Test fun blendsBetweenPlaylistTracksAndLeavesManualColorsAlone() {
        val key = playlistColorKey("LP_LIKED")
        val settings = mutableStateOf<Preferences?>(preferencesOf(key to "song"))
        val playing = mutableStateOf<Pair<String, Color>?>("a" to Color.Blue)
        val songs = MutableStateFlow(listOf("a", "soundcloud:23"))
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        var color = Color.Unspecified
        var primary = Color.Unspecified
        var time = 0L
        fun advance(frames: Int) {
            repeat(frames) {
                Snapshot.sendApplyNotifications()
                clock.sendFrame(time.also { time += 16_666_667L })
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            }
        }
        fun expect(expected: Color, frames: Int = 8) {
            advance(frames)
            assertEquals(expected, color)
        }
        try {
            controller.get().setContent(parent = recomposer) {
                CompositionLocalProvider(LocalPreferences provides settings, LocalPlayingSongColor provides playing) {
                    PlaylistArtworkPage("auto:liked", songs, id = { it }, thumbnail = { null }) {
                        val current = LocalSongColor.current
                        val accent = MaterialTheme.colorScheme.primary
                        SideEffect {
                            color = current
                            primary = accent
                        }
                    }
                }
            }
            expect(Color.Blue)
            val blueAccent = primary
            playing.value = "soundcloud:23" to Color.Red
            advance(16)
            assertTrue("Expected a mix of red and blue, got $color", color.red > 0.1f && color.blue > 0.1f)
            val midAccent = primary
            assertNotEquals(blueAccent, midAccent)
            expect(Color.Red, 32)
            assertNotEquals(primary, midAccent)

            // Interrupt an active transition. The new one must start at the visible color.
            playing.value = "a" to Color.Green
            advance(14)
            val interrupted = color
            assertTrue(interrupted.green > 0.1f && interrupted.red > 0.1f)
            playing.value = "soundcloud:23" to Color.Blue
            advance(2)
            assertEquals(interrupted.red, color.red, 0.2f)
            assertEquals(interrupted.green, color.green, 0.2f)
            assertTrue(color.blue < 0.2f)
            expect(Color.Blue, 44)

            songs.value = listOf("a")
            advance(14)
            assertNotEquals(Color.Blue, color)
            assertNotEquals(Color.Gray, color)
            expect(Color.Gray, 36)
            playing.value = "a" to Color.Green
            expect(Color.Green, 48)
            settings.value = preferencesOf(key to Color.Magenta.toArgb().toString())
            expect(Color.Magenta)
            playing.value = null
            expect(Color.Magenta)
            settings.value = preferencesOf()
            playing.value = "a" to Color.Green
            expect(Color.Gray)
        } finally {
            controller.pause().stop().destroy()
            recomposer.cancel()
            scope.cancel()
        }
    }
}
