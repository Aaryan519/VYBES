package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/**
 * Canonical VYBES MUSIC database models & typealiases aligned with the
 * complete VYBES Music Streaming Platform architecture.
 */
typealias MusicPlaylist = VybesPlaylist
typealias ListeningHistory = SavedMusicTrack
typealias MusicLike = SavedMusicTrack
typealias MusicDownload = OfflineMusicEntry
typealias MusicLyrics = TrackLyricsDocument

enum class VybesAudioQualityTier(
    val id: String,
    val label: String,
    val targetBitrateKbps: Int?
) {
    AUTO("AUTO", "Auto (Adaptive)", null),
    LOW_64("LOW_64", "64 kbps · Data Saver", 64),
    STANDARD_128("STANDARD_128", "128 kbps · Standard", 128),
    HIGH_256("HIGH_256", "256 kbps · High", 256),
    ULTRA_320("ULTRA_320", "320 kbps · Studio", 320),
    ORIGINAL("ORIGINAL", "Original Source", null);

    companion object {
        val ALL_IDS: Set<String> = setOf(
            "AUTO", "LOW_64", "STANDARD_128", "HIGH_256", "ULTRA_320", "ORIGINAL", "LOSSLESS_FLAC"
        )

        fun fromId(id: String?): VybesAudioQualityTier = when (id?.uppercase()) {
            "AUTO" -> AUTO
            "LOW_64" -> LOW_64
            "STANDARD_128" -> STANDARD_128
            "HIGH_256" -> HIGH_256
            "ULTRA_320" -> ULTRA_320
            "ORIGINAL", "LOSSLESS_FLAC" -> ORIGINAL
            else -> AUTO
        }
    }
}

enum class PlaylistCollaboratorRole(val label: String) {
    OWNER("Owner"),
    EDITOR("Editor"),
    INVITED_COLLABORATOR("Collaborator"),
    VIEWER("Viewer"),
    NONE("No Access")
}

@Keep
@IgnoreExtraProperties
data class MusicGenre(
    @DocumentId val id: String = "",
    val name: String = "",
    val slug: String = "",
    val description: String = "",
    val accentHex: String = "#7C3AED",
    val coverUrl: String = "",
    val featured: Boolean = false,
    val active: Boolean = true,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PlaylistTrack(
    @DocumentId val id: String = "",
    val playlistId: String = "",
    val trackId: String = "",
    val title: String = "",
    val artistName: String = "",
    val albumTitle: String = "",
    val artworkUrl: String = "",
    val durationMs: Long = 0L,
    val position: Int = 0,
    val addedByUid: String = "",
    val addedByUsername: String = "",
    @ServerTimestamp val addedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicQueue(
    @DocumentId val id: String = "active",
    val userId: String = "",
    val currentTrackId: String = "",
    val trackIds: List<String> = emptyList(),
    val currentIndex: Int = 0,
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: String = "OFF",
    val qualityTier: String = "AUTO",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicRecommendation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sectionType: String = "MADE_FOR_YOU",
    val title: String = "",
    val reason: String = "",
    val trackIds: List<String> = emptyList(),
    val score: Double = 0.0,
    @ServerTimestamp val generatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicActivity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val avatarUrl: String = "",
    val activityType: String = "NOW_PLAYING", // NOW_PLAYING, LIKED_TRACK, SHARED_PLAYLIST, FOLLOWED_ARTIST
    val trackId: String = "",
    val trackTitle: String = "",
    val artistName: String = "",
    val albumTitle: String = "",
    val artworkUrl: String = "",
    val playlistId: String = "",
    val playlistTitle: String = "",
    val visibility: String = "PUBLIC", // PUBLIC, FOLLOWERS, SELECTED_FRIENDS, PRIVATE
    val allowedViewerUids: List<String> = emptyList(),
    val active: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AudioProcessingJob(
    @DocumentId val id: String = "",
    val trackId: String = "",
    val trackTitle: String = "",
    val artistName: String = "",
    val adminUid: String = "",
    val sourceFileName: String = "",
    val sourceFormat: String = "",
    val sourceMimeType: String = "",
    val sourceSizeBytes: Long = 0L,
    val sourceBitrateKbps: Int = 0,
    val detectedDurationMs: Long = 0L,
    val sha256Checksum: String = "",
    val status: String = "QUEUED", // QUEUED, VALIDATING, TRANSCODING, PACKAGING_HLS, COMPLETED, FAILED
    val progressPercent: Int = 0,
    val targetVariants: List<String> = emptyList(),
    val generatedVariants: Map<String, String> = emptyMap(),
    val hlsMasterManifestUrl: String = "",
    val thumbnailArtworkUrl: String = "",
    val ffmpegCommandSpec: String = "",
    val errorMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicAuditLog(
    @DocumentId val id: String = "",
    val adminUid: String = "",
    val adminEmail: String = "",
    val action: String = "", // TRACK_UPLOADED, TRACK_PUBLISHED, TRACK_UNPUBLISHED, TRACK_DELETED, ALBUM_CREATED, GENRE_SAVED, LYRICS_UPDATED, PROCESSING_JOB_STARTED
    val targetType: String = "TRACK", // TRACK, ALBUM, ARTIST, GENRE, LYRICS, LICENSE, PROCESSING_JOB
    val targetId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class OfflineStorageSummary(
    val downloadedTrackCount: Int = 0,
    val totalBytesUsed: Long = 0L,
    val verifiedTrackCount: Int = 0,
    val pausedTrackCount: Int = 0
) {
    val totalMegabytes: Double get() = totalBytesUsed / (1024.0 * 1024.0)
}
