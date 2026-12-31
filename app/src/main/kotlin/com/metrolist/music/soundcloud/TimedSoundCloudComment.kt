package com.metrolist.music.soundcloud

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.metrolist.music.R
import com.metrolist.music.utils.makeTimeString
import kotlin.math.sin

private val SoundCloudComment.displayMs get() = (body.length * 65L).coerceIn(3000L, 6000L)

internal class CommentTimeline(comments: List<SoundCloudComment>) {
    private val timed = comments.filter { it.timestampMs != null }.sortedBy { it.timestampMs }
        .distinctBy { it.timestampMs }

    fun at(position: Long): SoundCloudComment? {
        val result = timed.binarySearch { it.timestampMs!!.compareTo(position) }
        val index = if (result >= 0) result else -result - 2
        return timed.getOrNull(index)?.takeIf { position - it.timestampMs!! in 0L until it.displayMs }
    }
}

@Composable
internal fun TimedSoundCloudComment(id: String, position: () -> Long, compact: Boolean = false) = key(id) {
    val context = LocalContext.current
    val timeline by produceState<CommentTimeline?>(null, id) {
        try {
            value = CommentTimeline(SoundCloudRepository.get(context).comments(id).comments)
        } catch (_: SoundCloudException) {
            // The full comments card provides a retry action.
        }
    }
    TimedCommentOverlay(timeline, position, compact = compact)
}

private val bubbleShape = RoundedCornerShape(22.dp)
private val bubbleFill = Brush.linearGradient(listOf(Color(0xF53F2134), Color(0xF5181422), Color(0xF5141926)))
private val bubbleEdge = Brush.linearGradient(listOf(Color(0xFFFFA364), Color(0x66FF6191), Color(0x44B4ADFF)))
private val avatarFill = Brush.linearGradient(listOf(Color(0xFFC94316), Color(0xFF96266D)))
private val ring = Brush.sweepGradient(listOf(Color(0xFFFF7156), Color(0xFFFF4991), Color(0xFFFFAD42), Color(0xFFFF7156)))
private val peach = Color(0xFFFFB27F)

@Composable
internal fun TimedCommentOverlay(
    timeline: CommentTimeline?,
    position: () -> Long,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val current by remember(timeline, position) {
        derivedStateOf(structuralEqualityPolicy()) { timeline?.at(position()) }
    }
    AnimatedContent(
        targetState = current,
        modifier = modifier.widthIn(max = 400.dp),
        contentAlignment = Alignment.BottomCenter,
        contentKey = { it?.id },
        transitionSpec = {
            val enter = fadeIn(tween(160)) + slideInVertically(tween(260)) { it / 2 } +
                scaleIn(spring(dampingRatio = .65f, stiffness = 380f), initialScale = .84f,
                    transformOrigin = TransformOrigin(.12f, 1f))
            val exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { -it / 3 }
            (enter togetherWith exit).using(null)
        },
        label = "SoundCloud comment",
    ) { comment ->
        if (comment != null) {
            val name = comment.author?.name ?: stringResource(R.string.sc_title)
            Row(
                Modifier.shadow(if (compact) 2.dp else 8.dp, bubbleShape)
                    .background(bubbleFill, bubbleShape).border(1.dp, bubbleEdge, bubbleShape)
                    .padding(horizontal = if (compact) 6.dp else 12.dp, vertical = if (compact) 3.dp else 10.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CommentAvatar(comment, name, position, compact)
                if (compact) {
                    Text(name, color = peach, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 100.dp))
                    Text(comment.body, color = Color.White, fontSize = 13.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(end = 6.dp))
                } else {
                    Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(name, color = peach, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            CommentStamp(comment.timestampMs!!, position)
                        }
                        Text(comment.body, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp,
                            fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentAvatar(comment: SoundCloudComment, name: String, position: () -> Long, compact: Boolean) {
    Box(
        Modifier.size(if (compact) 26.dp else 46.dp).drawBehind {
            val stroke = if (compact) 1.5.dp.toPx() else 2.5.dp.toPx()
            val progress = ((position() - comment.timestampMs!!).toFloat() / comment.displayMs).coerceIn(0f, 1f)
            drawCircle(Color.White.copy(alpha = .16f), style = Stroke(stroke))
            drawArc(ring, -90f, 360f * (1f - progress), false, style = Stroke(stroke, cap = StrokeCap.Round))
        }.padding(if (compact) 2.dp else 4.dp).clip(CircleShape).background(avatarFill),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold,
            fontSize = if (compact) 12.sp else 18.sp)
        comment.author?.artwork?.let {
            AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun CommentStamp(timestamp: Long, position: () -> Long) {
    Row(
        Modifier.background(Color.White.copy(alpha = .08f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // Only redraw the accents on playback ticks. Pausing also freezes the waveform and ring.
        Canvas(Modifier.size(16.dp, 12.dp)) {
            val phase = (position() - timestamp) % 1000 * .006283185f
            repeat(5) { bar ->
                val x = (bar + .5f) * size.width / 5
                val h = size.height * (.26f + .16f * sin(phase + bar * 1.4f))
                drawLine(SoundCloudOrange, Offset(x, center.y - h), Offset(x, center.y + h), 1.8.dp.toPx(), StrokeCap.Round)
            }
        }
        Text(remember(timestamp) { makeTimeString(timestamp) }, color = Color.White, fontSize = 11.sp,
            lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
