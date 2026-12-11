package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.VybesMediaImage
import com.example.data.model.ImportedConversation
import com.example.data.model.ImportedMedia
import com.example.data.model.InstagramCategoryType
import com.example.data.model.InstagramMigration
import com.example.data.model.MatchedFollowerCandidate
import com.example.data.model.MigrationArchivePreview
import com.example.data.model.MigrationAuditLog
import com.example.data.model.MigrationCompletionReport
import com.example.data.model.MigrationError
import com.example.data.model.MigrationLiveProgress
import com.example.data.model.MigrationPipelineStage
import com.example.data.model.OwnershipVerificationStatus
import com.example.data.model.UserProfile
import com.example.data.model.VybesPost
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RosePulse
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstagramMigrationDashboardCard(
    migration: InstagramMigration?,
    liveProgress: MigrationLiveProgress = MigrationLiveProgress()
) {
    val isLive = liveProgress.stage != MigrationPipelineStage.IDLE
    val filesDetected = if (isLive) liveProgress.filesDetected.toLong() else (migration?.totalDetectedFiles ?: 0L)
    val postsImported = if (isLive) liveProgress.postsImported.toLong() else (migration?.postsImported ?: 0L)
    val reelsImported = if (isLive) liveProgress.reelsImported.toLong() else (migration?.reelsImported ?: 0L)
    val photosImported = if (isLive) liveProgress.photosImported.toLong() else (migration?.photosImported ?: 0L)
    val videosImported = if (isLive) liveProgress.videosImported.toLong() else (migration?.videosImported ?: 0L)
    val followersProcessed = if (isLive) liveProgress.followersProcessed.toLong() else (migration?.followersImported ?: 0L)
    val followingProcessed = if (isLive) liveProgress.followingProcessed.toLong() else (migration?.followingImported ?: 0L)
    val conversationsImported = if (isLive) liveProgress.conversationsImported.toLong() else (migration?.conversationsImported ?: 0L)
    val messagesImported = if (isLive) liveProgress.messagesImported.toLong() else (migration?.messagesImported ?: 0L)
    val failedRecords = if (isLive) liveProgress.failedItems.toLong() else (migration?.failedImports ?: 0L)
    val unsupportedRecords = if (isLive) liveProgress.unsupportedRecords.toLong() else (migration?.unsupportedItemsCount ?: 0L)

    val statusBadge = when {
        isLive -> liveProgress.stage.name.replace('_', ' ')
        !migration?.status.isNullOrBlank() && migration?.status != "IDLE" -> migration!!.status.replace('_', ' ')
        else -> "READY"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("instagram_migration_dashboard"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Live Migration Dashboard",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            !migration?.exportInstagramUsername.isNullOrBlank() ->
                                "Imported account: @${migration?.exportInstagramUsername}"
                            else -> "Upload your official Instagram ZIP to track live import metrics"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (statusBadge == "COMPLETED" || statusBadge == "RUNNING") {
                        ElectricGreen.copy(alpha = 0.16f)
                    } else {
                        NeonPurple.copy(alpha = 0.16f)
                    }
                ) {
                    Text(
                        text = statusBadge,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (statusBadge == "COMPLETED" || statusBadge == "RUNNING") ElectricGreen else NeonPurple
                    )
                }
            }

            // All 11 required live migration metrics
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DashboardStatPill("Files Detected", filesDetected, testTag = "metric_files_detected")
                DashboardStatPill("Posts", postsImported, testTag = "metric_posts_imported")
                DashboardStatPill("Reels", reelsImported, testTag = "metric_reels_imported")
                DashboardStatPill("Photos", photosImported, testTag = "metric_photos_imported")
                DashboardStatPill("Videos", videosImported, testTag = "metric_videos_imported")
                DashboardStatPill("Followers", followersProcessed, testTag = "metric_followers_processed")
                DashboardStatPill("Following", followingProcessed, testTag = "metric_following_processed")
                DashboardStatPill("Conversations", conversationsImported, testTag = "metric_conversations_imported")
                DashboardStatPill("Messages", messagesImported, testTag = "metric_messages_imported")
                DashboardStatPill(
                    label = "Failed",
                    value = failedRecords,
                    accent = if (failedRecords > 0L) RosePulse else MaterialTheme.colorScheme.onSurfaceVariant,
                    testTag = "metric_failed_records"
                )
                DashboardStatPill("Unsupported", unsupportedRecords, testTag = "metric_unsupported_records")
            }
        }
    }
}

@Composable
private fun DashboardStatPill(
    label: String,
    value: Long,
    accent: Color = ElectricGreen,
    testTag: String = ""
) {
    Surface(
        modifier = if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstagramArchivePreviewSection(
    preview: MigrationArchivePreview,
    selectedCategories: Set<InstagramCategoryType>,
    targetVisibility: String,
    consentAccepted: Boolean,
    mismatchOverrideAccepted: Boolean,
    onToggleCategory: (InstagramCategoryType) -> Unit,
    onSelectAll: () -> Unit,
    onSelectVisibility: (String) -> Unit,
    onToggleConsent: (Boolean) -> Unit,
    onToggleMismatchOverride: (Boolean) -> Unit,
    onRequestConfirmStart: () -> Unit,
    onDiscardPreview: () -> Unit
) {
    val isMismatch = preview.ownership.status == OwnershipVerificationStatus.MISMATCH_BLOCKED
    val canStart = selectedCategories.isNotEmpty() && consentAccepted && (!isMismatch || mismatchOverrideAccepted)
    val prof = preview.archive.profile

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("instagram_archive_preview_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = ElectricGreen)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Migration Preview: ${preview.archive.archiveFileName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = buildString {
                            if (prof.username.isNotBlank()) append("@${prof.username} • ")
                            append("${preview.archive.totalFilesScanned} safe files scanned")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (prof.displayName.isNotBlank() || prof.bio.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (prof.displayName.isNotBlank()) {
                            Text(
                                text = prof.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (prof.bio.isNotBlank()) {
                            Text(
                                text = prof.bio,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Account Ownership Verification Banner
            val ownershipColor = when (preview.ownership.status) {
                OwnershipVerificationStatus.VERIFIED_MATCH -> ElectricGreen
                OwnershipVerificationStatus.NO_CONNECTED_ACCOUNT -> NeonPurple
                OwnershipVerificationStatus.MISMATCH_BLOCKED -> RosePulse
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ownershipColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, ownershipColor.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = if (isMismatch) Icons.Rounded.WarningAmber else Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = ownershipColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = when (preview.ownership.status) {
                                OwnershipVerificationStatus.VERIFIED_MATCH -> "Account Match Verified"
                                OwnershipVerificationStatus.NO_CONNECTED_ACCOUNT -> "Account Ownership Check"
                                OwnershipVerificationStatus.MISMATCH_BLOCKED -> "Different Instagram Account Detected"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = ownershipColor
                        )
                    }
                    Text(
                        text = preview.ownership.message,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (isMismatch) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { onToggleMismatchOverride(!mismatchOverrideAccepted) }
                        ) {
                            Checkbox(
                                checked = mismatchOverrideAccepted,
                                onCheckedChange = onToggleMismatchOverride
                            )
                            Text(
                                text = "I own both Instagram accounts and confirm importing this archive into my VYBES account.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            if (preview.securityWarnings.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RosePulse.copy(alpha = 0.12f)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Security Scanner Blocked ${preview.securityWarnings.size} Unsafe Entry(ies)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = RosePulse
                        )
                        preview.securityWarnings.take(3).forEach { w ->
                            Text(text = "• $w", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Detected Data Categories",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onSelectAll) {
                    Text("Select All Detected")
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                preview.categories.forEach { cat ->
                    val checked = cat.category in selectedCategories
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onToggleCategory(cat.category) }
                            .testTag("category_row_${cat.category.code}"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = if (checked) 0.95f else 0.55f),
                        border = BorderStroke(
                            1.dp,
                            if (checked) ElectricGreen.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggleCategory(cat.category) })
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = cat.category.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "(${cat.detectedCount})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (cat.detectedCount > 0) ElectricGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = cat.previewNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            Text(
                text = "Who should see imported Posts & Reels?",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "PRIVATE" to "Private Review (Recommended)",
                    "FOLLOWERS" to "Followers",
                    "PUBLIC" to "Public on Profile"
                ).forEach { (code, label) ->
                    FilterChip(
                        selected = targetVisibility == code,
                        onClick = { onSelectVisibility(code) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleConsent(!consentAccepted) }
                    .testTag("migration_consent_checkbox")
            ) {
                Checkbox(checked = consentAccepted, onCheckedChange = onToggleConsent)
                Text(
                    text = "I confirm this is my own Instagram ZIP export. Imported messages stay strictly private to me, and VYBES will never auto-follow or auto-message anyone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDiscardPreview, modifier = Modifier.weight(1f)) {
                    Text("Cancel")
                }
                Button(
                    onClick = onRequestConfirmStart,
                    enabled = canStart,
                    modifier = Modifier
                        .weight(1.5f)
                        .testTag("confirm_start_migration_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricGreen,
                        contentColor = Color.Black
                    )
                ) {
                    Text(
                        text = "Confirm & Import (${selectedCategories.size})",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun InstagramCompletionReportCard(
    report: MigrationCompletionReport
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("instagram_completion_report_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = ElectricGreen)
                Text(
                    text = "Import Report • ${report.status.replace('_', ' ')}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "Archive: ${report.archiveFileName} • ${report.totalDetectedFiles} files • ${report.skippedDuplicatesCount} duplicates skipped • ${report.failedCount} failed",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (report.importedSummary.isNotEmpty()) {
                Text("Successfully Imported", style = MaterialTheme.typography.labelLarge, color = ElectricGreen)
                report.importedSummary.forEach { (cat, count) ->
                    Text("• ${cat.label}: $count", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (report.partiallyImportedSummary.isNotEmpty()) {
                Text("Partially Imported (Metadata preserved / video requires cloud storage)", style = MaterialTheme.typography.labelLarge, color = NeonPurple)
                report.partiallyImportedSummary.forEach { (cat, count) ->
                    Text("• ${cat.label}: $count", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (report.errors.isNotEmpty()) {
                Text("Warnings & Errors (${report.errors.size})", style = MaterialTheme.typography.labelLarge, color = RosePulse)
                report.errors.take(5).forEach { err ->
                    Text("• [${err.errorCode}] ${err.message}", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (report.unsupportedItems.isNotEmpty()) {
                Text("Unavailable / Unsupported Instagram Data", style = MaterialTheme.typography.labelLarge)
                report.unsupportedItems.forEach { item ->
                    Text(
                        "• ${item.categoryLabel}: ${item.reason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun InstagramImportedPostsReviewSection(
    importedPosts: List<VybesPost>,
    onChangeVisibility: (postId: String, visibility: String) -> Unit
) {
    if (importedPosts.isEmpty()) {
        Text(
            text = "No imported Instagram posts or reels yet. Upload your Instagram ZIP export on the Import tab to get started.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Imported Posts & Reels (${importedPosts.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Imported posts appear on your VYBES Profile and imported reels appear in VYBES Reels. Choose who can see each item:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        importedPosts.forEach { post ->
            val isPrivate = post.visibility == "PRIVATE" || post.status == "ARCHIVED"
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (post.mediaUrl.isNotBlank()) {
                            VybesMediaImage(
                                url = post.mediaUrl,
                                contentDescription = "Imported Instagram post thumbnail",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = post.caption.ifBlank { "Imported Instagram ${post.mediaType}" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${post.mediaType} • ${if (isPrivate) "Private Review" else post.visibility} • ${formatArchiveDate(post.originalCreatedAtEpochMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isPrivate) NeonPurple else ElectricGreen
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { onChangeVisibility(post.id, "PRIVATE") },
                            enabled = !isPrivate,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Private", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onChangeVisibility(post.id, "FOLLOWERS") },
                            enabled = post.visibility != "FOLLOWERS",
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Followers", style = MaterialTheme.typography.labelSmall)
                        }
                        Button(
                            onClick = { onChangeVisibility(post.id, "PUBLIC") },
                            enabled = post.visibility != "PUBLIC",
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Publish", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InstagramImportedMediaGallerySection(
    importedMedia: List<ImportedMedia>
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Imported Photos, Videos & Attachments (${importedMedia.size})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        if (importedMedia.isEmpty()) {
            Text(
                text = "Imported photos, videos, profile pictures, and chat attachments will stay accessible here after migration.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }
        importedMedia.take(25).forEach { media ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (media.storedUrl.isNotBlank()) {
                        VybesMediaImage(
                            url = media.storedUrl,
                            contentDescription = "Imported ${media.mediaType}",
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    } else {
                        Icon(
                            imageVector = if (media.mediaType == "VIDEO") Icons.Rounded.Videocam else Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            tint = if (media.mediaType == "VIDEO") NeonPurple else ElectricGreen,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = media.caption.ifBlank { media.originalPath.substringAfterLast('/') },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${media.mediaType} • ${media.importStatus} • ${formatArchiveDate(media.originalCreatedAtEpochMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InstagramFollowersMatchSection(
    candidates: List<MatchedFollowerCandidate>,
    onFollowVybesUser: (UserProfile) -> Unit,
    onInviteUsername: (String) -> Unit
) {
    if (candidates.isEmpty()) {
        Text(
            text = "No imported followers or following lists yet. VYBES matches verified accounts here and never auto-follows anyone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Followers & Following (${candidates.size}) — Optional Follow or Invite",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        candidates.take(40).forEach { cand ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "@${cand.instagramUsername}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (cand.matchedVybesProfile != null) {
                                "${if (cand.isFollower) "IG Follower" else "IG Following"} • Verified match on VYBES"
                            } else {
                                "${if (cand.isFollower) "IG Follower" else "IG Following"} • Not on VYBES yet"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (cand.matchedVybesProfile != null) ElectricGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (cand.matchedVybesProfile != null) {
                        OutlinedButton(
                            onClick = { onFollowVybesUser(cand.matchedVybesProfile) },
                            enabled = !cand.alreadyFollowingOnVybes
                        ) {
                            Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (cand.alreadyFollowingOnVybes) "Following" else "Follow")
                        }
                    } else {
                        TextButton(onClick = { onInviteUsername(cand.instagramUsername) }) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Invite")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InstagramPrivateArchiveSection(
    conversations: List<ImportedConversation>,
    onSelectConversation: (ImportedConversation) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = NeonPurple.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.35f))
    ) {
        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(18.dp))
            Text(
                text = "Strictly Private Read-Only Archive: Only your signed-in VYBES account can read these historical Instagram conversations. No messages are sent or shared.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    if (conversations.isEmpty()) {
        Text(
            text = "No imported Instagram DM or group conversations yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        conversations.forEach { conv ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectConversation(conv) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (conv.groupChat) Icons.Rounded.Groups else Icons.Rounded.Forum,
                        contentDescription = null,
                        tint = if (conv.groupChat) ElectricGreen else NeonPurple
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = conv.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = conv.lastMessagePreview.ifBlank { "${conv.messageCount} archived messages" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${if (conv.groupChat) "Group" else "Direct"} • ${conv.messageCount} msgs • ${conv.attachmentCount} attachments • ${formatArchiveDate(conv.lastMessageTimestampEpochMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InstagramConversationArchiveDialog(
    conversation: ImportedConversation,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(conversation.title, fontWeight = FontWeight.Bold)
                Text(
                    text = "Private Read-Only Instagram Archive • ${conversation.participantNames.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(conversation.messages) { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = msg.senderName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = NeonPurple
                                )
                                Text(
                                    text = formatArchiveDate(msg.timestampEpochMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(text = msg.content, style = MaterialTheme.typography.bodySmall)
                            if (msg.reactionSummary.isNotBlank()) {
                                Text(
                                    text = "Reactions: ${msg.reactionSummary}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricGreen
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun InstagramAuditAndDeletionSection(
    errors: List<MigrationError>,
    auditLogs: List<MigrationAuditLog>,
    onRequestDeleteAll: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (errors.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = RosePulse.copy(alpha = 0.1f),
                border = BorderStroke(1.dp, RosePulse.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = RosePulse, modifier = Modifier.size(18.dp))
                        Text("Recorded Import Errors (${errors.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = RosePulse)
                    }
                    errors.take(8).forEach { err ->
                        Text("• [${err.errorCode}] ${err.message}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(18.dp))
                    Text("Security & Migration Audit Log", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                if (auditLogs.isEmpty()) {
                    Text("No Instagram import activity recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    auditLogs.take(12).forEach { log ->
                        Text(
                            text = "• [${log.action} / ${log.outcome}] ${log.details}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Button(
            onClick = onRequestDeleteAll,
            colors = ButtonDefaults.buttonColors(containerColor = RosePulse, contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("delete_all_instagram_data_button")
        ) {
            Icon(Icons.Rounded.DeleteForever, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Delete All Imported Instagram Data")
        }
    }
}

private fun formatArchiveDate(epochMs: Long): String {
    if (epochMs <= 0L) return "Date unavailable"
    return runCatching {
        SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMs))
    }.getOrDefault("Date unavailable")
}
