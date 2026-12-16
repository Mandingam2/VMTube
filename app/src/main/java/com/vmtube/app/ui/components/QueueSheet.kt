@file:OptIn(ExperimentalMaterial3Api::class)

package com.vmtube.app.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.QueueOrigin
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.player.PlayerUiState

/**
 * Metrolist-inspired interactive queue sheet featuring a circular lock/unlock toggle,
 * container-level drag-and-drop handle reordering with continuous 60fps edge auto-scrolling,
 * active track pill highlight, and bottom shuffle/repeat/dismiss controls.
 */
@Composable
fun QueueBottomSheet(
    state: PlayerUiState,
    onDismiss: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onToggleQueueLock: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val strings = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Container-level drag state: survives scrolling & recycling across the entire queue
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragStartY by remember { mutableFloatStateOf(0f) }
    var pointerY by remember { mutableFloatStateOf(0f) }
    var fingerOffsetInItem by remember { mutableFloatStateOf(0f) }
    var draggingItemHeight by remember { mutableFloatStateOf(0f) }
    var pendingSwapToIndex by remember { mutableIntStateOf(-1) }

    // Stable keys per queue entry (does NOT include list position)
    val stableKeys = remember(state.queue) {
        val counts = hashMapOf<String, Int>()
        state.queue.map { item ->
            val occ = counts.getOrDefault(item.id, 0)
            counts[item.id] = occ + 1
            "${item.id}#$occ"
        }
    }

    val latestStableKeys by rememberUpdatedState(stableKeys)
    val latestOnMove by rememberUpdatedState(onMoveQueueItem)
    val latestLocked by rememberUpdatedState(state.isQueueLocked)

    val handleHitWidthPx = with(density) { 64.dp.toPx() }
    val edgeScrollZonePx = with(density) { 56.dp.toPx() }
    val dragActivationSlopPx = with(density) { 12.dp.toPx() }
    val minScrollPxPerSec = with(density) { 120.dp.toPx() }
    val maxScrollPxPerSec = with(density) { 420.dp.toPx() }

    fun moveItemPreservingAnchor(from: Int, to: Int) {
        val firstIdx = listState.firstVisibleItemIndex
        val firstOff = listState.firstVisibleItemScrollOffset
        latestOnMove(from, to)
        if (from == firstIdx || to == firstIdx) {
            listState.requestScrollToItem(firstIdx, firstOff)
        }
    }

    fun performSwapIfNeeded() {
        val activeKey = draggingKey ?: return
        val liveIdx = latestStableKeys.indexOf(activeKey)
        if (liveIdx < 0) return

        val layoutInfo = listState.layoutInfo
        val visible = layoutInfo.visibleItemsInfo
        if (visible.isEmpty()) return

        val currentInfo = visible.firstOrNull { it.key == activeKey }
        if (pendingSwapToIndex >= 0) {
            if (currentInfo != null && currentInfo.index == pendingSwapToIndex && liveIdx == pendingSwapToIndex) {
                pendingSwapToIndex = -1
            } else if (currentInfo == null && liveIdx == pendingSwapToIndex) {
                pendingSwapToIndex = -1
            } else {
                // Wait for layout pass to finish reflecting the last swap
                return
            }
        }

        // If fast scrolling pushed the dragged slot just outside visibleItemsInfo, pull it right back into view
        if (currentInfo == null) {
            val firstVis = visible.first().index
            val lastVis = visible.last().index
            val recoveryTarget = when {
                liveIdx < firstVis -> firstVis
                liveIdx > lastVis -> lastVis
                else -> -1
            }
            if (recoveryTarget >= 0 && recoveryTarget != liveIdx && recoveryTarget in latestStableKeys.indices) {
                pendingSwapToIndex = recoveryTarget
                moveItemPreservingAnchor(liveIdx, recoveryTarget)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            return
        }

        // Only swap once LazyColumn layout index matches state index
        if (currentInfo.index != liveIdx) return

        val itemH = draggingItemHeight.takeIf { it > 0f } ?: currentInfo.size.toFloat()
        val contentTopOffset = -layoutInfo.viewportStartOffset.toFloat()
        val viewportH = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)
            .toFloat()
            .coerceAtLeast(itemH)
        val desiredTopInContainer = (pointerY - fingerOffsetInItem)
            .coerceIn(0f, (viewportH - itemH).coerceAtLeast(0f))
        val desiredTopInContent = desiredTopInContainer - contentTopOffset
        val draggedCenterY = desiredTopInContent + itemH / 2f

        val nextInfo = visible.firstOrNull { it.index == liveIdx + 1 }
        if (nextInfo != null && draggedCenterY > nextInfo.offset + nextInfo.size / 2f) {
            val to = liveIdx + 1
            pendingSwapToIndex = to
            moveItemPreservingAnchor(liveIdx, to)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            return
        }

        val prevInfo = visible.firstOrNull { it.index == liveIdx - 1 }
        if (prevInfo != null && draggedCenterY < prevInfo.offset + prevInfo.size / 2f) {
            val to = liveIdx - 1
            pendingSwapToIndex = to
            moveItemPreservingAnchor(liveIdx, to)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    // Continuous time-based auto-scroll loop while dragging toward top/bottom edges
    LaunchedEffect(draggingKey) {
        if (draggingKey == null) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (draggingKey != null) {
            withFrameNanos { frameNanos ->
                val dtSec = if (lastFrameNanos == 0L) {
                    lastFrameNanos = frameNanos
                    0f
                } else {
                    val delta = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    lastFrameNanos = frameNanos
                    delta
                }

                val layoutInfo = listState.layoutInfo
                val viewportH = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).toFloat()
                if (dtSec > 0f && viewportH > 0f) {
                    val scrollDelta = when {
                        pointerY > dragStartY + dragActivationSlopPx &&
                            pointerY > viewportH - edgeScrollZonePx &&
                            listState.canScrollForward -> {
                            val intensity = ((pointerY - (viewportH - edgeScrollZonePx)) / edgeScrollZonePx)
                                .coerceIn(0f, 1f)
                            (minScrollPxPerSec + (maxScrollPxPerSec - minScrollPxPerSec) * intensity) * dtSec
                        }
                        pointerY < dragStartY - dragActivationSlopPx &&
                            pointerY < edgeScrollZonePx &&
                            listState.canScrollBackward -> {
                            val intensity = ((edgeScrollZonePx - pointerY) / edgeScrollZonePx)
                                .coerceIn(0f, 1f)
                            -(minScrollPxPerSec + (maxScrollPxPerSec - minScrollPxPerSec) * intensity) * dtSec
                        }
                        else -> 0f
                    }
                    if (scrollDelta != 0f) {
                        listState.dispatchRawDelta(scrollDelta)
                    }
                }
                performSwapIfNeeded()
            }
        }
    }

    LaunchedEffect(state.queueIndex) {
        if (state.queueIndex in state.queue.indices && draggingKey == null) {
            listState.scrollToItem((state.queueIndex - 1).coerceAtLeast(0))
        }
    }

    val totalSeconds = remember(state.queue) {
        state.queue.mapNotNull { it.durationSeconds }.sum()
    }
    val subtitleMeta = remember(state.queue.size, totalSeconds) {
        val countTxt = strings.trackCountFormat(state.queue.size)
        if (totalSeconds > 0L) "$countTxt • ${UrlParser.formatDuration(totalSeconds)}" else countTxt
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp)
        ) {
            // Metrolist-style Header: Title + total count/duration on left, circular Lock button on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.playerUpNextTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitleMeta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (state.isQueueLocked) strings.queueLockedHint else strings.queueUnlockedHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                    )
                }

                Spacer(Modifier.width(10.dp))

                FilledIconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleQueueLock()
                    },
                    modifier = Modifier.size(46.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (state.isQueueLocked) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = if (state.isQueueLocked) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    )
                ) {
                    Icon(
                        imageVector = if (state.isQueueLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = if (state.isQueueLocked) strings.queueLockedLabel else strings.queueUnlockedLabel
                    )
                }
            }

            // Autoplay continuation toggle pill (YouTube Music & Video recommendations)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (state.autoplayEnabled) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onToggleAutoplay)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (state.autoplayEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = strings.queueAutoplayLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = strings.queueAutoplayHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Switch(
                        checked = state.autoplayEnabled,
                        onCheckedChange = { onToggleAutoplay() }
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // Smooth continuous drag-and-drop reorderable list (pointer tracked on container)
            LazyColumn(
                state = listState,
                userScrollEnabled = draggingKey == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(430.dp)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (latestLocked || down.position.x > handleHitWidthPx) {
                                return@awaitEachGesture
                            }

                            val layoutInfo = listState.layoutInfo
                            val contentTopOffset = -layoutInfo.viewportStartOffset.toFloat()
                            val hitItem = layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                val topInContainer = info.offset + contentTopOffset
                                down.position.y >= topInContainer && down.position.y <= topInContainer + info.size
                            } ?: return@awaitEachGesture

                            val hitKey = latestStableKeys.getOrNull(hitItem.index) ?: return@awaitEachGesture
                            down.consume()

                            draggingKey = hitKey
                            draggingItemHeight = hitItem.size.toFloat()
                            val hitTopInContainer = hitItem.offset + contentTopOffset
                            fingerOffsetInItem = (down.position.y - hitTopInContainer).coerceIn(0f, hitItem.size.toFloat())
                            dragStartY = down.position.y
                            pointerY = down.position.y
                            pendingSwapToIndex = -1
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null || !change.pressed) {
                                        break
                                    }
                                    change.consume()
                                    val vpH = (listState.layoutInfo.viewportEndOffset -
                                        listState.layoutInfo.viewportStartOffset).toFloat()
                                    pointerY = if (vpH > 0f) {
                                        change.position.y.coerceIn(0f, vpH)
                                    } else {
                                        change.position.y
                                    }
                                    performSwapIfNeeded()
                                }
                            } finally {
                                draggingKey = null
                                pendingSwapToIndex = -1
                            }
                        }
                    },
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(state.queue, key = { idx, _ -> stableKeys[idx] }) { index, qItem ->
                    val itemKey = stableKeys[index]
                    val isCurrent = index == state.queueIndex
                    val isDragging = itemKey == draggingKey
                    val itemOrigin = state.queueOrigins.getOrElse(index) { QueueOrigin.CONTEXT }
                    val scale by animateFloatAsState(if (isDragging) 1.03f else 1f, label = "qScale")
                    val elevation by animateDpAsState(if (isDragging) 10.dp else 0.dp, label = "qElev")

                    val containerColor = when {
                        isDragging -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
                        isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        else -> Color.Transparent
                    }

                    Surface(
                        color = containerColor,
                        shape = RoundedCornerShape(18.dp),
                        shadowElevation = elevation,
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 2f else 0f)
                            .graphicsLayer {
                                if (isDragging) {
                                    val layoutInfo = listState.layoutInfo
                                    val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == itemKey }
                                    if (itemInfo != null) {
                                        val contentTopOffset = -layoutInfo.viewportStartOffset.toFloat()
                                        val viewportH = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)
                                            .toFloat()
                                            .coerceAtLeast(itemInfo.size.toFloat())
                                        val desiredTopInContainer = (pointerY - fingerOffsetInItem)
                                            .coerceIn(0f, (viewportH - itemInfo.size).coerceAtLeast(0f))
                                        val desiredTopInContent = desiredTopInContainer - contentTopOffset
                                        translationY = desiredTopInContent - itemInfo.offset.toFloat()
                                    }
                                    scaleX = scale
                                    scaleY = scale
                                }
                            }
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(enabled = draggingKey == null) {
                                onDismiss()
                                onPlayQueueIndex(index)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!state.isQueueLocked) {
                                Box(
                                    modifier = Modifier.size(34.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragIndicator,
                                        contentDescription = null,
                                        tint = if (isCurrent || isDragging) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                            }

                            AsyncImage(
                                model = qItem.thumbnailUrl,
                                contentDescription = qItem.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )

                            Spacer(Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = qItem.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = listOfNotNull(
                                    qItem.author.takeIf { it.isNotBlank() },
                                    qItem.durationText.takeIf { it.isNotBlank() }
                                        ?: qItem.durationSeconds?.let { UrlParser.formatDuration(it) }
                                ).joinToString(" • ")
                                if (sub.isNotBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (itemOrigin == QueueOrigin.AUTOPLAY) {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = strings.queueAutoAddedBadge,
                                                tint = if (isCurrent) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                                },
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isCurrent) {
                                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (itemOrigin == QueueOrigin.USER_QUEUED) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    modifier = Modifier.padding(start = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAddCheck,
                                        contentDescription = strings.queueUserAddedBadge,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                            .size(16.dp)
                                    )
                                }
                            }

                            if (state.isQueueLocked) {
                                IconButton(
                                    onClick = {
                                        onDismiss()
                                        onAddToPlaylist(qItem)
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                        contentDescription = strings.addToPlaylistTitle,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            } else if (state.queue.size > 1) {
                                IconButton(
                                    onClick = { onRemoveQueueItem(index) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = strings.queueRemoveItemDesc,
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                if (state.isLoadingAutoplay) {
                    item(key = "autoplay_loading_footer") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = strings.queueLoadingAutoplay,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Metrolist-style floating bottom control bar (Shuffle / Repeat / Dismiss)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onToggleShuffle) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = null,
                                tint = if (state.shuffleEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        IconButton(onClick = onCycleRepeat) {
                            Icon(
                                imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) {
                                    Icons.Rounded.RepeatOne
                                } else {
                                    Icons.Rounded.Repeat
                                },
                                contentDescription = null,
                                tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.width(12.dp))

                FilledTonalIconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
                }
            }
        }
    }
}
