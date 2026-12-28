package com.metrolist.music.ui.screens

import android.os.Looper
import android.view.View
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.navigation.NavHostController
import com.metrolist.music.LocalPlayerAwareWindowInsets
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [33], qualifiers = "w360dp-h720dp-mdpi")
class LoginLayoutTest {
    @Test fun pageStartsBelowOneToolbarAndLeavesRoomForThePlayer() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        try {
            val activity = controller.get()
            val nav = NavHostController(activity)
            activity.setContent {
                MaterialTheme {
                    CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(top = 120.dp, bottom = 64.dp)) {
                        LoginScreen(nav)
                    }
                }
            }
            val root = activity.window.decorView
            repeat(4) {
                root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, 360, 720)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            }
            val page = root.allViews.filterIsInstance<WebView>().single()
            // Robolectric has no Chromium renderer. Measure the Compose slot allocated
            // to the WebView, independent of the simulated page's document height.
            val slot = page.parent as View
            val location = IntArray(2)
            slot.getLocationInWindow(location)
            assertTrue("Unexpected top offset: ${location[1]}", location[1] in 56..112)
            assertTrue("Slot measured=${slot.measuredHeight}, page measured=${page.measuredHeight}, y=${location[1]}, height=${slot.height}, window=${root.height}",
                slot.height > 400 && location[1] + slot.height <= root.height - 64)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
