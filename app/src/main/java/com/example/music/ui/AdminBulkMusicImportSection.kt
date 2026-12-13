package com.example.music.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.VybesTrack
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import kotlinx.coroutines.launch

/**
 * High-speed Bulk Worldwide Song Importer (supports 500–1,000+ songs per batch).
 * Supports CSV/JSON file import, direct paste, and batch SAF audio file selection
 * with optional Cloud CDN Base URL mapping.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminBulkMusicImportSection(
    existingTracks: List<VybesTrack>,
    progress: BulkUploadProgress,
    onStartBulkUpload: (List<WorldwideTrackUploadRequest>) -> Unit,
    onCancelBulkUpload: () -> Unit,
    onPreviewTrack: (VybesTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    var defaultRegion by remember { mutableStateOf("Global") }
    var defaultLanguage by remember { mutableStateOf("English") }
    var defaultGenre by remember { mutableStateOf("Pop") }
    var defaultLicense by remember { mutableStateOf("ORIGINAL_ARTIST") }
    var defaultCopyrightOwner by remember { mutableStateOf("") }
    var publishImmediately by remember { mutableStateOf(true) }
    var downloadAllowed by remember { mutableStateOf(true) }
    var cdnBaseUrl by remember { mutableStateOf("") }

    var rawInput by remember { mutableStateOf("") }
    var parseResult by remember { mutableStateOf<BulkImportParseResult?>(null) }
    var showErrors by remember { mutableStateOf(false) }
    var rightsAttested by remember { mutableStateOf(false) }
    var helperBanner by remember { mutableStateOf<String?>(null) }

    fun currentDefaults() = BulkTrackDefaults(
        genre = defaultGenre,
        region = defaultRegion,
        language = defaultLanguage,
        licenseType = defaultLicense,
        copyrightOwner = defaultCopyrightOwner.trim(),
        authorizedTerritories = listOf("GLOBAL"),
        publishImmediately = publishImmediately,
        downloadAllowed = downloadAllowed
    )

    val csvJsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                BulkMusicImportParser.readBoundedTextFromUri(context, uri)
                    .onSuccess { text ->
                        rawInput = text
                        val parsed = BulkMusicImportParser.parseText(text, currentDefaults(), existingTracks)
                        parseResult = parsed
                        showErrors = parsed.errors.isNotEmpty()
                        helperBanner = "Loaded file: ${parsed.validTracks.size} songs ready, ${parsed.duplicateSkippedCount} duplicates skipped, ${parsed.errors.size} errors."
                    }
                    .onFailure { err ->
                        helperBanner = err.localizedMessage ?: "Couldn't read selected file."
                    }
            }
        }
    }

    val multiAudioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            scope.launch {
                val parsed = BulkMusicImportParser.buildFromSelectedAudioUris(
                    context = context,
                    uris = uris,
                    cdnBaseUrl = cdnBaseUrl,
                    defaults = currentDefaults(),
                    existingTracks = existingTracks
                )
                parseResult = parsed
                showErrors = parsed.errors.isNotEmpty()
                helperBanner = if (cdnBaseUrl.isBlank()) {
                    "Prepared ${parsed.validTracks.size} local audio files (device-only). Set a Cloud CDN Base URL above and re-pick to make all ${uris.size} songs stream worldwide."
                } else {
                    "Mapped ${parsed.validTracks.size} audio files to your worldwide CDN URL."
                }
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            helperBanner = "Scanning selected music folder for audio files..."
            scope.launch {
                val parsed = BulkMusicImportParser.buildFromSelectedFolderUri(
                    context = context,
                    treeUri = treeUri,
                    cdnBaseUrl = cdnBaseUrl,
                    defaults = currentDefaults(),
                    existingTracks = existingTracks
                )
                parseResult = parsed
                showErrors = parsed.errors.isNotEmpty()
                helperBanner = if (parsed.validTracks.isEmpty()) {
                    parsed.errors.firstOrNull()?.reason ?: "No supported audio files found in selected folder."
                } else if (cdnBaseUrl.isBlank()) {
                    "Scanned folder: ${parsed.validTracks.size} songs ready (${parsed.duplicateSkippedCount} duplicates skipped). Set a Cloud CDN Base URL above for worldwide playback across all devices."
                } else {
                    "Scanned folder: ${parsed.validTracks.size} songs mapped to your worldwide CDN URL."
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admin_bulk_music_import_section"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Banner
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainer,
            border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.55f)),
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
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = ElectricGreen)
                    Text(
                        "Bulk Worldwide Uploader (500–1,000 Songs)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "Import a CSV or JSON catalog of 500+ songs — or batch-select audio files with your Cloud CDN URL — and publish in high-speed 50-track atomic batches.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        }

        // Step 1: Defaults for blank columns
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
                Text("1. Batch Defaults (Applied When Columns Are Blank)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = defaultCopyrightOwner,
                    onValueChange = { defaultCopyrightOwner = it.take(120) },
                    label = { Text("Default Copyright Owner / Label (optional)") },
                    placeholder = { Text("Defaults to each song's artist name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Default Region", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorldwideCatalogPresets.regions.take(8).forEach { r ->
                        FilterChip(selected = defaultRegion == r, onClick = { defaultRegion = r }, label = { Text(r) })
                    }
                }
                Text("Default Language", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorldwideCatalogPresets.languages.take(8).forEach { l ->
                        FilterChip(selected = defaultLanguage == l, onClick = { defaultLanguage = l }, label = { Text(l) })
                    }
                }
                Text("Default Genre", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorldwideCatalogPresets.genres.take(8).forEach { g ->
                        FilterChip(selected = defaultGenre == g, onClick = { defaultGenre = g }, label = { Text(g) })
                    }
                }
                Text("Default License", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WorldwideCatalogPresets.licenses.forEach { (id, label) ->
                        FilterChip(selected = defaultLicense == id, onClick = { defaultLicense = id }, label = { Text(label) })
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Publish Immediately Worldwide", fontWeight = FontWeight.Medium)
                    Switch(checked = publishImmediately, onCheckedChange = { publishImmediately = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Allow Licensed Offline Downloads", fontWeight = FontWeight.Medium)
                    Switch(checked = downloadAllowed, onCheckedChange = { downloadAllowed = it })
                }
            }
        }

        // Step 2: Import CSV / JSON or Batch Audio Files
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
                Text("2. Load Your 500 Songs (Folder, CSV/JSON, Audio Files, or Links)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                Button(
                    onClick = { folderPicker.launch(null) },
                    enabled = !progress.inProgress,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricGreen,
                        contentColor = androidx.compose.ui.graphics.Color.Black
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("admin_bulk_pick_folder_btn")
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pick Music Folder (500+ Songs)", fontWeight = FontWeight.Bold, maxLines = 1)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            csvJsonPicker.launch(
                                arrayOf("text/csv", "text/comma-separated-values", "application/json", "text/plain", "*/*")
                            )
                        },
                        enabled = !progress.inProgress,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("admin_bulk_pick_csv_btn")
                    ) {
                        Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import CSV/JSON", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { multiAudioPicker.launch(arrayOf("audio/*")) },
                        enabled = !progress.inProgress,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("admin_bulk_pick_multi_audio_btn")
                    ) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick Audio Files", maxLines = 1)
                    }
                }

                OutlinedTextField(
                    value = cdnBaseUrl,
                    onValueChange = { cdnBaseUrl = it.take(300) },
                    label = { Text("Cloud CDN Base URL (optional, for Folder / Audio Files)") },
                    placeholder = { Text("https://cdn.yourdomain.com/songs/") },
                    supportingText = { Text("Maps each file (e.g. song1.mp3) to https://cdn.../song1.mp3 for worldwide playback across all phones.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            rawInput = BulkMusicImportParser.SAMPLE_CSV
                            parseResult = BulkMusicImportParser.parseText(rawInput, currentDefaults(), existingTracks)
                            helperBanner = "Loaded 3-song CSV template. Replace rows with your 500 songs."
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("admin_bulk_load_sample_btn")
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sample CSV", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(BulkMusicImportParser.CSV_HEADER))
                            helperBanner = "Copied CSV header row to clipboard."
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy Header", maxLines = 1)
                    }
                }

                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it },
                    label = { Text("Paste CSV, JSON, or Direct HTTPS Song Links (1 per line)") },
                    placeholder = { Text("https://cdn.yourdomain.com/Artist%20-%20Song.mp3\nor CSV: title,artist,audioUrl,genre,language,region") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth().testTag("admin_bulk_paste_input")
                )

                OutlinedButton(
                    onClick = {
                        val parsed = BulkMusicImportParser.parseText(rawInput, currentDefaults(), existingTracks)
                        parseResult = parsed
                        showErrors = parsed.errors.isNotEmpty()
                        helperBanner = "Validated ${parsed.totalProcessed} rows: ${parsed.validTracks.size} ready to publish."
                    },
                    enabled = rawInput.isNotBlank() && !progress.inProgress,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("admin_bulk_validate_btn")
                ) {
                    Text("Validate & Preview Songs", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        helperBanner?.let { msg ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = cs.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurface,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Step 3: Validation Summary & Preview
        parseResult?.let { res ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (res.validTracks.isNotEmpty()) ElectricGreen.copy(alpha = 0.5f) else cs.error.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("3. Pre-Upload Validation Summary", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BulkMetricPill("Ready", "${res.validTracks.size}", ElectricGreen, Modifier.weight(1f))
                        BulkMetricPill("Duplicates", "${res.duplicateSkippedCount}", cs.onSurfaceVariant, Modifier.weight(1f))
                        BulkMetricPill("Errors", "${res.errors.size}", cs.error, Modifier.weight(1f))
                    }
                    if (res.truncatedCount > 0) {
                        Text(
                            "Limit reached: ${BulkMusicImportParser.MAX_TRACKS_PER_IMPORT} tracks staged (${res.truncatedCount} extra rows can be uploaded in a second batch).",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.tertiary
                        )
                    }

                    if (res.validTracks.isNotEmpty()) {
                        Text(
                            "Preview (first ${minOf(5, res.validTracks.size)} of ${res.validTracks.size} ready):",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                        res.validTracks.take(5).forEach { trackReq ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cs.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MusicArtworkThumb(
                                        artworkUrl = trackReq.artworkUrl,
                                        contentDescription = trackReq.title,
                                        size = 40.dp,
                                        cornerRadius = 8.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(trackReq.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${trackReq.artistName} • ${trackReq.region} • ${trackReq.language} • ${trackReq.genre}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            onPreviewTrack(
                                                VybesTrack(
                                                    id = "bulk_preview_${trackReq.title.hashCode()}",
                                                    title = trackReq.title,
                                                    artistName = trackReq.artistName,
                                                    artworkUrl = trackReq.artworkUrl,
                                                    audioUrl = trackReq.audioUrl,
                                                    fullAudioUrl = trackReq.audioUrl,
                                                    audioProvider = "VYBES_ADMIN_UPLOAD",
                                                    streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
                                                    durationMs = trackReq.durationMs,
                                                    copyrightOwner = trackReq.copyrightOwner.ifBlank { trackReq.artistName },
                                                    licenseType = trackReq.licenseType,
                                                    authorizedTerritories = listOf("GLOBAL"),
                                                    rightsVerified = true,
                                                    streamingAllowed = true,
                                                    status = "APPROVED"
                                                )
                                            )
                                        }
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Test play track", tint = ElectricGreen)
                                    }
                                }
                            }
                        }
                    }

                    if (res.errors.isNotEmpty()) {
                        TextButton(onClick = { showErrors = !showErrors }) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = cs.error, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (showErrors) "Hide ${res.errors.size} Invalid Rows" else "Inspect ${res.errors.size} Invalid Rows", color = cs.error)
                            Spacer(Modifier.width(4.dp))
                            Icon(if (showErrors) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = cs.error)
                        }
                        AnimatedVisibility(visible = showErrors) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                res.errors.take(25).forEach { err ->
                                    Text(
                                        text = "• Row ${err.rowNumber} (${err.titleHint}): ${err.reason}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.error
                                    )
                                }
                                if (res.errors.size > 25) {
                                    Text(
                                        text = "…and ${res.errors.size - 25} more invalid rows.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Step 4: Live Batch Progress Card
        if (progress.inProgress || progress.statusMessage.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainerHigh,
                border = BorderStroke(1.dp, if (progress.lastError != null && !progress.inProgress) cs.error else ElectricGreen.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth().testTag("admin_bulk_progress_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                imageVector = if (progress.inProgress) Icons.Rounded.CloudUpload else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = ElectricGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (progress.inProgress) "Publishing Batch ${progress.currentBatch}/${progress.totalBatches}" else "Bulk Upload Status",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (progress.inProgress) {
                            TextButton(onClick = onCancelBulkUpload) {
                                Icon(Icons.Rounded.StopCircle, contentDescription = "Cancel upload", tint = cs.error, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Cancel", color = cs.error)
                            }
                        }
                    }
                    if (progress.totalTracks > 0) {
                        val fraction = ((progress.uploadedCount + progress.failedCount).toFloat() / progress.totalTracks.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            color = ElectricGreen
                        )
                    }
                    Text(progress.statusMessage, style = MaterialTheme.typography.bodySmall, color = cs.onSurface)
                }
            }
        }

        // Rights Attestation & Publish All CTA
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = rightsAttested,
                onCheckedChange = { rightsAttested = it },
                enabled = !progress.inProgress,
                modifier = Modifier.testTag("admin_bulk_rights_checkbox")
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Bulk Rights Attestation: I confirm VYBES or the listed rights holders own valid worldwide streaming rights for every song in this batch.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurface
            )
        }

        val readyList = parseResult?.validTracks.orEmpty()
        Button(
            onClick = { onStartBulkUpload(readyList) },
            enabled = readyList.isNotEmpty() && rightsAttested && !progress.inProgress,
            colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = cs.background),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("admin_bulk_publish_all_btn")
        ) {
            Icon(Icons.Rounded.CloudUpload, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (readyList.isEmpty()) "Validate Songs to Enable Bulk Publish"
                else "Publish ${readyList.size} Songs Worldwide",
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun BulkMetricPill(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = accent)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
