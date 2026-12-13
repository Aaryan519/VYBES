package com.example.music.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.MediaUtils
import com.example.data.model.VybesTrack
import com.example.music.playback.AudioProcessingPipeline
import com.example.music.playback.AudioUploadValidationResult
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Structured request payload for Admin Worldwide Song Uploads.
 * Maps 1:1 to `VybesMusicRepository.submitTrackRelease` and `firestore.rules` `/music_tracks`.
 */
data class WorldwideTrackUploadRequest(
    val title: String,
    val artistName: String,
    val featuredArtists: List<String> = emptyList(),
    val albumTitle: String = "",
    val genre: String = "Pop",
    val mood: String = "Upbeat",
    val category: String = "SINGLE",
    val region: String = "Global",
    val country: String = "Global",
    val language: String = "English",
    val authorizedTerritories: List<String> = listOf("GLOBAL"),
    val releaseDate: String = "",
    val durationMs: Long = 210_000L,
    val audioUrl: String = "",
    val hlsManifestUrl: String = "",
    val artworkUrl: String = "",
    val licenseType: String = "ORIGINAL_ARTIST",
    val copyrightOwner: String = "",
    val isrc: String = "",
    val explicit: Boolean = false,
    val publishImmediately: Boolean = true,
    val downloadAllowed: Boolean = true,
    val rightsAttested: Boolean = false,
    val lyricsLrc: String = "",
    val lyricsPlain: String = "",
    val translationLang: String = "",
    val translationText: String = "",
    val inspection: AudioUploadValidationResult? = null
)

object WorldwideCatalogPresets {
    val regions = listOf(
        "Global", "India", "United States", "United Kingdom", "South Korea",
        "Japan", "Latin America", "Brazil", "Nigeria", "France", "Germany", "Middle East"
    )
    val languages = listOf(
        "Hindi", "Punjabi", "Tamil", "Telugu", "Malayalam", "Kannada",
        "Bengali", "Marathi", "Gujarati", "Bhojpuri", "Haryanvi",
        "Odia", "Assamese", "Rajasthani", "Urdu", "Devotional",
        "English", "Spanish", "Korean", "Japanese", "Portuguese", "French", "Arabic", "Instrumental"
    )
    val genres = listOf(
        "Pop", "Bollywood", "Hip-Hop", "Electronic", "R&B", "Indie",
        "K-Pop", "Latin", "Afrobeats", "Rock", "Lo-Fi", "Classical"
    )
    val moods = listOf("Upbeat", "Chill", "Romantic", "Party", "Focus", "Workout", "Melancholic", "Energetic")
    val categories = listOf("SINGLE", "ALBUM_TRACK", "REMIX", "ACOUSTIC", "SOUNDTRACK", "LIVE")
    val licenses = listOf(
        "ORIGINAL_ARTIST" to "Original Artist",
        "LICENSED" to "Licensed Label",
        "ROYALTY_FREE" to "Royalty-Free",
        "CC_BY" to "CC-BY",
        "CC0" to "Public Domain (CC0)"
    )
    val territoryIsoCodes = listOf("US", "IN", "GB", "CA", "AU", "KR", "JP", "BR", "MX", "DE", "FR", "NG", "AE")
}

/**
 * Reusable Admin Worldwide Song Upload Studio embedded in both `AdminDashboardScreen`
 * and `MusicAdminStudioScreen`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminWorldwideUploadSection(
    canUpload: Boolean,
    userRoleLabel: String,
    onUploadWorldwideTrack: (WorldwideTrackUploadRequest, onComplete: (Result<String>) -> Unit) -> Unit,
    onPreviewTrack: (VybesTrack) -> Unit,
    modifier: Modifier = Modifier,
    existingTracks: List<VybesTrack> = emptyList(),
    bulkUploadProgress: BulkUploadProgress = BulkUploadProgress(),
    onBulkUploadWorldwideTracks: ((List<WorldwideTrackUploadRequest>) -> Unit)? = null,
    onCancelBulkUpload: () -> Unit = {},
    initialBulkMode: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val todayDate = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var bulkMode by remember { mutableStateOf(initialBulkMode) }
    androidx.compose.runtime.LaunchedEffect(initialBulkMode) {
        if (initialBulkMode) bulkMode = true
    }

    if (!canUpload) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(1.dp, cs.outlineVariant),
            modifier = modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Worldwide Upload Restricted",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Your role ($userRoleLabel) does not have upload privileges. Only Founder (OWNER), Team Admin (ADMIN), or Music Admin (MUSIC_ADMIN) accounts can upload worldwide songs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        }
        return
    }

    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var featuredArtistsRaw by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("Pop") }
    var mood by remember { mutableStateOf("Upbeat") }
    var category by remember { mutableStateOf("SINGLE") }
    var region by remember { mutableStateOf("Global") }
    var language by remember { mutableStateOf("English") }
    var worldwideDistribution by remember { mutableStateOf(true) }
    var selectedTerritories by remember { mutableStateOf(setOf("IN", "US", "GB")) }
    var releaseDate by remember { mutableStateOf(todayDate) }
    var durationSeconds by remember { mutableStateOf("210") }
    var audioUrl by remember { mutableStateOf("") }
    var hlsManifestUrl by remember { mutableStateOf("") }
    var artworkUrl by remember { mutableStateOf("") }
    var licenseType by remember { mutableStateOf("ORIGINAL_ARTIST") }
    var copyrightOwner by remember { mutableStateOf("") }
    var isrc by remember { mutableStateOf("") }
    var explicit by remember { mutableStateOf(false) }
    var publishImmediately by remember { mutableStateOf(true) }
    var downloadAllowed by remember { mutableStateOf(true) }
    var rightsAttested by remember { mutableStateOf(false) }

    var showLyricsSection by remember { mutableStateOf(false) }
    var lyricsLrc by remember { mutableStateOf("") }
    var lyricsPlain by remember { mutableStateOf("") }
    var translationLang by remember { mutableStateOf("") }
    var translationText by remember { mutableStateOf("") }

    var inspection by remember { mutableStateOf<AudioUploadValidationResult?>(null) }
    var isEncodingArtwork by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            scope.launch {
                val report = AudioProcessingPipeline.inspectLocalAudioUri(context, uri)
                inspection = report
                if (report.valid) {
                    if (title.isBlank()) title = report.extractedTitle.ifBlank { report.fileName.substringBeforeLast('.') }
                    if (artist.isBlank() && report.extractedArtist.isNotBlank()) artist = report.extractedArtist
                    if (report.durationMs >= 5_000L) durationSeconds = (report.durationMs / 1000L).toString()
                    if (audioUrl.isBlank()) audioUrl = uri.toString()
                    statusIsError = false
                    statusMessage = "Verified ${report.detectedFormat?.formatId ?: "AUDIO"} (${report.bitrateKbps} kbps). For worldwide listeners on other devices, paste a hosted HTTPS audio URL."
                } else {
                    statusIsError = true
                    statusMessage = report.errorReason ?: "Unsupported or invalid audio file"
                }
            }
        }
    }

    val artworkPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            isEncodingArtwork = true
            scope.launch {
                val dataUri = MediaUtils.uriToCompressedDataUri(context, uri)
                isEncodingArtwork = false
                if (!dataUri.isNullOrBlank()) {
                    artworkUrl = dataUri
                    statusIsError = false
                    statusMessage = "Cover artwork compressed and ready for worldwide cloud display."
                } else {
                    statusIsError = true
                    statusMessage = "Could not process selected cover image. Try another image or paste an HTTPS URL."
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_worldwide_upload_section"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (onBulkUploadWorldwideTracks != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !bulkMode,
                    onClick = { bulkMode = false },
                    label = { Text("Single Song") },
                    modifier = Modifier.weight(1f).testTag("admin_upload_mode_single_chip")
                )
                FilterChip(
                    selected = bulkMode,
                    onClick = { bulkMode = true },
                    label = { Text("Bulk Upload (500+)") },
                    modifier = Modifier.weight(1f).testTag("admin_upload_mode_bulk_chip")
                )
            }
            if (bulkMode) {
                AdminBulkMusicImportSection(
                    existingTracks = existingTracks,
                    progress = bulkUploadProgress,
                    onStartBulkUpload = onBulkUploadWorldwideTracks,
                    onCancelBulkUpload = onCancelBulkUpload,
                    onPreviewTrack = onPreviewTrack
                )
                return@Column
            }
        }

        // Hero Banner Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Public, contentDescription = null, tint = ElectricGreen)
                    Text(
                        "Worldwide Song Publisher",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "Publish authorized full-length songs to VYBES Music globally. Tracks sync in real time to every listener's Home feed, Search, and Player across all selected regions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        }

        // Section 1: Audio Source & Cover Art
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("1. Audio Stream & Cover Artwork", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MusicArtworkThumb(
                        artworkUrl = artworkUrl,
                        contentDescription = title.ifBlank { "Track artwork preview" },
                        size = 64.dp,
                        cornerRadius = 12.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { audioPicker.launch(arrayOf("audio/*")) },
                                modifier = Modifier.weight(1f).testTag("admin_pick_audio_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Audio File", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    artworkPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                enabled = !isEncodingArtwork,
                                modifier = Modifier.weight(1f).testTag("admin_pick_artwork_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isEncodingArtwork) "Encoding…" else "Cover Art", maxLines = 1)
                            }
                        }
                        Text(
                            text = if (audioUrl.startsWith("content://")) {
                                "Local file selected (device-only). Replace with an HTTPS CDN URL for worldwide streaming."
                            } else {
                                "Recommended: paste an HTTPS audio URL (.mp3, .m4a, .aac, .flac, .ogg, .m3u8) for global playback."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                inspection?.let { rep ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (rep.valid) "Audio Verified: ${rep.detectedFormat?.formatId ?: "AUDIO"} • ${rep.bitrateKbps} kbps" else "Audio Validation Failed",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (rep.valid) ElectricGreen else cs.error
                            )
                            Text(
                                text = if (rep.valid) "${rep.fileName} (${rep.sizeBytes / 1024} KB) • SHA-256 ${rep.sha256Checksum.take(16)}…" else rep.errorReason.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = audioUrl,
                    onValueChange = { audioUrl = it },
                    label = { Text("Worldwide Audio Stream URL (HTTPS / HLS) *") },
                    placeholder = { Text("https://cdn.example.com/tracks/song.mp3") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_track_audio_url_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = hlsManifestUrl,
                        onValueChange = { hlsManifestUrl = it },
                        label = { Text("Adaptive HLS .m3u8 URL (optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val clean = audioUrl.trim()
                            if (clean.isNotBlank()) {
                                onPreviewTrack(
                                    VybesTrack(
                                        id = "admin_preview_${System.currentTimeMillis()}",
                                        title = title.trim().ifBlank { "Admin Stream Preview" },
                                        artistName = artist.trim().ifBlank { "VYBES Admin" },
                                        artworkUrl = artworkUrl.trim(),
                                        audioUrl = clean,
                                        fullAudioUrl = clean,
                                        hlsManifestUrl = hlsManifestUrl.trim(),
                                        audioProvider = "VYBES_ADMIN_UPLOAD",
                                        streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
                                        durationMs = (durationSeconds.toLongOrNull() ?: 210L).coerceAtLeast(10L) * 1000L,
                                        copyrightOwner = copyrightOwner.trim().ifBlank { artist.trim().ifBlank { "VYBES Admin" } },
                                        licenseType = licenseType,
                                        authorizedTerritories = listOf("GLOBAL"),
                                        rightsVerified = true,
                                        streamingAllowed = true,
                                        status = "APPROVED"
                                    )
                                )
                            } else {
                                statusIsError = true
                                statusMessage = "Enter an audio URL or select an audio file to test playback."
                            }
                        },
                        modifier = Modifier.height(52.dp).testTag("admin_test_play_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Test play stream", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Test")
                    }
                }

                if (!artworkUrl.startsWith("data:image/")) {
                    OutlinedTextField(
                        value = artworkUrl,
                        onValueChange = { artworkUrl = it },
                        label = { Text("Cover Artwork HTTPS URL (or use Cover Art picker above)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("admin_track_artwork_url_input")
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Embedded cloud cover art ready (${artworkUrl.length / 1024} KB)",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricGreen
                        )
                        TextButton(onClick = { artworkUrl = "" }) { Text("Clear Art") }
                    }
                }
            }
        }

        // Section 2: Track Metadata
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("2. Track Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Song Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_track_title_input")
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it.take(60) },
                    label = { Text("Primary Artist *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_track_artist_input")
                )
                OutlinedTextField(
                    value = featuredArtistsRaw,
                    onValueChange = { featuredArtistsRaw = it.take(180) },
                    label = { Text("Featured Artists (comma-separated, optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = album,
                        onValueChange = { album = it.take(100) },
                        label = { Text("Album / Single") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = durationSeconds,
                        onValueChange = { durationSeconds = it.filter(Char::isDigit).take(4) },
                        label = { Text("Duration (s)") },
                        singleLine = true,
                        modifier = Modifier.width(108.dp)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = releaseDate,
                        onValueChange = { releaseDate = it.take(10) },
                        label = { Text("Release Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = isrc,
                        onValueChange = { isrc = it.uppercase().take(15) },
                        label = { Text("ISRC (optional)") },
                        placeholder = { Text("USVYB2600001") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Genre", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorldwideCatalogPresets.genres.forEach { g ->
                        FilterChip(selected = genre == g, onClick = { genre = g }, label = { Text(g) })
                    }
                }

                Text("Mood", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorldwideCatalogPresets.moods.forEach { m ->
                        FilterChip(selected = mood == m, onClick = { mood = m }, label = { Text(m) })
                    }
                }

                Text("Release Category", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorldwideCatalogPresets.categories.forEach { c ->
                        FilterChip(
                            selected = category == c,
                            onClick = { category = c },
                            label = { Text(c.replace('_', ' ')) }
                        )
                    }
                }
            }
        }

        // Section 3: Worldwide Distribution & Language
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("3. Worldwide Region, Language & Territories", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                Text("Primary Region / Origin", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorldwideCatalogPresets.regions.forEach { r ->
                        FilterChip(
                            selected = region == r,
                            onClick = { region = r },
                            label = { Text(r) },
                            modifier = Modifier.testTag("admin_region_chip_${r.lowercase().replace(' ', '_')}")
                        )
                    }
                }

                Text("Song Language", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorldwideCatalogPresets.languages.forEach { lang ->
                        FilterChip(
                            selected = language == lang,
                            onClick = { language = lang },
                            label = { Text(lang) }
                        )
                    }
                }

                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Stream Worldwide (All Countries)", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (worldwideDistribution) "Authorized territory: GLOBAL (available in all regions)" else "Restrict playback to selected ISO territories below",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = worldwideDistribution,
                        onCheckedChange = { worldwideDistribution = it },
                        modifier = Modifier.testTag("admin_worldwide_scope_switch")
                    )
                }

                AnimatedVisibility(visible = !worldwideDistribution) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        WorldwideCatalogPresets.territoryIsoCodes.forEach { code ->
                            val picked = code in selectedTerritories
                            FilterChip(
                                selected = picked,
                                onClick = {
                                    selectedTerritories = if (picked && selectedTerritories.size > 1) {
                                        selectedTerritories - code
                                    } else {
                                        selectedTerritories + code
                                    }
                                },
                                label = { Text(code) }
                            )
                        }
                    }
                }
            }
        }

        // Section 4: Licensing, Rights & Publishing Options
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = ElectricGreen, modifier = Modifier.size(18.dp))
                    Text("4. Rights, License & Publishing", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorldwideCatalogPresets.licenses.forEach { (id, label) ->
                        FilterChip(
                            selected = licenseType == id,
                            onClick = { licenseType = id },
                            label = { Text(label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = copyrightOwner,
                    onValueChange = { copyrightOwner = it.take(120) },
                    label = { Text("Copyright Owner / Record Label") },
                    placeholder = { Text("Defaults to artist name if left blank") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_copyright_owner_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Publish Immediately Worldwide", fontWeight = FontWeight.Medium)
                        Text("Off saves as draft (UNPUBLISHED) in catalog", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                    Switch(checked = publishImmediately, onCheckedChange = { publishImmediately = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow Licensed Offline Downloads", fontWeight = FontWeight.Medium)
                        Text("Enable offline listening for VYBES users", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                    Switch(checked = downloadAllowed, onCheckedChange = { downloadAllowed = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Explicit Lyrics Advisory (E)", fontWeight = FontWeight.Medium)
                    Switch(checked = explicit, onCheckedChange = { explicit = it })
                }

                // Collapsible Lyrics Section
                TextButton(
                    onClick = { showLyricsSection = !showLyricsSection },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (showLyricsSection) "Hide Official Lyrics & Translation" else "Add Official Synced Lyrics & Translation (Optional)")
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = if (showLyricsSection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null
                    )
                }

                AnimatedVisibility(visible = showLyricsSection) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = lyricsLrc,
                            onValueChange = { lyricsLrc = it },
                            label = { Text("Synchronized LRC Lyrics ([mm:ss.xx] line)") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = lyricsPlain,
                            onValueChange = { lyricsPlain = it },
                            label = { Text("Plain Lyrics") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = translationLang,
                                onValueChange = { translationLang = it.take(40) },
                                label = { Text("Translation Lang") },
                                singleLine = true,
                                modifier = Modifier.width(140.dp)
                            )
                            OutlinedTextField(
                                value = translationText,
                                onValueChange = { translationText = it },
                                label = { Text("Translated Lyrics") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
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
                        text = "Rights Attestation: I confirm VYBES or the stated rights holder holds valid worldwide streaming rights for this track.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurface
                    )
                }
            }
        }

        statusMessage?.let { msg ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (statusIsError) cs.errorContainer else ElectricGreen.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!statusIsError) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = ElectricGreen, modifier = Modifier.size(18.dp))
                    }
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (statusIsError) cs.onErrorContainer else cs.onSurface
                    )
                }
            }
        }

        Button(
            onClick = {
                val cleanTitle = title.trim()
                val cleanArtist = artist.trim()
                val cleanAudio = audioUrl.trim()
                val cleanOwner = copyrightOwner.trim().ifBlank { cleanArtist }
                when {
                    cleanTitle.length < 2 -> {
                        statusIsError = true
                        statusMessage = "Song title must be at least 2 characters."
                    }
                    cleanArtist.isBlank() -> {
                        statusIsError = true
                        statusMessage = "Primary artist name is required."
                    }
                    cleanAudio.isBlank() -> {
                        statusIsError = true
                        statusMessage = "Enter a worldwide HTTPS audio URL or pick an audio file."
                    }
                    !rightsAttested -> {
                        statusIsError = true
                        statusMessage = "Confirm the Rights Attestation checkbox before uploading."
                    }
                    else -> {
                        isSubmitting = true
                        statusMessage = null
                        val territories = if (worldwideDistribution) listOf("GLOBAL") else selectedTerritories.toList().sorted()
                        val featured = featuredArtistsRaw.split(',').map { it.trim() }.filter { it.isNotBlank() }.take(10)
                        val durMs = (durationSeconds.toLongOrNull() ?: 210L).coerceIn(5L, 3600L) * 1000L
                        val req = WorldwideTrackUploadRequest(
                            title = cleanTitle,
                            artistName = cleanArtist,
                            featuredArtists = featured,
                            albumTitle = album.trim(),
                            genre = genre.ifBlank { "Pop" },
                            mood = mood.ifBlank { "Upbeat" },
                            category = category,
                            region = region,
                            country = region,
                            language = language,
                            authorizedTerritories = territories,
                            releaseDate = releaseDate.trim().ifBlank { todayDate },
                            durationMs = durMs,
                            audioUrl = cleanAudio,
                            hlsManifestUrl = hlsManifestUrl.trim(),
                            artworkUrl = artworkUrl.trim(),
                            licenseType = licenseType,
                            copyrightOwner = cleanOwner,
                            isrc = isrc.trim(),
                            explicit = explicit,
                            publishImmediately = publishImmediately,
                            downloadAllowed = downloadAllowed,
                            rightsAttested = true,
                            lyricsLrc = lyricsLrc.trim(),
                            lyricsPlain = lyricsPlain.trim(),
                            translationLang = translationLang.trim(),
                            translationText = translationText.trim(),
                            inspection = inspection
                        )
                        onUploadWorldwideTrack(req) { result ->
                            isSubmitting = false
                            result.onSuccess {
                                statusIsError = false
                                statusMessage = if (publishImmediately) {
                                    "\"$cleanTitle\" is now live worldwide (${territories.joinToString(", ")}) in VYBES Music!"
                                } else {
                                    "\"$cleanTitle\" saved as draft in VYBES Music catalog."
                                }
                                title = ""
                                artist = ""
                                featuredArtistsRaw = ""
                                album = ""
                                audioUrl = ""
                                hlsManifestUrl = ""
                                artworkUrl = ""
                                copyrightOwner = ""
                                isrc = ""
                                lyricsLrc = ""
                                lyricsPlain = ""
                                translationLang = ""
                                translationText = ""
                                rightsAttested = false
                                inspection = null
                            }.onFailure { err ->
                                statusIsError = true
                                statusMessage = err.localizedMessage ?: "Upload failed. Check your connection and admin permissions."
                            }
                        }
                    }
                }
            },
            enabled = rightsAttested && !isSubmitting && !isEncodingArtwork,
            colors = ButtonDefaults.buttonColors(
                containerColor = ElectricGreen,
                contentColor = cs.background
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("admin_publish_track_btn")
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = cs.background)
                Spacer(Modifier.width(10.dp))
                Text("Publishing Worldwide…", fontWeight = FontWeight.Bold)
            } else {
                Icon(Icons.Rounded.Publish, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (publishImmediately) "Upload & Publish Worldwide" else "Save Song Draft",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
