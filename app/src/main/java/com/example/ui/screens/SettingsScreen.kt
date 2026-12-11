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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Star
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.MediaUtils
import com.example.data.model.UiState
import com.example.ui.auth.AuthManager
import com.example.ui.components.CloseFriendsDialog
import com.example.ui.components.GradientAvatar
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RosePulse
import com.example.ui.viewmodel.VybesMainViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: VybesMainViewModel,
    onBack: () -> Unit,
    onOpenAdminDashboard: () -> Unit,
    onOpenMusicHub: () -> Unit,
    onOpenInstagramIntegration: () -> Unit = {},
    onOpenCallHistory: () -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val privateSettings by viewModel.privateSettings.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()

    val allProfiles = (profilesState as? UiState.Success)?.data ?: emptyList()

    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showLegalDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showBlockedDialog by remember { mutableStateOf(false) }
    var showCloseFriendsDialog by remember { mutableStateOf(false) }

    val profile = myProfile
    val settings = privateSettings

    if (showCloseFriendsDialog) {
        CloseFriendsDialog(
            viewModel = viewModel,
            onDismiss = { showCloseFriendsDialog = false }
        )
    }

    if (showEditProfileDialog && profile != null) {
        var username by remember(profile) { mutableStateOf(profile.username) }
        var displayName by remember(profile) { mutableStateOf(profile.displayName) }
        var bio by remember(profile) { mutableStateOf(profile.bio) }
        var website by remember(profile) { mutableStateOf(profile.website) }
        var dateOfBirth by remember(settings) { mutableStateOf(settings?.dateOfBirth.orEmpty()) }
        var gender by remember(settings) { mutableStateOf(settings?.gender.orEmpty()) }
        var avatarUri by remember(profile) { mutableStateOf(profile.avatarUrl) }
        var coverUri by remember(profile) { mutableStateOf(profile.coverUrl) }
        var genres by remember(profile) { mutableStateOf(profile.favoriteGenres.toSet()) }
        var saving by remember { mutableStateOf(false) }

        val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                scope.launch {
                    MediaUtils.uriToCompressedDataUri(context, uri)?.let { avatarUri = it }
                }
            }
        }
        val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                scope.launch {
                    MediaUtils.uriToCompressedDataUri(context, uri)?.let { coverUri = it }
                }
            }
        }

        val genreOptions = listOf("Hip-Hop", "Electronic", "Pop", "Indie", "Bollywood", "Rock", "R&B", "Classical", "Lo-Fi")
        val genderOptions = listOf("Male", "Female", "Non-binary", "Prefer not to say")

        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            title = { Text("Edit Profile") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GradientAvatar(
                            avatarUrl = avatarUri,
                            contentDescription = "Avatar preview",
                            size = 54.dp,
                            hasRing = true
                        )
                        OutlinedButton(
                            onClick = { avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Avatar")
                        }
                        OutlinedButton(
                            onClick = { coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Cover")
                        }
                    }
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it.lowercase().replace(" ", "") },
                        label = { Text("User ID") },
                        prefix = { Text("@") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dateOfBirth,
                        onValueChange = { dateOfBirth = it.take(10) },
                        label = { Text("Date of Birth (YYYY-MM-DD, private)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_dob_input")
                    )
                    Text("Gender (private)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        genderOptions.forEach { opt ->
                            FilterChip(
                                selected = gender == opt,
                                onClick = { gender = opt },
                                label = { Text(opt, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = bio,
                        onValueChange = { bio = it },
                        label = { Text("Bio") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = website,
                        onValueChange = { website = it },
                        label = { Text("Website URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        genreOptions.forEach { g ->
                            val selected = genres.contains(g)
                            FilterChip(
                                selected = selected,
                                onClick = { genres = if (selected) genres - g else genres + g },
                                label = { Text(g, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !saving && displayName.isNotBlank() && username.trim().length >= 3,
                    onClick = {
                        saving = true
                        scope.launch {
                            val normalizedHandle = username.trim().lowercase().replace(Regex("[^a-z0-9_.]"), "").take(30)
                            if (normalizedHandle.length < 3) {
                                viewModel.showMessage("User ID must be at least 3 characters (letters, numbers, _, .)")
                                saving = false
                                return@launch
                            }
                            if (normalizedHandle != profile.username.lowercase()) {
                                val available = viewModel.repo.isUsernameAvailable(normalizedHandle, profile.userId)
                                if (!available) {
                                    viewModel.showMessage("That User ID is already taken. Please choose another.")
                                    saving = false
                                    return@launch
                                }
                            }
                            viewModel.repo.updateProfile(
                                username = normalizedHandle,
                                displayName = displayName,
                                bio = bio,
                                website = website,
                                avatarUrl = avatarUri,
                                coverUrl = coverUri,
                                favoriteGenres = genres.toList(),
                                accountPrivate = profile.accountPrivate,
                                listeningVisibility = profile.listeningVisibility,
                                onlineVisible = profile.onlineVisible
                            ).onSuccess {
                                if (dateOfBirth.isNotBlank() || gender.isNotBlank()) {
                                    viewModel.repo.updatePrivateSettings(
                                        buildMap {
                                            if (dateOfBirth.isNotBlank()) put("dateOfBirth", dateOfBirth.trim().take(32))
                                            if (gender.isNotBlank()) put("gender", gender.trim().take(40))
                                        }
                                    )
                                }
                                viewModel.showMessage("Profile updated")
                                showEditProfileDialog = false
                            }.onFailure {
                                viewModel.showMessage(it.localizedMessage ?: "Failed to update profile")
                            }
                            saving = false
                        }
                    },
                    modifier = Modifier.testTag("save_profile_changes_button")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showBlockedDialog) {
        val blocked = settings?.blockedUids ?: emptyList()
        AlertDialog(
            onDismissRequest = { showBlockedDialog = false },
            title = { Text("Blocked Accounts (${blocked.size})") },
            text = {
                if (blocked.isEmpty()) {
                    Text("You haven't blocked any accounts.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        blocked.forEach { uid ->
                            val user = allProfiles.firstOrNull { it.userId == uid }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(user?.let { "@${it.username}" } ?: uid.take(12))
                                TextButton(onClick = { viewModel.blockUser(uid) }) {
                                    Text("Unblock", color = ElectricGreen)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBlockedDialog = false }) { Text("Done") }
            }
        )
    }

    if (showLegalDialog) {
        AlertDialog(
            onDismissRequest = { showLegalDialog = false },
            title = { Text("Help, Terms & Privacy") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "VYBES protects your private account settings, email, and blocked lists inside user-isolated Firestore paths. Only your public profile fields are discoverable by other signed-in users.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "VYBES MUSIC streams authorized original and artist-submitted audio directly inside VYBES. You can control listening history personalization and live Now Playing visibility at any time.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Community Guidelines: Respect creators, credit music artists, report copyright infringement or harmful content from any track, post, or profile.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLegalDialog = false }) { Text("Close") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Account Data?") },
            text = {
                Text("This permanently removes your Vybes profile and private settings from Firestore and signs you out.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = RosePulse, contentColor = Color.White),
                    onClick = {
                        showDeleteConfirm = false
                        AuthManager.signOut(
                            credentialManager = credentialManager,
                            scope = scope,
                            onBeforeSignOut = {
                                viewModel.audioPlayer.stopAndClear()
                                viewModel.repo.deleteMyAccountData()
                            }
                        )
                    },
                    modifier = Modifier.testTag("confirm_delete_account_button")
                ) {
                    Text("Delete & Sign Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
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
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Settings & Privacy",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Account section
                item {
                    SettingsCard(title = "Account") {
                        SettingsActionRow(
                            icon = Icons.Rounded.Edit,
                            title = "Edit Profile",
                            subtitle = profile?.let { "@${it.username} • ${it.displayName}" } ?: "Update avatar, bio & genres",
                            onClick = { showEditProfileDialog = true },
                            testTag = "settings_edit_profile"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        SettingsActionRow(
                            icon = Icons.Rounded.GraphicEq,
                            iconTint = ElectricGreen,
                            title = "VYBES MUSIC & Artist Studio",
                            subtitle = "Independent streaming, 5-band Equalizer, synced lyrics & artist uploads",
                            onClick = onOpenMusicHub,
                            testTag = "settings_vybes_music_row"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        SettingsActionRow(
                            icon = Icons.Rounded.Link,
                            iconTint = ElectricGreen,
                            title = "IMPORT INSTAGRAM ACCOUNT",
                            subtitle = "Bring your Instagram memories, content and available account data to VYBES.",
                            onClick = onOpenInstagramIntegration,
                            testTag = "settings_instagram_integration_row"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        SettingsActionRow(
                            icon = Icons.Rounded.Call,
                            iconTint = NeonPurple,
                            title = "Calls, History & Call Privacy",
                            subtitle = "Recent 1:1 & group calls, spam protection, TURN IP relay & who can call you",
                            onClick = onOpenCallHistory,
                            testTag = "settings_call_history_row"
                        )
                    }
                }

                // Admin Dashboard access (RBAC gated)
                if (isAdmin) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(onClick = onOpenAdminDashboard)
                                .testTag("open_admin_dashboard_button"),
                            shape = RoundedCornerShape(20.dp),
                            color = NeonPurple.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AdminPanelSettings,
                                    contentDescription = null,
                                    tint = ElectricGreen,
                                    modifier = Modifier.size(28.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Admin Dashboard",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Platform analytics, moderation reports, user verification & community controls",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Privacy Controls
                item {
                    SettingsCard(title = "Privacy & Activity") {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Lock,
                            title = "Private Account",
                            subtitle = "Approve who sees your personal updates",
                            checked = profile?.accountPrivate == true,
                            onCheckedChange = { checked ->
                                if (profile != null) {
                                    scope.launch {
                                        viewModel.repo.updateProfile(
                                            username = profile.username,
                                            displayName = profile.displayName,
                                            bio = profile.bio,
                                            website = profile.website,
                                            avatarUrl = null,
                                            coverUrl = null,
                                            favoriteGenres = profile.favoriteGenres,
                                            accountPrivate = checked,
                                            listeningVisibility = profile.listeningVisibility,
                                            onlineVisible = profile.onlineVisible
                                        )
                                    }
                                }
                            }
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.PrivacyTip,
                            title = "Show Online Status",
                            subtitle = "Display live activity indicator to friends",
                            checked = profile?.onlineVisible != false,
                            onCheckedChange = { checked ->
                                if (profile != null) {
                                    scope.launch {
                                        viewModel.repo.updateProfile(
                                            username = profile.username,
                                            displayName = profile.displayName,
                                            bio = profile.bio,
                                            website = profile.website,
                                            avatarUrl = null,
                                            coverUrl = null,
                                            favoriteGenres = profile.favoriteGenres,
                                            accountPrivate = profile.accountPrivate,
                                            listeningVisibility = profile.listeningVisibility,
                                            onlineVisible = checked
                                        )
                                    }
                                }
                            }
                        )
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text("Listening Activity Visibility", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("PUBLIC" to "Everyone", "FOLLOWERS" to "Followers", "PRIVATE" to "Only Me").forEach { (key, label) ->
                                    FilterChip(
                                        selected = (profile?.listeningVisibility ?: "PUBLIC") == key,
                                        onClick = {
                                            if (profile != null) {
                                                scope.launch {
                                                    viewModel.repo.updateProfile(
                                                        username = profile.username,
                                                        displayName = profile.displayName,
                                                        bio = profile.bio,
                                                        website = profile.website,
                                                        avatarUrl = null,
                                                        coverUrl = null,
                                                        favoriteGenres = profile.favoriteGenres,
                                                        accountPrivate = profile.accountPrivate,
                                                        listeningVisibility = key,
                                                        onlineVisible = profile.onlineVisible
                                                    )
                                                    if (key == "PRIVATE") {
                                                        viewModel.repo.updateNowPlayingStatus(
                                                            spotifyConnected = true,
                                                            title = "",
                                                            artist = "",
                                                            albumArt = "",
                                                            spotifyUrl = "",
                                                            active = false
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                        SettingsSwitchRow(
                            icon = Icons.Rounded.GraphicEq,
                            title = "Listening History & Recommendations",
                            subtitle = "Use your VYBES MUSIC play history to personalize Daily Mixes & Made For You",
                            checked = settings?.collectListeningHistory != false,
                            onCheckedChange = { enabled ->
                                viewModel.toggleListeningHistoryPrivacy(enabled)
                            },
                            testTag = "settings_listening_history_switch"
                        )
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            Text("Default Story Visibility", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("PUBLIC" to "Public", "FOLLOWERS" to "Followers", "CLOSE_FRIENDS" to "Close Friends").forEach { (key, label) ->
                                    FilterChip(
                                        selected = (settings?.storyVisibility ?: "PUBLIC") == key,
                                        onClick = {
                                            scope.launch {
                                                viewModel.repo.updatePrivateSettings(mapOf("storyVisibility" to key))
                                            }
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        SettingsActionRow(
                            icon = Icons.Rounded.Star,
                            iconTint = ElectricGreen,
                            title = "Close Friends",
                            subtitle = "${settings?.closeFriendUids?.size ?: 0} close friends",
                            onClick = { showCloseFriendsDialog = true },
                            testTag = "settings_close_friends_row"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        SettingsActionRow(
                            icon = Icons.Rounded.Block,
                            title = "Blocked Accounts",
                            subtitle = "${settings?.blockedUids?.size ?: 0} blocked",
                            onClick = { showBlockedDialog = true }
                        )
                    }
                }

                // Notifications
                item {
                    SettingsCard(title = "Notifications") {
                        val s = settings
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Notifications,
                            title = "Likes & Reactions",
                            subtitle = "Notify when someone likes your posts or stories",
                            checked = s?.notifyLikes != false,
                            onCheckedChange = { v -> scope.launch { viewModel.repo.updatePrivateSettings(mapOf("notifyLikes" to v)) } }
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Notifications,
                            title = "Comments & Replies",
                            subtitle = "Notify on post comments and story replies",
                            checked = s?.notifyComments != false,
                            onCheckedChange = { v -> scope.launch { viewModel.repo.updatePrivateSettings(mapOf("notifyComments" to v)) } }
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Notifications,
                            title = "New Followers",
                            subtitle = "Notify when creators follow you",
                            checked = s?.notifyFollows != false,
                            onCheckedChange = { v -> scope.launch { viewModel.repo.updatePrivateSettings(mapOf("notifyFollows" to v)) } }
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Notifications,
                            title = "Direct Messages",
                            subtitle = "Real-time chat & VYBES MUSIC track shares",
                            checked = s?.notifyMessages != false,
                            onCheckedChange = { v -> scope.launch { viewModel.repo.updatePrivateSettings(mapOf("notifyMessages" to v)) } }
                        )
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Notifications,
                            title = "Music Communities",
                            subtitle = "Discussions & collaborative playlist activity",
                            checked = s?.notifyCommunities != false,
                            onCheckedChange = { v -> scope.launch { viewModel.repo.updatePrivateSettings(mapOf("notifyCommunities" to v)) } }
                        )
                    }
                }

                // Appearance & Language
                item {
                    SettingsCard(title = "Appearance & Support") {
                        val isDark = (settings?.themeMode ?: "DARK") != "LIGHT"
                        SettingsSwitchRow(
                            icon = Icons.Rounded.DarkMode,
                            title = "Dark Mode (Neon Obsidian)",
                            subtitle = if (isDark) "Dark-first Vybes theme active" else "Light theme active",
                            checked = isDark,
                            onCheckedChange = { dark ->
                                scope.launch {
                                    viewModel.repo.updatePrivateSettings(mapOf("themeMode" to if (dark) "DARK" else "LIGHT"))
                                }
                            },
                            testTag = "settings_theme_switch"
                        )
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Language", style = MaterialTheme.typography.labelLarge)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("English", "Spanish", "Hindi", "Japanese").forEach { lang ->
                                    FilterChip(
                                        selected = (settings?.language ?: "English") == lang,
                                        onClick = {
                                            scope.launch {
                                                viewModel.repo.updatePrivateSettings(mapOf("language" to lang))
                                            }
                                        },
                                        label = { Text(lang) }
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        SettingsActionRow(
                            icon = Icons.Rounded.HelpOutline,
                            title = "Help, Terms & Privacy Policy",
                            subtitle = "Security architecture & community guidelines",
                            onClick = { showLegalDialog = true }
                        )
                    }
                }

                // Danger & Logout
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                AuthManager.signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onBeforeSignOut = { viewModel.audioPlayer.stopAndClear() }
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("logout_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Sign Out")
                        }
                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("delete_account_button"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, RosePulse.copy(alpha = 0.6f))
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = RosePulse)
                            Spacer(Modifier.width(8.dp))
                            Text("Delete Account Data", color = RosePulse)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = iconTint.copy(alpha = 0.14f),
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}
