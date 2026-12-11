package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.instagram.EncryptedMigrationState
import com.example.data.instagram.InstagramMigrationEngine
import com.example.data.instagram.InstagramMigrationRepository
import com.example.data.instagram.InstagramTokenVault
import com.example.data.model.ImportedConversation
import com.example.data.model.ImportedMedia
import com.example.data.model.InstagramCategoryType
import com.example.data.model.InstagramMigration
import com.example.data.model.MatchedFollowerCandidate
import com.example.data.model.MigrationArchivePreview
import com.example.data.model.MigrationAuditLog
import com.example.data.model.MigrationCompletionReport
import com.example.data.model.MigrationError
import com.example.data.model.MigrationJob
import com.example.data.model.MigrationLiveProgress
import com.example.data.model.MigrationRecord
import com.example.data.model.UserProfile
import com.example.data.model.VybesPost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Simple, unified Instagram-to-VYBES Account Migration ViewModel.
 * Works identically for Personal, Creator, and Business Instagram accounts using official JSON ZIP exports.
 */
class InstagramIntegrationViewModel(
    private val appContext: Context,
    val currentUserId: String,
    private val repository: InstagramMigrationRepository = InstagramMigrationRepository(appContext),
    private val vault: InstagramTokenVault = InstagramTokenVault(appContext),
    private val engine: InstagramMigrationEngine = InstagramMigrationEngine()
) : ViewModel() {

    val unifiedMigration: StateFlow<InstagramMigration?> = repository.observeUnifiedMigration(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val jobs: StateFlow<List<MigrationJob>> = repository.observeMigrationJobs(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val records: StateFlow<List<MigrationRecord>> = repository.observeMigrationRecords(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val errors: StateFlow<List<MigrationError>> = repository.observeMigrationErrors(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val importedConversations: StateFlow<List<ImportedConversation>> =
        repository.observeImportedConversations(currentUserId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val importedMedia: StateFlow<List<ImportedMedia>> =
        repository.observeImportedMedia(currentUserId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<MigrationAuditLog>> = repository.observeAuditLogs(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val importedPosts: StateFlow<List<VybesPost>> = repository.observeOwnerImportedPosts(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val liveProgress: StateFlow<MigrationLiveProgress> = engine.progress

    private val _archivePreview = MutableStateFlow<MigrationArchivePreview?>(null)
    val archivePreview: StateFlow<MigrationArchivePreview?> = _archivePreview.asStateFlow()

    private val _selectedCategories = MutableStateFlow<Set<InstagramCategoryType>>(emptySet())
    val selectedCategories: StateFlow<Set<InstagramCategoryType>> = _selectedCategories.asStateFlow()

    private val _targetVisibility = MutableStateFlow("PRIVATE")
    val targetVisibility: StateFlow<String> = _targetVisibility.asStateFlow()

    private val _completionReport = MutableStateFlow<MigrationCompletionReport?>(null)
    val completionReport: StateFlow<MigrationCompletionReport?> = _completionReport.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _encryptedVaultState = MutableStateFlow<EncryptedMigrationState?>(null)
    val encryptedVaultState: StateFlow<EncryptedMigrationState?> = _encryptedVaultState.asStateFlow()

    private var activeMigrationJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _encryptedVaultState.value = vault.readEncryptedMigrationState()
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun clearPreview() {
        engine.cleanupTempWorkspace()
        _archivePreview.value = null
        _selectedCategories.value = emptySet()
    }

    fun toggleCategory(category: InstagramCategoryType) {
        val current = _selectedCategories.value.toMutableSet()
        if (category in current) current.remove(category) else current.add(category)
        _selectedCategories.value = current
    }

    fun selectAllDetectedCategories() {
        val preview = _archivePreview.value ?: return
        _selectedCategories.value = preview.categories
            .filter { it.detectedCount > 0 }
            .map { it.category }
            .toSet()
    }

    fun setTargetVisibility(visibility: String) {
        if (visibility in setOf("PRIVATE", "FOLLOWERS", "PUBLIC")) {
            _targetVisibility.value = visibility
        }
    }

    fun analyzeSelectedZip(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            _completionReport.value = null
            try {
                val fileName = resolveDisplayName(uri)
                val tempDir = File(appContext.cacheDir, "vybes_ig_migration").apply { mkdirs() }
                val stream = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)
                }
                if (stream == null) {
                    _statusBanner.value = "Could not open the selected ZIP export file."
                    return@launch
                }
                val previousHandle = unifiedMigration.value?.exportInstagramUsername
                    ?.takeIf { it.isNotBlank() }
                    ?: _encryptedVaultState.value?.instagramUsername?.takeIf { it.isNotBlank() }

                val result = stream.use { input ->
                    engine.analyzeArchive(
                        inputStream = input,
                        tempParentDir = tempDir,
                        ownerId = currentUserId,
                        archiveFileName = fileName,
                        previousInstagramUsername = previousHandle,
                        store = repository
                    )
                }
                result.onSuccess { preview ->
                    _archivePreview.value = preview
                    _selectedCategories.value = preview.categories
                        .filter { it.detectedCount > 0 }
                        .map { it.category }
                        .toSet()
                    _statusBanner.value = "Analyzed ${preview.archive.totalFilesScanned} safe files from $fileName. Review your preview and tap Confirm & Import."
                }.onFailure { err ->
                    _archivePreview.value = null
                    _statusBanner.value = err.message ?: "Archive validation failed."
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun startMigration(authorProfile: UserProfile, allowMismatchOverride: Boolean) {
        val preview = _archivePreview.value ?: return
        val chosen = _selectedCategories.value
        if (chosen.isEmpty()) {
            _statusBanner.value = "Select at least one category to import."
            return
        }
        activeMigrationJob?.cancel()
        activeMigrationJob = viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = engine.executeMigration(
                    preview = preview,
                    selectedCategories = chosen,
                    targetVisibility = _targetVisibility.value,
                    authorProfile = authorProfile,
                    allowMismatchOverride = allowMismatchOverride,
                    store = repository
                )
                res.onSuccess { report ->
                    _completionReport.value = report
                    _archivePreview.value = null
                    val savedState = EncryptedMigrationState(
                        instagramUsername = preview.archive.profile.username,
                        archiveSha256 = preview.archive.archiveSha256,
                        lastJobId = report.jobId,
                        updatedAtEpochMs = report.completedAtEpochMs
                    )
                    runCatching { vault.encryptAndStoreMigrationState(savedState) }
                    _encryptedVaultState.value = savedState
                    val importedCount = report.importedSummary.values.sum()
                    _statusBanner.value = "Import complete: $importedCount items imported, ${report.skippedDuplicatesCount} duplicates skipped."
                }.onFailure { err ->
                    _statusBanner.value = err.message ?: "Migration stopped."
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun pauseMigration() = engine.pause()

    fun resumeMigration() = engine.resume()

    fun cancelMigration() {
        engine.cancel()
        activeMigrationJob?.cancel()
        _isBusy.value = false
        _statusBanner.value = "Migration cancelled and temporary files cleared."
    }

    fun retryFailedMigration() {
        viewModelScope.launch {
            val recovered = engine.retryFailedItems()
            _statusBanner.value = if (recovered > 0) {
                "Recovered $recovered previously failed item(s)."
            } else {
                "No retryable failed items remaining."
            }
        }
    }

    fun updateImportedPostVisibility(postId: String, newVisibility: String) {
        viewModelScope.launch {
            repository.updateImportedPostVisibility(postId, newVisibility)
                .onSuccess {
                    _statusBanner.value = when (newVisibility) {
                        "PUBLIC" -> "Post published publicly to your VYBES profile & feed."
                        "FOLLOWERS" -> "Post visibility updated to Followers Only."
                        else -> "Post moved back to Private Review."
                    }
                }
                .onFailure { err ->
                    _statusBanner.value = err.message ?: "Could not update post visibility."
                }
        }
    }

    fun deleteAllImportedInstagramData(includePublishedContent: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                engine.resetState()
                vault.clearAll()
                _encryptedVaultState.value = null
                _archivePreview.value = null
                _completionReport.value = null
                repository.deleteAllImportedData(currentUserId, includePublishedContent)
                    .onSuccess { count ->
                        _statusBanner.value = "Deleted $count imported Instagram record(s) and cleared encrypted local migration data."
                    }
                    .onFailure { err ->
                        _statusBanner.value = err.message ?: "Could not delete imported data."
                    }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun computeFollowerMatches(
        allVybesProfiles: List<UserProfile>,
        followingUids: Set<String>
    ): List<MatchedFollowerCandidate> {
        val byHandle = allVybesProfiles.associateBy { it.username.lowercase() }
        return records.value
            .filter {
                it.categoryCode == InstagramCategoryType.FOLLOWERS.code ||
                    it.categoryCode == InstagramCategoryType.FOLLOWING.code
            }
            .distinctBy { "${it.categoryCode}|${it.handle.lowercase()}" }
            .map { rec ->
                val clean = rec.handle.lowercase().removePrefix("@")
                val match = byHandle[clean]?.takeIf { it.userId != currentUserId }
                MatchedFollowerCandidate(
                    instagramUsername = clean,
                    isFollower = rec.categoryCode == InstagramCategoryType.FOLLOWERS.code,
                    matchedVybesProfile = match,
                    alreadyFollowingOnVybes = match != null && match.userId in followingUids
                )
            }
    }

    private fun resolveDisplayName(uri: Uri): String {
        runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)
                        if (!name.isNullOrBlank()) return name
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "instagram_export.zip" }
            ?: "instagram_export.zip"
    }

    override fun onCleared() {
        engine.cleanupTempWorkspace()
        super.onCleared()
    }
}
