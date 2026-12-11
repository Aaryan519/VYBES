package com.example.data.instagram

import com.example.data.model.DetectedCategorySummary
import com.example.data.model.ImportedMessageEntry
import com.example.data.model.InstagramCategoryType
import com.example.data.model.InstagramConnection
import com.example.data.model.MigrationArchivePreview
import com.example.data.model.MigrationError
import com.example.data.model.OwnershipVerificationResult
import com.example.data.model.OwnershipVerificationStatus
import com.example.data.model.ParsedInstagramArchive
import com.example.data.model.ParsedInstagramComment
import com.example.data.model.ParsedInstagramConversation
import com.example.data.model.ParsedInstagramLike
import com.example.data.model.ParsedInstagramMediaItem
import com.example.data.model.ParsedInstagramProfile
import com.example.data.model.ParsedInstagramSavedItem
import com.example.data.model.ParsedInstagramSocialEdge
import com.example.data.model.UnsupportedInstagramItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Official Meta / Instagram JSON Data Export parser supporting all 18 migration categories,
 * UTF-8 mojibake decoding, duplicate SHA-256 fingerprinting, ownership verification, and honest
 * reporting of missing or unsupported Instagram data.
 */
class InstagramExportParser {

    fun parseExtractedArchive(
        extraction: SecureExtractionResult,
        ownerId: String
    ): ParsedInstagramArchive {
        val rootDir = extraction.extractedRootDir
        val allFiles = rootDir.walkTopDown().filter { it.isFile }.toList()
        val relativeFileMap = allFiles.associateBy { file ->
            file.relativeTo(rootDir).path.replace('\\', '/')
        }
        val parseErrors = extraction.rejectedErrors.toMutableList()
        val unsupported = mutableListOf<UnsupportedInstagramItem>()

        var profile = ParsedInstagramProfile()
        val posts = mutableListOf<ParsedInstagramMediaItem>()
        val reels = mutableListOf<ParsedInstagramMediaItem>()
        val stories = mutableListOf<ParsedInstagramMediaItem>()
        val highlights = mutableListOf<ParsedInstagramMediaItem>()
        val followers = mutableListOf<ParsedInstagramSocialEdge>()
        val following = mutableListOf<ParsedInstagramSocialEdge>()
        val comments = mutableListOf<ParsedInstagramComment>()
        val likes = mutableListOf<ParsedInstagramLike>()
        val savedItems = mutableListOf<ParsedInstagramSavedItem>()
        val conversationsByThread = linkedMapOf<String, ParsedInstagramConversation>()

        val jsonFiles = relativeFileMap.entries
            .filter { it.key.lowercase(Locale.US).endsWith(".json") }
            .sortedBy { it.key }

        for ((relPath, file) in jsonFiles) {
            val lower = relPath.lowercase(Locale.US)
            val rawText = runCatching { file.readText(Charsets.UTF_8) }.getOrElse { err ->
                parseErrors.add(
                    parseError(ownerId, extraction.jobId, "PARSER", relPath, "FILE_READ_ERROR", err.message ?: "Unreadable JSON")
                )
                continue
            }

            try {
                when {
                    lower.endsWith("personal_information.json") -> {
                        profile = parsePersonalInfoJson(rawText, profile)
                    }
                    lower.endsWith("/profile.json") || lower == "profile.json" -> {
                        profile = parseLegacyProfileJson(rawText, profile, relativeFileMap)
                    }
                    lower.contains("professional_information") ||
                        lower.contains("business_information") ||
                        lower.contains("account_information.json") -> {
                        profile = parseAccountTypeInfoJson(rawText, profile)
                    }
                    lower.contains("profile_photos") -> {
                        profile = parseProfilePhotoJson(rawText, profile, relativeFileMap)
                    }
                    lower.endsWith("/media.json") || lower == "media.json" -> {
                        val legacy = parseLegacyMediaJson(rawText, relativeFileMap)
                        posts.addAll(legacy.first)
                        stories.addAll(legacy.second)
                        if (legacy.third.isNotBlank() && profile.profilePhotoRelativePath.isBlank()) {
                            profile = profile.copy(profilePhotoRelativePath = legacy.third)
                        }
                    }
                    lower.endsWith("/connections.json") || lower == "connections.json" -> {
                        val conn = parseLegacyConnectionsJson(rawText, profile)
                        followers.addAll(conn.first)
                        following.addAll(conn.second)
                        profile = conn.third
                    }
                    lower.endsWith("/messages.json") || lower == "messages.json" -> {
                        val legacyThreads = parseLegacyMessagesJson(rawText, relativeFileMap)
                        for (t in legacyThreads) {
                            conversationsByThread[t.originalThreadId] = t
                        }
                    }
                    lower.contains("close_friends") -> {
                        val count = countRelationshipEntries(rawText, listOf("relationships_close_friends"))
                        profile = profile.copy(closeFriendsCount = profile.closeFriendsCount + count)
                    }
                    lower.contains("blocked_profiles") || lower.contains("blocked_accounts") -> {
                        val count = countRelationshipEntries(rawText, listOf("relationships_blocked_users"))
                        profile = profile.copy(blockedCount = profile.blockedCount + count)
                    }
                    lower.contains("restricted_profiles") || lower.contains("restricted_accounts") -> {
                        val count = countRelationshipEntries(rawText, listOf("relationships_restricted_users"))
                        profile = profile.copy(restrictedCount = profile.restrictedCount + count)
                    }
                    lower.contains("pending_follow_requests") || lower.contains("follow_requests") -> {
                        val count = countRelationshipEntries(
                            rawText,
                            listOf("relationships_follow_requests_sent", "relationships_follow_requests_received", "relationships_permanent_follow_requests")
                        )
                        profile = profile.copy(pendingFollowRequestsCount = profile.pendingFollowRequestsCount + count)
                    }
                    lower.contains("reels.json") || lower.matches(Regex(".*reels_\\d+\\.json$")) -> {
                        reels.addAll(
                            parseMediaCollectionJson(
                                rawText = rawText,
                                category = InstagramCategoryType.REELS,
                                arrayKeyCandidates = listOf("ig_reels_media"),
                                relativeFileMap = relativeFileMap,
                                forceVideo = true
                            )
                        )
                    }
                    lower.contains("stories.json") || lower.matches(Regex(".*stories_\\d+\\.json$")) -> {
                        stories.addAll(
                            parseMediaCollectionJson(
                                rawText = rawText,
                                category = InstagramCategoryType.STORIES,
                                arrayKeyCandidates = listOf("ig_stories"),
                                relativeFileMap = relativeFileMap,
                                forceVideo = false
                            )
                        )
                    }
                    lower.contains("archived_posts") || lower.contains("highlights") -> {
                        highlights.addAll(
                            parseMediaCollectionJson(
                                rawText = rawText,
                                category = InstagramCategoryType.HIGHLIGHTS,
                                arrayKeyCandidates = listOf("ig_archived_post_media", "ig_highlights", "ig_stories"),
                                relativeFileMap = relativeFileMap,
                                forceVideo = false
                            )
                        )
                    }
                    lower.matches(Regex(".*posts(_\\d+)?\\.json$")) &&
                        !lower.contains("liked_posts") &&
                        !lower.contains("saved_posts") &&
                        !lower.contains("archived_posts") -> {
                        posts.addAll(
                            parseMediaCollectionJson(
                                rawText = rawText,
                                category = InstagramCategoryType.POSTS,
                                arrayKeyCandidates = listOf("ig_posts", "media"),
                                relativeFileMap = relativeFileMap,
                                forceVideo = false
                            )
                        )
                    }
                    lower.matches(Regex(".*followers(_\\d+)?\\.json$")) -> {
                        followers.addAll(parseSocialEdgesJson(rawText, isFollower = true))
                    }
                    lower.matches(Regex(".*following(_\\d+)?\\.json$")) -> {
                        following.addAll(parseSocialEdgesJson(rawText, isFollower = false))
                    }
                    lower.contains("comments") -> {
                        comments.addAll(parseCommentsJson(rawText))
                    }
                    lower.contains("liked_posts") || lower.contains("liked_comments") -> {
                        likes.addAll(parseLikesJson(rawText, isCommentLike = lower.contains("liked_comments")))
                    }
                    lower.contains("saved_posts") || lower.contains("saved_collections") -> {
                        savedItems.addAll(parseSavedJson(rawText))
                    }
                    lower.contains("messages/") && lower.matches(Regex(".*message_\\d+\\.json$")) -> {
                        val threadKey = relPath.substringBeforeLast('/')
                        val parsed = parseConversationShardJson(
                            rawText = rawText,
                            threadId = threadKey,
                            relativeFileMap = relativeFileMap
                        )
                        if (parsed != null) {
                            val existing = conversationsByThread[threadKey]
                            conversationsByThread[threadKey] = if (existing == null) {
                                parsed
                            } else {
                                existing.copy(
                                    messages = (existing.messages + parsed.messages)
                                        .sortedBy { it.timestampEpochMs },
                                    attachmentRelativePaths = (existing.attachmentRelativePaths + parsed.attachmentRelativePaths).distinct(),
                                    missingAttachmentPaths = (existing.missingAttachmentPaths + parsed.missingAttachmentPaths).distinct()
                                )
                            }
                        }
                    }
                    lower.contains("ads_and_topics") || lower.contains("logged_information") || lower.contains("login_and_account_creation") -> {
                        unsupported.add(
                            UnsupportedInstagramItem(
                                categoryLabel = "Instagram System / Ad Telemetry (${relPath.substringAfterLast('/')})",
                                reason = "Internal Meta telemetry and ad-targeting logs are excluded from VYBES social imports.",
                                count = 1
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                parseErrors.add(
                    parseError(
                        ownerId = ownerId,
                        jobId = extraction.jobId,
                        category = InstagramArchiveSecurityScanner.classifyRelativePath(lower),
                        filePath = relPath,
                        errorCode = "MALFORMED_JSON",
                        message = "Could not parse '$relPath': ${e.message ?: "invalid JSON syntax"}"
                    )
                )
            }
        }

        // Record missing media warnings honestly
        val allMediaItems = posts + reels + stories + highlights
        var missingStoryMedia = 0
        for (item in allMediaItems) {
            if (item.missingMediaPaths.isNotEmpty()) {
                if (item.category == InstagramCategoryType.STORIES) {
                    missingStoryMedia += item.missingMediaPaths.size
                }
                parseErrors.add(
                    MigrationError(
                        ownerId = ownerId,
                        migrationJobId = extraction.jobId,
                        categoryCode = item.category.code,
                        originalContentId = item.originalContentId,
                        filePath = item.missingMediaPaths.first(),
                        errorCode = "MISSING_MEDIA_FILE",
                        message = "Referenced media missing from ZIP export (${item.missingMediaPaths.size} file(s)): ${item.missingMediaPaths.first()}",
                        retryable = false
                    )
                )
            }
        }

        // Honest unsupported/unavailable Instagram data transparency
        if (extraction.htmlFilesSkippedCount > 0) {
            unsupported.add(
                UnsupportedInstagramItem(
                    categoryLabel = "Instagram HTML Export Pages (Safely Skipped)",
                    reason = "VYBES parses official JSON exports and skips HTML pages for security. Request JSON format in Instagram Accounts Center for full imports.",
                    count = extraction.htmlFilesSkippedCount
                )
            )
        }
        if (missingStoryMedia > 0 || stories.isEmpty()) {
            unsupported.add(
                UnsupportedInstagramItem(
                    categoryLabel = "Expired Instagram Stories",
                    reason = "Instagram does not include expired 24-hour stories whose media was not archived in your export ZIP.",
                    count = missingStoryMedia
                )
            )
        }
        unsupported.addAll(
            listOf(
                UnsupportedInstagramItem(
                    categoryLabel = "Instagram Live Feed Algorithm & Explore Ranking",
                    reason = "Proprietary Meta recommendation graphs cannot be exported or migrated.",
                    count = 0
                ),
                UnsupportedInstagramItem(
                    categoryLabel = "Real-Time Two-Way Instagram DM Sync",
                    reason = "Imported messages are stored strictly as a private, read-only historical archive inside your VYBES account.",
                    count = 0
                ),
                UnsupportedInstagramItem(
                    categoryLabel = "Other Users' Private Accounts & Automatic Follows",
                    reason = "VYBES never auto-follows accounts or accesses other users' private Instagram profiles.",
                    count = 0
                )
            )
        )

        return ParsedInstagramArchive(
            jobId = extraction.jobId,
            archiveFileName = extraction.archiveFileName,
            archiveSizeBytes = extraction.archiveSizeBytes,
            archiveSha256 = extraction.archiveSha256,
            extractedRootPath = rootDir.absolutePath,
            totalFilesScanned = extraction.inspectedFiles.size,
            inspectedFiles = extraction.inspectedFiles,
            profile = profile,
            posts = posts.distinctBy { it.duplicateId },
            reels = reels.distinctBy { it.duplicateId },
            stories = stories.distinctBy { it.duplicateId },
            highlights = highlights.distinctBy { it.duplicateId },
            followers = followers.distinctBy { it.duplicateId },
            following = following.distinctBy { it.duplicateId },
            comments = comments.distinctBy { it.duplicateId },
            likes = likes.distinctBy { it.duplicateId },
            savedItems = savedItems.distinctBy { it.duplicateId },
            conversations = conversationsByThread.values.toList(),
            parseErrors = parseErrors,
            unsupportedItems = unsupported
        )
    }

    /**
     * Combined Account Identification & Ownership Verification (Section 2):
     * Detects whether the ZIP export belongs to the same Instagram account connected via Meta OAuth.
     */
    fun verifyArchiveOwnership(
        connectedAccount: InstagramConnection?,
        archive: ParsedInstagramArchive
    ): OwnershipVerificationResult = verifyArchiveOwnershipByHandle(
        previousInstagramUsername = connectedAccount?.takeIf { it.status == "CONNECTED" }?.instagramUsername,
        archive = archive
    )

    fun verifyArchiveOwnershipByHandle(
        previousInstagramUsername: String?,
        archive: ParsedInstagramArchive
    ): OwnershipVerificationResult {
        val previousHandle = normalizeHandle(previousInstagramUsername.orEmpty())
        val exportHandle = normalizeHandle(archive.profile.username)

        if (previousHandle.isBlank()) {
            return OwnershipVerificationResult(
                status = OwnershipVerificationStatus.NO_CONNECTED_ACCOUNT,
                connectedUsername = "",
                exportUsername = exportHandle,
                message = if (exportHandle.isNotBlank()) {
                    "Instagram account @$exportHandle detected in your ZIP export. Confirm below that this is your account to start importing."
                } else {
                    "Instagram ZIP export analyzed. Confirm ownership below before starting the import."
                },
                allowForceOverride = true
            )
        }

        if (exportHandle.isBlank()) {
            return OwnershipVerificationResult(
                status = OwnershipVerificationStatus.MISMATCH_BLOCKED,
                connectedUsername = previousHandle,
                exportUsername = "",
                message = "Could not verify the username inside this ZIP against your previously imported account @$previousHandle. Confirm explicitly before combining archives.",
                allowForceOverride = true
            )
        }

        if (previousHandle == exportHandle) {
            return OwnershipVerificationResult(
                status = OwnershipVerificationStatus.VERIFIED_MATCH,
                connectedUsername = previousHandle,
                exportUsername = exportHandle,
                message = "Ownership verified: This export matches your Instagram account @$previousHandle. Any previously imported items will be skipped automatically.",
                allowForceOverride = false
            )
        }

        return OwnershipVerificationResult(
            status = OwnershipVerificationStatus.MISMATCH_BLOCKED,
            connectedUsername = previousHandle,
            exportUsername = exportHandle,
            message = "Different Instagram account detected: Previous import was @$previousHandle, while this ZIP belongs to @$exportHandle. Confirm explicitly if you own both accounts.",
            allowForceOverride = true
        )
    }

    fun buildPreview(
        archive: ParsedInstagramArchive,
        connectedAccount: InstagramConnection? = null,
        previousInstagramUsername: String? = null,
        securityWarnings: List<String> = emptyList()
    ): MigrationArchivePreview {
        val ownership = if (!previousInstagramUsername.isNullOrBlank()) {
            verifyArchiveOwnershipByHandle(previousInstagramUsername, archive)
        } else {
            verifyArchiveOwnership(connectedAccount, archive)
        }
        val photoCount = (archive.posts + archive.highlights).sumOf { item ->
            item.relativeMediaPaths.count { isPhotoPath(it) }
        }
        val videoCount = (archive.posts + archive.reels + archive.highlights).sumOf { item ->
            item.relativeMediaPaths.count { isVideoPath(it) }
        }
        val dmThreads = archive.conversations.filter { !it.groupChat }
        val groupThreads = archive.conversations.filter { it.groupChat }
        val attachmentCount = archive.conversations.sumOf { it.attachmentRelativePaths.size }
        val missingAttachments = archive.conversations.sumOf { it.missingAttachmentPaths.size }
        val hashtagCaptionCount = (archive.posts + archive.reels + archive.stories + archive.highlights)
            .count { it.caption.isNotBlank() || it.hashtags.isNotEmpty() }
        val metadataCount = (archive.posts + archive.reels + archive.stories + archive.highlights)
            .count { it.originalTimestampEpochMs > 0L || it.location.isNotBlank() || it.cameraMetadata.isNotBlank() }

        val categories = listOf(
            DetectedCategorySummary(
                category = InstagramCategoryType.PROFILE_INFO,
                detectedCount = if (archive.profile.username.isNotBlank() || archive.profile.displayName.isNotBlank() || archive.profile.bio.isNotBlank()) 1 else 0,
                previewNote = archive.profile.username.takeIf { it.isNotBlank() }?.let { "@$it" } ?: "No profile JSON found"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.PROFILE_PICTURE,
                detectedCount = if (archive.profile.profilePhotoRelativePath.isNotBlank()) 1 else 0,
                previewNote = if (archive.profile.profilePhotoRelativePath.isNotBlank()) "Profile photo file ready" else "Not included in export"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.POSTS,
                detectedCount = archive.posts.size,
                unavailableCount = archive.posts.count { it.relativeMediaPaths.isEmpty() && it.missingMediaPaths.isNotEmpty() },
                previewNote = "Defaults to Private Review before public publishing"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.PHOTOS,
                detectedCount = photoCount,
                previewNote = "Image files extracted from posts & archives"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.VIDEOS,
                detectedCount = videoCount,
                previewNote = "Video clips extracted from posts & reels"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.REELS,
                detectedCount = archive.reels.size,
                unavailableCount = archive.reels.count { it.relativeMediaPaths.isEmpty() && it.missingMediaPaths.isNotEmpty() },
                previewNote = "Short-form Reels with captions & hashtags"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.STORIES,
                detectedCount = archive.stories.count { it.relativeMediaPaths.isNotEmpty() },
                unavailableCount = archive.stories.count { it.relativeMediaPaths.isEmpty() },
                previewNote = "Only available exported stories (expired stories unavailable)"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.HIGHLIGHTS,
                detectedCount = archive.highlights.size,
                previewNote = "Archived showcase & highlights"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.FOLLOWERS,
                detectedCount = archive.followers.size,
                previewNote = "Matches VYBES users without auto-following"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.FOLLOWING,
                detectedCount = archive.following.size,
                previewNote = "Optional Follow or Invite on VYBES"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.COMMENTS,
                detectedCount = archive.comments.size,
                previewNote = "Private historical archive"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.LIKES,
                detectedCount = archive.likes.size,
                previewNote = "Private historical archive"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.SAVED_CONTENT,
                detectedCount = archive.savedItems.size,
                previewNote = "Bookmarked posts & collections"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.DIRECT_MESSAGES,
                detectedCount = dmThreads.size,
                previewNote = "${dmThreads.sumOf { it.messages.size }} messages • Private read-only archive"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.GROUP_CONVERSATIONS,
                detectedCount = groupThreads.size,
                previewNote = "${groupThreads.sumOf { it.messages.size }} group messages • Private read-only archive"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.MESSAGE_ATTACHMENTS,
                detectedCount = attachmentCount,
                unavailableCount = missingAttachments,
                previewNote = "Photos, videos & audio inside exported chats"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.HASHTAGS_CAPTIONS,
                detectedCount = hashtagCaptionCount,
                previewNote = "Preserves #hashtags and captions"
            ),
            DetectedCategorySummary(
                category = InstagramCategoryType.TIMESTAMPS_METADATA,
                detectedCount = metadataCount,
                previewNote = "Preserves original timestamps, locations & metadata"
            )
        )

        return MigrationArchivePreview(
            archive = archive,
            ownership = ownership,
            categories = categories,
            unsupportedItems = archive.unsupportedItems,
            securityWarnings = securityWarnings
        )
    }

    private fun parsePersonalInfoJson(
        rawText: String,
        current: ParsedInstagramProfile
    ): ParsedInstagramProfile {
        val root = JSONObject(rawText)
        val profileArr = root.optJSONArray("profile_user") ?: return current
        val first = profileArr.optJSONObject(0) ?: return current
        val mapData = first.optJSONObject("string_map_data") ?: return current

        val username = readLocalizedMapValue(mapData, listOf("Username", "Nombre de usuario", "Nom d'utilisateur", "Benutzername", "Nome utente", "Nome de usuário"))
        val name = readLocalizedMapValue(mapData, listOf("Name", "Nombre", "Nom", "Nome"))
        val bio = readLocalizedMapValue(mapData, listOf("Bio", "Biografía", "Biographie", "Biografia"))
        val website = readLocalizedMapValue(mapData, listOf("Website", "Sitio web", "Site web", "Webseite", "Sito web"))
        val email = readLocalizedMapValue(mapData, listOf("Email", "Correo electrónico", "Adresse e-mail", "E-Mail"))
        val phone = readLocalizedMapValue(mapData, listOf("Phone Number", "Número de teléfono", "Numéro de téléphone", "Telefonnummer"))
        val accountType = readLocalizedMapValue(mapData, listOf("Account Type", "Tipo de cuenta", "Type de compte")).uppercase(Locale.US)
        val createdRaw = mapData.optJSONObject("Date of Birth")?.opt("timestamp")
            ?: mapData.optJSONObject("Account Created")?.opt("timestamp")
            ?: mapData.optJSONObject("Date Joined")?.opt("value")
        val createdMs = parseFlexibleTimestamp(createdRaw)

        return current.copy(
            username = username.ifBlank { current.username },
            displayName = name.ifBlank { current.displayName },
            bio = bio.ifBlank { current.bio },
            website = website.ifBlank { current.website },
            emailMasked = maskEmail(email).ifBlank { current.emailMasked },
            phoneMasked = maskPhone(phone).ifBlank { current.phoneMasked },
            accountType = accountType.ifBlank { current.accountType.ifBlank { "PERSONAL" } },
            createdAtEpochMs = if (createdMs > 0L) createdMs else current.createdAtEpochMs
        )
    }

    private fun parseAccountTypeInfoJson(
        rawText: String,
        current: ParsedInstagramProfile
    ): ParsedInstagramProfile {
        val root = JSONObject(rawText)
        val arr = root.optJSONArray("profile_account_insights")
            ?: root.optJSONArray("profile_business")
            ?: root.optJSONArray("profile_professional")
            ?: root.optJSONArray("account_information")
        val mapData = arr?.optJSONObject(0)?.optJSONObject("string_map_data")
            ?: root.optJSONObject("string_map_data")
        val detectedType = when {
            mapData != null -> readLocalizedMapValue(mapData, listOf("Account Type", "Professional Account Type", "Category Type"))
            else -> root.optString("account_type").orEmpty()
        }.uppercase(Locale.US)
        val category = when {
            mapData != null -> readLocalizedMapValue(mapData, listOf("Category", "Business Category", "Categoría", "Catégorie"))
            else -> decodeInstagramMojibake(root.optString("category").orEmpty()).trim()
        }
        val inferredType = when {
            detectedType.contains("BUSINESS") -> "BUSINESS"
            detectedType.contains("CREATOR") -> "CREATOR"
            detectedType.contains("PERSONAL") -> "PERSONAL"
            root.has("profile_business") || category.isNotBlank() -> "BUSINESS"
            else -> current.accountType
        }
        return current.copy(
            accountType = inferredType.ifBlank { current.accountType },
            category = category.ifBlank { current.category }
        )
    }

    private fun parseLegacyProfileJson(
        rawText: String,
        current: ParsedInstagramProfile,
        relativeFileMap: Map<String, File>
    ): ParsedInstagramProfile {
        val root = JSONObject(rawText)
        val username = decodeInstagramMojibake(root.optString("username").orEmpty()).trim()
        val name = decodeInstagramMojibake(root.optString("name").orEmpty()).trim()
        val bio = decodeInstagramMojibake(root.optString("biography").orEmpty().ifBlank { root.optString("bio").orEmpty() }).trim()
        val website = decodeInstagramMojibake(root.optString("website").orEmpty()).trim()
        val email = decodeInstagramMojibake(root.optString("email").orEmpty()).trim()
        val phone = decodeInstagramMojibake(root.optString("phone_number").orEmpty()).trim()
        val joinedMs = parseFlexibleTimestamp(root.opt("date_joined"))
        val picUri = root.optString("profile_pic_url").trim().ifBlank { root.optString("profile_picture").trim() }
        val resolvedPic = if (picUri.isNotBlank()) resolveRelativeMediaPath(picUri, relativeFileMap) else ""
        val accountType = root.optString("account_type").uppercase(Locale.US)
            .ifBlank { if (root.optBoolean("is_business", false)) "BUSINESS" else current.accountType }

        return current.copy(
            username = username.ifBlank { current.username },
            displayName = name.ifBlank { current.displayName },
            bio = bio.ifBlank { current.bio },
            website = website.ifBlank { current.website },
            emailMasked = maskEmail(email).ifBlank { current.emailMasked },
            phoneMasked = maskPhone(phone).ifBlank { current.phoneMasked },
            accountType = accountType.ifBlank { "PERSONAL" },
            createdAtEpochMs = if (joinedMs > 0L) joinedMs else current.createdAtEpochMs,
            profilePhotoRelativePath = resolvedPic.ifBlank { current.profilePhotoRelativePath }
        )
    }

    private fun parseLegacyMediaJson(
        rawText: String,
        relativeFileMap: Map<String, File>
    ): Triple<List<ParsedInstagramMediaItem>, List<ParsedInstagramMediaItem>, String> {
        val root = JSONObject(rawText)
        val posts = mutableListOf<ParsedInstagramMediaItem>()
        val stories = mutableListOf<ParsedInstagramMediaItem>()
        var profilePhotoPath = ""

        fun parseBucket(key: String, category: InstagramCategoryType, forceVideo: Boolean): List<ParsedInstagramMediaItem> {
            val arr = root.optJSONArray(key) ?: return emptyList()
            val out = mutableListOf<ParsedInstagramMediaItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val caption = decodeInstagramMojibake(obj.optString("caption").orEmpty().ifBlank { obj.optString("title").orEmpty() }).trim()
                val ts = parseFlexibleTimestamp(obj.opt("taken_at") ?: obj.opt("creation_timestamp"))
                val rawPath = obj.optString("path").trim().ifBlank { obj.optString("uri").trim() }
                val location = decodeInstagramMojibake(obj.optString("location").orEmpty()).trim()
                val resolved = mutableListOf<String>()
                val missing = mutableListOf<String>()
                if (rawPath.isNotBlank()) {
                    val found = resolveRelativeMediaPath(rawPath, relativeFileMap)
                    if (found.isNotBlank()) resolved.add(found) else missing.add(rawPath)
                }
                if (resolved.isEmpty() && missing.isEmpty() && caption.isBlank()) continue
                val mediaType = when {
                    forceVideo || resolved.any { isVideoPath(it) } || missing.any { isVideoPath(it) } -> "VIDEO"
                    else -> "PHOTO"
                }
                val dupId = InstagramTokenVault.sha256Hex("${category.code}|$ts|${resolved.joinToString(",")}|${missing.joinToString(",")}|$caption").take(32)
                out.add(
                    ParsedInstagramMediaItem(
                        originalContentId = "${category.code.lowercase(Locale.US)}_${dupId.take(14)}",
                        duplicateId = dupId,
                        category = category,
                        mediaType = mediaType,
                        caption = caption,
                        hashtags = extractHashtags(caption),
                        location = location,
                        relativeMediaPaths = resolved,
                        missingMediaPaths = missing,
                        originalTimestampEpochMs = ts
                    )
                )
            }
            return out
        }

        posts.addAll(parseBucket("photos", InstagramCategoryType.POSTS, forceVideo = false))
        posts.addAll(parseBucket("videos", InstagramCategoryType.POSTS, forceVideo = true))
        stories.addAll(parseBucket("stories", InstagramCategoryType.STORIES, forceVideo = false))
        val profArr = root.optJSONArray("profile")
        if (profArr != null && profArr.length() > 0) {
            val rawPath = profArr.optJSONObject(0)?.optString("path").orEmpty().trim()
            if (rawPath.isNotBlank()) {
                profilePhotoPath = resolveRelativeMediaPath(rawPath, relativeFileMap)
            }
        }
        return Triple(posts, stories, profilePhotoPath)
    }

    private fun parseLegacyConnectionsJson(
        rawText: String,
        current: ParsedInstagramProfile
    ): Triple<List<ParsedInstagramSocialEdge>, List<ParsedInstagramSocialEdge>, ParsedInstagramProfile> {
        val root = JSONObject(rawText)
        fun readEdgeMap(obj: JSONObject?, isFollower: Boolean): List<ParsedInstagramSocialEdge> {
            if (obj == null) return emptyList()
            val out = mutableListOf<ParsedInstagramSocialEdge>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val rawUser = keys.next()
                val username = normalizeHandle(decodeInstagramMojibake(rawUser))
                if (username.isBlank()) continue
                val ts = parseFlexibleTimestamp(obj.opt(rawUser))
                val kind = if (isFollower) "FOLLOWER" else "FOLLOWING"
                out.add(
                    ParsedInstagramSocialEdge(
                        username = username,
                        profileHref = "https://www.instagram.com/$username",
                        timestampEpochMs = ts,
                        isFollower = isFollower,
                        duplicateId = InstagramTokenVault.sha256Hex("$kind|$username").take(32)
                    )
                )
            }
            return out
        }
        val followers = readEdgeMap(root.optJSONObject("followers"), isFollower = true)
        val following = readEdgeMap(root.optJSONObject("following"), isFollower = false)
        val updated = current.copy(
            closeFriendsCount = current.closeFriendsCount + (root.optJSONObject("close_friends")?.length() ?: 0),
            blockedCount = current.blockedCount + (root.optJSONObject("blocked_users")?.length() ?: 0),
            restrictedCount = current.restrictedCount + (root.optJSONObject("restricted_users")?.length() ?: 0),
            pendingFollowRequestsCount = current.pendingFollowRequestsCount + (root.optJSONObject("follow_requests_sent")?.length() ?: 0)
        )
        return Triple(followers, following, updated)
    }

    private fun parseLegacyMessagesJson(
        rawText: String,
        relativeFileMap: Map<String, File>
    ): List<ParsedInstagramConversation> {
        val trimmed = rawText.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        val arr = JSONArray(trimmed)
        val out = mutableListOf<ParsedInstagramConversation>()
        for (i in 0 until arr.length()) {
            val thread = arr.optJSONObject(i) ?: continue
            val participantsArr = thread.optJSONArray("participants") ?: continue
            val convArr = thread.optJSONArray("conversation") ?: continue
            val participants = (0 until participantsArr.length())
                .mapNotNull { idx -> decodeInstagramMojibake(participantsArr.optString(idx).orEmpty()).trim().takeIf { it.isNotBlank() } }
            val messages = mutableListOf<ImportedMessageEntry>()
            val foundAtts = mutableListOf<String>()
            val missingAtts = mutableListOf<String>()
            for (m in 0 until convArr.length()) {
                val msg = convArr.optJSONObject(m) ?: continue
                val sender = decodeInstagramMojibake(msg.optString("sender").orEmpty()).trim().ifBlank { "Participant" }
                val text = decodeInstagramMojibake(msg.optString("text").orEmpty()).trim()
                val ts = parseFlexibleTimestamp(msg.opt("created_at"))
                val mediaPath = msg.optString("media").trim()
                val msgAtts = mutableListOf<String>()
                val msgTypes = mutableListOf<String>()
                if (mediaPath.isNotBlank()) {
                    val resolved = resolveRelativeMediaPath(mediaPath, relativeFileMap)
                    if (resolved.isNotBlank()) {
                        msgAtts.add(resolved)
                        msgTypes.add(if (isVideoPath(resolved)) "VIDEO" else "PHOTO")
                        foundAtts.add(resolved)
                    } else {
                        missingAtts.add(mediaPath)
                    }
                }
                messages.add(
                    ImportedMessageEntry(
                        senderName = sender,
                        content = text.ifBlank { if (msgTypes.isNotEmpty()) "[Attached ${msgTypes.joinToString(", ")}]" else "[Message]" },
                        timestampEpochMs = ts,
                        attachmentPaths = msgAtts,
                        attachmentTypes = msgTypes
                    )
                )
            }
            val title = participants.joinToString(", ").ifBlank { "Instagram Thread #${i + 1}" }
            val threadId = "legacy_messages/thread_$i"
            val dupId = InstagramTokenVault.sha256Hex("THREAD|$threadId|$title|${participants.sorted().joinToString(",")}").take(32)
            out.add(
                ParsedInstagramConversation(
                    originalThreadId = threadId,
                    duplicateId = dupId,
                    title = title,
                    groupChat = participants.size > 2,
                    participantNames = participants,
                    messages = messages.sortedBy { it.timestampEpochMs },
                    attachmentRelativePaths = foundAtts.distinct(),
                    missingAttachmentPaths = missingAtts.distinct()
                )
            )
        }
        return out
    }

    private fun countRelationshipEntries(rawText: String, keyCandidates: List<String>): Int {
        val trimmed = rawText.trim()
        val arr = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val obj = JSONObject(trimmed)
            keyCandidates.firstNotNullOfOrNull { obj.optJSONArray(it) } ?: return 0
        }
        return arr.length()
    }

    private fun readLocalizedMapValue(mapData: JSONObject, keys: List<String>): String {
        for (k in keys) {
            val v = mapData.optJSONObject(k)?.optString("value").orEmpty()
            if (v.isNotBlank()) return decodeInstagramMojibake(v).trim()
        }
        return ""
    }

    private fun parseProfilePhotoJson(
        rawText: String,
        current: ParsedInstagramProfile,
        relativeFileMap: Map<String, File>
    ): ParsedInstagramProfile {
        val root = JSONObject(rawText)
        val arr = root.optJSONArray("ig_profile_picture") ?: return current
        val first = arr.optJSONObject(0) ?: return current
        val uri = first.optString("uri").trim()
        val resolved = resolveRelativeMediaPath(uri, relativeFileMap)
        val tsMs = parseFlexibleTimestamp(first.opt("creation_timestamp"))
        return current.copy(
            profilePhotoRelativePath = resolved.ifBlank { current.profilePhotoRelativePath },
            profilePhotoTimestampEpochMs = if (tsMs > 0L) tsMs else current.profilePhotoTimestampEpochMs
        )
    }

    private fun parseMediaCollectionJson(
        rawText: String,
        category: InstagramCategoryType,
        arrayKeyCandidates: List<String>,
        relativeFileMap: Map<String, File>,
        forceVideo: Boolean
    ): List<ParsedInstagramMediaItem> {
        val trimmed = rawText.trim()
        val entriesArray: JSONArray = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val obj = JSONObject(trimmed)
            arrayKeyCandidates.firstNotNullOfOrNull { obj.optJSONArray(it) } ?: return emptyList()
        }

        val items = mutableListOf<ParsedInstagramMediaItem>()
        for (i in 0 until entriesArray.length()) {
            val entry = entriesArray.optJSONObject(i) ?: continue
            val mediaArr = entry.optJSONArray("media")
            val topTitle = decodeInstagramMojibake(entry.optString("title").orEmpty()).trim()
            val topTs = parseFlexibleTimestamp(entry.opt("creation_timestamp") ?: entry.opt("taken_at"))

            val resolvedPaths = mutableListOf<String>()
            val missingPaths = mutableListOf<String>()
            var itemCaption = topTitle
            var itemTs = topTs
            var location = ""
            var cameraMeta = ""
            var audioTrack = ""
            val taggedUsers = mutableSetOf<String>()

            if (mediaArr != null && mediaArr.length() > 0) {
                for (m in 0 until mediaArr.length()) {
                    val mObj = mediaArr.optJSONObject(m) ?: continue
                    val uri = mObj.optString("uri").trim()
                    if (uri.isNotBlank()) {
                        val found = resolveRelativeMediaPath(uri, relativeFileMap)
                        if (found.isNotBlank()) resolvedPaths.add(found) else missingPaths.add(uri)
                    }
                    val subTitle = decodeInstagramMojibake(mObj.optString("title").orEmpty()).trim()
                    if (itemCaption.isBlank() && subTitle.isNotBlank()) itemCaption = subTitle
                    val subTs = parseFlexibleTimestamp(mObj.opt("creation_timestamp") ?: mObj.opt("taken_at"))
                    if (itemTs == 0L && subTs > 0L) itemTs = subTs
                    val meta = extractMediaMetadata(mObj)
                    if (location.isBlank() && meta.first.isNotBlank()) location = meta.first
                    if (cameraMeta.isBlank() && meta.second.isNotBlank()) cameraMeta = meta.second
                    if (audioTrack.isBlank()) audioTrack = extractAudioMetadata(mObj)
                    taggedUsers.addAll(extractTaggedUsers(mObj))
                }
            } else {
                val uri = entry.optString("uri").trim()
                if (uri.isNotBlank()) {
                    val found = resolveRelativeMediaPath(uri, relativeFileMap)
                    if (found.isNotBlank()) resolvedPaths.add(found) else missingPaths.add(uri)
                }
                val meta = extractMediaMetadata(entry)
                location = meta.first
                cameraMeta = meta.second
                audioTrack = extractAudioMetadata(entry)
                taggedUsers.addAll(extractTaggedUsers(entry))
            }

            if (resolvedPaths.isEmpty() && missingPaths.isEmpty() && itemCaption.isBlank()) continue

            val mediaType = when {
                forceVideo -> "VIDEO"
                resolvedPaths.size > 1 -> "CAROUSEL"
                resolvedPaths.any { isVideoPath(it) } || missingPaths.any { isVideoPath(it) } -> "VIDEO"
                else -> "PHOTO"
            }
            val hashtags = extractHashtags(itemCaption)
            val fingerprintSource = "${category.code}|$itemTs|${resolvedPaths.joinToString(",")}|${missingPaths.joinToString(",")}|$itemCaption"
            val duplicateId = InstagramTokenVault.sha256Hex(fingerprintSource).take(32)
            val originalContentId = "${category.code.lowercase(Locale.US)}_${duplicateId.take(14)}"

            items.add(
                ParsedInstagramMediaItem(
                    originalContentId = originalContentId,
                    duplicateId = duplicateId,
                    category = category,
                    mediaType = mediaType,
                    caption = itemCaption,
                    hashtags = hashtags,
                    location = location,
                    relativeMediaPaths = resolvedPaths,
                    missingMediaPaths = missingPaths,
                    originalTimestampEpochMs = itemTs,
                    cameraMetadata = cameraMeta,
                    audioTrack = audioTrack,
                    taggedUsers = taggedUsers.toList()
                )
            )
        }
        return items
    }

    private fun parseSocialEdgesJson(rawText: String, isFollower: Boolean): List<ParsedInstagramSocialEdge> {
        val trimmed = rawText.trim()
        val arr = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val obj = JSONObject(trimmed)
            obj.optJSONArray("relationships_following")
                ?: obj.optJSONArray("relationships_followers")
                ?: return emptyList()
        }
        val edges = mutableListOf<ParsedInstagramSocialEdge>()
        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            val listData = entry.optJSONArray("string_list_data") ?: continue
            for (j in 0 until listData.length()) {
                val item = listData.optJSONObject(j) ?: continue
                val username = normalizeHandle(decodeInstagramMojibake(item.optString("value").orEmpty()))
                if (username.isBlank()) continue
                val href = item.optString("href").trim()
                val ts = toEpochMs(item.optLong("timestamp", 0L))
                val kind = if (isFollower) "FOLLOWER" else "FOLLOWING"
                edges.add(
                    ParsedInstagramSocialEdge(
                        username = username,
                        profileHref = href,
                        timestampEpochMs = ts,
                        isFollower = isFollower,
                        duplicateId = InstagramTokenVault.sha256Hex("$kind|$username").take(32)
                    )
                )
            }
        }
        return edges
    }

    private fun parseCommentsJson(rawText: String): List<ParsedInstagramComment> {
        val trimmed = rawText.trim()
        val arr = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val obj = JSONObject(trimmed)
            obj.optJSONArray("comments_media_comments")
                ?: obj.optJSONArray("comments_reels_comments")
                ?: return emptyList()
        }
        val result = mutableListOf<ParsedInstagramComment>()
        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            val mapData = entry.optJSONObject("string_map_data") ?: continue
            val commentText = readLocalizedMapValue(mapData, listOf("Comment", "Comentario", "Commentaire", "Kommentar"))
            if (commentText.isBlank()) continue
            val targetOwner = readLocalizedMapValue(mapData, listOf("Media Owner", "Propietario del contenido multimedia", "Propriétaire du média"))
            val timeObj = mapData.optJSONObject("Time") ?: mapData.optJSONObject("Hora") ?: mapData.optJSONObject("Heure")
            val ts = parseFlexibleTimestamp(timeObj?.opt("timestamp") ?: timeObj?.opt("value"))
            val dupId = InstagramTokenVault.sha256Hex("COMMENT|$targetOwner|$ts|$commentText").take(32)
            result.add(
                ParsedInstagramComment(
                    originalContentId = "cmt_${dupId.take(14)}",
                    duplicateId = dupId,
                    targetAuthor = targetOwner,
                    text = commentText,
                    timestampEpochMs = ts
                )
            )
        }
        return result
    }

    private fun parseLikesJson(rawText: String, isCommentLike: Boolean): List<ParsedInstagramLike> {
        val root = JSONObject(rawText)
        val arr = root.optJSONArray("likes_media_likes")
            ?: root.optJSONArray("likes_comment_likes")
            ?: return emptyList()
        val result = mutableListOf<ParsedInstagramLike>()
        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            val title = decodeInstagramMojibake(entry.optString("title").orEmpty()).trim()
            val listData = entry.optJSONArray("string_list_data") ?: continue
            val first = listData.optJSONObject(0) ?: continue
            val href = first.optString("href").trim()
            val ts = toEpochMs(first.optLong("timestamp", 0L))
            val dupId = InstagramTokenVault.sha256Hex("LIKE|$isCommentLike|$title|$href|$ts").take(32)
            result.add(
                ParsedInstagramLike(
                    originalContentId = "like_${dupId.take(14)}",
                    duplicateId = dupId,
                    targetTitle = title.ifBlank { "Instagram Post" },
                    href = href,
                    timestampEpochMs = ts,
                    isCommentLike = isCommentLike
                )
            )
        }
        return result
    }

    private fun parseSavedJson(rawText: String): List<ParsedInstagramSavedItem> {
        val root = JSONObject(rawText)
        val arr = root.optJSONArray("saved_saved_media")
            ?: root.optJSONArray("saved_saved_collections")
            ?: return emptyList()
        val result = mutableListOf<ParsedInstagramSavedItem>()
        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            val title = decodeInstagramMojibake(entry.optString("title").orEmpty()).trim()
            val mapData = entry.optJSONObject("string_map_data")
            val savedOn = mapData?.optJSONObject("Saved on") ?: mapData?.optJSONObject("Added Time")
            val href = savedOn?.optString("href").orEmpty().trim()
            val ts = toEpochMs(savedOn?.optLong("timestamp", 0L) ?: 0L)
            val collectionName = decodeInstagramMojibake(
                mapData?.optJSONObject("Name")?.optString("value").orEmpty()
            ).trim().ifBlank { "Saved" }
            val dupId = InstagramTokenVault.sha256Hex("SAVED|$title|$collectionName|$href|$ts").take(32)
            result.add(
                ParsedInstagramSavedItem(
                    originalContentId = "saved_${dupId.take(14)}",
                    duplicateId = dupId,
                    title = title.ifBlank { collectionName },
                    collectionName = collectionName,
                    href = href,
                    timestampEpochMs = ts
                )
            )
        }
        return result
    }

    private fun parseConversationShardJson(
        rawText: String,
        threadId: String,
        relativeFileMap: Map<String, File>
    ): ParsedInstagramConversation? {
        val root = JSONObject(rawText)
        val participantsArr = root.optJSONArray("participants") ?: return null
        val messagesArr = root.optJSONArray("messages") ?: return null

        val participants = mutableListOf<String>()
        for (i in 0 until participantsArr.length()) {
            val name = decodeInstagramMojibake(participantsArr.optJSONObject(i)?.optString("name").orEmpty()).trim()
            if (name.isNotBlank()) participants.add(name)
        }
        val title = decodeInstagramMojibake(root.optString("title").orEmpty()).trim()
            .ifBlank { participants.joinToString(", ").ifBlank { "Instagram Conversation" } }
        val groupChat = participants.size > 2

        val messages = mutableListOf<ImportedMessageEntry>()
        val foundAttachments = mutableListOf<String>()
        val missingAttachments = mutableListOf<String>()

        for (i in 0 until messagesArr.length()) {
            val msg = messagesArr.optJSONObject(i) ?: continue
            val sender = decodeInstagramMojibake(msg.optString("sender_name").orEmpty()).trim().ifBlank { "Participant" }
            val content = decodeInstagramMojibake(msg.optString("content").orEmpty()).trim()
            val tsMs = msg.optLong("timestamp_ms", 0L).coerceAtLeast(0L)
            val unsent = msg.optBoolean("is_unsent", false)

            val msgAttachPaths = mutableListOf<String>()
            val msgAttachTypes = mutableListOf<String>()
            fun collectMediaArray(key: String, typeLabel: String) {
                val arr = msg.optJSONArray(key) ?: return
                for (a in 0 until arr.length()) {
                    val uri = arr.optJSONObject(a)?.optString("uri").orEmpty().trim()
                    if (uri.isBlank()) continue
                    val resolved = resolveRelativeMediaPath(uri, relativeFileMap)
                    if (resolved.isNotBlank()) {
                        msgAttachPaths.add(resolved)
                        msgAttachTypes.add(typeLabel)
                        foundAttachments.add(resolved)
                    } else {
                        missingAttachments.add(uri)
                    }
                }
            }
            collectMediaArray("photos", "PHOTO")
            collectMediaArray("videos", "VIDEO")
            collectMediaArray("audio_files", "AUDIO")

            val reactionsArr = msg.optJSONArray("reactions")
            val reactionSummary = if (reactionsArr != null && reactionsArr.length() > 0) {
                (0 until reactionsArr.length()).mapNotNull { rIdx ->
                    val r = reactionsArr.optJSONObject(rIdx) ?: return@mapNotNull null
                    val emoji = decodeInstagramMojibake(r.optString("reaction").orEmpty())
                    val actor = decodeInstagramMojibake(r.optString("actor").orEmpty())
                    if (emoji.isNotBlank()) "$emoji $actor".trim() else null
                }.joinToString(" · ")
            } else {
                ""
            }

            messages.add(
                ImportedMessageEntry(
                    senderName = sender,
                    content = when {
                        unsent -> "[Message was unsent on Instagram]"
                        content.isNotBlank() -> content
                        msgAttachTypes.isNotEmpty() -> "[Attached ${msgAttachTypes.joinToString(", ")}]"
                        else -> "[Unsupported Instagram message card]"
                    },
                    timestampEpochMs = tsMs,
                    attachmentPaths = msgAttachPaths,
                    attachmentTypes = msgAttachTypes,
                    reactionSummary = reactionSummary,
                    unsentOrUnavailable = unsent
                )
            )
        }

        val sortedMessages = messages.sortedBy { it.timestampEpochMs }
        val dupId = InstagramTokenVault.sha256Hex("THREAD|$threadId|$title|${participants.sorted().joinToString(",")}").take(32)
        return ParsedInstagramConversation(
            originalThreadId = threadId,
            duplicateId = dupId,
            title = title,
            groupChat = groupChat,
            participantNames = participants,
            messages = sortedMessages,
            attachmentRelativePaths = foundAttachments.distinct(),
            missingAttachmentPaths = missingAttachments.distinct()
        )
    }

    private fun extractMediaMetadata(obj: JSONObject): Pair<String, String> {
        val meta = obj.optJSONObject("media_metadata") ?: return "" to ""
        val photoMeta = meta.optJSONObject("photo_metadata") ?: meta.optJSONObject("video_metadata")
        val exifArr = photoMeta?.optJSONArray("exif_data")
        val firstExif = exifArr?.optJSONObject(0)
        val lat = firstExif?.optDouble("latitude", Double.NaN) ?: Double.NaN
        val lon = firstExif?.optDouble("longitude", Double.NaN) ?: Double.NaN
        val location = if (!lat.isNaN() && !lon.isNaN()) {
            "${"%.4f".format(Locale.US, lat)}, ${"%.4f".format(Locale.US, lon)}"
        } else {
            decodeInstagramMojibake(obj.optString("location").orEmpty()).trim()
        }
        val camera = listOfNotNull(
            firstExif?.optString("device_id")?.takeIf { it.isNotBlank() },
            firstExif?.optString("camera_position")?.takeIf { it.isNotBlank() },
            firstExif?.optString("date_time_original")?.takeIf { it.isNotBlank() }
        ).joinToString(" • ")
        return location to camera
    }

    private fun extractAudioMetadata(obj: JSONObject): String {
        val meta = obj.optJSONObject("media_metadata")
        val videoMeta = meta?.optJSONObject("video_metadata")
        val music = videoMeta?.optJSONObject("music_metadata")
            ?: obj.optJSONObject("music_metadata")
            ?: obj.optJSONObject("audio_metadata")
        if (music != null) {
            val title = decodeInstagramMojibake(music.optString("song_name").ifBlank { music.optString("title") }).trim()
            val artist = decodeInstagramMojibake(music.optString("artist_name").ifBlank { music.optString("artist") }).trim()
            if (title.isNotBlank() || artist.isNotBlank()) {
                return listOf(title, artist).filter { it.isNotBlank() }.joinToString(" — ")
            }
        }
        return decodeInstagramMojibake(obj.optString("audio_title").orEmpty()).trim()
    }

    private fun extractTaggedUsers(obj: JSONObject): List<String> {
        val out = mutableListOf<String>()
        val tagsArr = obj.optJSONArray("usertags") ?: obj.optJSONArray("tagged_users") ?: return out
        for (i in 0 until tagsArr.length()) {
            val el = tagsArr.opt(i)
            val handle = when (el) {
                is String -> normalizeHandle(decodeInstagramMojibake(el))
                is JSONObject -> normalizeHandle(
                    decodeInstagramMojibake(el.optString("username").ifBlank { el.optString("value") })
                )
                else -> ""
            }
            if (handle.isNotBlank()) out.add(handle)
        }
        return out
    }

    private fun resolveRelativeMediaPath(uri: String, relativeFileMap: Map<String, File>): String {
        val cleaned = uri.replace('\\', '/').trimStart('/')
        if (cleaned in relativeFileMap) return cleaned
        val fileName = cleaned.substringAfterLast('/')
        return relativeFileMap.keys.firstOrNull { key ->
            key.endsWith("/$cleaned", ignoreCase = true) ||
                (fileName.isNotBlank() && key.substringAfterLast('/').equals(fileName, ignoreCase = true))
        }.orEmpty()
    }

    private fun parseError(
        ownerId: String,
        jobId: String,
        category: String,
        filePath: String,
        errorCode: String,
        message: String
    ): MigrationError = MigrationError(
        ownerId = ownerId,
        migrationJobId = jobId,
        categoryCode = category,
        filePath = filePath,
        errorCode = errorCode,
        message = message,
        retryable = false
    )

    companion object {
        private val HASHTAG_REGEX = Regex("#([A-Za-z0-9_]{1,40})")

        /**
         * Meta/Instagram JSON exports encode UTF-8 strings as Latin-1 escape sequences
         * (e.g. "\u00f0\u009f\u0094\u00a5" for "🔥"). Safely repairs mojibake while preserving normal Unicode.
         */
        fun decodeInstagramMojibake(raw: String): String {
            if (raw.isEmpty()) return raw
            val hasHighLatin1Only = raw.all { it.code <= 0xFF } && raw.any { it.code >= 0xC0 }
            if (!hasHighLatin1Only) return raw
            return runCatching {
                val bytes = ByteArray(raw.length) { idx -> raw[idx].code.toByte() }
                val decoded = String(bytes, Charsets.UTF_8)
                if (decoded.contains('\uFFFD')) raw else decoded
            }.getOrDefault(raw)
        }

        fun extractHashtags(caption: String): List<String> =
            HASHTAG_REGEX.findAll(caption).map { it.groupValues[1].lowercase(Locale.US) }.distinct().take(15).toList()

        fun normalizeHandle(raw: String): String =
            raw.trim().removePrefix("@").lowercase(Locale.US)

        fun toEpochMs(rawTimestamp: Long): Long = when {
            rawTimestamp <= 0L -> 0L
            rawTimestamp < 10_000_000_000L -> rawTimestamp * 1000L
            else -> rawTimestamp
        }

        fun parseFlexibleTimestamp(raw: Any?): Long {
            if (raw == null || raw == JSONObject.NULL) return 0L
            if (raw is Number) return toEpochMs(raw.toLong())
            val text = raw.toString().trim()
            if (text.isEmpty()) return 0L
            text.toLongOrNull()?.let { return toEpochMs(it) }
            val normalized = text
                .replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
                .replace("Z", "+0000")
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSSZ",
                "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd"
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                        isLenient = false
                    }.parse(normalized)?.time
                }.getOrNull()
                if (parsed != null && parsed > 0L) return parsed
            }
            return 0L
        }

        fun isPhotoPath(path: String): Boolean {
            val ext = path.lowercase(Locale.US).substringAfterLast('.', "")
            return ext in setOf("jpg", "jpeg", "png", "webp", "gif")
        }

        fun isVideoPath(path: String): Boolean {
            val ext = path.lowercase(Locale.US).substringAfterLast('.', "")
            return ext in setOf("mp4", "mov", "m4v", "webm")
        }

        fun maskEmail(email: String): String {
            val at = email.indexOf('@')
            if (at <= 1) return ""
            return "${email.first()}***${email.substring(at)}"
        }

        fun maskPhone(phone: String): String {
            val digits = phone.filter { it.isDigit() }
            if (digits.length < 4) return ""
            return "***-***-${digits.takeLast(4)}"
        }
    }
}
