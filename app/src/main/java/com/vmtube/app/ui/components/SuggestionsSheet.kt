@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.vmtube.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.LikeRating
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.QueueOrigin
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.player.PlayerUiState

@Composable
fun SuggestionsBottomSheet(
    state: PlayerUiState,
    showCurrentQuickActions: Boolean,
    onDismiss: () -> Unit,
    onPlaySuggestion: (MediaItem) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onPlayNext: (MediaItem) -> Unit,
    onAddToQueue: (MediaItem) -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit,
    onRateVideo: (LikeRating) -> Unit,
    onMoreActions: (MediaItem) -> Unit,
    onRefreshSuggestions: () -> Unit,
    onLoadMoreSuggestions: () -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentItem = state.currentItem
    val upNextIndex = state.queueIndex + 1
    val upNextItem = state.queue.getOrNull(upNextIndex)
    val upNextOrigin = state.queueOrigins.getOrElse(upNextIndex) { QueueOrigin.CONTEXT }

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
                .padding(horizontal = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = strings.suggestionsTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefreshSuggestions) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = strings.suggestionsRefreshDesc
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null
                        )
                    }
                }
            }

            // Optional current track quick actions (Like / Dislike / Add to Playlist)
            if (showCurrentQuickActions && currentItem != null && !currentItem.isPlaylist) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val isLiked = state.likeRating == LikeRating.LIKE
                    val isDisliked = state.likeRating == LikeRating.DISLIKE
                    FilterChip(
                        selected = isLiked,
                        enabled = !state.isUpdatingLike,
                        onClick = { onRateVideo(LikeRating.LIKE) },
                        label = { Text(strings.likeBtn, maxLines = 1, softWrap = false) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isLiked) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt,
                                contentDescription = strings.likeBtn,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                    FilterChip(
                        selected = isDisliked,
                        enabled = !state.isUpdatingLike,
                        onClick = { onRateVideo(LikeRating.DISLIKE) },
                        label = { Text(strings.dislikeBtn, maxLines = 1, softWrap = false) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isDisliked) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt,
                                contentDescription = strings.dislikeBtn,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            onDismiss()
                            onAddToPlaylist(currentItem)
                        },
                        label = {
                            Text(
                                text = strings.addToPlaylistTitle,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }

            val listState = rememberLazyListState()
            LazyListInfiniteScrollHandler(
                listState = listState,
                canLoadMore = state.canLoadMoreSuggestions &&
                    !state.isLoadingSuggestions &&
                    state.suggestions.isNotEmpty(),
                isLoadingMore = state.isLoadingMoreSuggestions,
                bufferItems = 4,
                onLoadMore = onLoadMoreSuggestions
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(450.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (upNextItem != null) {
                    item(key = "up_next_header") {
                        Text(
                            text = strings.suggestionsUpNextHeader,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                        )
                    }
                    item(key = "up_next_card") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onDismiss()
                                    onPlayQueueIndex(upNextIndex)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val isSquare = upNextItem.contentMode == ContentMode.YOUTUBE_MUSIC ||
                                    upNextItem.mediaKind == MediaKind.SONG
                                Box(
                                    modifier = Modifier
                                        .size(width = if (isSquare) 52.dp else 80.dp, height = 52.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    AsyncImage(
                                        model = upNextItem.thumbnailUrl,
                                        contentDescription = upNextItem.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (!isSquare) {
                                        VideoWatchProgressBar(
                                            item = upNextItem,
                                            modifier = Modifier.align(Alignment.BottomCenter),
                                            barHeight = 3.dp
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = upNextItem.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = listOfNotNull(
                                        upNextItem.author.takeIf { it.isNotBlank() },
                                        upNextItem.durationText.takeIf { it.isNotBlank() }
                                            ?: upNextItem.durationSeconds?.let { UrlParser.formatDuration(it) }
                                    ).joinToString(" • ")
                                    if (meta.isNotBlank()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (upNextOrigin == QueueOrigin.USER_QUEUED) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                        modifier = Modifier.padding(start = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAddCheck,
                                            contentDescription = strings.queueUserAddedBadge,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .padding(6.dp)
                                                .size(16.dp)
                                        )
                                    }
                                } else if (upNextOrigin == QueueOrigin.AUTOPLAY) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = strings.queueAutoAddedBadge,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .padding(start = 6.dp)
                                            .size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "suggestions_header") {
                    Text(
                        text = strings.suggestionsForYouHeader,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }

                if (state.isLoadingSuggestions && state.suggestions.isEmpty()) {
                    item(key = "suggestions_loading") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = strings.suggestionsLoading,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else if (state.suggestions.isEmpty()) {
                    item(key = "suggestions_empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = strings.suggestionsEmpty,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(onClick = onRefreshSuggestions) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.suggestionsRefreshDesc)
                            }
                        }
                    }
                } else {
                    items(state.suggestions, key = { it.id }) { suggested ->
                        val isSquare = suggested.contentMode == ContentMode.YOUTUBE_MUSIC ||
                            suggested.mediaKind == MediaKind.SONG
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onDismiss()
                                    onPlaySuggestion(suggested)
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = if (isSquare) 52.dp else 84.dp, height = 52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                AsyncImage(
                                    model = suggested.thumbnailUrl,
                                    contentDescription = suggested.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (!isSquare) {
                                    VideoWatchProgressBar(
                                        item = suggested,
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                        barHeight = 3.dp
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = suggested.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = listOfNotNull(
                                    suggested.author.takeIf { it.isNotBlank() },
                                    suggested.durationText.takeIf { it.isNotBlank() }
                                        ?: suggested.durationSeconds?.let { UrlParser.formatDuration(it) }
                                ).joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onPlayNext(suggested) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QueuePlayNext,
                                    contentDescription = strings.playNextBtn,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    onDismiss()
                                    onAddToPlaylist(suggested)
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
                            IconButton(
                                onClick = {
                                    onDismiss()
                                    onMoreActions(suggested)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    if (state.isLoadingMoreSuggestions) {
                        item(key = "suggestions_load_more") {
                            LoadMoreFooterRow(isLoadingMore = true)
                        }
                    }
                }
            }
        }
    }
}
