package com.example.data

import android.content.Context
import com.example.R
import com.example.data.model.AppControlConfig
import com.example.data.model.FollowEdge
import com.example.data.model.LikedPost
import com.example.data.model.ModerationReport
import com.example.data.model.PostComment
import com.example.data.model.ProfileVisit
import com.example.data.model.SavedPost
import com.example.data.model.TeamMember
import com.example.data.model.UserPrivateSettings
import com.example.data.model.UserProfile
import com.example.data.model.VybesPost
import com.example.data.model.VybesStory
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date

class VybesRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in with Google.")

    fun currentUserEmail(): String = auth.currentUser?.email.orEmpty()

    fun isAppOwner(): Boolean {
        val email = auth.currentUser?.email
        val emailVerified = auth.currentUser?.isEmailVerified == true
        return email.equals("imaryan315@gmail.com", ignoreCase = true) && emailVerified
    }

    suspend fun checkIsAdmin(uid: String): Boolean {
        if (isAppOwner()) return true
        return try {
            db.collection("admins").document(uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun getUserAdminRole(uid: String): String {
        if (isAppOwner()) return "OWNER"
        return try {
            val doc = db.collection("admins").document(uid).get().await()
            if (!doc.exists()) return "USER"
            doc.getString("role")?.uppercase().orEmpty().ifBlank { "MODERATOR" }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            "USER"
        }
    }

    suspend fun findUserProfileByIdentifier(identifier: String): UserProfile? {
        val clean = identifier.trim().removePrefix("@")
        if (clean.isBlank()) return null
        return try {
            val byUid = db.collection("profiles").document(clean).get().await()
            if (byUid.exists()) return byUid.toObject(UserProfile::class.java, estimate)
            val byUsername = db.collection("profiles")
                .whereEqualTo("username", clean.lowercase())
                .limit(1)
                .get()
                .await()
            byUsername.documents.firstOrNull()?.toObject(UserProfile::class.java, estimate)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    fun observeAppConfig(): Flow<AppControlConfig> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("app_config").document("global")
                .snapshots()
                .map { snap -> snap.toObject(AppControlConfig::class.java, estimate) ?: AppControlConfig() }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.GET, "app_config/global")
                    }
                    emit(AppControlConfig())
                }
        )
    }

    suspend fun adminUpdateAppConfig(config: AppControlConfig): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val ref = db.collection("app_config").document("global")
        return try {
            val payload = mapOf(
                "maintenanceMode" to config.maintenanceMode,
                "maintenanceMessage" to config.maintenanceMessage.trim().take(240),
                "announcementBanner" to config.announcementBanner.trim().take(240),
                "allowNewPosts" to config.allowNewPosts,
                "allowStories" to config.allowStories,
                "allowReels" to config.allowReels,
                "allowMessaging" to config.allowMessaging,
                "updatedBy" to (auth.currentUser?.email?.take(128) ?: uid),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    fun observeTeamMembersAdmin(): Flow<List<TeamMember>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("admins")
                .snapshots()
                .map { snap ->
                    snap.toObjects(TeamMember::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.LIST, "admins")
                    }
                    throw error
                }
        )
    }

    suspend fun ownerAddTeamMember(target: UserProfile, role: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val normalized = role.trim().uppercase()
        val cleanRole = if (normalized in setOf("ADMIN", "MODERATOR", "MUSIC_ADMIN", "MUSIC_EDITOR")) {
            normalized
        } else {
            "MODERATOR"
        }
        val ref = db.collection("admins").document(target.userId)
        val cleanUsername = target.username.take(30).ifBlank { "member" }
        val cleanDisplay = target.displayName.take(60).ifBlank { cleanUsername }
        return try {
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "username" to cleanUsername,
                        "displayName" to cleanDisplay,
                        "role" to cleanRole,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "userId" to target.userId,
                    "username" to cleanUsername,
                    "displayName" to cleanDisplay,
                    "role" to cleanRole,
                    "addedByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun ownerRemoveTeamMember(targetUid: String): Result<Unit> =
        try {
            requireUserId()
            db.collection("admins").document(targetUid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "admins/$targetUid")
            Result.failure(e)
        }

    fun observeAllPostsAdmin(): Flow<List<VybesPost>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("posts")
                .snapshots()
                .map { snap ->
                    snap.toObjects(VybesPost::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.LIST, "posts")
                    }
                    throw error
                }
        )
    }

    // --- PROFILES & PRIVATE SETTINGS ---

    fun observeMyProfile(uid: String): Flow<UserProfile?> =
        db.collection("profiles").document(uid)
            .snapshots()
            .map { it.toObject(UserProfile::class.java, estimate) }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(unwrapped, OperationType.GET, "profiles/$uid")
                }
                throw error
            }

    fun observePrivateSettings(uid: String): Flow<UserPrivateSettings?> =
        db.collection("users").document(uid).collection("private").document("settings")
            .snapshots()
            .map { it.toObject(UserPrivateSettings::class.java, estimate) }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(unwrapped, OperationType.GET, "users/$uid/private/settings")
                }
                throw error
            }

    fun observeDiscoverableProfiles(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("profiles")
                .whereEqualTo("suspended", false)
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, estimate)
                        .sortedByDescending { it.followersCount }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.LIST, "profiles")
                    }
                    throw error
                }
        )
    }

    fun observeAllProfilesAdmin(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("profiles")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.LIST, "profiles")
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserInitialized(
        username: String? = null,
        displayName: String? = null,
        bio: String = "",
        dateOfBirth: String = "",
        avatarUrl: String? = null,
        favoriteGenres: List<String> = emptyList(),
        onboardingCompleted: Boolean = false
    ): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = user.uid
        val profileRef = db.collection("profiles").document(uid)
        val settingsRef = db.collection("users").document(uid).collection("private").document("settings")
        return try {
            val existingProfile = profileRef.get().await()
            if (!existingProfile.exists()) {
                val rawHandle = (username ?: user.email?.substringBefore("@") ?: "vibe_${uid.take(6)}")
                    .lowercase()
                    .replace(Regex("[^a-z0-9_]"), "")
                    .take(24)
                val baseHandle = if (rawHandle.length >= 2) rawHandle else "vibe_${uid.take(6)}"
                val cleanDisplay = (displayName ?: user.displayName ?: "Vybes Creator").trim().take(60).ifBlank { "Vybes Creator" }
                val profilePayload = mapOf(
                    "userId" to uid,
                    "username" to baseHandle,
                    "displayName" to cleanDisplay,
                    "bio" to bio.trim().take(250),
                    "website" to "",
                    "avatarUrl" to (avatarUrl ?: user.photoUrl?.toString().orEmpty()).take(120000),
                    "coverUrl" to MediaUtils.PRESET_MUSIC_BANNER,
                    "verified" to false,
                    "accountPrivate" to false,
                    "suspended" to false,
                    "listeningVisibility" to "PUBLIC",
                    "onlineVisible" to true,
                    "followersCount" to 0L,
                    "followingCount" to 0L,
                    "postsCount" to 0L,
                    "spotifyConnected" to false,
                    "nowPlayingActive" to false,
                    "favoriteGenres" to favoriteGenres.take(10),
                    "favoriteTracks" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                profileRef.set(profilePayload).await()
            }

            val existingSettings = settingsRef.get().await()
            if (!existingSettings.exists()) {
                val settingsPayload = mapOf(
                    "userId" to uid,
                    "email" to user.email.orEmpty().take(160),
                    "dateOfBirth" to dateOfBirth.trim().take(32),
                    "gender" to "",
                    "blockedUids" to emptyList<String>(),
                    "restrictedUids" to emptyList<String>(),
                    "closeFriendUids" to emptyList<String>(),
                    "storyVisibility" to "PUBLIC",
                    "notifyLikes" to true,
                    "notifyComments" to true,
                    "notifyFollows" to true,
                    "notifyMessages" to true,
                    "notifyCommunities" to true,
                    "themeMode" to "DARK",
                    "language" to "English",
                    "onboardingCompleted" to onboardingCompleted,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                settingsRef.set(settingsPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "profiles/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        username: String,
        displayName: String,
        bio: String,
        website: String,
        avatarUrl: String?,
        coverUrl: String?,
        favoriteGenres: List<String>,
        accountPrivate: Boolean,
        listeningVisibility: String,
        onlineVisible: Boolean
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanHandle = username.trim().lowercase().replace(Regex("[^a-z0-9_.]"), "").take(30)
        if (cleanHandle.length < 2) return Result.failure(IllegalArgumentException("Username must be at least 2 characters."))
        val cleanName = displayName.trim().take(60)
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Display name is required."))

        return try {
            val updates = mutableMapOf<String, Any>(
                "username" to cleanHandle,
                "displayName" to cleanName,
                "bio" to bio.trim().take(250),
                "website" to website.trim().take(200),
                "favoriteGenres" to favoriteGenres.take(10),
                "accountPrivate" to accountPrivate,
                "listeningVisibility" to listeningVisibility.takeIf { it in listOf("PUBLIC", "FOLLOWERS", "PRIVATE") }.orEmpty().ifBlank { "PUBLIC" },
                "onlineVisible" to onlineVisible,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!avatarUrl.isNullOrBlank() && avatarUrl.length <= 120000) updates["avatarUrl"] = avatarUrl
            if (!coverUrl.isNullOrBlank() && coverUrl.length <= 120000) updates["coverUrl"] = coverUrl

            db.collection("profiles").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "profiles/$uid")
            Result.failure(e)
        }
    }

    suspend fun isUsernameAvailable(candidate: String, excludeUid: String): Boolean {
        val clean = candidate.trim().lowercase().replace(Regex("[^a-z0-9_.]"), "").take(30)
        if (clean.length < 3) return false
        return try {
            val snap = db.collection("profiles")
                .whereEqualTo("suspended", false)
                .whereEqualTo("username", clean)
                .get()
                .await()
            snap.documents.none { it.id != excludeUid }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun updateNowPlayingStatus(
        spotifyConnected: Boolean,
        title: String,
        artist: String,
        albumArt: String,
        spotifyUrl: String,
        active: Boolean,
        favoriteTracks: List<String>? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val updates = mutableMapOf<String, Any>(
                "spotifyConnected" to spotifyConnected,
                "nowPlayingTitle" to title.take(140),
                "nowPlayingArtist" to artist.take(140),
                "nowPlayingAlbumArt" to albumArt.take(1000),
                "nowPlayingSpotifyUrl" to spotifyUrl.take(400),
                "nowPlayingActive" to active,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (favoriteTracks != null) {
                updates["favoriteTracks"] = favoriteTracks.take(10)
            }
            db.collection("profiles").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "profiles/$uid")
            Result.failure(e)
        }
    }

    suspend fun updatePrivateSettings(updates: Map<String, Any>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val payload = updates.toMutableMap()
            payload["updatedAt"] = FieldValue.serverTimestamp()
            db.collection("users").document(uid).collection("private").document("settings")
                .update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/private/settings")
            Result.failure(e)
        }
    }

    // --- FOLLOWS, LIKES, SAVED ---

    fun observeMyFollowing(uid: String): Flow<List<FollowEdge>> =
        db.collection("users").document(uid).collection("follows")
            .snapshots()
            .map { it.toObjects(FollowEdge::class.java, estimate) }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "users/$uid/follows")
                throw error
            }

    fun observeMyLikedPostIds(uid: String): Flow<Set<String>> =
        db.collection("users").document(uid).collection("liked_posts")
            .snapshots()
            .map { snap -> snap.toObjects(LikedPost::class.java, estimate).map { it.postId }.toSet() }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "users/$uid/liked_posts")
                throw error
            }

    fun observeMySavedPosts(uid: String): Flow<List<SavedPost>> =
        db.collection("users").document(uid).collection("saved_posts")
            .snapshots()
            .map { snap ->
                snap.toObjects(SavedPost::class.java, estimate)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "users/$uid/saved_posts")
                throw error
            }

    suspend fun toggleFollow(myProfile: UserProfile, target: UserProfile, currentlyFollowing: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (uid == target.userId) return Result.failure(IllegalArgumentException("Cannot follow yourself."))
        val followRef = db.collection("users").document(uid).collection("follows").document(target.userId)
        val myRef = db.collection("profiles").document(uid)
        val targetRef = db.collection("profiles").document(target.userId)
        return try {
            if (currentlyFollowing) {
                followRef.delete().await()
                myRef.update(mapOf("followingCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp())).await()
                if (target.followersCount > 0) {
                    targetRef.update(mapOf("followersCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp())).await()
                }
            } else {
                followRef.set(
                    mapOf(
                        "userId" to uid,
                        "targetUserId" to target.userId,
                        "targetUsername" to target.username.take(30),
                        "targetDisplayName" to target.displayName.take(60),
                        "targetAvatarUrl" to target.avatarUrl.take(120000),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                myRef.update(mapOf("followingCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())).await()
                targetRef.update(mapOf("followersCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())).await()
                sendNotificationInternal(
                    recipientId = target.userId,
                    actor = myProfile,
                    type = "FOLLOW",
                    message = "@${myProfile.username} started following you",
                    targetId = uid
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/follows/${target.userId}")
            Result.failure(e)
        }
    }

    // --- POSTS, REELS & COMMENTS ---

    fun observeActivePosts(): Flow<List<VybesPost>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("posts")
                .whereEqualTo("status", "ACTIVE")
                .snapshots()
                .map { snap ->
                    snap.toObjects(VybesPost::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "posts")
                    throw error
                }
        )
    }

    fun observeMyArchivedPosts(uid: String): Flow<List<VybesPost>> =
        db.collection("posts")
            .whereEqualTo("authorId", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(VybesPost::class.java, estimate)
                    .filter { it.status == "ARCHIVED" }
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "posts")
                throw error
            }

    suspend fun updatePostAsAuthor(
        postId: String,
        caption: String? = null,
        location: String? = null,
        visibility: String? = null,
        pinned: Boolean? = null,
        hideLikeCount: Boolean? = null,
        commentsDisabled: Boolean? = null,
        status: String? = null
    ): Result<Unit> {
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (caption != null) {
                val cleanCaption = caption.trim().take(1000)
                updates["caption"] = cleanCaption
                updates["hashtags"] = Regex("#([A-Za-z0-9_]+)").findAll(cleanCaption)
                    .map { it.groupValues[1].lowercase() }
                    .distinct()
                    .take(15)
                    .toList()
            }
            if (location != null) updates["location"] = location.trim().take(100)
            if (visibility != null && visibility in listOf("PUBLIC", "FOLLOWERS")) updates["visibility"] = visibility
            if (pinned != null) updates["pinned"] = pinned
            if (hideLikeCount != null) updates["hideLikeCount"] = hideLikeCount
            if (commentsDisabled != null) updates["commentsDisabled"] = commentsDisabled
            if (status != null && status in listOf("ACTIVE", "ARCHIVED")) updates["status"] = status
            db.collection("posts").document(postId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "posts/$postId")
            Result.failure(e)
        }
    }

    suspend fun deletePost(postId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            db.collection("posts").document(postId).delete().await()
            runCatching {
                db.collection("profiles").document(uid)
                    .update(mapOf("postsCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "posts/$postId")
            Result.failure(e)
        }
    }

    suspend fun deleteComment(postId: String, commentId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("posts").document(postId).collection("comments").document(commentId).delete().await()
            runCatching {
                db.collection("posts").document(postId)
                    .update(mapOf("commentsCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "posts/$postId/comments/$commentId")
            Result.failure(e)
        }
    }

    suspend fun createPost(
        author: UserProfile,
        mediaType: String,
        mediaUrl: String,
        mediaUrls: List<String>,
        videoUrl: String,
        caption: String,
        location: String,
        trackTitle: String,
        trackArtist: String,
        trackAlbumArt: String,
        trackSpotifyUrl: String,
        visibility: String
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("posts").document()
        val parsedTags = Regex("#([A-Za-z0-9_]+)").findAll(caption).map { it.groupValues[1].lowercase() }.distinct().take(15).toList()
        return try {
            val payload = mapOf(
                "authorId" to uid,
                "authorUsername" to author.username.take(30),
                "authorDisplayName" to author.displayName.take(60),
                "authorAvatarUrl" to author.avatarUrl.take(120000).ifBlank { null },
                "authorVerified" to author.verified,
                "mediaType" to mediaType.takeIf { it in listOf("PHOTO", "CAROUSEL", "REEL", "MUSIC_POST", "PLAYLIST_POST") }.orEmpty().ifBlank { "PHOTO" },
                "mediaUrl" to mediaUrl.take(120000).ifBlank { null },
                "mediaUrls" to mediaUrls.take(5).ifEmpty { null },
                "videoUrl" to videoUrl.take(1000).ifBlank { null },
                "caption" to caption.trim().take(1000),
                "hashtags" to parsedTags.ifEmpty { null },
                "location" to location.trim().take(100).ifBlank { null },
                "trackTitle" to trackTitle.trim().take(140).ifBlank { null },
                "trackArtist" to trackArtist.trim().take(140).ifBlank { null },
                "trackAlbumArt" to trackAlbumArt.trim().take(1000).ifBlank { null },
                "trackSpotifyUrl" to trackSpotifyUrl.trim().take(400).ifBlank { null },
                "likesCount" to 0L,
                "commentsCount" to 0L,
                "sharesCount" to 0L,
                "viewsCount" to 0L,
                "visibility" to visibility.takeIf { it in listOf("PUBLIC", "FOLLOWERS") }.orEmpty().ifBlank { "PUBLIC" },
                "status" to "ACTIVE",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            db.collection("profiles").document(uid)
                .update(mapOf("postsCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun toggleLikePost(myProfile: UserProfile, post: VybesPost, currentlyLiked: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val likeRef = db.collection("users").document(uid).collection("liked_posts").document(post.id)
        val postRef = db.collection("posts").document(post.id)
        return try {
            if (currentlyLiked) {
                likeRef.delete().await()
                if (post.likesCount > 0) {
                    postRef.update(mapOf("likesCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp())).await()
                }
            } else {
                likeRef.set(mapOf("userId" to uid, "postId" to post.id, "createdAt" to FieldValue.serverTimestamp())).await()
                postRef.update(mapOf("likesCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())).await()
                if (post.authorId != uid) {
                    sendNotificationInternal(
                        recipientId = post.authorId,
                        actor = myProfile,
                        type = "LIKE",
                        message = "@${myProfile.username} liked your ${if (post.mediaType == "REEL") "reel" else "post"}",
                        targetId = post.id
                    )
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, postRef.path)
            Result.failure(e)
        }
    }

    suspend fun toggleBookmarkPost(post: VybesPost, currentlySaved: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val saveRef = db.collection("users").document(uid).collection("saved_posts").document(post.id)
        return try {
            if (currentlySaved) {
                saveRef.delete().await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "postId" to post.id,
                    "authorUsername" to post.authorUsername.take(30),
                    "mediaUrl" to post.mediaUrl.take(120000).ifBlank { null },
                    "caption" to post.caption.take(500).ifBlank { null },
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                saveRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, saveRef.path)
            Result.failure(e)
        }
    }

    suspend fun incrementPostShare(postId: String): Result<Unit> {
        val postRef = db.collection("posts").document(postId)
        return try {
            requireUserId()
            postRef.update(mapOf("sharesCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, postRef.path)
            Result.failure(e)
        }
    }

    suspend fun incrementPostView(postId: String): Result<Unit> {
        val postRef = db.collection("posts").document(postId)
        return try {
            requireUserId()
            postRef.update(mapOf("viewsCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp())).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- PROFILE VISITS (INSTAGRAM ACTIVITY INSIGHTS) ---

    fun observeMyProfileVisits(uid: String): Flow<List<ProfileVisit>> =
        db.collection("users").document(uid).collection("profile_visits")
            .snapshots()
            .map { snap ->
                snap.toObjects(ProfileVisit::class.java, estimate)
                    .sortedByDescending { it.lastVisitedAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(unwrapped, OperationType.LIST, "users/$uid/profile_visits")
                }
                throw error
            }

    suspend fun recordProfileVisit(targetUserId: String, visitor: UserProfile): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (targetUserId.isBlank() || targetUserId == uid) return Result.success(Unit)
        val ref = db.collection("users").document(targetUserId).collection("profile_visits").document(uid)
        return try {
            val cleanUser = visitor.username.take(30).ifBlank { "user" }
            val cleanDisplay = visitor.displayName.take(60).ifBlank { cleanUser }
            val existing = runCatching { ref.get().await() }.getOrNull()
            if (existing != null && existing.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "visitorUsername" to cleanUser,
                    "visitorDisplayName" to cleanDisplay,
                    "visitorAvatarUrl" to visitor.avatarUrl.take(120000),
                    "visitCount" to FieldValue.increment(1L),
                    "lastVisitedAt" to FieldValue.serverTimestamp()
                )
                ref.update(updates).await()
            } else {
                val payload = mapOf(
                    "targetUserId" to targetUserId,
                    "visitorId" to uid,
                    "visitorUsername" to cleanUser,
                    "visitorDisplayName" to cleanDisplay,
                    "visitorAvatarUrl" to visitor.avatarUrl.take(120000).ifBlank { null },
                    "visitCount" to 1L,
                    "firstVisitedAt" to FieldValue.serverTimestamp(),
                    "lastVisitedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
            }
            sendNotificationInternal(
                recipientId = targetUserId,
                actor = visitor,
                type = "PROFILE_VISIT",
                message = "@$cleanUser visited your profile",
                targetId = uid
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteProfileVisit(visitorId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            db.collection("users").document(uid).collection("profile_visits").document(visitorId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/profile_visits/$visitorId")
            Result.failure(e)
        }
    }

    fun observeComments(postId: String): Flow<List<PostComment>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("posts").document(postId).collection("comments")
                .whereEqualTo("postId", postId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PostComment::class.java, estimate)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "posts/$postId/comments")
                    throw error
                }
        )
    }

    suspend fun addComment(myProfile: UserProfile, post: VybesPost, text: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanText = text.trim().take(500)
        if (cleanText.isBlank()) return Result.failure(IllegalArgumentException("Comment cannot be empty."))
        val commentRef = db.collection("posts").document(post.id).collection("comments").document()
        return try {
            val payload = mapOf(
                "postId" to post.id,
                "authorId" to uid,
                "authorUsername" to myProfile.username.take(30),
                "authorAvatarUrl" to myProfile.avatarUrl.take(120000).ifBlank { null },
                "text" to cleanText,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            commentRef.set(payload).await()
            db.collection("posts").document(post.id)
                .update(mapOf("commentsCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            if (post.authorId != uid) {
                sendNotificationInternal(
                    recipientId = post.authorId,
                    actor = myProfile,
                    type = "COMMENT",
                    message = "@${myProfile.username} commented: \"${cleanText.take(60)}\"",
                    targetId = post.id
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, commentRef.path)
            Result.failure(e)
        }
    }

    // --- 24-HOUR STORIES ---

    fun observeActiveStories(): Flow<List<VybesStory>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("stories")
                .whereEqualTo("status", "ACTIVE")
                .snapshots()
                .map { snap ->
                    val nowMillis = System.currentTimeMillis()
                    snap.toObjects(VybesStory::class.java, estimate)
                        .filter { (it.expiresAt?.toDate()?.time ?: Long.MAX_VALUE) > nowMillis }
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "stories")
                    throw error
                }
        )
    }

    suspend fun createStory(
        author: UserProfile,
        mediaUrl: String,
        mediaType: String,
        overlayText: String,
        stickerTag: String,
        trackTitle: String,
        trackArtist: String,
        trackAlbumArt: String,
        trackSpotifyUrl: String,
        visibility: String
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val docRef = db.collection("stories").document()
        val expiresAt = Timestamp(Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L))
        return try {
            val payload = mapOf(
                "authorId" to uid,
                "authorUsername" to author.username.take(30),
                "authorAvatarUrl" to author.avatarUrl.take(120000).ifBlank { null },
                "mediaUrl" to mediaUrl.take(120000).ifBlank { null },
                "mediaType" to mediaType.takeIf { it in listOf("PHOTO", "VIDEO", "TEXT") }.orEmpty().ifBlank { "PHOTO" },
                "overlayText" to overlayText.trim().take(240).ifBlank { null },
                "stickerTag" to stickerTag.trim().take(60).ifBlank { null },
                "trackTitle" to trackTitle.trim().take(140).ifBlank { null },
                "trackArtist" to trackArtist.trim().take(140).ifBlank { null },
                "trackAlbumArt" to trackAlbumArt.trim().take(1000).ifBlank { null },
                "trackSpotifyUrl" to trackSpotifyUrl.trim().take(400).ifBlank { null },
                "visibility" to visibility.takeIf { it in listOf("PUBLIC", "FOLLOWERS", "CLOSE_FRIENDS") }.orEmpty().ifBlank { "PUBLIC" },
                "status" to "ACTIVE",
                "viewerUids" to emptyList<String>(),
                "reactionsCount" to 0L,
                "expiresAt" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun markStoryViewed(story: VybesStory): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (story.viewerUids.contains(uid) || story.viewerUids.size >= 50) return Result.success(Unit)
        return try {
            val updatedViewers = (story.viewerUids + uid).distinct().take(50)
            db.collection("stories").document(story.id)
                .update(mapOf("viewerUids" to updatedViewers, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "stories/${story.id}")
            Result.failure(e)
        }
    }

    suspend fun reactToStory(myProfile: UserProfile, story: VybesStory, reactionEmoji: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            db.collection("stories").document(story.id)
                .update(mapOf("reactionsCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            if (story.authorId != uid) {
                sendNotificationInternal(
                    recipientId = story.authorId,
                    actor = myProfile,
                    type = "STORY_REPLY",
                    message = "@${myProfile.username} reacted $reactionEmoji to your story",
                    targetId = story.id
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "stories/${story.id}")
            Result.failure(e)
        }
    }

    suspend fun deleteStory(storyId: String): Result<Unit> =
        try {
            requireUserId()
            db.collection("stories").document(storyId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "stories/$storyId")
            Result.failure(e)
        }

    // --- REPORTS & ADMIN MODERATION ---

    suspend fun submitReport(
        myProfile: UserProfile,
        targetType: String,
        targetId: String,
        targetLabel: String,
        reason: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanReason = reason.trim().take(400)
        if (cleanReason.length < 3) return Result.failure(IllegalArgumentException("Please enter a brief reason (3+ chars)."))
        val ref = db.collection("reports").document()
        return try {
            ref.set(
                mapOf(
                    "reporterId" to uid,
                    "reporterUsername" to myProfile.username.take(30),
                    "targetType" to targetType.takeIf { it in listOf("POST", "REEL", "USER", "COMMUNITY") }.orEmpty().ifBlank { "POST" },
                    "targetId" to targetId,
                    "targetLabel" to targetLabel.trim().take(120).ifBlank { targetId },
                    "reason" to cleanReason,
                    "status" to "OPEN",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    fun observeReportsAdmin(): Flow<List<ModerationReport>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("reports")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ModerationReport::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "reports")
                    throw error
                }
        )
    }

    suspend fun adminSetUserModeration(userId: String, verified: Boolean, suspended: Boolean): Result<Unit> =
        try {
            requireUserId()
            db.collection("profiles").document(userId)
                .update(mapOf("verified" to verified, "suspended" to suspended, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "profiles/$userId")
            Result.failure(e)
        }

    suspend fun adminModeratePost(postId: String, status: String): Result<Unit> =
        try {
            requireUserId()
            db.collection("posts").document(postId)
                .update(mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "posts/$postId")
            Result.failure(e)
        }

    suspend fun adminResolveReport(reportId: String, status: String): Result<Unit> =
        try {
            requireUserId()
            db.collection("reports").document(reportId)
                .update(mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "reports/$reportId")
            Result.failure(e)
        }

    suspend fun deleteMyAccountData(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val userSubcollections = listOf(
                "saved_posts",
                "liked_posts",
                "follows",
                "liked_songs",
                "music_history",
                "profile_visits"
            )
            for (sub in userSubcollections) {
                runCatching {
                    val docs = db.collection("users").document(uid).collection(sub).get().await().documents
                    for (doc in docs) {
                        doc.reference.delete().await()
                    }
                }
            }
            runCatching { db.collection("notes").document(uid).delete().await() }
            runCatching {
                val myPosts = db.collection("posts").whereEqualTo("authorId", uid).get().await().documents
                for (doc in myPosts) doc.reference.delete().await()
            }
            runCatching {
                val myStories = db.collection("stories").whereEqualTo("authorId", uid).get().await().documents
                for (doc in myStories) doc.reference.delete().await()
            }
            runCatching {
                val myHighlights = db.collection("highlights").whereEqualTo("ownerId", uid).get().await().documents
                for (doc in myHighlights) doc.reference.delete().await()
            }
            db.collection("users").document(uid).collection("private").document("settings").delete().await()
            db.collection("profiles").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "profiles/$uid")
            Result.failure(e)
        }
    }

    internal suspend fun sendNotificationInternal(
        recipientId: String,
        actor: UserProfile,
        type: String,
        message: String,
        targetId: String
    ) {
        if (recipientId.isBlank() || recipientId == actor.userId) return
        val ref = db.collection("notifications").document()
        runCatching {
            val payload = mapOf(
                "recipientId" to recipientId,
                "actorId" to actor.userId,
                "actorUsername" to actor.username.take(30),
                "actorAvatarUrl" to actor.avatarUrl.take(120000).ifBlank { null },
                "type" to type,
                "message" to message.take(240),
                "targetId" to targetId.take(128).ifBlank { null },
                "read" to false,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
        }
    }
}
