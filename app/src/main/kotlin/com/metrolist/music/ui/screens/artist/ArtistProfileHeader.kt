package com.metrolist.music.ui.screens.artist

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.metrolist.music.ui.utils.fadingEdge

@Composable
internal fun ArtistProfileHeader(
    name: String,
    thumbnail: String?,
    collapseProgress: Float,
    scrollOffset: Int,
    headerOffset: Int,
    modifier: Modifier = Modifier,
    painter: androidx.compose.ui.graphics.painter.Painter? = null,
    controls: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val screenWidth = LocalResources.current.displayMetrics.widthPixels
    Box(modifier) {
        if (thumbnail != null) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer {
                translationY = scrollOffset * 0.35f
                alpha = 1f - collapseProgress
            }.offset { IntOffset(0, headerOffset) }) {
                if (painter != null) {
                    androidx.compose.foundation.Image(painter, null, Modifier.fillMaxSize().fadingEdge(bottom = 200.dp),
                        contentScale = ContentScale.Crop)
                } else AsyncImage(
                    model = thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).fadingEdge(bottom = 200.dp),
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = if (thumbnail != null) {
            with(density) { ((screenWidth / 1.2f) - 144).toDp() }
        } else 16.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 32.sp,
                    modifier = Modifier.padding(bottom = 16.dp).graphicsLayer { alpha = 1f - collapseProgress },
                )
                controls()
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
