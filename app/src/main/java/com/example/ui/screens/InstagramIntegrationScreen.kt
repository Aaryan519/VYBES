package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.MediaUtils
import com.example.data.model.ImportedConversation
import com.example.data.model.MigrationPipelineStage
import com.example.data.model.UiState
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RosePulse
import com.example.ui.viewmodel.InstagramIntegrationViewModel
import com.example.ui.viewmodel.VybesMainViewModel

@Composable
fun InstagramIntegrationScreen(
    vybesViewModel: VybesMainViewModel,
    igViewModel: InstagramIntegrationViewModel,
    initialTab: Int = 0,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val myProfile by vybesViewModel.myProfile.collectAsStateWithLifecycle()
    val profilesState by vybesViewModel.profilesState.collectAsStateWithLifecycle()
    val followingList by vybesViewModel.followingList.collectAsStateWithLifecycle()
    val followingUids = remember(followingList) { followingList.map { it.targetUserId }.toSet() }
    val allProfiles = (profilesState as? UiState.Success)?.data ?: emptyList()

    val unifiedMigration by igViewModel.unifiedMigration.collectAsStateWithLifecycle()
    val records by igViewModel.records.collectAsStateWithLifecycle()
    val errors by igViewModel.errors.collectAsStateWithLifecycle()
    val importedConversations by igViewModel.importedConversations.collectAsStateWithLifecycle()
    val importedMedia by igViewModel.importedMedia.collectAsStateWithLifecycle()
    val auditLogs by igViewModel.auditLogs.collectAsStateWithLifecycle()
    val importedPosts by igViewModel.importedPosts.collectAsStateWithLifecycle()
    val liveProgress by igViewModel.liveProgress.collectAsStateWithLifecycle()
    val archivePreview by igViewModel.archivePreview.collectAsStateWithLifecycle()
    val selectedCategories by igViewModel.selectedCategories.collectAsStateWithLifecycle()
    val targetVisibility by igViewModel.targetVisibility.collectAsStateWithLifecycle()
    val completionReport by igViewModel.completionReport.collectAsStateWithLifecycle()
    val statusBanner by igViewModel.statusBanner.collectAsStateWithLifecycle()
    val isBusy by igViewModel.isBusy.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    var consentAccepted by remember { mutableStateOf(false) }
    var mismatchOverride by remember { mutableStateOf(false) }
    var showConfirmStartDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var includePublishedOnDelete by remember { mutableStateOf(false) }
    var selectedArchiveConversation by remember { mutableStateOf<ImportedConversation?>(null) }

    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            consentAccepted = false
            mismatchOverride = false
            igViewModel.analyzeSelectedZip(uri)
        }
    }

    val followerCandidates = remember(records, allProfiles, followingUids) {
        igViewModel.computeFollowerMatches(allProfiles, followingUids)
    }

    if (showConfirmStartDialog && myProfile != null) {
        AlertDialog(
            onDismissRequest = { showConfirmStartDialog = false },
            title = { Text("Start Instagram Import?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "VYBES will import ${selectedCategories.size} selected categories in the background. " +
                        "Posts & reels will be imported as $targetVisibility, DMs stay strictly private & read-only, " +
                        "and VYBES will never auto-follow or message anyone."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmStartDialog = false
                        igViewModel.startMigration(
                            authorProfile = myProfile!!,
                            allowMismatchOverride = mismatchOverride
                        )
                    }
                ) {
                    Text("Start Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmStartDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text("Delete Imported Instagram Data?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "This permanently removes all migration history, imported media logs, follower match records, " +
                            "audit entries, encrypted local migration data, and private Instagram message archives from your VYBES account."
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = includePublishedOnDelete,
                            onCheckedChange = { includePublishedOnDelete = it }
                        )
                        Text(
                            text = "Also delete imported posts, reels, stories & highlights from my VYBES profile",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmDialog = false
                        igViewModel.deleteAllImportedInstagramData(includePublishedOnDelete)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RosePulse, contentColor = Color.White)
                ) {
                    Text("Delete Permanently")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) { Text("Cancel") }
            }
        )
    }

    selectedArchiveConversation?.let { conv ->
        InstagramConversationArchiveDialog(
            conversation = conv,
            onDismiss = { selectedArchiveConversation = null }
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("instagram_integration_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Import Instagram Account",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Bring your Instagram memories, content and available account data to VYBES.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Universal Account Type Support Pill
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = ElectricGreen.copy(alpha = 0.1f),
                border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = ElectricGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Works for Personal, Creator & Business accounts • No account conversion or password needed",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = ElectricGreen
                    )
                }
            }

            if (!statusBanner.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = NeonPurple.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = statusBanner!!,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { igViewModel.clearStatusBanner() }) {
                            Text("Dismiss")
                        }
                    }
                }
            }

            val tabs = listOf(
                "Import",
                "Content & Friends (${importedPosts.size + followerCandidates.size})",
                "Messages Archive (${importedConversations.size})",
                "Privacy & Audit"
            )
            ScrollableTabRow(
                selectedTabIndex = activeTab,
                edgePadding = 12.dp,
                containerColor = MaterialTheme.colorScheme.background,
                divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)) }
            ) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        text = {
                            Text(
                                text = label,
                                fontWeight = if (activeTab == idx) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        // Live 11-Metric Dashboard
                        item {
                            InstagramMigrationDashboardCard(
                                migration = unifiedMigration,
                                liveProgress = liveProgress
                            )
                        }

                        // Simple Step-by-Step Guide + ZIP Upload Button
                        item {
                            InstagramGuidedExportCard(
                                isBusy = isBusy,
                                onSelectZipClick = {
                                    zipPickerLauncher.launch(
                                        arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                                    )
                                }
                            )
                        }

                        // Live Background Progress & Pause/Resume/Retry/Cancel Controls
                        if (liveProgress.stage != MigrationPipelineStage.IDLE) {
                            item {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("migration_live_progress_card"),
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.45f))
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
                                            Text(
                                                text = "Import Progress • ${liveProgress.stage.name.replace('_', ' ')}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (liveProgress.totalItems > 0) {
                                                Text(
                                                    text = "${liveProgress.processedItems}/${liveProgress.totalItems}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = ElectricGreen,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        if (liveProgress.stage in setOf(
                                                MigrationPipelineStage.VALIDATING,
                                                MigrationPipelineStage.SCANNING,
                                                MigrationPipelineStage.ANALYSING
                                            )
                                        ) {
                                            LinearProgressIndicator(
                                                modifier = Modifier.fillMaxWidth(),
                                                color = ElectricGreen
                                            )
                                        } else {
                                            LinearProgressIndicator(
                                                progress = { liveProgress.progressFraction },
                                                modifier = Modifier.fillMaxWidth(),
                                                color = ElectricGreen
                                            )
                                        }
                                        Text(
                                            text = liveProgress.statusDetail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (liveProgress.stage == MigrationPipelineStage.RUNNING) {
                                                OutlinedButton(
                                                    onClick = { igViewModel.pauseMigration() },
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("migration_pause_button")
                                                ) {
                                                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Pause")
                                                }
                                            }
                                            if (liveProgress.stage == MigrationPipelineStage.PAUSED) {
                                                Button(
                                                    onClick = { igViewModel.resumeMigration() },
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("migration_resume_button")
                                                ) {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Resume")
                                                }
                                            }
                                            if (liveProgress.canRetryFailed) {
                                                OutlinedButton(
                                                    onClick = { igViewModel.retryFailedMigration() },
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("migration_retry_button")
                                                ) {
                                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Retry Failed")
                                                }
                                            }
                                            if (liveProgress.stage in setOf(
                                                    MigrationPipelineStage.RUNNING,
                                                    MigrationPipelineStage.PAUSED
                                                )
                                            ) {
                                                TextButton(
                                                    onClick = { igViewModel.cancelMigration() },
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag("migration_cancel_button")
                                                ) {
                                                    Icon(Icons.Rounded.Cancel, contentDescription = null, tint = RosePulse, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Cancel", color = RosePulse)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Preview & Confirmation Card
                        archivePreview?.let { preview ->
                            item {
                                InstagramArchivePreviewSection(
                                    preview = preview,
                                    selectedCategories = selectedCategories,
                                    targetVisibility = targetVisibility,
                                    consentAccepted = consentAccepted,
                                    mismatchOverrideAccepted = mismatchOverride,
                                    onToggleCategory = { igViewModel.toggleCategory(it) },
                                    onSelectAll = { igViewModel.selectAllDetectedCategories() },
                                    onSelectVisibility = { igViewModel.setTargetVisibility(it) },
                                    onToggleConsent = { consentAccepted = it },
                                    onToggleMismatchOverride = { mismatchOverride = it },
                                    onRequestConfirmStart = { showConfirmStartDialog = true },
                                    onDiscardPreview = { igViewModel.clearPreview() }
                                )
                            }
                        }

                        // Transparent Completion Report
                        completionReport?.let { report ->
                            item {
                                InstagramCompletionReportCard(report = report)
                            }
                        }
                    }

                    1 -> {
                        item {
                            InstagramImportedPostsReviewSection(
                                importedPosts = importedPosts,
                                onChangeVisibility = { postId, vis ->
                                    igViewModel.updateImportedPostVisibility(postId, vis)
                                }
                            )
                        }
                        item {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        }
                        item {
                            InstagramImportedMediaGallerySection(importedMedia = importedMedia)
                        }
                        item {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        }
                        item {
                            InstagramFollowersMatchSection(
                                candidates = followerCandidates,
                                onFollowVybesUser = { profile -> vybesViewModel.toggleFollow(profile) },
                                onInviteUsername = { handle ->
                                    MediaUtils.shareText(
                                        context,
                                        "Hey @$handle! I moved my memories over to VYBES — join me there!"
                                    )
                                }
                            )
                        }
                    }

                    2 -> {
                        item {
                            InstagramPrivateArchiveSection(
                                conversations = importedConversations,
                                onSelectConversation = { selectedArchiveConversation = it }
                            )
                        }
                    }

                    3 -> {
                        item {
                            InstagramAuditAndDeletionSection(
                                errors = errors,
                                auditLogs = auditLogs,
                                onRequestDeleteAll = { showDeleteConfirmDialog = true }
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun InstagramGuidedExportCard(
    isBusy: Boolean,
    onSelectZipClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("instagram_guided_export_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderZip,
                    contentDescription = null,
                    tint = ElectricGreen,
                    modifier = Modifier.size(28.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "How to Export Your Instagram ZIP",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Follow 4 quick steps inside the Instagram app — works on every account type.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "1. Open Instagram → Settings & Activity → Accounts Center",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "2. Tap Your information and permissions → Download your information",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "3. Choose All available information → Download to device → Format: JSON",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = ElectricGreen
                    )
                    Text(
                        text = "4. Download the ZIP file to your phone, then upload it below.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Button(
                onClick = onSelectZipClick,
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("start_migration_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricGreen,
                    contentColor = Color.Black
                )
            ) {
                Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isBusy) "Analyzing ZIP..." else "Select Instagram ZIP File",
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = NeonPurple,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Safe & private: scanned locally for malware & path traversal, duplicates skipped, temp files auto-wiped.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
