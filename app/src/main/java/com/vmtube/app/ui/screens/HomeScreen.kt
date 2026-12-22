@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.vmtube.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vmtube.app.R
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.FeedShelf
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.model.RecommendationMode
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.ui.components.ContentModeToggle
import com.vmtube.app.ui.components.LazyListInfiniteScrollHandler
import com.vmtube.app.ui.components.LoadMoreFooterRow
import com.vmtube.app.ui.components.MediaCompactRow
import com.vmtube.app.ui.components.MediaMusicSquareCard
import com.vmtube.app.ui.components.MediaVideoCard
import com.vmtube.app.ui.components.rememberUiWindowMetrics
import com.vmtube.app.ui.theme.SuccessGreen

@Composable
fun HomeScreen(
    contentMode: ContentMode,
    shelves: List<FeedShelf>,
    isLoading: Boolean,
    isManualRefreshing: Boolean = false,
    errorMessage: String?,
    isSignedIn: Boolean,
    accountName: String?,
    recommendationMode: RecommendationMode,
    isOfflineFallback: Boolean,
    isPrivateBrowsing: Boolean = false,
    isLoadingMore: Boolean = false,
    canLoadMore: Boolean = false,
    isCastConnected: Boolean = false,
    downloadedMap: Map<String, DownloadedMedia>,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onContentModeChange: (ContentMode) -> Unit,
    onTogglePrivateBrowsing: () -> Unit = {},
    onRecommendationModeChange: (RecommendationMode) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit = {},
    onOpenSearch: () -> Unit,
    onOpenCastSheet: () -> Unit = {},
    onOpenGoogleSignIn: () -> Unit,
    onPlayItem: (MediaItem, PlaybackMode?, List<MediaItem>) -> Unit,
    onOpenPlaylist: (MediaItem) -> Unit,
    onDownloadItem: (MediaItem) -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit,
    onOpenActions: (MediaItem) -> Unit,
    onSwipeToQueue: (MediaItem) -> Unit
) {
    val strings = LocalAppStrings.current
    val metrics = rememberUiWindowMetrics()
    val topBtnSize = if (metrics.isCompactWidth) 30.dp else 34.dp
    val topIconSize = if (metrics.isCompactWidth) 18.dp else 19.dp

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompactWidth) 4.dp else 6.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_logo_foreground),
                        contentDescription = strings.appName,
                        modifier = Modifier.size(if (metrics.isCompactWidth) 24.dp else 26.dp)
                    )
                    if (!metrics.isUltraCompactWidth) {
                        Text(
                            text = strings.appName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            actions = {
                ContentModeToggle(
                    mode = contentMode,
                    onModeChange = onContentModeChange,
                    compact = true
                )
                Spacer(Modifier.width(2.dp))
                IconButton(
                    onClick = onTogglePrivateBrowsing,
                    modifier = Modifier.size(topBtnSize)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = strings.privateBrowsingLabel,
                        tint = if (isPrivateBrowsing) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(topIconSize)
                    )
                }
                IconButton(
                    onClick = onOpenCastSheet,
                    modifier = Modifier.size(topBtnSize)
                ) {
                    Icon(
                        imageVector = if (isCastConnected) {
                            Icons.Rounded.CastConnected
                        } else {
                            Icons.Rounded.Cast
                        },
                        contentDescription = strings.castBtnDesc,
                        tint = if (isCastConnected) {
                            SuccessGreen
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(topIconSize)
                    )
                }
                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier.size(topBtnSize)
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = strings.navSearch,
                        modifier = Modifier.size(if (metrics.isCompactWidth) 19.dp else 20.dp)
                    )
                }
                Spacer(Modifier.width(2.dp))
            }
        )

        if (isPrivateBrowsing) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.78f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.privateBrowsingBannerTitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = strings.privateBrowsingBannerSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    TextButton(onClick = onTogglePrivateBrowsing) {
                        Text(strings.privateBrowsingExitBtn)
                    }
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = isManualRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            AnimatedContent(
                targetState = contentMode,
                transitionSpec = {
                    val forward = targetState == ContentMode.YOUTUBE_MUSIC
                    (slideInHorizontally(tween(240)) { width ->
                        val shift = (width * 0.08f).roundToInt()
                        if (forward) shift else -shift
                    } + fadeIn(tween(240))) togetherWith (slideOutHorizontally(tween(180)) { width ->
                        val shift = (width * 0.08f).roundToInt()
                        if (forward) -shift else shift
                    } + fadeOut(tween(180)))
                },
                label = "homeContentModeTransition",
                modifier = Modifier.fillMaxSize()
            ) { animatedMode ->
                when {
                    isLoading && shelves.isEmpty() -> {
                        HomeLoadingSkeleton(
                            contentMode = animatedMode,
                            bottomPadding = bottomPadding
                        )
                    }
                    errorMessage != null && shelves.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(strings.homeEmptyTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = errorMessage.ifBlank { strings.homeEmptyBody },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(onClick = onRefresh) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.retryBtn)
                                }
                            }
                        }
                    }
                    else -> {
                        val listState = rememberLazyListState()
                        LazyListInfiniteScrollHandler(
                            listState = listState,
                            canLoadMore = canLoadMore,
                            isLoadingMore = isLoadingMore,
                            bufferItems = 3,
                            onLoadMore = onLoadMore
                        )
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                end = 14.dp,
                                top = 6.dp,
                                bottom = bottomPadding + 16.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Header + Google Account status banner
                            item(key = "home_header") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = strings.homeRecommendedTitle,
                                                style = MaterialTheme.typography.headlineSmall
                                            )
                                            Text(
                                                text = if (animatedMode == ContentMode.YOUTUBE_MUSIC) {
                                                    strings.homeRecommendedSubMusic
                                                } else {
                                                    strings.homeRecommendedSubYouTube
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = onRefresh) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = strings.refreshBtn)
                                        }
                                    }

                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = when {
                                                        isOfflineFallback -> Icons.Rounded.CloudOff
                                                        isSignedIn -> Icons.Rounded.CloudDone
                                                        else -> Icons.Rounded.AccountCircle
                                                    },
                                                    contentDescription = null,
                                                    tint = when {
                                                        isOfflineFallback -> MaterialTheme.colorScheme.tertiary
                                                        isSignedIn -> SuccessGreen
                                                        else -> MaterialTheme.colorScheme.primary
                                                    },
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = when {
                                                        isOfflineFallback -> strings.homeOfflineBanner
                                                        isSignedIn -> "${strings.homeSignedInBanner} (${accountName.orEmpty()})"
                                                        else -> strings.homeLocalBanner
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (!isSignedIn && !isOfflineFallback) {
                                                TextButton(onClick = onOpenGoogleSignIn) {
                                                    Text(strings.googleSignInBtn)
                                                }
                                            }
                                        }
                                    }

                                    // Quick Online / Local-Offline / Both recommendation switcher
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(
                                            RecommendationMode.BOTH to strings.recoModeBoth,
                                            RecommendationMode.ONLINE_GOOGLE to strings.recoModeOnline,
                                            RecommendationMode.LOCAL_OFFLINE to strings.recoModeLocal
                                        ).forEach { (rMode, lbl) ->
                                            FilterChip(
                                                selected = recommendationMode == rMode,
                                                onClick = { onRecommendationModeChange(rMode) },
                                                label = {
                                                    Text(
                                                        text = lbl,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            shelves.forEachIndexed { shelfIndex, shelf ->
                                if (shelf.title.isNotBlank()) {
                                    item(key = "title_${shelfIndex}_${shelf.id}") {
                                        Text(
                                            text = shelf.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                }

                                if (shelf.isHorizontal) {
                                    item(key = "row_${shelfIndex}_${shelf.id}") {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(shelf.items, key = { "${shelfIndex}_${shelf.id}_${it.id}" }) { media ->
                                                if (animatedMode == ContentMode.YOUTUBE_MUSIC) {
                                                    MediaMusicSquareCard(
                                                        item = media,
                                                        downloaded = downloadedMap[media.id],
                                                        onPlay = { clicked, mode ->
                                                            if (UrlParser.isPlaylistMediaItem(clicked)) onOpenPlaylist(clicked)
                                                            else onPlayItem(clicked, mode, shelf.items.filterNot { UrlParser.isPlaylistMediaItem(it) })
                                                        },
                                                        onDownload = onDownloadItem,
                                                        onLongPress = onOpenActions
                                                    )
                                                } else {
                                                    Box(modifier = Modifier.width(276.dp)) {
                                                        MediaVideoCard(
                                                            item = media,
                                                            downloaded = downloadedMap[media.id],
                                                            onPlay = { clicked, mode ->
                                                                if (UrlParser.isPlaylistMediaItem(clicked)) onOpenPlaylist(clicked)
                                                                else onPlayItem(clicked, mode, shelf.items.filterNot { UrlParser.isPlaylistMediaItem(it) })
                                                            },
                                                            onDownload = onDownloadItem,
                                                            onAddToPlaylist = onAddToPlaylist,
                                                            onLongPress = onOpenActions
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    items(
                                        items = shelf.items,
                                        key = { "${shelfIndex}_${shelf.id}_${it.id}" }
                                    ) { media ->
                                        if (animatedMode == ContentMode.YOUTUBE_MUSIC) {
                                            MediaCompactRow(
                                                item = media,
                                                downloaded = downloadedMap[media.id],
                                                onPlay = { clicked, mode ->
                                                    if (UrlParser.isPlaylistMediaItem(clicked)) onOpenPlaylist(clicked)
                                                    else onPlayItem(clicked, mode ?: PlaybackMode.AUDIO, shelf.items.filterNot { UrlParser.isPlaylistMediaItem(it) })
                                                },
                                                onDownload = onDownloadItem,
                                                onAddToPlaylist = onAddToPlaylist,
                                                onLongPress = onOpenActions,
                                                onSwipeToQueue = onSwipeToQueue
                                            )
                                        } else {
                                            MediaVideoCard(
                                                item = media,
                                                downloaded = downloadedMap[media.id],
                                                onPlay = { clicked, mode ->
                                                    if (UrlParser.isPlaylistMediaItem(clicked)) onOpenPlaylist(clicked)
                                                    else onPlayItem(clicked, mode, shelf.items.filterNot { UrlParser.isPlaylistMediaItem(it) })
                                                },
                                                onDownload = onDownloadItem,
                                                onAddToPlaylist = onAddToPlaylist,
                                                onLongPress = onOpenActions,
                                                onSwipeToQueue = onSwipeToQueue
                                            )
                                        }
                                    }
                                }
                            }
                            if (isLoadingMore) {
                                item(key = "home_load_more") {
                                    LoadMoreFooterRow(isLoadingMore = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeLoadingSkeleton(
    contentMode: ContentMode,
    bottomPadding: androidx.compose.ui.unit.Dp
) {
    val transition = rememberInfiniteTransition(label = "home_skeleton")
    val pulseAlpha = transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "home_skeleton_alpha"
    )
    val placeholderColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = pulseAlpha.value)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = false,
        contentPadding = PaddingValues(
            start = 14.dp,
            end = 14.dp,
            top = 12.dp,
            bottom = bottomPadding + 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "sk_banner") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .height(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(placeholderColor)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(placeholderColor)
                )
            }
        }
        if (contentMode == ContentMode.YOUTUBE_MUSIC) {
            items(2, key = { "sk_ytm_row_$it" }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .width(150.dp)
                            .height(20.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(placeholderColor)
                    )
                    LazyRow(
                        userScrollEnabled = false,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(4) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(144.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(placeholderColor)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(120.dp)
                                        .height(14.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(placeholderColor)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            items(3, key = { "sk_yt_card_$it" }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(placeholderColor)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .height(16.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(placeholderColor)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(placeholderColor)
                    )
                }
            }
        }
    }
}
