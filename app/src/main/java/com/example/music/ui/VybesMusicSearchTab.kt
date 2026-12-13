package com.example.music.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import com.example.music.downloads.DownloadTaskState
import com.example.music.playback.MusicPlayerState
import com.example.music.provider.ProviderTrackResult
import com.example.music.provider.UnifiedSearchSnapshot

private enum class SearchCategory(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    PLAYLISTS("Playlists")
}

private enum class SourceFilter(val label: String) {
    ALL("All Sources"),
    PLAYABLE("Instant Play"),
    GLOBAL("Global Catalog")
}

private val TRENDING_SEARCH_CHIPS = listOf(
    "Arijit Singh",
    "Diljit Dosanjh",
    "Anirudh Tamil",
    "Sid Sriram Telugu",
    "Shreya Ghoshal",
    "Bhojpuri Hits",
    "Marathi Hits",
    "Bengali Songs",
    "Blinding Lights",
    "Lo-Fi Chill"
)

@Composable
internal fun VybesMusicSearchTab(
    searchQuery: String,
    searchSnapshot: UnifiedSearchSnapshot,
    searchLoading: Boolean,
    hasMoreResults: Boolean,
    recentSearches: List<String>,
    searchSuggestions: List<String>,
    playerState: MusicPlayerState,
    likedTrackIds: Set<String>,
    downloadsMap: Map<String, DownloadTaskState>,
    onSearchQueryChange: (String) -> Unit,
    onExecuteSearch: (String) -> Unit,
    onLoadMoreSearch: () -> Unit,
    onClearRecentSearches: () -> Unit,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onToggleLike: (VybesTrack) -> Unit,
    onOpenTrackSheet: (VybesTrack, ProviderTrackResult?) -> Unit,
    onOpenArtist: (MusicArtist) -> Unit,
    onOpenAlbum: (MusicAlbum) -> Unit,
    onOpenPlaylist: (VybesPlaylist) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    var category by rememberSaveable { mutableStateOf(SearchCategory.ALL) }
    var sourceFilter by rememberSaveable { mutableStateOf(SourceFilter.ALL) }

    val filteredSongs = remember(searchSnapshot.combinedSongs, sourceFilter) {
        val unique = searchSnapshot.combinedSongs.distinctBy { "${it.providerId}_${it.track.id}" }
        when (sourceFilter) {
            SourceFilter.ALL -> unique
            SourceFilter.PLAYABLE -> unique.filter { it.playable }
            SourceFilter.GLOBAL -> unique.filter { !it.playable }
        }
    }

    val playableQueue = remember(filteredSongs) {
        filteredSongs.filter { it.playable }.map { it.track }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("music_search_tab")
    ) {
        // Search Input Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = {
                Text(
                    "Search any song, artist, album worldwide...",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = "Search music")
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (searchLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.testTag("music_search_clear_btn")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    keyboard?.hide()
                    if (searchQuery.trim().length >= 2) {
                        onExecuteSearch(searchQuery.trim())
                    }
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("music_search_input")
        )

        if (searchQuery.isBlank()) {
            // Discovery / Recent / Trending Search Landing
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                if (recentSearches.isNotEmpty()) {
                    item(key = "search_recent") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent Searches",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(onClick = onClearRecentSearches) {
                                    Text("Clear")
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(recentSearches.take(10), key = { "recent_$it" }) { term ->
                                    AssistChip(
                                        onClick = {
                                            onSearchQueryChange(term)
                                            onExecuteSearch(term)
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = { Text(term) }
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "search_indian_languages") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.testTag("search_indian_languages_section")
                    ) {
                        Text(
                            text = "Browse All Indian Languages",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                items = com.example.music.provider.IndianMusicLanguageHub.indianOnlyLanguages,
                                key = { "search_lang_${it.id}" }
                            ) { lang ->
                                AssistChip(
                                    onClick = {
                                        onSearchQueryChange(lang.primarySearchQuery)
                                        onExecuteSearch(lang.primarySearchQuery)
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text(lang.chipLabel) }
                                )
                            }
                        }
                    }
                }

                item(key = "search_trending") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Trending Indian & Worldwide Searches",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(TRENDING_SEARCH_CHIPS, key = { "trend_$it" }) { term ->
                                AssistChip(
                                    onClick = {
                                        onSearchQueryChange(term)
                                        onExecuteSearch(term)
                                    },
                                    leadingIcon = {
                                        Icon(Icons.AutoMirrored.Rounded.TrendingUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text(term) }
                                )
                            }
                        }
                    }
                }

                item(key = "search_info_card") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Global Search Across 6 Free Sources",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface
                            )
                            Text(
                                text = "Find Bollywood, Hindi, Punjabi, Pop, Hip-Hop & Indie songs via Apple iTunes & Deezer global catalogs, plus instant full-length streams on VYBES Originals, Audius, Jamendo & Internet Archive.",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            // Category & Source Filter Pills
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(SearchCategory.entries, key = { "cat_${it.name}" }) { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.label) }
                    )
                }
            }

            if (category == SearchCategory.ALL || category == SearchCategory.SONGS) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(SourceFilter.entries, key = { "src_${it.name}" }) { sf ->
                        FilterChip(
                            selected = sourceFilter == sf,
                            onClick = { sourceFilter = sf },
                            label = { Text(sf.label) }
                        )
                    }
                }
            }

            // Quick suggestions while typing
            if (searchSuggestions.isNotEmpty() && !searchLoading && filteredSongs.isEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(searchSuggestions.take(6), key = { "sug_$it" }) { sug ->
                        AssistChip(
                            onClick = {
                                onSearchQueryChange(sug)
                                onExecuteSearch(sug)
                            },
                            label = { Text(sug) }
                        )
                    }
                }
            }

            val nothingFound = !searchLoading &&
                filteredSongs.isEmpty() &&
                searchSnapshot.artists.isEmpty() &&
                searchSnapshot.albums.isEmpty() &&
                searchSnapshot.playlists.isEmpty()

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("music_search_results_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (nothingFound) {
                    item(key = "search_empty") {
                        MusicEmptyStateCard(
                            icon = Icons.Rounded.MusicNote,
                            title = "No matches for \"$searchQuery\"",
                            subtitle = "Check spelling or try searching by artist or movie name.",
                            actionLabel = "Retry Search",
                            onAction = { onExecuteSearch(searchQuery.trim()) }
                        )
                    }
                }

                // Songs
                if ((category == SearchCategory.ALL || category == SearchCategory.SONGS) && filteredSongs.isNotEmpty()) {
                    item(key = "sec_songs") {
                        MusicSectionHeader(
                            title = "Songs",
                            subtitle = "${filteredSongs.size} results found"
                        )
                    }
                    val songsToShow = if (category == SearchCategory.ALL) filteredSongs.take(16) else filteredSongs
                    items(
                        items = songsToShow,
                        key = { "s_${it.providerId}_${it.track.id}" }
                    ) { result ->
                        MusicTrackRow(
                            track = result.track,
                            isPlaying = playerState.currentTrack?.id == result.track.id && playerState.isPlaying,
                            isLiked = likedTrackIds.contains(result.track.id),
                            downloadState = downloadsMap[result.track.id],
                            isGlobalCatalogOnly = !result.playable,
                            badgeLabel = if (result.playable) {
                                "Full-Length • ${result.providerName}"
                            } else {
                                "${result.providerName} • Lyrics & YouTube"
                            },
                            onClick = {
                                if (result.playable) {
                                    onPlayTrack(result.track, playableQueue.ifEmpty { listOf(result.track) })
                                } else {
                                    onOpenTrackSheet(result.track, result)
                                }
                            },
                            onToggleLike = { onToggleLike(result.track) },
                            onMoreClick = { onOpenTrackSheet(result.track, result) }
                        )
                    }
                }

                // Artists
                if ((category == SearchCategory.ALL || category == SearchCategory.ARTISTS) && searchSnapshot.artists.isNotEmpty()) {
                    item(key = "sec_artists") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            MusicSectionHeader(title = "Artists")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(searchSnapshot.artists.distinctBy { it.id }, key = { "sa_${it.id}" }) { artist ->
                                    MusicArtistBubble(artist = artist, onClick = { onOpenArtist(artist) })
                                }
                            }
                        }
                    }
                }

                // Albums
                if ((category == SearchCategory.ALL || category == SearchCategory.ALBUMS) && searchSnapshot.albums.isNotEmpty()) {
                    item(key = "sec_albums") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            MusicSectionHeader(title = "Albums")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(searchSnapshot.albums.distinctBy { it.id }, key = { "salb_${it.id}" }) { album ->
                                    MusicAlbumCard(album = album, onClick = { onOpenAlbum(album) })
                                }
                            }
                        }
                    }
                }

                // Playlists
                if ((category == SearchCategory.ALL || category == SearchCategory.PLAYLISTS) && searchSnapshot.playlists.isNotEmpty()) {
                    item(key = "sec_playlists") {
                        MusicSectionHeader(title = "Playlists")
                    }
                    items(searchSnapshot.playlists.distinctBy { it.id }, key = { "spl_${it.id}" }) { playlist ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenPlaylist(playlist) },
                            shape = RoundedCornerShape(14.dp),
                            color = cs.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MusicArtworkThumb(playlist.coverUrl, playlist.title, 48.dp, 10.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = playlist.description.ifBlank { playlist.ownerUsername },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Load More Button
                if (hasMoreResults && !searchLoading && filteredSongs.isNotEmpty()) {
                    item(key = "search_load_more") {
                        OutlinedButton(
                            onClick = onLoadMoreSearch,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .testTag("music_search_load_more_btn")
                        ) {
                            Text("Load More Results")
                        }
                    }
                }
            }
        }
    }
}
