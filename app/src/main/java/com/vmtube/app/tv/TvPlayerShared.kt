@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.vmtube.app.tv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.LyricsSyncType
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.SyncedLyrics
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.core.util.StoryboardFrameRef
import com.vmtube.app.core.util.StoryboardParser
import com.vmtube.app.core.util.StoryboardSpec
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.player.PlayerUiState
import com.vmtube.app.ui.theme.YouTubeRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private object StoryboardSheetBitmapCache {
    private val cache = LruCache<String, Bitmap>(8)

    fun get(url: String): Bitmap? = cache.get(url)

    fun put(url: String, bmp: Bitmap) {
        cache.put(url, bmp)
    }
}

@Composable
fun StoryboardTilePreview(
    frame: StoryboardFrameRef?,
    fallbackThumbnailUrl: String,
    timestampMs: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var sheetBitmap by remember(frame?.sheetUrl) {
        mutableStateOf(frame?.sheetUrl?.let { StoryboardSheetBitmapCache.get(it) })
    }

    LaunchedEffect(frame?.sheetUrl) {
        val url = frame?.sheetUrl ?: return@LaunchedEffect
        if (sheetBitmap != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val loader = SingletonImageLoader.get(context)
                val req = ImageRequest.Builder(context)
                    .data(url)
                    .allowHardware(false)
                    .build()
                val res = loader.execute(req)
                if (res is SuccessResult) {
                    res.image.toBitmap().also { StoryboardSheetBitmapCache.put(url, it) }
                } else null
            }.getOrNull()
        }
        if (loaded != null) {
            sheetBitmap = loaded
        }
    }

    Surface(
        color = Color.Black,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(2.dp, Color.White),
        shadowElevation = 10.dp,
        modifier = modifier.size(width = 200.dp, height = 112.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val bmp = sheetBitmap
            if (frame != null && bmp != null && frame.cols > 0 && frame.rows > 0) {
                val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cellW = (bmp.width / frame.cols).coerceAtLeast(1)
                    val cellH = (bmp.height / frame.rows).coerceAtLeast(1)
                    val srcX = (frame.col * cellW).coerceIn(0, (bmp.width - cellW).coerceAtLeast(0))
                    val srcY = (frame.row * cellH).coerceIn(0, (bmp.height - cellH).coerceAtLeast(0))
                    drawImage(
                        image = imgBmp,
                        srcOffset = IntOffset(srcX, srcY),
                        srcSize = IntSize(cellW, cellH),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                    )
                }
            } else {
                AsyncImage(
                    model = fallbackThumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
            ) {
                Text(
                    text = UrlParser.formatDuration(timestampMs / 1000L),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun TvInteractiveSeekbar(
    positionMs: Long,
    durationMs: Long,
    storyboardSpec: StoryboardSpec?,
    fallbackThumbnailUrl: String,
    showThumbnailPreview: Boolean,
    accentColor: Color,
    onInteraction: () -> Unit,
    onSeekCommitted: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var previewPosMs by remember { mutableLongStateOf(positionMs) }

    LaunchedEffect(positionMs, isScrubbing) {
        if (!isScrubbing) {
            previewPosMs = positionMs
        }
    }

    LaunchedEffect(isScrubbing, previewPosMs) {
        if (!isScrubbing) return@LaunchedEffect
        delay(650L)
        onSeekCommitted(previewPosMs)
        isScrubbing = false
    }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val displayPos = if (isScrubbing) previewPosMs else positionMs
    val fraction = (displayPos.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (showThumbnailPreview) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(118.dp)) {
                if (isFocused && durationMs > 0L) {
                    val frame = remember(storyboardSpec, displayPos, durationMs) {
                        StoryboardParser.resolveFrame(storyboardSpec, displayPos, durationMs)
                    }
                    val density = LocalDensity.current
                    val maxWPx = with(density) { maxWidth.toPx() }
                    val cardWPx = with(density) { 200.dp.toPx() }
                    val clampedX = ((maxWPx * fraction) - cardWPx / 2f)
                        .coerceIn(0f, (maxWPx - cardWPx).coerceAtLeast(0f))
                        .roundToInt()

                    StoryboardTilePreview(
                        frame = frame,
                        fallbackThumbnailUrl = fallbackThumbnailUrl,
                        timestampMs = displayPos,
                        modifier = Modifier.offset { IntOffset(clampedX, 0) }
                    )
                }
            }
        }

        Surface(
            color = Color.Transparent,
            shape = RoundedCornerShape(10.dp),
            border = if (isFocused) BorderStroke(2.dp, Color.White.copy(alpha = 0.85f)) else null,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { isFocused = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { ev ->
                    val native = ev.nativeKeyEvent
                    if (durationMs <= 0L) return@onPreviewKeyEvent false
                    val stepMs = 10_000L
                    when (native.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (native.action == KeyEvent.ACTION_DOWN) {
                                onInteraction()
                                isScrubbing = true
                                previewPosMs = (previewPosMs - stepMs).coerceIn(0L, durationMs)
                            }
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (native.action == KeyEvent.ACTION_DOWN) {
                                onInteraction()
                                isScrubbing = true
                                previewPosMs = (previewPosMs + stepMs).coerceIn(0L, durationMs)
                            }
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER -> {
                            if (isScrubbing && native.action == KeyEvent.ACTION_UP) {
                                onSeekCommitted(previewPosMs)
                                isScrubbing = false
                                true
                            } else {
                                false
                            }
                        }
                        else -> false
                    }
                }
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 12.dp)
            ) {
                val trackColor = Color.White.copy(alpha = 0.25f)
                val barHeight = if (isFocused) 8.dp else 5.dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barHeight)
                        .clip(CircleShape)
                        .background(trackColor)
                        .align(Alignment.CenterStart)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(barHeight)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                }
                val thumbSize = if (isFocused) 18.dp else 12.dp
                val density = LocalDensity.current
                val usablePx = with(density) { (maxWidth - thumbSize).coerceAtLeast(1.dp).toPx() }
                Box(
                    modifier = Modifier
                        .offset { IntOffset((usablePx * fraction).roundToInt(), 0) }
                        .size(thumbSize)
                        .clip(CircleShape)
                        .background(Color.White)
                        .align(Alignment.CenterStart)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = UrlParser.formatDuration(displayPos / 1000L),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White
            )
            Text(
                text = UrlParser.formatDuration(durationMs / 1000L),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.8f)
            )
        }
    }
}

@Composable
fun TvSponsorBlockPromptRow(
    state: PlayerUiState,
    onConfirmSkip: () -> Unit,
    onDismissPrompt: () -> Unit,
    onUndoSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val prompt = state.activeSponsorPrompt
    val skipped = state.lastSkippedSponsor

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (prompt != null) {
            TvFocusableButton(
                onClick = onConfirmSkip,
                containerColor = YouTubeRed,
                contentColor = Color.White
            ) {
                Text(strings.sponsorBlockSkipNowBtn(strings.sponsorCategoryLabel(prompt.category)), fontWeight = FontWeight.Bold)
            }
            TvFocusableButton(
                onClick = onDismissPrompt,
                containerColor = Color.Black.copy(alpha = 0.72f),
                contentColor = Color.White
            ) {
                Text(strings.sponsorBlockDismissPromptBtn)
            }
        } else if (skipped != null) {
            TvFocusableButton(
                onClick = onUndoSkip,
                containerColor = Color.Black.copy(alpha = 0.75f),
                contentColor = Color.White
            ) {
                Icon(Icons.AutoMirrored.Rounded.Undo, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "${strings.playerSponsorSkippedMsg(strings.sponsorCategoryLabel(skipped.category))} • ${strings.playerUndoSkipBtn}"
                )
            }
        }
    }
}

@Composable
fun TvSyncedLyricsStage(
    lyrics: SyncedLyrics?,
    isLoading: Boolean,
    positionMs: Long,
    showRomaji: Boolean,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val listState = rememberLazyListState()

    val currentIdx = remember(lyrics, positionMs) {
        val l = lyrics ?: return@remember -1
        if (l.lines.isEmpty() || l.syncType == LyricsSyncType.PLAIN) return@remember -1
        var active = -1
        for (i in l.lines.indices) {
            if (l.lines[i].startMs <= positionMs + 150L) active = i else break
        }
        active
    }

    LaunchedEffect(lyrics?.mediaId) {
        runCatching { listState.scrollToItem(0) }
    }

    LaunchedEffect(currentIdx, lyrics?.mediaId) {
        if (currentIdx >= 0 && lyrics?.syncType != LyricsSyncType.PLAIN) {
            runCatching { listState.animateScrollToItem((currentIdx - 2).coerceAtLeast(0)) }
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        when {
            isLoading && lyrics == null -> {
                Text(
                    text = strings.lyricsLoading,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.7f)
                )
            }
            lyrics == null || lyrics.lines.isEmpty() -> {
                Text(
                    text = strings.lyricsUnavailable,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
            else -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(vertical = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithVerticalFadeEdge()
                ) {
                    itemsIndexed(lyrics.lines) { idx, line ->
                        val isPlain = lyrics.syncType == LyricsSyncType.PLAIN
                        val isActive = isPlain || idx == currentIdx
                        val alpha = when {
                            isPlain -> 0.92f
                            isActive -> 1f
                            idx == currentIdx - 1 || idx == currentIdx + 1 -> 0.56f
                            else -> 0.34f
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = line.text,
                                style = if (isActive && !isPlain) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                                fontWeight = if (isActive && !isPlain) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = Color.White.copy(alpha = alpha),
                                textAlign = TextAlign.Start
                            )
                            if (showRomaji && !line.romaji.isNullOrBlank()) {
                                Text(
                                    text = line.romaji,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color.White.copy(alpha = (alpha * 0.8f).coerceAtMost(0.9f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.drawWithVerticalFadeEdge(): Modifier = this.graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.let { base ->
    base.then(
        Modifier.drawWithFadeOverlay()
    )
}

private fun Modifier.drawWithFadeOverlay(): Modifier = drawWithContent {
    drawContent()
    drawRect(
        brush = Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.10f to Color.Black,
            0.88f to Color.Black,
            1.0f to Color.Transparent
        ),
        blendMode = BlendMode.DstIn
    )
}

@Composable
fun TvPlaybackDiscoveryRows(
    queue: List<MediaItem>,
    queueIndex: Int,
    suggestions: List<MediaItem>,
    isSquareCards: Boolean,
    watchProgressMap: Map<String, VideoWatchProgress>,
    onPlayQueueIndex: (Int) -> Unit,
    onPlaySuggestion: (MediaItem) -> Unit,
    onLongPressItem: (MediaItem) -> Unit,
    onLoadMoreSuggestions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val suggRowState = rememberLazyListState()

    LaunchedEffect(suggRowState, suggestions.size) {
        snapshotFlow {
            val total = suggRowState.layoutInfo.totalItemsCount
            val last = suggRowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            total to last
        }
            .distinctUntilChanged()
            .collect { (total, last) ->
                if (total > 0 && last >= total - 3) {
                    onLoadMoreSuggestions()
                }
            }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        if (queue.size > 1) {
            Text(
                text = "${strings.tvQueueAndUpNextSection} (${queue.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            val startSlice = (queueIndex - 1).coerceAtLeast(0)
            val indexedQueue = remember(queue, queueIndex) {
                queue.mapIndexed { idx, item -> idx to item }.drop(startSlice).take(30)
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(indexedQueue, key = { (idx, it) -> "q_${idx}_${it.id}" }) { (idx, media) ->
                    TvMediaCard(
                        item = media,
                        watchProgress = watchProgressMap[media.id],
                        forceSquare = isSquareCards && !media.isPlaylist,
                        onClick = { onPlayQueueIndex(idx) },
                        onLongClick = { onLongPressItem(media) }
                    )
                }
            }
        }

        if (suggestions.isNotEmpty()) {
            Text(
                text = strings.tvRecommendationsSection,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            LazyRow(
                state = suggRowState,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(suggestions, key = { "s_${it.id}_${it.contentMode.name}" }) { media ->
                    TvMediaCard(
                        item = media,
                        watchProgress = watchProgressMap[media.id],
                        forceSquare = isSquareCards && !media.isPlaylist,
                        onClick = { onPlaySuggestion(media) },
                        onLongClick = { onLongPressItem(media) }
                    )
                }
            }
        }
    }
}
