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
import com.metrolist.music.ui.component.YouTubeListItem
import com.metrolist.music.utils.SongEditStore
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
class SoundCloudPlayerCardsTest {
    private val artist = SoundCloudArtist("soundcloud:artist:2", "Mira", null)
    private fun comment(id: Long, text: String) = SoundCloudComment(id, text, artist, id * 12000L, "2026-09-15")

    @Test fun failedPageCanBeRetriedWithoutLosingCommentsAndRepeatedCursorsStop() = runBlocking {
        var calls = 0
        val first = comment(1, "First")
        val second = comment(2, "Second")
        val feed = CommentFeed { cursor ->
            calls++
            if (cursor == null) SoundCloudComments(listOf(first), "next")
            else if (calls == 2) throw SoundCloudException(SoundCloudFailure.NETWORK)
            else SoundCloudComments(listOf(first, second), "next")
        }
        feed.load()
        feed.load()
        assertEquals(SoundCloudFailure.NETWORK, feed.error)
        assertEquals(listOf(first), feed.comments.toList())
        feed.load()
        feed.load()
        assertEquals(3, calls)
        assertEquals(listOf(first, second), feed.comments.toList())
        assertNull(feed.error)
        assertFalse(feed.hasMore)
    }

    @Test fun editedProfileRowUpdatesInPlaceAndCommentsReachBottomOnSmallScreens() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        val track = SoundCloudTrack("soundcloud:93", "Original title", artist.name, 181, null, artistId = artist.id)
        val store = SongEditStore.get(activity)
        val item = track.metadata().toYTItem()
        var profile by mutableStateOf(true)
        var opened = false
        var position = -1L
        var closed = false
        var pages = 0
        val feed = CommentFeed { cursor ->
            pages++
            if (cursor == null) SoundCloudComments(listOf(comment(1, "So ein schöner Einstieg.")), "more")
            else SoundCloudComments((2L..14L).map { comment(it, "Kommentar Nummer $it") }, null)
        }
        val root = activity.window.decorView
        try {
            activity.setContent(parent = recomposer) {
                MetrolistTheme(darkTheme = true, pureBlack = true) {
                    Surface(Modifier.fillMaxSize()) {
                        if (profile) {
                            Column(Modifier.fillMaxSize().padding(12.dp)) {
                                SoundCloudArtistCard(artist.name, null, 807) { opened = true }
                                YouTubeListItem(item = item, isSwipeable = false, badges = {})
                            }
                        } else {
                            SoundCloudCommentsList(feed, 14, { position = it }) { closed = true }
                        }
                    }
                }
            }
            var frame = 0L
            fun settle(capture: Boolean = false) {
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
                if (capture) File("build/ui-previews/soundcloud-${if (profile) "profile-edit" else "comments"}.png").apply { parentFile!!.mkdirs() }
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
            fun visibleText() = nodes(requireNotNull(owner(root)).unmergedRootSemanticsNode).flatMap {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text }
            }
            settle()
            assertTrue(visibleText().contains("Original title"))
            store.save(track.metadata(), "SBS", listOf("Artist One", "Artist Two"), null, null)
            settle(capture = true)
            val edited = visibleText()
            assertTrue(edited.toString(), edited.contains("SBS") && edited.any { it.contains("Artist One, Artist Two") })
            assertFalse(edited.contains("Original title"))
            click(activity.getString(R.string.sc_artist_profile))
            assertTrue(opened)
            store.clear(track.id)
            settle()
            assertTrue(visibleText().contains("Original title"))
            profile = false
            settle(capture = true)
            assertEquals(2, pages)
            assertEquals(14, feed.comments.size)
            click("0:12")
            assertEquals(12000L, position)
            val list = nodes(requireNotNull(owner(root)).rootSemanticsNode).single {
                it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null
            }
            assertTrue("List must use the bottom of the sheet", list.boundsInWindow.bottom >= 1500f)
            assertTrue(list.config[SemanticsActions.ScrollToIndex].action!!.invoke(13))
            settle()
            val last = nodes(requireNotNull(owner(root)).unmergedRootSemanticsNode).single {
                it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == "Kommentar Nummer 14" } == true
            }
            assertTrue(last.boundsInWindow.height > 0f && last.boundsInWindow.bottom < 1520f)
            click(activity.getString(R.string.close))
            assertTrue(closed)
        } finally {
            store.clear(track.id)
            controller.pause().stop().destroy()
            recomposer.cancel()
            scope.cancel()
        }
    }
}
