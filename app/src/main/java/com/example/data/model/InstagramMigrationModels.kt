package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * All 18 Instagram data export categories supported by the VYBES Instagram Migration Centre.
 */
enum class InstagramCategoryType(
    val code: String,
    val label: String,
    val description: String,
    val defaultSelected: Boolean = true,
    val privateByDefault: Boolean = false
) {
    PROFILE_INFO(
        code = "PROFILE_INFO",
        label = "Profile Information",
        description = "Username, display name, bio, and external links from your export."
    ),
    PROFILE_PICTURE(
        code = "PROFILE_PICTURE",
        label = "Profile Pictures",
        description = "Exported profile photo media when included in the ZIP archive."
    ),
    POSTS(
        code = "POSTS",
        label = "Posts",
        description = "Feed posts with captions, hashtags, locations, and original dates."
    ),
    PHOTOS(
        code = "PHOTOS",
        label = "Photos",
        description = "Individual photo assets extracted from posts and archives."
    ),
    VIDEOS(
        code = "VIDEOS",
        label = "Videos",
        description = "Video clips extracted from feed posts and archives."
    ),
    REELS(
        code = "REELS",
        label = "Reels",
        description = "Short-form Reels with captions, hashtags, and timestamps."
    ),
    STORIES(
        code = "STORIES",
        label = "Available Stories",
        description = "Only stories present in your export (expired stories are unavailable)."
    ),
    HIGHLIGHTS(
        code = "HIGHLIGHTS",
        label = "Highlights",
        description = "Saved story highlights and archived showcase items."
    ),
    FOLLOWERS(
        code = "FOLLOWERS",
        label = "Followers",
        description = "Saved in your migration list; matches VYBES users without auto-following.",
        privateByDefault = true
    ),
    FOLLOWING(
        code = "FOLLOWING",
        label = "Following",
        description = "Saved in your migration list; lets you optionally follow or invite friends.",
        privateByDefault = true
    ),
    COMMENTS(
        code = "COMMENTS",
        label = "Comments",
        description = "Historical comments archived privately under your VYBES account.",
        privateByDefault = true
    ),
    LIKES(
        code = "LIKES",
        label = "Likes",
        description = "Historical post and comment likes archived privately.",
        privateByDefault = true
    ),
    SAVED_CONTENT(
        code = "SAVED_CONTENT",
        label = "Saved Content",
        description = "Bookmarked posts and saved collections archived in your account.",
        privateByDefault = true
    ),
    DIRECT_MESSAGES(
        code = "DIRECT_MESSAGES",
        label = "Direct Message History",
        description = "Private, read-only 1:1 conversation archive visible only to you.",
        privateByDefault = true
    ),
    GROUP_CONVERSATIONS(
        code = "GROUP_CONVERSATIONS",
        label = "Group Conversation History",
        description = "Private, read-only group chat archive visible only to you.",
        privateByDefault = true
    ),
    MESSAGE_ATTACHMENTS(
        code = "MESSAGE_ATTACHMENTS",
        label = "Available Attachments",
        description = "Photos, videos, and audio attached inside exported chat threads.",
        privateByDefault = true
    ),
    HASHTAGS_CAPTIONS(
        code = "HASHTAGS_CAPTIONS",
        label = "Hashtags & Captions",
        description = "Preserves extracted #hashtags and original captions on imported content."
    ),
    TIMESTAMPS_METADATA(
        code = "TIMESTAMPS_METADATA",
        label = "Timestamps & Metadata",
        description = "Preserves original creation dates, locations, and media metadata."
    );

    companion object {
        fun fromCode(code: String): InstagramCategoryType? =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) }
    }
}

enum class MigrationPipelineStage {
    IDLE,
    VALIDATING,
    SCANNING,
    EXTRACTING,
    ANALYSING,
    PREVIEW_READY,
    RUNNING,
    PAUSED,
    COMPLETED,
    PARTIAL_SUCCESS,
    CANCELLED,
    FAILED
}

enum class OwnershipVerificationStatus {
    VERIFIED_MATCH,
    NO_CONNECTED_ACCOUNT,
    MISMATCH_BLOCKED
}

// =========================================================================
// 10 FIRESTORE MIGRATION DATA MODELS (Strictly owner-only under users/{uid})
// =========================================================================

/** 1. InstagramConnection — Official Meta Instagram Connect metadata (no raw access tokens). */
@Keep
@IgnoreExtraProperties
data class InstagramConnection(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val sourcePlatform: String = "INSTAGRAM",
    val instagramUserId: String = "",
    val instagramUsername: String = "",
    val displayName: String = "",
    val profilePictureUrl: String = "",
    val accountType: String = "",
    val followersCount: Long = 0L,
    val followsCount: Long = 0L,
    val mediaCount: Long = 0L,
    val grantedScopes: List<String> = emptyList(),
    val status: String = "DISCONNECTED", // CONNECTED, EXPIRED, REAUTH_REQUIRED, DISCONNECTED
    val tokenVaultFingerprint: String = "",
    val lastSyncedAtEpochMs: Long = 0L,
    val expiresAtEpochMs: Long = 0L,
    @ServerTimestamp val connectedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/** 2. InstagramMigration — Unified migration summary linking Connect + ZIP exports for one VYBES user. */
@Keep
@IgnoreExtraProperties
data class InstagramMigration(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val sourcePlatform: String = "INSTAGRAM",
    val connectedInstagramUserId: String = "",
    val connectedInstagramUsername: String = "",
    val exportInstagramUsername: String = "",
    val ownershipStatus: String = "NO_CONNECTED_ACCOUNT",
    val latestJobId: String = "",
    val status: String = "IDLE",
    val totalDetectedFiles: Long = 0L,
    val postsImported: Long = 0L,
    val reelsImported: Long = 0L,
    val photosImported: Long = 0L,
    val videosImported: Long = 0L,
    val storiesImported: Long = 0L,
    val highlightsImported: Long = 0L,
    val followersImported: Long = 0L,
    val followingImported: Long = 0L,
    val conversationsImported: Long = 0L,
    val messagesImported: Long = 0L,
    val mediaImported: Long = 0L,
    val duplicatesSkipped: Long = 0L,
    val failedImports: Long = 0L,
    val unsupportedItemsCount: Long = 0L,
    val lastMigrationAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/** 3. MigrationJob — Tracks a single ZIP export import execution with pause/resume/cancel checkpoints. */
@Keep
@IgnoreExtraProperties
data class MigrationJob(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val sourcePlatform: String = "INSTAGRAM",
    val archiveFileName: String = "",
    val archiveSizeBytes: Long = 0L,
    val archiveSha256: String = "",
    val exportUsername: String = "",
    val ownershipStatus: String = "NO_CONNECTED_ACCOUNT",
    val selectedCategories: List<String> = emptyList(),
    val targetVisibility: String = "PRIVATE", // PRIVATE, FOLLOWERS, PUBLIC
    val status: String = "VALIDATING",
    val totalItems: Long = 0L,
    val processedItems: Long = 0L,
    val importedItems: Long = 0L,
    val partialItems: Long = 0L,
    val skippedDuplicates: Long = 0L,
    val failedItems: Long = 0L,
    val unsupportedItems: Long = 0L,
    val checkpointIndex: Long = 0L,
    val summaryMessage: String = "",
    val startedAtEpochMs: Long = 0L,
    val completedAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/** 4. MigrationFile — Individual inspected file metadata from an uploaded Instagram ZIP export. */
@Keep
@IgnoreExtraProperties
data class MigrationFile(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val migrationJobId: String = "",
    val sourcePlatform: String = "INSTAGRAM",
    val relativePath: String = "",
    val mimeType: String = "",
    val categoryCode: String = "",
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val scanStatus: String = "CLEAN", // CLEAN, REJECTED_MALWARE, REJECTED_PATH_TRAVERSAL, UNSUPPORTED
    val importStatus: String = "IMPORTED",
    @ServerTimestamp val importedAt: Timestamp? = null
)

/** 5. MigrationCategory — Category-level counts & outcome summary for a migration job. */
@Keep
@IgnoreExtraProperties
data class MigrationCategory(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val migrationJobId: String = "",
    val sourcePlatform: String = "INSTAGRAM",
    val categoryCode: String = "",
    val label: String = "",
    val selected: Boolean = true,
    val detectedCount: Long = 0L,
    val importedCount: Long = 0L,
    val partialCount: Long = 0L,
    val skippedDuplicateCount: Long = 0L,
    val failedCount: Long = 0L,
    val unavailableCount: Long = 0L,
    val status: String = "IMPORTED", // IMPORTED, PARTIALLY_IMPORTED, SKIPPED, FAILED, UNAVAILABLE
    val notes: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/** 6. MigrationRecord — Canonical imported item record with provenance & deduplication identifiers. */
@Keep
@IgnoreExtraProperties
data class MigrationRecord(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val sourcePlatform: String = "INSTAGRAM",
    val categoryCode: String = "",
    val originalContentId: String = "",
    val duplicateId: String = "",
    val migrationJobId: String = "",
    val importStatus: String = "IMPORTED", // IMPORTED, PARTIAL, SKIPPED_DUPLICATE, FAILED, UNAVAILABLE
    val targetVybesCollection: String = "",
    val targetVybesDocId: String = "",
    val title: String = "",
    val subtitle: String = "",
    val handle: String = "",
    val mediaUri: String = "",
    val hashtags: List<String> = emptyList(),
    val location: String = "",
    val visibility: String = "PRIVATE",
    val originalCreatedAtEpochMs: Long = 0L,
    @ServerTimestamp val importedAt: Timestamp? = null
)

/** 7. MigrationError — Granular failure/warning log per file or record for retry and transparent reporting. */
@Keep
@IgnoreExtraProperties
data class MigrationError(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val migrationJobId: String = "",
    val sourcePlatform: String = "INSTAGRAM",
    val categoryCode: String = "",
    val originalContentId: String = "",
    val filePath: String = "",
    val errorCode: String = "",
    val message: String = "",
    val retryable: Boolean = false,
    val resolved: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

/** 8. ImportedMedia — Catalog of imported photos, videos, profile images, and message attachments. */
@Keep
@IgnoreExtraProperties
data class ImportedMedia(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val sourcePlatform: String = "INSTAGRAM",
    val migrationJobId: String = "",
    val originalContentId: String = "",
    val duplicateId: String = "",
    val mediaType: String = "PHOTO", // PHOTO, VIDEO, AUDIO, PROFILE_PHOTO, ATTACHMENT
    val originalPath: String = "",
    val storedUrl: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val caption: String = "",
    val importStatus: String = "IMPORTED",
    val originalCreatedAtEpochMs: Long = 0L,
    @ServerTimestamp val importedAt: Timestamp? = null
)

/** 9. ImportedConversation — Strictly owner-private historical DM & group conversation archive. */
@Keep
@IgnoreExtraProperties
data class ImportedConversation(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val sourcePlatform: String = "INSTAGRAM",
    val migrationJobId: String = "",
    val originalThreadId: String = "",
    val duplicateId: String = "",
    val title: String = "",
    val groupChat: Boolean = false,
    val participantNames: List<String> = emptyList(),
    val messageCount: Long = 0L,
    val attachmentCount: Long = 0L,
    val lastMessagePreview: String = "",
    val lastMessageTimestampEpochMs: Long = 0L,
    val readOnlyArchive: Boolean = true,
    val messages: List<ImportedMessageEntry> = emptyList(),
    @ServerTimestamp val importedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ImportedMessageEntry(
    val senderName: String = "",
    val content: String = "",
    val timestampEpochMs: Long = 0L,
    val attachmentPaths: List<String> = emptyList(),
    val attachmentTypes: List<String> = emptyList(),
    val reactionSummary: String = "",
    val unsentOrUnavailable: Boolean = false
)

/** 10. MigrationAuditLog — Security & compliance audit trail of connect, export, and deletion actions. */
@Keep
@IgnoreExtraProperties
data class MigrationAuditLog(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val sourcePlatform: String = "INSTAGRAM",
    val action: String = "", // OAUTH_START, OAUTH_CONNECTED, OAUTH_DISCONNECTED, ZIP_SCANNED, MIGRATION_STARTED, MIGRATION_COMPLETED, DATA_DELETED, SECURITY_BLOCK
    val migrationJobId: String = "",
    val details: String = "",
    val outcome: String = "SUCCESS", // SUCCESS, BLOCKED, FAILED
    @ServerTimestamp val createdAt: Timestamp? = null
)

// =========================================================================
// IN-MEMORY PIPELINE, PARSING, PREVIEW & REPORT MODELS
// =========================================================================

data class MetaGraphProfile(
    val instagramUserId: String,
    val username: String,
    val displayName: String,
    val accountType: String,
    val profilePictureUrl: String,
    val followersCount: Long = 0L,
    val followsCount: Long = 0L,
    val mediaCount: Long = 0L
)

data class MetaGraphMediaItem(
    val id: String,
    val mediaType: String,
    val mediaUrl: String,
    val thumbnailUrl: String,
    val caption: String,
    val permalink: String,
    val timestampIso: String,
    val timestampEpochMs: Long
)

data class OwnershipVerificationResult(
    val status: OwnershipVerificationStatus,
    val connectedUsername: String,
    val exportUsername: String,
    val message: String,
    val allowForceOverride: Boolean = false
)

data class DetectedCategorySummary(
    val category: InstagramCategoryType,
    val detectedCount: Int,
    val unavailableCount: Int = 0,
    val previewNote: String = "",
    val selected: Boolean = category.defaultSelected && detectedCount > 0
)

data class UnsupportedInstagramItem(
    val categoryLabel: String,
    val reason: String,
    val count: Int = 0
)

data class ParsedInstagramProfile(
    val username: String = "",
    val displayName: String = "",
    val bio: String = "",
    val website: String = "",
    val emailMasked: String = "",
    val phoneMasked: String = "",
    val accountType: String = "",
    val category: String = "",
    val createdAtEpochMs: Long = 0L,
    val closeFriendsCount: Int = 0,
    val blockedCount: Int = 0,
    val restrictedCount: Int = 0,
    val pendingFollowRequestsCount: Int = 0,
    val profilePhotoRelativePath: String = "",
    val profilePhotoTimestampEpochMs: Long = 0L
)

data class ParsedInstagramMediaItem(
    val originalContentId: String,
    val duplicateId: String,
    val category: InstagramCategoryType,
    val mediaType: String, // PHOTO, VIDEO, CAROUSEL
    val caption: String,
    val hashtags: List<String>,
    val location: String,
    val relativeMediaPaths: List<String>,
    val missingMediaPaths: List<String>,
    val originalTimestampEpochMs: Long,
    val cameraMetadata: String = "",
    val audioTrack: String = "",
    val taggedUsers: List<String> = emptyList()
)

data class ParsedInstagramSocialEdge(
    val username: String,
    val profileHref: String,
    val timestampEpochMs: Long,
    val isFollower: Boolean,
    val duplicateId: String
)

data class ParsedInstagramComment(
    val originalContentId: String,
    val duplicateId: String,
    val targetAuthor: String,
    val text: String,
    val timestampEpochMs: Long
)

data class ParsedInstagramLike(
    val originalContentId: String,
    val duplicateId: String,
    val targetTitle: String,
    val href: String,
    val timestampEpochMs: Long,
    val isCommentLike: Boolean = false
)

data class ParsedInstagramSavedItem(
    val originalContentId: String,
    val duplicateId: String,
    val title: String,
    val collectionName: String,
    val href: String,
    val timestampEpochMs: Long
)

data class ParsedInstagramConversation(
    val originalThreadId: String,
    val duplicateId: String,
    val title: String,
    val groupChat: Boolean,
    val participantNames: List<String>,
    val messages: List<ImportedMessageEntry>,
    val attachmentRelativePaths: List<String>,
    val missingAttachmentPaths: List<String>
)

data class ParsedInstagramArchive(
    val jobId: String,
    val archiveFileName: String,
    val archiveSizeBytes: Long,
    val archiveSha256: String,
    val extractedRootPath: String,
    val totalFilesScanned: Int,
    val inspectedFiles: List<MigrationFile>,
    val profile: ParsedInstagramProfile,
    val posts: List<ParsedInstagramMediaItem>,
    val reels: List<ParsedInstagramMediaItem>,
    val stories: List<ParsedInstagramMediaItem>,
    val highlights: List<ParsedInstagramMediaItem>,
    val followers: List<ParsedInstagramSocialEdge>,
    val following: List<ParsedInstagramSocialEdge>,
    val comments: List<ParsedInstagramComment>,
    val likes: List<ParsedInstagramLike>,
    val savedItems: List<ParsedInstagramSavedItem>,
    val conversations: List<ParsedInstagramConversation>,
    val parseErrors: List<MigrationError>,
    val unsupportedItems: List<UnsupportedInstagramItem>
)

data class MigrationArchivePreview(
    val archive: ParsedInstagramArchive,
    val ownership: OwnershipVerificationResult,
    val categories: List<DetectedCategorySummary>,
    val unsupportedItems: List<UnsupportedInstagramItem>,
    val securityWarnings: List<String>
)

data class MigrationLiveProgress(
    val jobId: String = "",
    val stage: MigrationPipelineStage = MigrationPipelineStage.IDLE,
    val currentCategoryLabel: String = "",
    val statusDetail: String = "",
    val filesDetected: Int = 0,
    val postsImported: Int = 0,
    val reelsImported: Int = 0,
    val photosImported: Int = 0,
    val videosImported: Int = 0,
    val followersProcessed: Int = 0,
    val followingProcessed: Int = 0,
    val conversationsImported: Int = 0,
    val messagesImported: Int = 0,
    val unsupportedRecords: Int = 0,
    val processedItems: Int = 0,
    val totalItems: Int = 0,
    val importedItems: Int = 0,
    val partialItems: Int = 0,
    val skippedDuplicates: Int = 0,
    val failedItems: Int = 0,
    val isPaused: Boolean = false,
    val canRetryFailed: Boolean = false
) {
    val progressFraction: Float
        get() = if (totalItems <= 0) 0f else (processedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
}

data class MigrationCompletionReport(
    val jobId: String,
    val status: String,
    val archiveFileName: String,
    val ownershipStatus: OwnershipVerificationStatus,
    val totalDetectedFiles: Int,
    val importedSummary: Map<InstagramCategoryType, Int>,
    val partiallyImportedSummary: Map<InstagramCategoryType, Int>,
    val skippedDuplicatesCount: Int,
    val failedCount: Int,
    val errors: List<MigrationError>,
    val unsupportedItems: List<UnsupportedInstagramItem>,
    val completedAtEpochMs: Long
)

data class MatchedFollowerCandidate(
    val instagramUsername: String,
    val isFollower: Boolean,
    val matchedVybesProfile: UserProfile?,
    val alreadyFollowingOnVybes: Boolean
)
