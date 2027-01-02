package com.metrolist.music.ui.screens.settings.integrations

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import com.metrolist.music.R
import com.metrolist.music.ui.theme.MetrolistTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowDialog
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = android.app.Application::class, qualifiers = "w412dp-h900dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class TranslationApiKeyDialogTest {
    @Test
    fun keyStartsEmptyIsMaskedAndRequiresConfirmationForDeletion() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        var time = 0L
        fun advanceFrames() {
            repeat(10) {
                Snapshot.sendApplyNotifications()
                clock.sendFrame(time.also { time += 16_666_667L })
                shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            }
        }
        try {
            val activity = controller.get()
            activity.setTheme(R.style.Theme_Metrolist)
            var dismissed = false
            val attempts = mutableListOf<String?>()
            activity.setContent(parent = recomposer) {
                MetrolistTheme(darkTheme = true) {
                    TranslationApiKeyDialog(
                        provider = "DeepL",
                        hasKey = true,
                        initialUrl = "",
                        onSave = { key, _ -> attempts.add(key); key == null },
                        onDismiss = { dismissed = true },
                    )
                }
            }

            fun nodes(): List<SemanticsNode> {
                advanceFrames()
                val root = requireNotNull(ShadowDialog.getLatestDialog().window).decorView
                root.measure(View.MeasureSpec.makeMeasureSpec(412, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, 412, 900)
                return allNodes(requireNotNull(owner(root)).unmergedRootSemanticsNode)
            }
            fun hasText(node: SemanticsNode, id: Int) =
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == activity.getString(id) } == true
            fun click(id: Int) {
                val button = nodes().single { node ->
                    node.config.getOrNull(SemanticsActions.OnClick) != null && allNodes(node).any { hasText(it, id) }
                }
                assertNull("Button $id is disabled", button.config.getOrNull(SemanticsProperties.Disabled))
                assertTrue(requireNotNull(button.config[SemanticsActions.OnClick].action).invoke())
                advanceFrames()
            }

            val field = nodes().single { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertNotNull(field.config.getOrNull(SemanticsProperties.Password))
            assertTrue(field.config[SemanticsProperties.EditableText].text.isEmpty())
            assertTrue(requireNotNull(field.config[SemanticsActions.SetText].action).invoke(AnnotatedString("  dummy  ")))
            click(R.string.save)
            assertEquals(listOf("dummy"), attempts)
            assertTrue(nodes().any { hasText(it, R.string.api_key_error) })
            assertFalse(dismissed)
            click(R.string.delete)
            assertTrue(nodes().any { hasText(it, R.string.api_key_delete_confirm) })
            assertEquals(1, attempts.size)
            click(R.string.delete)
            advanceFrames()
            assertEquals(listOf("dummy", null), attempts)
            assertTrue(dismissed)
        } finally {
            controller.pause().stop().destroy()
            recomposer.cancel()
            scope.cancel()
        }
    }

    private fun allNodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::allNodes)

    private fun owner(view: View): SemanticsOwner? {
        if (view.javaClass.simpleName == "AndroidComposeView") return view.javaClass.getMethod("getSemanticsOwner").invoke(view) as SemanticsOwner
        if (view is ViewGroup) for (index in 0 until view.childCount) owner(view.getChildAt(index))?.let { return it }
        return null
    }
}
