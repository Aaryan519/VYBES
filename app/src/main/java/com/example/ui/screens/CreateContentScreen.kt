package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.MediaUtils
import com.example.data.VybesMediaImage
import com.example.data.model.VybesTrack
import com.example.ui.components.VybesMusicTrackCard
import com.example.ui.components.VybesTrackPickerDialog
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.viewmodel.VybesMainViewModel
import kotlinx.coroutines.launch

enum class CreateMode(val label: String) {
    POST("Create Post"),
    STORY("Create Story"),
    REEL("Create Reel"),
    MUSIC("Share Music"),
    PLAYLIST("Playlist Post")
}

@Composable
fun CreateContentScreen(
    viewModel: VybesMainViewModel,
    initialMode: CreateMode = CreateMode.POST,
    onClose: () -> Unit,
    onOpenAdminMusicUpload: ((bulkMode: Boolean) -> Unit)? = null
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val appConfig by viewModel.appConfig.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val catalogTracks by viewModel.catalogTracks.collectAsStateWithLifecycle()

    var mode by remember { mutableStateOf(initialMode) }
    var caption by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var stickerTag by remember { mutableStateOf("") }
    var visibility by remember { mutableStateOf("PUBLIC") }
    var selectedMediaUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedVideoUrl by remember { mutableStateOf("") }
    var attachedTrack by remember { mutableStateOf<VybesTrack?>(null) }

    // Playlist-specific fields
    var playlistTitle by remember { mutableStateOf("") }
    var playlistGenre by remember { mutableStateOf("Electronic") }
    var playlistTracksRaw by remember { mutableStateOf("") }
    var playlistCollaborative by remember { mutableStateOf(true) }

    var showMusicPicker by remember { mutableStateOf(false) }
    var isProcessingMedia by remember { mutableStateOf(false) }
    var isPublishing by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // Zero-permission Android Photo Picker (Multiple Images for Carousel/Post)
    val multiPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                isProcessingMedia = true
                errorText = null
                val compressed = uris.mapNotNull { MediaUtils.uriToCompressedDataUri(context, it) }
                if (compressed.isNotEmpty()) {
                    selectedMediaUrls = compressed
                } else {
                    errorText = "Unable to decode selected image(s)."
                }
                isProcessingMedia = false
            }
        }
    }

    // Zero-permission Android Photo Picker (Single Image or Video for Story/Reel)
    val singleMediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessingMedia = true
                errorText = null
                val mime = context.contentResolver.getType(uri).orEmpty()
                if (mime.startsWith("video/")) {
                    selectedVideoUrl = uri.toString()
                    val thumb = MediaUtils.extractVideoThumbnailDataUri(context, uri)
                        ?: MediaUtils.PRESET_ELECTRONIC
                    selectedMediaUrls = listOf(thumb)
                } else {
                    val compressed = MediaUtils.uriToCompressedDataUri(context, uri)
                    if (compressed != null) selectedMediaUrls = listOf(compressed)
                    else errorText = "Unable to process selected media."
                }
                isProcessingMedia = false
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close creator")
                    }
                    Text("VYBES Studio", style = MaterialTheme.typography.titleLarge)
                }
                Button(
                    onClick = {
                        val me = myProfile
                        if (me == null) {
                            errorText = "Profile still loading. Please try again."
                            return@Button
                        }
                        if (!isAdmin) {
                            when (mode) {
                                CreateMode.POST, CreateMode.MUSIC, CreateMode.PLAYLIST -> if (!appConfig.allowNewPosts) {
                                    errorText = "New posts are temporarily paused by the VYBES team."
                                    return@Button
                                }
                                CreateMode.STORY -> if (!appConfig.allowStories) {
                                    errorText = "Stories are temporarily paused by the VYBES team."
                                    return@Button
                                }
                                CreateMode.REEL -> if (!appConfig.allowReels) {
                                    errorText = "Reels are temporarily paused by the VYBES team."
                                    return@Button
                                }
                            }
                        }
                        scope.launch {
                            isPublishing = true
                            errorText = null
                            val primaryMedia = selectedMediaUrls.firstOrNull().orEmpty()
                            val result = when (mode) {
                                CreateMode.POST -> {
                                    if (caption.isBlank() && selectedMediaUrls.isEmpty() && attachedTrack == null) {
                                        Result.failure(IllegalArgumentException("Add a photo, caption, or music track."))
                                    } else {
                                        viewModel.repo.createPost(
                                            author = me,
                                            mediaType = if (selectedMediaUrls.size > 1) "CAROUSEL" else "PHOTO",
                                            mediaUrl = primaryMedia,
                                            mediaUrls = selectedMediaUrls,
                                            videoUrl = "",
                                            caption = caption,
                                            location = location,
                                            trackTitle = attachedTrack?.title.orEmpty(),
                                            trackArtist = attachedTrack?.artistName.orEmpty(),
                                            trackAlbumArt = attachedTrack?.artworkUrl.orEmpty(),
                                            trackSpotifyUrl = attachedTrack?.audioUrl.orEmpty(),
                                            visibility = visibility
                                        ).map { Unit }
                                    }
                                }
                                CreateMode.STORY -> {
                                    if (caption.isBlank() && primaryMedia.isBlank() && attachedTrack == null) {
                                        Result.failure(IllegalArgumentException("Add media, text, or music to your 24h story."))
                                    } else {
                                        viewModel.repo.createStory(
                                            author = me,
                                            mediaUrl = primaryMedia.ifBlank { MediaUtils.PRESET_HERO },
                                            mediaType = if (selectedVideoUrl.isNotBlank()) "VIDEO" else if (primaryMedia.isNotBlank()) "PHOTO" else "TEXT",
                                            overlayText = caption,
                                            stickerTag = stickerTag,
                                            trackTitle = attachedTrack?.title.orEmpty(),
                                            trackArtist = attachedTrack?.artistName.orEmpty(),
                                            trackAlbumArt = attachedTrack?.artworkUrl.orEmpty(),
                                            trackSpotifyUrl = attachedTrack?.audioUrl.orEmpty(),
                                            visibility = visibility
                                        ).map { Unit }
                                    }
                                }
                                CreateMode.REEL -> {
                                    viewModel.repo.createPost(
                                        author = me,
                                        mediaType = "REEL",
                                        mediaUrl = primaryMedia.ifBlank { MediaUtils.PRESET_ELECTRONIC },
                                        mediaUrls = emptyList(),
                                        videoUrl = selectedVideoUrl,
                                        caption = caption.ifBlank { "New Vybes Reel #reels #music" },
                                        location = location,
                                        trackTitle = attachedTrack?.title.orEmpty(),
                                        trackArtist = attachedTrack?.artistName.orEmpty(),
                                        trackAlbumArt = attachedTrack?.artworkUrl.orEmpty(),
                                        trackSpotifyUrl = attachedTrack?.audioUrl.orEmpty(),
                                        visibility = "PUBLIC"
                                    ).map { Unit }
                                }
                                CreateMode.MUSIC -> {
                                    val track = attachedTrack
                                    if (track == null) {
                                        Result.failure(IllegalArgumentException("Attach a VYBES MUSIC track first."))
                                    } else {
                                        viewModel.repo.createPost(
                                            author = me,
                                            mediaType = "MUSIC_POST",
                                            mediaUrl = primaryMedia.ifBlank { track.artworkUrl.ifBlank { MediaUtils.PRESET_MUSIC_BANNER } },
                                            mediaUrls = emptyList(),
                                            videoUrl = "",
                                            caption = caption.ifBlank { "Spinning ${track.title} by ${track.artistName} #nowplaying" },
                                            location = location,
                                            trackTitle = track.title,
                                            trackArtist = track.artistName,
                                            trackAlbumArt = track.artworkUrl,
                                            trackSpotifyUrl = track.audioUrl,
                                            visibility = visibility
                                        ).map { Unit }
                                    }
                                }
                                CreateMode.PLAYLIST -> {
                                    if (playlistTitle.isBlank()) {
                                        Result.failure(IllegalArgumentException("Enter a playlist title."))
                                    } else {
                                        val tracks = playlistTracksRaw.lines().map { it.trim() }.filter { it.isNotBlank() }
                                        val created = viewModel.musicRepo.createVybesPlaylist(
                                            owner = me,
                                            title = playlistTitle,
                                            description = caption,
                                            genre = playlistGenre,
                                            coverUrl = primaryMedia.ifBlank { MediaUtils.PRESET_MUSIC_BANNER },
                                            visibility = visibility,
                                            collaborative = playlistCollaborative,
                                            tracks = tracks
                                        )
                                        if (created.isSuccess) {
                                            viewModel.repo.createPost(
                                                author = me,
                                                mediaType = "PLAYLIST_POST",
                                                mediaUrl = primaryMedia.ifBlank { MediaUtils.PRESET_MUSIC_BANNER },
                                                mediaUrls = emptyList(),
                                                videoUrl = "",
                                                caption = "New playlist: $playlistTitle — ${caption.ifBlank { "#playlist #${playlistGenre.lowercase()}" }}",
                                                location = "",
                                                trackTitle = playlistTitle,
                                                trackArtist = "$playlistGenre Playlist (${tracks.size} tracks)",
                                                trackAlbumArt = primaryMedia,
                                                trackSpotifyUrl = "",
                                                visibility = "PUBLIC"
                                            ).map { Unit }
                                        } else {
                                            created.map { Unit }
                                        }
                                    }
                                }
                            }
                            isPublishing = false
                            result.onSuccess {
                                viewModel.showMessage("${mode.label} published!")
                                onClose()
                            }.onFailure { err ->
                                errorText = err.localizedMessage ?: "Publishing failed."
                            }
                        }
                    },
                    enabled = !isPublishing && !isProcessingMedia,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = Color(0xFF052E16)),
                    modifier = Modifier.testTag("publish_content_button")
                ) {
                    if (isPublishing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.Black)
                    } else {
                        Text("Publish")
                    }
                }
            }

            if (isProcessingMedia || isPublishing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = ElectricGreen)
            }

            // 5 Creation Mode Selector
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(CreateMode.entries) { entry ->
                    FilterChip(
                        selected = mode == entry,
                        onClick = { mode = entry },
                        label = { Text(entry.label) },
                        leadingIcon = {
                            val icon = when (entry) {
                                CreateMode.POST -> Icons.Rounded.PhotoLibrary
                                CreateMode.STORY -> Icons.Rounded.AutoAwesome
                                CreateMode.REEL -> Icons.Rounded.SlowMotionVideo
                                CreateMode.MUSIC -> Icons.Rounded.LibraryMusic
                                CreateMode.PLAYLIST -> Icons.Rounded.QueueMusic
                            }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!errorText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorText!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (isAdmin && mode == CreateMode.MUSIC && onOpenAdminMusicUpload != null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_admin_upload_songs_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Admin: Upload Songs to VYBES Music",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Upload 1 song or bulk import 500+ songs from a folder, CSV, JSON, or direct links to stream worldwide.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onOpenAdminMusicUpload(true) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricGreen,
                                        contentColor = Color.Black
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("create_open_bulk_upload_btn")
                                ) {
                                    Text("Bulk Upload (500+)", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { onOpenAdminMusicUpload(false) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("create_open_single_upload_btn")
                                ) {
                                    Text("Single Song", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Media Picker & Live Preview
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Visual Media", style = MaterialTheme.typography.titleSmall)
                            OutlinedButton(
                                onClick = {
                                    when (mode) {
                                        CreateMode.POST -> multiPhotoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                        CreateMode.REEL -> singleMediaPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                        )
                                        else -> singleMediaPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("pick_media_button")
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (mode == CreateMode.POST) "Pick Photos (up to 5)" else "Pick Media")
                            }
                        }

                        if (selectedMediaUrls.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(selectedMediaUrls) { uri ->
                                    VybesMediaImage(
                                        url = uri,
                                        contentDescription = "Selected media preview",
                                        modifier = Modifier
                                            .height(140.dp)
                                            .aspectRatio(4f / 3f)
                                            .clip(RoundedCornerShape(14.dp))
                                    )
                                }
                            }
                        } else {
                            // Quick studio visual presets
                            Text("Or pick a Vybes Studio backdrop", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    MediaUtils.PRESET_MUSIC_BANNER to R.drawable.img_music_banner_1796054986973,
                                    MediaUtils.PRESET_HIPHOP to R.drawable.img_community_hiphop_1796054990211,
                                    MediaUtils.PRESET_ELECTRONIC to R.drawable.img_community_electronic_1796054990247,
                                    MediaUtils.PRESET_HERO to R.drawable.img_vybes_hero_1796054990654
                                ).forEach { (presetKey, _) ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(64.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { selectedMediaUrls = listOf(presetKey) }
                                    ) {
                                        VybesMediaImage(url = presetKey, contentDescription = "Preset artwork", modifier = Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }
                }

                // Mode-Specific Form Fields
                if (mode == CreateMode.PLAYLIST) {
                    OutlinedTextField(
                        value = playlistTitle,
                        onValueChange = { playlistTitle = it },
                        label = { Text("Playlist Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("playlist_title_input")
                    )
                    OutlinedTextField(
                        value = playlistGenre,
                        onValueChange = { playlistGenre = it },
                        label = { Text("Genre (e.g. Electronic, Hip-Hop, Indie)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = playlistTracksRaw,
                        onValueChange = { playlistTracksRaw = it },
                        label = { Text("Tracks (one per line: Song — Artist)") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Allow collaborators to add tracks", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = playlistCollaborative, onCheckedChange = { playlistCollaborative = it })
                    }
                }

                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = {
                        Text(
                            when (mode) {
                                CreateMode.STORY -> "Story Overlay Text"
                                CreateMode.PLAYLIST -> "Playlist Description"
                                else -> "Caption & #hashtags"
                            }
                        )
                    },
                    placeholder = { Text("Write your vibe… add #electronic #latehours") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("create_caption_input")
                )

                if (mode == CreateMode.STORY) {
                    OutlinedTextField(
                        value = stickerTag,
                        onValueChange = { stickerTag = it },
                        label = { Text("Sticker Tag (e.g. 🎧 NOW VIBING, 🔥 LIVE SET)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (mode != CreateMode.PLAYLIST) {
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Location (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // VYBES MUSIC Track Attachment
                if (mode != CreateMode.PLAYLIST) {
                    if (attachedTrack != null) {
                        VybesMusicTrackCard(
                            title = attachedTrack!!.title,
                            artist = attachedTrack!!.artistName,
                            albumArtUrl = attachedTrack!!.artworkUrl,
                            compact = true
                        )
                    }
                    OutlinedButton(
                        onClick = { showMusicPicker = true },
                        modifier = Modifier.fillMaxWidth().testTag("attach_vybes_music_button"),
                        border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = ElectricGreen)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (attachedTrack == null) "Attach VYBES MUSIC Track" else "Change VYBES MUSIC Track",
                            color = ElectricGreen
                        )
                    }
                }

                // Visibility Selector
                Text("Visibility", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val options = if (mode == CreateMode.STORY) listOf("PUBLIC", "FOLLOWERS", "CLOSE_FRIENDS")
                    else listOf("PUBLIC", "FOLLOWERS")
                    options.forEach { opt ->
                        FilterChip(
                            selected = visibility == opt,
                            onClick = { visibility = opt },
                            label = { Text(opt.replace("_", " ")) }
                        )
                    }
                }
            }
        }
    }

    if (showMusicPicker) {
        VybesTrackPickerDialog(
            catalogTracks = catalogTracks,
            onSelect = { attachedTrack = it },
            onDismiss = { showMusicPicker = false },
            onRemoteSearch = viewModel::searchTracksLiveForPicker
        )
    }
}
