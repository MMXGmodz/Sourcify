package com.metrolist.music.soundcloud

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.metrolist.music.ui.theme.MetrolistTheme
import com.metrolist.music.utils.makeTimeString
import kotlinx.coroutines.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class, qualifiers = "en-w320dp-h360dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class TimedCommentRenderTest {
    @Test fun overlayFollowsPlaybackAndSeeksOnSmallScreens() {
        val first = SoundCloudComment(1, "Der Bass ab hier ist unglaublich!", SoundCloudArtist("1", "Mira", null), 17000, "")
        val second = SoundCloudComment(2, "Direkt nochmal!", SoundCloudArtist("2", "Noah", null), 19000, "")
        val timeline = CommentTimeline(listOf(first, second))
        var position by mutableLongStateOf(0L)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val root = controller.get().window.decorView
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        val bitmap = Bitmap.createBitmap(640, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val frames = File("build/comment-frames").takeIf { it.isDirectory }
        var compact by mutableStateOf(false)
        var frame = 0L
        fun renderAt(time: Long, recording: Boolean = false): String {
            val steps = if (recording) 1 else 16
            repeat(steps) {
                position = time
                Snapshot.sendApplyNotifications()
                frame += 50_000_000L
                clock.sendFrame(frame)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
                root.measure(View.MeasureSpec.makeMeasureSpec(bitmap.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(bitmap.height, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, bitmap.width, bitmap.height)
                root.draw(canvas)
                if (recording) frames?.resolve("frame-${frame / 50_000_000L}.png")?.outputStream()?.use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            fun texts(node: SemanticsNode): String =
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text } +
                    node.children.joinToString { texts(it) }
            return texts(requireNotNull(owner(root)).unmergedRootSemanticsNode)
        }
        try {
            controller.get().setContent(parent = recomposer) {
                MetrolistTheme(darkTheme = true, pureBlack = true) {
                    val background = Brush.linearGradient(listOf(Color(0xFFEA795A), Color(0xFF703E70), Color(0xFF142033)))
                    Box(Modifier.fillMaxSize().background(background).padding(horizontal = 16.dp, vertical = 24.dp),
                        contentAlignment = Alignment.BottomCenter) {
                        TimedCommentOverlay(timeline, { position }, compact = compact)
                    }
                }
            }
            if (frames != null) {
                for (time in 16_200L..22_700L step 50L) renderAt(time, recording = true)
            }
            assertFalse(renderAt(16999).contains(first.body))
            val visible = renderAt(17400)
            File("build/ui-previews/soundcloud-timed-comment.png").apply { parentFile.mkdirs() }
                .outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertTrue(visible, visible.contains("Mira") && visible.contains(first.body))
            assertTrue(visible.contains(makeTimeString(first.timestampMs)))
            val replacement = renderAt(19400)
            assertTrue(replacement, replacement.contains("Noah") && replacement.contains(second.body))
            assertTrue(replacement.contains(makeTimeString(second.timestampMs)))
            assertFalse(replacement.contains(first.body))
            assertFalse(renderAt(30000).contains(second.body))
            assertTrue(renderAt(17600).contains(first.body))
            compact = true
            val condensed = renderAt(19400)
            assertTrue(condensed, condensed.contains("Noah") && condensed.contains(second.body))
            assertFalse(condensed.contains(makeTimeString(second.timestampMs)))
        } finally {
            controller.pause().stop().destroy()
            recomposer.cancel()
            scope.cancel()
            bitmap.recycle()
        }
    }

    private fun owner(view: View): SemanticsOwner? {
        view.javaClass.methods.firstOrNull { it.name == "getSemanticsOwner" && it.parameterCount == 0 }
            ?.let { return it.invoke(view) as? SemanticsOwner }
        if (view is ViewGroup) for (i in 0 until view.childCount) owner(view.getChildAt(i))?.let { return it }
        return null
    }
}
