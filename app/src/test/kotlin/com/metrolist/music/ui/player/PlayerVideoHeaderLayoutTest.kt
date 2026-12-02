package com.metrolist.music.ui.player

import android.app.Application
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w412dp-h900dp-mdpi")
class PlayerVideoHeaderLayoutTest {
    @Test fun scrollingClipsTheVideoBelowTheFixedHeader() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        var header = Rect.Zero
        var video = Rect.Zero
        var scroll: () -> Unit = {}
        try {
            controller.get().setContent {
                val state = rememberScrollState()
                val scope = rememberCoroutineScope()
                scroll = { scope.launch { state.scrollTo(150) } }
                Box(Modifier.fillMaxSize()) {
                    PlayerPortraitLayout(true, state, 0.dp) {
                        Box(Modifier.fillMaxWidth().height(300.dp).onGloballyPositioned { video = it.boundsInWindow() })
                        Spacer(Modifier.height(1500.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(66.dp).onGloballyPositioned { header = it.boundsInWindow() })
                }
            }
            val root = controller.get().window.decorView
            fun settle() = repeat(8) {
                root.measure(View.MeasureSpec.makeMeasureSpec(412, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, 412, 900)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            }
            settle()
            assertTrue("The header must be laid out", header.height > 0)
            assertTrue("Video starts below the header", video.top >= header.bottom)
            scroll(); settle()
            assertTrue("Scrolled video must stay clipped below the header", video.top >= header.bottom)
        } finally { controller.pause().stop().destroy() }
    }
}
