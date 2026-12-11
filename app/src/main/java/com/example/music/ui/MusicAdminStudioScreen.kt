package com.example.music.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Unpublished
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Checkbox
import com.example.data.model.AudioProcessingJob
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicAuditLog
import com.example.data.model.MusicGenre
import com.example.data.model.TeamMember
import com.example.data.model.VybesTrack
import com.example.music.playback.AudioProcessingPipeline
import com.example.music.playback.AudioUploadValidationResult
import com.example.music.playback.MusicPlaybackTelemetry
import com.example.music.provider.ProviderAvailability
import com.example.music.provider.ProviderDescriptor
import kotlinx.coroutines.launch

/**
 * Admin-Only Music Management Studio for VYBES Music.
 *
 * Security:
 * - Defense-in-depth UI access gate (`isAdmin || isAppOwner`) backed by Firestore rules (`isAppAdmin()`).
 * - Normal users can never upload, edit, publish, unpublish, or delete catalog music.
 * - Uses zero-permission Android SAF `OpenDocument` for audio inspection & `PickVisualMedia` for artwork.
 */
@Composable
fun MusicAdminStudioScreen(
    isAuthorizedAdmin: Boolean,
    tracks: List<VybesTrack>,
    albums: List<MusicAlbum>,
    genres: List<MusicGenre>,
    processingJobs: List<AudioProcessingJob>,
    auditLogs: List<MusicAuditLog>,
    onBack: () -> Unit,
    onUploadTrack: (
        title: String,
        artistName: String,
        albumTitle: String,
        genre: String,
        language: String,
        releaseDate: String,
        durationMs: Long,
        audioUrl: String,
        artworkUrl: String,
        downloadAllowed: Boolean,
        lyricsLrc: String,
        lyricsPlain: String,
        translationLang: String,
        translationText: String,
        inspection: AudioUploadValidationResult?
    ) -> Unit,
    onUpdateTrackMetadata: (trackId: String, title: String, artistName: String, albumTitle: String, genre: String, audioUrl: String, downloadAllowed: Boolean) -> Unit,
    onPublishToggle: (trackId: String, publish: Boolean) -> Unit,
    onDeleteTrack: (trackId: String) -> Unit,
    onSaveLyrics: (track: VybesTrack, lrc: String, plain: String, romanized: String, translationLang: String, translationText: String) -> Unit,
    onCreateAlbum: (title: String, artistName: String, genre: String, releaseDate: String, artworkUrl: String) -> Unit,
    onSaveGenre: (name: String, description: String) -> Unit,
    userMusicRole: String = if (isAuthorizedAdmin) "OWNER" else "USER",
    teamMembers: List<TeamMember> = emptyList(),
    providerDescriptors: List<ProviderDescriptor> = emptyList(),
    playbackTelemetry: MusicPlaybackTelemetry = MusicPlaybackTelemetry(),
    onAssignMusicRole: (userIdentifier: String, role: String) -> Unit = { _, _ -> },
    onRemoveMusicTeamMember: (userId: String) -> Unit = {},
    onRefreshProviders: () -> Unit = {}
) {
    BackHandler { onBack() }

    val normalizedRole = userMusicRole.uppercase()
    val canUploadAndPublish = normalizedRole in setOf("OWNER", "ADMIN", "MUSIC_ADMIN")
    val canEditMetadataAndLyrics = normalizedRole in setOf("OWNER", "ADMIN", "MUSIC_ADMIN", "MUSIC_EDITOR", "MODERATOR")
    val canDeleteCatalog = normalizedRole in setOf("OWNER", "ADMIN")
    val isOwner = normalizedRole == "OWNER"

    if (!isAuthorizedAdmin && !canEditMetadataAndLyrics) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Lock, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(14.dp))
                Text("Admin Access Required", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Only verified VYBES Music administrators and music editors can access catalog management or publish official lyrics.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))
                Button(onClick = onBack) { Text("Back to VYBES Music") }
            }
        }
        return
    }

    var selectedTab by remember { mutableIntStateOf(if (canUploadAndPublish) 0 else 1) }
    val tabs = buildList {
        add("Upload Audio")
        add("Catalog (${tracks.size})")
        add("Lyrics")
        add("Albums & Genres")
        add("Analytics & Monitor")
        if (isOwner) add("Music Team (${teamMembers.size})")
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("music_admin_studio_screen"),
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
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("admin_studio_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("VYBES Admin Music Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Role: $normalizedRole • ${if (canDeleteCatalog) "Full Catalog Control" else if (canUploadAndPublish) "Upload, Edit & Publish" else "Metadata & Lyrics Editor"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                items(tabs.indices.toList()) { idx ->
                    FilterChip(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        label = { Text(tabs[idx]) }
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when (selectedTab) {
                0 -> if (canUploadAndPublish) {
                    AdminUploadTrackTab(onUploadTrack = onUploadTrack)
                } else {
                    Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                            Text("Upload Restricted to Music Admin / Owner", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Your role ($normalizedRole) can edit track metadata and official lyrics in the Catalog and Lyrics tabs, but cannot upload new audio or publish tracks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                1 -> AdminCatalogManagerTab(
                    tracks = tracks,
                    canUploadAndPublish = canUploadAndPublish,
                    canDeleteCatalog = canDeleteCatalog,
                    onUpdateTrackMetadata = onUpdateTrackMetadata,
                    onPublishToggle = onPublishToggle,
                    onDeleteTrack = onDeleteTrack
                )
                2 -> AdminLyricsTab(tracks = tracks, onSaveLyrics = onSaveLyrics)
                3 -> AdminAlbumsGenresTab(
                    albums = albums,
                    genres = genres,
                    canCreateOrEdit = canUploadAndPublish,
                    onCreateAlbum = onCreateAlbum,
                    onSaveGenre = onSaveGenre
                )
                4 -> AdminAnalyticsAuditTab(
                    tracks = tracks,
                    processingJobs = processingJobs,
                    auditLogs = auditLogs,
                    providerDescriptors = providerDescriptors,
                    playbackTelemetry = playbackTelemetry,
                    onRefreshProviders = onRefreshProviders
                )
                5 -> if (isOwner) {
                    AdminMusicTeamTab(
                        teamMembers = teamMembers,
                        onAssignMusicRole = onAssignMusicRole,
                        onRemoveMusicTeamMember = onRemoveMusicTeamMember
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminUploadTrackTab(
    onUploadTrack: (
        title: String,
        artistName: String,
        albumTitle: String,
        genre: String,
        language: String,
        releaseDate: String,
        durationMs: Long,
        audioUrl: String,
        artworkUrl: String,
        downloadAllowed: Boolean,
        lyricsLrc: String,
        lyricsPlain: String,
        translationLang: String,
        translationText: String,
        inspection: AudioUploadValidationResult?
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("Electronic") }
    var language by remember { mutableStateOf("English") }
    var releaseDate by remember { mutableStateOf("2026-01-01") }
    var durationSeconds by remember { mutableStateOf("210") }
    var audioUrl by remember { mutableStateOf("") }
    var artworkUrl by remember { mutableStateOf("") }
    var downloadAllowed by remember { mutableStateOf(true) }
    var lyricsLrc by remember { mutableStateOf("") }
    var lyricsPlain by remember { mutableStateOf("") }
    var translationLang by remember { mutableStateOf("") }
    var translationText by remember { mutableStateOf("") }
    var inspection by remember { mutableStateOf<AudioUploadValidationResult?>(null) }
    var pickedArtworkUri by remember { mutableStateOf<Uri?>(null) }
    var rightsAttested by remember { mutableStateOf(false) }
    var formMessage by remember { mutableStateOf<String?>(null) }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val report = AudioProcessingPipeline.inspectLocalAudioUri(context, uri)
                inspection = report
                if (report.valid) {
                    if (title.isBlank()) title = report.extractedTitle.ifBlank { report.fileName.substringBeforeLast('.') }
                    if (artist.isBlank() && report.extractedArtist.isNotBlank()) artist = report.extractedArtist
                    if (report.durationMs > 0L) durationSeconds = (report.durationMs / 1000L).toString()
                    if (audioUrl.isBlank()) audioUrl = uri.toString()
                    formMessage = "Verified ${report.detectedFormat?.formatId ?: "AUDIO"} (${report.bitrateKbps} kbps) • SHA-256 ready"
                } else {
                    formMessage = report.errorReason ?: "Unsupported or invalid audio file"
                }
            }
        }
    }

    val artworkPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            pickedArtworkUri = uri
            artworkUrl = uri.toString()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Upload & Transcode Master Audio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = "Supported: MP3, WAV, FLAC, AAC, M4A, OGG/Opus, WMA (max 100 MB). Magic-byte validated with non-upscaling HLS ladder.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { audioPicker.launch(arrayOf("audio/*")) },
                modifier = Modifier.weight(1f).testTag("admin_pick_audio_btn")
            ) {
                Icon(Icons.Default.AudioFile, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Select Audio File")
            }
            OutlinedButton(
                onClick = { artworkPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.weight(1f).testTag("admin_pick_artwork_btn")
            ) {
                Icon(Icons.Default.Image, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (pickedArtworkUri != null) "Artwork Picked" else "Pick Artwork")
            }
        }

        inspection?.let { rep ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (rep.valid) "Audio Validation Passed: ${rep.detectedFormat?.formatId ?: "AUDIO"}" else "Validation Failed",
                        fontWeight = FontWeight.Bold,
                        color = if (rep.valid) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                    )
                    Text("File: ${rep.fileName} (${rep.sizeBytes / 1024} KB)", style = MaterialTheme.typography.bodySmall)
                    if (rep.valid) {
                        Text("HLS Ladder: ${rep.allowedQualities.joinToString(", ")}", style = MaterialTheme.typography.labelSmall)
                        Text("SHA-256: ${rep.sha256Checksum.take(24)}...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (!rep.errorReason.isNullOrBlank()) {
                        Text(rep.errorReason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Song Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("admin_track_title_input"))
        OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("admin_track_artist_input"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Album") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = language, onValueChange = { language = it }, label = { Text("Language") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = releaseDate, onValueChange = { releaseDate = it }, label = { Text("Release Date") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = durationSeconds, onValueChange = { durationSeconds = it.filter(Char::isDigit) }, label = { Text("Sec") }, singleLine = true, modifier = Modifier.width(84.dp))
        }
        OutlinedTextField(value = audioUrl, onValueChange = { audioUrl = it }, label = { Text("Authorized HTTPS / HLS / Original Audio URL *") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("admin_track_audio_url_input"))
        OutlinedTextField(value = artworkUrl, onValueChange = { artworkUrl = it }, label = { Text("Artwork HTTPS URL (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Allow Licensed Offline Downloads", fontWeight = FontWeight.Medium)
                Text("Enable only when offline caching rights are verified", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = downloadAllowed, onCheckedChange = { downloadAllowed = it })
        }

        OutlinedTextField(
            value = lyricsLrc,
            onValueChange = { lyricsLrc = it },
            label = { Text("Synchronized LRC Lyrics (optional, e.g. [00:12.00] Line)") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = lyricsPlain,
            onValueChange = { lyricsPlain = it },
            label = { Text("Plain Lyrics (optional)") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = translationLang, onValueChange = { translationLang = it }, label = { Text("Translation Lang") }, singleLine = true, modifier = Modifier.width(140.dp))
            OutlinedTextField(value = translationText, onValueChange = { translationText = it }, label = { Text("Translated Lyrics") }, singleLine = true, modifier = Modifier.weight(1f))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = rightsAttested,
                onCheckedChange = { rightsAttested = it },
                modifier = Modifier.testTag("admin_rights_attestation_checkbox")
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Rights Attestation: I confirm VYBES or the verified rights holder holds authorized streaming rights for this audio file.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        formMessage?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }

        Button(
            onClick = {
                if (title.isBlank() || artist.isBlank() || audioUrl.isBlank()) {
                    formMessage = "Title, artist, and authorized audio URL are required."
                } else if (!rightsAttested) {
                    formMessage = "Please confirm the Rights Attestation checkbox before publishing."
                } else {
                    val durMs = (durationSeconds.toLongOrNull() ?: 210L).coerceAtLeast(10L) * 1000L
                    onUploadTrack(
                        title.trim(), artist.trim(), album.trim(), genre.trim().ifBlank { "Electronic" },
                        language.trim().ifBlank { "English" }, releaseDate.trim().ifBlank { "2026-01-01" },
                        durMs, audioUrl.trim(), artworkUrl.trim(), downloadAllowed,
                        lyricsLrc.trim(), lyricsPlain.trim(), translationLang.trim(), translationText.trim(),
                        inspection
                    )
                    formMessage = "Track submitted to VYBES Music catalog."
                    title = ""
                    artist = ""
                    album = ""
                    audioUrl = ""
                    lyricsLrc = ""
                    lyricsPlain = ""
                    rightsAttested = false
                    inspection = null
                }
            },
            enabled = rightsAttested,
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("admin_publish_track_btn")
        ) {
            Icon(Icons.Default.Publish, null)
            Spacer(Modifier.width(8.dp))
            Text("Publish Track to VYBES Music")
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AdminCatalogManagerTab(
    tracks: List<VybesTrack>,
    canUploadAndPublish: Boolean,
    canDeleteCatalog: Boolean,
    onUpdateTrackMetadata: (String, String, String, String, String, String, Boolean) -> Unit,
    onPublishToggle: (String, Boolean) -> Unit,
    onDeleteTrack: (String) -> Unit
) {
    var editingTrack by remember { mutableStateOf<VybesTrack?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(tracks, key = { it.id }) { track ->
            val isPublished = track.status.equals("APPROVED", ignoreCase = true) && !track.takedownActive
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicArtworkThumb(track.artworkUrl, track.title, 48.dp, 10.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${track.artistName} • ${track.genre}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${if (isPublished) "PUBLISHED" else track.status} • ${track.playsCount} plays • ${if (track.downloadAllowed) "Downloadable" else "Stream Only"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isPublished) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                        )
                    }
                    IconButton(onClick = { editingTrack = track }) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit track")
                    }
                    if (canUploadAndPublish) {
                        IconButton(onClick = { onPublishToggle(track.id, !isPublished) }) {
                            Icon(
                                imageVector = if (isPublished) Icons.Default.Unpublished else Icons.Default.CheckCircle,
                                contentDescription = if (isPublished) "Unpublish" else "Publish",
                                tint = if (isPublished) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    if (canDeleteCatalog) {
                        IconButton(onClick = { onDeleteTrack(track.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete track", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    editingTrack?.let { t ->
        var editTitle by remember(t.id) { mutableStateOf(t.title) }
        var editArtist by remember(t.id) { mutableStateOf(t.artistName) }
        var editAlbum by remember(t.id) { mutableStateOf(t.albumTitle) }
        var editGenre by remember(t.id) { mutableStateOf(t.genre) }
        var editAudioUrl by remember(t.id) { mutableStateOf(t.primaryStreamUrl()) }
        var editDownload by remember(t.id) { mutableStateOf(t.downloadAllowed) }

        AlertDialog(
            onDismissRequest = { editingTrack = null },
            title = { Text("Edit Track Metadata") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = editTitle, onValueChange = { editTitle = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = editArtist, onValueChange = { editArtist = it }, label = { Text("Artist") }, singleLine = true)
                    OutlinedTextField(value = editAlbum, onValueChange = { editAlbum = it }, label = { Text("Album") }, singleLine = true)
                    OutlinedTextField(value = editGenre, onValueChange = { editGenre = it }, label = { Text("Genre") }, singleLine = true)
                    if (canUploadAndPublish) {
                        OutlinedTextField(value = editAudioUrl, onValueChange = { editAudioUrl = it }, label = { Text("Audio URL") }, singleLine = true)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Offline Download")
                            Switch(checked = editDownload, onCheckedChange = { editDownload = it })
                        }
                    } else {
                        Text(
                            text = "Audio URL and download rights can only be modified by a Music Admin or Owner.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateTrackMetadata(t.id, editTitle.trim(), editArtist.trim(), editAlbum.trim(), editGenre.trim(), editAudioUrl.trim(), editDownload)
                    editingTrack = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingTrack = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AdminLyricsTab(
    tracks: List<VybesTrack>,
    onSaveLyrics: (VybesTrack, String, String, String, String, String) -> Unit
) {
    var selectedTrack by remember { mutableStateOf(tracks.firstOrNull()) }
    var lrc by remember(selectedTrack?.id) { mutableStateOf(selectedTrack?.lyricsLrc.orEmpty()) }
    var plain by remember(selectedTrack?.id) { mutableStateOf(selectedTrack?.lyricsPlain.orEmpty()) }
    var romanized by remember(selectedTrack?.id) { mutableStateOf(selectedTrack?.lyricsRomanized.orEmpty()) }
    var transLang by remember(selectedTrack?.id) { mutableStateOf("Spanish") }
    var transText by remember(selectedTrack?.id) { mutableStateOf("") }
    var savedMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Official Lyrics & Multilingual Editor", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tracks.take(30), key = { it.id }) { t ->
                FilterChip(
                    selected = selectedTrack?.id == t.id,
                    onClick = {
                        selectedTrack = t
                        savedMsg = null
                    },
                    label = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
        selectedTrack?.let { t ->
            OutlinedTextField(value = lrc, onValueChange = { lrc = it }, label = { Text("Synchronized LRC ([mm:ss.xx] line)") }, minLines = 4, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = plain, onValueChange = { plain = it }, label = { Text("Plain Lyrics") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = romanized, onValueChange = { romanized = it }, label = { Text("Romanized Lyrics (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = transLang, onValueChange = { transLang = it }, label = { Text("Translation Language") }, singleLine = true, modifier = Modifier.width(150.dp))
                OutlinedTextField(value = transText, onValueChange = { transText = it }, label = { Text("Translation Text") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            savedMsg?.let { Text(it, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall) }
            Button(
                onClick = {
                    onSaveLyrics(t, lrc.trim(), plain.trim(), romanized.trim(), transLang.trim(), transText.trim())
                    savedMsg = "Official lyrics saved for ${t.title}."
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Official Lyrics")
            }
        } ?: Text("No catalog tracks yet. Upload a track first.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AdminAlbumsGenresTab(
    albums: List<MusicAlbum>,
    genres: List<MusicGenre>,
    canCreateOrEdit: Boolean,
    onCreateAlbum: (String, String, String, String, String) -> Unit,
    onSaveGenre: (String, String) -> Unit
) {
    var albumTitle by remember { mutableStateOf("") }
    var albumArtist by remember { mutableStateOf("") }
    var albumGenre by remember { mutableStateOf("Electronic") }
    var albumDate by remember { mutableStateOf("2026-01-01") }
    var albumArt by remember { mutableStateOf("") }
    var genreName by remember { mutableStateOf("") }
    var genreDesc by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!canCreateOrEdit) {
            Text(
                text = "Read-only view: Only Music Admins and Owners can create new albums or genres.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text("Create Album (${albums.size} total)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(value = albumTitle, onValueChange = { albumTitle = it }, label = { Text("Album Title") }, singleLine = true, enabled = canCreateOrEdit, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = albumArtist, onValueChange = { albumArtist = it }, label = { Text("Artist") }, singleLine = true, enabled = canCreateOrEdit, modifier = Modifier.weight(1f))
            OutlinedTextField(value = albumGenre, onValueChange = { albumGenre = it }, label = { Text("Genre") }, singleLine = true, enabled = canCreateOrEdit, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = albumDate, onValueChange = { albumDate = it }, label = { Text("Release Date") }, singleLine = true, enabled = canCreateOrEdit, modifier = Modifier.weight(1f))
            OutlinedTextField(value = albumArt, onValueChange = { albumArt = it }, label = { Text("Cover HTTPS URL") }, singleLine = true, enabled = canCreateOrEdit, modifier = Modifier.weight(1f))
        }
        Button(
            onClick = {
                if (albumTitle.isNotBlank() && albumArtist.isNotBlank()) {
                    onCreateAlbum(albumTitle.trim(), albumArtist.trim(), albumGenre.trim(), albumDate.trim(), albumArt.trim())
                    albumTitle = ""
                    albumArtist = ""
                }
            },
            enabled = canCreateOrEdit,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Create Album") }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text("Manage Genres (${genres.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(value = genreName, onValueChange = { genreName = it }, label = { Text("Genre Name") }, singleLine = true, enabled = canCreateOrEdit, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = genreDesc, onValueChange = { genreDesc = it }, label = { Text("Description") }, singleLine = true, enabled = canCreateOrEdit, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                if (genreName.isNotBlank()) {
                    onSaveGenre(genreName.trim(), genreDesc.trim())
                    genreName = ""
                    genreDesc = ""
                }
            },
            enabled = canCreateOrEdit,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save Genre") }
    }
}

@Composable
private fun AdminAnalyticsAuditTab(
    tracks: List<VybesTrack>,
    processingJobs: List<AudioProcessingJob>,
    auditLogs: List<MusicAuditLog>,
    providerDescriptors: List<ProviderDescriptor>,
    playbackTelemetry: MusicPlaybackTelemetry,
    onRefreshProviders: () -> Unit
) {
    val totalPlays = tracks.sumOf { it.playsCount }
    val totalLikes = tracks.sumOf { it.likesCount }
    val publishedCount = tracks.count { it.status.equals("APPROVED", ignoreCase = true) && !it.takedownActive }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    MetricBadge("Tracks", "${tracks.size}")
                    MetricBadge("Published", "$publishedCount")
                    MetricBadge("Plays", "$totalPlays")
                    MetricBadge("Likes", "$totalLikes")
                }
            }
        }

        // Live Playback Observability & Telemetry
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Live Playback Telemetry", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricBadge("Session Plays", "${playbackTelemetry.playbackStarts}")
                        MetricBadge("Avg Start", "${playbackTelemetry.avgStartupLatencyMs}ms")
                        MetricBadge("Buffers", "${playbackTelemetry.bufferingCount}")
                        MetricBadge("Failures", "${playbackTelemetry.failureCount}")
                    }
                    if (playbackTelemetry.recentFailures.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text("Recent Playback Errors", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        playbackTelemetry.recentFailures.take(5).forEach { err ->
                            Text(
                                text = "• ${err.trackTitle} (${err.providerName}): ${err.errorReason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Live Provider Health Monitor
        if (providerDescriptors.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Music Provider Health Monitor", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onRefreshProviders) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh provider health")
                    }
                }
            }
            items(providerDescriptors, key = { it.providerId }) { d ->
                val statusColor = when (d.availability) {
                    ProviderAvailability.CONFIGURED -> MaterialTheme.colorScheme.secondary
                    ProviderAvailability.NOT_CONFIGURED -> MaterialTheme.colorScheme.onSurfaceVariant
                    ProviderAvailability.AUTH_FAILED -> MaterialTheme.colorScheme.error
                    ProviderAvailability.TEMPORARILY_UNAVAILABLE -> MaterialTheme.colorScheme.tertiary
                }
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(d.displayName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            Text(d.statusDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(d.availability.name, style = MaterialTheme.typography.labelSmall, color = statusColor, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (processingJobs.isNotEmpty()) {
            item { Text("Audio Processing Jobs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
            items(processingJobs.take(10), key = { it.id }) { job ->
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("${job.trackTitle} (${job.sourceFormat})", fontWeight = FontWeight.SemiBold)
                        Text("${job.status} • ${job.progressPercent}% • ${job.targetVariants.joinToString()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Text("Immutable Admin Audit Log (${auditLogs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
        items(auditLogs.take(25), key = { it.id }) { log ->
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("${log.action} • ${log.targetType}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                    Text(log.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(log.adminEmail.ifBlank { log.adminUid }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun AdminMusicTeamTab(
    teamMembers: List<TeamMember>,
    onAssignMusicRole: (userIdentifier: String, role: String) -> Unit,
    onRemoveMusicTeamMember: (userId: String) -> Unit
) {
    var userIdentifier by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf("MUSIC_ADMIN") }
    val roles = listOf("MUSIC_ADMIN", "MUSIC_EDITOR", "ADMIN", "MODERATOR")

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize().testTag("admin_music_team_tab")
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.GroupAdd, null, tint = MaterialTheme.colorScheme.primary)
                        Text("Assign Music Role (Owner Only)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "MUSIC_ADMIN: upload, edit, publish/unpublish tracks. MUSIC_EDITOR: edit metadata & official lyrics only. Backend Firestore rules enforce every role.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = userIdentifier,
                        onValueChange = { userIdentifier = it },
                        label = { Text("VYBES Username or User UID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_team_user_input")
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(roles) { role ->
                            FilterChip(
                                selected = selectedRole == role,
                                onClick = { selectedRole = role },
                                label = { Text(role) }
                            )
                        }
                    }
                    Button(
                        onClick = {
                            if (userIdentifier.isNotBlank()) {
                                onAssignMusicRole(userIdentifier.trim().removePrefix("@"), selectedRole)
                                userIdentifier = ""
                            }
                        },
                        enabled = userIdentifier.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().testTag("admin_team_assign_btn")
                    ) {
                        Text("Assign $selectedRole Role")
                    }
                }
            }
        }

        item {
            Text("Current Music & Admin Team (${teamMembers.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        if (teamMembers.isEmpty()) {
            item {
                Text("No delegated team members yet. Only the Owner currently has admin privileges.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        } else {
            items(teamMembers, key = { it.id.ifBlank { it.userId } }) { member ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(member.displayName.ifBlank { "@${member.username}" }, fontWeight = FontWeight.SemiBold)
                            Text("@${member.username} • ${member.role}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { onRemoveMusicTeamMember(member.userId.ifBlank { member.id }) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove role", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBadge(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
