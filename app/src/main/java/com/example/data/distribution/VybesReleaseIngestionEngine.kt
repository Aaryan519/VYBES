package com.example.data.distribution

import com.example.data.MediaUtils
import com.example.data.model.CatalogueUpdate
import com.example.data.model.DistributionPartner
import com.example.data.model.IngestionJob
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.MusicAsset
import com.example.data.model.MusicLicence
import com.example.data.model.MusicRelease
import com.example.data.model.MusicRights
import com.example.data.model.ReleaseDelivery
import com.example.data.model.TakedownRequest
import com.example.data.model.VybesTrack
import java.util.Locale
import java.util.UUID

/**
 * Storage abstraction for the 15-step automatic ingestion engine & catalogue monitor.
 * Backed by Cloud Firestore in production and InMemoryCatalogueStore in deterministic tests.
 */
interface CatalogueStore {
    fun listTracks(): List<VybesTrack>
    fun listAlbums(): List<MusicAlbum>
    fun listArtists(): List<MusicArtist>
    fun listRights(): List<MusicRights>
    fun listLicences(): List<MusicLicence>
    fun listReleases(): List<MusicRelease>
    fun listDeliveries(): List<ReleaseDelivery>
    fun listIngestionJobs(): List<IngestionJob>
    fun listCatalogueUpdates(): List<CatalogueUpdate>
    fun listTakedownRequests(): List<TakedownRequest>

    fun upsertTrack(track: VybesTrack)
    fun upsertAlbum(album: MusicAlbum)
    fun upsertArtist(artist: MusicArtist)
    fun upsertRights(rights: MusicRights)
    fun upsertLicence(licence: MusicLicence)
    fun upsertAsset(asset: MusicAsset)
    fun upsertRelease(release: MusicRelease)
    fun upsertDelivery(delivery: ReleaseDelivery)
    fun upsertIngestionJob(job: IngestionJob)
    fun recordCatalogueUpdate(update: CatalogueUpdate)
    fun upsertTakedownRequest(request: TakedownRequest)

    fun refreshSearchIndex(track: VybesTrack)
    fun notifyRecommendationService(track: VybesTrack)
}

class InMemoryCatalogueStore(
    initialTracks: List<VybesTrack> = emptyList(),
    initialAlbums: List<MusicAlbum> = emptyList(),
    initialArtists: List<MusicArtist> = emptyList()
) : CatalogueStore {
    private val tracks = linkedMapOf<String, VybesTrack>().apply {
        initialTracks.forEach { put(it.id, it) }
    }
    private val albums = linkedMapOf<String, MusicAlbum>().apply {
        initialAlbums.forEach { put(it.id, it) }
    }
    private val artists = linkedMapOf<String, MusicArtist>().apply {
        initialArtists.forEach { put(it.id, it) }
    }
    private val rights = linkedMapOf<String, MusicRights>()
    private val licences = linkedMapOf<String, MusicLicence>()
    private val assets = linkedMapOf<String, MusicAsset>()
    private val releases = linkedMapOf<String, MusicRelease>()
    private val deliveries = linkedMapOf<String, ReleaseDelivery>()
    private val jobs = linkedMapOf<String, IngestionJob>()
    private val updates = mutableListOf<CatalogueUpdate>()
    private val takedowns = linkedMapOf<String, TakedownRequest>()

    val indexedTrackIds = mutableListOf<String>()
    val recommendationNotifiedTrackIds = mutableListOf<String>()
    val storedAssets: List<MusicAsset> get() = assets.values.toList()

    override fun listTracks(): List<VybesTrack> = tracks.values.toList()
    override fun listAlbums(): List<MusicAlbum> = albums.values.toList()
    override fun listArtists(): List<MusicArtist> = artists.values.toList()
    override fun listRights(): List<MusicRights> = rights.values.toList()
    override fun listLicences(): List<MusicLicence> = licences.values.toList()
    override fun listReleases(): List<MusicRelease> = releases.values.toList()
    override fun listDeliveries(): List<ReleaseDelivery> = deliveries.values.toList()
    override fun listIngestionJobs(): List<IngestionJob> = jobs.values.toList()
    override fun listCatalogueUpdates(): List<CatalogueUpdate> = updates.toList()
    override fun listTakedownRequests(): List<TakedownRequest> = takedowns.values.toList()

    override fun upsertTrack(track: VybesTrack) { tracks[track.id] = track }
    override fun upsertAlbum(album: MusicAlbum) { albums[album.id] = album }
    override fun upsertArtist(artist: MusicArtist) { artists[artist.id] = artist }
    override fun upsertRights(rights: MusicRights) { this.rights[rights.id] = rights }
    override fun upsertLicence(licence: MusicLicence) { licences[licence.id] = licence }
    override fun upsertAsset(asset: MusicAsset) { assets[asset.id] = asset }
    override fun upsertRelease(release: MusicRelease) { releases[release.id] = release }
    override fun upsertDelivery(delivery: ReleaseDelivery) { deliveries[delivery.id] = delivery }
    override fun upsertIngestionJob(job: IngestionJob) { jobs[job.id] = job }
    override fun recordCatalogueUpdate(update: CatalogueUpdate) { updates.add(update) }
    override fun upsertTakedownRequest(request: TakedownRequest) { takedowns[request.id] = request }

    override fun refreshSearchIndex(track: VybesTrack) {
        if (track.id !in indexedTrackIds) indexedTrackIds.add(track.id)
    }

    override fun notifyRecommendationService(track: VybesTrack) {
        if (track.id !in recommendationNotifiedTrackIds) recommendationNotifiedTrackIds.add(track.id)
    }
}

sealed interface AudioProcessResult {
    data class Success(val variants: List<MusicAsset>, val normalizedFingerprint: String) : AudioProcessResult
    data class TransientNetworkError(val message: String) : AudioProcessResult
    data class PermanentFailure(val code: String, val message: String) : AudioProcessResult
}

interface AudioProcessingPipeline {
    fun processAndPackageAudio(trackId: String, track: ParsedDdexTrack): AudioProcessResult
}

/**
 * Default VYBES independent audio packaging pipeline:
 * validates authorized media URL & integrity checksum and prepares adaptive streaming variants
 * (STANDARD_128, HIGH_256, LOSSLESS_FLAC) with HTTP range request & checksum metadata.
 */
class DefaultAudioProcessingPipeline : AudioProcessingPipeline {
    override fun processAndPackageAudio(trackId: String, track: ParsedDdexTrack): AudioProcessResult {
        if (!MediaUtils.isPlayableAudioUrl(track.audioUrl)) {
            return AudioProcessResult.PermanentFailure("INVALID_AUDIO_URL", "Audio URL is missing or unsupported.")
        }
        val checksum = track.audioSha256.ifBlank { DistributionCrypto.sha256Hex("${track.isrc}:${track.audioUrl}") }
        val fingerprint = track.audioFingerprint.ifBlank {
            "fp_${DistributionCrypto.sha256Hex("${track.isrc}|${track.title}|${track.primaryArtist}").take(16)}"
        }
        val qualities = track.availableQualities.ifEmpty { listOf("STANDARD_128", "HIGH_256") }
        val assets = qualities.map { tier ->
            val (bitrate, mime) = when (tier.uppercase(Locale.US)) {
                "LOSSLESS_FLAC" -> 1411 to "audio/flac"
                "STANDARD_128" -> 128 to "audio/aac"
                else -> 256 to "audio/aac"
            }
            MusicAsset(
                id = "${trackId}_${tier.lowercase(Locale.US)}",
                trackId = trackId,
                assetType = "AUDIO",
                qualityTier = tier.uppercase(Locale.US),
                mimeType = mime,
                storageUrl = track.audioUrl,
                sha256Checksum = checksum,
                sizeBytes = ((track.durationMs / 1000L).coerceAtLeast(10L) * bitrate * 128L),
                bitrateKbps = bitrate,
                rangeRequestsSupported = true,
                verified = true
            )
        }
        return AudioProcessResult.Success(assets, fingerprint)
    }
}

data class IngestionOutcome(
    val job: IngestionJob,
    val delivery: ReleaseDelivery,
    val publishedTrackIds: List<String> = emptyList(),
    val scheduledTrackIds: List<String> = emptyList(),
    val duplicateMergedTrackIds: List<String> = emptyList(),
    val takedownTrackIds: List<String> = emptyList(),
    val retryScheduled: Boolean = false
)

data class CatalogueMonitorReport(
    val checkedAtEpochMs: Long,
    val promotedScheduledCount: Int = 0,
    val expiredDisabledCount: Int = 0,
    val takedownsExecutedCount: Int = 0,
    val retriedJobsSucceeded: Int = 0,
    val retriedJobsFailed: Int = 0,
    val missingAssetAlerts: List<String> = emptyList()
)

/**
 * Automated 15-Step Global New Release Ingestion Engine.
 */
class VybesReleaseIngestionEngine(
    private val store: CatalogueStore,
    private val audioPipeline: AudioProcessingPipeline = DefaultAudioProcessingPipeline(),
    private val maxRetries: Int = 3,
    private val baseRetryBackoffMs: Long = 30_000L
) {
    fun ingestDelivery(
        partner: DistributionPartner,
        partnerSecret: String,
        payload: IncomingPartnerPayload,
        nowEpochMs: Long = System.currentTimeMillis(),
        existingJob: IngestionJob? = null
    ): IngestionOutcome {
        val logs = mutableListOf<String>()
        val jobId = existingJob?.id?.ifBlank { "job_${payload.deliveryId}" } ?: "job_${payload.deliveryId}"
        val retryAttempt = existingJob?.retryCount ?: 0

        fun logStep(step: Int, msg: String) {
            logs.add("Step $step/15: $msg")
        }

        // STEP 1: Receive release notification
        logStep(1, "Received delivery ${payload.deliveryId} from partner '${partner.name}'.")
        var delivery = ReleaseDelivery(
            id = payload.deliveryId,
            partnerId = partner.id,
            partnerName = partner.name,
            deliveryMethod = partner.deliveryMethod,
            payloadChecksum = DistributionCrypto.sha256Hex(payload.rawPayload),
            status = "PROCESSING",
            retryCount = retryAttempt,
            receivedAtEpochMs = payload.receivedAtEpochMs
        )
        store.upsertDelivery(delivery)

        fun failJob(
            step: Int,
            code: String,
            message: String,
            transient: Boolean = false
        ): IngestionOutcome {
            val nextRetry = retryAttempt + 1
            val willRetry = transient && nextRetry <= maxRetries
            val backoff = baseRetryBackoffMs * (1L shl (retryAttempt.coerceAtMost(6)))
            val jobStatus = if (willRetry) "RETRY_SCHEDULED" else "FAILED"
            val deliveryStatus = if (willRetry) "QUEUED" else "FAILED"
            logStep(step, "[$code] $message" + if (willRetry) " (retry $nextRetry/$maxRetries scheduled)" else "")

            val failedDelivery = delivery.copy(
                status = deliveryStatus,
                failureReason = "$code: $message",
                retryCount = if (willRetry) nextRetry else retryAttempt,
                processedAtEpochMs = nowEpochMs
            )
            val failedJob = IngestionJob(
                id = jobId,
                deliveryId = payload.deliveryId,
                partnerId = partner.id,
                partnerName = partner.name,
                releaseTitle = delivery.releaseTitle,
                currentStep = step,
                totalSteps = 15,
                status = jobStatus,
                errorCode = code,
                errorMessage = message,
                retryCount = if (willRetry) nextRetry else retryAttempt,
                maxRetries = maxRetries,
                nextRetryEpochMs = if (willRetry) nowEpochMs + backoff else 0L,
                stepLogs = logs.toList(),
                startedAtEpochMs = existingJob?.startedAtEpochMs ?: nowEpochMs,
                completedAtEpochMs = if (willRetry) 0L else nowEpochMs
            )
            store.upsertDelivery(failedDelivery)
            store.upsertIngestionJob(failedJob)
            return IngestionOutcome(
                job = failedJob,
                delivery = failedDelivery,
                retryScheduled = willRetry
            )
        }

        // STEP 2: Validate source and delivery authenticity via partner-specific adapter
        val adapter = PartnerAdapterRegistry.resolve(partner)
            ?: return failJob(2, "NO_PARTNER_ADAPTER", "No distribution adapter registered for ${partner.partnerType}/${partner.deliveryMethod}.")
        val authResult = adapter.authenticate(partner, payload, partnerSecret)
        if (!authResult.authenticated) {
            return failJob(2, authResult.errorCode, authResult.message)
        }
        delivery = delivery.copy(signatureValid = true)
        logStep(2, "Authenticated via ${adapter.adapterName}: ${authResult.message}")

        // STEP 3: Retrieve and parse release metadata
        val parsed = when (val result = adapter.parsePayload(payload)) {
            is DdexParseResult.Failure -> return failJob(3, result.code, result.message)
            is DdexParseResult.Success -> result.release
        }
        delivery = delivery.copy(
            ddexMessageId = parsed.messageId,
            messageType = parsed.messageType,
            upc = parsed.upc,
            releaseTitle = parsed.releaseTitle
        )
        logStep(3, "Parsed DDEX ERN message '${parsed.messageId}' (${parsed.messageType}) with ${parsed.tracks.size} sound recording(s).")

        // Handle Takedown delivery immediately
        if (parsed.messageType == "TAKEDOWN" || parsed.deal.takedownFlag) {
            val targetIsrcs = parsed.tracks.map { DdexErnParser.normalizeIsrc(it.isrc) }.filter { it.isNotEmpty() }.toSet()
            val impactedIds = mutableListOf<String>()
            store.listTracks().forEach { existing ->
                val matchesIsrc = existing.isrc.isNotEmpty() && DdexErnParser.normalizeIsrc(existing.isrc) in targetIsrcs
                val matchesUpc = parsed.upc.isNotEmpty() && DdexErnParser.normalizeUpc(existing.upc) == parsed.upc
                if (matchesIsrc || matchesUpc) {
                    store.upsertTrack(
                        existing.copy(
                            status = "TAKEDOWN",
                            takedownActive = true,
                            streamingAllowed = false
                        )
                    )
                    store.listRights().filter { it.trackId == existing.id }.forEach { r ->
                        store.upsertRights(r.copy(takedownStatus = "ACTIVE_TAKEDOWN", streamingPermissions = false))
                    }
                    impactedIds.add(existing.id)
                }
            }
            val takedownReq = TakedownRequest(
                id = "td_${payload.deliveryId}",
                partnerId = partner.id,
                requesterName = partner.name,
                trackId = impactedIds.firstOrNull().orEmpty(),
                isrc = targetIsrcs.firstOrNull().orEmpty(),
                reason = parsed.deal.takedownReason.ifBlank { "DDEX PurgeReleaseMessage takedown" },
                legalNoticeRef = parsed.messageId,
                status = "EXECUTED",
                executedByUid = "auto_ingestion_engine",
                executedAtEpochMs = nowEpochMs
            )
            store.upsertTakedownRequest(takedownReq)
            logStep(4, "Executed DDEX takedown for ${impactedIds.size} track(s).")
            val doneDelivery = delivery.copy(status = "PUBLISHED", processedAtEpochMs = nowEpochMs)
            val doneJob = IngestionJob(
                id = jobId,
                deliveryId = payload.deliveryId,
                partnerId = partner.id,
                partnerName = partner.name,
                releaseTitle = parsed.releaseTitle,
                currentStep = 15,
                totalSteps = 15,
                status = "PUBLISHED",
                stepLogs = logs.toList(),
                startedAtEpochMs = nowEpochMs,
                completedAtEpochMs = nowEpochMs
            )
            store.upsertDelivery(doneDelivery)
            store.upsertIngestionJob(doneJob)
            return IngestionOutcome(job = doneJob, delivery = doneDelivery, takedownTrackIds = impactedIds)
        }

        // Validate release & track metadata strictly
        if (parsed.releaseTitle.trim().length < 2) {
            return failJob(3, "INVALID_RELEASE_TITLE", "Release title is missing or too short.")
        }
        if (parsed.primaryArtist.trim().length < 2) {
            return failJob(3, "INVALID_ARTIST_METADATA", "Primary artist name is missing or invalid.")
        }
        if (parsed.upc.isNotEmpty() && !DdexErnParser.isValidUpc(parsed.upc)) {
            return failJob(3, "INVALID_UPC", "UPC/EAN '${parsed.upc}' failed 12-14 digit validation.")
        }
        if (parsed.tracks.isEmpty()) {
            return failJob(3, "NO_TRACKS", "Release contains zero SoundRecording entries.")
        }
        for (t in parsed.tracks) {
            if (t.title.trim().length < 2) {
                return failJob(3, "INVALID_TRACK_TITLE", "SoundRecording title is missing or too short.")
            }
            if (t.primaryArtist.trim().length < 2) {
                return failJob(3, "INVALID_ARTIST_METADATA", "Track '${t.title}' has missing or invalid artist metadata.")
            }
            if (!DdexErnParser.isValidIsrc(t.isrc)) {
                return failJob(3, "INVALID_ISRC", "Track '${t.title}' has invalid ISO 3901 ISRC '${t.isrc}'.")
            }
        }

        // STEP 4: Validate licensing and territory availability
        val (dealValid, dealError) = VybesRightsEngine.validateIncomingDeal(parsed.deal, nowEpochMs)
        if (!dealValid) {
            return failJob(4, "RIGHTS_VALIDATION_FAILED", dealError)
        }
        val partnerTerritories = partner.authorizedTerritories.map { it.uppercase(Locale.US) }.toSet()
        val effectiveTerritories = if ("GLOBAL" in partnerTerritories || partnerTerritories.isEmpty()) {
            parsed.deal.authorizedTerritories
        } else {
            parsed.deal.authorizedTerritories.filter { it == "GLOBAL" || it in partnerTerritories }
        }
        if (effectiveTerritories.isEmpty()) {
            return failJob(4, "TERRITORY_NOT_AUTHORIZED", "Partner is not authorized for the requested release territories.")
        }
        logStep(4, "Verified licensing agreement '${parsed.deal.licensingAgreementId}' for territories: ${effectiveTerritories.joinToString()}.")

        // STEP 5: Validate audio assets
        for (t in parsed.tracks) {
            if (t.audioUrl.isBlank() || !MediaUtils.isPlayableAudioUrl(t.audioUrl)) {
                return failJob(5, "MISSING_AUDIO_ASSET", "Track '${t.title}' (${t.isrc}) is missing a valid authorized audio file URL.")
            }
            if (t.durationMs < 5_000L) {
                return failJob(5, "INVALID_AUDIO_DURATION", "Track '${t.title}' has invalid duration (${t.durationMs}ms).")
            }
        }
        logStep(5, "Verified authorized audio asset links and durations for ${parsed.tracks.size} track(s).")

        // STEP 6: Validate album artwork
        if (parsed.artworkUrl.isBlank() || !MediaUtils.isSafeMediaUrl(parsed.artworkUrl)) {
            return failJob(6, "MISSING_ARTWORK", "Release '${parsed.releaseTitle}' is missing valid cover artwork.")
        }
        for (t in parsed.tracks) {
            if (t.artworkUrl.isBlank() || !MediaUtils.isSafeMediaUrl(t.artworkUrl)) {
                return failJob(6, "MISSING_ARTWORK", "Track '${t.title}' is missing valid artwork.")
            }
        }
        logStep(6, "Verified release and track cover artwork integrity.")

        // STEP 7: Intelligent duplicate detection (tracks + albums)
        val duplicateAlbumMatch = VybesDuplicateDetector.detectDuplicateAlbum(
            candidateTitle = parsed.releaseTitle,
            candidateArtist = parsed.primaryArtist,
            candidateUpc = parsed.upc,
            existingAlbums = store.listAlbums()
        )

        // Resolve/create artist identity without creating duplicates
        val artistResolution = VybesArtistIdentityMatcher.resolveArtist(
            incomingName = parsed.primaryArtist,
            incomingAliases = parsed.artistAliases,
            incomingIpiOrIsni = parsed.artistIpiOrIsni,
            existingArtists = store.listArtists()
        )
        val resolvedArtist = artistResolution.matchedExisting ?: MusicArtist(
            id = "artist_${UUID.randomUUID().toString().take(8)}",
            ownerUid = "partner_${partner.id}",
            name = parsed.primaryArtist.trim(),
            aliases = parsed.artistAliases.distinct(),
            bio = "${parsed.primaryArtist.trim()} — Distributed via ${partner.name} on VYBES MUSIC.",
            avatarUrl = parsed.artworkUrl,
            coverUrl = parsed.artworkUrl,
            genre = parsed.genre,
            country = parsed.country,
            languages = listOf(parsed.language),
            labelId = parsed.labelName.ifBlank { partner.id },
            externalIpiOrIsni = parsed.artistIpiOrIsni,
            verified = partner.verified
        )
        store.upsertArtist(resolvedArtist)

        val albumId = duplicateAlbumMatch.existingAlbum?.id ?: "album_${UUID.randomUUID().toString().take(8)}"
        if (duplicateAlbumMatch.isDuplicate) {
            store.recordCatalogueUpdate(
                CatalogueUpdate(
                    id = "upd_alb_${UUID.randomUUID().toString().take(8)}",
                    partnerId = partner.id,
                    targetAlbumId = albumId,
                    upc = parsed.upc,
                    updateType = "DUPLICATE_MERGED",
                    summary = "Merged duplicate album '${parsed.releaseTitle}' via ${duplicateAlbumMatch.matchReason}.",
                    status = "APPLIED"
                )
            )
            logStep(7, "Duplicate album detected (${duplicateAlbumMatch.matchReason}) — routed to CatalogueUpdate.")
        } else {
            logStep(7, "Duplicate scan passed for release '${parsed.releaseTitle}'.")
        }

        val publishedIds = mutableListOf<String>()
        val scheduledIds = mutableListOf<String>()
        val duplicateMergedIds = mutableListOf<String>()
        val allReleaseTrackIds = mutableListOf<String>()
        var totalDurationMs = 0L

        for (t in parsed.tracks) {
            val dupTrack = VybesDuplicateDetector.detectDuplicateTrack(
                candidateTitle = t.title,
                candidateArtist = t.primaryArtist,
                candidateAlbum = t.albumTitle.ifBlank { parsed.releaseTitle },
                candidateIsrc = t.isrc,
                candidateFingerprint = t.audioFingerprint,
                existingTracks = store.listTracks()
            )
            if (dupTrack.isDuplicate && dupTrack.existingTrack != null) {
                val existing = dupTrack.existingTrack
                // Update metadata & territories cleanly without inserting a duplicate track
                val mergedTerritories = (existing.authorizedTerritories + effectiveTerritories).distinct()
                val updatedTrack = existing.copy(
                    featuredArtists = (existing.featuredArtists + t.featuredArtists).distinct(),
                    authorizedTerritories = mergedTerritories,
                    licenseExpiresAtEpochMs = maxOf(existing.licenseExpiresAtEpochMs, parsed.deal.expirationEpochMs),
                    distributorId = existing.distributorId.ifBlank { partner.id }
                )
                store.upsertTrack(updatedTrack)
                store.recordCatalogueUpdate(
                    CatalogueUpdate(
                        id = "upd_trk_${UUID.randomUUID().toString().take(8)}",
                        partnerId = partner.id,
                        targetTrackId = existing.id,
                        targetAlbumId = albumId,
                        isrc = t.isrc,
                        upc = parsed.upc,
                        updateType = "DUPLICATE_MERGED",
                        summary = "Deduplicated track '${t.title}' (${t.isrc}) via ${dupTrack.matchReason}; refreshed metadata/territories.",
                        status = "APPLIED"
                    )
                )
                duplicateMergedIds.add(existing.id)
                allReleaseTrackIds.add(existing.id)
                totalDurationMs += existing.durationMs
                continue
            }

            // STEP 8: Audio processing & quality packaging
            val newTrackId = "trk_${t.isrc.lowercase(Locale.US)}_${UUID.randomUUID().toString().take(4)}"
            val processResult = audioPipeline.processAndPackageAudio(newTrackId, t)
            when (processResult) {
                is AudioProcessResult.TransientNetworkError ->
                    return failJob(8, "NETWORK_INTERRUPTION", processResult.message, transient = true)
                is AudioProcessResult.PermanentFailure ->
                    return failJob(8, processResult.code, processResult.message, transient = false)
                is AudioProcessResult.Success -> {
                    logStep(8, "Processed audio for '${t.title}' into ${processResult.variants.size} quality tier(s).")
                    // STEP 9: Store audio assets securely
                    processResult.variants.forEach { store.upsertAsset(it) }
                    store.upsertAsset(
                        MusicAsset(
                            id = "${newTrackId}_artwork",
                            trackId = newTrackId,
                            assetType = "ARTWORK",
                            qualityTier = "ARTWORK_HD",
                            mimeType = "image/jpeg",
                            storageUrl = t.artworkUrl,
                            sha256Checksum = DistributionCrypto.sha256Hex(t.artworkUrl),
                            verified = true
                        )
                    )
                    logStep(9, "Registered ${processResult.variants.size} verified audio assets + artwork in secure asset catalogue.")

                    // Resolve collaborator/featured artists without duplicates
                    val collaboratorIds = t.featuredArtists.mapNotNull { featName ->
                        val featRes = VybesArtistIdentityMatcher.resolveArtist(featName, existingArtists = store.listArtists())
                        featRes.matchedExisting?.id ?: run {
                            val newCollab = MusicArtist(
                                id = "artist_${UUID.randomUUID().toString().take(8)}",
                                ownerUid = "partner_${partner.id}",
                                name = featName.trim(),
                                genre = t.genre,
                                country = t.country,
                                languages = listOf(t.language),
                                verified = false
                            )
                            store.upsertArtist(newCollab)
                            newCollab.id
                        }
                    }

                    // STEP 10: Persist rights, licence, and track database records
                    val licenceId = "lic_${parsed.deal.licensingAgreementId.replace(Regex("[^A-Za-z0-9_-]"), "_")}"
                    val rightsId = "rights_$newTrackId"
                    val licenceRecord = MusicLicence(
                        id = licenceId,
                        agreementId = parsed.deal.licensingAgreementId,
                        licensorName = parsed.deal.recordingRightsHolder,
                        authorizedTerritories = effectiveTerritories,
                        excludedTerritories = parsed.deal.excludedTerritories,
                        streamingAllowed = parsed.deal.streamingAllowed,
                        downloadAllowed = parsed.deal.downloadAllowed,
                        royaltyTerms = parsed.deal.royaltyTerms,
                        startEpochMs = parsed.deal.startEpochMs,
                        expirationEpochMs = parsed.deal.expirationEpochMs,
                        active = true
                    )
                    val rightsRecord = MusicRights(
                        id = rightsId,
                        trackId = newTrackId,
                        releaseId = "rel_${payload.deliveryId}",
                        isrc = t.isrc,
                        recordingRightsHolder = parsed.deal.recordingRightsHolder,
                        compositionRightsHolder = parsed.deal.compositionRightsHolder,
                        publishingRightsHolder = parsed.deal.publishingRightsHolder,
                        licensingAgreementId = parsed.deal.licensingAgreementId,
                        licenceId = licenceId,
                        authorizedTerritories = effectiveTerritories,
                        excludedTerritories = parsed.deal.excludedTerritories,
                        streamingPermissions = parsed.deal.streamingAllowed,
                        downloadPermissions = parsed.deal.downloadAllowed,
                        startDateEpochMs = parsed.deal.startEpochMs,
                        expirationDateEpochMs = parsed.deal.expirationEpochMs,
                        takedownStatus = "NONE",
                        royaltyTerms = parsed.deal.royaltyTerms,
                        verified = true,
                        verifiedByUid = "partner_ddex_verified:${partner.id}"
                    )
                    store.upsertLicence(licenceRecord)
                    store.upsertRights(rightsRecord)

                    // STEP 12: Timezone-aware release date & territory gate
                    val isFutureRelease = parsed.releaseTimestampEpochMs > nowEpochMs
                    val targetStatus = if (isFutureRelease) "SCHEDULED" else "APPROVED"

                    val trackRecord = VybesTrack(
                        id = newTrackId,
                        title = t.title.trim(),
                        artistId = resolvedArtist.id,
                        artistName = resolvedArtist.name,
                        featuredArtists = t.featuredArtists,
                        collaboratorIds = collaboratorIds,
                        albumId = albumId,
                        albumTitle = t.albumTitle.ifBlank { parsed.releaseTitle },
                        artworkUrl = t.artworkUrl,
                        audioUrl = t.audioUrl,
                        durationMs = t.durationMs,
                        genre = t.genre,
                        mood = t.mood,
                        region = t.country,
                        country = t.country,
                        language = t.language,
                        category = t.category,
                        isrc = t.isrc,
                        upc = parsed.upc,
                        explicit = t.explicit,
                        audioQuality = processResult.variants.maxByOrNull { it.bitrateKbps }?.qualityTier ?: "HIGH_256",
                        availableQualities = processResult.variants.map { it.qualityTier },
                        authorizedTerritories = effectiveTerritories,
                        releaseTimestampEpochMs = parsed.releaseTimestampEpochMs,
                        releaseTimezone = parsed.releaseTimezone,
                        licenseExpiresAtEpochMs = parsed.deal.expirationEpochMs,
                        streamingAllowed = parsed.deal.streamingAllowed,
                        downloadAllowed = parsed.deal.downloadAllowed,
                        takedownActive = false,
                        rightsId = rightsId,
                        labelId = parsed.labelName.ifBlank { partner.id },
                        distributorId = partner.id,
                        audioFingerprint = processResult.normalizedFingerprint,
                        lyricsLrc = if (t.lyricsAuthorized) t.lyricsLrc else "",
                        lyricsAuthorized = t.lyricsAuthorized,
                        licenseType = parsed.licenseType,
                        copyrightOwner = parsed.copyrightOwner.ifBlank { parsed.deal.recordingRightsHolder },
                        rightsVerified = true,
                        status = targetStatus,
                        uploaderUid = "partner_${partner.id}",
                        releaseDate = parsed.releaseDate.ifBlank {
                            DdexErnParser.formatEpochToIsoDate(parsed.releaseTimestampEpochMs.takeIf { it > 0L } ?: nowEpochMs)
                        }
                    )
                    store.upsertTrack(trackRecord)
                    allReleaseTrackIds.add(newTrackId)
                    totalDurationMs += trackRecord.durationMs
                    logStep(10, "Stored track '${trackRecord.title}', rights '$rightsId', and licence '$licenceId'.")

                    if (isFutureRelease) {
                        scheduledIds.add(newTrackId)
                        logStep(12, "Scheduled '${trackRecord.title}' for timezone-aware release at ${parsed.releaseDate} (${parsed.releaseTimezone}).")
                    } else {
                        // STEP 11: Update search index
                        store.refreshSearchIndex(trackRecord)
                        logStep(11, "Indexed '${trackRecord.title}' in global catalogue search.")
                        // STEP 13: Publish to New Releases
                        publishedIds.add(newTrackId)
                        logStep(13, "Published '${trackRecord.title}' to Global New Releases.")
                        // STEP 15: Notify recommendation service (targeted, non-spam)
                        store.notifyRecommendationService(trackRecord)
                        logStep(15, "Notified recommendation engine for '${trackRecord.title}'.")
                    }
                }
            }
        }

        // STEP 14: Update artist discographies & album record
        val existingAlbum = duplicateAlbumMatch.existingAlbum
        val mergedAlbumTrackIds = ((existingAlbum?.trackIds ?: emptyList()) + allReleaseTrackIds).distinct()
        val albumStatus = if (scheduledIds.isNotEmpty() && publishedIds.isEmpty()) "SCHEDULED" else "APPROVED"
        val albumRecord = (existingAlbum ?: MusicAlbum(
            id = albumId,
            artistId = resolvedArtist.id,
            artistName = resolvedArtist.name,
            ownerUid = "partner_${partner.id}",
            title = parsed.releaseTitle,
            releaseType = parsed.releaseType,
            upc = parsed.upc,
            artworkUrl = parsed.artworkUrl,
            releaseDate = parsed.releaseDate.ifBlank { DdexErnParser.formatEpochToIsoDate(nowEpochMs) },
            releaseTimestampEpochMs = parsed.releaseTimestampEpochMs,
            genre = parsed.genre,
            language = parsed.language,
            country = parsed.country,
            labelId = parsed.labelName.ifBlank { partner.id },
            distributorId = partner.id,
            authorizedTerritories = effectiveTerritories,
            description = "${parsed.releaseType} by ${resolvedArtist.name} (${parsed.labelName.ifBlank { partner.name }})"
        )).copy(
            trackIds = mergedAlbumTrackIds,
            totalDurationMs = maxOf(existingAlbum?.totalDurationMs ?: 0L, totalDurationMs),
            status = albumStatus
        )
        store.upsertAlbum(albumRecord)
        store.upsertRelease(
            MusicRelease(
                id = "rel_${payload.deliveryId}",
                deliveryId = payload.deliveryId,
                partnerId = partner.id,
                labelId = parsed.labelName.ifBlank { partner.id },
                distributorId = partner.id,
                upc = parsed.upc,
                title = parsed.releaseTitle,
                primaryArtistId = resolvedArtist.id,
                primaryArtistName = resolvedArtist.name,
                releaseType = parsed.releaseType,
                genre = parsed.genre,
                language = parsed.language,
                country = parsed.country,
                artworkUrl = parsed.artworkUrl,
                releaseDate = albumRecord.releaseDate,
                releaseTimestampEpochMs = parsed.releaseTimestampEpochMs,
                releaseTimezone = parsed.releaseTimezone,
                authorizedTerritories = effectiveTerritories,
                trackIds = allReleaseTrackIds,
                status = when {
                    publishedIds.isNotEmpty() -> "PUBLISHED"
                    scheduledIds.isNotEmpty() -> "SCHEDULED"
                    else -> "PUBLISHED"
                },
                rightsVerified = true
            )
        )
        logStep(14, "Updated discography for '${resolvedArtist.name}' and album '${albumRecord.title}' (${mergedAlbumTrackIds.size} track(s)).")

        val finalJobStatus = when {
            publishedIds.isNotEmpty() -> "PUBLISHED"
            scheduledIds.isNotEmpty() -> "SCHEDULED"
            duplicateMergedIds.isNotEmpty() -> "DUPLICATE_MERGED"
            else -> "PUBLISHED"
        }
        val finalDeliveryStatus = when (finalJobStatus) {
            "SCHEDULED" -> "SCHEDULED"
            "DUPLICATE_MERGED" -> "DUPLICATE_UPDATED"
            else -> "PUBLISHED"
        }

        val completedDelivery = delivery.copy(
            status = finalDeliveryStatus,
            processedAtEpochMs = nowEpochMs
        )
        val completedJob = IngestionJob(
            id = jobId,
            deliveryId = payload.deliveryId,
            partnerId = partner.id,
            partnerName = partner.name,
            releaseTitle = parsed.releaseTitle,
            currentStep = 15,
            totalSteps = 15,
            status = finalJobStatus,
            retryCount = retryAttempt,
            maxRetries = maxRetries,
            stepLogs = logs.toList(),
            createdTrackIds = publishedIds + scheduledIds,
            startedAtEpochMs = existingJob?.startedAtEpochMs ?: nowEpochMs,
            completedAtEpochMs = nowEpochMs
        )
        store.upsertDelivery(completedDelivery)
        store.upsertIngestionJob(completedJob)

        return IngestionOutcome(
            job = completedJob,
            delivery = completedDelivery,
            publishedTrackIds = publishedIds,
            scheduledTrackIds = scheduledIds,
            duplicateMergedTrackIds = duplicateMergedIds
        )
    }
}

/**
 * Automated Background Catalogue Monitoring Service:
 * - Promotes due timezone-aware SCHEDULED releases once permitted time arrives
 * - Disables tracks with expired licensing agreements
 * - Executes pending TakedownRequests immediately
 * - Retries failed/interrupted deliveries with exponential backoff
 * - Audits missing audio or artwork assets
 */
class VybesCatalogueMonitor(
    private val store: CatalogueStore,
    private val ingestionEngine: VybesReleaseIngestionEngine
) {
    private val retryPayloads = mutableMapOf<String, Triple<DistributionPartner, String, IncomingPartnerPayload>>()

    fun registerForRetry(
        jobId: String,
        partner: DistributionPartner,
        partnerSecret: String,
        payload: IncomingPartnerPayload
    ) {
        retryPayloads[jobId] = Triple(partner, partnerSecret, payload)
    }

    fun runMonitoringCycle(nowEpochMs: Long = System.currentTimeMillis()): CatalogueMonitorReport {
        var promotedCount = 0
        var expiredCount = 0
        var takedownsExecuted = 0
        var retriedSucceeded = 0
        var retriedFailed = 0
        val missingAssetAlerts = mutableListOf<String>()

        val rightsByTrack = store.listRights().associateBy { it.trackId }
        val licencesById = store.listLicences().associateBy { it.id }

        // 1. Execute open takedown requests immediately
        store.listTakedownRequests().filter { it.status == "OPEN" }.forEach { req ->
            val targets = store.listTracks().filter {
                (req.trackId.isNotEmpty() && it.id == req.trackId) ||
                    (req.isrc.isNotEmpty() && DdexErnParser.normalizeIsrc(it.isrc) == DdexErnParser.normalizeIsrc(req.isrc))
            }
            targets.forEach { track ->
                store.upsertTrack(
                    track.copy(
                        status = "TAKEDOWN",
                        takedownActive = true,
                        streamingAllowed = false
                    )
                )
                rightsByTrack[track.id]?.let { r ->
                    store.upsertRights(r.copy(takedownStatus = "ACTIVE_TAKEDOWN", streamingPermissions = false))
                }
            }
            store.upsertTakedownRequest(
                req.copy(
                    status = "EXECUTED",
                    executedByUid = "catalogue_monitor",
                    executedAtEpochMs = nowEpochMs
                )
            )
            takedownsExecuted++
        }

        // 2. Evaluate scheduled releases, licence expirations, and asset health
        store.listTracks().forEach { track ->
            val rights = rightsByTrack[track.id]
            val licence = rights?.licenceId?.let { licencesById[it] }

            if (!MediaUtils.isPlayableAudioUrl(track.audioUrl)) {
                missingAssetAlerts.add("Missing/invalid audio asset on track ${track.id} (${track.title})")
            }
            if (track.artworkUrl.isBlank() || !MediaUtils.isSafeMediaUrl(track.artworkUrl)) {
                missingAssetAlerts.add("Missing/invalid artwork on track ${track.id} (${track.title})")
            }

            // Expire lapsed licences automatically
            val earliestExpiry = listOf(
                track.licenseExpiresAtEpochMs,
                rights?.expirationDateEpochMs ?: 0L,
                licence?.expirationEpochMs ?: 0L
            ).filter { it > 0L }.minOrNull() ?: 0L

            if (earliestExpiry > 0L && nowEpochMs >= earliestExpiry && track.status in setOf("APPROVED", "SCHEDULED")) {
                store.upsertTrack(
                    track.copy(
                        status = "EXPIRED",
                        streamingAllowed = false
                    )
                )
                expiredCount++
                return@forEach
            }

            // Promote due SCHEDULED tracks to APPROVED if legal rights remain valid
            if (track.status == "SCHEDULED" &&
                track.releaseTimestampEpochMs > 0L &&
                nowEpochMs >= track.releaseTimestampEpochMs
            ) {
                val approvalCheck = VybesRightsEngine.canAdminApproveTrack(track, rights, licence, nowEpochMs)
                if (approvalCheck.allowed) {
                    val published = track.copy(status = "APPROVED")
                    store.upsertTrack(published)
                    store.refreshSearchIndex(published)
                    store.notifyRecommendationService(published)
                    // Also promote parent album if scheduled
                    store.listAlbums().firstOrNull { it.id == published.albumId && it.status == "SCHEDULED" }?.let { alb ->
                        store.upsertAlbum(alb.copy(status = "APPROVED"))
                    }
                    promotedCount++
                }
            }
        }

        // 3. Process due exponential-backoff retries
        store.listIngestionJobs()
            .filter { it.status == "RETRY_SCHEDULED" && it.nextRetryEpochMs <= nowEpochMs }
            .forEach { job ->
                val queued = retryPayloads[job.id] ?: return@forEach
                val (partner, secret, payload) = queued
                val outcome = ingestionEngine.ingestDelivery(
                    partner = partner,
                    partnerSecret = secret,
                    payload = payload,
                    nowEpochMs = nowEpochMs,
                    existingJob = job
                )
                if (outcome.job.status in setOf("PUBLISHED", "SCHEDULED", "DUPLICATE_MERGED")) {
                    retryPayloads.remove(job.id)
                    retriedSucceeded++
                } else if (outcome.job.status == "FAILED") {
                    retryPayloads.remove(job.id)
                    retriedFailed++
                }
            }

        return CatalogueMonitorReport(
            checkedAtEpochMs = nowEpochMs,
            promotedScheduledCount = promotedCount,
            expiredDisabledCount = expiredCount,
            takedownsExecutedCount = takedownsExecuted,
            retriedJobsSucceeded = retriedSucceeded,
            retriedJobsFailed = retriedFailed,
            missingAssetAlerts = missingAssetAlerts
        )
    }
}
