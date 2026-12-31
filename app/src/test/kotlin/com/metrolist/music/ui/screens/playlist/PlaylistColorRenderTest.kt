package com.metrolist.music.ui.screens.playlist

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
    @Test fun followsOnlySongsInThisPlaylistAndLeavesManualColorsAlone() {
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
        var time = 0L
        fun expect(expected: Color) {
            repeat(8) {
                Snapshot.sendApplyNotifications()
                clock.sendFrame(time.also { time += 16_666_667L })
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            }
            assertEquals(expected, color)
        }
        try {
            controller.get().setContent(parent = recomposer) {
                CompositionLocalProvider(LocalPreferences provides settings, LocalPlayingSongColor provides playing) {
                    PlaylistArtworkPage("auto:liked", songs, id = { it }, thumbnail = { null }) {
                        val current = LocalSongColor.current
                        SideEffect { color = current }
                    }
                }
            }
            expect(Color.Blue)
            playing.value = "soundcloud:23" to Color.Red
            expect(Color.Red)
            songs.value = listOf("a")
            expect(Color.Gray)
            playing.value = "a" to Color.Green
            expect(Color.Green)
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
