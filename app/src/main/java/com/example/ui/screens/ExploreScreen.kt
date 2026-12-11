package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.VybesMediaImage
import com.example.data.model.UiState
import com.example.ui.components.GradientAvatar
import com.example.ui.components.PostDetailSheet
import com.example.ui.components.VybesMusicTrackCard
import com.example.ui.components.VerifiedBadge
import com.example.ui.components.VybesEmptyState
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.viewmodel.VybesMainViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExploreScreen(
    viewModel: VybesMainViewModel,
    onOpenProfile: (String) -> Unit,
    onOpenReels: () -> Unit,
    onOpenMusicHub: () -> Unit
) {
    val postsState by viewModel.postsState.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val playlistsState by viewModel.playlistsState.collectAsStateWithLifecycle()
    val communitiesState by viewModel.communitiesState.collectAsStateWithLifecycle()
    val followingList by viewModel.followingList.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val catalogTracks by viewModel.catalogTracks.collectAsStateWithLifecycle()
    val musicSearchResults by viewModel.musicSearchResults.collectAsStateWithLifecycle()
    val isSearchingMusic by viewModel.isSearchingMusic.collectAsStateWithLifecycle()

    val privateSettings by viewModel.privateSettings.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val rawPosts = (postsState as? UiState.Success)?.data ?: emptyList()
    val profiles = (profilesState as? UiState.Success)?.data ?: emptyList()
    val playlists = (playlistsState as? UiState.Success)?.data ?: emptyList()
    val communities = (communitiesState as? UiState.Success)?.data ?: emptyList()
    val followingIds = remember(followingList) { followingList.map { it.targetUserId }.toSet() }
    val blockedUids = remember(privateSettings) { privateSettings?.blockedUids?.toSet() ?: emptySet() }
    val profilesById = remember(profiles) { profiles.associateBy { it.userId } }
    val posts = remember(rawPosts, profilesById, followingIds, blockedUids, isAdmin) {
        rawPosts
            .filterNot { blockedUids.contains(it.authorId) }
            .filter { post ->
                val authorPrivate = profilesById[post.authorId]?.accountPrivate == true
                !authorPrivate || post.authorId == viewModel.currentUserId || followingIds.contains(post.authorId) || isAdmin
            }
    }

    var searchQuery by remember { mutableStateOf("") }
    var activeCategory by remember { mutableStateOf("ALL") }
    var selectedPostId by remember { mutableStateOf<String?>(null) }

    val selectedPost = remember(selectedPostId, posts) {
        selectedPostId?.let { pid -> posts.firstOrNull { it.id == pid } }
    }

    if (selectedPost != null) {
        PostDetailSheet(
            post = selectedPost,
            viewModel = viewModel,
            onOpenAuthor = onOpenProfile,
            onDismiss = { selectedPostId = null }
        )
    }

    val q = searchQuery.trim()
    val trendingTags = remember(posts) {
        posts.flatMap { it.hashtags }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(10)
            .map { it.key }
    }

    val matchedProfiles = remember(profiles, blockedUids, q) {
        val visibleProfiles = profiles.filterNot { blockedUids.contains(it.userId) }
        if (q.isBlank()) visibleProfiles.filter { it.userId != viewModel.currentUserId }.take(10)
        else visibleProfiles.filter {
            it.username.contains(q, ignoreCase = true) ||
                it.displayName.contains(q, ignoreCase = true) ||
                it.favoriteGenres.any { g -> g.contains(q, ignoreCase = true) }
        }
    }

    val matchedPosts = remember(posts, q) {
        if (q.isBlank()) posts
        else posts.filter {
            it.caption.contains(q, ignoreCase = true) ||
                it.authorUsername.contains(q, ignoreCase = true) ||
                it.trackTitle.contains(q, ignoreCase = true) ||
                it.trackArtist.contains(q, ignoreCase = true) ||
                it.hashtags.any { tag -> tag.contains(q.removePrefix("#"), ignoreCase = true) }
        }
    }

    val matchedPlaylists = remember(playlists, q) {
        if (q.isBlank()) playlists.take(6)
        else playlists.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.genre.contains(q, ignoreCase = true) ||
                it.tracks.any { t -> t.contains(q, ignoreCase = true) }
        }
    }

    val matchedCommunities = remember(communities, q) {
        if (q.isBlank()) communities.take(6)
        else communities.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.genre.contains(q, ignoreCase = true) ||
                it.description.contains(q, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Explore & Discover", style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    viewModel.searchVybesMusic(it)
                },
                placeholder = { Text("Search people, #tags, songs, artists, playlists…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = {
                            searchQuery = ""
                            viewModel.searchVybesMusic("")
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("explore_search_input")
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val cats = listOf("ALL" to "All", "PEOPLE" to "Creators", "MUSIC" to "Songs", "POSTS" to "Posts & Reels", "COMMUNITIES" to "Communities")
                items(cats) { (key, label) ->
                    FilterChip(
                        selected = activeCategory == key,
                        onClick = {
                            activeCategory = key
                            if (q.length >= 2) viewModel.recordRecentSearch(q)
                        },
                        label = { Text(label) }
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Recent Searches
            if (q.isBlank() && recentSearches.isNotEmpty()) {
                item(key = "recent_searches") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Recent Searches", style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = { viewModel.clearRecentSearches() }) {
                                Text("Clear")
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            recentSearches.forEach { term ->
                                AssistChip(
                                    onClick = { searchQuery = term },
                                    label = { Text(term) },
                                    leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                )
                            }
                        }
                    }
                }
            }

            // Trending Hashtags
            if (trendingTags.isNotEmpty() && (activeCategory == "ALL" || activeCategory == "POSTS")) {
                item(key = "trending_tags") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Trending Hashtags", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            trendingTags.forEach { tag ->
                                AssistChip(
                                    onClick = {
                                        searchQuery = "#$tag"
                                        viewModel.recordRecentSearch("#$tag")
                                    },
                                    label = { Text("#$tag") },
                                    leadingIcon = { Icon(Icons.Rounded.Tag, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(16.dp)) }
                                )
                            }
                        }
                    }
                }
            }

            // Popular / Matched Creators
            if (activeCategory == "ALL" || activeCategory == "PEOPLE") {
                item(key = "creators_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (q.isBlank()) "Recommended Creators" else "People (${matchedProfiles.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (matchedProfiles.isEmpty()) {
                            Text(
                                "No matching creators yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(matchedProfiles, key = { it.userId }) { user ->
                                    val isFollowing = followingIds.contains(user.userId)
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                                        modifier = Modifier
                                            .width(154.dp)
                                            .clickable { onOpenProfile(user.userId) }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            GradientAvatar(
                                                avatarUrl = user.avatarUrl,
                                                contentDescription = user.username,
                                                size = 56.dp,
                                                hasRing = user.nowPlayingActive
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Text(
                                                    text = "@${user.username}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (user.verified) VerifiedBadge(size = 14.dp)
                                            }
                                            Text(
                                                text = "${user.followersCount} followers",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Button(
                                                onClick = { viewModel.toggleFollow(user) },
                                                modifier = Modifier.fillMaxWidth().height(36.dp),
                                                contentPadding = PaddingValues(0.dp),
                                                shape = RoundedCornerShape(12.dp),
                                                colors = if (isFollowing) {
                                                    ButtonDefaults.buttonColors(
                                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                        contentColor = MaterialTheme.colorScheme.onSurface
                                                    )
                                                } else {
                                                    ButtonDefaults.buttonColors(containerColor = NeonPurple)
                                                }
                                            ) {
                                                Text(if (isFollowing) "Following" else "Follow", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Popular Music Tracks & Playlists
            if (activeCategory == "ALL" || activeCategory == "MUSIC") {
                val musicPosts = matchedPosts.filter { it.trackTitle.isNotBlank() }.take(5)
                val globalSongs = if (q.isBlank()) catalogTracks.take(6) else musicSearchResults.tracks.take(10)
                if (globalSongs.isNotEmpty() || musicPosts.isNotEmpty() || matchedPlaylists.isNotEmpty() || (q.length >= 2 && isSearchingMusic)) {
                    item(key = "music_discovery_section") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (q.isBlank()) "Popular Music & Playlists" else "Global Songs (${globalSongs.size})",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                TextButton(onClick = onOpenMusicHub) { Text("Music Hub", color = ElectricGreen) }
                            }
                            if (q.length >= 2 && isSearchingMusic) {
                                Text(
                                    "Searching global catalog for \"$q\"…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricGreen
                                )
                            }
                            globalSongs.forEach { track ->
                                VybesMusicTrackCard(
                                    title = track.title,
                                    artist = "${track.artistName} · ${track.genre}",
                                    albumArtUrl = track.artworkUrl,
                                    compact = true,
                                    onPlayClick = {
                                        viewModel.playTrackInVybes(track, globalSongs)
                                    }
                                )
                            }
                            musicPosts.forEach { post ->
                                VybesMusicTrackCard(
                                    title = post.trackTitle,
                                    artist = "${post.trackArtist} · shared by @${post.authorUsername}",
                                    albumArtUrl = post.trackAlbumArt,
                                    compact = true,
                                    onPlayClick = {
                                        viewModel.playTrackInVybes(
                                            viewModel.findCatalogTrack(
                                                post.trackTitle,
                                                post.trackArtist,
                                                post.trackSpotifyUrl,
                                                post.trackAlbumArt
                                            )
                                        )
                                    }
                                )
                            }
                            matchedPlaylists.forEach { playlist ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenMusicHub)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = ElectricGreen)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(playlist.title, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${playlist.genre} · ${playlist.tracks.size} tracks · by @${playlist.ownerUsername}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Communities
            if ((activeCategory == "ALL" || activeCategory == "COMMUNITIES") && matchedCommunities.isNotEmpty()) {
                item(key = "communities_preview") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Music Communities", style = MaterialTheme.typography.titleMedium)
                        matchedCommunities.forEach { community ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenMusicHub)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    VybesMediaImage(
                                        url = community.coverUrl,
                                        contentDescription = community.name,
                                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
                                        fallbackDrawable = R.drawable.img_community_hiphop_1796054990211
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(community.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${community.genre} · ${community.memberCount} members",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.Rounded.Groups, contentDescription = null, tint = NeonPurple)
                                }
                            }
                        }
                    }
                }
            }

            // Trending Posts & Reels Grid (2-column chunked)
            if (activeCategory == "ALL" || activeCategory == "POSTS") {
                item(key = "trending_posts_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Trending Posts & Reels", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onOpenReels) { Text("Watch Reels", color = NeonPurple) }
                    }
                }
                if (matchedPosts.isEmpty()) {
                    item {
                        VybesEmptyState(
                            icon = Icons.Rounded.Explore,
                            title = "Nothing matched yet",
                            subtitle = "Try another search or drop a new post with hashtags and music."
                        )
                    }
                } else {
                    val rows = matchedPosts.chunked(2)
                    items(rows) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { post ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(0.85f)
                                        .clickable {
                                            if (post.mediaType == "REEL") onOpenReels()
                                            else selectedPostId = post.id
                                        }
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        VybesMediaImage(
                                            url = post.mediaUrl,
                                            contentDescription = post.caption,
                                            modifier = Modifier.fillMaxSize(),
                                            fallbackDrawable = R.drawable.img_music_banner_1796054986973
                                        )
                                        if (post.mediaType == "REEL") {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "Reel",
                                                tint = Color.White,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(8.dp)
                                                    .size(22.dp)
                                            )
                                        }
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.62f),
                                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(8.dp)) {
                                                Text(
                                                    "@${post.authorUsername}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ElectricGreen,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    post.trackTitle.ifBlank { post.caption.ifBlank { post.mediaType } },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
