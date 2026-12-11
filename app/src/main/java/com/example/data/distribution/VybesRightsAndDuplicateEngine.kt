package com.example.data.distribution

import com.example.data.MediaUtils
import com.example.data.VybesOriginalsCatalog
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.MusicLicence
import com.example.data.model.MusicRights
import com.example.data.model.VybesTrack
import java.text.Normalizer
import java.util.Locale

data class RightsDecision(
    val playable: Boolean,
    val blockCode: String = "",
    val reason: String = "",
    val permittedQualities: List<String> = emptyList(),
    val downloadAllowed: Boolean = false
)

data class AdminApprovalCheck(
    val allowed: Boolean,
    val refusalReason: String = ""
)

data class DuplicateTrackMatch(
    val isDuplicate: Boolean,
    val matchReason: String = "", // ISRC, AUDIO_FINGERPRINT, METADATA_SIMILARITY
    val existingTrack: VybesTrack? = null
)

data class DuplicateAlbumMatch(
    val isDuplicate: Boolean,
    val matchReason: String = "", // UPC, METADATA_SIMILARITY
    val existingAlbum: MusicAlbum? = null
)

data class ArtistIdentityResolution(
    val matchedExisting: MusicArtist?,
    val matchReason: String = "", // IPI_ISNI, NORMALIZED_NAME, ALIAS
    val canonicalName: String
)

/**
 * Mandatory Rights, Licensing, Territory & Release-Time Enforcement Gate.
 *
 * LEGAL INVARIANT:
 * A track MUST NEVER become publicly playable merely because metadata or audio arrived.
 * Even administrators MUST NOT be permitted to override missing legal permissions/rights.
 */
object VybesRightsEngine {

    private val VALID_LICENSE_TYPES = setOf(
        "ORIGINAL_ARTIST",
        "CC_BY",
        "CC_BY_SA",
        "CC_BY_NC",
        "CC_BY_NC_SA",
        "CC_BY_NC_ND",
        "CC_BY_ND",
        "CC0",
        "JAMENDO_NON_COMMERCIAL",
        "AUDIUS_INDEPENDENT",
        "ROYALTY_FREE",
        "LICENSED"
    )

    fun evaluatePlayability(
        track: VybesTrack,
        rights: MusicRights? = null,
        licence: MusicLicence? = null,
        userTerritory: String = "GLOBAL",
        nowEpochMs: Long = System.currentTimeMillis()
    ): RightsDecision {
        // 1. Takedown always wins immediately
        if (track.takedownActive ||
            track.status.equals("TAKEDOWN", ignoreCase = true) ||
            track.status.equals("REMOVED", ignoreCase = true) ||
            rights?.takedownStatus?.equals("ACTIVE_TAKEDOWN", ignoreCase = true) == true
        ) {
            return RightsDecision(false, "TAKEDOWN_ACTIVE", "Track is disabled due to an active rights takedown.")
        }

        // 2. Approval & mandatory rights verification
        if (!track.rightsVerified) {
            return RightsDecision(false, "RIGHTS_UNVERIFIED", "Track lacks verified legal rights and cannot be played.")
        }
        if (track.status.equals("SCHEDULED", ignoreCase = true)) {
            return RightsDecision(false, "RELEASE_SCHEDULED", "Track is scheduled for future release (${track.releaseDate}).")
        }
        if (!track.status.equals("APPROVED", ignoreCase = true)) {
            return RightsDecision(false, "NOT_APPROVED", "Track status is ${track.status}; only approved verified tracks can stream.")
        }
        if (track.copyrightOwner.trim().length < 2 || track.licenseType.uppercase(Locale.US) !in VALID_LICENSE_TYPES) {
            return RightsDecision(false, "MISSING_COPYRIGHT_OWNER", "Track is missing valid copyright/licensing attribution.")
        }

        // 3. Audio URL integrity check
        if (!MediaUtils.isPlayableAudioUrl(track.audioUrl)) {
            return RightsDecision(false, "INVALID_AUDIO_ASSET", "Track audio asset URL is invalid or unsafe.")
        }

        // 4. Timezone-aware scheduled release gate
        if (track.releaseTimestampEpochMs > 0L && nowEpochMs < track.releaseTimestampEpochMs) {
            return RightsDecision(
                playable = false,
                blockCode = "BEFORE_RELEASE_TIME",
                reason = "Track is locked until its scheduled release time (${track.releaseDate} ${track.releaseTimezone})."
            )
        }

        // 5. Streaming permission check
        val streamingPermitted = track.streamingAllowed &&
            (rights == null || (rights.verified && rights.streamingPermissions)) &&
            (licence == null || (licence.active && licence.streamingAllowed))
        if (!streamingPermitted) {
            return RightsDecision(false, "STREAMING_NOT_PERMITTED", "Active streaming permission is not granted for this track.")
        }

        // 6. Rights & licence validity window (start & expiration)
        val startEpoch = maxOf(rights?.startDateEpochMs ?: 0L, licence?.startEpochMs ?: 0L)
        if (startEpoch > 0L && nowEpochMs < startEpoch) {
            return RightsDecision(false, "LICENCE_NOT_STARTED", "Licence validity period has not started yet.")
        }
        val expirationCandidates = listOf(
            track.licenseExpiresAtEpochMs,
            rights?.expirationDateEpochMs ?: 0L,
            licence?.expirationEpochMs ?: 0L
        ).filter { it > 0L }
        val earliestExpiry = expirationCandidates.minOrNull() ?: 0L
        if (earliestExpiry > 0L && nowEpochMs >= earliestExpiry) {
            return RightsDecision(false, "LICENCE_EXPIRED", "Track licence has expired; playback is automatically disabled.")
        }

        // 7. Territory availability enforcement
        val isoTerritory = VybesOriginalsCatalog.countryToIsoCode(userTerritory)
        val allowedTerritories = when {
            rights != null && rights.authorizedTerritories.isNotEmpty() -> rights.authorizedTerritories
            licence != null && licence.authorizedTerritories.isNotEmpty() -> licence.authorizedTerritories
            else -> track.authorizedTerritories
        }.map { it.trim().uppercase(Locale.US) }.filter { it.isNotBlank() }

        val excludedTerritories = (
            (rights?.excludedTerritories ?: emptyList()) + (licence?.excludedTerritories ?: emptyList())
        ).map { it.trim().uppercase(Locale.US) }.toSet()

        if (allowedTerritories.isEmpty()) {
            return RightsDecision(false, "NO_AUTHORIZED_TERRITORIES", "No authorized territories are defined for this track.")
        }
        if (isoTerritory != "GLOBAL" && isoTerritory in excludedTerritories) {
            return RightsDecision(false, "TERRITORY_EXCLUDED", "Track is excluded from streaming in territory $isoTerritory.")
        }
        val globallyAllowed = "GLOBAL" in allowedTerritories || "WORLDWIDE" in allowedTerritories
        if (!globallyAllowed && isoTerritory != "GLOBAL" && isoTerritory !in allowedTerritories) {
            return RightsDecision(
                playable = false,
                blockCode = "TERRITORY_RESTRICTED",
                reason = "Track is not licensed for streaming in territory $isoTerritory."
            )
        }

        val qualities = track.availableQualities.ifEmpty { listOf(track.audioQuality.ifBlank { "HIGH_256" }) }
        val downloadOk = track.downloadAllowed &&
            (rights == null || rights.downloadPermissions) &&
            (licence == null || licence.downloadAllowed)

        return RightsDecision(
            playable = true,
            permittedQualities = qualities,
            downloadAllowed = downloadOk
        )
    }

    /**
     * Enforces the strict legal policy that EVEN ADMINISTRATORS cannot approve or publish
     * a track when legal permissions, rights attribution, or valid licensing are missing.
     */
    fun canAdminApproveTrack(
        track: VybesTrack,
        rights: MusicRights? = null,
        licence: MusicLicence? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ): AdminApprovalCheck {
        if (track.takedownActive || rights?.takedownStatus.equals("ACTIVE_TAKEDOWN", ignoreCase = true)) {
            return AdminApprovalCheck(false, "Cannot approve: an active takedown order applies to this track.")
        }
        if (track.copyrightOwner.trim().length < 2) {
            return AdminApprovalCheck(false, "Cannot approve: copyright/recording rights holder is missing.")
        }
        if (track.licenseType.uppercase(Locale.US) !in VALID_LICENSE_TYPES) {
            return AdminApprovalCheck(false, "Cannot approve: invalid license type '${track.licenseType}'.")
        }
        if (!track.streamingAllowed) {
            return AdminApprovalCheck(false, "Cannot approve: streaming permission is not granted.")
        }
        if (track.authorizedTerritories.isEmpty()) {
            return AdminApprovalCheck(false, "Cannot approve: at least one authorized territory must be verified.")
        }
        if (!MediaUtils.isPlayableAudioUrl(track.audioUrl)) {
            return AdminApprovalCheck(false, "Cannot approve: authorized playable audio asset is missing.")
        }
        if (rights != null) {
            if (!rights.verified || !rights.streamingPermissions ||
                rights.recordingRightsHolder.isBlank() ||
                rights.licensingAgreementId.isBlank() ||
                rights.authorizedTerritories.isEmpty()
            ) {
                return AdminApprovalCheck(
                    false,
                    "Cannot approve: legal MusicRights verification, agreement ID, or streaming permission is incomplete."
                )
            }
            if (rights.expirationDateEpochMs > 0L && nowEpochMs >= rights.expirationDateEpochMs) {
                return AdminApprovalCheck(false, "Cannot approve: licensing agreement has already expired.")
            }
        } else if (track.licenseType.equals("LICENSED", ignoreCase = true) && !track.rightsVerified) {
            return AdminApprovalCheck(
                false,
                "Cannot approve third-party licensed track without verified MusicRights documentation."
            )
        }
        if (licence != null) {
            if (!licence.active || !licence.streamingAllowed) {
                return AdminApprovalCheck(false, "Cannot approve: associated MusicLicence is inactive or forbids streaming.")
            }
            if (licence.expirationEpochMs > 0L && nowEpochMs >= licence.expirationEpochMs) {
                return AdminApprovalCheck(false, "Cannot approve: associated MusicLicence is expired.")
            }
        }
        if (track.licenseExpiresAtEpochMs > 0L && nowEpochMs >= track.licenseExpiresAtEpochMs) {
            return AdminApprovalCheck(false, "Cannot approve: track licence expiration timestamp has passed.")
        }
        return AdminApprovalCheck(true)
    }

    fun validateIncomingDeal(deal: ParsedDdexDeal, nowEpochMs: Long): Pair<Boolean, String> {
        if (deal.takedownFlag) return true to ""
        if (deal.licensingAgreementId.isBlank()) {
            return false to "Missing licensing agreement ID in DDEX DealList."
        }
        if (deal.recordingRightsHolder.trim().length < 2) {
            return false to "Missing recording rights holder in DDEX DealList."
        }
        if (!deal.streamingAllowed) {
            return false to "Streaming permission is explicitly false or missing."
        }
        if (deal.authorizedTerritories.isEmpty()) {
            return false to "Authorized territory list is empty."
        }
        if (deal.expirationEpochMs > 0L && nowEpochMs >= deal.expirationEpochMs) {
            return false to "Licence validity period is already expired."
        }
        return true to ""
    }
}

/**
 * Intelligent Duplicate Detection across multiple distribution partners using:
 * 1. Exact ISRC match
 * 2. Audio fingerprint hash match
 * 3. Unicode-normalized Track Title + Artist + Album similarity
 * 4. UPC/EAN & normalized album matching
 */
object VybesDuplicateDetector {

    fun normalizeKey(value: String): String {
        val nfkc = Normalizer.normalize(value.trim(), Normalizer.Form.NFKC)
        return nfkc
            .lowercase(Locale.US)
            .replace(Regex("[\\p{Punct}\\s]+"), " ")
            .trim()
    }

    fun detectDuplicateTrack(
        candidateTitle: String,
        candidateArtist: String,
        candidateAlbum: String,
        candidateIsrc: String,
        candidateFingerprint: String,
        existingTracks: List<VybesTrack>
    ): DuplicateTrackMatch {
        val normIsrc = DdexErnParser.normalizeIsrc(candidateIsrc)
        if (normIsrc.isNotEmpty()) {
            existingTracks.firstOrNull {
                DdexErnParser.normalizeIsrc(it.isrc) == normIsrc
            }?.let { return DuplicateTrackMatch(true, "ISRC", it) }
        }

        val normFp = candidateFingerprint.trim().lowercase(Locale.US)
        if (normFp.isNotEmpty()) {
            existingTracks.firstOrNull {
                it.audioFingerprint.trim().lowercase(Locale.US) == normFp
            }?.let { return DuplicateTrackMatch(true, "AUDIO_FINGERPRINT", it) }
        }

        val titleKey = normalizeKey(candidateTitle)
        val artistKey = normalizeKey(candidateArtist)
        val albumKey = normalizeKey(candidateAlbum)
        if (titleKey.isNotEmpty() && artistKey.isNotEmpty()) {
            existingTracks.firstOrNull { existing ->
                val sameTitle = normalizeKey(existing.title) == titleKey
                val sameArtist = normalizeKey(existing.artistName) == artistKey
                val sameAlbum = albumKey.isEmpty() ||
                    normalizeKey(existing.albumTitle).isEmpty() ||
                    normalizeKey(existing.albumTitle) == albumKey
                sameTitle && sameArtist && sameAlbum
            }?.let { return DuplicateTrackMatch(true, "METADATA_SIMILARITY", it) }
        }

        return DuplicateTrackMatch(false)
    }

    fun detectDuplicateAlbum(
        candidateTitle: String,
        candidateArtist: String,
        candidateUpc: String,
        existingAlbums: List<MusicAlbum>
    ): DuplicateAlbumMatch {
        val normUpc = DdexErnParser.normalizeUpc(candidateUpc)
        if (normUpc.isNotEmpty()) {
            existingAlbums.firstOrNull {
                DdexErnParser.normalizeUpc(it.upc) == normUpc
            }?.let { return DuplicateAlbumMatch(true, "UPC", it) }
        }

        val titleKey = normalizeKey(candidateTitle)
        val artistKey = normalizeKey(candidateArtist)
        if (titleKey.isNotEmpty() && artistKey.isNotEmpty()) {
            existingAlbums.firstOrNull { existing ->
                normalizeKey(existing.title) == titleKey &&
                    normalizeKey(existing.artistName) == artistKey
            }?.let { return DuplicateAlbumMatch(true, "METADATA_SIMILARITY", it) }
        }
        return DuplicateAlbumMatch(false)
    }
}

/**
 * Global Artist Identity Matcher preventing duplicate artist profiles across labels/distributors
 * using IPI/ISNI identifiers, Unicode-normalized primary names, and alias tables.
 */
object VybesArtistIdentityMatcher {

    fun resolveArtist(
        incomingName: String,
        incomingAliases: List<String> = emptyList(),
        incomingIpiOrIsni: String = "",
        existingArtists: List<MusicArtist>
    ): ArtistIdentityResolution {
        val cleanName = incomingName.trim()
        val cleanId = incomingIpiOrIsni.trim().replace(" ", "").uppercase(Locale.US)
        if (cleanId.isNotEmpty()) {
            existingArtists.firstOrNull {
                it.externalIpiOrIsni.trim().replace(" ", "").uppercase(Locale.US) == cleanId
            }?.let { return ArtistIdentityResolution(it, "IPI_ISNI", it.name) }
        }

        val candidateKeys = (listOf(cleanName) + incomingAliases)
            .map { VybesDuplicateDetector.normalizeKey(it) }
            .filter { it.isNotEmpty() }
            .toSet()

        if (candidateKeys.isNotEmpty()) {
            existingArtists.firstOrNull { artist ->
                VybesDuplicateDetector.normalizeKey(artist.name) in candidateKeys
            }?.let { return ArtistIdentityResolution(it, "NORMALIZED_NAME", it.name) }

            existingArtists.firstOrNull { artist ->
                artist.aliases.any { alias -> VybesDuplicateDetector.normalizeKey(alias) in candidateKeys }
            }?.let { return ArtistIdentityResolution(it, "ALIAS", it.name) }
        }

        return ArtistIdentityResolution(null, "NEW_ARTIST", cleanName)
    }
}
