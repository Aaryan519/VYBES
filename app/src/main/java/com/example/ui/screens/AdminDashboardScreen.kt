package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import com.example.data.model.CopyrightClaim
import com.example.data.model.ModerationReport
import com.example.data.model.MusicArtist
import com.example.data.model.MusicCommunity
import com.example.data.model.TeamMember
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VybesPost
import com.example.data.model.VybesTrack
import com.example.music.ui.AdminWorldwideUploadSection
import com.example.ui.components.GradientAvatar
import com.example.ui.components.VerifiedBadge
import com.example.ui.components.VybesEmptyState
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RosePulse
import com.example.ui.viewmodel.VybesMainViewModel
import kotlinx.coroutines.launch

@Composable
fun AdminDashboardScreen(
    viewModel: VybesMainViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val scope = rememberCoroutineScope()
    val isAppOwner by viewModel.isAppOwner.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(isAdmin) {
        if (isAdmin) {
            viewModel.ensureAdminStreamsStarted()
        }
    }
    val appConfig by viewModel.appConfig.collectAsStateWithLifecycle()
    val teamMembers by viewModel.teamMembers.collectAsStateWithLifecycle()
    val adminProfiles by viewModel.adminProfiles.collectAsStateWithLifecycle()
    val adminReports by viewModel.adminReports.collectAsStateWithLifecycle()
    val adminAllPosts by viewModel.adminAllPosts.collectAsStateWithLifecycle()
    val adminAllTracks by viewModel.adminAllTracks.collectAsStateWithLifecycle()
    val adminAllArtists by viewModel.adminAllArtists.collectAsStateWithLifecycle()
    val adminCopyrightClaims by viewModel.adminCopyrightClaims.collectAsStateWithLifecycle()
    val pendingLyricsSubmissions by viewModel.pendingLyricsSubmissionsAdmin.collectAsStateWithLifecycle()
    val globalCatalogueSummary by viewModel.globalCatalogueSummary.collectAsStateWithLifecycle()
    val distributionPartners by viewModel.distributionPartners.collectAsStateWithLifecycle()
    val releaseDeliveries by viewModel.releaseDeliveries.collectAsStateWithLifecycle()
    val ingestionJobs by viewModel.ingestionJobs.collectAsStateWithLifecycle()
    val musicRightsList by viewModel.musicRightsList.collectAsStateWithLifecycle()
    val catalogueUpdates by viewModel.catalogueUpdates.collectAsStateWithLifecycle()
    val takedownRequests by viewModel.takedownRequests.collectAsStateWithLifecycle()
    val providerHealthReports by viewModel.providerHealthReports.collectAsStateWithLifecycle()
    val isCheckingProviders by viewModel.isCheckingProviders.collectAsStateWithLifecycle()
    val storiesState by viewModel.storiesState.collectAsStateWithLifecycle()
    val communitiesState by viewModel.communitiesState.collectAsStateWithLifecycle()
    val adminCallMetrics by viewModel.adminCallMetrics.collectAsStateWithLifecycle()
    val adminCallAbuseReports by viewModel.adminCallAbuseReports.collectAsStateWithLifecycle()
    val userMusicRole by viewModel.userMusicRole.collectAsStateWithLifecycle()
    val bulkUploadProgress by viewModel.bulkUploadProgress.collectAsStateWithLifecycle()
    val canUploadWorldwideMusic = isAppOwner || userMusicRole.uppercase() in setOf("OWNER", "ADMIN", "MUSIC_ADMIN")
    val canDeleteWorldwideMusic = isAppOwner || userMusicRole.uppercase() in setOf("OWNER", "ADMIN")

    val stories = (storiesState as? UiState.Success)?.data ?: emptyList()
    val communities = (communitiesState as? UiState.Success)?.data ?: emptyList()
    val reelsCount = adminAllPosts.count { it.mediaType == "REEL" && it.status == "ACTIVE" }
    val activeUsersCount = adminProfiles.count { !it.suspended }
    val suspendedCount = adminProfiles.count { it.suspended }
    val openReportsCount = adminReports.count { it.status == "OPEN" }
    val pendingTracksCount = adminAllTracks.count { it.status == "PENDING_REVIEW" }
    val openClaimsCount = adminCopyrightClaims.count { it.status == "OPEN" }
    val teamMemberIds = remember(teamMembers) { teamMembers.map { it.userId }.toSet() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var openUploadInBulkMode by remember { mutableStateOf(false) }
    var userSearch by remember { mutableStateOf("") }
    var showAddTeamDialog by remember { mutableStateOf(false) }

    // Editable drafts synced with live appConfig
    var announcementDraft by remember { mutableStateOf(appConfig.announcementBanner) }
    var maintenanceMsgDraft by remember { mutableStateOf(appConfig.maintenanceMessage) }
    LaunchedEffect(appConfig.announcementBanner, appConfig.maintenanceMessage) {
        announcementDraft = appConfig.announcementBanner
        if (appConfig.maintenanceMessage.isNotBlank()) {
            maintenanceMsgDraft = appConfig.maintenanceMessage
        }
    }

    val tabs = listOf(
        "Control",
        "Upload Songs",
        "Music (${pendingTracksCount + openClaimsCount})",
        "Global Catalogue (${distributionPartners.count { it.active }})",
        "Team (${teamMembers.size + 1})",
        "Users (${adminProfiles.size})",
        "Content (${adminAllPosts.size})",
        "Reports ($openReportsCount)",
        "Calling (${adminCallMetrics.activeCallsCount})"
    )

    if (showAddTeamDialog && isAppOwner) {
        var roleDraft by remember { mutableStateOf("MODERATOR") }
        var query by remember { mutableStateOf("") }
        val candidates = remember(adminProfiles, teamMemberIds, query) {
            adminProfiles.filter {
                it.userId != viewModel.currentUserId &&
                    !teamMemberIds.contains(it.userId) &&
                    (query.isBlank() ||
                        it.username.contains(query, ignoreCase = true) ||
                        it.displayName.contains(query, ignoreCase = true))
            }
        }

        AlertDialog(
            onDismissRequest = { showAddTeamDialog = false },
            title = { Text("Add Vybes Team Member") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Appoint a trusted user to your operations & moderation team. Only the App Owner can grant or revoke team access.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = roleDraft == "ADMIN",
                            onClick = { roleDraft = "ADMIN" },
                            label = { Text("Team Admin") }
                        )
                        FilterChip(
                            selected = roleDraft == "MODERATOR",
                            onClick = { roleDraft = "MODERATOR" },
                            label = { Text("Moderator") }
                        )
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search users by name or @id…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (candidates.isEmpty()) {
                        Text(
                            "No eligible users found. Ask a teammate to sign in with Google first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 220.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(candidates, key = { it.userId }) { user ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    GradientAvatar(user.avatarUrl, user.username, size = 38.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(user.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("@${user.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                viewModel.repo.ownerAddTeamMember(user, roleDraft)
                                                    .onSuccess {
                                                        viewModel.showMessage("@${user.username} added as $roleDraft")
                                                        showAddTeamDialog = false
                                                    }
                                                    .onFailure {
                                                        viewModel.showMessage(it.localizedMessage ?: "Couldn't add team member")
                                                    }
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Add")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAddTeamDialog = false }) { Text("Close") }
            }
        )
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
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("admin_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = ElectricGreen)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAppOwner) "VYBES Owner Control" else "VYBES Team Control",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isAppOwner) "Founder Super-Admin • imaryan315@gmail.com" else "Authorized Operations & Moderation Team",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricGreen
                    )
                }
            }

            if (!isAdmin) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    VybesEmptyState(
                        icon = Icons.Rounded.AdminPanelSettings,
                        title = "App Owner & Team Access Only",
                        subtitle = "This control center is restricted to the VYBES Founder and appointed Team Moderators."
                    )
                }
            } else {
                ScrollableTabRow(
                    selectedTabIndex = selectedTab.coerceIn(0, tabs.lastIndex),
                    edgePadding = 12.dp,
                    containerColor = MaterialTheme.colorScheme.background
                ) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(label, maxLines = 1) },
                            modifier = Modifier.testTag("admin_tab_$idx")
                        )
                    }
                }

                if (selectedTab == 8) {
                    AdminCallingMonitorSection(
                        metrics = adminCallMetrics,
                        abuseReports = adminCallAbuseReports,
                        onResolveAbuseReport = { reportId, status ->
                            viewModel.adminResolveCallAbuseReport(reportId, status)
                        }
                    )
                } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        // TAB 0: GLOBAL APP CONTROL
                        0 -> {
                            item(key = "kpi_grid") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AdminKpiCard("Users", adminProfiles.size.toString(), NeonPurple, Modifier.weight(1f))
                                        AdminKpiCard("Active", activeUsersCount.toString(), ElectricGreen, Modifier.weight(1f))
                                        AdminKpiCard("Suspended", suspendedCount.toString(), RosePulse, Modifier.weight(1f))
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AdminKpiCard("Posts", adminAllPosts.size.toString(), NeonPurple, Modifier.weight(1f))
                                        AdminKpiCard("Reels", reelsCount.toString(), ElectricGreen, Modifier.weight(1f))
                                        AdminKpiCard("Tracks", adminAllTracks.size.toString(), MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                                    }
                                }
                            }

                            if (canUploadWorldwideMusic) {
                                item(key = "quick_upload_songs_cta") {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.55f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.LibraryMusic,
                                                    contentDescription = null,
                                                    tint = ElectricGreen,
                                                    modifier = Modifier.size(30.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        "Upload Worldwide Songs",
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        "Publish 1 song or bulk import 500+ songs from a folder, CSV, JSON, or links globally.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Button(
                                                    onClick = {
                                                        openUploadInBulkMode = true
                                                        selectedTab = 1
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = Color.Black),
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("admin_quick_open_bulk_upload_btn")
                                                ) {
                                                    Text("Bulk Upload (500+)", fontWeight = FontWeight.Bold, maxLines = 1)
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        openUploadInBulkMode = false
                                                        selectedTab = 1
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("admin_quick_open_upload_songs_btn")
                                                ) {
                                                    Text("Single Song", fontWeight = FontWeight.SemiBold, maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Global Announcement Broadcast
                            item(key = "announcement_control") {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Rounded.Campaign, contentDescription = null, tint = ElectricGreen)
                                            Text("Global Announcement Banner", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        }
                                        Text(
                                            "Broadcast an official message to every VYBES user's Home Feed in real time.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        OutlinedTextField(
                                            value = announcementDraft,
                                            onValueChange = { announcementDraft = it.take(240) },
                                            placeholder = { Text("e.g. New VYBES MUSIC Listening Rooms live now!") },
                                            maxLines = 3,
                                            modifier = Modifier.fillMaxWidth().testTag("admin_announcement_input")
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    scope.launch {
                                                        viewModel.repo.adminUpdateAppConfig(
                                                            appConfig.copy(announcementBanner = announcementDraft.trim())
                                                        ).onSuccess {
                                                            viewModel.showMessage("Global announcement updated")
                                                        }.onFailure {
                                                            viewModel.showMessage(it.localizedMessage ?: "Failed to update banner")
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.weight(1f).testTag("admin_publish_announcement_button"),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text("Broadcast Live")
                                            }
                                            if (appConfig.announcementBanner.isNotBlank()) {
                                                OutlinedButton(
                                                    onClick = {
                                                        announcementDraft = ""
                                                        scope.launch {
                                                            viewModel.repo.adminUpdateAppConfig(appConfig.copy(announcementBanner = ""))
                                                                .onSuccess { viewModel.showMessage("Announcement cleared") }
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(12.dp)
                                                ) {
                                                    Text("Clear")
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Maintenance Mode Kill-Switch
                            item(key = "maintenance_control") {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(
                                        1.dp,
                                        if (appConfig.maintenanceMode) RosePulse else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Rounded.Construction, contentDescription = null, tint = if (appConfig.maintenanceMode) RosePulse else NeonPurple)
                                                Column {
                                                    Text("Maintenance Mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                    Text(
                                                        "Lock app for regular users while Owner & Team retain full access",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Switch(
                                                checked = appConfig.maintenanceMode,
                                                onCheckedChange = { enabled ->
                                                    scope.launch {
                                                        viewModel.repo.adminUpdateAppConfig(
                                                            appConfig.copy(
                                                                maintenanceMode = enabled,
                                                                maintenanceMessage = maintenanceMsgDraft.ifBlank {
                                                                    "VYBES is currently undergoing scheduled maintenance. Please check back shortly."
                                                                }
                                                            )
                                                        ).onSuccess {
                                                            viewModel.showMessage(if (enabled) "Maintenance mode ENABLED" else "Maintenance mode disabled — App is live")
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.testTag("admin_maintenance_switch")
                                            )
                                        }
                                        OutlinedTextField(
                                            value = maintenanceMsgDraft,
                                            onValueChange = { maintenanceMsgDraft = it.take(240) },
                                            label = { Text("Maintenance Screen Message") },
                                            maxLines = 2,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    viewModel.repo.adminUpdateAppConfig(
                                                        appConfig.copy(maintenanceMessage = maintenanceMsgDraft.trim())
                                                    ).onSuccess { viewModel.showMessage("Maintenance message saved") }
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Save Message")
                                        }
                                    }
                                }
                            }

                            // Platform Feature Switches
                            item(key = "feature_switches") {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("Global Feature Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            "Pause or resume platform features across all regular accounts instantly.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        AdminFeatureToggleRow(
                                            title = "Allow New Posts & Music Shares",
                                            checked = appConfig.allowNewPosts,
                                            onCheckedChange = { v ->
                                                scope.launch { viewModel.repo.adminUpdateAppConfig(appConfig.copy(allowNewPosts = v)) }
                                            }
                                        )
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                        AdminFeatureToggleRow(
                                            title = "Allow 24-Hour Stories",
                                            checked = appConfig.allowStories,
                                            onCheckedChange = { v ->
                                                scope.launch { viewModel.repo.adminUpdateAppConfig(appConfig.copy(allowStories = v)) }
                                            }
                                        )
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                        AdminFeatureToggleRow(
                                            title = "Allow Short-Video Reels",
                                            checked = appConfig.allowReels,
                                            onCheckedChange = { v ->
                                                scope.launch { viewModel.repo.adminUpdateAppConfig(appConfig.copy(allowReels = v)) }
                                            }
                                        )
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                        AdminFeatureToggleRow(
                                            title = "Allow Direct Messaging",
                                            checked = appConfig.allowMessaging,
                                            onCheckedChange = { v ->
                                                scope.launch { viewModel.repo.adminUpdateAppConfig(appConfig.copy(allowMessaging = v)) }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // TAB 1: UPLOAD WORLDWIDE SONGS
                        1 -> {
                            item(key = "worldwide_upload_studio") {
                                AdminWorldwideUploadSection(
                                    canUpload = canUploadWorldwideMusic,
                                    userRoleLabel = if (isAppOwner) "OWNER" else userMusicRole,
                                    onUploadWorldwideTrack = viewModel::adminUploadWorldwideTrack,
                                    onPreviewTrack = { previewTrack -> viewModel.playTrackInVybes(previewTrack) },
                                    existingTracks = adminAllTracks,
                                    bulkUploadProgress = bulkUploadProgress,
                                    onBulkUploadWorldwideTracks = { list -> viewModel.adminBulkUploadWorldwideTracks(list) },
                                    onCancelBulkUpload = viewModel::cancelBulkMusicUpload,
                                    initialBulkMode = openUploadInBulkMode
                                )
                            }

                            item(key = "uploaded_worldwide_catalog_header") {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Uploaded Worldwide Catalog (${adminAllTracks.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (adminAllTracks.isEmpty()) {
                                item(key = "uploaded_worldwide_empty") {
                                    Text(
                                        "Songs you publish above appear here immediately and stream live to VYBES Music listeners worldwide.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                items(adminAllTracks.take(30), key = { "up_${it.id}" }) { track ->
                                    val isLive = track.status.equals("APPROVED", ignoreCase = true) && !track.takedownActive
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            com.example.music.ui.MusicArtworkThumb(
                                                artworkUrl = track.artworkUrl,
                                                contentDescription = track.title,
                                                size = 48.dp,
                                                cornerRadius = 10.dp
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(track.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    "${track.artistName} • ${track.region.ifBlank { "Global" }} • ${track.language.ifBlank { "English" }}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    "${if (isLive) "LIVE" else track.status} • ${track.authorizedTerritories.ifEmpty { listOf("GLOBAL") }.joinToString(", ")} • ${track.playsCount} plays",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isLive) ElectricGreen else RosePulse
                                                )
                                            }
                                            IconButton(onClick = { viewModel.playTrackInVybes(track, adminAllTracks) }) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play uploaded song", tint = ElectricGreen)
                                            }
                                            if (canUploadWorldwideMusic) {
                                                IconButton(onClick = { viewModel.adminSetTrackPublished(track.id, !isLive) }) {
                                                    Icon(
                                                        imageVector = if (isLive) Icons.Rounded.Archive else Icons.Rounded.CheckCircle,
                                                        contentDescription = if (isLive) "Unpublish song" else "Publish song",
                                                        tint = if (isLive) MaterialTheme.colorScheme.onSurfaceVariant else ElectricGreen
                                                    )
                                                }
                                            }
                                            if (canDeleteWorldwideMusic) {
                                                IconButton(onClick = { viewModel.adminDeleteTrack(track.id, track.title) }) {
                                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete song", tint = RosePulse)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // TAB 2: VYBES MUSIC MODERATION, ARTISTS & COPYRIGHT TAKEDOWN
                        2 -> {
                            item(key = "music_kpi_grid") {
                                val totalPlays = adminAllTracks.sumOf { it.playsCount }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AdminKpiCard("Tracks", adminAllTracks.size.toString(), NeonPurple, Modifier.weight(1f))
                                        AdminKpiCard("Pending", pendingTracksCount.toString(), ElectricGreen, Modifier.weight(1f))
                                        AdminKpiCard("Claims", openClaimsCount.toString(), RosePulse, Modifier.weight(1f))
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AdminKpiCard("Artists", adminAllArtists.size.toString(), NeonPurple, Modifier.weight(1f))
                                        AdminKpiCard("Verified", adminAllArtists.count { it.verified }.toString(), ElectricGreen, Modifier.weight(1f))
                                        AdminKpiCard("Streams", totalPlays.toString(), MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                                    }
                                }
                            }

                            item(key = "pending_tracks_header") {
                                Text(
                                    "Artist Track Submissions (${adminAllTracks.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (adminAllTracks.isEmpty()) {
                                item(key = "empty_tracks") {
                                    VybesEmptyState(
                                        icon = Icons.Rounded.LibraryMusic,
                                        title = "No artist track submissions yet",
                                        subtitle = "Tracks uploaded through Artist Studio enter PENDING_REVIEW here for rights approval."
                                    )
                                }
                            } else {
                                items(adminAllTracks.sortedBy { if (it.status == "PENDING_REVIEW") 0 else 1 }, key = { "trk_${it.id}" }) { track ->
                                    AdminMusicTrackCard(
                                        track = track,
                                        onPlay = { viewModel.playTrackInVybes(track) },
                                        onApprove = { viewModel.adminModerateTrack(track.id, "APPROVED", true) },
                                        onReject = { viewModel.adminModerateTrack(track.id, "REJECTED", false) },
                                        onTakedown = { viewModel.adminModerateTrack(track.id, "TAKEDOWN", false) }
                                    )
                                }
                            }

                            item(key = "claims_header") {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Copyright & DMCA Claims (${adminCopyrightClaims.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (adminCopyrightClaims.isEmpty()) {
                                item(key = "empty_claims") {
                                    Text(
                                        "No copyright claims filed. Upholding a claim takes down the track and adds a repeat-infringer strike (3 strikes = artist suspension).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                items(adminCopyrightClaims, key = { "clm_${it.id}" }) { claim ->
                                    AdminCopyrightClaimCard(
                                        claim = claim,
                                        onUphold = { viewModel.adminResolveCopyrightClaim(claim, upholdTakedown = true) },
                                        onDismiss = { viewModel.adminResolveCopyrightClaim(claim, upholdTakedown = false) }
                                    )
                                }
                            }

                            item(key = "lyrics_submissions_header") {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Artist Lyrics Portal Submissions (${pendingLyricsSubmissions.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (pendingLyricsSubmissions.isEmpty()) {
                                item(key = "empty_lyrics_submissions") {
                                    Text(
                                        "No lyrics submissions awaiting moderation.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                items(pendingLyricsSubmissions, key = { "lyr_${it.id}" }) { sub ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                "${sub.trackTitle} — ${sub.artistName}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                "Lang: ${sub.language} • Status: ${sub.status} • Credits: ${sub.songwriterCredits.joinToString(", ")}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            val previewLine = sub.syncedLyricsLrc.ifBlank { sub.plainLyrics }.lineSequence().firstOrNull().orEmpty()
                                            if (previewLine.isNotBlank()) {
                                                Text(
                                                    previewLine,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (sub.status == "PENDING_REVIEW") {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = { viewModel.adminModerateLyricsSubmission(sub, approve = true, reviewerNotes = "Verified rights & approved") },
                                                        colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = MaterialTheme.colorScheme.background)
                                                    ) {
                                                        Text("Approve & Publish")
                                                    }
                                                    OutlinedButton(
                                                        onClick = { viewModel.adminModerateLyricsSubmission(sub, approve = false, reviewerNotes = "Rights or formatting issue") }
                                                    ) {
                                                        Text("Reject", color = RosePulse)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "artists_header") {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "VYBES MUSIC Artists (${adminAllArtists.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (adminAllArtists.isEmpty()) {
                                item(key = "empty_artists") {
                                    Text(
                                        "Registered artists will appear here for badge verification and strike oversight.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                items(adminAllArtists, key = { "art_${it.id}" }) { artist ->
                                    AdminArtistCard(
                                        artist = artist,
                                        onToggleVerify = { viewModel.adminUpdateArtistStatus(artist.id, verified = !artist.verified) },
                                        onToggleSuspend = { viewModel.adminUpdateArtistStatus(artist.id, suspended = !artist.suspended) }
                                    )
                                }
                            }
                        }

                        // TAB 3: GLOBAL CATALOGUE & AUTOMATIC NEW RELEASE DISTRIBUTION
                        3 -> {
                            item(key = "global_catalogue_root") {
                                AdminGlobalCatalogueSection(
                                    summary = globalCatalogueSummary,
                                    partners = distributionPartners,
                                    deliveries = releaseDeliveries,
                                    jobs = ingestionJobs,
                                    rightsList = musicRightsList,
                                    updates = catalogueUpdates,
                                    takedowns = takedownRequests,
                                    onRegisterPartner = { name, ddexId, pType, method, endpoint, territories, secret, onDone ->
                                        viewModel.adminRegisterDistributionPartner(
                                            name = name,
                                            ddexPartyId = ddexId,
                                            partnerType = pType,
                                            deliveryMethod = method,
                                            endpointOrHost = endpoint,
                                            authorizedTerritories = territories,
                                            webhookSecret = secret,
                                            onComplete = onDone
                                        )
                                    },
                                    onTogglePartnerActive = { partnerId, active ->
                                        viewModel.adminTogglePartnerActive(partnerId, active)
                                    },
                                    onIngestDdexRelease = { partner, secret, xml, onDone ->
                                        viewModel.adminIngestDdexRelease(partner, secret, xml, onDone)
                                    },
                                    onRunMonitorSweep = {
                                        viewModel.adminRunCatalogueMonitorSweep()
                                    },
                                    onExecuteTakedown = { request ->
                                        viewModel.adminExecuteTakedown(request)
                                    },
                                    providerHealthReports = providerHealthReports,
                                    isCheckingProviders = isCheckingProviders,
                                    onCheckProviders = { viewModel.refreshProviderHealth() }
                                )
                            }
                        }

                        // TAB 4: OWNER & TEAM ROSTER
                        4 -> {
                            item(key = "owner_card") {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = NeonPurple.copy(alpha = 0.16f),
                                    border = BorderStroke(1.5.dp, ElectricGreen.copy(alpha = 0.7f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = ElectricGreen, modifier = Modifier.size(32.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("App Owner / Founder", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text("imaryan315@gmail.com", style = MaterialTheme.typography.bodySmall, color = ElectricGreen)
                                            Text(
                                                "Permanent Super-Admin access. Controls team roles, global switches, and all moderation.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            if (isAppOwner) {
                                item(key = "add_team_btn") {
                                    Button(
                                        onClick = { showAddTeamDialog = true },
                                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("owner_add_team_member_button"),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = Color.Black)
                                    ) {
                                        Icon(Icons.Rounded.PersonAdd, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Add Team Admin / Moderator", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            if (teamMembers.isEmpty()) {
                                item(key = "empty_team") {
                                    VybesEmptyState(
                                        icon = Icons.Rounded.Security,
                                        title = "No additional team members yet",
                                        subtitle = if (isAppOwner) "Tap 'Add Team Admin / Moderator' to give trusted teammates moderation access." else "Only the App Owner can appoint additional team members."
                                    )
                                }
                            } else {
                                items(teamMembers, key = { it.userId }) { member ->
                                    AdminTeamMemberCard(
                                        member = member,
                                        canManage = isAppOwner,
                                        onToggleRole = {
                                            val nextRole = if (member.role == "ADMIN") "MODERATOR" else "ADMIN"
                                            val profileStub = UserProfile(
                                                userId = member.userId,
                                                username = member.username,
                                                displayName = member.displayName
                                            )
                                            scope.launch {
                                                viewModel.repo.ownerAddTeamMember(profileStub, nextRole)
                                                    .onSuccess { viewModel.showMessage("@${member.username} is now $nextRole") }
                                            }
                                        },
                                        onRemove = {
                                            scope.launch {
                                                viewModel.repo.ownerRemoveTeamMember(member.userId)
                                                    .onSuccess { viewModel.showMessage("Removed @${member.username} from team") }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // TAB 5: USERS DIRECTORY & CONTROLS
                        5 -> {
                            item(key = "user_search_bar") {
                                OutlinedTextField(
                                    value = userSearch,
                                    onValueChange = { userSearch = it },
                                    placeholder = { Text("Search all users by @id or name…") },
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            val filteredUsers = adminProfiles.filter {
                                userSearch.isBlank() ||
                                    it.username.contains(userSearch, ignoreCase = true) ||
                                    it.displayName.contains(userSearch, ignoreCase = true)
                            }
                            if (filteredUsers.isEmpty()) {
                                item {
                                    VybesEmptyState(
                                        icon = Icons.Rounded.People,
                                        title = "No matching users",
                                        subtitle = "Registered VYBES accounts will appear here."
                                    )
                                }
                            } else {
                                items(filteredUsers, key = { it.userId }) { user ->
                                    AdminUserCard(
                                        user = user,
                                        isSelf = user.userId == viewModel.currentUserId,
                                        isOnTeam = teamMemberIds.contains(user.userId),
                                        canManageTeam = isAppOwner,
                                        onToggleVerify = {
                                            scope.launch {
                                                viewModel.repo.adminSetUserModeration(
                                                    userId = user.userId,
                                                    verified = !user.verified,
                                                    suspended = user.suspended
                                                ).onSuccess {
                                                    viewModel.showMessage(if (user.verified) "Verification removed" else "@${user.username} verified")
                                                }
                                            }
                                        },
                                        onToggleSuspend = {
                                            scope.launch {
                                                viewModel.repo.adminSetUserModeration(
                                                    userId = user.userId,
                                                    verified = user.verified,
                                                    suspended = !user.suspended
                                                ).onSuccess {
                                                    viewModel.showMessage(if (user.suspended) "@${user.username} unsuspended" else "@${user.username} suspended")
                                                }
                                            }
                                        },
                                        onAddToTeam = {
                                            scope.launch {
                                                viewModel.repo.ownerAddTeamMember(user, "MODERATOR")
                                                    .onSuccess { viewModel.showMessage("@${user.username} added to Team") }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // TAB 6: DIRECT CONTENT MODERATION (POSTS, REELS, STORIES, COMMUNITIES)
                        6 -> {
                            item(key = "posts_header") {
                                Text("Posts & Reels (${adminAllPosts.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            if (adminAllPosts.isEmpty()) {
                                item {
                                    Text("No posts published yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            } else {
                                items(adminAllPosts.take(40), key = { it.id }) { post ->
                                    AdminPostModerationCard(
                                        post = post,
                                        onToggleStatus = {
                                            val next = if (post.status == "REMOVED") "ACTIVE" else "REMOVED"
                                            scope.launch {
                                                viewModel.repo.adminModeratePost(post.id, next)
                                                    .onSuccess { viewModel.showMessage("Post marked $next") }
                                            }
                                        },
                                        onDeletePermanently = {
                                            scope.launch {
                                                viewModel.repo.deletePost(post.id)
                                                    .onSuccess { viewModel.showMessage("Post permanently deleted") }
                                            }
                                        }
                                    )
                                }
                            }

                            item(key = "stories_header") {
                                Spacer(Modifier.height(6.dp))
                                Text("Active 24h Stories (${stories.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            items(stories, key = { "st_${it.id}" }) { story ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("@${story.authorUsername} • ${story.visibility}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text(
                                                story.overlayText.ifBlank { story.trackTitle.ifBlank { "Photo/Video Story" } },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    viewModel.repo.deleteStory(story.id)
                                                        .onSuccess { viewModel.showMessage("Story removed") }
                                                }
                                            },
                                            border = BorderStroke(1.dp, RosePulse.copy(alpha = 0.55f))
                                        ) {
                                            Text("Remove", color = RosePulse)
                                        }
                                    }
                                }
                            }

                            item(key = "communities_header") {
                                Spacer(Modifier.height(6.dp))
                                Text("Music Communities (${communities.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            items(communities, key = { "com_${it.id}" }) { community ->
                                AdminCommunityCard(
                                    community = community,
                                    onArchive = {
                                        scope.launch {
                                            viewModel.socialRepo.adminArchiveCommunity(community.id, "ARCHIVED")
                                                .onSuccess { viewModel.showMessage("${community.name} archived") }
                                        }
                                    }
                                )
                            }
                        }

                        // TAB 7: MODERATION REPORTS
                        else -> {
                            if (adminReports.isEmpty()) {
                                item {
                                    VybesEmptyState(
                                        icon = Icons.Rounded.Flag,
                                        title = "No moderation reports",
                                        subtitle = "User reports for posts, reels, accounts, and communities will appear here."
                                    )
                                }
                            } else {
                                items(adminReports, key = { it.id }) { report ->
                                    AdminReportCard(
                                        report = report,
                                        onResolve = {
                                            scope.launch {
                                                viewModel.repo.adminResolveReport(report.id, "RESOLVED")
                                                    .onSuccess { viewModel.showMessage("Report marked resolved") }
                                            }
                                        },
                                        onDismiss = {
                                            scope.launch {
                                                viewModel.repo.adminResolveReport(report.id, "DISMISSED")
                                                    .onSuccess { viewModel.showMessage("Report dismissed") }
                                            }
                                        },
                                        onRemoveTarget = {
                                            scope.launch {
                                                when (report.targetType) {
                                                    "POST", "REEL" -> {
                                                        viewModel.repo.adminModeratePost(report.targetId, "REMOVED")
                                                        viewModel.repo.adminResolveReport(report.id, "RESOLVED")
                                                        viewModel.showMessage("Content removed & report resolved")
                                                    }
                                                    "COMMUNITY" -> {
                                                        viewModel.socialRepo.adminArchiveCommunity(report.targetId, "ARCHIVED")
                                                        viewModel.repo.adminResolveReport(report.id, "RESOLVED")
                                                        viewModel.showMessage("Community archived & report resolved")
                                                    }
                                                    "USER" -> {
                                                        val target = adminProfiles.firstOrNull { it.userId == report.targetId }
                                                        viewModel.repo.adminSetUserModeration(
                                                            userId = report.targetId,
                                                            verified = target?.verified == true,
                                                            suspended = true
                                                        )
                                                        viewModel.repo.adminResolveReport(report.id, "RESOLVED")
                                                        viewModel.showMessage("User suspended & report resolved")
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun AdminFeatureToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AdminTeamMemberCard(
    member: TeamMember,
    canManage: Boolean,
    onToggleRole: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(member.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("@${member.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (member.role == "ADMIN") NeonPurple.copy(alpha = 0.22f) else ElectricGreen.copy(alpha = 0.18f)
                ) {
                    Text(
                        text = member.role,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (member.role == "ADMIN") NeonPurple else ElectricGreen,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            if (canManage) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onToggleRole,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (member.role == "ADMIN") "Set Moderator" else "Promote to Admin")
                    }
                    OutlinedButton(
                        onClick = onRemove,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, RosePulse.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = null, tint = RosePulse, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Revoke", color = RosePulse)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminPostModerationCard(
    post: VybesPost,
    onToggleStatus: () -> Unit,
    onDeletePermanently: () -> Unit
) {
    val isRemoved = post.status == "REMOVED"
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isRemoved) RosePulse.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("@${post.authorUsername} • ${post.mediaType}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = post.status,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isRemoved) RosePulse else ElectricGreen
                )
            }
            Text(
                text = post.caption.ifBlank { post.trackTitle.ifBlank { "(No caption)" } },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onToggleStatus,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(if (isRemoved) Icons.Rounded.Restore else Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isRemoved) "Restore" else "Take Down")
                }
                Button(
                    onClick = onDeletePermanently,
                    colors = ButtonDefaults.buttonColors(containerColor = RosePulse, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete")
                }
            }
        }
    }
}

@Composable
private fun AdminKpiCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = accent)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AdminReportCard(
    report: ModerationReport,
    onResolve: () -> Unit,
    onDismiss: () -> Unit,
    onRemoveTarget: () -> Unit
) {
    val isOpen = report.status == "OPEN"
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isOpen) RosePulse.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${report.targetType} • ${report.targetLabel}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isOpen) RosePulse.copy(alpha = 0.18f) else ElectricGreen.copy(alpha = 0.18f)
                ) {
                    Text(
                        text = report.status,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isOpen) RosePulse else ElectricGreen,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(text = "Reason: ${report.reason}", style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "Reported by @${report.reporterUsername} • ${formatRelativeTime(report.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isOpen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRemoveTarget,
                        colors = ButtonDefaults.buttonColors(containerColor = RosePulse, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Enforce")
                    }
                    OutlinedButton(
                        onClick = onResolve,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Resolve")
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Dismiss")
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminUserCard(
    user: UserProfile,
    isSelf: Boolean,
    isOnTeam: Boolean,
    canManageTeam: Boolean,
    onToggleVerify: () -> Unit,
    onToggleSuspend: () -> Unit,
    onAddToTeam: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GradientAvatar(
                    avatarUrl = user.avatarUrl,
                    contentDescription = user.displayName,
                    size = 44.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(user.displayName.ifBlank { user.username }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (user.verified) VerifiedBadge(size = 16.dp)
                        if (isOnTeam) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = ElectricGreen.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    "TEAM",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricGreen,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "@${user.username} • ${user.followersCount} followers • ${user.postsCount} posts",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (user.suspended) {
                        Text("SUSPENDED", style = MaterialTheme.typography.labelSmall, color = RosePulse, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onToggleVerify,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Verified, contentDescription = null, modifier = Modifier.size(16.dp), tint = ElectricGreen)
                    Spacer(Modifier.width(4.dp))
                    Text(if (user.verified) "Unverify" else "Verify")
                }
                if (!isSelf) {
                    Button(
                        onClick = onToggleSuspend,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (user.suspended) ElectricGreen else RosePulse,
                            contentColor = if (user.suspended) Color.Black else Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (user.suspended) "Unsuspend" else "Suspend")
                    }
                }
            }
            if (canManageTeam && !isSelf && !isOnTeam) {
                OutlinedButton(
                    onClick = onAddToTeam,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, tint = ElectricGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Appoint to VYBES Team", color = ElectricGreen)
                }
            }
        }
    }
}

@Composable
private fun AdminCommunityCard(
    community: MusicCommunity,
    onArchive: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(community.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = "${community.genre} • ${community.memberCount} members • by @${community.creatorUsername}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = onArchive,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, RosePulse.copy(alpha = 0.55f))
            ) {
                Icon(Icons.Rounded.Archive, contentDescription = null, tint = RosePulse, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Archive", color = RosePulse)
            }
        }
    }
}

@Composable
private fun AdminMusicTrackCard(
    track: VybesTrack,
    onPlay: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onTakedown: () -> Unit
) {
    val isPending = track.status == "PENDING_REVIEW"
    val isApproved = track.status == "APPROVED"
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            when {
                isPending -> NeonPurple.copy(alpha = 0.65f)
                isApproved -> ElectricGreen.copy(alpha = 0.45f)
                else -> RosePulse.copy(alpha = 0.55f)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${track.artistName} • ${track.genre} • ${track.licenseType}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onPlay) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview track", tint = ElectricGreen)
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = when {
                        isApproved -> ElectricGreen.copy(alpha = 0.18f)
                        isPending -> NeonPurple.copy(alpha = 0.22f)
                        else -> RosePulse.copy(alpha = 0.18f)
                    }
                ) {
                    Text(
                        text = track.status,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isApproved -> ElectricGreen
                            isPending -> NeonPurple
                            else -> RosePulse
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = "Rights holder: ${track.copyrightOwner.ifBlank { "Unspecified" }} • Plays: ${track.playsCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isApproved) {
                    Button(
                        onClick = onApprove,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = Color.Black),
                        modifier = Modifier.weight(1f).testTag("admin_approve_track_${track.id}")
                    ) {
                        Text("Approve & Verify", fontWeight = FontWeight.Bold)
                    }
                }
                if (isPending) {
                    OutlinedButton(
                        onClick = onReject,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, RosePulse.copy(alpha = 0.6f))
                    ) {
                        Text("Reject", color = RosePulse)
                    }
                } else if (isApproved) {
                    OutlinedButton(
                        onClick = onTakedown,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, RosePulse.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Takedown", color = RosePulse)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminCopyrightClaimCard(
    claim: CopyrightClaim,
    onUphold: () -> Unit,
    onDismiss: () -> Unit
) {
    val isOpen = claim.status == "OPEN"
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, if (isOpen) RosePulse.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Gavel, contentDescription = null, tint = RosePulse, modifier = Modifier.size(18.dp))
                    Text(claim.trackTitle.ifBlank { claim.trackId }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    claim.status,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isOpen) RosePulse else ElectricGreen
                )
            }
            Text("Reported by @${claim.reporterUsername} • Claimant: ${claim.claimantName}", style = MaterialTheme.typography.bodySmall)
            if (claim.evidenceDetails.isNotBlank()) {
                Text("Evidence: ${claim.evidenceDetails}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isOpen) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onUphold,
                        colors = ButtonDefaults.buttonColors(containerColor = RosePulse, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Uphold & Strike")
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Dismiss")
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminArtistCard(
    artist: MusicArtist,
    onToggleVerify: () -> Unit,
    onToggleSuspend: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (artist.suspended) RosePulse.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GradientAvatar(avatarUrl = artist.avatarUrl, contentDescription = artist.name, size = 42.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(artist.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (artist.verified) VerifiedBadge(size = 15.dp)
                    }
                    Text(
                        "${artist.genre} • ${artist.followersCount} followers • Strikes: ${artist.strikesCount}/3",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (artist.strikesCount > 0) RosePulse else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (artist.suspended) {
                        Text("ARTIST SUSPENDED", style = MaterialTheme.typography.labelSmall, color = RosePulse, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onToggleVerify,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Verified, contentDescription = null, tint = ElectricGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (artist.verified) "Unverify" else "Verify Artist")
                }
                Button(
                    onClick = onToggleSuspend,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (artist.suspended) ElectricGreen else RosePulse,
                        contentColor = if (artist.suspended) Color.Black else Color.White
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (artist.suspended) "Reinstate" else "Suspend")
                }
            }
        }
    }
}

