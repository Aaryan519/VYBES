package com.example.data.instagram

import android.content.Context
import com.example.R
import com.example.data.model.ImportedConversation
import com.example.data.model.ImportedMedia
import com.example.data.model.InstagramConnection
import com.example.data.model.InstagramMigration
import com.example.data.model.MigrationAuditLog
import com.example.data.model.MigrationCategory
import com.example.data.model.MigrationError
import com.example.data.model.MigrationFile
import com.example.data.model.MigrationJob
import com.example.data.model.MigrationRecord
import com.example.data.model.StoryHighlight
import com.example.data.model.UserProfile
import com.example.data.model.VybesPost
import com.example.data.model.VybesStory
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID

/**
 * Storage contract for the Instagram Migration Engine, enabling both production Cloud Firestore
 * persistence and deterministic Robolectric/JVM test execution.
 */
interface InstagramMigrationStore {
    suspend fun loadExistingDuplicateIds(ownerId: String): Set<String>
    suspend fun saveMigrationSummary(ownerId: String, summary: InstagramMigration)
    suspend fun saveJob(ownerId: String, job: MigrationJob)
    suspend fun saveFiles(ownerId: String, files: List<MigrationFile>)
    suspend fun saveCategories(ownerId: String, categories: List<MigrationCategory>)
    suspend fun saveRecord(ownerId: String, record: MigrationRecord)
    suspend fun saveError(ownerId: String, error: MigrationError)
    suspend fun saveImportedMedia(ownerId: String, media: ImportedMedia)
    suspend fun saveImportedConversation(ownerId: String, conversation: ImportedConversation)
    suspend fun saveAuditLog(ownerId: String, log: MigrationAuditLog)
    suspend fun importPostToVybes(
        author: UserProfile,
        mediaType: String,
        mediaUrl: String,
        mediaUrls: List<String>,
        caption: String,
        hashtags: List<String>,
        location: String,
        visibility: String,
        originalContentId: String,
        migrationJobId: String,
        duplicateId: String,
        originalCreatedAtEpochMs: Long
    ): String

    suspend fun importStoryToVybes(
        author: UserProfile,
        mediaUrl: String,
        mediaType: String,
        overlayText: String,
        originalContentId: String,
        migrationJobId: String,
        duplicateId: String,
        originalCreatedAtEpochMs: Long
    ): String

    suspend fun importHighlightToVybes(
        author: UserProfile,
        title: String,
        coverUrl: String,
        caption: String,
        mediaUrls: List<String>,
        originalContentId: String,
        migrationJobId: String,
        duplicateId: String,
        originalCreatedAtEpochMs: Long
    ): String

    suspend fun updateProfileFromInstagram(
        uid: String,
        username: String?,
        displayName: String?,
        bio: String?,
        website: String?,
        avatarUrl: String?
    )
}

/**
 * Cloud Firestore repository for all 10 owner-only Instagram integration/migration subcollections
 * and controlled integration into existing VYBES collections (`posts`, `stories`, `highlights`, `profiles`).
 */
class InstagramMigrationRepository(
    context: Context,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : InstagramMigrationStore {

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.applicationContext.getString(R.string.firestore_database_id)
    )

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeConnection(uid: String): Flow<InstagramConnection?> = callbackFlow {
        val reg = userDoc(uid).collection("instagram_connections").document("primary")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(null)
                    return@addSnapshotListener
                }
                trySend(snap?.takeIf { it.exists() }?.toObject(InstagramConnection::class.java))
            }
        awaitClose { reg.remove() }
    }

    fun observeUnifiedMigration(uid: String): Flow<InstagramMigration?> = callbackFlow {
        val reg = userDoc(uid).collection("instagram_migrations").document("summary")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(null)
                    return@addSnapshotListener
                }
                trySend(snap?.takeIf { it.exists() }?.toObject(InstagramMigration::class.java))
            }
        awaitClose { reg.remove() }
    }

    fun observeMigrationJobs(uid: String): Flow<List<MigrationJob>> = callbackFlow {
        val reg = userDoc(uid).collection("migration_jobs")
            .orderBy("startedAtEpochMs", Query.Direction.DESCENDING)
            .limit(20)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snap?.documents?.mapNotNull { it.toObject(MigrationJob::class.java) }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    fun observeMigrationRecords(uid: String): Flow<List<MigrationRecord>> = callbackFlow {
        val reg = userDoc(uid).collection("migration_records")
            .limit(300)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snap?.documents?.mapNotNull { it.toObject(MigrationRecord::class.java) }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    fun observeMigrationErrors(uid: String): Flow<List<MigrationError>> = callbackFlow {
        val reg = userDoc(uid).collection("migration_errors")
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snap?.documents?.mapNotNull { it.toObject(MigrationError::class.java) }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    fun observeImportedConversations(uid: String): Flow<List<ImportedConversation>> = callbackFlow {
        val reg = userDoc(uid).collection("imported_conversations")
            .orderBy("lastMessageTimestampEpochMs", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snap?.documents?.mapNotNull { it.toObject(ImportedConversation::class.java) }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    fun observeImportedMedia(uid: String): Flow<List<ImportedMedia>> = callbackFlow {
        val reg = userDoc(uid).collection("imported_media")
            .limit(120)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snap?.documents?.mapNotNull { it.toObject(ImportedMedia::class.java) }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    fun observeAuditLogs(uid: String): Flow<List<MigrationAuditLog>> = callbackFlow {
        val reg = userDoc(uid).collection("migration_audit_logs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                trySend(snap?.documents?.mapNotNull { it.toObject(MigrationAuditLog::class.java) }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    fun observeOwnerImportedPosts(uid: String): Flow<List<VybesPost>> = callbackFlow {
        val reg = db.collection("posts")
            .whereEqualTo("authorId", uid)
            .whereEqualTo("sourcePlatform", "INSTAGRAM")
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toObject(VybesPost::class.java) }
                    ?.sortedByDescending { it.originalCreatedAtEpochMs }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun saveConnection(uid: String, connection: InstagramConnection) {
        val payload = hashMapOf(
            "ownerId" to uid,
            "sourcePlatform" to "INSTAGRAM",
            "instagramUserId" to connection.instagramUserId,
            "instagramUsername" to connection.instagramUsername,
            "displayName" to connection.displayName,
            "profilePictureUrl" to connection.profilePictureUrl,
            "accountType" to connection.accountType,
            "followersCount" to connection.followersCount,
            "followsCount" to connection.followsCount,
            "mediaCount" to connection.mediaCount,
            "grantedScopes" to connection.grantedScopes,
            "status" to connection.status,
            "tokenVaultFingerprint" to connection.tokenVaultFingerprint,
            "lastSyncedAtEpochMs" to connection.lastSyncedAtEpochMs,
            "expiresAtEpochMs" to connection.expiresAtEpochMs,
            "connectedAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        userDoc(uid).collection("instagram_connections").document("primary").set(payload).await()
    }

    suspend fun disconnectInstagram(uid: String) {
        val payload = hashMapOf(
            "ownerId" to uid,
            "sourcePlatform" to "INSTAGRAM",
            "instagramUserId" to "",
            "instagramUsername" to "",
            "displayName" to "",
            "profilePictureUrl" to "",
            "accountType" to "",
            "followersCount" to 0L,
            "followsCount" to 0L,
            "mediaCount" to 0L,
            "grantedScopes" to emptyList<String>(),
            "status" to "DISCONNECTED",
            "tokenVaultFingerprint" to "",
            "lastSyncedAtEpochMs" to 0L,
            "expiresAtEpochMs" to 0L,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        userDoc(uid).collection("instagram_connections").document("primary").set(payload).await()
        saveAuditLog(
            ownerId = uid,
            log = MigrationAuditLog(
                ownerId = uid,
                action = "OAUTH_DISCONNECTED",
                details = "User disconnected official Instagram account and wiped local encrypted token vault.",
                outcome = "SUCCESS"
            )
        )
    }

    override suspend fun loadExistingDuplicateIds(ownerId: String): Set<String> {
        val result = mutableSetOf<String>()
        runCatching {
            val snap = userDoc(ownerId).collection("migration_records").get().await()
            snap.documents.forEach { doc ->
                doc.getString("duplicateId")?.takeIf { it.isNotBlank() }?.let { result.add(it) }
            }
        }
        runCatching {
            val convSnap = userDoc(ownerId).collection("imported_conversations").get().await()
            convSnap.documents.forEach { doc ->
                doc.getString("duplicateId")?.takeIf { it.isNotBlank() }?.let { result.add(it) }
            }
        }
        return result
    }

    override suspend fun saveMigrationSummary(ownerId: String, summary: InstagramMigration) {
        val payload = hashMapOf(
            "ownerId" to ownerId,
            "sourcePlatform" to "INSTAGRAM",
            "connectedInstagramUserId" to summary.connectedInstagramUserId,
            "connectedInstagramUsername" to summary.connectedInstagramUsername,
            "exportInstagramUsername" to summary.exportInstagramUsername,
            "ownershipStatus" to summary.ownershipStatus,
            "latestJobId" to summary.latestJobId,
            "status" to summary.status,
            "totalDetectedFiles" to summary.totalDetectedFiles,
            "postsImported" to summary.postsImported,
            "reelsImported" to summary.reelsImported,
            "photosImported" to summary.photosImported,
            "videosImported" to summary.videosImported,
            "storiesImported" to summary.storiesImported,
            "highlightsImported" to summary.highlightsImported,
            "followersImported" to summary.followersImported,
            "followingImported" to summary.followingImported,
            "conversationsImported" to summary.conversationsImported,
            "messagesImported" to summary.messagesImported,
            "mediaImported" to summary.mediaImported,
            "duplicatesSkipped" to summary.duplicatesSkipped,
            "failedImports" to summary.failedImports,
            "unsupportedItemsCount" to summary.unsupportedItemsCount,
            "lastMigrationAtEpochMs" to summary.lastMigrationAtEpochMs,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        userDoc(ownerId).collection("instagram_migrations").document("summary").set(payload).await()
    }

    override suspend fun saveJob(ownerId: String, job: MigrationJob) {
        val docId = job.id.ifBlank { "job_${UUID.randomUUID().toString().take(12)}" }
        val payload = hashMapOf(
            "ownerId" to ownerId,
            "sourcePlatform" to "INSTAGRAM",
            "archiveFileName" to job.archiveFileName.take(160),
            "archiveSizeBytes" to job.archiveSizeBytes,
            "archiveSha256" to job.archiveSha256,
            "exportUsername" to job.exportUsername,
            "ownershipStatus" to job.ownershipStatus,
            "selectedCategories" to job.selectedCategories,
            "targetVisibility" to job.targetVisibility,
            "status" to job.status,
            "totalItems" to job.totalItems,
            "processedItems" to job.processedItems,
            "importedItems" to job.importedItems,
            "partialItems" to job.partialItems,
            "skippedDuplicates" to job.skippedDuplicates,
            "failedItems" to job.failedItems,
            "unsupportedItems" to job.unsupportedItems,
            "checkpointIndex" to job.checkpointIndex,
            "summaryMessage" to job.summaryMessage.take(300),
            "startedAtEpochMs" to job.startedAtEpochMs,
            "completedAtEpochMs" to job.completedAtEpochMs,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        userDoc(ownerId).collection("migration_jobs").document(docId).set(payload).await()
    }

    override suspend fun saveFiles(ownerId: String, files: List<MigrationFile>) {
        // Persist up to 200 inspected file records in batches so Firestore stays fast & within limits
        files.take(200).chunked(40).forEach { batchList ->
            val batch = db.batch()
            batchList.forEachIndexed { idx, file ->
                val id = file.id.ifBlank { "f_${file.migrationJobId.take(8)}_${file.sha256.take(10)}_$idx" }
                val ref = userDoc(ownerId).collection("migration_files").document(id)
                batch.set(
                    ref,
                    hashMapOf(
                        "ownerId" to ownerId,
                        "migrationJobId" to file.migrationJobId,
                        "sourcePlatform" to "INSTAGRAM",
                        "relativePath" to file.relativePath.take(240),
                        "mimeType" to file.mimeType,
                        "categoryCode" to file.categoryCode,
                        "sizeBytes" to file.sizeBytes,
                        "sha256" to file.sha256,
                        "scanStatus" to file.scanStatus,
                        "importStatus" to file.importStatus,
                        "importedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
        }
    }

    override suspend fun saveCategories(ownerId: String, categories: List<MigrationCategory>) {
        val batch = db.batch()
        categories.forEach { cat ->
            val id = "${cat.migrationJobId}_${cat.categoryCode}".take(100)
            val ref = userDoc(ownerId).collection("migration_categories").document(id)
            batch.set(
                ref,
                hashMapOf(
                    "ownerId" to ownerId,
                    "migrationJobId" to cat.migrationJobId,
                    "sourcePlatform" to "INSTAGRAM",
                    "categoryCode" to cat.categoryCode,
                    "label" to cat.label,
                    "selected" to cat.selected,
                    "detectedCount" to cat.detectedCount,
                    "importedCount" to cat.importedCount,
                    "partialCount" to cat.partialCount,
                    "skippedDuplicateCount" to cat.skippedDuplicateCount,
                    "failedCount" to cat.failedCount,
                    "unavailableCount" to cat.unavailableCount,
                    "status" to cat.status,
                    "notes" to cat.notes.take(240),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }
        batch.commit().await()
    }

    override suspend fun saveRecord(ownerId: String, record: MigrationRecord) {
        val id = record.id.ifBlank { "rec_${record.duplicateId.take(28)}" }
        val payload = hashMapOf(
            "ownerId" to ownerId,
            "sourcePlatform" to "INSTAGRAM",
            "categoryCode" to record.categoryCode,
            "originalContentId" to record.originalContentId.take(140),
            "duplicateId" to record.duplicateId,
            "migrationJobId" to record.migrationJobId,
            "importStatus" to record.importStatus,
            "targetVybesCollection" to record.targetVybesCollection,
            "targetVybesDocId" to record.targetVybesDocId,
            "title" to record.title.take(180),
            "subtitle" to record.subtitle.take(300),
            "handle" to record.handle.take(60),
            "mediaUri" to record.mediaUri.take(100_000),
            "hashtags" to record.hashtags.take(15),
            "location" to record.location.take(100),
            "visibility" to record.visibility,
            "originalCreatedAtEpochMs" to record.originalCreatedAtEpochMs,
            "importedAt" to FieldValue.serverTimestamp()
        )
        userDoc(ownerId).collection("migration_records").document(id).set(payload).await()
    }

    override suspend fun saveError(ownerId: String, error: MigrationError) {
        val id = error.id.ifBlank { "err_${UUID.randomUUID().toString().take(12)}" }
        val payload = hashMapOf(
            "ownerId" to ownerId,
            "migrationJobId" to error.migrationJobId,
            "sourcePlatform" to "INSTAGRAM",
            "categoryCode" to error.categoryCode,
            "originalContentId" to error.originalContentId,
            "filePath" to error.filePath.take(220),
            "errorCode" to error.errorCode,
            "message" to error.message.take(300),
            "retryable" to error.retryable,
            "resolved" to error.resolved,
            "createdAt" to FieldValue.serverTimestamp()
        )
        userDoc(ownerId).collection("migration_errors").document(id).set(payload).await()
    }

    override suspend fun saveImportedMedia(ownerId: String, media: ImportedMedia) {
        val id = media.id.ifBlank { "med_${media.duplicateId.take(28)}" }
        val payload = hashMapOf(
            "ownerId" to ownerId,
            "sourcePlatform" to "INSTAGRAM",
            "migrationJobId" to media.migrationJobId,
            "originalContentId" to media.originalContentId,
            "duplicateId" to media.duplicateId,
            "mediaType" to media.mediaType,
            "originalPath" to media.originalPath.take(220),
            "storedUrl" to media.storedUrl.take(100_000),
            "mimeType" to media.mimeType,
            "sizeBytes" to media.sizeBytes,
            "caption" to media.caption.take(300),
            "importStatus" to media.importStatus,
            "originalCreatedAtEpochMs" to media.originalCreatedAtEpochMs,
            "importedAt" to FieldValue.serverTimestamp()
        )
        userDoc(ownerId).collection("imported_media").document(id).set(payload).await()
    }

    override suspend fun saveImportedConversation(ownerId: String, conversation: ImportedConversation) {
        val id = conversation.id.ifBlank { "conv_${conversation.duplicateId.take(28)}" }
        // Cap inline messages to 150 most recent entries per doc to stay safely well under 1 MiB Firestore doc limit
        val cappedMessages = conversation.messages.takeLast(150).map { msg ->
            hashMapOf(
                "senderName" to msg.senderName.take(80),
                "content" to msg.content.take(500),
                "timestampEpochMs" to msg.timestampEpochMs,
                "attachmentPaths" to msg.attachmentPaths.take(5),
                "attachmentTypes" to msg.attachmentTypes.take(5),
                "reactionSummary" to msg.reactionSummary.take(120),
                "unsentOrUnavailable" to msg.unsentOrUnavailable
            )
        }
        val payload = hashMapOf(
            "ownerId" to ownerId,
            "sourcePlatform" to "INSTAGRAM",
            "migrationJobId" to conversation.migrationJobId,
            "originalThreadId" to conversation.originalThreadId.take(160),
            "duplicateId" to conversation.duplicateId,
            "title" to conversation.title.take(120),
            "groupChat" to conversation.groupChat,
            "participantNames" to conversation.participantNames.take(30),
            "messageCount" to conversation.messageCount,
            "attachmentCount" to conversation.attachmentCount,
            "lastMessagePreview" to conversation.lastMessagePreview.take(240),
            "lastMessageTimestampEpochMs" to conversation.lastMessageTimestampEpochMs,
            "readOnlyArchive" to true,
            "messages" to cappedMessages,
            "importedAt" to FieldValue.serverTimestamp()
        )
        userDoc(ownerId).collection("imported_conversations").document(id).set(payload).await()
    }

    override suspend fun saveAuditLog(ownerId: String, log: MigrationAuditLog) {
        val id = log.id.ifBlank { "log_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}" }
        val payload = hashMapOf(
            "ownerId" to ownerId,
            "sourcePlatform" to "INSTAGRAM",
            "action" to log.action,
            "migrationJobId" to log.migrationJobId,
            "details" to log.details.take(320),
            "outcome" to log.outcome,
            "createdAt" to FieldValue.serverTimestamp()
        )
        userDoc(ownerId).collection("migration_audit_logs").document(id).set(payload).await()
    }

    override suspend fun importPostToVybes(
        author: UserProfile,
        mediaType: String,
        mediaUrl: String,
        mediaUrls: List<String>,
        caption: String,
        hashtags: List<String>,
        location: String,
        visibility: String,
        originalContentId: String,
        migrationJobId: String,
        duplicateId: String,
        originalCreatedAtEpochMs: Long
    ): String {
        val signedInUid = auth.currentUser?.uid
        require(signedInUid == null || signedInUid == author.userId) {
            "Unauthorized cross-account post import blocked."
        }
        val docId = "ig_post_${duplicateId.take(24)}"
        val safeVisibility = visibility.uppercase().takeIf { it in setOf("PRIVATE", "FOLLOWERS", "PUBLIC") } ?: "PRIVATE"
        val status = if (safeVisibility == "PRIVATE") "ARCHIVED" else "ACTIVE"
        val reviewed = safeVisibility != "PRIVATE"
        val safeType = when (mediaType.uppercase()) {
            "REEL" -> "REEL"
            "CAROUSEL" -> "CAROUSEL"
            "VIDEO" -> "REEL"
            else -> "PHOTO"
        }
        val payload = hashMapOf(
            "authorId" to author.userId,
            "authorUsername" to author.username.take(30).ifBlank { "vyber" },
            "authorDisplayName" to author.displayName.take(60).ifBlank { "VYBES Member" },
            "authorAvatarUrl" to author.avatarUrl.take(100_000),
            "authorVerified" to author.verified,
            "mediaType" to safeType,
            "mediaUrl" to mediaUrl.take(100_000),
            "mediaUrls" to mediaUrls.take(5).map { it.take(100_000) },
            "videoUrl" to "",
            "caption" to caption.take(1000),
            "hashtags" to hashtags.take(15),
            "location" to location.take(80),
            "trackTitle" to "",
            "trackArtist" to "",
            "trackAlbumArt" to "",
            "trackSpotifyUrl" to "",
            "likesCount" to 0L,
            "commentsCount" to 0L,
            "sharesCount" to 0L,
            "viewsCount" to 0L,
            "pinned" to false,
            "hideLikeCount" to false,
            "commentsDisabled" to false,
            "visibility" to safeVisibility,
            "status" to status,
            "sourcePlatform" to "INSTAGRAM",
            "originalContentId" to originalContentId.take(140),
            "migrationJobId" to migrationJobId,
            "duplicateId" to duplicateId,
            "originalCreatedAtEpochMs" to originalCreatedAtEpochMs.coerceAtLeast(0L),
            "visibilityReviewed" to reviewed,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("posts").document(docId).set(payload).await()
        return docId
    }

    override suspend fun importStoryToVybes(
        author: UserProfile,
        mediaUrl: String,
        mediaType: String,
        overlayText: String,
        originalContentId: String,
        migrationJobId: String,
        duplicateId: String,
        originalCreatedAtEpochMs: Long
    ): String {
        val signedInUid = auth.currentUser?.uid
        require(signedInUid == null || signedInUid == author.userId) {
            "Unauthorized cross-account story import blocked."
        }
        val docId = "ig_story_${duplicateId.take(24)}"
        val expiresAt = Timestamp(Date(System.currentTimeMillis() + 24 * 60 * 60 * 1000L))
        val payload = hashMapOf(
            "authorId" to author.userId,
            "authorUsername" to author.username.take(30).ifBlank { "vyber" },
            "authorAvatarUrl" to author.avatarUrl.take(100_000),
            "mediaUrl" to mediaUrl.take(100_000),
            "mediaType" to if (mediaType.uppercase() == "VIDEO") "VIDEO" else "PHOTO",
            "overlayText" to overlayText.take(240),
            "stickerTag" to "Instagram Archive",
            "trackTitle" to "",
            "trackArtist" to "",
            "trackAlbumArt" to "",
            "trackSpotifyUrl" to "",
            "visibility" to "FOLLOWERS",
            "status" to "ACTIVE",
            "viewerUids" to emptyList<String>(),
            "reactionsCount" to 0L,
            "expiresAt" to expiresAt,
            "sourcePlatform" to "INSTAGRAM",
            "originalContentId" to originalContentId.take(140),
            "migrationJobId" to migrationJobId,
            "duplicateId" to duplicateId,
            "originalCreatedAtEpochMs" to originalCreatedAtEpochMs.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("stories").document(docId).set(payload).await()
        return docId
    }

    override suspend fun importHighlightToVybes(
        author: UserProfile,
        title: String,
        coverUrl: String,
        caption: String,
        mediaUrls: List<String>,
        originalContentId: String,
        migrationJobId: String,
        duplicateId: String,
        originalCreatedAtEpochMs: Long
    ): String {
        val signedInUid = auth.currentUser?.uid
        require(signedInUid == null || signedInUid == author.userId) {
            "Unauthorized cross-account highlight import blocked."
        }
        val docId = "ig_hl_${duplicateId.take(24)}"
        val payload = hashMapOf(
            "ownerId" to author.userId,
            "ownerUsername" to author.username.take(30).ifBlank { "vyber" },
            "title" to title.take(40).ifBlank { "IG Highlight" },
            "coverUrl" to coverUrl.take(100_000),
            "caption" to caption.take(240),
            "trackTitle" to "",
            "trackArtist" to "",
            "trackSpotifyUrl" to "",
            "mediaUrls" to mediaUrls.take(5).map { it.take(100_000) },
            "sourcePlatform" to "INSTAGRAM",
            "originalContentId" to originalContentId.take(140),
            "migrationJobId" to migrationJobId,
            "duplicateId" to duplicateId,
            "originalCreatedAtEpochMs" to originalCreatedAtEpochMs.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("highlights").document(docId).set(payload).await()
        return docId
    }

    override suspend fun updateProfileFromInstagram(
        uid: String,
        username: String?,
        displayName: String?,
        bio: String?,
        website: String?,
        avatarUrl: String?
    ) {
        val signedInUid = auth.currentUser?.uid
        require(signedInUid == null || signedInUid == uid) {
            "Unauthorized cross-account profile update blocked."
        }
        val updates = hashMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
        username?.trim()?.lowercase()?.replace(Regex("[^a-z0-9_.]"), "")?.take(24)
            ?.takeIf { it.length >= 3 }
            ?.let { updates["username"] = it }
        displayName?.trim()?.takeIf { it.isNotBlank() }?.let { updates["displayName"] = it.take(60) }
        bio?.trim()?.takeIf { it.isNotBlank() }?.let { updates["bio"] = it.take(240) }
        sanitizeWebsiteUrl(website)?.let { updates["website"] = it }
        avatarUrl?.trim()?.takeIf { it.isNotBlank() }?.let { updates["avatarUrl"] = it.take(100_000) }
        if (updates.size > 1) {
            db.collection("profiles").document(uid).update(updates).await()
        }
    }

    /**
     * Allows a user to review a private imported Instagram post/reel and make it visible to FOLLOWERS or PUBLIC.
     */
    suspend fun updateImportedPostVisibility(postId: String, newVisibility: String): Result<Unit> = runCatching {
        val safeVis = newVisibility.uppercase().takeIf { it in setOf("PRIVATE", "FOLLOWERS", "PUBLIC") } ?: "PRIVATE"
        val newStatus = if (safeVis == "PRIVATE") "ARCHIVED" else "ACTIVE"
        db.collection("posts").document(postId).update(
            mapOf(
                "visibility" to safeVis,
                "status" to newStatus,
                "visibilityReviewed" to (safeVis != "PRIVATE"),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    /**
     * User-controlled complete deletion of all imported Instagram data (and optionally published posts/highlights).
     */
    suspend fun deleteAllImportedData(
        uid: String,
        includePublishedVybesContent: Boolean
    ): Result<Int> = runCatching {
        var deletedCount = 0
        val ownerSubcollections = listOf(
            "instagram_connections",
            "instagram_migrations",
            "migration_jobs",
            "migration_files",
            "migration_categories",
            "migration_records",
            "migration_errors",
            "imported_media",
            "imported_conversations"
        )
        for (col in ownerSubcollections) {
            val snap = userDoc(uid).collection(col).get().await()
            snap.documents.chunked(40).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc ->
                    batch.delete(doc.reference)
                    deletedCount++
                }
                batch.commit().await()
            }
        }
        if (includePublishedVybesContent) {
            val importedPosts = db.collection("posts")
                .whereEqualTo("authorId", uid)
                .whereEqualTo("sourcePlatform", "INSTAGRAM")
                .get().await()
            importedPosts.documents.chunked(40).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc ->
                    batch.delete(doc.reference)
                    deletedCount++
                }
                batch.commit().await()
            }
            val importedStories = db.collection("stories")
                .whereEqualTo("authorId", uid)
                .whereEqualTo("sourcePlatform", "INSTAGRAM")
                .get().await()
            importedStories.documents.chunked(40).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc ->
                    batch.delete(doc.reference)
                    deletedCount++
                }
                batch.commit().await()
            }
            val importedHighlights = db.collection("highlights")
                .whereEqualTo("ownerId", uid)
                .whereEqualTo("sourcePlatform", "INSTAGRAM")
                .get().await()
            importedHighlights.documents.chunked(40).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc ->
                    batch.delete(doc.reference)
                    deletedCount++
                }
                batch.commit().await()
            }
        }
        saveAuditLog(
            ownerId = uid,
            log = MigrationAuditLog(
                ownerId = uid,
                action = "DATA_DELETED",
                details = "User deleted $deletedCount imported Instagram records (includePublishedContent=$includePublishedVybesContent).",
                outcome = "SUCCESS"
            )
        )
        deletedCount
    }

    fun currentUid(): String? = auth.currentUser?.uid

    companion object {
        /**
         * Validates imported website URLs so javascript:, data:, or file: schemes can never enter a profile.
         */
        fun sanitizeWebsiteUrl(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isBlank() || trimmed.any { it.isISOControl() }) return null
            val lower = trimmed.lowercase()
            if (lower.startsWith("javascript:") || lower.startsWith("data:") ||
                lower.startsWith("file:") || lower.startsWith("vbscript:")
            ) {
                return null
            }
            val normalized = if (lower.startsWith("https://") || lower.startsWith("http://")) {
                trimmed
            } else if (trimmed.contains('.') && !trimmed.contains(' ') && !trimmed.contains(':')) {
                "https://$trimmed"
            } else {
                return null
            }
            val parsed = runCatching { java.net.URI(normalized) }.getOrNull() ?: return null
            if (parsed.rawUserInfo != null) return null
            val scheme = parsed.scheme?.lowercase() ?: return null
            if (scheme != "https" && scheme != "http") return null
            val host = parsed.host ?: return null
            if (!com.example.data.MediaUtils.isSafeExternalHost(host)) return null
            return normalized.take(160)
        }
    }
}
