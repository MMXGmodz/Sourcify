package com.metrolist.music.ui.player

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.R

internal fun coverLyricsText(raw: String?, position: Long, offset: Long): String? =
    PlayerLyrics(raw).cover(position + offset)

@Composable
internal fun CoverLyricsFrame(enabled: Boolean, modifier: Modifier = Modifier, lyrics: @Composable () -> Unit, artwork: @Composable () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { artwork() }
        AnimatedVisibility(enabled, enter = expandVertically(tween(280)) + fadeIn(tween(200)),
            exit = shrinkVertically(tween(280)) + fadeOut(tween(160))) {
            Box(Modifier.fillMaxWidth().height(80.dp).padding(start = 24.dp, end = 24.dp, top = 12.dp), contentAlignment = Alignment.TopStart) { lyrics() }
        }
    }
}

@Composable
internal fun CoverLyricsDisplay(timeline: PlayerLyrics, position: () -> Long, offset: Int, textColor: Color = Color.White) {
    val line by remember(timeline, position, offset) {
        derivedStateOf(structuralEqualityPolicy()) { timeline.cover(position() + offset) }
    }
    val text = line ?: when {
        timeline.entries.isEmpty() -> stringResource(R.string.lyrics_not_found)
        !timeline.synced -> stringResource(R.string.lyrics_unsynced)
        else -> ""
    }
    CoverLyricsText(text, textColor)
}

@Composable
internal fun CoverLyricsText(text: String, color: Color = Color.White) {
    AnimatedContent(text, transitionSpec = {
        (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 4 }) togetherWith
            (fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 4 })
    }, label = "coverLyricsLine") { line ->
        Text(line, color = color, fontFamily = PlayerLyricsFont, fontWeight = FontWeight.Bold,
            fontSize = 16.sp, lineHeight = 22.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
