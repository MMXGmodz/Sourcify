package com.metrolist.music.soundcloud

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.metrolist.music.R
import com.metrolist.music.ui.screens.artist.ArtistContentTabs
import com.metrolist.music.ui.screens.artist.ArtistProfileHeader
import com.metrolist.music.ui.theme.MetrolistTheme
import kotlinx.coroutines.*
import org.junit.Assert.*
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
@Config(sdk = [33], application = android.app.Application::class, qualifiers = "en-w320dp-h760dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SoundCloudArtistRenderTest {
    @Test fun profileControlsFitSmallScreensAndRespectSavedAndGuestState() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        var saved by mutableStateOf(false)
        var canPlay by mutableStateOf(true)
        var events by mutableStateOf(false)
        var plays = 0
        var shuffles = 0
        var options = 0
        try {
            activity.setContent(parent = recomposer) {
                MetrolistTheme(darkTheme = true, pureBlack = true) {
                    Surface(Modifier.fillMaxSize()) {
                        Column {
                            ArtistProfileHeader("SoundCloud artist", null, 0f, 0, 0) {
                                SoundCloudArtistControls(saved, true, canPlay,
                                    { saved = !saved }, { options++ }, { plays++ }, { shuffles++ })
                            }
                            ArtistContentTabs(events, { events = it })
                        }
                    }
                }
            }
            val root = activity.window.decorView
            var frame = 0L
            fun settle() {
                val bitmap = Bitmap.createBitmap(640, 1520, Bitmap.Config.ARGB_8888)
                repeat(8) {
                    root.requestLayout()
                    root.measure(View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1520, View.MeasureSpec.EXACTLY))
                    root.layout(0, 0, 640, 1520)
                    Snapshot.sendApplyNotifications()
                    frame += 16_666_667L
                    clock.sendFrame(frame)
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
                    root.draw(Canvas(bitmap))
                }
                File("build/ui-previews/soundcloud-artist-controls.png").apply { parentFile.mkdirs() }
                    .outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            fun owner(view: View): SemanticsOwner? {
                view.javaClass.methods.firstOrNull { it.name == "getSemanticsOwner" && it.parameterCount == 0 }
                    ?.let { return it.invoke(view) as? SemanticsOwner }
                if (view is ViewGroup) for (i in 0 until view.childCount) owner(view.getChildAt(i))?.let { return it }
                return null
            }
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            fun control(label: String): SemanticsNode = nodes(owner(root)!!.rootSemanticsNode).single {
                it.config.getOrNull(SemanticsActions.OnClick) != null &&
                    (it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true ||
                        it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == label } == true)
            }
            fun click(label: String) { assertTrue(control(label).config[SemanticsActions.OnClick].action!!.invoke()) }
            settle()
            val play = activity.getString(R.string.sc_play_artist)
            val shuffle = activity.getString(R.string.shuffle)
            listOf(play, shuffle, activity.getString(R.string.s80_artist_options), activity.getString(R.string.sc_save_artist)).forEach {
                val bounds = control(it).boundsInWindow
                assertTrue("$it must fit inside the display", bounds.left >= 0 && bounds.right <= 640 && bounds.width >= 80)
            }
            click(play)
            click(shuffle)
            click(activity.getString(R.string.s80_artist_options))
            click(activity.getString(R.string.sc_save_artist))
            settle()
            assertTrue(saved)
            control(activity.getString(R.string.sc_unsave_artist))
            assertEquals(1, plays)
            assertEquals(1, shuffles)
            assertEquals(1, options)
            click(activity.getString(R.string.s83_events_tab))
            settle()
            assertTrue(events)
            canPlay = false
            settle()
            assertNotNull(control(play).config.getOrNull(SemanticsProperties.Disabled))
            assertNotNull(control(shuffle).config.getOrNull(SemanticsProperties.Disabled))
        } finally {
            controller.pause().stop().destroy()
            recomposer.cancel()
            scope.cancel()
        }
    }
}
