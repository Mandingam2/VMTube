@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.vmtube.app.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.DownloadedMedia
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MediaKind
import com.vmtube.app.core.model.MusicSearchFilter
import com.vmtube.app.core.model.PlaybackMode
import com.vmtube.app.core.util.ParsedInput
import com.vmtube.app.core.util.UrlParser
import com.vmtube.app.ui.components.ContentModeToggle
import com.vmtube.app.ui.components.LazyListInfiniteScrollHandler
import com.vmtube.app.ui.components.LoadMoreFooterRow
import com.vmtube.app.ui.components.MediaCompactRow
import com.vmtube.app.ui.components.MediaVideoCard
import com.vmtube.app.ui.components.rememberUiWindowMetrics

@Composable
fun SearchScreen(
    query: String,
    contentMode: ContentMode,
    musicSearchFilter: MusicSearchFilter,
    results: List<MediaItem>,
    recentSearches: List<String>,
    suggestions: List<String> = emptyList(),
    isLoadingSuggestions: Boolean = false,
    showSuggestions: Boolean = false,
    isLoading: Boolean,
    isLoadingMore: Boolean = false,
    canLoadMore: Boolean = false,
    errorMessage: String?,
    hasSearched: Boolean,
    isPrivateBrowsing: Boolean = false,
    downloadedMap: Map<String, DownloadedMedia>,
    bottomPadding: Dp,
    onQueryChange: (String) -> Unit,
    onContentModeChange: (ContentMode) -> Unit,
    onTogglePrivateBrowsing: () -> Unit = {},
    onMusicSearchFilterChange: (MusicSearchFilter) -> Unit,
    onSubmit: (String) -> Unit,
    onClearQuery: () -> Unit = { onQueryChange("") },
    onSelectSuggestion: (String) -> Unit = { onQueryChange(it); onSubmit(it) },
    onFillSuggestion: (String) -> Unit = { onQueryChange(it) },
    onDismissSuggestions: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onOpenDirectLink: (ParsedInput) -> Unit,
    onDownloadDirectVideo: (ParsedInput.Video) -> Unit,
    onClearRecentSearches: () -> Unit,
    onPlayItem: (MediaItem, PlaybackMode?, List<MediaItem>) -> Unit,
    onOpenPlaylist: (MediaItem) -> Unit = { onPlayItem(it, null, results) },
    onDownloadItem: (MediaItem) -> Unit,
    onAddToPlaylist: (MediaItem) -> Unit,
    onOpenActions: (MediaItem) -> Unit,
    onSwipeToQueue: (MediaItem) -> Unit
) {
    val strings = LocalAppStrings.current
    val metrics = rememberUiWindowMetrics()
    val topBtnSize = if (metrics.isCompactWidth) 32.dp else 36.dp
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val detectedLink = remember(query, contentMode) {
        when (val parsed = UrlParser.parse(query, contentMode)) {
            is ParsedInput.Video, is ParsedInput.PlaylistOrMix -> parsed
            else -> null
        }
    }
    val matchingRecents = remember(recentSearches, query) {
        val clean = query.trim()
        if (clean.isEmpty()) emptyList()
        else recentSearches.filter { it.contains(clean, ignoreCase = true) }.take(3)
    }
    val remoteSuggestions = remember(suggestions, matchingRecents) {
        val seenRecents = matchingRecents.mapTo(HashSet()) { it.lowercase() }
        suggestions.filter { it.lowercase() !in seenRecents }
    }

    BackHandler(enabled = showSuggestions && hasSearched) {
        onDismissSuggestions()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = strings.navSearch,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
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
                        modifier = Modifier.size(if (metrics.isCompactWidth) 19.dp else 20.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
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

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(strings.searchHint) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = onClearQuery) {
                                Icon(Icons.Rounded.Clear, contentDescription = strings.clearBtn)
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                    if (pasted.isNotEmpty()) {
                                        onQueryChange(pasted)
                                        onSubmit(pasted)
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = strings.pasteLinkBtn)
                            }
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboard?.hide()
                        onSubmit(query)
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // Direct Link detection banner for Video / Playlist / Mix
            if (detectedLink != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Link,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = when (detectedLink) {
                                    is ParsedInput.Video -> strings.detectedVideoChip
                                    is ParsedInput.PlaylistOrMix -> if (detectedLink.isMix) {
                                        strings.detectedMixChip
                                    } else {
                                        strings.detectedPlaylistChip
                                    }
                                    is ParsedInput.SearchQuery -> ""
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    keyboard?.hide()
                                    onOpenDirectLink(detectedLink)
                                }
                            ) {
                                Icon(Icons.Rounded.OpenInNew, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.openLinkDirectlyBtn, maxLines = 1, softWrap = false)
                            }
                            if (detectedLink is ParsedInput.Video) {
                                OutlinedButton(
                                    onClick = {
                                        keyboard?.hide()
                                        onDownloadDirectVideo(detectedLink)
                                    }
                                ) {
                                    Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.inspectDownloadBtn, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
            }

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val allSelected = if (contentMode == ContentMode.YOUTUBE) {
                    musicSearchFilter != MusicSearchFilter.PLAYLISTS
                } else {
                    musicSearchFilter == MusicSearchFilter.ALL
                }
                item(key = "filter_all") {
                    FilterChip(
                        selected = allSelected,
                        onClick = { onMusicSearchFilterChange(MusicSearchFilter.ALL) },
                        label = { Text(strings.searchFilterAll) }
                    )
                }
                if (contentMode == ContentMode.YOUTUBE_MUSIC) {
                    item(key = "filter_songs") {
                        FilterChip(
                            selected = musicSearchFilter == MusicSearchFilter.SONGS,
                            onClick = { onMusicSearchFilterChange(MusicSearchFilter.SONGS) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Audiotrack, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(strings.searchFilterSongs) }
                        )
                    }
                    item(key = "filter_videos") {
                        FilterChip(
                            selected = musicSearchFilter == MusicSearchFilter.VIDEOS,
                            onClick = { onMusicSearchFilterChange(MusicSearchFilter.VIDEOS) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(strings.searchFilterVideos) }
                        )
                    }
                }
                item(key = "filter_playlists") {
                    FilterChip(
                        selected = musicSearchFilter == MusicSearchFilter.PLAYLISTS,
                        onClick = { onMusicSearchFilterChange(MusicSearchFilter.PLAYLISTS) },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(strings.searchFilterPlaylists) }
                    )
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                showSuggestions && query.isNotBlank() && detectedLink == null -> {
                    SearchSuggestionsList(
                        query = query.trim(),
                        matchingRecents = matchingRecents,
                        suggestions = remoteSuggestions,
                        isLoading = isLoadingSuggestions,
                        bottomPadding = bottomPadding,
                        onSelect = { term ->
                            keyboard?.hide()
                            onSelectSuggestion(term)
                        },
                        onFill = { term -> onFillSuggestion(term) }
                    )
                }
                isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                errorMessage != null -> {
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
                            Text(errorMessage, color = MaterialTheme.colorScheme.error)
                            Button(onClick = { onSubmit(query) }) {
                                Text(strings.retryBtn)
                            }
                        }
                    }
                }
                !hasSearched && results.isEmpty() -> {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = bottomPadding + 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (recentSearches.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = strings.recentSearchesTitle,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    TextButton(onClick = onClearRecentSearches) {
                                        Text(strings.clearBtn)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    recentSearches.forEach { term ->
                                        AssistChip(
                                            onClick = {
                                                onQueryChange(term)
                                                onSubmit(term)
                                            },
                                            label = { Text(term) }
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(strings.searchEmptyTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = strings.searchEmptySub,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                results.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(strings.noResultsTitle, style = MaterialTheme.typography.titleMedium)
                    }
                }
                else -> {
                    val listState = rememberLazyListState()
                    LazyListInfiniteScrollHandler(
                        listState = listState,
                        canLoadMore = canLoadMore,
                        isLoadingMore = isLoadingMore,
                        bufferItems = 4,
                        onLoadMore = onLoadMore
                    )
                    val trackQueue = remember(results) {
                        results.filterNot { UrlParser.isPlaylistMediaItem(it) }
                    }
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 8.dp,
                            bottom = bottomPadding + 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(results, key = { it.id }) { item ->
                            if (contentMode == ContentMode.YOUTUBE_MUSIC) {
                                MediaCompactRow(
                                    item = item,
                                    downloaded = downloadedMap[item.id],
                                    onPlay = { clicked, mode ->
                                        if (UrlParser.isPlaylistMediaItem(clicked)) {
                                            onOpenPlaylist(clicked)
                                        } else {
                                            val defaultMode = if (clicked.mediaKind == MediaKind.VIDEO) {
                                                PlaybackMode.VIDEO
                                            } else {
                                                PlaybackMode.AUDIO
                                            }
                                            onPlayItem(clicked, mode ?: defaultMode, trackQueue)
                                        }
                                    },
                                    onDownload = onDownloadItem,
                                    onAddToPlaylist = onAddToPlaylist,
                                    onLongPress = onOpenActions,
                                    onSwipeToQueue = onSwipeToQueue
                                )
                            } else {
                                MediaVideoCard(
                                    item = item,
                                    downloaded = downloadedMap[item.id],
                                    onPlay = { clicked, mode ->
                                        if (UrlParser.isPlaylistMediaItem(clicked)) {
                                            onOpenPlaylist(clicked)
                                        } else {
                                            onPlayItem(clicked, mode, trackQueue)
                                        }
                                    },
                                    onDownload = onDownloadItem,
                                    onAddToPlaylist = onAddToPlaylist,
                                    onLongPress = onOpenActions,
                                    onSwipeToQueue = onSwipeToQueue
                                )
                            }
                        }
                        if (isLoadingMore) {
                            item(key = "search_load_more") {
                                LoadMoreFooterRow(isLoadingMore = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSuggestionsList(
    query: String,
    matchingRecents: List<String>,
    suggestions: List<String>,
    isLoading: Boolean,
    bottomPadding: Dp,
    onSelect: (String) -> Unit,
    onFill: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = 8.dp,
            end = 8.dp,
            top = 4.dp,
            bottom = bottomPadding + 16.dp
        )
    ) {
        items(matchingRecents, key = { "rec_${it.lowercase()}" }) { term ->
            SearchSuggestionRow(
                term = term,
                query = query,
                isHistory = true,
                onSelect = { onSelect(term) },
                onFill = { onFill(term) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        }
        items(suggestions, key = { "sug_${it.lowercase()}" }) { term ->
            SearchSuggestionRow(
                term = term,
                query = query,
                isHistory = false,
                onSelect = { onSelect(term) },
                onFill = { onFill(term) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        }
        if (matchingRecents.isEmpty() && suggestions.isEmpty()) {
            if (isLoading) {
                item(key = "suggestions_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    }
                }
            } else {
                item(key = "suggestion_fallback_query") {
                    SearchSuggestionRow(
                        term = query,
                        query = query,
                        isHistory = false,
                        onSelect = { onSelect(query) },
                        onFill = { onFill(query) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchSuggestionRow(
    term: String,
    query: String,
    isHistory: Boolean,
    onSelect: () -> Unit,
    onFill: () -> Unit
) {
    val strings = LocalAppStrings.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isHistory) Icons.Rounded.History else Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = buildHighlightedSuggestion(term, query),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onFill) {
            Icon(
                imageVector = Icons.Rounded.NorthWest,
                contentDescription = strings.searchFillSuggestionDesc,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun buildHighlightedSuggestion(term: String, query: String): AnnotatedString {
    return buildAnnotatedString {
        if (query.isNotEmpty() && term.startsWith(query, ignoreCase = true) && term.length > query.length) {
            append(term.substring(0, query.length))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(term.substring(query.length))
            }
        } else {
            append(term)
        }
    }
}
