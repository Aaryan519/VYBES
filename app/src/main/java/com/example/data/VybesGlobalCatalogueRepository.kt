package com.example.data

import android.content.Context
import com.example.R
import com.example.data.distribution.CatalogueMonitorReport
import com.example.data.distribution.DdexErnParser
import com.example.data.distribution.DistributionCrypto
import com.example.data.distribution.InMemoryCatalogueStore
import com.example.data.distribution.IncomingPartnerPayload
import com.example.data.distribution.IngestionOutcome
import com.example.data.distribution.VybesCatalogueMonitor
import com.example.data.distribution.VybesReleaseIngestionEngine
import com.example.data.model.CatalogueUpdate
import com.example.data.model.DistributionPartner
import com.example.data.model.GlobalCatalogueSummary
import com.example.data.model.IngestionJob
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.MusicLabel
import com.example.data.model.MusicRights
import com.example.data.model.ReleaseDelivery
import com.example.data.model.TakedownRequest
import com.example.data.model.VybesTrack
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
import java.util.UUID

/**
 * Cloud Firestore repository for VYBES MUSIC Global Distribution & Rights Infrastructure:
 * distribution_partners, music_labels, release_deliveries, ingestion_jobs, music_rights,
 * catalogue_updates, and takedown_requests.
 */
class VybesGlobalCatalogueRepository(
    context: Context,
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.applicationContext.getString(R.string.firestore_database_id)
    ),
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in.")

    fun observeDistributionPartnersAdmin(): Flow<List<DistributionPartner>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("distribution_partners")
                .snapshots()
                .map { snap -> snap.toObjects(DistributionPartner::class.java, estimate) }
                .catch { e ->
                    val unwrapped = e.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "distribution_partners")
                    throw e
                }
        )
    }

    fun observeMusicLabels(): Flow<List<MusicLabel>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_labels")
                .snapshots()
                .map { snap -> snap.toObjects(MusicLabel::class.java, estimate) }
                .catch { e ->
                    val unwrapped = e.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_labels")
                    throw e
                }
        )
    }

    fun observeReleaseDeliveriesAdmin(): Flow<List<ReleaseDelivery>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("release_deliveries")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ReleaseDelivery::class.java, estimate)
                        .sortedByDescending { it.receivedAtEpochMs }
                }
                .catch { e ->
                    val unwrapped = e.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "release_deliveries")
                    throw e
                }
        )
    }

    fun observeIngestionJobsAdmin(): Flow<List<IngestionJob>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("ingestion_jobs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(IngestionJob::class.java, estimate)
                        .sortedByDescending { it.startedAtEpochMs }
                }
                .catch { e ->
                    val unwrapped = e.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "ingestion_jobs")
                    throw e
                }
        )
    }

    fun observeMusicRightsAdmin(): Flow<List<MusicRights>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("music_rights")
                .snapshots()
                .map { snap -> snap.toObjects(MusicRights::class.java, estimate) }
                .catch { e ->
                    val unwrapped = e.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "music_rights")
                    throw e
                }
        )
    }

    fun observeCatalogueUpdatesAdmin(): Flow<List<CatalogueUpdate>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("catalogue_updates")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CatalogueUpdate::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { e ->
                    val unwrapped = e.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "catalogue_updates")
                    throw e
                }
        )
    }

    fun observeTakedownRequestsAdmin(): Flow<List<TakedownRequest>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("takedown_requests")
                .snapshots()
                .map { snap ->
                    snap.toObjects(TakedownRequest::class.java, estimate)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { e ->
                    val unwrapped = e.unwrapFirestoreError()
                    if (auth.currentUser?.uid == uid) handleFirestoreError(unwrapped, OperationType.LIST, "takedown_requests")
                    throw e
                }
        )
    }

    suspend fun registerDistributionPartner(
        name: String,
        ddexPartyId: String,
        partnerType: String,
        deliveryMethod: String,
        endpointOrHost: String,
        authorizedTerritories: List<String>,
        webhookSecret: String
    ): Result<String> {
        return try {
            requireUserId()
            val cleanName = name.trim().take(100)
            if (cleanName.length < 2) return Result.failure(IllegalArgumentException("Partner name must be at least 2 characters."))
            val partnerId = "partner_${UUID.randomUUID().toString().take(8)}"
            val secretHash = if (webhookSecret.isNotBlank()) DistributionCrypto.sha256Hex(webhookSecret) else ""
            val territories = authorizedTerritories.map { it.trim().uppercase() }.filter { it.isNotBlank() }.ifEmpty { listOf("GLOBAL") }
            db.collection("distribution_partners").document(partnerId).set(
                mapOf(
                    "name" to cleanName,
                    "ddexPartyId" to ddexPartyId.trim().take(40).ifBlank { "PADPIDA_${partnerId.uppercase()}" },
                    "partnerType" to partnerType,
                    "deliveryMethod" to deliveryMethod,
                    "endpointOrHost" to endpointOrHost.trim().take(200),
                    "webhookSecretHash" to secretHash,
                    "authScheme" to if (deliveryMethod == "SFTP_FEED") "SFTP_MANIFEST_SHA256" else "HMAC_SHA256",
                    "authorizedTerritories" to territories,
                    "active" to true,
                    "verified" to true,
                    "deliveriesCount" to 0L,
                    "failedDeliveriesCount" to 0L,
                    "lastDeliveryEpochMs" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            if (partnerType == "RECORD_LABEL") {
                runCatching {
                    db.collection("music_labels").document("label_$partnerId").set(
                        mapOf(
                            "name" to cleanName,
                            "country" to territories.first(),
                            "ddexPartyId" to ddexPartyId.trim().take(40),
                            "verified" to true,
                            "active" to true,
                            "catalogCount" to 0L,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(partnerId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "distribution_partners")
            Result.failure(e)
        }
    }

    suspend fun togglePartnerActive(partnerId: String, active: Boolean): Result<Unit> =
        try {
            requireUserId()
            db.collection("distribution_partners").document(partnerId)
                .update(mapOf("active" to active, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "distribution_partners/$partnerId")
            Result.failure(e)
        }

    /**
     * Executes the 15-step VybesReleaseIngestionEngine against current global catalogue state
     * and persists resulting tracks, albums, artists, rights, deliveries, ingestion jobs, and updates to Firestore.
     */
    suspend fun ingestDdexReleaseToCloud(
        partner: DistributionPartner,
        partnerSecret: String,
        rawDdexXml: String,
        signatureHeader: String,
        manifestChecksum: String = "",
        existingTracks: List<VybesTrack>,
        existingAlbums: List<MusicAlbum>,
        existingArtists: List<MusicArtist>
    ): Result<IngestionOutcome> {
        return try {
            val uid = requireUserId()
            val memoryStore = InMemoryCatalogueStore(
                initialTracks = existingTracks,
                initialAlbums = existingAlbums,
                initialArtists = existingArtists
            )
            val engine = VybesReleaseIngestionEngine(memoryStore)
            val deliveryId = "dlv_${UUID.randomUUID().toString().take(8)}"
            val nowMs = System.currentTimeMillis()
            val computedSig = signatureHeader.ifBlank {
                DistributionCrypto.computeHmacSha256Hex(rawDdexXml, partnerSecret)
            }
            val computedManifest = manifestChecksum.ifBlank { DistributionCrypto.sha256Hex(rawDdexXml) }
            val outcome = engine.ingestDelivery(
                partner = partner,
                partnerSecret = partnerSecret,
                payload = IncomingPartnerPayload(
                    deliveryId = deliveryId,
                    partnerId = partner.id,
                    rawPayload = rawDdexXml,
                    signatureHeader = computedSig,
                    manifestChecksum = computedManifest,
                    sftpHostFingerprint = partnerSecret,
                    receivedAtEpochMs = nowMs
                ),
                nowEpochMs = nowMs
            )

            // Persist delivery & ingestion job logs
            db.collection("release_deliveries").document(outcome.delivery.id).set(
                mapOf(
                    "partnerId" to outcome.delivery.partnerId,
                    "partnerName" to outcome.delivery.partnerName,
                    "deliveryMethod" to outcome.delivery.deliveryMethod,
                    "ddexMessageId" to outcome.delivery.ddexMessageId,
                    "messageType" to outcome.delivery.messageType,
                    "upc" to outcome.delivery.upc,
                    "releaseTitle" to outcome.delivery.releaseTitle,
                    "payloadChecksum" to outcome.delivery.payloadChecksum,
                    "signatureValid" to outcome.delivery.signatureValid,
                    "status" to outcome.delivery.status,
                    "failureReason" to outcome.delivery.failureReason,
                    "retryCount" to outcome.delivery.retryCount,
                    "receivedAtEpochMs" to outcome.delivery.receivedAtEpochMs,
                    "processedAtEpochMs" to outcome.delivery.processedAtEpochMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            db.collection("ingestion_jobs").document(outcome.job.id).set(
                mapOf(
                    "deliveryId" to outcome.job.deliveryId,
                    "partnerId" to outcome.job.partnerId,
                    "partnerName" to outcome.job.partnerName,
                    "releaseTitle" to outcome.job.releaseTitle,
                    "currentStep" to outcome.job.currentStep,
                    "totalSteps" to outcome.job.totalSteps,
                    "status" to outcome.job.status,
                    "errorCode" to outcome.job.errorCode,
                    "errorMessage" to outcome.job.errorMessage,
                    "retryCount" to outcome.job.retryCount,
                    "maxRetries" to outcome.job.maxRetries,
                    "nextRetryEpochMs" to outcome.job.nextRetryEpochMs,
                    "stepLogs" to outcome.job.stepLogs,
                    "createdTrackIds" to outcome.job.createdTrackIds,
                    "startedAtEpochMs" to outcome.job.startedAtEpochMs,
                    "completedAtEpochMs" to outcome.job.completedAtEpochMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Persist newly created tracks & rights records
            val existingTrackIds = existingTracks.map { it.id }.toSet()
            memoryStore.listTracks().filter { it.id !in existingTrackIds }.forEach { track ->
                db.collection("music_tracks").document(track.id).set(
                    mapOf(
                        "title" to track.title,
                        "artistId" to track.artistId,
                        "artistName" to track.artistName,
                        "featuredArtists" to track.featuredArtists,
                        "collaboratorIds" to track.collaboratorIds,
                        "albumId" to track.albumId,
                        "albumTitle" to track.albumTitle,
                        "artworkUrl" to track.artworkUrl,
                        "audioUrl" to track.audioUrl,
                        "durationMs" to track.durationMs,
                        "genre" to track.genre,
                        "mood" to track.mood,
                        "region" to track.region,
                        "country" to track.country,
                        "language" to track.language,
                        "category" to track.category,
                        "isrc" to track.isrc,
                        "upc" to track.upc,
                        "explicit" to track.explicit,
                        "audioQuality" to track.audioQuality,
                        "availableQualities" to track.availableQualities,
                        "authorizedTerritories" to track.authorizedTerritories,
                        "releaseTimestampEpochMs" to track.releaseTimestampEpochMs,
                        "releaseTimezone" to track.releaseTimezone,
                        "licenseExpiresAtEpochMs" to track.licenseExpiresAtEpochMs,
                        "streamingAllowed" to track.streamingAllowed,
                        "downloadAllowed" to track.downloadAllowed,
                        "takedownActive" to track.takedownActive,
                        "rightsId" to track.rightsId,
                        "labelId" to track.labelId,
                        "distributorId" to track.distributorId,
                        "audioFingerprint" to track.audioFingerprint,
                        "lyricsLrc" to track.lyricsLrc,
                        "lyricsAuthorized" to track.lyricsAuthorized,
                        "licenseType" to track.licenseType,
                        "copyrightOwner" to track.copyrightOwner,
                        "rightsVerified" to track.rightsVerified,
                        "status" to track.status,
                        "playsCount" to 0L,
                        "likesCount" to 0L,
                        "uploaderUid" to uid,
                        "releaseDate" to track.releaseDate,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            memoryStore.listRights().forEach { r ->
                db.collection("music_rights").document(r.id).set(
                    mapOf(
                        "trackId" to r.trackId,
                        "releaseId" to r.releaseId,
                        "isrc" to r.isrc,
                        "recordingRightsHolder" to r.recordingRightsHolder,
                        "compositionRightsHolder" to r.compositionRightsHolder,
                        "publishingRightsHolder" to r.publishingRightsHolder,
                        "licensingAgreementId" to r.licensingAgreementId,
                        "licenceId" to r.licenceId,
                        "authorizedTerritories" to r.authorizedTerritories,
                        "excludedTerritories" to r.excludedTerritories,
                        "permittedUsage" to r.permittedUsage,
                        "streamingPermissions" to r.streamingPermissions,
                        "downloadPermissions" to r.downloadPermissions,
                        "startDateEpochMs" to r.startDateEpochMs,
                        "expirationDateEpochMs" to r.expirationDateEpochMs,
                        "takedownStatus" to r.takedownStatus,
                        "royaltyTerms" to r.royaltyTerms,
                        "verified" to r.verified,
                        "verifiedByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            memoryStore.listCatalogueUpdates().forEach { upd ->
                db.collection("catalogue_updates").document(upd.id).set(
                    mapOf(
                        "partnerId" to upd.partnerId,
                        "targetTrackId" to upd.targetTrackId,
                        "targetAlbumId" to upd.targetAlbumId,
                        "isrc" to upd.isrc,
                        "upc" to upd.upc,
                        "updateType" to upd.updateType,
                        "summary" to upd.summary,
                        "status" to upd.status,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(outcome)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "release_deliveries")
            Result.failure(e)
        }
    }

    /**
     * Runs a live Background Catalogue Monitor sweep across Firestore tracks, rights, and open takedowns:
     * promotes due scheduled releases, disables expired licences, and executes open takedown requests.
     */
    suspend fun runCloudCatalogueMonitorSweep(
        tracks: List<VybesTrack>,
        rights: List<MusicRights>,
        takedowns: List<TakedownRequest>
    ): Result<CatalogueMonitorReport> {
        return try {
            val uid = requireUserId()
            val store = InMemoryCatalogueStore(initialTracks = tracks)
            rights.forEach { store.upsertRights(it) }
            takedowns.forEach { store.upsertTakedownRequest(it) }
            val monitor = VybesCatalogueMonitor(store, VybesReleaseIngestionEngine(store))
            val nowMs = System.currentTimeMillis()
            val report = monitor.runMonitoringCycle(nowMs)

            // Sync modified cloud tracks (skipping built-in Vybes Originals)
            val originalById = tracks.associateBy { it.id }
            store.listTracks().forEach { updated ->
                val before = originalById[updated.id]
                if (before != null && !updated.isOriginalCatalogTrack() &&
                    (before.status != updated.status || before.takedownActive != updated.takedownActive || before.streamingAllowed != updated.streamingAllowed)
                ) {
                    runCatching {
                        db.collection("music_tracks").document(updated.id).update(
                            mapOf(
                                "status" to updated.status,
                                "streamingAllowed" to updated.streamingAllowed,
                                "takedownActive" to updated.takedownActive,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }

            store.listTakedownRequests().forEach { td ->
                if (td.status == "EXECUTED" && takedowns.any { it.id == td.id && it.status == "OPEN" }) {
                    runCatching {
                        db.collection("takedown_requests").document(td.id).update(
                            mapOf(
                                "status" to "EXECUTED",
                                "executedByUid" to uid,
                                "executedAtEpochMs" to nowMs,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }
            Result.success(report)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "music_tracks")
            Result.failure(e)
        }
    }

    suspend fun createTakedownRequest(
        requesterName: String,
        trackId: String,
        isrc: String,
        reason: String
    ): Result<String> {
        return try {
            val uid = requireUserId()
            if (reason.trim().length < 4) return Result.failure(IllegalArgumentException("Provide a legal reason for the takedown."))
            val ref = db.collection("takedown_requests").document()
            ref.set(
                mapOf(
                    "requesterUid" to uid,
                    "requesterName" to requesterName.trim().take(80),
                    "trackId" to trackId.trim().take(128),
                    "isrc" to isrc.trim().take(20),
                    "reason" to reason.trim().take(500),
                    "status" to "OPEN",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "takedown_requests")
            Result.failure(e)
        }
    }

    suspend fun executeTakedownNow(req: TakedownRequest): Result<Unit> {
        return try {
            val uid = requireUserId()
            val nowMs = System.currentTimeMillis()
            if (req.trackId.isNotBlank() && !req.trackId.startsWith("vybes_orig_")) {
                runCatching {
                    db.collection("music_tracks").document(req.trackId).update(
                        mapOf(
                            "status" to "TAKEDOWN",
                            "rightsVerified" to false,
                            "takedownActive" to true,
                            "streamingAllowed" to false,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            db.collection("takedown_requests").document(req.id).update(
                mapOf(
                    "status" to "EXECUTED",
                    "executedByUid" to uid,
                    "executedAtEpochMs" to nowMs,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "takedown_requests/${req.id}")
            Result.failure(e)
        }
    }

    companion object {
        private const val DAY_MS = 86_400_000L

        fun computeSummary(
            allTracks: List<VybesTrack>,
            allAlbums: List<MusicAlbum>,
            allArtists: List<MusicArtist>,
            labels: List<MusicLabel>,
            partners: List<DistributionPartner>,
            deliveries: List<ReleaseDelivery>,
            rights: List<MusicRights>,
            updates: List<CatalogueUpdate>,
            takedowns: List<TakedownRequest>,
            nowEpochMs: Long = System.currentTimeMillis()
        ): GlobalCatalogueSummary {
            val startOfToday = DdexErnParser.startOfDayUtcEpochMs(nowEpochMs)
            val weekAgo = nowEpochMs - (7L * DAY_MS)
            val in30Days = nowEpochMs + (30L * DAY_MS)

            fun relMs(t: VybesTrack): Long =
                t.releaseTimestampEpochMs.takeIf { it > 0L }
                    ?: DdexErnParser.parseReleaseTimestampEpochMs(t.releaseDate, t.releaseTimezone)

            val todayCount = allTracks.count { it.status == "APPROVED" && relMs(it) >= startOfToday }
            val weekCount = allTracks.count { it.status == "APPROVED" && relMs(it) >= weekAgo }
            val expiringLicences = rights.count {
                it.expirationDateEpochMs in (nowEpochMs + 1L)..in30Days
            } + allTracks.count {
                it.licenseExpiresAtEpochMs in (nowEpochMs + 1L)..in30Days
            }

            return GlobalCatalogueSummary(
                totalSongs = allTracks.size,
                totalAlbums = allAlbums.size,
                totalArtists = allArtists.size,
                totalLabels = labels.size.coerceAtLeast(1), // Includes VYBES Originals label
                totalDistributors = partners.count { it.active },
                newReleasesToday = todayCount,
                newReleasesThisWeek = weekCount,
                pendingReleases = allTracks.count { it.status == "PENDING_REVIEW" },
                scheduledReleases = allTracks.count { it.status == "SCHEDULED" },
                failedDeliveries = deliveries.count { it.status == "FAILED" || it.status == "REJECTED" },
                duplicateReleases = updates.count { it.updateType == "DUPLICATE_MERGED" },
                rightsVerifiedCount = allTracks.count { it.rightsVerified && !it.takedownActive },
                rightsUnverifiedCount = allTracks.count { !it.rightsVerified || it.takedownActive },
                expiringLicencesCount = expiringLicences,
                openTakedownRequests = takedowns.count { it.status == "OPEN" }
            )
        }
    }
}
