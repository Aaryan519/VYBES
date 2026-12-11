package com.example.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.FollowedArtist
import com.example.data.model.MusicActivity
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.OfflineStorageSummary
import com.example.data.model.SavedAlbum
import com.example.data.model.SavedMusicTrack
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import com.example.music.downloads.DownloadStatus
import com.example.music.downloads.DownloadTaskState
import com.example.music.downloads.OfflineDownloadSettings
import com.example.music.playback.MusicPlayerState
import com.example.music.provider.MusicPodcastDetails
import com.example.music.provider.MusicPodcastShow
import com.example.music.provider.MusicRadioStation
import com.example.music.provider.ProviderArtistDiscography
import com.example.music.provider.ProviderDescriptor
import com.example.music.provider.ProviderHomeBundle
import com.example.music.provider.ProviderLyricsPayload
import com.example.music.provider.ProviderTrackResult
import com.example.music.provider.UnifiedSearchSnapshot
import com.example.music.recommendation.DailyMixCard
import com.example.music.recommendation.MusicDiscoveryBundle
import kotlinx.coroutines.delay

enum class MusicSection(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    SEARCH("Search", Icons.Default.Search),
    LIBRARY("Library", Icons.Default.LibraryMusic),
    DOWNLOADS("Downloads", Icons.Default.DownloadDone),
    PLAYLISTS("Playlists", Icons.AutoMirrored.Filled.QueueMusic),
    RECENTLY_PLAYED("Recent", Icons.Default.History)
}

/**
 * Beatly-inspired dark-first VYBES Music main experience integrated directly into VYBES.
 * Clean 6-section architecture: Home, Search, Library, Downloads, Playlists, Recently Played
 * plus Provider Status & Admin-Only Admin Music Studio access.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VybesMusicScreen(
    currentUserId: String,
    isAdminOrOwner: Boolean,
    playerState: MusicPlayerState,
    discoveryBundle: MusicDiscoveryBundle,
    allCatalogTracks: List<VybesTrack>,
    allArtists: List<MusicArtist>,
    allAlbums: List<MusicAlbum>,
    likedSongs: List<SavedMusicTrack>,
    savedAlbums: List<SavedAlbum>,
    followedArtists: List<FollowedArtist>,
    myPlaylists: List<VybesPlaylist>,
    publicPlaylists: List<VybesPlaylist>,
    listeningHistory: List<SavedMusicTrack>,
    friendsActivity: List<MusicActivity>,
    activityVisibility: String,
    searchQuery: String,
    searchSnapshot: UnifiedSearchSnapshot,
    searchLoading: Boolean,
    recentSearches: List<String>,
    searchSuggestions: List<String>,
    providerDescriptors: List<ProviderDescriptor>,
    providersRefreshing: Boolean,
    downloadsMap: Map<String, DownloadTaskState>,
    downloadSettings: OfflineDownloadSettings,
    storageSummary: OfflineStorageSummary,
    onSearchQueryChange: (String) -> Unit,
    onExecuteSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onRefreshProviders: () -> Unit,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onShufflePlay: (List<VybesTrack>) -> Unit,
    onPlayNext: (VybesTrack) -> Unit,
    onAddToQueue: (VybesTrack) -> Unit,
    onToggleLike: (VybesTrack) -> Unit,
    onToggleFollowArtist: (MusicArtist) -> Unit,
    onToggleSaveAlbum: (MusicAlbum) -> Unit,
    onStartDownload: (VybesTrack) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (VybesTrack) -> Unit,
    onCancelDownload: (String) -> Unit,
    onVerifyDownload: (String) -> Unit,
    onClearAllDownloads: () -> Unit,
    onUpdateDownloadSettings: (OfflineDownloadSettings) -> Unit,
    onCreatePlaylist: (String, String, String, Boolean, Boolean) -> Unit,
    onUpdatePlaylist: (String, String, String, String, Boolean, Boolean) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddTrackToPlaylist: (String, VybesTrack) -> Unit,
    onRemoveTrackFromPlaylist: (String, String) -> Unit,
    onReorderPlaylistTracks: (String, List<String>) -> Unit,
    onShareTrack: (VybesTrack) -> Unit,
    onShareAlbum: (MusicAlbum) -> Unit,
    onSharePlaylist: (VybesPlaylist) -> Unit,
    onSetActivityVisibility: (String) -> Unit,
    onOpenAdminStudio: () -> Unit,
    modifier: Modifier = Modifier,
    userDisplayName: String = "",
    isRefreshingDiscovery: Boolean = false,
    hasMoreSearchResults: Boolean = false,
    onLoadMoreSearch: () -> Unit = {},
    onClearListeningHistory: () -> Unit = {},
    onResumeCurrentTrack: () -> Unit = {},
    onCreatePlaylistWithCover: ((title: String, desc: String, genre: String, coverUrl: String, isPublic: Boolean, collab: Boolean) -> Unit)? = null,
    onUpdatePlaylistWithCover: ((playlistId: String, title: String, desc: String, genre: String, coverUrl: String, isPublic: Boolean, collab: Boolean) -> Unit)? = null,
    featuredPlaylists: List<VybesPlaylist> = emptyList(),
    radioStations: List<MusicRadioStation> = emptyList(),
    podcastShows: List<MusicPodcastShow> = emptyList(),
    onPlayRadioStation: (MusicRadioStation) -> Unit = {},
    onInspectArtist: (MusicArtist) -> Unit = {},
    onInspectAlbum: (MusicAlbum) -> Unit = {},
    onInspectPlaylist: (VybesPlaylist) -> Unit = {},
    saavnHomeBundle: ProviderHomeBundle = ProviderHomeBundle(providerId = "SAAVN_PLAY_SERVICE"),
    activeArtistDiscography: ProviderArtistDiscography? = null,
    artistPaginationLoading: Boolean = false,
    activePodcastDetails: MusicPodcastDetails? = null,
    podcastDetailsLoading: Boolean = false,
    authorizedMatchBusy: Boolean = false,
    onCreateRadioStation: (name: String, language: String) -> Unit = { _, _ -> },
    onInspectPodcast: (MusicPodcastShow) -> Unit = {},
    onDismissPodcastDetails: () -> Unit = {},
    onLoadMoreArtistSongs: (artistId: String, nextPage: Int) -> Unit = { _, _ -> },
    onLoadMoreArtistAlbums: (artistId: String, nextPage: Int) -> Unit = { _, _ -> },
    onFindAndPlayAuthorizedMatch: (VybesTrack) -> Unit = {},
    onFetchLyricsPreview: (VybesTrack, (ProviderLyricsPayload?) -> Unit) -> Unit = { _, cb -> cb(null) }
) {
    var activeSection by remember { mutableStateOf(MusicSection.HOME) }
    var showProviderSheet by remember { mutableStateOf(false) }
    var showCreateRadioDialog by remember { mutableStateOf(false) }
    var selectedArtist by remember { mutableStateOf<MusicArtist?>(null) }
    var selectedAlbum by remember { mutableStateOf<MusicAlbum?>(null) }
    var selectedPlaylist by remember { mutableStateOf<VybesPlaylist?>(null) }
    var inspectedMetadataTrack by remember { mutableStateOf<Pair<VybesTrack, String?>?>(null) }
    var playlistEditorTarget by remember { mutableStateOf<VybesPlaylist?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var addToPlaylistTrack by remember { mutableStateOf<VybesTrack?>(null) }

    val likedIds = remember(likedSongs) { likedSongs.map { it.trackId }.toSet() }
    val followedIds = remember(followedArtists) { followedArtists.map { it.artistId }.toSet() }
    val savedAlbumIds = remember(savedAlbums) { savedAlbums.map { it.albumId }.toSet() }
    val tracksById = remember(allCatalogTracks) { allCatalogTracks.associateBy { it.id } }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("vybes_music_root")
    ) {
        val isWide = maxWidth >= 720.dp
        Row(modifier = Modifier.fillMaxSize()) {
            if (isWide) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(Modifier.height(12.dp))
                    MusicSection.entries.forEach { sec ->
                        NavigationRailItem(
                            selected = activeSection == sec,
                            onClick = { activeSection = sec },
                            icon = { Icon(sec.icon, contentDescription = sec.label) },
                            label = { Text(sec.label) }
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                // Sleek Top Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "VYBES MUSIC",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${providerDescriptors.count { it.availability.name == "CONFIGURED" }} active sources • Full-length audio",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                onRefreshProviders()
                                showProviderSheet = true
                            },
                            modifier = Modifier.testTag("music_provider_status_btn")
                        ) {
                            Icon(Icons.Default.Dns, contentDescription = "Music source status")
                        }
                        if (isAdminOrOwner) {
                            IconButton(
                                onClick = onOpenAdminStudio,
                                modifier = Modifier.testTag("music_open_admin_studio_btn")
                            ) {
                                Icon(
                                    Icons.Default.AdminPanelSettings,
                                    contentDescription = "Admin Music Studio",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                // Compact Phone 6-Section Pill Navigation
                if (!isWide) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        items(MusicSection.entries) { sec ->
                            FilterChip(
                                selected = activeSection == sec,
                                onClick = { activeSection = sec },
                                label = { Text(sec.label) },
                                leadingIcon = { Icon(sec.icon, null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.testTag("music_tab_${sec.name.lowercase()}")
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Active Section Content
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (activeSection) {
                        MusicSection.HOME -> MusicHomeSection(
                            userDisplayName = userDisplayName,
                            isRefreshing = isRefreshingDiscovery,
                            bundle = discoveryBundle,
                            allCatalogTracks = allCatalogTracks,
                            allAlbums = allAlbums,
                            playerState = playerState,
                            hasUserTasteSignals = listeningHistory.isNotEmpty() || likedSongs.isNotEmpty(),
                            friendsActivity = friendsActivity,
                            likedIds = likedIds,
                            activeTrackId = playerState.currentTrack?.id,
                            onRefresh = onRefreshDiscovery,
                            onOpenSearch = { activeSection = MusicSection.SEARCH },
                            onResumeCurrentTrack = onResumeCurrentTrack,
                            onPlayTrack = onPlayTrack,
                            onPlayMix = { mix -> if (mix.tracks.isNotEmpty()) onPlayTrack(mix.tracks.first(), mix.tracks) },
                            onPlayNext = onPlayNext,
                            onAddToQueue = onAddToQueue,
                            onToggleLike = onToggleLike,
                            onDownload = onStartDownload,
                            onAddToPlaylist = { addToPlaylistTrack = it },
                            onShareTrack = onShareTrack,
                            featuredPlaylists = featuredPlaylists,
                            radioStations = radioStations,
                            podcastShows = podcastShows,
                            saavnHomeBundle = saavnHomeBundle,
                            onPlayRadioStation = onPlayRadioStation,
                            onOpenCreateRadio = { showCreateRadioDialog = true },
                            onSelectPodcast = onInspectPodcast,
                            onInspectMetadataTrack = { tr, reason -> inspectedMetadataTrack = tr to reason },
                            onSelectPlaylist = { pl ->
                                onInspectPlaylist(pl)
                                selectedPlaylist = pl
                            },
                            onSelectArtist = { art ->
                                onInspectArtist(art)
                                selectedArtist = art
                            },
                            onSelectAlbum = { alb ->
                                onInspectAlbum(alb)
                                selectedAlbum = alb
                            }
                        )

                        MusicSection.SEARCH -> MusicSearchSection(
                            query = searchQuery,
                            snapshot = searchSnapshot,
                            isLoading = searchLoading,
                            hasMoreResults = hasMoreSearchResults,
                            recentSearches = recentSearches,
                            suggestions = searchSuggestions,
                            likedIds = likedIds,
                            activeTrackId = playerState.currentTrack?.id,
                            onQueryChange = onSearchQueryChange,
                            onExecuteSearch = onExecuteSearch,
                            onLoadMore = onLoadMoreSearch,
                            onClearRecent = onClearRecentSearches,
                            onPlayTrack = onPlayTrack,
                            onInspectMetadataTrack = { tr, reason -> inspectedMetadataTrack = tr to reason },
                            onPlayNext = onPlayNext,
                            onAddToQueue = onAddToQueue,
                            onToggleLike = onToggleLike,
                            onDownload = onStartDownload,
                            onAddToPlaylist = { addToPlaylistTrack = it },
                            onShareTrack = onShareTrack,
                            onSelectArtist = { art ->
                                onInspectArtist(art)
                                selectedArtist = art
                            },
                            onSelectAlbum = { alb ->
                                onInspectAlbum(alb)
                                selectedAlbum = alb
                            },
                            onSelectPlaylist = { pl ->
                                onInspectPlaylist(pl)
                                selectedPlaylist = pl
                            }
                        )

                        MusicSection.LIBRARY -> MusicLibrarySection(
                            likedSongs = likedSongs,
                            savedAlbums = savedAlbums,
                            followedArtists = followedArtists,
                            tracksById = tracksById,
                            allAlbums = allAlbums,
                            allArtists = allArtists,
                            activityVisibility = activityVisibility,
                            onSetActivityVisibility = onSetActivityVisibility,
                            onPlayTrack = onPlayTrack,
                            onShufflePlay = onShufflePlay,
                            onSelectAlbum = { selectedAlbum = it },
                            onSelectArtist = { selectedArtist = it }
                        )

                        MusicSection.DOWNLOADS -> MusicDownloadsSection(
                            downloads = downloadsMap.values.sortedByDescending { it.updatedAtEpochMs },
                            settings = downloadSettings,
                            storageSummary = storageSummary,
                            tracksById = tracksById,
                            onUpdateSettings = onUpdateDownloadSettings,
                            onPlayOffline = { task ->
                                val t = tracksById[task.trackId] ?: VybesTrack(
                                    id = task.trackId,
                                    title = task.title,
                                    artistName = task.artistName,
                                    albumTitle = task.albumTitle,
                                    artworkUrl = task.artworkUrl,
                                    durationMs = task.durationMs,
                                    downloadAllowed = true,
                                    rightsVerified = true,
                                    streamingAllowed = true
                                )
                                onPlayTrack(t, listOf(t))
                            },
                            onPause = onPauseDownload,
                            onResume = { task -> tracksById[task.trackId]?.let(onResumeDownload) },
                            onCancelOrDelete = onCancelDownload,
                            onVerify = onVerifyDownload,
                            onClearAll = onClearAllDownloads
                        )

                        MusicSection.PLAYLISTS -> MusicPlaylistsSection(
                            myPlaylists = myPlaylists,
                            publicPlaylists = publicPlaylists,
                            onCreateClick = { showCreatePlaylistDialog = true },
                            onSelectPlaylist = { selectedPlaylist = it }
                        )

                        MusicSection.RECENTLY_PLAYED -> MusicRecentlyPlayedSection(
                            history = listeningHistory,
                            tracksById = tracksById,
                            likedIds = likedIds,
                            activeTrackId = playerState.currentTrack?.id,
                            onPlayTrack = onPlayTrack,
                            onPlayNext = onPlayNext,
                            onAddToQueue = onAddToQueue,
                            onToggleLike = onToggleLike,
                            onDownload = onStartDownload,
                            onAddToPlaylist = { addToPlaylistTrack = it },
                            onShareTrack = onShareTrack,
                            onClearHistory = onClearListeningHistory
                        )
                    }
                }
            }
        }
    }

    // --- Modal Sheets & Dialogs ---
    if (showProviderSheet) {
        ModalBottomSheet(
            onDismissRequest = { showProviderSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            ProviderStatusSheetContent(
                descriptors = providerDescriptors,
                isRefreshing = providersRefreshing,
                onRefresh = onRefreshProviders
            )
        }
    }

    selectedArtist?.let { artist ->
        val artistTracks = remember(artist.name, allCatalogTracks) {
            allCatalogTracks.filter { it.artistName.equals(artist.name, ignoreCase = true) }
        }
        val matchingDisc = activeArtistDiscography?.takeIf {
            it.artist.id == artist.id || it.artist.name.equals(artist.name, ignoreCase = true)
        }
        ModalBottomSheet(
            onDismissRequest = { selectedArtist = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            ArtistDetailSheetContent(
                artist = artist,
                tracks = artistTracks,
                similarArtists = discoveryBundle.similarArtists.filterNot { it.name.equals(artist.name, true) },
                isFollowing = artist.id in followedIds || followedArtists.any { it.artistName.equals(artist.name, true) },
                onToggleFollow = { onToggleFollowArtist(artist) },
                onPlayTrack = onPlayTrack,
                onShufflePlay = onShufflePlay,
                onSelectSimilarArtist = { sim ->
                    onInspectArtist(sim)
                    selectedArtist = sim
                },
                discography = matchingDisc,
                isLoadingMore = artistPaginationLoading,
                onLoadMoreSongs = { page -> onLoadMoreArtistSongs(artist.id, page) },
                onLoadMoreAlbums = { page -> onLoadMoreArtistAlbums(artist.id, page) },
                onSelectAlbum = { alb ->
                    selectedArtist = null
                    onInspectAlbum(alb)
                    selectedAlbum = alb
                },
                onInspectMetadataTrack = { tr ->
                    inspectedMetadataTrack = tr to "Catalog metadata via saavn_play 1.2.0 — tap Play Authorized Match to play a licensed version."
                }
            )
        }
    }

    selectedAlbum?.let { album ->
        val albumTracks = remember(album.id, album.title, allCatalogTracks) {
            allCatalogTracks.filter {
                it.albumId == album.id || (album.title.isNotBlank() && it.albumTitle.equals(album.title, ignoreCase = true))
            }.ifEmpty {
                allCatalogTracks.filter { it.artistName.equals(album.artistName, ignoreCase = true) }
            }
        }
        ModalBottomSheet(
            onDismissRequest = { selectedAlbum = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            AlbumDetailSheetContent(
                album = album,
                tracks = albumTracks,
                isSaved = album.id in savedAlbumIds,
                onToggleSave = { onToggleSaveAlbum(album) },
                onPlayTrack = onPlayTrack,
                onShufflePlay = onShufflePlay,
                onShareAlbum = { onShareAlbum(album) },
                onInspectMetadataTrack = { tr ->
                    inspectedMetadataTrack = tr to "Catalog metadata — tap Play Authorized Match to find a licensed version."
                }
            )
        }
    }

    inspectedMetadataTrack?.let { (tr, reason) ->
        ModalBottomSheet(
            onDismissRequest = { inspectedMetadataTrack = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            TrackMetadataDetailsSheetContent(
                track = tr,
                unavailabilityReason = reason,
                isLiked = tr.id in likedIds,
                matchLookupBusy = authorizedMatchBusy,
                onFindAndPlayAuthorizedMatch = {
                    onFindAndPlayAuthorizedMatch(tr)
                },
                onFetchLyrics = onFetchLyricsPreview,
                onToggleLike = { onToggleLike(tr) },
                onAddToPlaylist = {
                    inspectedMetadataTrack = null
                    addToPlaylistTrack = tr
                },
                onShare = {
                    inspectedMetadataTrack = null
                    onShareTrack(tr)
                }
            )
        }
    }

    if (activePodcastDetails != null || podcastDetailsLoading) {
        ModalBottomSheet(
            onDismissRequest = onDismissPodcastDetails,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            PodcastDetailSheetContent(
                details = activePodcastDetails,
                isLoading = podcastDetailsLoading,
                onPlayTrack = { tr, q ->
                    onDismissPodcastDetails()
                    onPlayTrack(tr, q)
                },
                onInspectMetadataTrack = { tr ->
                    onDismissPodcastDetails()
                    inspectedMetadataTrack = tr to "Podcast episode metadata — licensed playback required."
                }
            )
        }
    }

    if (showCreateRadioDialog) {
        CreateRadioStationDialog(
            onCreate = onCreateRadioStation,
            onDismiss = { showCreateRadioDialog = false }
        )
    }

    selectedPlaylist?.let { pl ->
        val livePlaylist = (myPlaylists + publicPlaylists + featuredPlaylists).firstOrNull { it.id == pl.id } ?: pl
        val plTracks = remember(livePlaylist.tracks, allCatalogTracks) {
            livePlaylist.tracks.mapNotNull { entry ->
                tracksById[entry] ?: allCatalogTracks.firstOrNull { t ->
                    entry.equals("${t.title} — ${t.artistName}", ignoreCase = true) ||
                        entry.contains(t.title, ignoreCase = true)
                }
            }
        }
        ModalBottomSheet(
            onDismissRequest = { selectedPlaylist = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            PlaylistDetailSheetContent(
                playlist = livePlaylist,
                tracks = plTracks,
                isOwner = livePlaylist.ownerId == currentUserId,
                onPlayTrack = onPlayTrack,
                onShufflePlay = onShufflePlay,
                onReorderTracks = { newIds -> onReorderPlaylistTracks(livePlaylist.id, newIds) },
                onRemoveTrack = { tid -> onRemoveTrackFromPlaylist(livePlaylist.id, tid) },
                onEditPlaylist = {
                    playlistEditorTarget = livePlaylist
                },
                onDeletePlaylist = {
                    onDeletePlaylist(livePlaylist.id)
                    selectedPlaylist = null
                },
                onSharePlaylist = { onSharePlaylist(livePlaylist) }
            )
        }
    }

    if (showCreatePlaylistDialog) {
        PlaylistEditorDialog(
            existing = null,
            onSave = { title, desc, genre, coverUrl, isPublic, collab ->
                if (onCreatePlaylistWithCover != null) {
                    onCreatePlaylistWithCover(title, desc, genre, coverUrl, isPublic, collab)
                } else {
                    onCreatePlaylist(title, desc, genre, isPublic, collab)
                }
            },
            onDismiss = { showCreatePlaylistDialog = false }
        )
    }

    playlistEditorTarget?.let { target ->
        PlaylistEditorDialog(
            existing = target,
            onSave = { title, desc, genre, coverUrl, isPublic, collab ->
                if (onUpdatePlaylistWithCover != null) {
                    onUpdatePlaylistWithCover(target.id, title, desc, genre, coverUrl, isPublic, collab)
                } else {
                    onUpdatePlaylist(target.id, title, desc, genre, isPublic, collab)
                }
            },
            onDismiss = { playlistEditorTarget = null }
        )
    }

    addToPlaylistTrack?.let { tr ->
        AddToPlaylistDialog(
            track = tr,
            playlists = myPlaylists,
            onSelectPlaylist = { pl -> onAddTrackToPlaylist(pl.id, tr) },
            onCreateNewPlaylist = { name ->
                onCreatePlaylist(name, "", tr.genre, true, false)
            },
            onDismiss = { addToPlaylistTrack = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicHomeSection(
    userDisplayName: String,
    isRefreshing: Boolean,
    bundle: MusicDiscoveryBundle,
    allCatalogTracks: List<VybesTrack>,
    allAlbums: List<MusicAlbum>,
    playerState: MusicPlayerState,
    hasUserTasteSignals: Boolean,
    friendsActivity: List<MusicActivity>,
    likedIds: Set<String>,
    activeTrackId: String?,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onResumeCurrentTrack: () -> Unit,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onPlayMix: (DailyMixCard) -> Unit,
    onPlayNext: (VybesTrack) -> Unit,
    onAddToQueue: (VybesTrack) -> Unit,
    onToggleLike: (VybesTrack) -> Unit,
    onDownload: (VybesTrack) -> Unit,
    onAddToPlaylist: (VybesTrack) -> Unit,
    onShareTrack: (VybesTrack) -> Unit,
    featuredPlaylists: List<VybesPlaylist> = emptyList(),
    radioStations: List<MusicRadioStation> = emptyList(),
    podcastShows: List<MusicPodcastShow> = emptyList(),
    saavnHomeBundle: ProviderHomeBundle = ProviderHomeBundle(providerId = "SAAVN_PLAY_SERVICE"),
    onPlayRadioStation: (MusicRadioStation) -> Unit = {},
    onOpenCreateRadio: () -> Unit = {},
    onSelectPodcast: (MusicPodcastShow) -> Unit = {},
    onInspectMetadataTrack: (VybesTrack, String?) -> Unit = { _, _ -> },
    onSelectPlaylist: (VybesPlaylist) -> Unit = {},
    onSelectArtist: (MusicArtist) -> Unit,
    onSelectAlbum: (MusicAlbum) -> Unit
) {
    var selectedMood by remember { mutableStateOf("All") }
    var selectedGenre by remember { mutableStateOf("All") }
    var selectedLanguage by remember { mutableStateOf("All") }

    val greeting = remember(userDisplayName) {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val timeGreeting = when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
        val cleanName = userDisplayName.trim().substringBefore(' ')
        if (cleanName.isNotBlank()) "$timeGreeting, $cleanName" else timeGreeting
    }

    val moods = remember { listOf("All", "Chill", "Focus", "Workout", "Party", "Late Night", "Sad", "Romantic") }
    val genres = remember(allCatalogTracks) {
        val discovered = allCatalogTracks
            .map { it.genre.trim() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(8)
        listOf("All") + discovered.ifEmpty { listOf("Electronic", "Pop", "Lo-Fi", "Hip-Hop", "Indie", "Ambient", "Rock") }
    }
    val languages = remember { listOf("All", "English", "Hindi", "Spanish", "Japanese", "Korean", "Punjabi", "Instrumental") }

    val filtersActive = selectedMood != "All" || selectedGenre != "All" || selectedLanguage != "All"
    val filteredCatalog = remember(allCatalogTracks, selectedMood, selectedGenre, selectedLanguage) {
        if (!filtersActive) emptyList()
        else allCatalogTracks.filter { track ->
            val moodOk = selectedMood == "All" ||
                track.mood.contains(selectedMood, ignoreCase = true) ||
                track.genre.contains(selectedMood, ignoreCase = true) ||
                track.title.contains(selectedMood, ignoreCase = true)
            val genreOk = selectedGenre == "All" ||
                track.genre.contains(selectedGenre, ignoreCase = true)
            val langOk = selectedLanguage == "All" ||
                track.language.contains(selectedLanguage, ignoreCase = true) ||
                (selectedLanguage == "Instrumental" && (track.genre.contains("Ambient", ignoreCase = true) || track.genre.contains("Lo-Fi", ignoreCase = true) || track.genre.contains("Instrumental", ignoreCase = true)))
            moodOk && genreOk && langOk
        }
    }

    val newReleases = remember(bundle.discoverNewMusic, allCatalogTracks) {
        val sorted = allCatalogTracks
            .filter { !it.takedownActive && !it.isPreviewOnly() }
            .sortedByDescending { it.releaseDate.ifBlank { (it.createdAt?.seconds ?: 0L).toString() } }
            .take(12)
        if (sorted.isNotEmpty()) sorted else bundle.discoverNewMusic
    }

    val recommendedAlbums = remember(allAlbums, allCatalogTracks) {
        if (allAlbums.isNotEmpty()) {
            allAlbums.take(10)
        } else {
            allCatalogTracks
                .filter { it.albumTitle.isNotBlank() }
                .distinctBy { "${it.albumTitle.lowercase()}|${it.artistName.lowercase()}" }
                .take(10)
                .map { t ->
                    MusicAlbum(
                        id = t.albumId.ifBlank { "alb_${t.id}" },
                        title = t.albumTitle,
                        artistName = t.artistName,
                        artworkUrl = t.artworkUrl,
                        releaseDate = t.releaseDate,
                        genre = t.genre
                    )
                }
        }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize().testTag("music_home_section")
        ) {
            // Personalized Time-of-Day Greeting + Honest Cold-Start Subtitle + Quick Search Bar
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.testTag("music_home_greeting")
                        )
                        Text(
                            text = if (hasUserTasteSignals) {
                                "Personalized from your listening activity and liked songs"
                            } else {
                                "Popular authorized picks while we learn your taste"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        onClick = onOpenSearch,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("music_home_quick_search_bar")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = "Search music", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "Search songs, artists, albums, moods...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Retryable backend notice banner if saavn_play home fetch encountered an error
            if (!saavnHomeBundle.error.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().testTag("music_home_error_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Catalog sync notice: ${saavnHomeBundle.error}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onRefresh) { Text("Retry") }
                        }
                    }
                }
            }

            // Continue Listening Hero Spotlight with dynamic artwork-tinted dark glow
            val resumeTrack = playerState.currentTrack ?: bundle.recentlyPlayed.firstOrNull()
            if (resumeTrack != null) {
                item {
                    val heroAccent = rememberArtworkAccentColor(resumeTrack.artworkUrl.ifBlank { resumeTrack.title })
                    val cardBg = MaterialTheme.colorScheme.surfaceContainerHigh
                    Card(
                        onClick = {
                            if (playerState.currentTrack != null) onResumeCurrentTrack()
                            else onPlayTrack(resumeTrack, bundle.recentlyPlayed.ifEmpty { listOf(resumeTrack) })
                        },
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, heroAccent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                            .testTag("music_continue_listening_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .artworkRadialWash(accent = heroAccent, background = cardBg, intensity = 0.34f)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MusicArtworkThumb(resumeTrack.artworkUrl, resumeTrack.title, 54.dp, 12.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "CONTINUE LISTENING",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = heroAccent
                                    )
                                    Text(
                                        text = resumeTrack.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = resumeTrack.displayArtists(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = heroAccent,
                                    modifier = Modifier.size(42.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (playerState.currentTrack?.id == resumeTrack.id && playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = "Continue listening",
                                            tint = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                            }
                            if (playerState.currentTrack?.id == resumeTrack.id && playerState.durationMs > 0L) {
                                LinearProgressIndicator(
                                    progress = { (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f) },
                                    color = heroAccent,
                                    modifier = Modifier.fillMaxWidth().height(3.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Music by Mood, Genre & Language Discovery Filters
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Explore by Mood, Genre & Language", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (filtersActive) {
                            TextButton(onClick = {
                                selectedMood = "All"
                                selectedGenre = "All"
                                selectedLanguage = "All"
                            }) { Text("Reset") }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(moods) { mood ->
                            FilterChip(
                                selected = selectedMood == mood,
                                onClick = { selectedMood = mood },
                                label = { Text(if (mood == "All") "All Moods" else mood) }
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(genres) { g ->
                            FilterChip(
                                selected = selectedGenre == g,
                                onClick = { selectedGenre = g },
                                label = { Text(if (g == "All") "All Genres" else g) }
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(languages) { lang ->
                            FilterChip(
                                selected = selectedLanguage == lang,
                                onClick = { selectedLanguage = lang },
                                label = { Text(if (lang == "All") "All Languages" else lang) }
                            )
                        }
                    }
                }
            }

            // Filtered Discovery Results (when any Mood/Genre/Language filter is active)
            if (filtersActive) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Matching Tracks (${filteredCatalog.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (filteredCatalog.isEmpty()) {
                            Text(
                                text = "No tracks match the current mood/genre/language filters yet. Try resetting or searching all music sources.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            filteredCatalog.take(12).forEach { track ->
                                MusicTrackRowItem(
                                    track = track,
                                    isPlayingCurrent = track.id == activeTrackId,
                                    isLiked = track.id in likedIds,
                                    badgeText = listOf(track.genre, track.mood, track.language).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { track.audioProvider },
                                    onClick = { onPlayTrack(track, filteredCatalog) },
                                    onToggleLike = { onToggleLike(track) },
                                    onPlayNext = { onPlayNext(track) },
                                    onAddToQueue = { onAddToQueue(track) },
                                    onDownload = { onDownload(track) },
                                    onAddToPlaylist = { onAddToPlaylist(track) },
                                    onShare = { onShareTrack(track) }
                                )
                            }
                        }
                    }
                }
            }

            // Quick Picks 2-column grid
            if (bundle.quickPicks.isNotEmpty()) {
                item {
                    SectionHeaderRow(title = "Quick Picks", actionLabel = "Refresh", onAction = onRefresh)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        bundle.quickPicks.take(6).chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { track ->
                                    Surface(
                                        onClick = { onPlayTrack(track, bundle.quickPicks) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (track.id == activeTrackId) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            MusicArtworkThumb(track.artworkUrl, track.title, 44.dp, 8.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(track.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(track.artistName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

            // Daily Mixes
            if (bundle.dailyMixes.isNotEmpty()) {
                item {
                    Text("Your Daily Mix", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(bundle.dailyMixes, key = { it.id }) { mix ->
                            Card(
                                onClick = { onPlayMix(mix) },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.width(164.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    MusicArtworkThumb(mix.artworkUrl, mix.title, 144.dp, 12.dp)
                                    Spacer(Modifier.height(8.dp))
                                    Text(mix.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(mix.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            // Made for You Shelf
            if (bundle.madeForYou.isNotEmpty()) {
                item {
                    HorizontalTrackShelf(
                        title = "Made for You",
                        tracks = bundle.madeForYou,
                        onPlayTrack = onPlayTrack
                    )
                }
            }

            // New Releases Shelf
            if (newReleases.isNotEmpty()) {
                item {
                    HorizontalTrackShelf(
                        title = "New Releases",
                        tracks = newReleases,
                        onPlayTrack = onPlayTrack
                    )
                }
            }

            // Music Charts Shelf (from saavn_play home launch data)
            if (saavnHomeBundle.charts.isNotEmpty()) {
                item {
                    Text("Music Charts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(saavnHomeBundle.charts, key = { "chart_${it.id}" }) { chart ->
                            Column(
                                modifier = Modifier
                                    .width(138.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectPlaylist(chart) }
                                    .testTag("music_chart_${chart.id}")
                            ) {
                                MusicArtworkThumb(chart.coverUrl, chart.title, 138.dp, 14.dp)
                                Spacer(Modifier.height(6.dp))
                                Text(chart.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(chart.description.ifBlank { "Top Chart" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // Popular Songs Shelf (from saavn_play home launch data, offering Authorized Match handoff if metadata-only)
            if (saavnHomeBundle.popularSongs.isNotEmpty()) {
                item {
                    Text("Popular Songs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val popPlayableQueue = saavnHomeBundle.popularSongs.filter { it.playable }.map { it.track }
                        saavnHomeBundle.popularSongs.take(8).forEach { result ->
                            val tr = result.track
                            MusicTrackRowItem(
                                track = tr,
                                isPlayingCurrent = tr.id == activeTrackId,
                                isLiked = tr.id in likedIds,
                                badgeText = if (result.playable) result.providerName else "Catalog • Tap for Match",
                                onClick = {
                                    if (result.playable) onPlayTrack(tr, popPlayableQueue)
                                    else onInspectMetadataTrack(tr, result.unavailabilityReason)
                                },
                                onToggleLike = { onToggleLike(tr) },
                                onPlayNext = { onPlayNext(tr) },
                                onAddToQueue = { onAddToQueue(tr) },
                                onDownload = { onDownload(tr) },
                                onAddToPlaylist = { onAddToPlaylist(tr) },
                                onShare = { onShareTrack(tr) }
                            )
                        }
                    }
                }
            }

            // Featured Playlists Shelf (from Home/Launch data & curated sources)
            if (featuredPlaylists.isNotEmpty()) {
                item {
                    Text("Featured Playlists", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(featuredPlaylists, key = { it.id }) { pl ->
                            Column(
                                modifier = Modifier
                                    .width(138.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectPlaylist(pl) }
                                    .testTag("music_featured_playlist_${pl.id}")
                            ) {
                                MusicArtworkThumb(pl.coverUrl, pl.title, 138.dp, 14.dp)
                                Spacer(Modifier.height(6.dp))
                                Text(pl.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    pl.description.ifBlank { pl.genre.ifBlank { "Featured Playlist" } },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Radio Stations Shelf with Start Radio station creator
            item {
                SectionHeaderRow(
                    title = "Radio Stations",
                    actionLabel = "Start Radio",
                    onAction = onOpenCreateRadio
                )
                Spacer(Modifier.height(10.dp))
                if (radioStations.isEmpty()) {
                    Surface(
                        onClick = onOpenCreateRadio,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().testTag("music_start_radio_empty_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Create a Custom Mood Radio", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Pick a mood, artist, or language to launch continuous music.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Default.PlayArrow, contentDescription = "Start radio", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(radioStations, key = { it.id }) { station ->
                            Card(
                                onClick = { onPlayRadioStation(station) },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .width(156.dp)
                                    .testTag("music_radio_station_${station.id}")
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    MusicArtworkThumb(station.artworkUrl, station.name, 136.dp, 12.dp)
                                    Spacer(Modifier.height(8.dp))
                                    Text(station.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        station.subtitle.ifBlank { station.language.ifBlank { "Radio" } },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Podcast Discovery Shelf (clickable -> Podcast Show Details & Episodes sheet)
            if (podcastShows.isNotEmpty()) {
                item {
                    Text("Podcast Discovery", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(podcastShows, key = { it.id }) { show ->
                            Surface(
                                onClick = { onSelectPodcast(show) },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .width(152.dp)
                                    .testTag("music_podcast_show_${show.id}")
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    MusicArtworkThumb(show.artworkUrl, show.title, 132.dp, 12.dp)
                                    Spacer(Modifier.height(8.dp))
                                    Text(show.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        show.publisher.ifBlank { show.language.ifBlank { "Podcast" } },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Recommended Albums Shelf
            if (recommendedAlbums.isNotEmpty()) {
                item {
                    Text("Recommended Albums", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recommendedAlbums, key = { it.id }) { album ->
                            Column(
                                modifier = Modifier
                                    .width(134.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectAlbum(album) }
                            ) {
                                MusicArtworkThumb(album.artworkUrl, album.title, 134.dp, 14.dp)
                                Spacer(Modifier.height(6.dp))
                                Text(album.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(album.artistName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // Recently Played Shelf
            if (bundle.recentlyPlayed.isNotEmpty()) {
                item {
                    HorizontalTrackShelf(
                        title = "Recently Played",
                        tracks = bundle.recentlyPlayed,
                        onPlayTrack = onPlayTrack
                    )
                }
            }

            // Friends' Listening Activity (VYBES Social Integration)
            if (friendsActivity.isNotEmpty()) {
                item {
                    Text("Friends' Listening Activity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(friendsActivity.take(10), key = { it.id }) { act ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.width(210.dp)
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    MusicArtworkThumb(act.artworkUrl, act.trackTitle, 44.dp, 8.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("@${act.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                        Text(act.trackTitle, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(act.artistName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Trending & Discover New Music
            if (bundle.trending.isNotEmpty()) {
                item {
                    Text("Trending & Discover", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        bundle.trending.take(10).forEach { track ->
                            MusicTrackRowItem(
                                track = track,
                                isPlayingCurrent = track.id == activeTrackId,
                                isLiked = track.id in likedIds,
                                badgeText = track.audioProvider.ifBlank { "VYBES" },
                                onClick = { onPlayTrack(track, bundle.trending) },
                                onToggleLike = { onToggleLike(track) },
                                onPlayNext = { onPlayNext(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onDownload = { onDownload(track) },
                                onAddToPlaylist = { onAddToPlaylist(track) },
                                onShare = { onShareTrack(track) }
                            )
                        }
                    }
                }
            }

            // Similar Artists
            if (bundle.similarArtists.isNotEmpty()) {
                item {
                    Text("Artists You May Like", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(bundle.similarArtists, key = { it.id }) { artist ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(84.dp).clickable { onSelectArtist(artist) }
                            ) {
                                MusicArtworkThumb(artist.avatarUrl, artist.name, 72.dp, 36.dp)
                                Spacer(Modifier.height(6.dp))
                                Text(artist.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(artist.genre, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicSearchSection(
    query: String,
    snapshot: UnifiedSearchSnapshot,
    isLoading: Boolean,
    hasMoreResults: Boolean,
    recentSearches: List<String>,
    suggestions: List<String>,
    likedIds: Set<String>,
    activeTrackId: String?,
    onQueryChange: (String) -> Unit,
    onExecuteSearch: (String) -> Unit,
    onLoadMore: () -> Unit,
    onClearRecent: () -> Unit,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onInspectMetadataTrack: (VybesTrack, String?) -> Unit = { _, _ -> },
    onPlayNext: (VybesTrack) -> Unit,
    onAddToQueue: (VybesTrack) -> Unit,
    onToggleLike: (VybesTrack) -> Unit,
    onDownload: (VybesTrack) -> Unit,
    onAddToPlaylist: (VybesTrack) -> Unit,
    onShareTrack: (VybesTrack) -> Unit,
    onSelectArtist: (MusicArtist) -> Unit,
    onSelectAlbum: (MusicAlbum) -> Unit,
    onSelectPlaylist: (VybesPlaylist) -> Unit
) {
    var category by remember { mutableStateOf("All") }
    var selectedProvider by remember { mutableStateOf("ALL") }
    var selectedFilterTag by remember { mutableStateOf("All") }

    // Debounced search-as-you-type
    LaunchedEffect(query) {
        if (query.trim().length >= 2) {
            delay(380L)
            onExecuteSearch(query.trim())
        }
    }

    val filteredSongs: List<ProviderTrackResult> = remember(snapshot.combinedSongs, selectedProvider, selectedFilterTag) {
        snapshot.combinedSongs.filter { item ->
            val providerOk = selectedProvider == "ALL" || item.providerId == selectedProvider
            val tagOk = selectedFilterTag == "All" ||
                item.track.genre.contains(selectedFilterTag, ignoreCase = true) ||
                item.track.mood.contains(selectedFilterTag, ignoreCase = true) ||
                item.track.language.contains(selectedFilterTag, ignoreCase = true) ||
                item.track.title.contains(selectedFilterTag, ignoreCase = true)
            providerOk && tagOk
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag("music_search_section")
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Search songs, artists, albums, playlists...") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("music_search_input")
            )
        }

        // Category pills
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("All", "Songs", "Artists", "Albums", "Playlists")) { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat) }
                    )
                }
            }
        }

        // Mood / Genre / Language quick filter chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("All", "Electronic", "Lo-Fi", "Pop", "Hip-Hop", "Chill", "Workout", "Hindi", "English", "Spanish", "Ambient")) { tag ->
                    FilterChip(
                        selected = selectedFilterTag == tag,
                        onClick = {
                            selectedFilterTag = tag
                            if (query.isBlank() && tag != "All") {
                                onQueryChange(tag)
                                onExecuteSearch(tag)
                            }
                        },
                        label = { Text(if (tag == "All") "All Genres & Moods" else tag) }
                    )
                }
            }
        }

        // Provider filter pills when results exist
        if (snapshot.providerBatches.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedProvider == "ALL",
                            onClick = { selectedProvider = "ALL" },
                            label = { Text("All (${snapshot.combinedSongs.size})") }
                        )
                    }
                    items(snapshot.providerBatches.values.toList(), key = { it.providerId }) { batch ->
                        FilterChip(
                            selected = selectedProvider == batch.providerId,
                            onClick = { selectedProvider = batch.providerId },
                            label = { Text("${batch.providerName.substringBefore(' ')} (${batch.songs.size})") }
                        )
                    }
                }
            }
        }

        if (isLoading) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Searching authorized music sources...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (query.isBlank()) {
            if (recentSearches.isNotEmpty()) {
                item {
                    SectionHeaderRow(title = "Recent Searches", actionLabel = "Clear", onAction = onClearRecent)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recentSearches) { rec ->
                            FilterChip(selected = false, onClick = {
                                onQueryChange(rec)
                                onExecuteSearch(rec)
                            }, label = { Text(rec) })
                        }
                    }
                }
            }
            if (suggestions.isNotEmpty()) {
                item {
                    Text("Suggestions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(suggestions) { sug ->
                            FilterChip(selected = false, onClick = {
                                onQueryChange(sug)
                                onExecuteSearch(sug)
                            }, label = { Text(sug) })
                        }
                    }
                }
            }
        } else {
            if (category == "All" || category == "Songs") {
                if (filteredSongs.isNotEmpty()) {
                    item {
                        Text(
                            text = "Songs (${filteredSongs.size} • ${snapshot.playableCount} playable)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    val queueTracks = filteredSongs.filter { it.playable }.map { it.track }
                    items(filteredSongs, key = { it.sourceId }) { result ->
                        val t = result.track
                        MusicTrackRowItem(
                            track = t,
                            isPlayingCurrent = t.id == activeTrackId,
                            isLiked = t.id in likedIds,
                            badgeText = if (result.playable) result.providerName else "Metadata Only • Tap for Authorized Match",
                            enabled = true,
                            onClick = {
                                if (result.playable) onPlayTrack(t, queueTracks)
                                else onInspectMetadataTrack(t, result.unavailabilityReason)
                            },
                            onToggleLike = { onToggleLike(t) },
                            onPlayNext = { onPlayNext(t) },
                            onAddToQueue = { onAddToQueue(t) },
                            onDownload = { onDownload(t) },
                            onAddToPlaylist = { onAddToPlaylist(t) },
                            onShare = { onShareTrack(t) }
                        )
                    }
                    if ((hasMoreResults || filteredSongs.size >= 8) && !isLoading) {
                        item {
                            OutlinedButton(
                                onClick = onLoadMore,
                                modifier = Modifier.fillMaxWidth().testTag("music_search_load_more_btn")
                            ) {
                                Text("Load More Results")
                            }
                        }
                    }
                }
            }

            if ((category == "All" || category == "Artists") && snapshot.artists.isNotEmpty()) {
                item {
                    Text("Artists (${snapshot.artists.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(snapshot.artists, key = { it.id }) { a ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(80.dp).clickable { onSelectArtist(a) }
                            ) {
                                MusicArtworkThumb(a.avatarUrl, a.name, 64.dp, 32.dp)
                                Spacer(Modifier.height(4.dp))
                                Text(a.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            if ((category == "All" || category == "Albums") && snapshot.albums.isNotEmpty()) {
                item {
                    Text("Albums (${snapshot.albums.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(snapshot.albums, key = { it.id }) { alb ->
                            Column(modifier = Modifier.width(120.dp).clickable { onSelectAlbum(alb) }) {
                                MusicArtworkThumb(alb.artworkUrl, alb.title, 120.dp, 12.dp)
                                Spacer(Modifier.height(4.dp))
                                Text(alb.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(alb.artistName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            if ((category == "All" || category == "Playlists") && snapshot.playlists.isNotEmpty()) {
                item {
                    Text("Playlists (${snapshot.playlists.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                items(snapshot.playlists, key = { it.id }) { pl ->
                    Surface(
                        onClick = { onSelectPlaylist(pl) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            MusicArtworkThumb(pl.coverUrl, pl.title, 48.dp, 10.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pl.title, fontWeight = FontWeight.SemiBold)
                                Text("${pl.tracks.size} tracks • ${pl.genre}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicLibrarySection(
    likedSongs: List<SavedMusicTrack>,
    savedAlbums: List<SavedAlbum>,
    followedArtists: List<FollowedArtist>,
    tracksById: Map<String, VybesTrack>,
    allAlbums: List<MusicAlbum>,
    allArtists: List<MusicArtist>,
    activityVisibility: String,
    onSetActivityVisibility: (String) -> Unit,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onShufflePlay: (List<VybesTrack>) -> Unit,
    onSelectAlbum: (MusicAlbum) -> Unit,
    onSelectArtist: (MusicArtist) -> Unit
) {
    var sortMode by remember { mutableStateOf("Recent") }
    val likedTracks = remember(likedSongs, tracksById, sortMode) {
        val raw = likedSongs.map { saved ->
            tracksById[saved.trackId] ?: VybesTrack(
                id = saved.trackId, title = saved.title, artistName = saved.artist,
                albumTitle = saved.albumName, artworkUrl = saved.albumArtUrl,
                audioUrl = saved.previewUrl.ifBlank { saved.spotifyUrl },
                durationMs = saved.durationMs, audioProvider = saved.source,
                rightsVerified = true, streamingAllowed = true
            )
        }
        when (sortMode) {
            "Title A–Z" -> raw.sortedBy { it.title.lowercase() }
            "Artist A–Z" -> raw.sortedBy { it.artistName.lowercase() }
            else -> raw
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().testTag("music_library_section")
    ) {
        // Listening Activity Privacy Controls
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Listening Activity Privacy", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("PUBLIC", "FOLLOWERS", "PRIVATE").forEach { vis ->
                            FilterChip(
                                selected = activityVisibility.equals(vis, ignoreCase = true),
                                onClick = { onSetActivityVisibility(vis) },
                                label = { Text(vis.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                }
            }
        }

        // Liked Songs Header + Play All / Shuffle + Sort chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Liked Songs (${likedSongs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (likedTracks.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onShufflePlay(likedTracks) }) {
                                Text("Shuffle")
                            }
                            Button(
                                onClick = { onPlayTrack(likedTracks.first(), likedTracks) },
                                modifier = Modifier.testTag("library_liked_play_all_btn")
                            ) {
                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Play All")
                            }
                        }
                    }
                }
                if (likedTracks.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("Recent", "Title A–Z", "Artist A–Z")) { mode ->
                            FilterChip(
                                selected = sortMode == mode,
                                onClick = { sortMode = mode },
                                label = { Text("Sort: $mode") }
                            )
                        }
                    }
                }
            }
        }
        if (likedSongs.isEmpty()) {
            item { Text("Tap the heart on any song to save it to your Library.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
        } else {
            items(likedTracks, key = { it.id }) { t ->
                Surface(
                    onClick = { onPlayTrack(t, likedTracks) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        MusicArtworkThumb(t.artworkUrl, t.title, 44.dp, 8.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(t.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artistName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Default.PlayArrow, contentDescription = "Play ${t.title}", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // Followed Artists
        if (followedArtists.isNotEmpty()) {
            item {
                Text("Followed Artists (${followedArtists.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(followedArtists, key = { it.artistId }) { fa ->
                        val artistObj = allArtists.firstOrNull { it.id == fa.artistId } ?: MusicArtist(
                            id = fa.artistId, name = fa.artistName, avatarUrl = fa.artistAvatarUrl, genre = fa.genre
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(80.dp).clickable { onSelectArtist(artistObj) }
                        ) {
                            MusicArtworkThumb(fa.artistAvatarUrl, fa.artistName, 64.dp, 32.dp)
                            Spacer(Modifier.height(4.dp))
                            Text(fa.artistName, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // Saved Albums
        if (savedAlbums.isNotEmpty()) {
            item {
                Text("Saved Albums (${savedAlbums.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(savedAlbums, key = { it.albumId }) { sa ->
                        val albumObj = allAlbums.firstOrNull { it.id == sa.albumId } ?: MusicAlbum(
                            id = sa.albumId, title = sa.albumTitle, artistName = sa.artistName, artworkUrl = sa.artworkUrl
                        )
                        Column(modifier = Modifier.width(116.dp).clickable { onSelectAlbum(albumObj) }) {
                            MusicArtworkThumb(sa.artworkUrl, sa.albumTitle, 116.dp, 12.dp)
                            Spacer(Modifier.height(4.dp))
                            Text(sa.albumTitle, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(sa.artistName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicDownloadsSection(
    downloads: List<DownloadTaskState>,
    settings: OfflineDownloadSettings,
    storageSummary: OfflineStorageSummary,
    tracksById: Map<String, VybesTrack>,
    onUpdateSettings: (OfflineDownloadSettings) -> Unit,
    onPlayOffline: (DownloadTaskState) -> Unit,
    onPause: (String) -> Unit,
    onResume: (DownloadTaskState) -> Unit,
    onCancelOrDelete: (String) -> Unit,
    onVerify: (String) -> Unit,
    onClearAll: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag("music_downloads_section")
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("Offline Storage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${storageSummary.downloadedTrackCount} tracks • ${"%.2f".format(storageSummary.totalMegabytes)} MB • ${storageSummary.verifiedTrackCount} SHA-256 verified",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (downloads.isNotEmpty()) {
                            TextButton(onClick = onClearAll, modifier = Modifier.testTag("downloads_clear_all_btn")) {
                                Text("Clear All", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Download on Wi-Fi Only", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = settings.wifiOnly, onCheckedChange = { onUpdateSettings(settings.copy(wifiOnly = it)) })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Auto-download Liked Songs (Licensed)", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = settings.autoDownloadLiked, onCheckedChange = { onUpdateSettings(settings.copy(autoDownloadLiked = it)) })
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("STANDARD_128", "HIGH_256", "ULTRA_320", "ORIGINAL")) { q ->
                            FilterChip(
                                selected = settings.downloadQuality == q,
                                onClick = { onUpdateSettings(settings.copy(downloadQuality = q)) },
                                label = { Text(q) }
                            )
                        }
                    }
                }
            }
        }

        if (downloads.isEmpty()) {
            item {
                Text(
                    text = "No offline downloads yet. Download licensed tracks from VYBES Originals, Audius, Internet Archive, or Jamendo to listen offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(downloads, key = { it.trackId }) { task ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MusicArtworkThumb(task.artworkUrl, task.title, 46.dp, 8.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(task.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${task.artistName} • ${task.status.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (!task.errorMessage.isNullOrBlank()) {
                                    Text(task.errorMessage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                            when (task.status) {
                                DownloadStatus.COMPLETED -> {
                                    IconButton(onClick = { onPlayOffline(task) }) { Icon(Icons.Default.PlayArrow, contentDescription = "Play offline", tint = MaterialTheme.colorScheme.primary) }
                                    IconButton(onClick = { onVerify(task.trackId) }) { Icon(Icons.Default.VerifiedUser, contentDescription = "Verify checksum", tint = MaterialTheme.colorScheme.secondary) }
                                    IconButton(onClick = { onCancelOrDelete(task.trackId) }) { Icon(Icons.Default.Delete, contentDescription = "Delete download", tint = MaterialTheme.colorScheme.error) }
                                }
                                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                                    IconButton(onClick = { onPause(task.trackId) }) { Icon(Icons.Default.Pause, contentDescription = "Pause download") }
                                    IconButton(onClick = { onCancelOrDelete(task.trackId) }) { Icon(Icons.Default.Cancel, contentDescription = "Cancel download") }
                                }
                                DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                                    if (tracksById.containsKey(task.trackId)) {
                                        IconButton(onClick = { onResume(task) }) { Icon(Icons.Default.Refresh, contentDescription = "Resume download") }
                                    }
                                    IconButton(onClick = { onCancelOrDelete(task.trackId) }) { Icon(Icons.Default.Delete, contentDescription = "Remove") }
                                }
                                else -> {
                                    IconButton(onClick = { onCancelOrDelete(task.trackId) }) { Icon(Icons.Default.Delete, contentDescription = "Dismiss") }
                                }
                            }
                        }
                        if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.PAUSED) {
                            LinearProgressIndicator(
                                progress = { (task.progressPercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicPlaylistsSection(
    myPlaylists: List<VybesPlaylist>,
    publicPlaylists: List<VybesPlaylist>,
    onCreateClick: () -> Unit,
    onSelectPlaylist: (VybesPlaylist) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag("music_playlists_section")
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Your Playlists (${myPlaylists.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Button(onClick = onCreateClick, modifier = Modifier.testTag("music_create_playlist_btn")) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Playlist")
                }
            }
        }
        items(myPlaylists, key = { it.id }) { pl ->
            PlaylistCardRow(playlist = pl, onClick = { onSelectPlaylist(pl) })
        }
        if (publicPlaylists.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Text("Community & Collaborative Playlists", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(publicPlaylists.filter { pub -> myPlaylists.none { it.id == pub.id } }, key = { it.id }) { pl ->
                PlaylistCardRow(playlist = pl, onClick = { onSelectPlaylist(pl) })
            }
        }
    }
}

@Composable
private fun MusicRecentlyPlayedSection(
    history: List<SavedMusicTrack>,
    tracksById: Map<String, VybesTrack>,
    likedIds: Set<String>,
    activeTrackId: String?,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onPlayNext: (VybesTrack) -> Unit,
    onAddToQueue: (VybesTrack) -> Unit,
    onToggleLike: (VybesTrack) -> Unit,
    onDownload: (VybesTrack) -> Unit,
    onAddToPlaylist: (VybesTrack) -> Unit,
    onShareTrack: (VybesTrack) -> Unit,
    onClearHistory: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }
    val tracks = remember(history, tracksById) {
        history.map { saved ->
            tracksById[saved.trackId] ?: VybesTrack(
                id = saved.trackId,
                title = saved.title,
                artistName = saved.artist,
                albumTitle = saved.albumName,
                artworkUrl = saved.albumArtUrl,
                audioUrl = saved.previewUrl.ifBlank { saved.spotifyUrl },
                durationMs = saved.durationMs,
                audioProvider = saved.source,
                rightsVerified = true,
                streamingAllowed = true
            )
        }.distinctBy { it.id }
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize().testTag("music_recent_section")
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recently Played (${tracks.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (tracks.isNotEmpty()) {
                    TextButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.testTag("music_clear_history_btn")
                    ) {
                        Text("Clear History", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        if (tracks.isEmpty()) {
            item {
                Text("Songs you play in VYBES Music appear here automatically.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(tracks, key = { it.id }) { track ->
                MusicTrackRowItem(
                    track = track,
                    isPlayingCurrent = track.id == activeTrackId,
                    isLiked = track.id in likedIds,
                    badgeText = track.audioProvider.ifBlank { "History" },
                    onClick = { onPlayTrack(track, tracks) },
                    onToggleLike = { onToggleLike(track) },
                    onPlayNext = { onPlayNext(track) },
                    onAddToQueue = { onAddToQueue(track) },
                    onDownload = { onDownload(track) },
                    onAddToPlaylist = { onAddToPlaylist(track) },
                    onShare = { onShareTrack(track) }
                )
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear Listening History?") },
            text = { Text("This removes your saved recently played songs from your VYBES account.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClear = false
                        onClearHistory()
                    },
                    modifier = Modifier.testTag("music_confirm_clear_history_btn")
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PlaylistCardRow(playlist: VybesPlaylist, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MusicArtworkThumb(playlist.coverUrl, playlist.title, 54.dp, 12.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(playlist.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${playlist.tracks.size} tracks • ${if (playlist.collaborative) "Collaborative" else if (playlist.visibility.equals("PUBLIC", ignoreCase = true)) "Public" else "Private"} • ${playlist.genre}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Default.PlayArrow, contentDescription = "Open playlist", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun HorizontalTrackShelf(
    title: String,
    tracks: List<VybesTrack>,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit
) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(tracks, key = { it.id }) { track ->
                Column(
                    modifier = Modifier
                        .width(134.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPlayTrack(track, tracks) }
                ) {
                    MusicArtworkThumb(track.artworkUrl, track.title, 134.dp, 14.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(track.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artistName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(title: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        TextButton(onClick = onAction) { Text(actionLabel) }
    }
}

@Composable
private fun MusicTrackRowItem(
    track: VybesTrack,
    isPlayingCurrent: Boolean,
    isLiked: Boolean,
    badgeText: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onDownload: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        onClick = { if (enabled) onClick() },
        shape = RoundedCornerShape(14.dp),
        color = if (isPlayingCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isPlayingCurrent) 1.dp else 0.dp,
                color = if (isPlayingCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MusicArtworkThumb(track.artworkUrl, track.title, 48.dp, 10.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${track.displayArtists()} • ${formatMusicTime(track.durationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
            IconButton(onClick = onToggleLike) {
                Icon(
                    imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isLiked) "Unlike" else "Like",
                    tint = if (isLiked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More track options")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Play Next") },
                        leadingIcon = { Icon(Icons.Default.QueuePlayNext, null) },
                        onClick = {
                            menuExpanded = false
                            onPlayNext()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Queue") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                        onClick = {
                            menuExpanded = false
                            onAddToQueue()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Playlist") },
                        leadingIcon = { Icon(Icons.Default.PlaylistAdd, null) },
                        onClick = {
                            menuExpanded = false
                            onAddToPlaylist()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (track.downloadAllowed) "Download Offline" else "Download Restricted") },
                        leadingIcon = { Icon(Icons.Default.Download, null) },
                        onClick = {
                            menuExpanded = false
                            onDownload()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share to VYBES") },
                        leadingIcon = { Icon(Icons.Default.Share, null) },
                        onClick = {
                            menuExpanded = false
                            onShare()
                        }
                    )
                }
            }
        }
    }
}
