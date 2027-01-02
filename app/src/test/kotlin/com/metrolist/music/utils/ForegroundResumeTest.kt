package com.metrolist.music.utils

import android.app.Application
import android.net.Uri
import android.os.Looper
import android.view.View
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ForegroundResumeTest {
    private enum class Style { LIGHT, DARK }

    @Test fun repeatedReturnsSharePreferencesAndKeepThePausedCanvas() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        var time = 0L
        fun advance(ms: Long = 120) {
            val root = controller.get().window.decorView
            repeat(6) {
                root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, 360, 640)
                Snapshot.sendApplyNotifications()
                time += 16_666_667
                clock.sendFrame(time)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms / 6))
            }
        }
        val enabled = booleanPreferencesKey("enabled")
        val style = stringPreferencesKey("style")
        val settings = MutableStateFlow(preferencesOf(enabled to true, style to "DARK"))
        val song = mutableStateOf("first")
        var observed = 0
        var observedStyle = Style.LIGHT
        val network = mutableStateOf(CanvasNetworkProfile(true, 720))
        var lookups = 0
        var attached = 0
        var released = 0
        var current: String? = null
        try {
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            controller.get().setContent(parent = recomposer) {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    val prefs = settings.collectAsStateWithLifecycle()
                    CompositionLocalProvider(LocalPreferences provides prefs) {
                        var active = 0
                        repeat(50) { if (rememberPreference(enabled, false).value) active++ }
                        val theme = rememberEnumPreference(style, Style.LIGHT).value
                        SideEffect { observed = active; observedStyle = theme }
                    }
                    val id = song.value
                    val source = rememberCanvasAcrossAppSwitch(id to network.value, true) {
                        lookups++
                        CanvasVideoSource(Uri.parse("file:///$id"))
                    }
                    if (source != null) DisposableEffect(source) {
                        attached++
                        current = source.uri.lastPathSegment
                        onDispose { released++ }
                    }
                }
            }
            advance()
            assertEquals(50, observed)
            assertEquals(Style.DARK, observedStyle)
            assertEquals(1, attached)
            repeat(5) { cycle ->
                owner.lifecycle.currentState = Lifecycle.State.CREATED
                advance(250)
                assertEquals(0, settings.subscriptionCount.value)
                settings.value = preferencesOf(enabled to false, style to "LIGHT")
                owner.lifecycle.currentState = Lifecycle.State.RESUMED
                advance()
                assertEquals(1, settings.subscriptionCount.value)
                assertEquals(0, observed)
                assertEquals(Style.LIGHT, observedStyle)
                assertEquals(1, attached)
                assertEquals(0, released)
                assertEquals(cycle + 2, lookups)
            }
            song.value = "second"
            advance()
            assertEquals("second", current)
            assertEquals(2, attached)
            assertEquals(1, released)
            owner.lifecycle.currentState = Lifecycle.State.CREATED
            // A longer pause should also keep the same Canvas player.
            advance()
            advance(3_200)
            advance()
            assertEquals(1, released)
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            advance()
            assertEquals(2, attached)
            assertEquals(8, lookups)
            network.value = CanvasNetworkProfile(false, 360)
            advance()
            assertEquals(9, lookups)
        } finally {
            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
            controller.pause().stop().destroy()
            recomposer.cancel()
            scope.cancel()
        }
    }
}
