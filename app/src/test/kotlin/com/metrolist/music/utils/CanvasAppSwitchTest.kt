package com.metrolist.music.utils

import android.net.Uri
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class)
class CanvasAppSwitchTest {
    @Test fun canvasSourceSurvivesLeavingAndReturning() {
        val video = CanvasVideoSource(Uri.parse("https://example.com/canvas.mp4"))
        val renewed = video.copy(uri = Uri.parse("https://example.com/renewed.mp4"))
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        val seen = mutableListOf<CanvasVideoSource?>()
        var resolved = video
        var requests = 0
        var enabled by mutableStateOf(true)
        var frameTime = 0L
        fun frames() {
            val root = controller.get().window.decorView
            repeat(10) {
                root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, 360, 640)
                Snapshot.sendApplyNotifications()
                frameTime += 16_666_667L
                clock.sendFrame(frameTime)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            }
        }
        fun switchApps() {
            seen.clear()
            controller.pause(); frames()
            controller.stop(); frames()
            controller.restart(); frames()
            controller.resume(); frames()
        }
        try {
            controller.get().setContent(parent = recomposer) {
                val current = rememberCanvasAcrossAppSwitch("song", enabled) { requests++; resolved }
                SideEffect { seen += current }
            }
            frames()
            assertEquals(video, seen.last())
            assertEquals(1, requests)

            switchApps()
            assertTrue("Composition must observe the app switch", seen.isNotEmpty())
            assertEquals("The source must not disappear during an app switch", setOf(video), seen.toSet())
            assertEquals("Returning checks the source again", 2, requests)

            resolved = renewed
            switchApps()
            assertEquals("An expired stream is replaced without a gap", listOf(video, renewed), seen.distinct())

            enabled = false
            frames()
            assertEquals("Turning Canvas off still removes the video", null, seen.last())
        } finally {
            controller.pause().stop().destroy()
            recomposer.cancel()
            scope.cancel()
        }
    }
}
