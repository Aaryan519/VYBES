package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val bio: String = "",
    val website: String = "",
    val avatarUrl: String = "",
    val coverUrl: String = "",
    val verified: Boolean = false,
    val accountPrivate: Boolean = false,
    val suspended: Boolean = false,
    val listeningVisibility: String = "PUBLIC",
    val listeningAllowedUids: List<String> = emptyList(),
    val onlineVisible: Boolean = true,
    val followersCount: Long = 0L,
    val followingCount: Long = 0L,
    val postsCount: Long = 0L,
    val spotifyConnected: Boolean = false,
    val nowPlayingTitle: String = "",
    val nowPlayingArtist: String = "",
    val nowPlayingAlbumArt: String = "",
    val nowPlayingSpotifyUrl: String = "",
    val nowPlayingActive: Boolean = false,
    val favoriteGenres: List<String> = emptyList(),
    val favoriteTracks: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserPrivateSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val dateOfBirth: String = "",
    val gender: String = "",
    val blockedUids: List<String> = emptyList(),
    val restrictedUids: List<String> = emptyList(),
    val closeFriendUids: List<String> = emptyList(),
    val storyVisibility: String = "PUBLIC",
    val notifyLikes: Boolean = true,
    val notifyComments: Boolean = true,
    val notifyFollows: Boolean = true,
    val notifyMessages: Boolean = true,
    val notifyCommunities: Boolean = true,
    val themeMode: String = "DARK",
    val language: String = "English",
    val onboardingCompleted: Boolean = false,
    val collectListeningHistory: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedPost(
    @DocumentId val id: String = "",
    val userId: String = "",
    val postId: String = "",
    val authorUsername: String = "",
    val mediaUrl: String = "",
    val caption: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LikedPost(
    @DocumentId val id: String = "",
    val userId: String = "",
    val postId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FollowEdge(
    @DocumentId val id: String = "",
    val userId: String = "",
    val targetUserId: String = "",
    val targetUsername: String = "",
    val targetDisplayName: String = "",
    val targetAvatarUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VybesPost(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorDisplayName: String = "",
    val authorAvatarUrl: String = "",
    val authorVerified: Boolean = false,
    val mediaType: String = "PHOTO",
    val mediaUrl: String = "",
    val mediaUrls: List<String> = emptyList(),
    val videoUrl: String = "",
    val caption: String = "",
    val hashtags: List<String> = emptyList(),
    val location: String = "",
    val trackTitle: String = "",
    val trackArtist: String = "",
    val trackAlbumArt: String = "",
    val trackSpotifyUrl: String = "",
    val likesCount: Long = 0L,
    val commentsCount: Long = 0L,
    val sharesCount: Long = 0L,
    val viewsCount: Long = 0L,
    val pinned: Boolean = false,
    val hideLikeCount: Boolean = false,
    val commentsDisabled: Boolean = false,
    val visibility: String = "PUBLIC",
    val status: String = "ACTIVE",
    val sourcePlatform: String = "VYBES",
    val originalContentId: String = "",
    val migrationJobId: String = "",
    val duplicateId: String = "",
    val originalCreatedAtEpochMs: Long = 0L,
    val visibilityReviewed: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PostComment(
    @DocumentId val id: String = "",
    val postId: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorAvatarUrl: String = "",
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VybesStory(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorAvatarUrl: String = "",
    val mediaUrl: String = "",
    val mediaType: String = "PHOTO",
    val overlayText: String = "",
    val stickerTag: String = "",
    val trackTitle: String = "",
    val trackArtist: String = "",
    val trackAlbumArt: String = "",
    val trackSpotifyUrl: String = "",
    val visibility: String = "PUBLIC",
    val status: String = "ACTIVE",
    val viewerUids: List<String> = emptyList(),
    val reactionsCount: Long = 0L,
    val expiresAt: Timestamp? = null,
    val sourcePlatform: String = "VYBES",
    val originalContentId: String = "",
    val migrationJobId: String = "",
    val duplicateId: String = "",
    val originalCreatedAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VybesPlaylist(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerUsername: String = "",
    val title: String = "",
    val description: String = "",
    val coverUrl: String = "",
    val spotifyUrl: String = "",
    val genre: String = "Pop",
    val collaborative: Boolean = false,
    val editorUids: List<String> = emptyList(),
    val invitedCollaboratorUids: List<String> = emptyList(),
    val viewerUids: List<String> = emptyList(),
    val tracks: List<String> = emptyList(),
    val visibility: String = "PUBLIC",
    val likesCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun roleForUser(uid: String?): PlaylistCollaboratorRole {
        if (uid.isNullOrBlank()) return PlaylistCollaboratorRole.NONE
        return when {
            ownerId == uid -> PlaylistCollaboratorRole.OWNER
            uid in editorUids -> PlaylistCollaboratorRole.EDITOR
            uid in invitedCollaboratorUids -> PlaylistCollaboratorRole.INVITED_COLLABORATOR
            uid in viewerUids || visibility == "PUBLIC" -> PlaylistCollaboratorRole.VIEWER
            else -> PlaylistCollaboratorRole.NONE
        }
    }

    fun canUserEditTracks(uid: String?): Boolean {
        val role = roleForUser(uid)
        return role == PlaylistCollaboratorRole.OWNER ||
            role == PlaylistCollaboratorRole.EDITOR ||
            (collaborative && role == PlaylistCollaboratorRole.INVITED_COLLABORATOR)
    }
}

@Keep
@IgnoreExtraProperties
data class MusicCommunity(
    @DocumentId val id: String = "",
    val creatorId: String = "",
    val creatorUsername: String = "",
    val name: String = "",
    val genre: String = "",
    val description: String = "",
    val coverUrl: String = "",
    val featuredPlaylistUrl: String = "",
    val memberCount: Long = 0L,
    val memberUids: List<String> = emptyList(),
    val status: String = "ACTIVE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CommunityDiscussion(
    @DocumentId val id: String = "",
    val communityId: String = "",
    val authorId: String = "",
    val authorUsername: String = "",
    val authorAvatarUrl: String = "",
    val body: String = "",
    val trackTitle: String = "",
    val trackArtist: String = "",
    val trackSpotifyUrl: String = "",
    val likesCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ListeningRoom(
    @DocumentId val id: String = "",
    val hostId: String = "",
    val hostUsername: String = "",
    val title: String = "",
    val genre: String = "",
    val currentTrackTitle: String = "",
    val currentTrackArtist: String = "",
    val currentTrackAlbumArt: String = "",
    val currentTrackSpotifyUrl: String = "",
    val queue: List<String> = emptyList(),
    val participantUids: List<String> = emptyList(),
    val participantNames: List<String> = emptyList(),
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomMessage(
    @DocumentId val id: String = "",
    val roomId: String = "",
    val senderId: String = "",
    val senderUsername: String = "",
    val text: String = "",
    val trackTitle: String = "",
    val trackArtist: String = "",
    val trackSpotifyUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val title: String = "",
    val groupChat: Boolean = false,
    val participantUids: List<String> = emptyList(),
    val participantNames: List<String> = emptyList(),
    val lastMessageText: String = "",
    val lastSenderId: String = "",
    val typingUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DirectMessage(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val participantUids: List<String> = emptyList(),
    val senderId: String = "",
    val senderUsername: String = "",
    val text: String = "",
    val mediaUrl: String = "",
    val voiceNoteSeconds: Long = 0L,
    val trackTitle: String = "",
    val trackArtist: String = "",
    val trackAlbumArt: String = "",
    val trackSpotifyUrl: String = "",
    val replyToText: String = "",
    val reaction: String = "",
    val readByUids: List<String> = emptyList(),
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NotificationItem(
    @DocumentId val id: String = "",
    val recipientId: String = "",
    val actorId: String = "",
    val actorUsername: String = "",
    val actorAvatarUrl: String = "",
    val type: String = "LIKE",
    val message: String = "",
    val targetId: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ModerationReport(
    @DocumentId val id: String = "",
    val reporterId: String = "",
    val reporterUsername: String = "",
    val targetType: String = "POST",
    val targetId: String = "",
    val targetLabel: String = "",
    val reason: String = "",
    val status: String = "OPEN",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StoryHighlight(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerUsername: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val caption: String = "",
    val trackTitle: String = "",
    val trackArtist: String = "",
    val trackSpotifyUrl: String = "",
    val mediaUrls: List<String> = emptyList(),
    val sourcePlatform: String = "VYBES",
    val originalContentId: String = "",
    val migrationJobId: String = "",
    val duplicateId: String = "",
    val originalCreatedAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserNote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val avatarUrl: String = "",
    val text: String = "",
    val trackTitle: String = "",
    val trackArtist: String = "",
    val trackSpotifyUrl: String = "",
    val visibility: String = "FOLLOWERS",
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TeamMember(
    @DocumentId val id: String = "",
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val role: String = "MODERATOR",
    val addedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppControlConfig(
    @DocumentId val id: String = "",
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "VYBES is currently undergoing scheduled maintenance. Please check back shortly.",
    val announcementBanner: String = "",
    val allowNewPosts: Boolean = true,
    val allowStories: Boolean = true,
    val allowReels: Boolean = true,
    val allowMessaging: Boolean = true,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedMusicTrack(
    @DocumentId val id: String = "",
    val userId: String = "",
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val albumName: String = "",
    val albumArtUrl: String = "",
    val spotifyUrl: String = "",
    val previewUrl: String = "",
    val durationMs: Long = 0L,
    val source: String = "VYBES",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ProfileVisit(
    @DocumentId val id: String = "",
    val targetUserId: String = "",
    val visitorId: String = "",
    val visitorUsername: String = "",
    val visitorDisplayName: String = "",
    val visitorAvatarUrl: String = "",
    val visitCount: Long = 1L,
    @ServerTimestamp val firstVisitedAt: Timestamp? = null,
    @ServerTimestamp val lastVisitedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallSession(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val participantUids: List<String> = emptyList(),
    val callerId: String = "",
    val callerUsername: String = "",
    val callerAvatarUrl: String = "",
    val calleeId: String = "",
    val calleeUsername: String = "",
    val calleeAvatarUrl: String = "",
    val callType: String = "VOICE",
    val status: String = "RINGING",
    val durationSeconds: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VybesTrack(
    @DocumentId val id: String = "",
    val title: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val featuredArtists: List<String> = emptyList(),
    val collaboratorIds: List<String> = emptyList(),
    val albumId: String = "",
    val albumTitle: String = "",
    val artworkUrl: String = "",
    val audioUrl: String = "",
    val fullAudioUrl: String = "",
    val previewAudioUrl: String = "",
    val fallbackAudioUrls: List<String> = emptyList(),
    val qualityUrls: Map<String, String> = emptyMap(),
    val streamType: String = STREAM_TYPE_FULL_LENGTH,
    val audioProvider: String = "",
    val durationMs: Long = 0L,
    val genre: String = "Electronic",
    val mood: String = "Chill",
    val region: String = "Global",
    val country: String = "Global",
    val language: String = "English",
    val category: String = "SONG",
    val isrc: String = "",
    val upc: String = "",
    val explicit: Boolean = false,
    val audioQuality: String = "HIGH_256",
    val availableQualities: List<String> = listOf("STANDARD_128", "HIGH_256"),
    val authorizedTerritories: List<String> = listOf("GLOBAL"),
    val releaseTimestampEpochMs: Long = 0L,
    val releaseTimezone: String = "UTC",
    val licenseExpiresAtEpochMs: Long = 0L,
    val streamingAllowed: Boolean = true,
    val downloadAllowed: Boolean = false,
    val takedownActive: Boolean = false,
    val rightsId: String = "",
    val labelId: String = "",
    val recordLabel: String = "",
    val distributorId: String = "",
    val audioFingerprint: String = "",
    val hlsManifestUrl: String = "",
    val sourceFormat: String = "",
    val sourceBitrateKbps: Int = 0,
    val processingJobId: String = "",
    val sha256Checksum: String = "",
    val lyricsLrc: String = "",
    val lyricsPlain: String = "",
    val lyricsRomanized: String = "",
    val lyricsAuthorized: Boolean = false,
    val lyricsProvider: String = "",
    val songwriterCredits: List<String> = emptyList(),
    val lyricsTranslations: Map<String, String> = emptyMap(),
    val licenseType: String = "ORIGINAL_ARTIST",
    val licenseUrl: String = "",
    val attributionText: String = "",
    val commercialStreamingAllowed: Boolean = false,
    val copyrightOwner: String = "",
    val rightsVerified: Boolean = false,
    val status: String = "PENDING_REVIEW",
    val playsCount: Long = 0L,
    val likesCount: Long = 0L,
    val uploaderUid: String = "",
    val releaseDate: String = "2026-01-01",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isOriginalCatalogTrack(): Boolean = audioUrl.startsWith("vybes://original/")

    fun isPreviewOnly(): Boolean {
        if (isOriginalCatalogTrack()) return false
        if (fullAudioUrl.isNotBlank() && !isKnownPreviewStreamUrl(fullAudioUrl)) return false
        if (streamType.equals(STREAM_TYPE_PREVIEW_30S, ignoreCase = true)) return true
        return isKnownPreviewStreamUrl(audioUrl)
    }

    fun isFullLengthStream(): Boolean {
        if (streamType.equals(STREAM_TYPE_METADATA_ONLY, ignoreCase = true)) return false
        if (audioProvider == "YOUTUBE_OFFICIAL_API" || id.startsWith("yt_track_")) return false
        return !isPreviewOnly() && primaryStreamUrl().isNotBlank()
    }

    /**
     * Never falls back to 30-second preview URLs (Deezer / Apple iTunes / Spotify previews).
     */
    fun primaryStreamUrl(): String =
        fullAudioUrl.takeIf { it.isNotBlank() && !isKnownPreviewStreamUrl(it) }
            ?: audioUrl.takeIf { it.isNotBlank() && !isKnownPreviewStreamUrl(it) }.orEmpty()

    fun resolvedStreamUrlForQuality(qualityTier: String): String {
        if (qualityTier.equals("AUTO", ignoreCase = true) && hlsManifestUrl.isNotBlank() && !isKnownPreviewStreamUrl(hlsManifestUrl)) {
            return hlsManifestUrl
        }
        if (qualityTier.equals("ORIGINAL", ignoreCase = true) || qualityTier.equals("LOSSLESS_FLAC", ignoreCase = true)) {
            return qualityUrls["ORIGINAL"]?.takeIf { it.isNotBlank() && !isKnownPreviewStreamUrl(it) }
                ?: qualityUrls["LOSSLESS_FLAC"]?.takeIf { it.isNotBlank() && !isKnownPreviewStreamUrl(it) }
                ?: primaryStreamUrl()
        }
        return qualityUrls[qualityTier]?.takeIf { it.isNotBlank() && !isKnownPreviewStreamUrl(it) }
            ?: hlsManifestUrl.takeIf { it.isNotBlank() && !isKnownPreviewStreamUrl(it) && qualityTier.equals("AUTO", ignoreCase = true) }
            ?: primaryStreamUrl()
    }

    fun playbackClassification(): PlaybackClassification = when {
        takedownActive -> PlaybackClassification.NOT_AUTHORISED
        isPreviewOnly() -> PlaybackClassification.PREVIEW_ONLY
        audioProvider == "YOUTUBE_OFFICIAL_API" || id.startsWith("yt_track_") ||
            streamType.equals(STREAM_TYPE_METADATA_ONLY, ignoreCase = true) -> PlaybackClassification.METADATA_ONLY
        !streamingAllowed || !rightsVerified -> PlaybackClassification.NOT_AUTHORISED
        isFullLengthStream() -> PlaybackClassification.FULL_LENGTH
        else -> PlaybackClassification.UNAVAILABLE
    }

    /**
     * True only when the track has a valid, permitted playback source for VYBES discovery
     * (either an authorized full-length audio stream or official YouTube player/embed handoff).
     */
    fun hasPermittedDiscoveryPlayback(): Boolean {
        val classification = playbackClassification()
        if (classification == PlaybackClassification.FULL_LENGTH) return true
        return classification == PlaybackClassification.METADATA_ONLY &&
            (audioProvider == "YOUTUBE_OFFICIAL_API" || id.startsWith("yt_track_"))
    }

    fun displayArtists(): String =
        if (featuredArtists.isEmpty()) artistName
        else "$artistName feat. ${featuredArtists.joinToString(", ")}"

    companion object {
        const val STREAM_TYPE_FULL_LENGTH = "FULL_LENGTH"
        const val STREAM_TYPE_PREVIEW_30S = "PREVIEW_30S"
        const val STREAM_TYPE_METADATA_ONLY = "METADATA_ONLY"

        fun isKnownPreviewStreamUrl(url: String): Boolean {
            val lower = url.trim().lowercase()
            if (lower.isEmpty()) return false
            return lower.contains("cdns-preview") ||
                lower.contains("dzcdn.net/stream/") ||
                lower.contains("audio-ssl.itunes.apple.com") ||
                lower.contains("mzstatic.com/itunes-assets/audiopreview") ||
                lower.contains("p.scdn.co/mp3-preview")
        }
    }
}

enum class PlaybackClassification(val displayLabel: String) {
    FULL_LENGTH("FULL LENGTH"),
    PREVIEW_ONLY("PREVIEW ONLY"),
    METADATA_ONLY("METADATA ONLY"),
    UNAVAILABLE("UNAVAILABLE"),
    NOT_AUTHORISED("NOT AUTHORISED")
}

typealias MusicTrack = VybesTrack

@Keep
@IgnoreExtraProperties
data class TrackLyricsDocument(
    @DocumentId val id: String = "",
    val trackId: String = "",
    val trackTitle: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val ownerUid: String = "",
    val syncedLyricsLrc: String = "",
    val plainLyrics: String = "",
    val romanizedLyrics: String = "",
    val language: String = "English",
    val translations: Map<String, String> = emptyMap(),
    val songwriterCredits: List<String> = emptyList(),
    val providerName: String = "VYBES Artist Lyrics Portal",
    val licenseNotice: String = "",
    val status: String = "APPROVED",
    val verifiedRightsHolder: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LyricsSubmission(
    @DocumentId val id: String = "",
    val trackId: String = "",
    val trackTitle: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val submitterUid: String = "",
    val syncedLyricsLrc: String = "",
    val plainLyrics: String = "",
    val romanizedLyrics: String = "",
    val language: String = "English",
    val translationLanguage: String = "",
    val translationText: String = "",
    val songwriterCredits: List<String> = emptyList(),
    val rightsAttested: Boolean = false,
    val status: String = "PENDING_REVIEW",
    val reviewerNotes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicArtist(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val name: String = "",
    val aliases: List<String> = emptyList(),
    val bio: String = "",
    val avatarUrl: String = "",
    val coverUrl: String = "",
    val genre: String = "Electronic",
    val country: String = "Global",
    val languages: List<String> = listOf("English"),
    val labelId: String = "",
    val externalIpiOrIsni: String = "",
    val socialLinks: List<String> = emptyList(),
    val verified: Boolean = false,
    val followersCount: Long = 0L,
    val monthlyListeners: Long = 0L,
    val totalPlays: Long = 0L,
    val strikesCount: Long = 0L,
    val suspended: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicAlbum(
    @DocumentId val id: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val ownerUid: String = "",
    val title: String = "",
    val releaseType: String = "ALBUM",
    val upc: String = "",
    val artworkUrl: String = "",
    val releaseDate: String = "2026-01-01",
    val releaseTimestampEpochMs: Long = 0L,
    val genre: String = "Electronic",
    val language: String = "English",
    val country: String = "Global",
    val labelId: String = "",
    val distributorId: String = "",
    val authorizedTerritories: List<String> = listOf("GLOBAL"),
    val description: String = "",
    val trackIds: List<String> = emptyList(),
    val totalDurationMs: Long = 0L,
    val savesCount: Long = 0L,
    val status: String = "APPROVED",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FollowedArtist(
    @DocumentId val id: String = "",
    val userId: String = "",
    val artistId: String = "",
    val artistName: String = "",
    val artistAvatarUrl: String = "",
    val genre: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedAlbum(
    @DocumentId val id: String = "",
    val userId: String = "",
    val albumId: String = "",
    val albumTitle: String = "",
    val artistName: String = "",
    val artworkUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CopyrightClaim(
    @DocumentId val id: String = "",
    val reporterUid: String = "",
    val reporterUsername: String = "",
    val trackId: String = "",
    val trackTitle: String = "",
    val artistId: String = "",
    val claimantName: String = "",
    val evidenceDetails: String = "",
    val status: String = "OPEN",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class DailyMix(
    val id: String,
    val title: String,
    val subtitle: String,
    val genre: String,
    val coverUrl: String,
    val tracks: List<VybesTrack>
)

data class MusicSearchResult(
    val tracks: List<VybesTrack> = emptyList(),
    val artists: List<MusicArtist> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val playlists: List<VybesPlaylist> = emptyList(),
    val genres: List<String> = emptyList(),
    val moods: List<String> = emptyList(),
    val labels: List<String> = emptyList()
)

/**
 * Provider-normalized track contract (Phase 8) used across all pluggable VYBES MUSIC adapters.
 */
data class NormalizedTrack(
    val trackId: String,
    val title: String,
    val artists: List<String>,
    val album: String,
    val artworkUrl: String,
    val durationMs: Long,
    val language: String,
    val genre: String,
    val releaseDate: String,
    val provider: String,
    val streamType: String,
    val rightsStatus: String,
    val lyricsAvailable: Boolean,
    val recordLabel: String = "",
    val licenseType: String = "",
    val licenseUrl: String = "",
    val attributionText: String = "",
    val commercialStreamingAllowed: Boolean = false,
    val sourceTrack: VybesTrack? = null
)

/**
 * Persisted listener preferences under `/users/{userId}/music_preferences/prefs`.
 */
@Keep
@IgnoreExtraProperties
data class UserMusicPreferences(
    @DocumentId val id: String = "prefs",
    val userId: String = "",
    val preferredLyricsLanguage: String = "Original",
    val showSideBySideTranslation: Boolean = false,
    val showRomanizedLyrics: Boolean = false,
    val preferredAudioQuality: String = "HIGH_256",
    val gaplessPlayback: Boolean = true,
    val personalizedRecommendations: Boolean = true,
    val preferredLanguages: List<String> = listOf("English", "Hindi"),
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/**
 * Followed public playlist reference under `/users/{userId}/followed_playlists/{playlistId}`.
 */
@Keep
@IgnoreExtraProperties
data class FollowedPlaylist(
    @DocumentId val id: String = "",
    val userId: String = "",
    val playlistId: String = "",
    val title: String = "",
    val creatorUsername: String = "",
    val coverUrl: String = "",
    val genre: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

/**
 * Authorized offline cached track record under `/users/{userId}/offline_music/{trackId}`.
 * Only permitted for tracks with `downloadAllowed == true && rightsVerified == true && !takedownActive`.
 */
@Keep
@IgnoreExtraProperties
data class OfflineMusicEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val trackId: String = "",
    val title: String = "",
    val artistName: String = "",
    val albumTitle: String = "",
    val artworkUrl: String = "",
    val durationMs: Long = 0L,
    val qualityTier: String = "HIGH_256",
    val localCacheKey: String = "",
    val sizeBytes: Long = 0L,
    val sha256Checksum: String = "",
    val isPaused: Boolean = false,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val licenseType: String = "ORIGINAL_ARTIST",
    val rightsVerified: Boolean = true,
    val downloadAllowed: Boolean = true,
    @ServerTimestamp val downloadedAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
