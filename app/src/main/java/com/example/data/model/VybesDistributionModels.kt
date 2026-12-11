package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class MusicLabel(
    @DocumentId val id: String = "",
    val name: String = "",
    val country: String = "Global",
    val ddexPartyId: String = "",
    val contactEmail: String = "",
    val verified: Boolean = false,
    val active: Boolean = true,
    val catalogCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicDistributor(
    @DocumentId val id: String = "",
    val name: String = "",
    val ddexPartyId: String = "",
    val partnerType: String = "DISTRIBUTOR", // RECORD_LABEL, DISTRIBUTOR, AGGREGATOR, LICENSED_PROVIDER, INDEPENDENT_ARTIST
    val deliveryMethod: String = "DDEX_ERN_API", // DDEX_ERN_API, SFTP_FEED, AGGREGATOR_WEBHOOK, DIRECT_STUDIO
    val countriesServed: List<String> = listOf("GLOBAL"),
    val verified: Boolean = false,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DistributionPartner(
    @DocumentId val id: String = "",
    val name: String = "",
    val ddexPartyId: String = "",
    val partnerType: String = "DISTRIBUTOR", // RECORD_LABEL, DISTRIBUTOR, AGGREGATOR, LICENSED_PROVIDER, INDEPENDENT_ARTIST
    val deliveryMethod: String = "DDEX_ERN_API", // DDEX_ERN_API, SFTP_FEED, AGGREGATOR_WEBHOOK, DIRECT_STUDIO
    val endpointOrHost: String = "",
    val webhookSecretHash: String = "",
    val authScheme: String = "HMAC_SHA256",
    val authorizedTerritories: List<String> = listOf("GLOBAL"),
    val active: Boolean = true,
    val verified: Boolean = true,
    val deliveriesCount: Long = 0L,
    val failedDeliveriesCount: Long = 0L,
    val lastDeliveryEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicTerritory(
    @DocumentId val id: String = "",
    val isoCode: String = "GLOBAL", // ISO 3166-1 alpha-2 (IN, US, GB, KR, JP, etc.) or GLOBAL
    val countryName: String = "Global",
    val primaryLanguages: List<String> = emptyList(),
    val defaultTimezone: String = "UTC",
    val streamingEnabled: Boolean = true
)

@Keep
@IgnoreExtraProperties
data class MusicLicence(
    @DocumentId val id: String = "",
    val agreementId: String = "",
    val licensorName: String = "",
    val licenseeName: String = "VYBES MUSIC",
    val licenseScope: String = "STREAMING_FREE_AD_FREE",
    val authorizedTerritories: List<String> = emptyList(),
    val excludedTerritories: List<String> = emptyList(),
    val streamingAllowed: Boolean = true,
    val downloadAllowed: Boolean = false,
    val royaltyTerms: String = "REVENUE_SHARE_PER_STREAM",
    val startEpochMs: Long = 0L,
    val expirationEpochMs: Long = 0L, // 0 means perpetual/no fixed expiry
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicRights(
    @DocumentId val id: String = "",
    val trackId: String = "",
    val releaseId: String = "",
    val isrc: String = "",
    val recordingRightsHolder: String = "",
    val compositionRightsHolder: String = "",
    val publishingRightsHolder: String = "",
    val licensingAgreementId: String = "",
    val licenceId: String = "",
    val authorizedTerritories: List<String> = emptyList(),
    val excludedTerritories: List<String> = emptyList(),
    val permittedUsage: List<String> = listOf("ON_DEMAND_STREAM"),
    val streamingPermissions: Boolean = false,
    val downloadPermissions: Boolean = false,
    val startDateEpochMs: Long = 0L,
    val expirationDateEpochMs: Long = 0L,
    val takedownStatus: String = "NONE", // NONE, REQUESTED, ACTIVE_TAKEDOWN
    val royaltyTerms: String = "STANDARD_STREAMING",
    val verified: Boolean = false,
    val verifiedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicAsset(
    @DocumentId val id: String = "",
    val trackId: String = "",
    val assetType: String = "AUDIO", // AUDIO, ARTWORK, LYRICS
    val qualityTier: String = "HIGH_256", // STANDARD_128, HIGH_256, LOSSLESS_FLAC, ARTWORK_HD
    val mimeType: String = "audio/aac",
    val storageUrl: String = "",
    val sha256Checksum: String = "",
    val sizeBytes: Long = 0L,
    val bitrateKbps: Int = 256,
    val rangeRequestsSupported: Boolean = true,
    val verified: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MusicRelease(
    @DocumentId val id: String = "",
    val deliveryId: String = "",
    val partnerId: String = "",
    val labelId: String = "",
    val distributorId: String = "",
    val upc: String = "",
    val title: String = "",
    val primaryArtistId: String = "",
    val primaryArtistName: String = "",
    val releaseType: String = "SINGLE", // SINGLE, EP, ALBUM, COMPILATION, SOUNDTRACK, PODCAST
    val genre: String = "Pop",
    val language: String = "English",
    val country: String = "Global",
    val artworkUrl: String = "",
    val releaseDate: String = "2026-01-01",
    val releaseTimestampEpochMs: Long = 0L,
    val releaseTimezone: String = "UTC",
    val authorizedTerritories: List<String> = emptyList(),
    val trackIds: List<String> = emptyList(),
    val status: String = "PENDING_VERIFICATION", // PENDING_VERIFICATION, SCHEDULED, PUBLISHED, REJECTED, TAKEDOWN, EXPIRED
    val rightsVerified: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReleaseDelivery(
    @DocumentId val id: String = "",
    val partnerId: String = "",
    val partnerName: String = "",
    val deliveryMethod: String = "DDEX_ERN_API",
    val ddexMessageId: String = "",
    val messageType: String = "NEW_RELEASE", // NEW_RELEASE, UPDATE, TAKEDOWN
    val upc: String = "",
    val releaseTitle: String = "",
    val payloadChecksum: String = "",
    val signatureValid: Boolean = false,
    val status: String = "QUEUED", // QUEUED, PROCESSING, PUBLISHED, SCHEDULED, DUPLICATE_UPDATED, FAILED, REJECTED
    val failureReason: String = "",
    val retryCount: Int = 0,
    val receivedAtEpochMs: Long = 0L,
    val processedAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class IngestionJob(
    @DocumentId val id: String = "",
    val deliveryId: String = "",
    val partnerId: String = "",
    val partnerName: String = "",
    val releaseTitle: String = "",
    val currentStep: Int = 0,
    val totalSteps: Int = 15,
    val status: String = "QUEUED", // QUEUED, RUNNING, PUBLISHED, SCHEDULED, DUPLICATE_MERGED, RETRY_SCHEDULED, FAILED
    val errorCode: String = "",
    val errorMessage: String = "",
    val retryCount: Int = 0,
    val maxRetries: Int = 3,
    val nextRetryEpochMs: Long = 0L,
    val stepLogs: List<String> = emptyList(),
    val createdTrackIds: List<String> = emptyList(),
    val startedAtEpochMs: Long = 0L,
    val completedAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CatalogueUpdate(
    @DocumentId val id: String = "",
    val partnerId: String = "",
    val targetTrackId: String = "",
    val targetAlbumId: String = "",
    val isrc: String = "",
    val upc: String = "",
    val updateType: String = "METADATA_REFRESH", // METADATA_REFRESH, DUPLICATE_MERGED, RIGHTS_EXTENDED, TERRITORY_UPDATE, SCHEDULE_CHANGED
    val summary: String = "",
    val status: String = "APPLIED", // PENDING_REVIEW, APPLIED, REJECTED
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TakedownRequest(
    @DocumentId val id: String = "",
    val requesterUid: String = "",
    val partnerId: String = "",
    val requesterName: String = "",
    val trackId: String = "",
    val releaseId: String = "",
    val isrc: String = "",
    val reason: String = "",
    val legalNoticeRef: String = "",
    val status: String = "OPEN", // OPEN, EXECUTED, REJECTED
    val executedByUid: String = "",
    val executedAtEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class GlobalCatalogueSummary(
    val totalSongs: Int = 0,
    val totalAlbums: Int = 0,
    val totalArtists: Int = 0,
    val totalLabels: Int = 0,
    val totalDistributors: Int = 0,
    val newReleasesToday: Int = 0,
    val newReleasesThisWeek: Int = 0,
    val pendingReleases: Int = 0,
    val scheduledReleases: Int = 0,
    val failedDeliveries: Int = 0,
    val duplicateReleases: Int = 0,
    val rightsVerifiedCount: Int = 0,
    val rightsUnverifiedCount: Int = 0,
    val expiringLicencesCount: Int = 0,
    val openTakedownRequests: Int = 0
)

data class NewReleaseDiscoveryBundle(
    val today: List<VybesTrack> = emptyList(),
    val thisWeek: List<VybesTrack> = emptyList(),
    val thisMonth: List<VybesTrack> = emptyList(),
    val newSingles: List<VybesTrack> = emptyList(),
    val newAlbums: List<MusicAlbum> = emptyList(),
    val newEps: List<MusicAlbum> = emptyList(),
    val trendingNewMusic: List<VybesTrack> = emptyList(),
    val upcomingReleases: List<VybesTrack> = emptyList(),
    val regionalNewReleases: List<VybesTrack> = emptyList(),
    val fromFollowedArtists: List<VybesTrack> = emptyList()
)
