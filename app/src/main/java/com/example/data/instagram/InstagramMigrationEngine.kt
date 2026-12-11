package com.example.data.instagram

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.data.model.ImportedConversation
import com.example.data.model.ImportedMedia
import com.example.data.model.InstagramCategoryType
import com.example.data.model.InstagramConnection
import com.example.data.model.InstagramMigration
import com.example.data.model.MigrationArchivePreview
import com.example.data.model.MigrationAuditLog
import com.example.data.model.MigrationCategory
import com.example.data.model.MigrationCompletionReport
import com.example.data.model.MigrationError
import com.example.data.model.MigrationJob
import com.example.data.model.MigrationLiveProgress
import com.example.data.model.MigrationPipelineStage
import com.example.data.model.MigrationRecord
import com.example.data.model.OwnershipVerificationStatus
import com.example.data.model.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlin.math.min

/**
 * SYSTEM B: Complete Instagram Data Migration Engine.
 *
 * Implements the full 15-step resumable workflow:
 * validation -> malware/zip-slip scan -> extraction -> 18-category JSON parsing -> ownership verification ->
 * preview & category selection -> background execution with pause/resume/cancel/retry -> duplicate prevention ->
 * transparent completion report -> automatic temporary file cleanup.
 */
class InstagramMigrationEngine(
    private val scanner: InstagramArchiveSecurityScanner = InstagramArchiveSecurityScanner(),
    private val parser: InstagramExportParser = InstagramExportParser(),
    private val rateLimiter: InstagramRateLimiter = InstagramRateLimiter(maxRequests = 8, windowMs = 60_000L),
    private val mediaCompressor: (File) -> String? = ::compressImageFileToDataUri
) {

    private val _progress = MutableStateFlow(MigrationLiveProgress())
    val progress: StateFlow<MigrationLiveProgress> = _progress.asStateFlow()

    @Volatile
    private var pauseRequested = false

    @Volatile
    private var cancelRequested = false

    @Volatile
    private var lastExtractedTempRoot: File? = null

    private val failedRetryQueue = mutableListOf<Pair<InstagramCategoryType, suspend () -> String>>()

    fun pause() {
        pauseRequested = true
        val current = _progress.value
        if (current.stage == MigrationPipelineStage.RUNNING) {
            _progress.value = current.copy(
                stage = MigrationPipelineStage.PAUSED,
                isPaused = true,
                statusDetail = "Migration paused. Resume anytime or cancel to stop cleanly."
            )
        }
    }

    fun resume() {
        pauseRequested = false
        val current = _progress.value
        if (current.stage == MigrationPipelineStage.PAUSED) {
            _progress.value = current.copy(
                stage = MigrationPipelineStage.RUNNING,
                isPaused = false,
                statusDetail = "Resuming Instagram migration..."
            )
        }
    }

    fun cancel() {
        cancelRequested = true
        pauseRequested = false
        _progress.value = _progress.value.copy(
            stage = MigrationPipelineStage.CANCELLED,
            isPaused = false,
            statusDetail = "Migration cancelled. Cleaning temporary files..."
        )
        cleanupTempWorkspace()
    }

    fun resetState() {
        pauseRequested = false
        cancelRequested = false
        failedRetryQueue.clear()
        cleanupTempWorkspace()
        _progress.value = MigrationLiveProgress()
    }

    /**
     * Steps 1–7: Validate, scan for malware/Zip-Slip/zip-bombs, extract into isolated temp sandbox,
     * parse all 18 Instagram export categories, and verify ownership against connected account.
     */
    suspend fun analyzeArchive(
        inputStream: InputStream,
        tempParentDir: File,
        ownerId: String,
        archiveFileName: String,
        connectedAccount: InstagramConnection? = null,
        previousInstagramUsername: String? = null,
        store: InstagramMigrationStore? = null
    ): Result<MigrationArchivePreview> = withContext(Dispatchers.IO) {
        if (!rateLimiter.tryAcquire("analyze_$ownerId")) {
            val waitSec = rateLimiter.remainingWaitSeconds("analyze_$ownerId")
            return@withContext Result.failure(
                IllegalStateException("Too many archive upload attempts. Please wait ${waitSec}s and try again.")
            )
        }

        cleanupTempWorkspace()
        val jobId = "igjob_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        _progress.value = MigrationLiveProgress(
            jobId = jobId,
            stage = MigrationPipelineStage.VALIDATING,
            statusDetail = "Validating ZIP signature and safety limits..."
        )

        _progress.value = _progress.value.copy(
            stage = MigrationPipelineStage.SCANNING,
            statusDetail = "Scanning for malware, path traversal, and zip-bomb payloads..."
        )

        val scanOutcome = scanner.extractAndScanZip(
            inputStream = inputStream,
            tempParentDir = tempParentDir,
            ownerId = ownerId,
            jobId = jobId,
            archiveFileName = archiveFileName
        )

        when (scanOutcome) {
            is SecurityScanOutcome.Blocked -> {
                _progress.value = MigrationLiveProgress(
                    jobId = jobId,
                    stage = MigrationPipelineStage.FAILED,
                    statusDetail = scanOutcome.reason
                )
                store?.let {
                    runCatching {
                        it.saveAuditLog(
                            ownerId = ownerId,
                            log = MigrationAuditLog(
                                ownerId = ownerId,
                                action = "SECURITY_BLOCK",
                                migrationJobId = jobId,
                                details = "${scanOutcome.errorCode}: ${scanOutcome.reason}",
                                outcome = "BLOCKED"
                            )
                        )
                    }
                }
                return@withContext Result.failure(SecurityException(scanOutcome.reason))
            }
            is SecurityScanOutcome.Safe -> {
                val extraction = scanOutcome.result
                lastExtractedTempRoot = extraction.extractedRootDir.parentFile
                _progress.value = _progress.value.copy(
                    stage = MigrationPipelineStage.ANALYSING,
                    statusDetail = "Parsing official Instagram JSON files across 18 categories..."
                )
                val parsed = parser.parseExtractedArchive(extraction, ownerId)
                val preview = parser.buildPreview(
                    archive = parsed,
                    connectedAccount = connectedAccount,
                    previousInstagramUsername = previousInstagramUsername,
                    securityWarnings = extraction.securityWarnings
                )
                _progress.value = MigrationLiveProgress(
                    jobId = jobId,
                    stage = MigrationPipelineStage.PREVIEW_READY,
                    statusDetail = "Analysis complete: ${parsed.totalFilesScanned} safe files inspected.",
                    filesDetected = parsed.totalFilesScanned,
                    unsupportedRecords = preview.unsupportedItems.size
                )
                store?.let {
                    runCatching {
                        it.saveAuditLog(
                            ownerId = ownerId,
                            log = MigrationAuditLog(
                                ownerId = ownerId,
                                action = "ZIP_SCANNED",
                                migrationJobId = jobId,
                                details = "Scanned ${parsed.totalFilesScanned} files from $archiveFileName (ownership=${preview.ownership.status.name}).",
                                outcome = "SUCCESS"
                            )
                        )
                    }
                }
                Result.success(preview)
            }
        }
    }

    /**
     * Steps 8–14: Run background migration with selective categories, explicit visibility choice,
     * ownership check enforcement, pause/resume/cancel checkpoints, duplicate skipping, and full report.
     */
    suspend fun executeMigration(
        preview: MigrationArchivePreview,
        selectedCategories: Set<InstagramCategoryType>,
        targetVisibility: String,
        authorProfile: UserProfile,
        connectedAccount: InstagramConnection? = null,
        allowMismatchOverride: Boolean,
        store: InstagramMigrationStore
    ): Result<MigrationCompletionReport> = withContext(Dispatchers.IO) {
        if (preview.ownership.status == OwnershipVerificationStatus.MISMATCH_BLOCKED && !allowMismatchOverride) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Account ownership mismatch: confirm explicitly before combining a different Instagram archive."
                )
            )
        }
        if (selectedCategories.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Select at least one category to migrate."))
        }

        pauseRequested = false
        cancelRequested = false
        failedRetryQueue.clear()

        val ownerId = authorProfile.userId
        val archive = preview.archive
        val jobId = archive.jobId
        val rootDir = File(archive.extractedRootPath)
        val startedMs = System.currentTimeMillis()
        val safeVisibility = targetVisibility.uppercase().takeIf { it in setOf("PRIVATE", "FOLLOWERS", "PUBLIC") } ?: "PRIVATE"
        val keepHashtags = InstagramCategoryType.HASHTAGS_CAPTIONS in selectedCategories
        val keepMetadata = InstagramCategoryType.TIMESTAMPS_METADATA in selectedCategories
        val includePhotos = InstagramCategoryType.PHOTOS in selectedCategories
        val includeVideos = InstagramCategoryType.VIDEOS in selectedCategories
        val includeAttachments = InstagramCategoryType.MESSAGE_ATTACHMENTS in selectedCategories

        val existingDuplicates = store.loadExistingDuplicateIds(ownerId).toMutableSet()
        val errors = archive.parseErrors.toMutableList()
        val importedByCategory = linkedMapOf<InstagramCategoryType, Int>()
        val partialByCategory = linkedMapOf<InstagramCategoryType, Int>()
        val skippedByCategory = linkedMapOf<InstagramCategoryType, Int>()
        val failedByCategory = linkedMapOf<InstagramCategoryType, Int>()

        var processed = 0
        var importedTotal = 0
        var partialTotal = 0
        var skippedTotal = 0
        var failedTotal = 0
        var mediaImportedCount = 0
        var totalMessagesImported = 0

        val totalWorkUnits = estimateTotalUnits(preview, selectedCategories).coerceAtLeast(1)

        val initialJob = MigrationJob(
            id = jobId,
            ownerId = ownerId,
            archiveFileName = archive.archiveFileName,
            archiveSizeBytes = archive.archiveSizeBytes,
            archiveSha256 = archive.archiveSha256,
            exportUsername = archive.profile.username,
            ownershipStatus = preview.ownership.status.name,
            selectedCategories = selectedCategories.map { it.code },
            targetVisibility = safeVisibility,
            status = "RUNNING",
            totalItems = totalWorkUnits.toLong(),
            startedAtEpochMs = startedMs
        )

        return@withContext try {
            store.saveJob(ownerId, initialJob)
            store.saveFiles(ownerId, archive.inspectedFiles)
            store.saveAuditLog(
                ownerId = ownerId,
                log = MigrationAuditLog(
                    ownerId = ownerId,
                    action = "MIGRATION_STARTED",
                    migrationJobId = jobId,
                    details = "Started migrating ${selectedCategories.size} categories (visibility=$safeVisibility).",
                    outcome = "SUCCESS"
                )
            )

            fun buildLiveProgress(
                stage: MigrationPipelineStage,
                categoryLabel: String,
                detail: String
            ): MigrationLiveProgress {
                val postsCnt = (importedByCategory[InstagramCategoryType.POSTS] ?: 0) +
                    (partialByCategory[InstagramCategoryType.POSTS] ?: 0)
                val reelsCnt = (importedByCategory[InstagramCategoryType.REELS] ?: 0) +
                    (partialByCategory[InstagramCategoryType.REELS] ?: 0)
                val photosCnt = importedByCategory[InstagramCategoryType.PHOTOS] ?: 0
                val videosCnt = importedByCategory[InstagramCategoryType.VIDEOS] ?: 0
                val followersCnt = (importedByCategory[InstagramCategoryType.FOLLOWERS] ?: 0) +
                    (skippedByCategory[InstagramCategoryType.FOLLOWERS] ?: 0) +
                    (failedByCategory[InstagramCategoryType.FOLLOWERS] ?: 0)
                val followingCnt = (importedByCategory[InstagramCategoryType.FOLLOWING] ?: 0) +
                    (skippedByCategory[InstagramCategoryType.FOLLOWING] ?: 0) +
                    (failedByCategory[InstagramCategoryType.FOLLOWING] ?: 0)
                val convsCnt = (importedByCategory[InstagramCategoryType.DIRECT_MESSAGES] ?: 0) +
                    (partialByCategory[InstagramCategoryType.DIRECT_MESSAGES] ?: 0) +
                    (importedByCategory[InstagramCategoryType.GROUP_CONVERSATIONS] ?: 0) +
                    (partialByCategory[InstagramCategoryType.GROUP_CONVERSATIONS] ?: 0)
                return MigrationLiveProgress(
                    jobId = jobId,
                    stage = stage,
                    currentCategoryLabel = categoryLabel,
                    statusDetail = detail,
                    filesDetected = archive.totalFilesScanned,
                    postsImported = postsCnt,
                    reelsImported = reelsCnt,
                    photosImported = photosCnt,
                    videosImported = videosCnt,
                    followersProcessed = followersCnt,
                    followingProcessed = followingCnt,
                    conversationsImported = convsCnt,
                    messagesImported = totalMessagesImported,
                    unsupportedRecords = preview.unsupportedItems.size,
                    processedItems = processed,
                    totalItems = totalWorkUnits,
                    importedItems = importedTotal,
                    partialItems = partialTotal,
                    skippedDuplicates = skippedTotal,
                    failedItems = failedTotal,
                    isPaused = stage == MigrationPipelineStage.PAUSED,
                    canRetryFailed = failedRetryQueue.isNotEmpty()
                )
            }

            suspend fun checkCheckpoint(categoryLabel: String, detail: String) {
                while (pauseRequested && !cancelRequested) {
                    delay(120L)
                }
                if (cancelRequested) {
                    throw CancellationException("Migration cancelled by user.")
                }
                _progress.value = buildLiveProgress(
                    stage = MigrationPipelineStage.RUNNING,
                    categoryLabel = categoryLabel,
                    detail = detail
                )
            }

            suspend fun runUnit(
                category: InstagramCategoryType,
                contentId: String,
                filePath: String,
                block: suspend () -> String // returns "IMPORTED", "PARTIAL", or "SKIPPED"
            ) {
                checkCheckpoint(category.label, "Processing ${category.label}...")
                try {
                    when (block()) {
                        "IMPORTED" -> {
                            importedTotal++
                            importedByCategory[category] = (importedByCategory[category] ?: 0) + 1
                        }
                        "PARTIAL" -> {
                            partialTotal++
                            partialByCategory[category] = (partialByCategory[category] ?: 0) + 1
                        }
                        "SKIPPED" -> {
                            skippedTotal++
                            skippedByCategory[category] = (skippedByCategory[category] ?: 0) + 1
                        }
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    failedTotal++
                    failedByCategory[category] = (failedByCategory[category] ?: 0) + 1
                    val err = MigrationError(
                        ownerId = ownerId,
                        migrationJobId = jobId,
                        categoryCode = category.code,
                        originalContentId = contentId,
                        filePath = filePath,
                        errorCode = "RECORD_IMPORT_FAILED",
                        message = e.message ?: "Failed to import item.",
                        retryable = true
                    )
                    errors.add(err)
                    runCatching { store.saveError(ownerId, err) }
                    failedRetryQueue.add(category to block)
                } finally {
                    processed++
                }
            }

            // 1. PROFILE_INFO & PROFILE_PICTURE
            if (InstagramCategoryType.PROFILE_INFO in selectedCategories ||
                InstagramCategoryType.PROFILE_PICTURE in selectedCategories
            ) {
                val prof = archive.profile
                val avatarDataUri = if (InstagramCategoryType.PROFILE_PICTURE in selectedCategories &&
                    prof.profilePhotoRelativePath.isNotBlank()
                ) {
                    val photoFile = File(rootDir, prof.profilePhotoRelativePath)
                    if (photoFile.exists()) mediaCompressor(photoFile) else null
                } else null

                if (InstagramCategoryType.PROFILE_INFO in selectedCategories &&
                    (prof.username.isNotBlank() || prof.displayName.isNotBlank() || prof.bio.isNotBlank() || prof.website.isNotBlank())
                ) {
                    val dupId = InstagramTokenVault.sha256Hex("PROFILE|${prof.username}|${prof.displayName}|${prof.bio}").take(32)
                    runUnit(InstagramCategoryType.PROFILE_INFO, "profile_info", "personal_information.json") {
                        if (dupId in existingDuplicates) return@runUnit "SKIPPED"
                        store.updateProfileFromInstagram(
                            uid = ownerId,
                            username = prof.username.takeIf { it.isNotBlank() },
                            displayName = prof.displayName.takeIf { it.isNotBlank() },
                            bio = prof.bio.takeIf { it.isNotBlank() },
                            website = prof.website.takeIf { it.isNotBlank() },
                            avatarUrl = avatarDataUri
                        )
                        store.saveRecord(
                            ownerId,
                            MigrationRecord(
                                ownerId = ownerId,
                                categoryCode = InstagramCategoryType.PROFILE_INFO.code,
                                originalContentId = "profile_${prof.username}",
                                duplicateId = dupId,
                                migrationJobId = jobId,
                                importStatus = "IMPORTED",
                                targetVybesCollection = "profiles",
                                targetVybesDocId = ownerId,
                                title = prof.displayName.ifBlank { prof.username },
                                subtitle = prof.bio,
                                handle = prof.username
                            )
                        )
                        existingDuplicates.add(dupId)
                        "IMPORTED"
                    }
                }
                if (InstagramCategoryType.PROFILE_PICTURE in selectedCategories && avatarDataUri != null) {
                    val dupId = InstagramTokenVault.sha256Hex("PROFILE_PIC|${prof.profilePhotoRelativePath}").take(32)
                    runUnit(InstagramCategoryType.PROFILE_PICTURE, "profile_pic", prof.profilePhotoRelativePath) {
                        if (dupId in existingDuplicates) return@runUnit "SKIPPED"
                        store.updateProfileFromInstagram(ownerId, null, null, null, null, avatarDataUri)
                        store.saveImportedMedia(
                            ownerId,
                            ImportedMedia(
                                ownerId = ownerId,
                                migrationJobId = jobId,
                                originalContentId = "profile_pic",
                                duplicateId = dupId,
                                mediaType = "PROFILE_PHOTO",
                                originalPath = prof.profilePhotoRelativePath,
                                storedUrl = avatarDataUri,
                                mimeType = "image/jpeg",
                                originalCreatedAtEpochMs = prof.profilePhotoTimestampEpochMs
                            )
                        )
                        mediaImportedCount++
                        existingDuplicates.add(dupId)
                        "IMPORTED"
                    }
                }
            }

            // 2. POSTS & REELS (respecting selected visibility + photo/video filters + captions/hashtags/metadata toggles)
            val feedItems = buildList {
                if (InstagramCategoryType.POSTS in selectedCategories) addAll(archive.posts)
                if (InstagramCategoryType.REELS in selectedCategories) addAll(archive.reels)
            }
            for (item in feedItems) {
                runUnit(item.category, item.originalContentId, item.relativeMediaPaths.firstOrNull().orEmpty()) {
                    if (item.duplicateId in existingDuplicates) return@runUnit "SKIPPED"

                    val encodedUrls = mutableListOf<String>()
                    var hasCorruptedPhoto = false
                    var photosToAdd = 0
                    var videosToAdd = 0
                    var mediaToAdd = 0
                    for (relPath in item.relativeMediaPaths) {
                        val isPhoto = InstagramExportParser.isPhotoPath(relPath)
                        val isVideo = InstagramExportParser.isVideoPath(relPath)
                        if (isPhoto && !includePhotos && item.category == InstagramCategoryType.POSTS) continue
                        if (isVideo && !includeVideos && item.category == InstagramCategoryType.POSTS) continue

                        val file = File(rootDir, relPath)
                        if (!file.exists()) continue
                        val compressed = if (isPhoto) mediaCompressor(file) else null
                        val stored = compressed.orEmpty()
                        if (isPhoto && compressed == null) {
                            hasCorruptedPhoto = true
                            val corruptErr = MigrationError(
                                ownerId = ownerId,
                                migrationJobId = jobId,
                                categoryCode = InstagramCategoryType.PHOTOS.code,
                                originalContentId = item.originalContentId,
                                filePath = relPath,
                                errorCode = "CORRUPTED_MEDIA_FILE",
                                message = "Photo '$relPath' could not be decoded and was skipped to prevent corruption.",
                                retryable = false
                            )
                            errors.add(corruptErr)
                            runCatching { store.saveError(ownerId, corruptErr) }
                        }
                        if (stored.isNotBlank()) encodedUrls.add(stored)
                        val medDup = InstagramTokenVault.sha256Hex("MEDIA|${item.duplicateId}|$relPath").take(32)
                        val mediaStatus = when {
                            isPhoto && compressed == null -> "FAILED"
                            stored.isNotBlank() || isVideo -> "IMPORTED"
                            else -> "PARTIAL"
                        }
                        store.saveImportedMedia(
                            ownerId,
                            ImportedMedia(
                                ownerId = ownerId,
                                migrationJobId = jobId,
                                originalContentId = item.originalContentId,
                                duplicateId = medDup,
                                mediaType = if (isVideo) "VIDEO" else "PHOTO",
                                originalPath = relPath,
                                storedUrl = stored,
                                mimeType = InstagramArchiveSecurityScanner.guessMimeType(relPath.substringAfterLast('.', "")),
                                sizeBytes = file.length(),
                                caption = if (keepHashtags) item.caption else "",
                                importStatus = mediaStatus,
                                originalCreatedAtEpochMs = if (keepMetadata) item.originalTimestampEpochMs else 0L
                            )
                        )
                        if (mediaStatus != "FAILED") {
                            mediaToAdd++
                            if (isPhoto && InstagramCategoryType.PHOTOS in selectedCategories) {
                                photosToAdd++
                            } else if (isVideo && InstagramCategoryType.VIDEOS in selectedCategories) {
                                videosToAdd++
                            }
                        }
                    }

                    val caption = if (keepHashtags) item.caption else ""
                    val hashtags = if (keepHashtags) item.hashtags else emptyList()
                    val location = if (keepMetadata) item.location else ""
                    val origTs = if (keepMetadata) item.originalTimestampEpochMs else 0L
                    val docId = store.importPostToVybes(
                        author = authorProfile,
                        mediaType = if (item.category == InstagramCategoryType.REELS) "REEL" else item.mediaType,
                        mediaUrl = encodedUrls.firstOrNull().orEmpty(),
                        mediaUrls = encodedUrls,
                        caption = caption,
                        hashtags = hashtags,
                        location = location,
                        visibility = safeVisibility,
                        originalContentId = item.originalContentId,
                        migrationJobId = jobId,
                        duplicateId = item.duplicateId,
                        originalCreatedAtEpochMs = origTs
                    )
                    val isPartial = hasCorruptedPhoto || item.missingMediaPaths.isNotEmpty() ||
                        (item.relativeMediaPaths.any { InstagramExportParser.isVideoPath(it) } && encodedUrls.isEmpty())
                    store.saveRecord(
                        ownerId,
                        MigrationRecord(
                            ownerId = ownerId,
                            categoryCode = item.category.code,
                            originalContentId = item.originalContentId,
                            duplicateId = item.duplicateId,
                            migrationJobId = jobId,
                            importStatus = if (isPartial) "PARTIAL" else "IMPORTED",
                            targetVybesCollection = "posts",
                            targetVybesDocId = docId,
                            title = caption.take(80).ifBlank { "Instagram ${item.category.label}" },
                            subtitle = if (isPartial) "Imported metadata (missing/corrupted media or video asset requires cloud media storage)" else "Imported cleanly",
                            mediaUri = encodedUrls.firstOrNull().orEmpty(),
                            hashtags = hashtags,
                            location = location,
                            visibility = safeVisibility,
                            originalCreatedAtEpochMs = origTs
                        )
                    )
                    mediaImportedCount += mediaToAdd
                    if (photosToAdd > 0) {
                        importedByCategory[InstagramCategoryType.PHOTOS] =
                            (importedByCategory[InstagramCategoryType.PHOTOS] ?: 0) + photosToAdd
                    }
                    if (videosToAdd > 0) {
                        importedByCategory[InstagramCategoryType.VIDEOS] =
                            (importedByCategory[InstagramCategoryType.VIDEOS] ?: 0) + videosToAdd
                    }
                    existingDuplicates.add(item.duplicateId)
                    if (isPartial) "PARTIAL" else "IMPORTED"
                }
            }

            // 3. AVAILABLE STORIES (never fabricates expired stories)
            if (InstagramCategoryType.STORIES in selectedCategories) {
                for (story in archive.stories) {
                    runUnit(InstagramCategoryType.STORIES, story.originalContentId, story.relativeMediaPaths.firstOrNull().orEmpty()) {
                        if (story.relativeMediaPaths.isEmpty()) return@runUnit "PARTIAL"
                        if (story.duplicateId in existingDuplicates) return@runUnit "SKIPPED"
                        val firstFile = File(rootDir, story.relativeMediaPaths.first())
                        val stored = if (firstFile.exists() && InstagramExportParser.isPhotoPath(firstFile.name)) {
                            mediaCompressor(firstFile).orEmpty()
                        } else ""
                        val docId = store.importStoryToVybes(
                            author = authorProfile,
                            mediaUrl = stored,
                            mediaType = story.mediaType,
                            overlayText = if (keepHashtags) story.caption else "",
                            originalContentId = story.originalContentId,
                            migrationJobId = jobId,
                            duplicateId = story.duplicateId,
                            originalCreatedAtEpochMs = if (keepMetadata) story.originalTimestampEpochMs else 0L
                        )
                        store.saveRecord(
                            ownerId,
                            MigrationRecord(
                                ownerId = ownerId,
                                categoryCode = InstagramCategoryType.STORIES.code,
                                originalContentId = story.originalContentId,
                                duplicateId = story.duplicateId,
                                migrationJobId = jobId,
                                importStatus = if (stored.isNotBlank()) "IMPORTED" else "PARTIAL",
                                targetVybesCollection = "stories",
                                targetVybesDocId = docId,
                                title = story.caption.ifBlank { "Instagram Story" },
                                mediaUri = stored,
                                originalCreatedAtEpochMs = if (keepMetadata) story.originalTimestampEpochMs else 0L
                            )
                        )
                        existingDuplicates.add(story.duplicateId)
                        if (stored.isNotBlank()) {
                            mediaImportedCount++
                            "IMPORTED"
                        } else "PARTIAL"
                    }
                }
            }

            // 4. HIGHLIGHTS
            if (InstagramCategoryType.HIGHLIGHTS in selectedCategories) {
                for (hl in archive.highlights) {
                    runUnit(InstagramCategoryType.HIGHLIGHTS, hl.originalContentId, hl.relativeMediaPaths.firstOrNull().orEmpty()) {
                        if (hl.duplicateId in existingDuplicates) return@runUnit "SKIPPED"
                        val urls = hl.relativeMediaPaths.mapNotNull { rel ->
                            val f = File(rootDir, rel)
                            if (f.exists() && InstagramExportParser.isPhotoPath(rel)) mediaCompressor(f) else null
                        }
                        val docId = store.importHighlightToVybes(
                            author = authorProfile,
                            title = hl.caption.take(36).ifBlank { "IG Highlight" },
                            coverUrl = urls.firstOrNull().orEmpty(),
                            caption = if (keepHashtags) hl.caption else "",
                            mediaUrls = urls,
                            originalContentId = hl.originalContentId,
                            migrationJobId = jobId,
                            duplicateId = hl.duplicateId,
                            originalCreatedAtEpochMs = if (keepMetadata) hl.originalTimestampEpochMs else 0L
                        )
                        store.saveRecord(
                            ownerId,
                            MigrationRecord(
                                ownerId = ownerId,
                                categoryCode = InstagramCategoryType.HIGHLIGHTS.code,
                                originalContentId = hl.originalContentId,
                                duplicateId = hl.duplicateId,
                                migrationJobId = jobId,
                                importStatus = "IMPORTED",
                                targetVybesCollection = "highlights",
                                targetVybesDocId = docId,
                                title = hl.caption.take(40).ifBlank { "IG Highlight" },
                                mediaUri = urls.firstOrNull().orEmpty(),
                                originalCreatedAtEpochMs = if (keepMetadata) hl.originalTimestampEpochMs else 0L
                            )
                        )
                        existingDuplicates.add(hl.duplicateId)
                        mediaImportedCount += urls.size
                        "IMPORTED"
                    }
                }
            }

            // 5. FOLLOWERS & FOLLOWING (Stored privately in migration_records; NEVER auto-follows!)
            if (InstagramCategoryType.FOLLOWERS in selectedCategories) {
                for (edge in archive.followers) {
                    runUnit(InstagramCategoryType.FOLLOWERS, edge.username, "followers.json") {
                        if (edge.duplicateId in existingDuplicates) return@runUnit "SKIPPED"
                        store.saveRecord(
                            ownerId,
                            MigrationRecord(
                                ownerId = ownerId,
                                categoryCode = InstagramCategoryType.FOLLOWERS.code,
                                originalContentId = "follower_${edge.username}",
                                duplicateId = edge.duplicateId,
                                migrationJobId = jobId,
                                importStatus = "IMPORTED",
                                title = "@${edge.username}",
                                subtitle = edge.profileHref,
                                handle = edge.username,
                                visibility = "PRIVATE",
                                originalCreatedAtEpochMs = if (keepMetadata) edge.timestampEpochMs else 0L
                            )
                        )
                        existingDuplicates.add(edge.duplicateId)
                        "IMPORTED"
                    }
                }
            }
            if (InstagramCategoryType.FOLLOWING in selectedCategories) {
                for (edge in archive.following) {
                    runUnit(InstagramCategoryType.FOLLOWING, edge.username, "following.json") {
                        if (edge.duplicateId in existingDuplicates) return@runUnit "SKIPPED"
                        store.saveRecord(
                            ownerId,
                            MigrationRecord(
                                ownerId = ownerId,
                                categoryCode = InstagramCategoryType.FOLLOWING.code,
                                originalContentId = "following_${edge.username}",
                                duplicateId = edge.duplicateId,
                                migrationJobId = jobId,
                                importStatus = "IMPORTED",
                                title = "@${edge.username}",
                                subtitle = edge.profileHref,
                                handle = edge.username,
                                visibility = "PRIVATE",
                                originalCreatedAtEpochMs = if (keepMetadata) edge.timestampEpochMs else 0L
                            )
                        )
                        existingDuplicates.add(edge.duplicateId)
                        "IMPORTED"
                    }
                }
            }

            // 6. COMMENTS, LIKES, SAVED_CONTENT
            if (InstagramCategoryType.COMMENTS in selectedCategories) {
                for (cmt in archive.comments) {
                    runUnit(InstagramCategoryType.COMMENTS, cmt.originalContentId, "comments.json") {
                        if (cmt.duplicateId in existingDuplicates) return@runUnit "SKIPPED"
                        store.saveRecord(
                            ownerId,
                            MigrationRecord(
                                ownerId = ownerId,
                                categoryCode = InstagramCategoryType.COMMENTS.code,
                                originalContentId = cmt.originalContentId,
                                duplicateId = cmt.duplicateId,
                                migrationJobId = jobId,
                                importStatus = "IMPORTED",
                                title = cmt.targetAuthor.ifBlank { "Instagram Comment" },
                                subtitle = cmt.text,
                                visibility = "PRIVATE",
                                originalCreatedAtEpochMs = if (keepMetadata) cmt.timestampEpochMs else 0L
                            )
                        )
                        existingDuplicates.add(cmt.duplicateId)
                        "IMPORTED"
                    }
                }
            }
            if (InstagramCategoryType.LIKES in selectedCategories) {
                for (like in archive.likes) {
                    runUnit(InstagramCategoryType.LIKES, like.originalContentId, "likes.json") {
                        if (like.duplicateId in existingDuplicates) return@runUnit "SKIPPED"
                        store.saveRecord(
                            ownerId,
                            MigrationRecord(
                                ownerId = ownerId,
                                categoryCode = InstagramCategoryType.LIKES.code,
                                originalContentId = like.originalContentId,
                                duplicateId = like.duplicateId,
                                migrationJobId = jobId,
                                importStatus = "IMPORTED",
                                title = like.targetTitle,
                                subtitle = like.href,
                                visibility = "PRIVATE",
                                originalCreatedAtEpochMs = if (keepMetadata) like.timestampEpochMs else 0L
                            )
                        )
                        existingDuplicates.add(like.duplicateId)
                        "IMPORTED"
                    }
                }
            }
            if (InstagramCategoryType.SAVED_CONTENT in selectedCategories) {
                for (saved in archive.savedItems) {
                    runUnit(InstagramCategoryType.SAVED_CONTENT, saved.originalContentId, "saved_posts.json") {
                        if (saved.duplicateId in existingDuplicates) return@runUnit "SKIPPED"
                        store.saveRecord(
                            ownerId,
                            MigrationRecord(
                                ownerId = ownerId,
                                categoryCode = InstagramCategoryType.SAVED_CONTENT.code,
                                originalContentId = saved.originalContentId,
                                duplicateId = saved.duplicateId,
                                migrationJobId = jobId,
                                importStatus = "IMPORTED",
                                title = saved.title,
                                subtitle = "${saved.collectionName} • ${saved.href}",
                                visibility = "PRIVATE",
                                originalCreatedAtEpochMs = if (keepMetadata) saved.timestampEpochMs else 0L
                            )
                        )
                        existingDuplicates.add(saved.duplicateId)
                        "IMPORTED"
                    }
                }
            }

            // 7. PRIVATE HISTORICAL DM & GROUP CONVERSATIONS (Strictly owner-only read-only archive!)
            for (conv in archive.conversations) {
                val cat = if (conv.groupChat) InstagramCategoryType.GROUP_CONVERSATIONS else InstagramCategoryType.DIRECT_MESSAGES
                if (cat !in selectedCategories) continue
                runUnit(cat, conv.originalThreadId, conv.originalThreadId) {
                    if (conv.duplicateId in existingDuplicates) return@runUnit "SKIPPED"
                    val messages = if (includeAttachments) {
                        conv.messages
                    } else {
                        conv.messages.map { it.copy(attachmentPaths = emptyList(), attachmentTypes = emptyList()) }
                    }
                    if (includeAttachments) {
                        for (attPath in conv.attachmentRelativePaths) {
                            val attFile = File(rootDir, attPath)
                            if (!attFile.exists()) continue
                            val attDup = InstagramTokenVault.sha256Hex("ATT|${conv.duplicateId}|$attPath").take(32)
                            val stored = if (InstagramExportParser.isPhotoPath(attPath)) mediaCompressor(attFile).orEmpty() else ""
                            store.saveImportedMedia(
                                ownerId,
                                ImportedMedia(
                                    ownerId = ownerId,
                                    migrationJobId = jobId,
                                    originalContentId = conv.originalThreadId,
                                    duplicateId = attDup,
                                    mediaType = "ATTACHMENT",
                                    originalPath = attPath,
                                    storedUrl = stored,
                                    mimeType = InstagramArchiveSecurityScanner.guessMimeType(attPath.substringAfterLast('.', "")),
                                    sizeBytes = attFile.length()
                                )
                            )
                            mediaImportedCount++
                            importedByCategory[InstagramCategoryType.MESSAGE_ATTACHMENTS] =
                                (importedByCategory[InstagramCategoryType.MESSAGE_ATTACHMENTS] ?: 0) + 1
                        }
                    }
                    val lastMsg = messages.lastOrNull()
                    store.saveImportedConversation(
                        ownerId,
                        ImportedConversation(
                            ownerId = ownerId,
                            migrationJobId = jobId,
                            originalThreadId = conv.originalThreadId,
                            duplicateId = conv.duplicateId,
                            title = conv.title,
                            groupChat = conv.groupChat,
                            participantNames = conv.participantNames,
                            messageCount = messages.size.toLong(),
                            attachmentCount = if (includeAttachments) conv.attachmentRelativePaths.size.toLong() else 0L,
                            lastMessagePreview = lastMsg?.content.orEmpty(),
                            lastMessageTimestampEpochMs = lastMsg?.timestampEpochMs ?: 0L,
                            readOnlyArchive = true,
                            messages = messages
                        )
                    )
                    totalMessagesImported += messages.size
                    existingDuplicates.add(conv.duplicateId)
                    if (conv.missingAttachmentPaths.isNotEmpty() && includeAttachments) "PARTIAL" else "IMPORTED"
                }
            }

            // Persist per-category report documents
            val categoryDocs = preview.categories.map { det ->
                val cat = det.category
                val imp = importedByCategory[cat] ?: 0
                val part = partialByCategory[cat] ?: 0
                val skip = skippedByCategory[cat] ?: 0
                val fail = failedByCategory[cat] ?: 0
                val selected = cat in selectedCategories
                val status = when {
                    !selected -> "SKIPPED"
                    det.detectedCount == 0 && det.unavailableCount > 0 -> "UNAVAILABLE"
                    fail > 0 && imp == 0 -> "FAILED"
                    part > 0 || fail > 0 || det.unavailableCount > 0 -> "PARTIALLY_IMPORTED"
                    else -> "IMPORTED"
                }
                MigrationCategory(
                    ownerId = ownerId,
                    migrationJobId = jobId,
                    categoryCode = cat.code,
                    label = cat.label,
                    selected = selected,
                    detectedCount = det.detectedCount.toLong(),
                    importedCount = imp.toLong(),
                    partialCount = part.toLong(),
                    skippedDuplicateCount = skip.toLong(),
                    failedCount = fail.toLong(),
                    unavailableCount = det.unavailableCount.toLong(),
                    status = status,
                    notes = det.previewNote
                )
            }
            store.saveCategories(ownerId, categoryDocs)

            val completedMs = System.currentTimeMillis()
            val finalStatus = when {
                failedTotal > 0 || partialTotal > 0 -> "PARTIAL_SUCCESS"
                else -> "COMPLETED"
            }

            store.saveJob(
                ownerId,
                initialJob.copy(
                    status = finalStatus,
                    processedItems = processed.toLong(),
                    importedItems = importedTotal.toLong(),
                    partialItems = partialTotal.toLong(),
                    skippedDuplicates = skippedTotal.toLong(),
                    failedItems = failedTotal.toLong(),
                    unsupportedItems = preview.unsupportedItems.size.toLong(),
                    checkpointIndex = processed.toLong(),
                    summaryMessage = "Imported $importedTotal items, $partialTotal partial, $skippedTotal duplicates skipped, $failedTotal failed.",
                    completedAtEpochMs = completedMs
                )
            )

            val totalPostsCount = ((importedByCategory[InstagramCategoryType.POSTS] ?: 0) +
                (partialByCategory[InstagramCategoryType.POSTS] ?: 0)).toLong()
            val totalReelsCount = ((importedByCategory[InstagramCategoryType.REELS] ?: 0) +
                (partialByCategory[InstagramCategoryType.REELS] ?: 0)).toLong()
            val totalPhotosCount = (importedByCategory[InstagramCategoryType.PHOTOS] ?: 0).toLong()
            val totalVideosCount = (importedByCategory[InstagramCategoryType.VIDEOS] ?: 0).toLong()
            val totalConvsCount = ((importedByCategory[InstagramCategoryType.DIRECT_MESSAGES] ?: 0) +
                (partialByCategory[InstagramCategoryType.DIRECT_MESSAGES] ?: 0) +
                (importedByCategory[InstagramCategoryType.GROUP_CONVERSATIONS] ?: 0) +
                (partialByCategory[InstagramCategoryType.GROUP_CONVERSATIONS] ?: 0)).toLong()

            store.saveMigrationSummary(
                ownerId,
                InstagramMigration(
                    id = "summary",
                    ownerId = ownerId,
                    connectedInstagramUserId = connectedAccount?.instagramUserId.orEmpty(),
                    connectedInstagramUsername = connectedAccount?.instagramUsername.orEmpty(),
                    exportInstagramUsername = archive.profile.username,
                    ownershipStatus = preview.ownership.status.name,
                    latestJobId = jobId,
                    status = finalStatus,
                    totalDetectedFiles = archive.totalFilesScanned.toLong(),
                    postsImported = totalPostsCount,
                    reelsImported = totalReelsCount,
                    photosImported = totalPhotosCount,
                    videosImported = totalVideosCount,
                    storiesImported = (importedByCategory[InstagramCategoryType.STORIES] ?: 0).toLong(),
                    highlightsImported = (importedByCategory[InstagramCategoryType.HIGHLIGHTS] ?: 0).toLong(),
                    followersImported = (importedByCategory[InstagramCategoryType.FOLLOWERS] ?: 0).toLong(),
                    followingImported = (importedByCategory[InstagramCategoryType.FOLLOWING] ?: 0).toLong(),
                    conversationsImported = totalConvsCount,
                    messagesImported = totalMessagesImported.toLong(),
                    mediaImported = mediaImportedCount.toLong(),
                    duplicatesSkipped = skippedTotal.toLong(),
                    failedImports = failedTotal.toLong(),
                    unsupportedItemsCount = preview.unsupportedItems.size.toLong(),
                    lastMigrationAtEpochMs = completedMs
                )
            )

            store.saveAuditLog(
                ownerId,
                MigrationAuditLog(
                    ownerId = ownerId,
                    action = "MIGRATION_COMPLETED",
                    migrationJobId = jobId,
                    details = "Completed ($finalStatus): imported=$importedTotal partial=$partialTotal skipped=$skippedTotal failed=$failedTotal.",
                    outcome = if (failedTotal == 0) "SUCCESS" else "PARTIAL"
                )
            )

            val report = MigrationCompletionReport(
                jobId = jobId,
                status = finalStatus,
                archiveFileName = archive.archiveFileName,
                ownershipStatus = preview.ownership.status,
                totalDetectedFiles = archive.totalFilesScanned,
                importedSummary = importedByCategory,
                partiallyImportedSummary = partialByCategory,
                skippedDuplicatesCount = skippedTotal,
                failedCount = failedTotal,
                errors = errors,
                unsupportedItems = preview.unsupportedItems,
                completedAtEpochMs = completedMs
            )

            _progress.value = buildLiveProgress(
                stage = if (finalStatus == "COMPLETED") MigrationPipelineStage.COMPLETED else MigrationPipelineStage.PARTIAL_SUCCESS,
                categoryLabel = "Complete",
                detail = "Migration finished: $importedTotal imported, $partialTotal partial, $skippedTotal duplicates skipped, $failedTotal failed."
            )

            if (failedRetryQueue.isEmpty()) {
                cleanupTempWorkspace()
            }
            Result.success(report)
        } catch (c: CancellationException) {
            runCatching {
                store.saveJob(
                    ownerId,
                    initialJob.copy(
                        status = "CANCELLED",
                        processedItems = processed.toLong(),
                        importedItems = importedTotal.toLong(),
                        summaryMessage = "Cancelled by user at item $processed of $totalWorkUnits.",
                        completedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
            cleanupTempWorkspace()
            _progress.value = _progress.value.copy(
                stage = MigrationPipelineStage.CANCELLED,
                isPaused = false,
                statusDetail = "Migration cancelled safely; temporary files wiped."
            )
            Result.failure(c)
        } catch (e: Exception) {
            runCatching {
                store.saveJob(
                    ownerId,
                    initialJob.copy(
                        status = "FAILED",
                        summaryMessage = e.message ?: "Unexpected migration failure.",
                        completedAtEpochMs = System.currentTimeMillis()
                    )
                )
            }
            cleanupTempWorkspace()
            _progress.value = _progress.value.copy(
                stage = MigrationPipelineStage.FAILED,
                isPaused = false,
                statusDetail = e.message ?: "Migration failed."
            )
            Result.failure(e)
        }
    }

    suspend fun retryFailedItems(): Int = withContext(Dispatchers.IO) {
        if (failedRetryQueue.isEmpty()) return@withContext 0
        val pending = failedRetryQueue.toList()
        failedRetryQueue.clear()
        var recoveredImported = 0
        var recoveredPartial = 0
        var postsAdd = 0
        var reelsAdd = 0
        var convsAdd = 0
        for ((category, task) in pending) {
            val outcome = runCatching { task() }
            if (outcome.isSuccess) {
                when (outcome.getOrNull()) {
                    "IMPORTED" -> {
                        recoveredImported++
                        when (category) {
                            InstagramCategoryType.POSTS -> postsAdd++
                            InstagramCategoryType.REELS -> reelsAdd++
                            InstagramCategoryType.DIRECT_MESSAGES,
                            InstagramCategoryType.GROUP_CONVERSATIONS -> convsAdd++
                            else -> Unit
                        }
                    }
                    "PARTIAL" -> {
                        recoveredPartial++
                        when (category) {
                            InstagramCategoryType.POSTS -> postsAdd++
                            InstagramCategoryType.REELS -> reelsAdd++
                            InstagramCategoryType.DIRECT_MESSAGES,
                            InstagramCategoryType.GROUP_CONVERSATIONS -> convsAdd++
                            else -> Unit
                        }
                    }
                    else -> Unit // "SKIPPED" does not increment recovered count
                }
            } else {
                failedRetryQueue.add(category to task)
            }
        }
        val totalRecovered = recoveredImported + recoveredPartial
        val curr = _progress.value
        val newFailed = (curr.failedItems - totalRecovered).coerceAtLeast(0)
        _progress.value = curr.copy(
            stage = if (newFailed == 0 && failedRetryQueue.isEmpty()) MigrationPipelineStage.COMPLETED else curr.stage,
            postsImported = curr.postsImported + postsAdd,
            reelsImported = curr.reelsImported + reelsAdd,
            conversationsImported = curr.conversationsImported + convsAdd,
            importedItems = curr.importedItems + recoveredImported,
            partialItems = curr.partialItems + recoveredPartial,
            failedItems = newFailed,
            canRetryFailed = failedRetryQueue.isNotEmpty(),
            statusDetail = "Retry finished: recovered $totalRecovered failed item(s)."
        )
        if (failedRetryQueue.isEmpty()) {
            cleanupTempWorkspace()
        }
        totalRecovered
    }

    fun cleanupTempWorkspace() {
        InstagramArchiveSecurityScanner.secureWipeDirectory(lastExtractedTempRoot)
        lastExtractedTempRoot = null
    }

    private fun estimateTotalUnits(
        preview: MigrationArchivePreview,
        selected: Set<InstagramCategoryType>
    ): Int {
        val a = preview.archive
        var total = 0
        if (InstagramCategoryType.PROFILE_INFO in selected &&
            (a.profile.username.isNotBlank() || a.profile.displayName.isNotBlank() || a.profile.bio.isNotBlank() || a.profile.website.isNotBlank())
        ) total++
        if (InstagramCategoryType.PROFILE_PICTURE in selected && a.profile.profilePhotoRelativePath.isNotBlank()) total++
        if (InstagramCategoryType.POSTS in selected) total += a.posts.size
        if (InstagramCategoryType.REELS in selected) total += a.reels.size
        if (InstagramCategoryType.STORIES in selected) total += a.stories.size
        if (InstagramCategoryType.HIGHLIGHTS in selected) total += a.highlights.size
        if (InstagramCategoryType.FOLLOWERS in selected) total += a.followers.size
        if (InstagramCategoryType.FOLLOWING in selected) total += a.following.size
        if (InstagramCategoryType.COMMENTS in selected) total += a.comments.size
        if (InstagramCategoryType.LIKES in selected) total += a.likes.size
        if (InstagramCategoryType.SAVED_CONTENT in selected) total += a.savedItems.size
        if (InstagramCategoryType.DIRECT_MESSAGES in selected) total += a.conversations.count { !it.groupChat }
        if (InstagramCategoryType.GROUP_CONVERSATIONS in selected) total += a.conversations.count { it.groupChat }
        return total
    }

    companion object {
        fun compressImageFileToDataUri(file: File): String? = runCatching {
            if (!file.exists() || !file.isFile) return null
            val rawBitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val maxDim = 480
            val scale = min(1f, maxDim.toFloat() / maxOf(rawBitmap.width, rawBitmap.height).coerceAtLeast(1))
            val targetW = (rawBitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (rawBitmap.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true) else rawBitmap
            var quality = 70
            var encoded: String
            do {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                encoded = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                quality -= 12
            } while (encoded.length > 85_000 && quality >= 22)
            encoded
        }.getOrNull()
    }
}
