package com.vmtube.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.util.PlayerGestureMath
import com.vmtube.app.player.PlayerUiState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class MiniDragAxis {
    NONE,
    HORIZONTAL,
    VERTICAL
}

private data class MiniTrackVisual(
    val item: MediaItem,
    val thumbUrl: String,
    val playbackMode: PlaybackMode,
    val isOffline: Boolean
)

@Composable
fun MiniPlayerBar(
    state: PlayerUiState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit = {},
    onClose: () -> Unit,
    onVerticalDragDelta: (Float) -> Unit = {},
    onVerticalDragEnd: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val item = state.currentItem ?: return
    val strings = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val metrics = rememberUiWindowMetrics()

    val dragOffsetX = remember { Animatable(0f) }
    var barWidthPx by remember { mutableFloatStateOf(0f) }

    val canSkipNext = state.queue.isNotEmpty() && (
        (state.shuffleEnabled && state.queue.size > 1) ||
            state.queueIndex + 1 < state.queue.size ||
            state.repeatMode == Player.REPEAT_MODE_ALL
        )
    val canSkipPrevious = state.queue.isNotEmpty()

    val latestCanNext by rememberUpdatedState(canSkipNext)
    val latestCanPrev by rememberUpdatedState(canSkipPrevious)
    val latestOnExpand by rememberUpdatedState(onExpand)
    val latestOnNext by rememberUpdatedState(onNext)
    val latestOnPrev by rememberUpdatedState(onPrevious)
    val latestOnVertDelta by rememberUpdatedState(onVerticalDragDelta)
    val latestOnVertEnd by rememberUpdatedState(onVerticalDragEnd)
    val latestDirection by rememberUpdatedState(state.trackTransitionDirection)

    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val thresholdPx = PlayerGestureMath.computeHorizontalThresholdPx(barWidthPx)
    val curOffset = dragOffsetX.value
    val isHorizontalArmed = PlayerGestureMath.evaluateHorizontalSkipRelease(
        offsetX = curOffset,
        containerWidthPx = barWidthPx,
        canSkipNext = canSkipNext,
        canSkipPrevious = canSkipPrevious
    ) != 0

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .onSizeChanged { barWidthPx = it.width.toFloat() }
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(touchSlop) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    var totalDx = 0f
                    var totalDy = 0f
                    var lastClampedDx = 0f
                    var axis = MiniDragAxis.NONE
                    var crossedThreshold = false
                    var lastUpConsumed = false
                    var releasedCleanly = false
                    var verticalEnded = false

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val active = event.changes.filter { it.pressed }
                            if (active.isEmpty()) {
                                releasedCleanly = event.changes.any { it.changedToUpIgnoreConsumed() }
                                lastUpConsumed = event.changes.any { it.isConsumed }
                                break
                            }

                            val change = active.firstOrNull { it.id == down.id } ?: active.first()
                            val delta = change.position - change.previousPosition
                            totalDx += delta.x
                            totalDy += delta.y

                            if (axis == MiniDragAxis.NONE && !change.isConsumed) {
                                when {
                                    abs(totalDx) > touchSlop && abs(totalDx) >= abs(totalDy) * 1.15f -> {
                                        axis = MiniDragAxis.HORIZONTAL
                                    }
                                    totalDy < -touchSlop && abs(totalDy) > abs(totalDx) * 1.15f -> {
                                        axis = MiniDragAxis.VERTICAL
                                    }
                                }
                            }

                            when (axis) {
                                MiniDragAxis.HORIZONTAL -> {
                                    change.consume()
                                    val maxDrag = (barWidthPx * 0.42f).coerceAtLeast(180f)
                                    val clamped = PlayerGestureMath.applyHorizontalRubberBand(
                                        rawOffsetX = totalDx,
                                        canSkipNext = latestCanNext,
                                        canSkipPrevious = latestCanPrev,
                                        maxDragPx = maxDrag
                                    )
                                    lastClampedDx = clamped
                                    scope.launch { dragOffsetX.snapTo(clamped) }

                                    val armedNow = PlayerGestureMath.evaluateHorizontalSkipRelease(
                                        offsetX = clamped,
                                        containerWidthPx = barWidthPx,
                                        canSkipNext = latestCanNext,
                                        canSkipPrevious = latestCanPrev
                                    ) != 0
                                    if (armedNow && !crossedThreshold) {
                                        crossedThreshold = true
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (!armedNow) {
                                        crossedThreshold = false
                                    }
                                }
                                MiniDragAxis.VERTICAL -> {
                                    change.consume()
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    if (delta.y != 0f) {
                                        latestOnVertDelta(delta.y)
                                    }
                                }
                                MiniDragAxis.NONE -> Unit
                            }
                        }

                        when (axis) {
                            MiniDragAxis.HORIZONTAL -> {
                                val finalAction = if (releasedCleanly) {
                                    PlayerGestureMath.evaluateHorizontalSkipRelease(
                                        offsetX = lastClampedDx,
                                        containerWidthPx = barWidthPx,
                                        canSkipNext = latestCanNext,
                                        canSkipPrevious = latestCanPrev
                                    )
                                } else 0

                                if (finalAction > 0) {
                                    scope.launch { dragOffsetX.snapTo(0f) }
                                    latestOnNext()
                                } else if (finalAction < 0) {
                                    scope.launch { dragOffsetX.snapTo(0f) }
                                    latestOnPrev()
                                } else {
                                    scope.launch {
                                        dragOffsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 450f)
                                        )
                                    }
                                }
                            }
                            MiniDragAxis.VERTICAL -> {
                                val vy = velocityTracker.calculateVelocity().y
                                verticalEnded = true
                                latestOnVertEnd(vy)
                            }
                            MiniDragAxis.NONE -> {
                                if (releasedCleanly && !lastUpConsumed) {
                                    latestOnExpand()
                                }
                            }
                        }
                    } finally {
                        if (axis == MiniDragAxis.VERTICAL && !verticalEnded) {
                            latestOnVertEnd(0f)
                        }
                    }
                }
            },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp
    ) {
        Column {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (metrics.isCompactWidth) 8.dp else 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    // Peek indicators confined to the track info slot (never overlapping action buttons)
                    if (curOffset > 8f && canSkipPrevious) {
                        val fraction = (curOffset / thresholdPx).coerceIn(0f, 1f)
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = null,
                            tint = if (isHorizontalArmed) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 6.dp)
                                .size(24.dp)
                                .alpha(fraction)
                        )
                    } else if (curOffset < -8f && canSkipNext) {
                        val fraction = (-curOffset / thresholdPx).coerceIn(0f, 1f)
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = null,
                            tint = if (isHorizontalArmed) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 6.dp)
                                .size(24.dp)
                                .alpha(fraction)
                        )
                    }

                    AnimatedContent(
                        targetState = MiniTrackVisual(
                            item = item,
                            thumbUrl = state.displayThumbnailUrl.ifBlank { item.thumbnailUrl },
                            playbackMode = state.playbackMode,
                            isOffline = state.isOffline
                        ),
                        contentKey = { it.item.id },
                        transitionSpec = {
                            val dir = if (latestDirection >= 0) 1 else -1
                            (slideInHorizontally(tween(240)) { w -> (w * 0.45f * dir).roundToInt() } +
                                fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(200)) { w -> -(w * 0.45f * dir).roundToInt() } +
                                    fadeOut(tween(170)))
                        },
                        label = "miniTrackContentSlide",
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(curOffset.roundToInt(), 0) }
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                    ) { visual ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = visual.thumbUrl,
                                    contentDescription = visual.item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize()
                                )
                            }

                            Spacer(Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = visual.item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (visual.playbackMode == PlaybackMode.AUDIO) {
                                            Icons.Rounded.Audiotrack
                                        } else {
                                            Icons.Rounded.Videocam
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    val modeLabel = if (visual.playbackMode == PlaybackMode.AUDIO) {
                                        strings.playerAudioMode
                                    } else {
                                        strings.playerVideoMode
                                    }
                                    val sub = buildString {
                                        append(modeLabel)
                                        if (visual.isOffline) append(" • ${strings.playerOfflineBadge}")
                                        if (visual.item.author.isNotBlank()) append(" • ${visual.item.author}")
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                val actionBtnModifier = if (metrics.isCompactWidth) Modifier.size(40.dp) else Modifier
                if (state.isLoadingStream || state.isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(horizontal = if (metrics.isCompactWidth) 8.dp else 10.dp)
                            .size(22.dp),
                        strokeWidth = 2.5.dp
                    )
                } else {
                    IconButton(onClick = onTogglePlayPause, modifier = actionBtnModifier) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null
                        )
                    }
                }

                if (state.queue.size > 1) {
                    IconButton(onClick = onNext, modifier = actionBtnModifier) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = null)
                    }
                }

                IconButton(onClick = onClose, modifier = actionBtnModifier) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
