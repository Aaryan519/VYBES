package com.example.data

import android.content.Context
import com.example.R
import com.example.data.model.CallSession
import com.example.data.model.CommunityDiscussion
import com.example.data.model.Conversation
import com.example.data.model.DirectMessage
import com.example.data.model.ListeningRoom
import com.example.data.model.MusicCommunity
import com.example.data.model.NotificationItem
import com.example.data.model.RoomMessage
import com.example.data.model.SavedMusicTrack
import com.example.data.model.StoryHighlight
import com.example.data.model.UserNote
import com.example.data.model.UserProfile
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import java.util.Date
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

class VybesSocialRepository(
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

    // --- PLAYLISTS ---

    fun observePublicPlaylists(): Flow<List<VybesPlaylist>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("playlists")
                .whereEqualTo("visibility", "PUBLIC")
                .snapshots()
                .map { snap ->
                    snap.toObjects(VybesPlaylist::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "playlists")
                    throw error
                }
        )
    }

    suspend fun createPlaylist(
        owner: UserProfile,
        title: String,
        description: String,
        genre: String,
        spotifyUrl: String,
        coverUrl: String,
        collaborative: Boolean,
        tracks: List<String>
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isBlank()) return Result.failure(IllegalArgumentException("Playlist title is required."))
        val ref = db.collection("playlists").document()
        return try {
            val payload = mapOf(
                "ownerId" to uid,
                "ownerUsername" to owner.username.take(30),
                "title" to cleanTitle,
                "description" to description.trim().take(300).ifBlank { null },
                "coverUrl" to coverUrl.take(120000).ifBlank { null },
                "spotifyUrl" to spotifyUrl.trim().take(400).ifBlank { null },
                "genre" to genre.trim().take(40).ifBlank { "Pop" },
                "collaborative" to collaborative,
                "tracks" to tracks.map { it.trim() }.filter { it.isNotBlank() }.take(25),
                "visibility" to "PUBLIC",
                "likesCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun addTrackToCollaborativePlaylist(playlist: VybesPlaylist, trackLabel: String): Result<Unit> {
        val clean = trackLabel.trim()
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Track name is required."))
        if (playlist.tracks.size >= 25) return Result.failure(IllegalStateException("Playlist reached the 25-track limit."))
        return try {
            requireUserId()
            val updated = (playlist.tracks + clean).distinct().take(25)
            db.collection("playlists").document(playlist.id)
                .update(mapOf("tracks" to updated, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "playlists/${playlist.id}")
            Result.failure(e)
        }
    }

    // --- MUSIC COMMUNITIES ---

    fun observeCommunities(): Flow<List<MusicCommunity>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("communities")
                .whereEqualTo("status", "ACTIVE")
                .snapshots()
                .map { snap ->
                    snap.toObjects(MusicCommunity::class.java, estimate)
                        .sortedByDescending { it.memberCount }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "communities")
                    throw error
                }
        )
    }

    suspend fun createCommunity(
        creator: UserProfile,
        name: String,
        genre: String,
        description: String,
        coverUrl: String,
        featuredPlaylistUrl: String
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanName = name.trim().take(80)
        val cleanGenre = genre.trim().take(40)
        val cleanDesc = description.trim().take(400)
        if (cleanName.length < 2 || cleanGenre.length < 2 || cleanDesc.length < 2) {
            return Result.failure(IllegalArgumentException("Name, genre, and description are required."))
        }
        val ref = db.collection("communities").document()
        return try {
            val payload = mapOf(
                "creatorId" to uid,
                "creatorUsername" to creator.username.take(30),
                "name" to cleanName,
                "genre" to cleanGenre,
                "description" to cleanDesc,
                "coverUrl" to coverUrl.take(120000).ifBlank { null },
                "featuredPlaylistUrl" to featuredPlaylistUrl.trim().take(400).ifBlank { null },
                "memberCount" to 1L,
                "memberUids" to listOf(uid),
                "status" to "ACTIVE",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun toggleJoinCommunity(community: MusicCommunity): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val joined = community.memberUids.contains(uid)
        val updatedMembers = if (joined) {
            community.memberUids.filterNot { it == uid }
        } else {
            (community.memberUids + uid).distinct().take(100)
        }
        val updatedCount = updatedMembers.size.toLong()
        return try {
            db.collection("communities").document(community.id)
                .update(
                    mapOf(
                        "memberUids" to updatedMembers,
                        "memberCount" to updatedCount,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "communities/${community.id}")
            Result.failure(e)
        }
    }

    suspend fun adminArchiveCommunity(communityId: String, status: String): Result<Unit> =
        try {
            requireUserId()
            db.collection("communities").document(communityId)
                .update(mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "communities/$communityId")
            Result.failure(e)
        }

    fun observeCommunityDiscussions(communityId: String): Flow<List<CommunityDiscussion>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("communities").document(communityId).collection("discussions")
                .whereEqualTo("communityId", communityId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CommunityDiscussion::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.LIST, "communities/$communityId/discussions")
                    }
                    throw error
                }
        )
    }

    suspend fun addCommunityDiscussion(
        communityId: String,
        author: UserProfile,
        body: String,
        trackTitle: String,
        trackArtist: String,
        trackSpotifyUrl: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanBody = body.trim().take(600)
        if (cleanBody.isBlank()) return Result.failure(IllegalArgumentException("Discussion text cannot be empty."))
        val ref = db.collection("communities").document(communityId).collection("discussions").document()
        return try {
            val payload = mapOf(
                "communityId" to communityId,
                "authorId" to uid,
                "authorUsername" to author.username.take(30),
                "authorAvatarUrl" to author.avatarUrl.take(120000).ifBlank { null },
                "body" to cleanBody,
                "trackTitle" to trackTitle.trim().take(140).ifBlank { null },
                "trackArtist" to trackArtist.trim().take(140).ifBlank { null },
                "trackSpotifyUrl" to trackSpotifyUrl.trim().take(400).ifBlank { null },
                "likesCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    // --- LISTEN TOGETHER ROOMS ---

    fun observeActiveListeningRooms(): Flow<List<ListeningRoom>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("listening_rooms")
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ListeningRoom::class.java, estimate)
                        .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "listening_rooms")
                    throw error
                }
        )
    }

    suspend fun createListeningRoom(
        host: UserProfile,
        title: String,
        genre: String,
        trackTitle: String,
        trackArtist: String,
        trackAlbumArt: String,
        trackSpotifyUrl: String
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.length < 2) return Result.failure(IllegalArgumentException("Room name must be at least 2 characters."))
        val ref = db.collection("listening_rooms").document()
        return try {
            val payload = mapOf(
                "hostId" to uid,
                "hostUsername" to host.username.take(30),
                "title" to cleanTitle,
                "genre" to genre.trim().take(40).ifBlank { "Electronic" },
                "currentTrackTitle" to trackTitle.trim().take(140).ifBlank { null },
                "currentTrackArtist" to trackArtist.trim().take(140).ifBlank { null },
                "currentTrackAlbumArt" to trackAlbumArt.trim().take(1000).ifBlank { null },
                "currentTrackSpotifyUrl" to trackSpotifyUrl.trim().take(400).ifBlank { null },
                "queue" to emptyList<String>(),
                "participantUids" to listOf(uid),
                "participantNames" to listOf(host.username.take(30)),
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun joinOrQueueRoom(room: ListeningRoom, myProfile: UserProfile, newQueueEntry: String? = null): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val uids = (room.participantUids + uid).distinct().take(50)
            val names = (room.participantNames + myProfile.username.take(30)).distinct().take(50)
            val queue = if (!newQueueEntry.isNullOrBlank()) {
                (room.queue + newQueueEntry.trim()).take(20)
            } else {
                room.queue
            }
            db.collection("listening_rooms").document(room.id)
                .update(
                    mapOf(
                        "participantUids" to uids,
                        "participantNames" to names,
                        "queue" to queue,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "listening_rooms/${room.id}")
            Result.failure(e)
        }
    }

    fun observeRoomMessages(roomId: String): Flow<List<RoomMessage>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("listening_rooms").document(roomId).collection("messages")
                .whereEqualTo("roomId", roomId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RoomMessage::class.java, estimate)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "listening_rooms/$roomId/messages")
                    throw error
                }
        )
    }

    suspend fun sendRoomMessage(
        roomId: String,
        sender: UserProfile,
        text: String,
        trackTitle: String = "",
        trackArtist: String = "",
        trackSpotifyUrl: String = ""
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanText = text.trim().take(400)
        if (cleanText.isBlank()) return Result.failure(IllegalArgumentException("Message cannot be empty."))
        val ref = db.collection("listening_rooms").document(roomId).collection("messages").document()
        return try {
            val payload = mapOf(
                "roomId" to roomId,
                "senderId" to uid,
                "senderUsername" to sender.username.take(30),
                "text" to cleanText,
                "trackTitle" to trackTitle.trim().take(140).ifBlank { null },
                "trackArtist" to trackArtist.trim().take(140).ifBlank { null },
                "trackSpotifyUrl" to trackSpotifyUrl.trim().take(400).ifBlank { null },
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    // --- DIRECT MESSAGING (1-TO-1 & GROUP) ---

    fun observeMyConversations(uid: String): Flow<List<Conversation>> =
        db.collection("conversations")
            .whereArrayContains("participantUids", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(Conversation::class.java, estimate)
                    .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "conversations")
                throw error
            }

    suspend fun createOrGetConversation(
        myProfile: UserProfile,
        otherUsers: List<UserProfile>,
        customGroupTitle: String = ""
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val allUsers = (listOf(myProfile) + otherUsers).distinctBy { it.userId }.take(20)
        if (allUsers.size < 2) return Result.failure(IllegalArgumentException("Select at least one person to chat with."))
        val isGroup = allUsers.size > 2
        val participantUids = allUsers.map { it.userId }.sorted()
        val participantNames = allUsers.map { it.username.take(30) }
        val docId = if (!isGroup) "dm_${participantUids.joinToString("_")}".take(120) else db.collection("conversations").document().id
        val ref = db.collection("conversations").document(docId)
        return try {
            if (!isGroup) {
                val existing = runCatching { ref.get().await() }.getOrNull()
                if (existing != null && existing.exists()) {
                    return Result.success(existing.id)
                }
            }
            val title = if (isGroup) {
                customGroupTitle.trim().take(80).ifBlank { participantNames.take(3).joinToString(", ") }
            } else {
                otherUsers.first().displayName.ifBlank { otherUsers.first().username }.take(80)
            }
            ref.set(
                mapOf(
                    "title" to title,
                    "groupChat" to isGroup,
                    "participantUids" to participantUids,
                    "participantNames" to participantNames,
                    "lastMessageText" to "Conversation started",
                    "lastSenderId" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    fun observeMessages(conversationId: String, uid: String): Flow<List<DirectMessage>> =
        db.collection("conversations").document(conversationId).collection("messages")
            .whereEqualTo("conversationId", conversationId)
            .whereArrayContains("participantUids", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(DirectMessage::class.java, estimate)
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(unwrapped, OperationType.LIST, "conversations/$conversationId/messages")
                }
                throw error
            }

    suspend fun sendDirectMessage(
        conversation: Conversation,
        sender: UserProfile,
        text: String,
        mediaUrl: String = "",
        voiceNoteSeconds: Long = 0L,
        trackTitle: String = "",
        trackArtist: String = "",
        trackAlbumArt: String = "",
        trackSpotifyUrl: String = "",
        replyToText: String = ""
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanText = text.trim().take(1000)
        if (cleanText.isBlank() && mediaUrl.isBlank() && trackTitle.isBlank() && voiceNoteSeconds <= 0L) {
            return Result.failure(IllegalArgumentException("Message cannot be empty."))
        }
        val msgRef = db.collection("conversations").document(conversation.id).collection("messages").document()
        val preview = when {
            trackTitle.isNotBlank() -> "🎵 $trackTitle — $trackArtist"
            voiceNoteSeconds > 0L -> "🎙️ Voice note (${voiceNoteSeconds}s)"
            mediaUrl.isNotBlank() && cleanText.isBlank() -> "📷 Photo"
            else -> cleanText
        }.take(300)
        return try {
            val payload = mapOf(
                "conversationId" to conversation.id,
                "participantUids" to conversation.participantUids,
                "senderId" to uid,
                "senderUsername" to sender.username.take(30),
                "text" to cleanText,
                "mediaUrl" to mediaUrl.take(120000).ifBlank { null },
                "voiceNoteSeconds" to voiceNoteSeconds.takeIf { it > 0L },
                "trackTitle" to trackTitle.trim().take(140).ifBlank { null },
                "trackArtist" to trackArtist.trim().take(140).ifBlank { null },
                "trackAlbumArt" to trackAlbumArt.trim().take(1000).ifBlank { null },
                "trackSpotifyUrl" to trackSpotifyUrl.trim().take(400).ifBlank { null },
                "replyToText" to replyToText.trim().take(300).ifBlank { null },
                "readByUids" to listOf(uid),
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            msgRef.set(payload).await()
            db.collection("conversations").document(conversation.id)
                .update(
                    mapOf(
                        "lastMessageText" to preview,
                        "lastSenderId" to uid,
                        "typingUid" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun reactToMessage(conversationId: String, messageId: String, emoji: String): Result<Unit> =
        try {
            requireUserId()
            db.collection("conversations").document(conversationId).collection("messages").document(messageId)
                .update(mapOf("reaction" to emoji.take(16), "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "conversations/$conversationId/messages/$messageId")
            Result.failure(e)
        }

    suspend fun deleteMessageSoft(conversationId: String, messageId: String): Result<Unit> =
        try {
            requireUserId()
            db.collection("conversations").document(conversationId).collection("messages").document(messageId)
                .update(mapOf("text" to "Message deleted", "deleted" to true, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "conversations/$conversationId/messages/$messageId")
            Result.failure(e)
        }

    suspend fun setTypingStatus(conversationId: String, typing: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        return try {
            db.collection("conversations").document(conversationId)
                .update(mapOf("typingUid" to if (typing) uid else "", "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- NOTIFICATIONS ---

    fun observeNotifications(uid: String): Flow<List<NotificationItem>> =
        db.collection("notifications")
            .whereEqualTo("recipientId", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(NotificationItem::class.java, estimate)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "notifications")
                throw error
            }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> =
        try {
            requireUserId()
            db.collection("notifications").document(notificationId)
                .update(mapOf("read" to true))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "notifications/$notificationId")
            Result.failure(e)
        }

    // --- STORY HIGHLIGHTS ---

    fun observeHighlights(): Flow<List<StoryHighlight>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("highlights")
                .snapshots()
                .map { snap ->
                    snap.toObjects(StoryHighlight::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "highlights")
                    throw error
                }
        )
    }

    suspend fun createHighlight(
        owner: UserProfile,
        title: String,
        coverUrl: String,
        caption: String,
        mediaUrls: List<String>,
        trackTitle: String = "",
        trackArtist: String = "",
        trackSpotifyUrl: String = ""
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = title.trim().take(40)
        if (cleanTitle.isBlank()) return Result.failure(IllegalArgumentException("Highlight title is required."))
        val ref = db.collection("highlights").document()
        return try {
            val payload = mapOf(
                "ownerId" to uid,
                "ownerUsername" to owner.username.take(30),
                "title" to cleanTitle,
                "coverUrl" to coverUrl.take(120000).ifBlank { null },
                "caption" to caption.trim().take(240).ifBlank { null },
                "trackTitle" to trackTitle.trim().take(140).ifBlank { null },
                "trackArtist" to trackArtist.trim().take(140).ifBlank { null },
                "trackSpotifyUrl" to trackSpotifyUrl.trim().take(400).ifBlank { null },
                "mediaUrls" to mediaUrls.filter { it.isNotBlank() }.take(10).ifEmpty { null },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteHighlight(highlightId: String): Result<Unit> =
        try {
            requireUserId()
            db.collection("highlights").document(highlightId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "highlights/$highlightId")
            Result.failure(e)
        }

    // --- 24-HOUR INSTAGRAM NOTES (DM INBOX) ---

    fun observeActiveNotes(): Flow<List<UserNote>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("notes")
                .snapshots()
                .map { snap ->
                    val now = System.currentTimeMillis()
                    snap.toObjects(UserNote::class.java, estimate)
                        .filter { (it.expiresAt?.toDate()?.time ?: Long.MAX_VALUE) > now }
                        .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "notes")
                    throw error
                }
        )
    }

    suspend fun upsertMyNote(
        profile: UserProfile,
        text: String,
        visibility: String = "FOLLOWERS",
        trackTitle: String = "",
        trackArtist: String = "",
        trackSpotifyUrl: String = ""
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanText = text.trim().take(60)
        if (cleanText.isBlank() && trackTitle.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter a thought or attach a VYBES MUSIC song."))
        }
        val ref = db.collection("notes").document(uid)
        val expiresAt = Timestamp(Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L))
        return try {
            val existing = ref.get().await()
            val cleanVis = visibility.takeIf { it in listOf("PUBLIC", "FOLLOWERS", "CLOSE_FRIENDS") }.orEmpty().ifBlank { "FOLLOWERS" }
            if (existing.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "username" to profile.username.take(30),
                    "avatarUrl" to profile.avatarUrl.take(120000),
                    "text" to cleanText,
                    "trackTitle" to trackTitle.trim().take(140),
                    "trackArtist" to trackArtist.trim().take(140),
                    "trackSpotifyUrl" to trackSpotifyUrl.trim().take(400),
                    "visibility" to cleanVis,
                    "expiresAt" to expiresAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "username" to profile.username.take(30),
                    "avatarUrl" to profile.avatarUrl.take(120000).ifBlank { null },
                    "text" to cleanText,
                    "trackTitle" to trackTitle.trim().take(140).ifBlank { null },
                    "trackArtist" to trackArtist.trim().take(140).ifBlank { null },
                    "trackSpotifyUrl" to trackSpotifyUrl.trim().take(400).ifBlank { null },
                    "visibility" to cleanVis,
                    "expiresAt" to expiresAt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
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

    suspend fun deleteMyNote(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            db.collection("notes").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "notes/$uid")
            Result.failure(e)
        }
    }

    // --- VYBES PERSONAL MUSIC LIBRARY ---

    private fun sanitizeTrackDocId(track: VybesTrack): String {
        val raw = track.id.ifBlank { "${track.title}_${track.artistName}" }
        return raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(96).ifBlank { "track_${System.currentTimeMillis()}" }
    }

    fun observeMyLikedSongs(uid: String): Flow<List<SavedMusicTrack>> =
        db.collection("users").document(uid).collection("liked_songs")
            .snapshots()
            .map { snap ->
                snap.toObjects(SavedMusicTrack::class.java, estimate)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(unwrapped, OperationType.LIST, "users/$uid/liked_songs")
                }
                throw error
            }

    suspend fun toggleLikeSong(
        track: VybesTrack,
        currentlyLiked: Boolean,
        source: String = "VYBES_MUSIC"
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeId = sanitizeTrackDocId(track)
        val ref = db.collection("users").document(uid).collection("liked_songs").document(safeId)
        return try {
            if (currentlyLiked) {
                ref.delete().await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "trackId" to safeId,
                    "title" to track.title.trim().take(160).ifBlank { "Untitled Track" },
                    "artist" to track.artistName.trim().take(160).ifBlank { "Artist" },
                    "albumName" to track.albumTitle.trim().take(160).ifBlank { null },
                    "albumArtUrl" to track.artworkUrl.trim().take(1000).ifBlank { null },
                    "previewUrl" to track.audioUrl.trim().take(1000).ifBlank { null },
                    "durationMs" to track.durationMs.coerceAtLeast(0L),
                    "source" to source.take(32),
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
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

    fun observeMyMusicHistory(uid: String): Flow<List<SavedMusicTrack>> =
        db.collection("users").document(uid).collection("music_history")
            .snapshots()
            .map { snap ->
                snap.toObjects(SavedMusicTrack::class.java, estimate)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                    .take(50)
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(unwrapped, OperationType.LIST, "users/$uid/music_history")
                }
                throw error
            }

    suspend fun recordMusicPlay(track: VybesTrack, source: String = "VYBES_MUSIC"): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeId = sanitizeTrackDocId(track)
        val ref = db.collection("users").document(uid).collection("music_history").document(safeId)
        return try {
            val payload = mapOf(
                "userId" to uid,
                "trackId" to safeId,
                "title" to track.title.trim().take(160).ifBlank { "Untitled Track" },
                "artist" to track.artistName.trim().take(160).ifBlank { "Artist" },
                "albumName" to track.albumTitle.trim().take(160).ifBlank { null },
                "albumArtUrl" to track.artworkUrl.trim().take(1000).ifBlank { null },
                "previewUrl" to track.audioUrl.trim().take(1000).ifBlank { null },
                "durationMs" to track.durationMs.coerceAtLeast(0L),
                "source" to source.take(32),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearListeningHistory(): Result<Int> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val snap = db.collection("users").document(uid).collection("music_history").get().await()
            var deleted = 0
            snap.documents.forEach { doc ->
                doc.reference.delete().await()
                deleted++
            }
            Result.success(deleted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- VOICE & VIDEO CALL SESSIONS ---

    fun observeMyCallSessions(uid: String): Flow<List<CallSession>> =
        db.collection("call_sessions")
            .whereArrayContains("participantUids", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(CallSession::class.java, estimate)
                    .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(unwrapped, OperationType.LIST, "call_sessions")
                }
                throw error
            }

    suspend fun startCallSession(
        conversationId: String,
        caller: UserProfile,
        callee: UserProfile,
        callType: String
    ): Result<CallSession> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanType = if (callType == "VIDEO") "VIDEO" else "VOICE"
        val ref = db.collection("call_sessions").document()
        val participants = listOf(uid, callee.userId).distinct()
        return try {
            val payload = mapOf(
                "conversationId" to conversationId,
                "participantUids" to participants,
                "callerId" to uid,
                "callerUsername" to caller.username.take(30).ifBlank { "user" },
                "callerAvatarUrl" to caller.avatarUrl.take(120000).ifBlank { null },
                "calleeId" to callee.userId,
                "calleeUsername" to callee.username.take(30).ifBlank { "friend" },
                "calleeAvatarUrl" to callee.avatarUrl.take(120000).ifBlank { null },
                "callType" to cleanType,
                "status" to "RINGING",
                "durationSeconds" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()

            // Notify recipient in real time
            if (callee.userId != uid) {
                val notifRef = db.collection("notifications").document()
                runCatching {
                    val notifPayload = mapOf(
                        "recipientId" to callee.userId,
                        "actorId" to uid,
                        "actorUsername" to caller.username.take(30).ifBlank { "user" },
                        "actorAvatarUrl" to caller.avatarUrl.take(120000).ifBlank { null },
                        "type" to if (cleanType == "VIDEO") "VIDEO_CALL" else "VOICE_CALL",
                        "message" to "@${caller.username} started a ${if (cleanType == "VIDEO") "video" else "voice"} call with you",
                        "targetId" to conversationId.take(128),
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }
                    notifRef.set(notifPayload).await()
                }
            }

            Result.success(
                CallSession(
                    id = ref.id,
                    conversationId = conversationId,
                    participantUids = participants,
                    callerId = uid,
                    callerUsername = caller.username,
                    callerAvatarUrl = caller.avatarUrl,
                    calleeId = callee.userId,
                    calleeUsername = callee.username,
                    calleeAvatarUrl = callee.avatarUrl,
                    callType = cleanType,
                    status = "RINGING",
                    durationSeconds = 0L
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun updateCallSessionStatus(
        callId: String,
        status: String,
        durationSeconds: Long = 0L
    ): Result<Unit> {
        val cleanStatus = status.takeIf { it in listOf("RINGING", "ACTIVE", "ENDED", "DECLINED", "MISSED") } ?: "ENDED"
        return try {
            requireUserId()
            db.collection("call_sessions").document(callId)
                .update(
                    mapOf(
                        "status" to cleanStatus,
                        "durationSeconds" to durationSeconds.coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "call_sessions/$callId")
            Result.failure(e)
        }
    }
}
