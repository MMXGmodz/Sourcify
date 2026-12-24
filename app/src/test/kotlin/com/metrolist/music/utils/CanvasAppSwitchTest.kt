package com.metrolist.music.utils

import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrolist.music.models.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Losing the source while the app is paused tears down and rebuilds the Canvas player on the main thread. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class CanvasAppSwitchTest {
    private val video = CanvasVideoSource(Uri.parse("file:///canvas.mp4"), 0, 8_000)
    private val song = MediaMetadata("abcdefghijk", "Song", emptyList(), 100, musicVideoType = "MUSIC_VIDEO_TYPE_OMV")

    private fun settle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        Thread.sleep(10)
    }

    private fun sourceSurvivesAppSwitch(source: @Composable (enabled: Boolean) -> CanvasVideoSource?) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val seen = mutableListOf<CanvasVideoSource?>()
        var enabled by mutableStateOf(true)
        try {
            controller.get().setContent {
                val current = source(enabled)
                SideEffect { seen += current }
            }
            settle()
            assertEquals(video, seen.last())
            seen.clear()
            controller.pause(); settle()
            controller.stop(); settle()
            controller.restart(); settle()
            controller.resume(); settle()
            assertEquals("The source must not disappear or change during an app switch", emptySet<CanvasVideoSource?>(), seen.toSet() - video)
            enabled = false
            settle()
            assertEquals("Turning Canvas off still removes the video", null, seen.last())
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun automaticCanvasSurvivesAppSwitch() {
        val resolver = AutomaticCanvasResolver(search = { emptyList() }, resolveVideo = { _, _ -> video })
        sourceSurvivesAppSwitch { rememberAutomaticCanvas(song, it, resolver) }
    }

    @Test fun selectedCanvasSurvivesAppSwitch() {
        val selection = CanvasSelection(video.uri, startMs = video.clipStartMs, endMs = video.clipEndMs)
        sourceSurvivesAppSwitch { rememberSelectedCanvas(selection, it) }
    }
}
