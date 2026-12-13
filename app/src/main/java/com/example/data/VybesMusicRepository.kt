package com.example.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.R
import com.example.data.distribution.DdexErnParser
import com.example.data.distribution.VybesRightsEngine
import com.example.data.model.AudioProcessingJob
import com.example.data.model.CopyrightClaim
import com.example.data.model.FollowedArtist
import com.example.data.model.FollowedPlaylist
import com.example.data.model.MusicActivity
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.MusicAuditLog
import com.example.data.model.MusicGenre
import com.example.data.model.MusicQueue
import com.example.data.model.OfflineMusicEntry
import com.example.data.model.SavedAlbum
import com.example.data.model.UserMusicPreferences
import com.example.data.model.UserProfile
import com.example.data.model.VybesAudioQualityTier
import com.example.data.model.LyricsSubmission
import com.example.data.model.TrackLyricsDocument
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import com.example.music.playback.AudioContainerFormat
import com.example.music.playback.AudioProcessingPipeline
import com.example.music.playback.AudioUploadValidationResult as PipelineAudioValidationResult
import com.example.music.provider.StreamSecurityGuard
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

private val Context.vybesSearchStore by preferencesDataStore(name = "vybes_music_prefs")

data class AudioUploadValidationResult(
    val valid: Boolean,
    val errorMessage: String? = null,
    val detectedDurationMs: Long = 0L,
    val detectedMime: String = ""
)

/**
 * Independent Cloud Firestore repository powering VYBES MUSIC:
 * Catalog tracks, Artist Studio profiles, Albums, Playlists (CRUD + reorder + private/public/collab),
 * Artist Follows, Album Saves, Copyright Claims, Admin Music Moderation, and Search History.
 */
class VybesMusicRepository(
    private val context: Context,
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.applicationContext.getString(R.string.firestore_database_id)
    ),
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
    private val keyRecentSearches = stringPreferencesKey("vybes_recent_searches")

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in.")

    suspend fun verifyAdminAuthorization(clientAdminHint: Boolean = false): Boolean {
        val user = auth.currentUser ?: return false
        if (user.email.equals(APP_OWNER_EMAIL, ignoreCase = true) && user.isEmailVerified) return true
        val adminDoc = runCatching { db.collection("admins").document(user.uid).get().await() }.getOrNull()
        if (adminDoc != null && adminDoc.exists()) return true
        return clientAdminHint && user.email.equals(APP_OWNER_EMAIL, ignoreCase = true)
    }

    suspend fun recordAdminAuditLog(
        action: String,
        targetType: String,
        targetId: String,
        summary: String
    ) {
        val user = auth.currentUser ?: return
        runCatching {
            val ref = db.collection("music_audit_logs").document()
            ref.set(
                mapOf(
                    "adminUid" to user.uid,
                    "adminEmail" to user.email.orEmpty().take(120),
                    "action" to action.trim().uppercase().take(64),
                    "targetType" to targetType.trim().uppercase().take(32),
                    "targetId" to targetId.trim().take(128),
                    "summary" to summary.trim().take(400),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    // --- SEARCH HISTORY (LOCAL DATASTORE) ---

    fun observeRecentSearches(): Flow<List<String>> =
        context.vybesSearchStore.data.map { prefs ->
            prefs[keyRecentSearches]
                ?.split("|")
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?: emptyList()
        }

    suspend fun addRecentSearch(query: String) {
        val clean = query.trim().replace("|", " ").take(60)
        if (clean.length < 2) return
        context.vybesSearchStore.edit { prefs ->
            val current = prefs[keyRecentSearches]?.split("|")?.filter { it.isNotBlank() } ?: emptyList()
            val updated = (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(10)
            prefs[keyRecentSearches] = updated.joinToString("|")
        }
    }

    suspend fun clearRecentSearches() {
        context.vybesSearchStore.edit { it.remove(keyRecentSearches) }
    }

    // --- APPROVED CATALOG & ARTIST STREAMS ---

    fun observeApprovedTracks(): Flow<List<VybesTrack>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_tracks")
                .whereEqualTo("status", "APPROVED")
                .snapshots()
                .map { snap ->
                    snap.toObjects(VybesTrack::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_tracks")
                    throw error
                }
        )
    }

    fun observeScheduledTracks(): Flow<List<VybesTrack>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_tracks")
                .whereEqualTo("status", "SCHEDULED")
                .snapshots()
                .map { snap ->
                    snap.toObjects(VybesTrack::class.java, estimate)
                        .sortedBy { it.releaseTimestampEpochMs }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_tracks")
                    throw error
                }
        )
    }

    fun observeMyUploadedTracks(uid: String): Flow<List<VybesTrack>> =
        db.collection("music_tracks")
            .whereEqualTo("uploaderUid", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(VybesTrack::class.java, estimate)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_tracks")
                throw error
            }

    fun observeAllTracksAdmin(): Flow<List<VybesTrack>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_tracks")
                .snapshots()
                .map { snap ->
                    snap.toObjects(VybesTrack::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_tracks")
                    throw error
                }
        )
    }

    fun observeArtists(): Flow<List<MusicArtist>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_artists")
                .whereEqualTo("suspended", false)
                .snapshots()
                .map { snap ->
                    snap.toObjects(MusicArtist::class.java, estimate)
                        .sortedByDescending { it.followersCount }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_artists")
                    throw error
                }
        )
    }

    fun observeAllArtistsAdmin(): Flow<List<MusicArtist>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_artists")
                .snapshots()
                .map { snap ->
                    snap.toObjects(MusicArtist::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_artists")
                    throw error
                }
        )
    }

    fun observeAlbums(): Flow<List<MusicAlbum>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_albums")
                .whereEqualTo("status", "APPROVED")
                .snapshots()
                .map { snap ->
                    snap.toObjects(MusicAlbum::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_albums")
                    throw error
                }
        )
    }

    fun observeMyPlaylists(uid: String): Flow<List<VybesPlaylist>> =
        db.collection("playlists")
            .whereEqualTo("ownerId", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(VybesPlaylist::class.java, estimate)
                    .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "playlists")
                throw error
            }

    fun observeFollowedArtists(uid: String): Flow<List<FollowedArtist>> =
        db.collection("users").document(uid).collection("followed_artists")
            .snapshots()
            .map { snap -> snap.toObjects(FollowedArtist::class.java, estimate) }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "users/$uid/followed_artists")
                throw error
            }

    fun observeSavedAlbums(uid: String): Flow<List<SavedAlbum>> =
        db.collection("users").document(uid).collection("saved_albums")
            .snapshots()
            .map { snap -> snap.toObjects(SavedAlbum::class.java, estimate) }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "users/$uid/saved_albums")
                throw error
            }

    fun observeCopyrightClaimsAdmin(): Flow<List<CopyrightClaim>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("copyright_claims")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CopyrightClaim::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "copyright_claims")
                    throw error
                }
        )
    }

    fun observeMusicGenres(): Flow<List<MusicGenre>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_genres")
                .snapshots()
                .map { snap ->
                    snap.toObjects(MusicGenre::class.java, estimate)
                        .filter { it.active }
                        .sortedBy { it.name.lowercase() }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_genres")
                    emit(emptyList())
                }
        )
    }

    fun observeAudioProcessingJobsAdmin(): Flow<List<AudioProcessingJob>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("audio_processing_jobs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(AudioProcessingJob::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "audio_processing_jobs")
                    emit(emptyList())
                }
        )
    }

    fun observeMusicAuditLogsAdmin(): Flow<List<MusicAuditLog>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_audit_logs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(MusicAuditLog::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                        .take(100)
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_audit_logs")
                    emit(emptyList())
                }
        )
    }

    fun observeMusicActivities(): Flow<List<MusicActivity>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_activity")
                .whereEqualTo("visibility", "PUBLIC")
                .snapshots()
                .map { snap ->
                    snap.toObjects(MusicActivity::class.java, estimate)
                        .filter { it.active }
                        .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
                        .take(40)
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_activity")
                    emit(emptyList())
                }
        )
    }

    // --- ARTIST REGISTRATION & DASHBOARD ---

    suspend fun registerOrUpdateArtist(
        name: String,
        bio: String,
        genre: String,
        avatarUrl: String,
        coverUrl: String,
        socialLinks: List<String>
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanName = name.trim().take(60)
        if (cleanName.length < 2) return Result.failure(IllegalArgumentException("Artist name must be at least 2 characters."))
        val ref = db.collection("music_artists").document(uid)
        val safeLinks = socialLinks
            .map { it.trim() }
            .filter { it.isNotBlank() && MediaUtils.isSafeExternalUrl(it) }
            .take(5)
        return try {
            val existing = runCatching { ref.get().await() }.getOrNull()
            if (existing != null && existing.exists()) {
                ref.update(
                    mapOf(
                        "name" to cleanName,
                        "bio" to bio.trim().take(400),
                        "genre" to genre.trim().take(40).ifBlank { "Electronic" },
                        "avatarUrl" to avatarUrl.take(120000),
                        "coverUrl" to coverUrl.take(120000),
                        "socialLinks" to safeLinks,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "ownerUid" to uid,
                    "name" to cleanName,
                    "bio" to bio.trim().take(400),
                    "avatarUrl" to avatarUrl.take(120000).ifBlank { null },
                    "coverUrl" to coverUrl.take(120000).ifBlank { null },
                    "genre" to genre.trim().take(40).ifBlank { "Electronic" },
                    "socialLinks" to safeLinks,
                    "verified" to false,
                    "followersCount" to 0L,
                    "monthlyListeners" to 0L,
                    "totalPlays" to 0L,
                    "strikesCount" to 0L,
                    "suspended" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
            }
            Result.success(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun toggleFollowArtist(artist: MusicArtist, currentlyFollowing: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeArtistId = artist.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(96)
        val followRef = db.collection("users").document(uid).collection("followed_artists").document(safeArtistId)
        return try {
            if (currentlyFollowing) {
                followRef.delete().await()
                if (artist.ownerUid != "vybes_originals" && artist.ownerUid != "vybes_global_catalog") {
                    runCatching {
                        db.collection("music_artists").document(artist.id)
                            .update(mapOf("followersCount" to FieldValue.increment(-1L), "updatedAt" to FieldValue.serverTimestamp()))
                            .await()
                    }
                }
            } else {
                followRef.set(
                    mapOf(
                        "userId" to uid,
                        "artistId" to safeArtistId,
                        "artistName" to artist.name.take(60),
                        "artistAvatarUrl" to artist.avatarUrl.take(120000),
                        "genre" to artist.genre.take(40),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                if (artist.ownerUid != "vybes_originals" && artist.ownerUid != "vybes_global_catalog") {
                    runCatching {
                        db.collection("music_artists").document(artist.id)
                            .update(mapOf("followersCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp()))
                            .await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, followRef.path)
            Result.failure(e)
        }
    }

    suspend fun toggleSaveAlbum(album: MusicAlbum, currentlySaved: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeAlbumId = album.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(96)
        val ref = db.collection("users").document(uid).collection("saved_albums").document(safeAlbumId)
        return try {
            if (currentlySaved) {
                ref.delete().await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "albumId" to safeAlbumId,
                        "albumTitle" to album.title.take(100),
                        "artistName" to album.artistName.take(60),
                        "artworkUrl" to album.artworkUrl.take(120000),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    // --- AUDIO UPLOAD VALIDATION & RELEASE SUBMISSION ---

    fun inspectLocalAudioUri(uri: Uri): AudioUploadValidationResult {
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val allowedMimes = setOf("audio/mpeg", "audio/mp4", "audio/aac", "audio/ogg", "audio/wav", "audio/x-wav", "audio/flac", "audio/mp3")
        if (mime.isNotBlank() && !allowedMimes.contains(mime) && !mime.startsWith("audio/")) {
            return AudioUploadValidationResult(false, "Unsupported file format ($mime). Use MP3, AAC, WAV, OGG, or FLAC.")
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (durationMs < 5_000L) {
                AudioUploadValidationResult(false, "Audio track must be at least 5 seconds long.")
            } else if (durationMs > 900_000L) {
                AudioUploadValidationResult(false, "Audio track exceeds the 15-minute upload limit.")
            } else {
                AudioUploadValidationResult(true, detectedDurationMs = durationMs, detectedMime = mime.ifBlank { "audio/mpeg" })
            }
        } catch (_: Exception) {
            AudioUploadValidationResult(false, "Unable to decode audio metadata. Ensure the file is a valid audio track.")
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun submitTrackRelease(
        artist: MusicArtist,
        title: String,
        albumId: String,
        albumTitle: String,
        artworkUrl: String,
        audioUrl: String,
        durationMs: Long,
        genre: String,
        mood: String,
        region: String,
        lyricsLrc: String,
        lyricsAuthorized: Boolean,
        licenseType: String,
        copyrightOwner: String,
        rightsAttested: Boolean,
        featuredArtists: List<String> = emptyList(),
        country: String = region,
        language: String = "English",
        category: String = "SINGLE",
        isrc: String = "",
        explicit: Boolean = false,
        releaseDate: String = "",
        releaseTimezone: String = "UTC",
        authorizedTerritories: List<String> = listOf("GLOBAL"),
        publishImmediately: Boolean = true,
        downloadAllowed: Boolean = true,
        lyricsPlain: String = "",
        lyricsTranslations: Map<String, String> = emptyMap(),
        processingReport: PipelineAudioValidationResult? = null,
        hlsManifestUrl: String = "",
        isAdminCaller: Boolean = false
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (!verifyAdminAuthorization(isAdminCaller)) {
            return Result.failure(SecurityException("Unauthorized: Only VYBES administrators can upload or publish music tracks."))
        }
        val validationError = validateTrackSubmissionInput(
            title = title,
            audioUrl = audioUrl,
            copyrightOwner = copyrightOwner,
            rightsAttested = rightsAttested,
            licenseType = licenseType,
            hlsManifestUrl = hlsManifestUrl,
            artworkUrl = artworkUrl
        )
        if (validationError != null) return Result.failure(IllegalArgumentException(validationError))
        val normIsrc = DdexErnParser.normalizeIsrc(isrc)
        if (normIsrc.isNotEmpty() && !DdexErnParser.isValidIsrc(normIsrc)) {
            return Result.failure(IllegalArgumentException("Invalid ISO 3901 ISRC format (expected e.g. USVYB2600001)."))
        }

        val todayDate = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val effectiveReleaseDate = releaseDate.trim().ifBlank { todayDate }
        val releaseEpoch = DdexErnParser.parseReleaseTimestampEpochMs(effectiveReleaseDate, releaseTimezone)
        val safeTerritories = authorizedTerritories.map { it.trim().uppercase() }.filter { it.isNotBlank() }.ifEmpty { listOf("GLOBAL") }
        val targetStatus = when {
            !publishImmediately -> "UNPUBLISHED"
            releaseEpoch > System.currentTimeMillis() -> "SCHEDULED"
            else -> "APPROVED"
        }
        val availableQualities = processingReport?.allowedQualities?.takeIf { it.isNotEmpty() }
            ?: listOf("AUTO", "LOW_64", "STANDARD_128", "HIGH_256", "ORIGINAL")
        val effectiveDurationMs = (processingReport?.durationMs?.takeIf { it >= 5_000L } ?: durationMs)
            .coerceIn(5_000L, 3_600_000L)

        val ref = db.collection("music_tracks").document()
        val jobRef = db.collection("audio_processing_jobs").document()
        return try {
            val payload = mapOf(
                "title" to title.trim().take(120),
                "artistId" to artist.id.ifBlank { uid },
                "artistName" to artist.name.trim().take(60),
                "featuredArtists" to featuredArtists.map { it.trim() }.filter { it.isNotBlank() }.take(10),
                "albumId" to albumId.trim().take(128).ifBlank { null },
                "albumTitle" to albumTitle.trim().take(100).ifBlank { "Single" },
                "artworkUrl" to artworkUrl.take(120000).ifBlank { null },
                "audioUrl" to audioUrl.trim().take(1000),
                "durationMs" to effectiveDurationMs,
                "genre" to genre.trim().take(40).ifBlank { "Electronic" },
                "mood" to mood.trim().take(40).ifBlank { "Chill" },
                "region" to region.trim().take(60).ifBlank { "Global" },
                "country" to country.trim().take(60).ifBlank { "Global" },
                "language" to language.trim().take(40).ifBlank { "English" },
                "category" to category.trim().uppercase().take(32).ifBlank { "SINGLE" },
                "isrc" to normIsrc.ifBlank { null },
                "explicit" to explicit,
                "audioQuality" to "AUTO",
                "availableQualities" to availableQualities.take(6),
                "authorizedTerritories" to safeTerritories,
                "releaseTimestampEpochMs" to releaseEpoch,
                "releaseTimezone" to releaseTimezone.trim().take(60).ifBlank { "UTC" },
                "streamingAllowed" to true,
                "downloadAllowed" to downloadAllowed,
                "takedownActive" to false,
                "hlsManifestUrl" to hlsManifestUrl.trim().take(1000).ifBlank { null },
                "sourceFormat" to (processingReport?.detectedFormat?.formatId ?: "MP3"),
                "sourceBitrateKbps" to (processingReport?.bitrateKbps ?: 256),
                "processingJobId" to jobRef.id,
                "sha256Checksum" to (processingReport?.sha256Checksum?.take(128)?.ifBlank { null }),
                "lyricsLrc" to if (lyricsAuthorized) lyricsLrc.trim().take(16000).ifBlank { null } else null,
                "lyricsPlain" to if (lyricsAuthorized) lyricsPlain.trim().take(16000).ifBlank { null } else null,
                "lyricsTranslations" to if (lyricsAuthorized && lyricsTranslations.isNotEmpty()) lyricsTranslations else null,
                "lyricsAuthorized" to (lyricsAuthorized && (lyricsLrc.isNotBlank() || lyricsPlain.isNotBlank())),
                "licenseType" to licenseType,
                "copyrightOwner" to copyrightOwner.trim().take(120),
                "rightsVerified" to rightsAttested,
                "status" to targetStatus,
                "playsCount" to 0L,
                "likesCount" to 0L,
                "uploaderUid" to uid,
                "releaseDate" to effectiveReleaseDate.take(32),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()

            val detectedFmt = processingReport?.detectedFormat ?: AudioContainerFormat.MP3
            val sourceFileName = processingReport?.fileName?.ifBlank { null }
                ?: "${title.trim().take(48)}.${detectedFmt.formatId.lowercase()}"
            val ffmpegSpec = processingReport?.ffmpegCommandSpec?.ifBlank { null }
                ?: AudioProcessingPipeline.buildFfmpegSpec(sourceFileName, ref.id, availableQualities)

            runCatching {
                jobRef.set(
                    mapOf(
                        "trackId" to ref.id,
                        "trackTitle" to title.trim().take(120),
                        "artistName" to artist.name.trim().take(60),
                        "adminUid" to uid,
                        "sourceFileName" to sourceFileName,
                        "sourceFormat" to detectedFmt.formatId,
                        "sourceMimeType" to detectedFmt.mimeType,
                        "sourceSizeBytes" to (processingReport?.sizeBytes ?: 0L).coerceIn(0L, AudioProcessingPipeline.MAX_AUDIO_UPLOAD_BYTES),
                        "sourceBitrateKbps" to (processingReport?.bitrateKbps ?: 256),
                        "detectedDurationMs" to effectiveDurationMs,
                        "sha256Checksum" to (processingReport?.sha256Checksum ?: ""),
                        "status" to "COMPLETED",
                        "progressPercent" to 100,
                        "targetVariants" to availableQualities,
                        "hlsMasterManifestUrl" to hlsManifestUrl.trim(),
                        "ffmpegCommandSpec" to ffmpegSpec,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            recordAdminAuditLog(
                action = "TRACK_UPLOADED",
                targetType = "TRACK",
                targetId = ref.id,
                summary = "Admin uploaded \"$title\" by ${artist.name} ($targetStatus · ${detectedFmt.formatId})"
            )
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    data class BulkSubmitSummary(
        val uploadedCount: Int,
        val failedCount: Int,
        val lastError: String? = null
    )

    /**
     * Publishes large catalogs (e.g. 500–1,000 songs) in chunked Firestore WriteBatch commits
     * (50 tracks per batch) with strict per-track validation and real-time progress reporting.
     */
    suspend fun bulkSubmitTrackReleases(
        requests: List<com.example.music.ui.WorldwideTrackUploadRequest>,
        isAdminCaller: Boolean = false,
        chunkSize: Int = 50,
        onProgress: (uploaded: Int, failed: Int, batchIndex: Int, totalBatches: Int, status: String) -> Unit = { _, _, _, _, _ -> }
    ): Result<BulkSubmitSummary> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (!verifyAdminAuthorization(isAdminCaller)) {
            return Result.failure(SecurityException("Unauthorized: Only VYBES administrators can bulk upload music tracks."))
        }
        if (requests.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid tracks to upload."))
        }
        val safeChunkSize = chunkSize.coerceIn(1, 200)
        val chunks = requests.chunked(safeChunkSize)
        val todayDate = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        var uploaded = 0
        var failed = 0
        var lastError: String? = null

        for ((batchIdx, chunk) in chunks.withIndex()) {
            val batch = db.batch()
            var stagedInBatch = 0
            for (req in chunk) {
                val copyrightOwner = req.copyrightOwner.trim().ifBlank { req.artistName.trim() }
                val validationError = validateTrackSubmissionInput(
                    title = req.title,
                    audioUrl = req.audioUrl,
                    copyrightOwner = copyrightOwner,
                    rightsAttested = req.rightsAttested,
                    licenseType = req.licenseType,
                    hlsManifestUrl = req.hlsManifestUrl,
                    artworkUrl = req.artworkUrl
                )
                val normIsrc = DdexErnParser.normalizeIsrc(req.isrc)
                val invalidIsrc = normIsrc.isNotEmpty() && !DdexErnParser.isValidIsrc(normIsrc)
                if (validationError != null || invalidIsrc || req.artistName.trim().isBlank()) {
                    failed++
                    lastError = validationError ?: if (invalidIsrc) "Invalid ISRC ($normIsrc)" else "Missing artist name"
                    continue
                }

                val effectiveReleaseDate = req.releaseDate.trim().ifBlank { todayDate }
                val releaseEpoch = DdexErnParser.parseReleaseTimestampEpochMs(effectiveReleaseDate, "UTC")
                val safeTerritories = req.authorizedTerritories.map { it.trim().uppercase() }
                    .filter { it.isNotBlank() }
                    .ifEmpty { listOf("GLOBAL") }
                    .take(50)
                val targetStatus = when {
                    !req.publishImmediately -> "UNPUBLISHED"
                    releaseEpoch > System.currentTimeMillis() -> "SCHEDULED"
                    else -> "APPROVED"
                }
                val artistSlug = req.artistName.trim().lowercase()
                    .replace(Regex("[^a-z0-9]+"), "_")
                    .trim('_')
                    .take(48)
                    .ifBlank { uid }
                val effectiveDurationMs = req.durationMs.coerceIn(5_000L, 3_600_000L)
                val hasLyrics = req.lyricsLrc.isNotBlank() || req.lyricsPlain.isNotBlank()
                val translations = if (req.translationLang.isNotBlank() && req.translationText.isNotBlank()) {
                    mapOf(req.translationLang.trim() to req.translationText.trim())
                } else emptyMap()

                val ref = db.collection("music_tracks").document()
                val payload = mapOf(
                    "title" to req.title.trim().take(120),
                    "artistId" to "vybes_artist_$artistSlug",
                    "artistName" to req.artistName.trim().take(60),
                    "featuredArtists" to req.featuredArtists.map { it.trim() }.filter { it.isNotBlank() }.take(10),
                    "albumTitle" to req.albumTitle.trim().take(100).ifBlank { "Single" },
                    "artworkUrl" to req.artworkUrl.trim().take(120000).ifBlank { null },
                    "audioUrl" to req.audioUrl.trim().take(1000),
                    "durationMs" to effectiveDurationMs,
                    "genre" to req.genre.trim().take(40).ifBlank { "Pop" },
                    "mood" to req.mood.trim().take(40).ifBlank { "Upbeat" },
                    "region" to req.region.trim().take(60).ifBlank { "Global" },
                    "country" to req.country.trim().take(60).ifBlank { req.region.trim().take(60).ifBlank { "Global" } },
                    "language" to req.language.trim().take(40).ifBlank { "English" },
                    "category" to req.category.trim().uppercase().take(32).ifBlank { "SINGLE" },
                    "isrc" to normIsrc.ifBlank { null },
                    "explicit" to req.explicit,
                    "audioQuality" to "AUTO",
                    "availableQualities" to listOf("AUTO", "LOW_64", "STANDARD_128", "HIGH_256", "ORIGINAL"),
                    "authorizedTerritories" to safeTerritories,
                    "releaseTimestampEpochMs" to releaseEpoch,
                    "releaseTimezone" to "UTC",
                    "streamingAllowed" to true,
                    "downloadAllowed" to req.downloadAllowed,
                    "takedownActive" to false,
                    "hlsManifestUrl" to req.hlsManifestUrl.trim().take(1000).ifBlank { null },
                    "sourceFormat" to "MP3",
                    "sourceBitrateKbps" to 256,
                    "lyricsLrc" to if (hasLyrics) req.lyricsLrc.trim().take(16000).ifBlank { null } else null,
                    "lyricsPlain" to if (hasLyrics) req.lyricsPlain.trim().take(16000).ifBlank { null } else null,
                    "lyricsTranslations" to if (hasLyrics && translations.isNotEmpty()) translations else null,
                    "lyricsAuthorized" to hasLyrics,
                    "licenseType" to req.licenseType,
                    "copyrightOwner" to copyrightOwner.take(120),
                    "rightsVerified" to req.rightsAttested,
                    "status" to targetStatus,
                    "playsCount" to 0L,
                    "likesCount" to 0L,
                    "uploaderUid" to uid,
                    "releaseDate" to effectiveReleaseDate.take(32),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(ref, payload)
                stagedInBatch++
            }

            if (stagedInBatch > 0) {
                try {
                    batch.commit().await()
                    uploaded += stagedInBatch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.CREATE, "music_tracks")
                    failed += stagedInBatch
                    lastError = e.localizedMessage ?: "Batch ${batchIdx + 1} failed to commit"
                }
            }
            onProgress(
                uploaded,
                failed,
                batchIdx + 1,
                chunks.size,
                "Batch ${batchIdx + 1} of ${chunks.size} • $uploaded published"
            )
        }

        if (uploaded > 0) {
            recordAdminAuditLog(
                action = "BULK_TRACKS_UPLOADED",
                targetType = "TRACK",
                targetId = "batch_${System.currentTimeMillis()}",
                summary = "Admin bulk-uploaded $uploaded worldwide tracks ($failed failed across ${chunks.size} batches)"
            )
        }
        return if (uploaded == 0 && lastError != null) {
            Result.failure(IllegalStateException(lastError))
        } else {
            Result.success(BulkSubmitSummary(uploadedCount = uploaded, failedCount = failed, lastError = lastError))
        }
    }

    suspend fun adminSetTrackPublishedState(trackId: String, publish: Boolean, isAdminCaller: Boolean = false): Result<Unit> {
        if (!verifyAdminAuthorization(isAdminCaller)) {
            return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
        }
        val nextStatus = if (publish) "APPROVED" else "UNPUBLISHED"
        return try {
            val updates = mutableMapOf<String, Any>(
                "status" to nextStatus,
                "streamingAllowed" to publish,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (publish) {
                updates["rightsVerified"] = true
                updates["takedownActive"] = false
            }
            db.collection("music_tracks").document(trackId).update(updates).await()
            recordAdminAuditLog(
                action = if (publish) "TRACK_PUBLISHED" else "TRACK_UNPUBLISHED",
                targetType = "TRACK",
                targetId = trackId,
                summary = "Admin set track $trackId status to $nextStatus"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "music_tracks/$trackId")
            Result.failure(e)
        }
    }

    suspend fun adminDeleteTrack(trackId: String, title: String = "", isAdminCaller: Boolean = false): Result<Unit> {
        if (!verifyAdminAuthorization(isAdminCaller)) {
            return Result.failure(SecurityException("Unauthorized: Admin privileges required to delete tracks."))
        }
        return try {
            db.collection("music_tracks").document(trackId).delete().await()
            recordAdminAuditLog(
                action = "TRACK_DELETED",
                targetType = "TRACK",
                targetId = trackId,
                summary = "Admin deleted track \"${title.ifBlank { trackId }}\""
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "music_tracks/$trackId")
            Result.failure(e)
        }
    }

    suspend fun adminSaveMusicGenre(
        name: String,
        description: String = "",
        accentHex: String = "#7C3AED",
        featured: Boolean = false,
        isAdminCaller: Boolean = false
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (!verifyAdminAuthorization(isAdminCaller)) {
            return Result.failure(SecurityException("Unauthorized: Admin privileges required to manage genres."))
        }
        val cleanName = name.trim().take(40)
        if (cleanName.length < 2) return Result.failure(IllegalArgumentException("Genre name must be at least 2 characters."))
        val slug = cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40).ifBlank { "genre" }
        val ref = db.collection("music_genres").document(slug)
        return try {
            ref.set(
                mapOf(
                    "name" to cleanName,
                    "slug" to slug,
                    "description" to description.trim().take(240),
                    "accentHex" to accentHex.trim().take(16).ifBlank { "#7C3AED" },
                    "featured" to featured,
                    "active" to true,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            recordAdminAuditLog("GENRE_SAVED", "GENRE", slug, "Admin saved music genre \"$cleanName\"")
            Result.success(slug)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteMusicGenre(genreId: String, isAdminCaller: Boolean = false): Result<Unit> {
        if (!verifyAdminAuthorization(isAdminCaller)) {
            return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
        }
        return try {
            db.collection("music_genres").document(genreId).delete().await()
            recordAdminAuditLog("GENRE_DELETED", "GENRE", genreId, "Admin deleted genre $genreId")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "music_genres/$genreId")
            Result.failure(e)
        }
    }

    suspend fun createAlbum(
        artist: MusicArtist,
        title: String,
        genre: String,
        description: String,
        artworkUrl: String,
        trackIds: List<String>,
        totalDurationMs: Long,
        releaseDate: String = "",
        isAdminCaller: Boolean = false
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (!verifyAdminAuthorization(isAdminCaller)) {
            return Result.failure(SecurityException("Unauthorized: Only VYBES administrators can create albums."))
        }
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.length < 2) return Result.failure(IllegalArgumentException("Album title must be at least 2 characters."))
        val ref = db.collection("music_albums").document()
        val effectiveDate = releaseDate.trim().ifBlank {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        }
        return try {
            val payload = mapOf(
                "artistId" to artist.id.ifBlank { uid },
                "artistName" to artist.name.trim().take(60),
                "ownerUid" to uid,
                "title" to cleanTitle,
                "artworkUrl" to artworkUrl.take(120000).ifBlank { null },
                "releaseDate" to effectiveDate.take(32),
                "genre" to genre.trim().take(40).ifBlank { artist.genre.ifBlank { "Electronic" } },
                "description" to description.trim().take(400),
                "trackIds" to trackIds.take(30),
                "totalDurationMs" to totalDurationMs.coerceAtLeast(0L),
                "savesCount" to 0L,
                "status" to "APPROVED",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            recordAdminAuditLog("ALBUM_CREATED", "ALBUM", ref.id, "Admin created album \"$cleanTitle\" (${trackIds.size} tracks)")
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun incrementTrackPlay(track: VybesTrack) {
        if (track.isOriginalCatalogTrack() || track.uploaderUid == "vybes_global_catalog" || track.id.isBlank()) return
        runCatching {
            db.collection("music_tracks").document(track.id)
                .update(mapOf("playsCount" to FieldValue.increment(1L), "updatedAt" to FieldValue.serverTimestamp()))
                .await()
        }
    }

    // --- PLAYLIST FULL CRUD (EDIT, DELETE, REORDER, VISIBILITY) ---

    suspend fun createVybesPlaylist(
        owner: UserProfile,
        title: String,
        description: String,
        genre: String,
        coverUrl: String,
        visibility: String,
        collaborative: Boolean,
        tracks: List<String>
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isBlank()) return Result.failure(IllegalArgumentException("Playlist title is required."))
        val safeVis = visibility.takeIf { it in listOf("PUBLIC", "FOLLOWERS", "PRIVATE") } ?: "PUBLIC"
        val ref = db.collection("playlists").document()
        return try {
            val payload = mapOf(
                "ownerId" to uid,
                "ownerUsername" to owner.username.take(30),
                "title" to cleanTitle,
                "description" to description.trim().take(300).ifBlank { null },
                "coverUrl" to coverUrl.take(120000).ifBlank { null },
                "genre" to genre.trim().take(40).ifBlank { "Electronic" },
                "collaborative" to (collaborative && safeVis != "PRIVATE"),
                "tracks" to tracks.map { it.trim() }.filter { it.isNotBlank() }.take(25),
                "visibility" to safeVis,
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

    suspend fun updateVybesPlaylist(
        playlistId: String,
        title: String? = null,
        description: String? = null,
        coverUrl: String? = null,
        genre: String? = null,
        visibility: String? = null,
        collaborative: Boolean? = null,
        tracks: List<String>? = null
    ): Result<Unit> {
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (title != null && title.isNotBlank()) updates["title"] = title.trim().take(100)
            if (description != null) updates["description"] = description.trim().take(300)
            if (coverUrl != null) updates["coverUrl"] = coverUrl.take(120000)
            if (genre != null && genre.isNotBlank()) updates["genre"] = genre.trim().take(40)
            if (visibility != null && visibility in listOf("PUBLIC", "FOLLOWERS", "PRIVATE")) {
                updates["visibility"] = visibility
            }
            if (collaborative != null) updates["collaborative"] = collaborative
            if (tracks != null) updates["tracks"] = tracks.map { it.trim() }.filter { it.isNotBlank() }.take(25)
            db.collection("playlists").document(playlistId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "playlists/$playlistId")
            Result.failure(e)
        }
    }

    suspend fun updatePlaylistCollaborators(
        playlistId: String,
        editorUids: List<String>,
        invitedCollaboratorUids: List<String>,
        viewerUids: List<String>,
        collaborative: Boolean
    ): Result<Unit> =
        try {
            requireUserId()
            db.collection("playlists").document(playlistId).update(
                mapOf(
                    "editorUids" to editorUids.distinct().take(50),
                    "invitedCollaboratorUids" to invitedCollaboratorUids.distinct().take(50),
                    "viewerUids" to viewerUids.distinct().take(100),
                    "collaborative" to collaborative,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "playlists/$playlistId")
            Result.failure(e)
        }

    suspend fun publishMusicActivity(
        profile: UserProfile,
        track: VybesTrack,
        visibility: String = profile.listeningVisibility,
        allowedViewerUids: List<String> = profile.listeningAllowedUids
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeVis = visibility.takeIf { it in setOf("PUBLIC", "FOLLOWERS", "SELECTED_FRIENDS", "PRIVATE") } ?: "PUBLIC"
        val ref = db.collection("music_activity").document(uid)
        return try {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "username" to profile.username.take(30),
                    "displayName" to profile.displayName.take(60),
                    "avatarUrl" to profile.avatarUrl.take(120000),
                    "activityType" to "NOW_PLAYING",
                    "trackId" to track.id.take(128),
                    "trackTitle" to track.title.take(120),
                    "artistName" to track.artistName.take(60),
                    "albumTitle" to track.albumTitle.take(100),
                    "artworkUrl" to track.artworkUrl.take(1000),
                    "visibility" to safeVis,
                    "allowedViewerUids" to allowedViewerUids.distinct().take(100),
                    "active" to (safeVis != "PRIVATE"),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveMusicQueue(queue: MusicQueue): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val ref = db.collection("users").document(uid).collection("music_queue").document("active")
        return try {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "currentTrackId" to queue.currentTrackId.take(128),
                    "trackIds" to queue.trackIds.take(200),
                    "currentIndex" to queue.currentIndex.coerceAtLeast(0),
                    "positionMs" to queue.positionMs.coerceAtLeast(0L),
                    "shuffleEnabled" to queue.shuffleEnabled,
                    "repeatMode" to queue.repeatMode.take(16),
                    "qualityTier" to queue.qualityTier.take(24),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteVybesPlaylist(playlistId: String): Result<Unit> =
        try {
            requireUserId()
            db.collection("playlists").document(playlistId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "playlists/$playlistId")
            Result.failure(e)
        }

    // --- COPYRIGHT CLAIMS & ADMIN MUSIC MODERATION ---

    suspend fun submitCopyrightClaim(
        reporter: UserProfile,
        track: VybesTrack,
        claimantName: String,
        evidenceDetails: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanClaimant = claimantName.trim().take(120)
        val cleanDetails = evidenceDetails.trim().take(600)
        if (cleanClaimant.length < 2 || cleanDetails.length < 5) {
            return Result.failure(IllegalArgumentException("Provide claimant name and rights evidence."))
        }
        val ref = db.collection("copyright_claims").document()
        return try {
            ref.set(
                mapOf(
                    "reporterUid" to uid,
                    "reporterUsername" to reporter.username.take(30),
                    "trackId" to track.id.take(128),
                    "trackTitle" to track.title.take(120),
                    "artistId" to track.artistId.take(128),
                    "claimantName" to cleanClaimant,
                    "evidenceDetails" to cleanDetails,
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

    suspend fun adminModerateTrack(trackId: String, status: String, rightsVerified: Boolean): Result<Unit> =
        try {
            requireUserId()
            val docRef = db.collection("music_tracks").document(trackId)
            val snap = docRef.get().await()
            val track = snap.toObject(VybesTrack::class.java)
            if (status in setOf("APPROVED", "SCHEDULED")) {
                if (!rightsVerified) {
                    return Result.failure(
                        IllegalStateException("Legal policy violation: tracks cannot be approved without verified legal rights.")
                    )
                }
                if (track != null) {
                    val check = VybesRightsEngine.canAdminApproveTrack(track.copy(rightsVerified = rightsVerified))
                    if (!check.allowed) {
                        return Result.failure(IllegalStateException(check.refusalReason))
                    }
                }
            }
            val nowMs = System.currentTimeMillis()
            val resolvedStatus = if (status == "APPROVED" && track != null && track.releaseTimestampEpochMs > nowMs) {
                "SCHEDULED"
            } else {
                status
            }
            val updates = mutableMapOf<String, Any>(
                "status" to resolvedStatus,
                "rightsVerified" to rightsVerified,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (resolvedStatus == "TAKEDOWN") {
                updates["takedownActive"] = true
                updates["streamingAllowed"] = false
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "music_tracks/$trackId")
            Result.failure(e)
        }

    suspend fun adminUpdateArtistStatus(
        artistId: String,
        verified: Boolean? = null,
        suspended: Boolean? = null,
        incrementStrike: Boolean = false
    ): Result<Unit> =
        try {
            requireUserId()
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (verified != null) updates["verified"] = verified
            if (suspended != null) updates["suspended"] = suspended
            if (incrementStrike) updates["strikesCount"] = FieldValue.increment(1L)
            db.collection("music_artists").document(artistId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "music_artists/$artistId")
            Result.failure(e)
        }

    suspend fun adminResolveCopyrightClaim(claim: CopyrightClaim, upholdTakedown: Boolean, currentArtistStrikes: Long = 0L): Result<Unit> =
        try {
            requireUserId()
            val nextStatus = if (upholdTakedown) "UPHELD_TAKEDOWN" else "DISMISSED"
            db.collection("copyright_claims").document(claim.id)
                .update(mapOf("status" to nextStatus, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            if (upholdTakedown) {
                runCatching {
                    adminModerateTrack(claim.trackId, status = "TAKEDOWN", rightsVerified = false)
                }
                if (claim.artistId.isNotBlank() && !claim.artistId.startsWith("artist_")) {
                    // Repeat-infringer policy: suspend artist automatically on 3rd strike
                    val shouldSuspend = (currentArtistStrikes + 1L) >= 3L
                    runCatching {
                        adminUpdateArtistStatus(
                            artistId = claim.artistId,
                            suspended = if (shouldSuspend) true else null,
                            incrementStrike = true
                        )
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "copyright_claims/${claim.id}")
            Result.failure(e)
        }

    // --- VYBES MUSIC ENGINE PHASE 10: PREFERENCES, FOLLOWED PLAYLISTS & AUTHORIZED OFFLINE CACHE ---

    fun observeUserMusicPreferences(uid: String): Flow<UserMusicPreferences> = flow {
        if (uid.isBlank()) {
            emit(UserMusicPreferences())
            return@flow
        }
        emitAll(
            db.collection("users").document(uid).collection("music_preferences").document("prefs")
                .snapshots()
                .map { snap ->
                    snap.toObject(UserMusicPreferences::class.java, estimate)
                        ?: UserMusicPreferences(userId = uid)
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.GET, "users/$uid/music_preferences/prefs")
                    }
                    emit(UserMusicPreferences(userId = uid))
                }
        )
    }

    suspend fun saveUserMusicPreferences(prefs: UserMusicPreferences): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val ref = db.collection("users").document(uid).collection("music_preferences").document("prefs")
        val safeQuality = prefs.preferredAudioQuality.takeIf {
            it in VybesAudioQualityTier.ALL_IDS
        } ?: "AUTO"
        return try {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "preferredLyricsLanguage" to prefs.preferredLyricsLanguage.trim().take(40).ifBlank { "Original" },
                    "showSideBySideTranslation" to prefs.showSideBySideTranslation,
                    "showRomanizedLyrics" to prefs.showRomanizedLyrics,
                    "preferredAudioQuality" to safeQuality,
                    "gaplessPlayback" to prefs.gaplessPlayback,
                    "personalizedRecommendations" to prefs.personalizedRecommendations,
                    "preferredLanguages" to prefs.preferredLanguages.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(20),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    fun observeFollowedPlaylists(uid: String): Flow<List<FollowedPlaylist>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            db.collection("users").document(uid).collection("followed_playlists")
                .snapshots()
                .map { snap ->
                    snap.toObjects(FollowedPlaylist::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.LIST, "users/$uid/followed_playlists")
                    }
                    emit(emptyList())
                }
        )
    }

    suspend fun toggleFollowPlaylist(playlist: VybesPlaylist, currentlyFollowing: Boolean): Result<Boolean> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safePlId = playlist.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank {
            return Result.failure(IllegalArgumentException("Invalid playlist ID"))
        }
        val ref = db.collection("users").document(uid).collection("followed_playlists").document(safePlId)
        return try {
            if (currentlyFollowing) {
                ref.delete().await()
                Result.success(false)
            } else {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "playlistId" to safePlId,
                    "title" to playlist.title.trim().take(100).ifBlank { "Playlist" },
                    "creatorUsername" to playlist.ownerUsername.trim().take(40),
                    "genre" to playlist.genre.trim().take(40),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                val safeCover = MediaUtils.normalizeHttpsUrl(playlist.coverUrl)
                if (safeCover.startsWith("https://") && MediaUtils.isSafeExternalUrl(safeCover)) {
                    payload["coverUrl"] = safeCover
                }
                ref.set(payload).await()
                Result.success(true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    fun observeOfflineMusic(uid: String): Flow<List<OfflineMusicEntry>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            db.collection("users").document(uid).collection("offline_music")
                .snapshots()
                .map { snap ->
                    snap.toObjects(OfflineMusicEntry::class.java, estimate)
                        .sortedByDescending { it.downloadedAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val unwrapped = error.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(unwrapped, OperationType.LIST, "users/$uid/offline_music")
                    }
                    emit(emptyList())
                }
        )
    }

    suspend fun saveOfflineMusicEntry(
        track: VybesTrack,
        qualityTier: String,
        localCacheKey: String,
        sizeBytes: Long,
        sha256Checksum: String = ""
    ): Result<OfflineMusicEntry> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (!track.downloadAllowed || !track.rightsVerified || track.takedownActive || track.isPreviewOnly()) {
            return Result.failure(IllegalStateException("Offline download is not authorized for this release."))
        }
        val safeTrackId = track.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank {
            return Result.failure(IllegalArgumentException("Invalid track ID"))
        }
        val safeQuality = qualityTier.takeIf { it in VybesAudioQualityTier.ALL_IDS } ?: "HIGH_256"
        val safeLicense = track.licenseType.takeIf { it in ALLOWED_LICENSES } ?: "ORIGINAL_ARTIST"
        val ref = db.collection("users").document(uid).collection("offline_music").document(safeTrackId)
        return try {
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "trackId" to safeTrackId,
                "title" to track.title.trim().take(120).ifBlank { "Track" },
                "artistName" to track.artistName.trim().take(60).ifBlank { "Artist" },
                "albumTitle" to track.albumTitle.trim().take(120),
                "durationMs" to track.durationMs.coerceIn(0L, 14_400_000L),
                "qualityTier" to safeQuality,
                "localCacheKey" to localCacheKey.trim().take(120),
                "sizeBytes" to sizeBytes.coerceIn(0L, 524_288_000L),
                "sha256Checksum" to sha256Checksum.trim().take(128),
                "isPaused" to false,
                "bytesDownloaded" to sizeBytes.coerceIn(0L, 524_288_000L),
                "totalBytes" to sizeBytes.coerceIn(0L, 524_288_000L),
                "licenseType" to safeLicense,
                "rightsVerified" to true,
                "downloadAllowed" to true,
                "downloadedAt" to FieldValue.serverTimestamp()
            )
            val safeArt = MediaUtils.normalizeHttpsUrl(track.artworkUrl)
            if (safeArt.startsWith("https://") && MediaUtils.isSafeExternalUrl(safeArt)) {
                payload["artworkUrl"] = safeArt
            }
            ref.set(payload).await()
            Result.success(
                OfflineMusicEntry(
                    id = safeTrackId,
                    userId = uid,
                    trackId = safeTrackId,
                    title = track.title.trim().take(120),
                    artistName = track.artistName.trim().take(60),
                    albumTitle = track.albumTitle.trim().take(120),
                    artworkUrl = track.artworkUrl,
                    durationMs = track.durationMs,
                    qualityTier = safeQuality,
                    localCacheKey = localCacheKey,
                    sizeBytes = sizeBytes,
                    sha256Checksum = sha256Checksum,
                    isPaused = false,
                    bytesDownloaded = sizeBytes,
                    totalBytes = sizeBytes,
                    licenseType = safeLicense,
                    rightsVerified = true,
                    downloadAllowed = true
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun removeOfflineMusicEntry(trackId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val safeTrackId = trackId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank { return Result.success(Unit) }
        val ref = db.collection("users").document(uid).collection("offline_music").document(safeTrackId)
        return try {
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }

    // --- ADMIN TRACK METADATA, OFFICIAL LYRICS & PLAYLIST TRACK-ID REORDERING ---

    suspend fun adminUpdateTrackMetadata(
        trackId: String,
        title: String,
        artistName: String,
        albumTitle: String,
        genre: String,
        audioUrl: String,
        downloadAllowed: Boolean,
        isAdminCaller: Boolean = false,
        includeAudioAndRights: Boolean = true
    ): Result<Unit> {
        if (!verifyAdminAuthorization(isAdminCaller)) {
            return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
        }
        val updates = mutableMapOf<String, Any>(
            "title" to title.trim().take(120),
            "artistName" to artistName.trim().take(60),
            "albumTitle" to albumTitle.trim().take(100),
            "genre" to genre.trim().take(40),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (includeAudioAndRights) {
            val cleanUrl = audioUrl.trim()
            val urlOk = cleanUrl.startsWith("content://") ||
                cleanUrl.startsWith("vybes://original/") ||
                (cleanUrl.startsWith("https://") && MediaUtils.isSafeExternalUrl(cleanUrl))
            if (!urlOk) {
                return Result.failure(IllegalArgumentException("Audio URL must be a valid HTTPS or studio audio source."))
            }
            updates["audioUrl"] = cleanUrl.take(1000)
            updates["fullAudioUrl"] = cleanUrl.take(1000)
            updates["downloadAllowed"] = downloadAllowed
        }
        return try {
            db.collection("music_tracks").document(trackId).update(updates).await()
            recordAdminAuditLog("TRACK_EDITED", "TRACK", trackId, "Admin updated metadata for \"$title\"")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "music_tracks/$trackId")
            Result.failure(e)
        }
    }

    suspend fun saveOfficialTrackLyrics(
        track: VybesTrack,
        syncedLyricsLrc: String,
        plainLyrics: String,
        romanizedLyrics: String = "",
        translations: Map<String, String> = emptyMap(),
        isAdminCaller: Boolean = false
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (!verifyAdminAuthorization(isAdminCaller)) {
            return Result.failure(SecurityException("Unauthorized: Admin privileges required to publish official lyrics."))
        }
        val safeDocId = track.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
        return try {
            db.collection("track_lyrics").document(safeDocId).set(
                mapOf(
                    "trackId" to track.id,
                    "trackTitle" to track.title.take(120),
                    "artistId" to track.artistId,
                    "artistName" to track.artistName.take(80),
                    "ownerUid" to uid,
                    "syncedLyricsLrc" to syncedLyricsLrc.take(24_000),
                    "plainLyrics" to plainLyrics.take(24_000),
                    "romanizedLyrics" to romanizedLyrics.take(24_000),
                    "language" to track.language.ifBlank { "English" },
                    "translations" to translations,
                    "providerName" to "VYBES Official Lyrics",
                    "status" to "APPROVED",
                    "verifiedRightsHolder" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            runCatching {
                db.collection("music_tracks").document(track.id).update(
                    mapOf(
                        "lyricsLrc" to syncedLyricsLrc.take(16_000),
                        "lyricsPlain" to plainLyrics.take(16_000),
                        "lyricsRomanized" to romanizedLyrics.take(16_000),
                        "lyricsTranslations" to translations,
                        "lyricsAuthorized" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            recordAdminAuditLog("LYRICS_UPDATED", "LYRICS", track.id, "Admin saved official lyrics for \"${track.title}\"")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "track_lyrics/$safeDocId")
            Result.failure(e)
        }
    }

    suspend fun fetchOfficialTrackLyrics(trackId: String): TrackLyricsDocument? {
        val safeDocId = trackId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
        if (safeDocId.isBlank()) return null
        return runCatching {
            db.collection("track_lyrics").document(safeDocId).get().await()
                .toObject(TrackLyricsDocument::class.java)
        }.getOrNull()
    }

    fun observePendingLyricsSubmissionsAdmin(): Flow<List<LyricsSubmission>> = flow {
        emitAll(
            db.collection("lyrics_submissions")
                .whereEqualTo("status", "PENDING_REVIEW")
                .limit(50)
                .snapshots()
                .map { snap -> snap.documents.mapNotNull { it.toObject(LyricsSubmission::class.java) } }
        )
    }.catch { emit(emptyList()) }

    suspend fun adminModerateLyricsSubmission(
        submission: LyricsSubmission,
        approve: Boolean,
        reviewerNotes: String = "",
        isAdminCaller: Boolean = false
    ): Result<Unit> {
        if (!verifyAdminAuthorization(isAdminCaller)) {
            return Result.failure(SecurityException("Unauthorized: Admin privileges required."))
        }
        return try {
            db.collection("lyrics_submissions").document(submission.id).update(
                mapOf(
                    "status" to if (approve) "APPROVED" else "REJECTED",
                    "reviewerNotes" to reviewerNotes.take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            if (approve) {
                val translations = if (submission.translationLanguage.isNotBlank() && submission.translationText.isNotBlank()) {
                    mapOf(submission.translationLanguage to submission.translationText)
                } else emptyMap()
                saveOfficialTrackLyrics(
                    track = VybesTrack(
                        id = submission.trackId,
                        title = submission.trackTitle,
                        artistId = submission.artistId,
                        artistName = submission.artistName,
                        language = submission.language
                    ),
                    syncedLyricsLrc = submission.syncedLyricsLrc,
                    plainLyrics = submission.plainLyrics,
                    romanizedLyrics = submission.romanizedLyrics,
                    translations = translations,
                    isAdminCaller = true
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "lyrics_submissions/${submission.id}")
            Result.failure(e)
        }
    }

    suspend fun updatePlaylistTrackIds(playlistId: String, trackIds: List<String>, trackLabels: List<String>? = null): Result<Unit> {
        val updates = mutableMapOf<String, Any>(
            "trackIds" to trackIds.distinct().take(200),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (trackLabels != null) {
            updates["tracks"] = trackLabels.take(200)
        }
        return try {
            db.collection("playlists").document(playlistId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "playlists/$playlistId")
            Result.failure(e)
        }
    }

    companion object {
        const val APP_OWNER_EMAIL = "imaryan315@gmail.com"
        val ALLOWED_LICENSES = setOf(
            "ORIGINAL_ARTIST", "AUDIUS_INDEPENDENT", "CC_BY", "CC_BY_SA", "CC_BY_NC",
            "CC_BY_NC_SA", "CC_BY_NC_ND", "CC_BY_ND", "CC0", "JAMENDO_NON_COMMERCIAL",
            "ROYALTY_FREE", "LICENSED"
        )

        fun validateTrackSubmissionInput(
            title: String,
            audioUrl: String,
            copyrightOwner: String,
            rightsAttested: Boolean,
            licenseType: String,
            hlsManifestUrl: String = "",
            artworkUrl: String = ""
        ): String? {
            if (title.trim().length < 2) return "Track title must be at least 2 characters."
            if (!rightsAttested) return "You must confirm copyright ownership or valid licensing rights before publishing."
            if (copyrightOwner.trim().length < 2) return "Copyright owner / rights holder name is required."
            if (!ALLOWED_LICENSES.contains(licenseType)) return "Select a valid music license type."
            val cleanUrl = audioUrl.trim()
            val streamCheck = StreamSecurityGuard.validateStreamUrl(cleanUrl)
            val validStream = streamCheck.valid && (cleanUrl.startsWith("content://") || cleanUrl.startsWith("https://"))
            if (!validStream) {
                return streamCheck.reason ?: "Audio source must be a selected local audio file or a valid HTTPS streaming URL."
            }
            val cleanHls = hlsManifestUrl.trim()
            if (cleanHls.isNotEmpty()) {
                val hlsCheck = StreamSecurityGuard.validateStreamUrl(cleanHls)
                if (!hlsCheck.valid || !cleanHls.startsWith("https://")) {
                    return hlsCheck.reason ?: "Adaptive HLS manifest URL must be a valid HTTPS URL."
                }
            }
            val cleanArt = artworkUrl.trim()
            if (cleanArt.isNotEmpty()) {
                val validArt = (cleanArt.startsWith("https://") && MediaUtils.isSafeExternalUrl(cleanArt)) ||
                    MediaUtils.isAllowedRasterDataUri(cleanArt)
                if (!validArt) {
                    return "Cover artwork must be a valid HTTPS URL or selected image."
                }
            }
            return null
        }
    }
}
