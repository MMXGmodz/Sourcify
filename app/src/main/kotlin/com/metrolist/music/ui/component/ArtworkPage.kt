package com.metrolist.music.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.MaterialTheme
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.metrolist.music.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ArtworkPage(
    url: String?,
    colorOverride: Color? = null,
    animateColors: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val resolved by produceState(colorOverride ?: Color.Gray, url, colorOverride, animateColors) {
        if (colorOverride != null || url == null) {
            value = colorOverride ?: Color.Gray
            return@produceState
        }
        // Keep the last song color until the fallback artwork is ready.
        if (!animateColors) value = Color.Gray
        value = withContext(Dispatchers.IO) {
            try {
                val image = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(100, 100).allowHardware(false).build()).image
                image?.toBitmap()?.let {
                    PlayerColorExtractor.extractGradientColors(Palette.from(it).maximumColorCount(8).generate(), 0xFF808080.toInt()).first()
                } ?: Color.Gray
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { Color.Gray }
        }
    }
    val target = colorOverride ?: resolved
    val animation = if (animateColors) tween<Color>(durationMillis = 600) else null
    MetrolistTheme(darkTheme = dark, themeColor = target, colorAnimation = animation) {
        val color = if (animation == null) target else
            animateColorAsState(target, animationSpec = animation, label = "playlistBackdrop").value
        CompositionLocalProvider(LocalSongColor provides color) {
            val gradient = Brush.verticalGradient(songBackdropColors(color, MaterialTheme.colorScheme.background))
            Box(Modifier.fillMaxSize().background(gradient)) {
                content()
            }
        }
    }
}
