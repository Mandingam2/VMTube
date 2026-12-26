package com.vmtube.app.tv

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.vmtube.app.core.i18n.LocalAppStrings
import com.vmtube.app.core.model.ContentMode
import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.MusicSearchFilter
import com.vmtube.app.core.model.VideoWatchProgress
import com.vmtube.app.ui.SearchUiState
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvSearchScreen(
    searchState: SearchUiState,
    contentMode: ContentMode,
    recentSearches: List<String>,
    watchProgressMap: Map<String, VideoWatchProgress>,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onClearQuery: () -> Unit,
    onFilterChange: (MusicSearchFilter) -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (MediaItem, List<MediaItem>) -> Unit,
    onOpenItemActions: (MediaItem) -> Unit
) {
    val strings = LocalAppStrings.current
    val gridState = rememberLazyGridState()
    val inputFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (!searchState.hasSearched && searchState.query.isBlank()) {
            runCatching { inputFocus.requestFocus() }
        }
    }

    LaunchedEffect(gridState, searchState.results.size, searchState.canLoadMore, searchState.isLoadingMore) {
        snapshotFlow {
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            total to lastVisible
        }
            .distinctUntilChanged()
            .collect { (total, lastVisible) ->
                if (total > 0 && lastVisible >= total - 4 && searchState.canLoadMore && !searchState.isLoadingMore) {
                    onLoadMore()
                }
            }
    }

    val isMusicGrid = contentMode == ContentMode.YOUTUBE_MUSIC &&
        searchState.musicSearchFilter != MusicSearchFilter.VIDEOS
    val colsCount = if (isMusicGrid) 4 else 3

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = searchState.query,
                onValueChange = onQueryChange,
                placeholder = { Text(strings.searchHint) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit(searchState.query) }),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(inputFocus)
            )
            TvFocusableButton(onClick = { onSubmit(searchState.query) }) {
                Icon(Icons.Rounded.Search, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.navSearch)
            }
            if (searchState.query.isNotEmpty()) {
                TvFocusableButton(onClick = onClearQuery) {
                    Icon(Icons.Rounded.Clear, null, Modifier.size(18.dp))
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val filters = if (contentMode == ContentMode.YOUTUBE_MUSIC) {
                listOf(
                    MusicSearchFilter.ALL to strings.searchFilterAll,
                    MusicSearchFilter.SONGS to strings.searchFilterSongs,
                    MusicSearchFilter.VIDEOS to strings.searchFilterVideos,
                    MusicSearchFilter.PLAYLISTS to strings.searchFilterPlaylists
                )
            } else {
                listOf(
                    MusicSearchFilter.ALL to strings.searchFilterAll,
                    MusicSearchFilter.PLAYLISTS to strings.searchFilterPlaylists
                )
            }
            filters.forEach { (filter, label) ->
                TvFocusableButton(
                    selected = searchState.musicSearchFilter == filter,
                    onClick = { onFilterChange(filter) }
                ) {
                    Text(label, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        val suggestionsToShow = searchState.suggestions.ifEmpty {
            if (!searchState.hasSearched) recentSearches else emptyList()
        }.take(10)

        if (suggestionsToShow.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                suggestionsToShow.forEach { suggestion ->
                    TvFocusableButton(onClick = { onSelectSuggestion(suggestion) }) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(suggestion, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }

        when {
            searchState.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            searchState.hasSearched && searchState.results.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = searchState.errorMessage ?: strings.noResultsTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            searchState.results.isNotEmpty() -> {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(colsCount),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(
                        searchState.results,
                        key = { "${it.id}_${it.playlistId.orEmpty()}_${it.contentMode.name}" }
                    ) { item ->
                        TvMediaCard(
                            item = item,
                            watchProgress = watchProgressMap[item.id],
                            forceSquare = isMusicGrid && !item.isPlaylist,
                            onClick = { onOpenItem(item, searchState.results) },
                            onLongClick = { onOpenItemActions(item) }
                        )
                    }
                    if (searchState.isLoadingMore) {
                        item(span = { GridItemSpan(colsCount) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                }
            }
            else -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = strings.tvLongPressHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
