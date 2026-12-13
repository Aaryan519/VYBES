package com.example.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.FollowedArtist
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.MusicActivity
import com.example.data.model.OfflineStorageSummary
import com.example.data.model.SavedAlbum
import com.example.data.model.SavedMusicTrack
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import com.example.music.downloads.DownloadTaskState
import com.example.music.downloads.OfflineDownloadSettings
import com.example.music.playback.MusicPlayerState
import com.example.music.provider.ProviderArtistDiscography
import com.example.music.provider.ProviderAvailability
import com.example.music.provider.ProviderDescriptor
import com.example.music.provider.ProviderHomeBundle
import com.example.music.provider.ProviderLyricsPayload
import com.example.music.provider.ProviderTrackResult
import com.example.music.provider.UnifiedSearchSnapshot
import com.example.music.recommendation.MusicDiscoveryBundle
import java.util.Locale

private enum class MusicMainTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    SEARCH("Search", Icons.Rounded.Search),
    LIBRARY("Library", Icons.Rounded.LibraryMusic)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VybesMusicScreen(
    currentUserId: String,
    isAdminOrOwner: Boolean,
    playerState: MusicPlayerState,
    discoveryBundle: MusicDiscoveryBundle,
    globalChartsBundle: ProviderHomeBundle = ProviderHomeBundle(providerId = "DEEZER_GLOBAL_CATALOG"),
    allCatalogTracks: List<VybesTrack>,
    allArtists: List<MusicArtist>,
    allAlbums: List<MusicAlbum>,
    likedSongs: List<SavedMusicTrack>,
    savedAlbums: List<SavedAlbum>,
    followedArtists: List<FollowedArtist>,
    myPlaylists: List<VybesPlaylist>,
    publicPlaylists: List<VybesPlaylist>,
    featuredPlaylists: List<VybesPlaylist> = emptyList(),
    listeningHistory: List<SavedMusicTrack>,
    friendsActivity: List<MusicActivity>,
    activityVisibility: String,
    searchQuery: String,
    searchSnapshot: UnifiedSearchSnapshot,
    searchLoading: Boolean,
    hasMoreSearchResults: Boolean = false,
    recentSearches: List<String>,
    searchSuggestions: List<String>,
    providerDescriptors: List<ProviderDescriptor>,
    providersRefreshing: Boolean,
    downloadsMap: Map<String, DownloadTaskState>,
    downloadSettings: OfflineDownloadSettings,
    storageSummary: OfflineStorageSummary,
    activeArtistDiscography: ProviderArtistDiscography? = null,
    authorizedMatchBusy: Boolean = false,
    userDisplayName: String = "",
    isRefreshingDiscovery: Boolean = false,
    onSearchQueryChange: (String) -> Unit,
    onExecuteSearch: (String) -> Unit,
    onLoadMoreSearch: () -> Unit = {},
    onClearRecentSearches: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onRefreshProviders: () -> Unit,
    onResumeCurrentTrack: () -> Unit = {},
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
    onCreatePlaylist: (String, String, String, String, Boolean, Boolean) -> Unit,
    onUpdatePlaylist: (String, String, String, String, String, Boolean, Boolean) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddTrackToPlaylist: (String, VybesTrack) -> Unit,
    onRemoveTrackFromPlaylist: (String, String) -> Unit,
    onShareTrack: (VybesTrack) -> Unit,
    onShareAlbum: (MusicAlbum) -> Unit,
    onSharePlaylist: (VybesPlaylist) -> Unit,
    onSetActivityVisibility: (String) -> Unit,
    onClearListeningHistory: () -> Unit = {},
    onInspectArtist: (MusicArtist) -> Unit = {},
    onInspectAlbum: (MusicAlbum) -> Unit = {},
    onInspectPlaylist: (VybesPlaylist) -> Unit = {},
    onFindAndPlayAuthorizedMatch: (VybesTrack) -> Unit = {},
    onFetchLyricsPreview: (VybesTrack, (ProviderLyricsPayload?) -> Unit) -> Unit = { _, cb -> cb(null) },
    onOpenOfficialYouTube: (VybesTrack) -> Unit = {},
    onOpenAdminStudio: () -> Unit,
    onOpenBulkUpload: () -> Unit = onOpenAdminStudio,
    selectedIndianLanguage: String = com.example.music.provider.IndianMusicLanguageHub.ALL_ID,
    indianLanguageShelves: Map<String, ProviderHomeBundle> = emptyMap(),
    isLoadingLanguageShelf: Boolean = false,
    onSelectIndianLanguage: (String) -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    var selectedTab by rememberSaveable { mutableStateOf(MusicMainTab.HOME) }
    var showSourcesSheet by remember { mutableStateOf(false) }
    var inspectedTrack by remember { mutableStateOf<Pair<VybesTrack, ProviderTrackResult?>?>(null) }
    var inspectedArtist by remember { mutableStateOf<MusicArtist?>(null) }
    var inspectedAlbum by remember { mutableStateOf<MusicAlbum?>(null) }
    var inspectedPlaylist by remember { mutableStateOf<VybesPlaylist?>(null) }
    var addToPlaylistTrack by remember { mutableStateOf<VybesTrack?>(null) }
    var showPlaylistEditor by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<VybesPlaylist?>(null) }

    val likedTrackIds = remember(likedSongs) {
        likedSongs.map { it.trackId.ifBlank { it.id } }.toSet()
    }
    val followedArtistIds = remember(followedArtists) {
        followedArtists.map { it.artistId.ifBlank { it.id } }.toSet()
    }
    val savedAlbumIds = remember(savedAlbums) {
        savedAlbums.map { it.albumId.ifBlank { it.id } }.toSet()
    }
    val healthyCount = remember(providerDescriptors) {
        providerDescriptors.count { it.availability == ProviderAvailability.CONFIGURED }
    }

    val accentSeed = playerState.currentTrack?.artworkUrl?.ifBlank { playerState.currentTrack.title } ?: "vybes_music"
    val washAccent = rememberArtworkAccentColor(accentSeed)

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .artworkRadialWash(accent = washAccent, background = cs.background, intensity = 0.16f)
            .testTag("vybes_music_root"),
        color = cs.background.copy(alpha = 0.92f)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 720.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding(),
                        containerColor = cs.surfaceContainerLowest
                    ) {
                        MusicMainTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("music_tab_${tab.name.lowercase(Locale.US)}")
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .statusBarsPadding()
                ) {
                    // Clean Top Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "VYBES MUSIC",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = cs.onBackground
                            )
                            Text(
                                text = "Free full-length streams & global discovery",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            MusicStatusPill(
                                healthyCount = healthyCount,
                                totalCount = providerDescriptors.size,
                                onClick = {
                                    onRefreshProviders()
                                    showSourcesSheet = true
                                }
                            )
                            IconButton(
                                onClick = onRefreshDiscovery,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh music catalog",
                                    tint = cs.onSurfaceVariant
                                )
                            }
                            if (isAdminOrOwner) {
                                FilledTonalButton(
                                    onClick = onOpenBulkUpload,
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = cs.primaryContainer,
                                        contentColor = cs.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("music_open_admin_studio_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudUpload,
                                        contentDescription = "Upload songs to VYBES Music",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Upload", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Phone Compact Top Tab Bar
                    if (!useRail) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MusicMainTab.entries.forEach { tab ->
                                FilterChip(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    leadingIcon = {
                                        Icon(tab.icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text(tab.label, fontWeight = FontWeight.SemiBold) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("music_tab_${tab.name.lowercase(Locale.US)}")
                                )
                            }
                        }
                    }

                    // Active Section Body
                    when (selectedTab) {
                        MusicMainTab.HOME -> VybesMusicHomeTab(
                            userDisplayName = userDisplayName,
                            playerState = playerState,
                            discoveryBundle = discoveryBundle,
                            globalChartsBundle = globalChartsBundle,
                            allCatalogTracks = allCatalogTracks,
                            allArtists = allArtists,
                            allAlbums = allAlbums,
                            featuredPlaylists = featuredPlaylists,
                            friendsActivity = friendsActivity,
                            likedTrackIds = likedTrackIds,
                            downloadsMap = downloadsMap,
                            isRefreshing = isRefreshingDiscovery,
                            onResumeCurrentTrack = onResumeCurrentTrack,
                            onPlayTrack = onPlayTrack,
                            onShufflePlay = onShufflePlay,
                            onToggleLike = onToggleLike,
                            onOpenTrackSheet = { t, res -> inspectedTrack = t to res },
                            onOpenArtist = { artist ->
                                inspectedArtist = artist
                                onInspectArtist(artist)
                            },
                            onOpenAlbum = { album ->
                                inspectedAlbum = album
                                onInspectAlbum(album)
                            },
                            onOpenPlaylist = { pl ->
                                inspectedPlaylist = pl
                                onInspectPlaylist(pl)
                            },
                            onQuickGlobalSearch = { query ->
                                selectedTab = MusicMainTab.SEARCH
                                onSearchQueryChange(query)
                                onExecuteSearch(query)
                            },
                            onRefreshDiscovery = onRefreshDiscovery,
                            isAdminOrOwner = isAdminOrOwner,
                            onOpenSingleUpload = onOpenAdminStudio,
                            onOpenBulkUpload = onOpenBulkUpload,
                            selectedIndianLanguage = selectedIndianLanguage,
                            indianLanguageShelves = indianLanguageShelves,
                            isLoadingLanguageShelf = isLoadingLanguageShelf,
                            onSelectIndianLanguage = onSelectIndianLanguage
                        )

                        MusicMainTab.SEARCH -> VybesMusicSearchTab(
                            searchQuery = searchQuery,
                            searchSnapshot = searchSnapshot,
                            searchLoading = searchLoading,
                            hasMoreResults = hasMoreSearchResults,
                            recentSearches = recentSearches,
                            searchSuggestions = searchSuggestions,
                            playerState = playerState,
                            likedTrackIds = likedTrackIds,
                            downloadsMap = downloadsMap,
                            onSearchQueryChange = onSearchQueryChange,
                            onExecuteSearch = onExecuteSearch,
                            onLoadMoreSearch = onLoadMoreSearch,
                            onClearRecentSearches = onClearRecentSearches,
                            onPlayTrack = onPlayTrack,
                            onToggleLike = onToggleLike,
                            onOpenTrackSheet = { t, res -> inspectedTrack = t to res },
                            onOpenArtist = { artist ->
                                inspectedArtist = artist
                                onInspectArtist(artist)
                            },
                            onOpenAlbum = { album ->
                                inspectedAlbum = album
                                onInspectAlbum(album)
                            },
                            onOpenPlaylist = { pl ->
                                inspectedPlaylist = pl
                                onInspectPlaylist(pl)
                            }
                        )

                        MusicMainTab.LIBRARY -> VybesMusicLibraryTab(
                            likedSongs = likedSongs,
                            savedAlbums = savedAlbums,
                            followedArtists = followedArtists,
                            myPlaylists = myPlaylists,
                            publicPlaylists = publicPlaylists,
                            listeningHistory = listeningHistory,
                            allCatalogTracks = allCatalogTracks,
                            playerState = playerState,
                            activityVisibility = activityVisibility,
                            downloadsMap = downloadsMap,
                            downloadSettings = downloadSettings,
                            storageSummary = storageSummary,
                            onPlayTrack = onPlayTrack,
                            onShufflePlay = onShufflePlay,
                            onToggleLike = onToggleLike,
                            onOpenTrackSheet = { t -> inspectedTrack = t to null },
                            onOpenArtist = { artist ->
                                inspectedArtist = artist
                                onInspectArtist(artist)
                            },
                            onOpenAlbum = { album ->
                                inspectedAlbum = album
                                onInspectAlbum(album)
                            },
                            onOpenPlaylist = { pl ->
                                inspectedPlaylist = pl
                                onInspectPlaylist(pl)
                            },
                            onOpenCreatePlaylist = {
                                editingPlaylist = null
                                showPlaylistEditor = true
                            },
                            onSetActivityVisibility = onSetActivityVisibility,
                            onClearListeningHistory = onClearListeningHistory,
                            onPauseDownload = onPauseDownload,
                            onResumeDownload = onResumeDownload,
                            onCancelDownload = onCancelDownload,
                            onVerifyDownload = onVerifyDownload,
                            onClearAllDownloads = onClearAllDownloads,
                            onUpdateDownloadSettings = onUpdateDownloadSettings
                        )
                    }
                }
            }
        }
    }

    // Modal Sheets
    if (showSourcesSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSourcesSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            ProviderStatusSheetContent(
                descriptors = providerDescriptors,
                isRefreshing = providersRefreshing,
                onRefresh = onRefreshProviders
            )
        }
    }

    inspectedTrack?.let { (track, result) ->
        ModalBottomSheet(
            onDismissRequest = { inspectedTrack = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            TrackDetailsSheetContent(
                track = track,
                result = result,
                isLiked = likedTrackIds.contains(track.id),
                authorizedMatchBusy = authorizedMatchBusy,
                onPlayNow = {
                    inspectedTrack = null
                    onPlayTrack(track, allCatalogTracks)
                },
                onFindAuthorizedMatch = { onFindAndPlayAuthorizedMatch(track) },
                onOpenOfficialYouTube = { onOpenOfficialYouTube(track) },
                onPlayNext = {
                    onPlayNext(track)
                    inspectedTrack = null
                },
                onAddToQueue = {
                    onAddToQueue(track)
                    inspectedTrack = null
                },
                onToggleLike = { onToggleLike(track) },
                onAddToPlaylist = {
                    inspectedTrack = null
                    addToPlaylistTrack = track
                },
                onDownload = {
                    onStartDownload(track)
                    inspectedTrack = null
                },
                onShare = {
                    inspectedTrack = null
                    onShareTrack(track)
                },
                onFetchLyricsPreview = onFetchLyricsPreview
            )
        }
    }

    inspectedArtist?.let { artist ->
        val fallbackTracks = remember(allCatalogTracks, artist.id, artist.name) {
            allCatalogTracks.filter {
                it.artistId == artist.id || it.artistName.equals(artist.name, ignoreCase = true)
            }
        }
        ModalBottomSheet(
            onDismissRequest = { inspectedArtist = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            ArtistDetailSheetContent(
                artist = artist,
                discography = activeArtistDiscography,
                fallbackTracks = fallbackTracks,
                isFollowed = followedArtistIds.contains(artist.id),
                likedTrackIds = likedTrackIds,
                onToggleFollow = { onToggleFollowArtist(artist) },
                onPlayTrack = { t, q ->
                    inspectedArtist = null
                    onPlayTrack(t, q)
                },
                onToggleLike = onToggleLike,
                onOpenTrackSheet = { t, res ->
                    inspectedArtist = null
                    inspectedTrack = t to res
                },
                onOpenAlbum = { alb ->
                    inspectedArtist = null
                    inspectedAlbum = alb
                    onInspectAlbum(alb)
                }
            )
        }
    }

    inspectedAlbum?.let { album ->
        val albumTracks = remember(allCatalogTracks, album.id, album.title) {
            allCatalogTracks.filter {
                it.albumId == album.id || (album.title.isNotBlank() && it.albumTitle.equals(album.title, ignoreCase = true))
            }
        }
        ModalBottomSheet(
            onDismissRequest = { inspectedAlbum = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            AlbumDetailSheetContent(
                album = album,
                tracks = albumTracks,
                isSaved = savedAlbumIds.contains(album.id),
                likedTrackIds = likedTrackIds,
                onToggleSave = { onToggleSaveAlbum(album) },
                onPlayTrack = { t, q ->
                    inspectedAlbum = null
                    onPlayTrack(t, q)
                },
                onShufflePlay = { q ->
                    inspectedAlbum = null
                    onShufflePlay(q)
                },
                onToggleLike = onToggleLike,
                onOpenTrackSheet = { t ->
                    inspectedAlbum = null
                    inspectedTrack = t to null
                },
                onShare = { onShareAlbum(album) }
            )
        }
    }

    inspectedPlaylist?.let { basePlaylist ->
        val livePlaylist = (myPlaylists + publicPlaylists + featuredPlaylists)
            .firstOrNull { it.id == basePlaylist.id } ?: basePlaylist
        val catalogById = remember(allCatalogTracks) { allCatalogTracks.associateBy { it.id } }
        val plTracks = remember(livePlaylist.tracks, catalogById) {
            livePlaylist.tracks.mapNotNull { catalogById[it] }
        }
        ModalBottomSheet(
            onDismissRequest = { inspectedPlaylist = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            PlaylistDetailSheetContent(
                playlist = livePlaylist,
                tracks = plTracks,
                isOwner = livePlaylist.ownerId == currentUserId,
                likedTrackIds = likedTrackIds,
                onPlayTrack = { t, q ->
                    inspectedPlaylist = null
                    onPlayTrack(t, q)
                },
                onShufflePlay = { q ->
                    inspectedPlaylist = null
                    onShufflePlay(q)
                },
                onToggleLike = onToggleLike,
                onOpenTrackSheet = { t ->
                    inspectedPlaylist = null
                    inspectedTrack = t to null
                },
                onRemoveTrack = { trackId -> onRemoveTrackFromPlaylist(livePlaylist.id, trackId) },
                onEditPlaylist = {
                    inspectedPlaylist = null
                    editingPlaylist = livePlaylist
                    showPlaylistEditor = true
                },
                onDeletePlaylist = {
                    onDeletePlaylist(livePlaylist.id)
                    inspectedPlaylist = null
                },
                onShare = { onSharePlaylist(livePlaylist) }
            )
        }
    }

    addToPlaylistTrack?.let { tr ->
        AddToPlaylistDialog(
            track = tr,
            playlists = myPlaylists,
            onSelectPlaylist = { pl -> onAddTrackToPlaylist(pl.id, tr) },
            onCreateNewPlaylist = { title ->
                onCreatePlaylist(title, "Curated on VYBES MUSIC", tr.genre, tr.artworkUrl, true, false)
            },
            onDismiss = { addToPlaylistTrack = null }
        )
    }

    if (showPlaylistEditor) {
        PlaylistEditorDialog(
            initialPlaylist = editingPlaylist,
            onDismiss = {
                showPlaylistEditor = false
                editingPlaylist = null
            },
            onSave = { title, desc, genre, coverUrl, isPublic, collab ->
                val target = editingPlaylist
                if (target == null) {
                    onCreatePlaylist(title, desc, genre, coverUrl, isPublic, collab)
                } else {
                    onUpdatePlaylist(target.id, title, desc, genre, coverUrl, isPublic, collab)
                }
            }
        )
    }
}
