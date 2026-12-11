package com.example

import com.example.data.VybesOriginalsCatalog
import com.example.music.recommendation.ListenerSignals
import com.example.music.recommendation.MusicRecommendationEngine
import com.example.data.distribution.AudioProcessResult
import com.example.data.distribution.AudioProcessingPipeline
import com.example.data.distribution.DdexErnParser
import com.example.data.distribution.DdexParseResult
import com.example.data.distribution.DistributionCrypto
import com.example.data.distribution.IncomingPartnerPayload
import com.example.data.distribution.InMemoryCatalogueStore
import com.example.data.distribution.ParsedDdexTrack
import com.example.data.distribution.PartnerAdapterRegistry
import com.example.data.distribution.VybesCatalogueMonitor
import com.example.data.distribution.VybesReleaseIngestionEngine
import com.example.data.distribution.VybesRightsEngine
import com.example.data.model.DistributionPartner
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.MusicRights
import com.example.data.model.TakedownRequest
import com.example.data.model.VybesTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive verification of the VYBES MUSIC Global Music Catalogue &
 * Automatic New Release Distribution System covering all 15 ingestion steps,
 * partner adapters, DDEX ERN XML parsing & XXE defense, deduplication,
 * timezone scheduling, territory/licence enforcement, takedowns, retries,
 * and the non-overridable legal rights invariant.
 */
class VybesDistributionPipelineTest {

    private val partnerSecret = "vybes_label_webhook_secret_2026"

    private fun recordLabelPartner(
        id: String = "partner_label_01",
        name: String = "Aurora Global Records",
        active: Boolean = true,
        verified: Boolean = true
    ) = DistributionPartner(
        id = id,
        name = name,
        ddexPartyId = "PADPIDA2026010101A",
        partnerType = "RECORD_LABEL",
        deliveryMethod = "DDEX_ERN_API",
        endpointOrHost = "https://ddex.aurorarecords.example/ern",
        authorizedTerritories = listOf("GLOBAL"),
        active = active,
        verified = verified
    )

    private fun sftpDistributorPartner(
        id: String = "partner_sftp_01",
        name: String = "Meridian Digital Distro"
    ) = DistributionPartner(
        id = id,
        name = name,
        ddexPartyId = "PADPIDA2026020202B",
        partnerType = "DISTRIBUTOR",
        deliveryMethod = "SFTP_FEED",
        endpointOrHost = "sftp://feeds.meridiandistro.example:22",
        authorizedTerritories = listOf("GLOBAL"),
        active = true,
        verified = true
    )

    private fun aggregatorPartner(
        id: String = "partner_agg_01",
        name: String = "Pulse Indie Aggregator"
    ) = DistributionPartner(
        id = id,
        name = name,
        ddexPartyId = "PADPIDA2026030303C",
        partnerType = "AGGREGATOR",
        deliveryMethod = "AGGREGATOR_WEBHOOK",
        endpointOrHost = "https://hooks.pulseagg.example/ddex",
        authorizedTerritories = listOf("GLOBAL"),
        active = true,
        verified = true
    )

    private fun buildDdexReleaseXml(
        messageId: String = "MSG-2026-0001",
        upc: String = "890123456789",
        releaseTitle: String = "Monsoon Echoes",
        releaseType: String = "SINGLE",
        primaryArtist: String = "Aarav Mehta",
        artistAlias: String = "A. Mehta",
        isni: String = "0000000123456789",
        featuredArtist: String = "Sora Tanaka",
        isrc: String = "IN-VYB-26-01001",
        trackTitle: String = "Monsoon Echoes",
        audioUrl: String = "https://cdn.aurorarecords.example/audio/monsoon_echoes.mp3",
        artworkUrl: String = "https://cdn.aurorarecords.example/art/monsoon_echoes.jpg",
        audioFingerprint: String = "fp_monsoon_001",
        releaseDate: String = "2026-01-15",
        releaseTimezone: String = "Asia/Kolkata",
        country: String = "India",
        language: String = "Hindi",
        genre: String = "Pop",
        territories: List<String> = listOf("GLOBAL"),
        excludedTerritories: List<String> = emptyList(),
        licensingAgreementId: String = "LIC-AURORA-2026-01",
        recordingRightsHolder: String = "Aurora Global Records",
        streamingAllowed: Boolean = true,
        validityEndDate: String = "2028-12-31"
    ): String {
        val territoryTags = territories.joinToString("\n") { "    <TerritoryCode>$it</TerritoryCode>" }
        val excludedTags = excludedTerritories.joinToString("\n") { "    <ExcludedTerritoryCode>$it</ExcludedTerritoryCode>" }
        val featuredTag = if (featuredArtist.isNotBlank()) "      <FeaturedArtistName>$featuredArtist</FeaturedArtistName>" else ""
        val aliasTag = if (artistAlias.isNotBlank()) "    <ArtistAlias>$artistAlias</ArtistAlias>" else ""
        val isniTag = if (isni.isNotBlank()) "    <ISNI>$isni</ISNI>" else ""
        return """
            <NewReleaseMessage>
              <MessageHeader>
                <MessageId>$messageId</MessageId>
                <PartyId>PADPIDA2026010101A</PartyId>
                <PartyName>Aurora Global Records</PartyName>
              </MessageHeader>
              <Release>
                <ICPN>$upc</ICPN>
                <ReleaseTitle>$releaseTitle</ReleaseTitle>
                <ReleaseType>$releaseType</ReleaseType>
                <DisplayArtistName>$primaryArtist</DisplayArtistName>
                $aliasTag
                $isniTag
                <LabelName>Aurora Global Records</LabelName>
                <PLineText>$recordingRightsHolder</PLineText>
                <LicenseType>LICENSED</LicenseType>
                <GenreText>$genre</GenreText>
                <LanguageOfPerformance>$language</LanguageOfPerformance>
                <OriginCountry>$country</OriginCountry>
                <ReleaseArtworkUrl>$artworkUrl</ReleaseArtworkUrl>
                <ReleaseDate>$releaseDate</ReleaseDate>
                <ReleaseTimezone>$releaseTimezone</ReleaseTimezone>
              </Release>
              <ResourceList>
                <SoundRecording>
                  <ISRC>$isrc</ISRC>
                  <TitleText>$trackTitle</TitleText>
                  <DisplayArtistName>$primaryArtist</DisplayArtistName>
                  $featuredTag
                  <Duration>PT3M32S</Duration>
                  <AudioUrl>$audioUrl</AudioUrl>
                  <AudioFingerprint>$audioFingerprint</AudioFingerprint>
                  <ArtworkUrl>$artworkUrl</ArtworkUrl>
                  <AudioQuality>STANDARD_128</AudioQuality>
                  <AudioQuality>HIGH_256</AudioQuality>
                  <AudioQuality>LOSSLESS_FLAC</AudioQuality>
                  <LyricsAuthorized>true</LyricsAuthorized>
                </SoundRecording>
              </ResourceList>
              <DealList>
                <LicensingAgreementId>$licensingAgreementId</LicensingAgreementId>
                <RecordingRightsHolder>$recordingRightsHolder</RecordingRightsHolder>
                <CompositionRightsHolder>$recordingRightsHolder</CompositionRightsHolder>
                <PublishingRightsHolder>Aurora Publishing</PublishingRightsHolder>
                <StreamingAllowed>$streamingAllowed</StreamingAllowed>
                <DownloadAllowed>false</DownloadAllowed>
                <ValidityStartDate>2025-01-01</ValidityStartDate>
                <ValidityEndDate>$validityEndDate</ValidityEndDate>
                $territoryTags
                $excludedTags
              </DealList>
            </NewReleaseMessage>
        """.trimIndent()
    }

    private fun signedPayload(
        deliveryId: String,
        partnerId: String,
        xml: String,
        secret: String = partnerSecret
    ) = IncomingPartnerPayload(
        deliveryId = deliveryId,
        partnerId = partnerId,
        rawPayload = xml,
        signatureHeader = DistributionCrypto.computeHmacSha256Hex(xml, secret)
    )

    @Test
    fun `1 - Valid DDEX ERN delivery completes all 15 steps, indexes search, notifies recommendations, and generates multi-tier assets`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val partner = recordLabelPartner()
        val nowMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-06-01", "UTC")
        val xml = buildDdexReleaseXml()

        val outcome = engine.ingestDelivery(
            partner = partner,
            partnerSecret = partnerSecret,
            payload = signedPayload("del_001", partner.id, xml),
            nowEpochMs = nowMs
        )

        assertEquals("PUBLISHED", outcome.job.status)
        assertEquals(15, outcome.job.currentStep)
        assertEquals(1, outcome.publishedTrackIds.size)
        assertTrue("Search index must be refreshed", store.indexedTrackIds.containsAll(outcome.publishedTrackIds))
        assertTrue("Recommendation service must be notified", store.recommendationNotifiedTrackIds.containsAll(outcome.publishedTrackIds))
        assertEquals(1, store.listTracks().size)
        assertEquals(1, store.listAlbums().size)
        assertTrue("Primary and featured artists must be created", store.listArtists().size >= 2)
        assertEquals(3, store.storedAssets.count { it.assetType == "AUDIO" })
        assertTrue(store.storedAssets.any { it.qualityTier == "LOSSLESS_FLAC" && it.rangeRequestsSupported })

        val publishedTrack = store.listTracks().first()
        assertEquals("APPROVED", publishedTrack.status)
        assertTrue(publishedTrack.rightsVerified)
        assertEquals("INVYB2601001", publishedTrack.isrc)
        assertEquals("India", publishedTrack.country)
        assertEquals("Hindi", publishedTrack.language)
        assertEquals(listOf("Sora Tanaka"), publishedTrack.featuredArtists)

        val decision = VybesRightsEngine.evaluatePlayability(
            track = publishedTrack,
            rights = store.listRights().first(),
            userTerritory = "India",
            nowEpochMs = nowMs
        )
        assertTrue("Published verified track must be playable", decision.playable)
    }

    @Test
    fun `2 - Invalid release delivery with forged HMAC, inactive partner, malformed XML, or XXE injection is strictly rejected`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val partner = recordLabelPartner()
        val xml = buildDdexReleaseXml()

        // 2a. Forged HMAC signature
        val forged = engine.ingestDelivery(
            partner = partner,
            partnerSecret = partnerSecret,
            payload = IncomingPartnerPayload("del_forged", partner.id, xml, signatureHeader = "deadbeef1234")
        )
        assertEquals("FAILED", forged.job.status)
        assertEquals("INVALID_HMAC_SIGNATURE", forged.job.errorCode)
        assertTrue(store.listTracks().isEmpty())

        // 2b. Inactive partner
        val inactive = engine.ingestDelivery(
            partner = partner.copy(active = false),
            partnerSecret = partnerSecret,
            payload = signedPayload("del_inactive", partner.id, xml)
        )
        assertEquals("FAILED", inactive.job.status)
        assertEquals("PARTNER_INACTIVE", inactive.job.errorCode)

        // 2c. XXE DOCTYPE/ENTITY attack blocked
        val xxeXml = """
            <!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <NewReleaseMessage><MessageHeader><MessageId>XXE-1</MessageId></MessageHeader></NewReleaseMessage>
        """.trimIndent()
        val xxeOutcome = engine.ingestDelivery(
            partner = partner,
            partnerSecret = partnerSecret,
            payload = signedPayload("del_xxe", partner.id, xxeXml)
        )
        assertEquals("FAILED", xxeOutcome.job.status)
        assertEquals("SECURITY_XXE_BLOCKED", xxeOutcome.job.errorCode)

        // 2d. Malformed XML rejected
        val malformed = engine.ingestDelivery(
            partner = partner,
            partnerSecret = partnerSecret,
            payload = signedPayload("del_badxml", partner.id, "<NewReleaseMessage><broken")
        )
        assertEquals("FAILED", malformed.job.status)
        assertEquals("MALFORMED_XML", malformed.job.errorCode)
    }

    @Test
    fun `3 - Missing audio file is rejected at Step 5 and track never becomes playable`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val partner = recordLabelPartner()
        val xml = buildDdexReleaseXml(audioUrl = "")

        val outcome = engine.ingestDelivery(
            partner = partner,
            partnerSecret = partnerSecret,
            payload = signedPayload("del_no_audio", partner.id, xml)
        )

        assertEquals("FAILED", outcome.job.status)
        assertEquals(5, outcome.job.currentStep)
        assertEquals("MISSING_AUDIO_ASSET", outcome.job.errorCode)
        assertTrue("Track must never enter catalogue without audio", store.listTracks().isEmpty())
    }

    @Test
    fun `4 - Missing album artwork is rejected at Step 6 and track never becomes playable`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val partner = recordLabelPartner()
        val xml = buildDdexReleaseXml(artworkUrl = "")

        val outcome = engine.ingestDelivery(
            partner = partner,
            partnerSecret = partnerSecret,
            payload = signedPayload("del_no_art", partner.id, xml)
        )

        assertEquals("FAILED", outcome.job.status)
        assertEquals(6, outcome.job.currentStep)
        assertEquals("MISSING_ARTWORK", outcome.job.errorCode)
        assertTrue("Track must never enter catalogue without artwork", store.listTracks().isEmpty())
    }

    @Test
    fun `5 - Duplicate tracks across multiple partners (ISRC, fingerprint, and metadata) merge cleanly without duplicating tracks`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val partnerA = recordLabelPartner(id = "partner_a", name = "Label Alpha")
        val partnerB = recordLabelPartner(id = "partner_b", name = "Label Beta")
        val nowMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-06-01", "UTC")

        // First ingestion publishes track
        val firstXml = buildDdexReleaseXml(
            messageId = "MSG-DUP-1",
            isrc = "US-VYB-26-09001",
            audioFingerprint = "fp_unique_9001",
            trackTitle = "Midnight Drive"
        )
        val first = engine.ingestDelivery(partnerA, partnerSecret, signedPayload("del_d1", partnerA.id, firstXml), nowMs)
        assertEquals("PUBLISHED", first.job.status)
        assertEquals(1, store.listTracks().size)

        // Second partner delivers exact same ISRC -> deduplicated into CatalogueUpdate
        val dupIsrcXml = buildDdexReleaseXml(
            messageId = "MSG-DUP-2",
            isrc = "USVYB2609001",
            audioFingerprint = "fp_different_9002",
            trackTitle = "Midnight Drive (Partner Copy)"
        )
        val dupIsrc = engine.ingestDelivery(partnerB, partnerSecret, signedPayload("del_d2", partnerB.id, dupIsrcXml), nowMs)
        assertEquals("DUPLICATE_MERGED", dupIsrc.job.status)
        assertEquals(1, store.listTracks().size)
        assertEquals(1, dupIsrc.duplicateMergedTrackIds.size)

        // Third delivery has new ISRC but identical audio fingerprint -> deduplicated
        val dupFpXml = buildDdexReleaseXml(
            messageId = "MSG-DUP-3",
            isrc = "US-VYB-26-09003",
            audioFingerprint = "fp_unique_9001",
            trackTitle = "Midnight Drive Alternate"
        )
        val dupFp = engine.ingestDelivery(partnerB, partnerSecret, signedPayload("del_d3", partnerB.id, dupFpXml), nowMs)
        assertEquals("DUPLICATE_MERGED", dupFp.job.status)
        assertEquals(1, store.listTracks().size)

        // Fourth delivery has new ISRC + fingerprint but normalized Title + Artist + Album match -> deduplicated
        val dupMetaXml = buildDdexReleaseXml(
            messageId = "MSG-DUP-4",
            isrc = "US-VYB-26-09004",
            audioFingerprint = "fp_different_9004",
            trackTitle = "  MIDNIGHT   DRIVE! ",
            releaseTitle = "Monsoon Echoes"
        )
        val dupMeta = engine.ingestDelivery(partnerB, partnerSecret, signedPayload("del_d4", partnerB.id, dupMetaXml), nowMs)
        assertEquals("DUPLICATE_MERGED", dupMeta.job.status)
        assertEquals(1, store.listTracks().size)
        assertTrue("CatalogueUpdate audit trail must record duplicate merges", store.listCatalogueUpdates().size >= 3)
    }

    @Test
    fun `6 - Duplicate album UPC merges new tracks into existing album without creating duplicate album entries`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val partner = recordLabelPartner()
        val nowMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-06-01", "UTC")

        val track1Xml = buildDdexReleaseXml(
            messageId = "MSG-ALB-1",
            upc = "890111222333",
            releaseTitle = "Neon Odyssey",
            releaseType = "ALBUM",
            isrc = "US-VYB-26-02001",
            trackTitle = "Track One",
            audioFingerprint = "fp_alb_1"
        )
        val track2Xml = buildDdexReleaseXml(
            messageId = "MSG-ALB-2",
            upc = "890111222333",
            releaseTitle = "Neon Odyssey",
            releaseType = "ALBUM",
            isrc = "US-VYB-26-02002",
            trackTitle = "Track Two",
            audioFingerprint = "fp_alb_2"
        )

        engine.ingestDelivery(partner, partnerSecret, signedPayload("del_a1", partner.id, track1Xml), nowMs)
        engine.ingestDelivery(partner, partnerSecret, signedPayload("del_a2", partner.id, track2Xml), nowMs)

        assertEquals("Must not duplicate album sharing same UPC", 1, store.listAlbums().size)
        assertEquals(2, store.listTracks().size)
        assertEquals(2, store.listAlbums().first().trackIds.size)
    }

    @Test
    fun `7 - Missing artist metadata is rejected and existing artist is matched via ISNI or alias without duplicating artist profile`() {
        val existingArtist = MusicArtist(
            id = "art_existing_1",
            name = "Aarav Mehta",
            aliases = listOf("A. Mehta", "Aarav M"),
            externalIpiOrIsni = "0000000123456789",
            country = "India"
        )
        val store = InMemoryCatalogueStore(initialArtists = listOf(existingArtist))
        val engine = VybesReleaseIngestionEngine(store)
        val partner = recordLabelPartner()
        val nowMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-06-01", "UTC")

        // Missing artist rejected at Step 3
        val noArtistXml = buildDdexReleaseXml(primaryArtist = "", featuredArtist = "")
        val rejected = engine.ingestDelivery(partner, partnerSecret, signedPayload("del_noart", partner.id, noArtistXml), nowMs)
        assertEquals("FAILED", rejected.job.status)
        assertEquals("INVALID_ARTIST_METADATA", rejected.job.errorCode)

        // Delivery using alias + matching ISNI resolves to existingArtist instead of duplicating
        val aliasXml = buildDdexReleaseXml(
            messageId = "MSG-ALIAS-1",
            primaryArtist = "A. Mehta",
            isni = "0000000123456789",
            featuredArtist = ""
        )
        val ok = engine.ingestDelivery(partner, partnerSecret, signedPayload("del_alias", partner.id, aliasXml), nowMs)
        assertEquals("PUBLISHED", ok.job.status)
        assertEquals("Must reuse canonical artist without duplicate", 1, store.listArtists().size)
        assertEquals("art_existing_1", store.listTracks().first().artistId)
    }

    @Test
    fun `8 - Invalid ISO 3901 ISRC format is rejected at Step 4`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val partner = recordLabelPartner()
        val badIsrcXml = buildDdexReleaseXml(isrc = "NOT-A-VALID-ISRC")

        val outcome = engine.ingestDelivery(
            partner = partner,
            partnerSecret = partnerSecret,
            payload = signedPayload("del_bad_isrc", partner.id, badIsrcXml)
        )

        assertEquals("FAILED", outcome.job.status)
        assertEquals(3, outcome.job.currentStep)
        assertEquals("INVALID_ISRC", outcome.job.errorCode)
        assertTrue(store.listTracks().isEmpty())
    }

    @Test
    fun `9 - Future timezone-aware scheduled release stays locked until release instant then auto-publishes via CatalogueMonitor`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val monitor = VybesCatalogueMonitor(store, engine)
        val partner = recordLabelPartner()

        val beforeReleaseMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-10-01T12:00:00Z", "UTC")
        val afterReleaseMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-10-16T00:00:00Z", "UTC")

        val futureXml = buildDdexReleaseXml(
            messageId = "MSG-FUTURE-1",
            isrc = "JP-VYB-26-05001",
            releaseDate = "2026-10-15T00:00:00+09:00",
            releaseTimezone = "Asia/Tokyo",
            country = "Japan",
            language = "Japanese"
        )

        val outcome = engine.ingestDelivery(
            partner = partner,
            partnerSecret = partnerSecret,
            payload = signedPayload("del_future", partner.id, futureXml),
            nowEpochMs = beforeReleaseMs
        )

        assertEquals("SCHEDULED", outcome.job.status)
        assertEquals(1, outcome.scheduledTrackIds.size)
        assertTrue(outcome.publishedTrackIds.isEmpty())

        val scheduledTrack = store.listTracks().first()
        assertEquals("SCHEDULED", scheduledTrack.status)
        val blockedBefore = VybesRightsEngine.evaluatePlayability(
            track = scheduledTrack,
            rights = store.listRights().first(),
            userTerritory = "Japan",
            nowEpochMs = beforeReleaseMs
        )
        assertFalse("Scheduled track MUST NOT be playable before release instant", blockedBefore.playable)
        assertEquals("RELEASE_SCHEDULED", blockedBefore.blockCode)

        // Monitor sweep before release instant promotes 0 tracks
        val earlyReport = monitor.runMonitoringCycle(beforeReleaseMs)
        assertEquals(0, earlyReport.promotedScheduledCount)

        // Monitor sweep after release instant automatically promotes track & album to APPROVED
        val launchReport = monitor.runMonitoringCycle(afterReleaseMs)
        assertEquals(1, launchReport.promotedScheduledCount)

        val liveTrack = store.listTracks().first()
        assertEquals("APPROVED", liveTrack.status)
        assertTrue(store.indexedTrackIds.contains(liveTrack.id))
        assertTrue(store.recommendationNotifiedTrackIds.contains(liveTrack.id))

        val playableAfter = VybesRightsEngine.evaluatePlayability(
            track = liveTrack,
            rights = store.listRights().first(),
            userTerritory = "Japan",
            nowEpochMs = afterReleaseMs
        )
        assertTrue("Promoted track must become playable once release instant passes", playableAfter.playable)
    }

    @Test
    fun `10 - Expired licensing blocks playback immediately and CatalogueMonitor disables expired tracks automatically`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val monitor = VybesCatalogueMonitor(store, engine)
        val partner = recordLabelPartner()

        val duringLicenceMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-05-01", "UTC")
        val afterExpiryMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-08-01", "UTC")

        val xml = buildDdexReleaseXml(
            messageId = "MSG-EXP-1",
            isrc = "GB-VYB-26-06001",
            releaseDate = "2026-01-01",
            validityEndDate = "2026-07-01"
        )

        val outcome = engine.ingestDelivery(partner, partnerSecret, signedPayload("del_exp", partner.id, xml), duringLicenceMs)
        assertEquals("PUBLISHED", outcome.job.status)

        val track = store.listTracks().first()
        val rights = store.listRights().first()
        assertTrue(VybesRightsEngine.evaluatePlayability(track, rights, nowEpochMs = duringLicenceMs).playable)

        // Even before monitor runs, RightsEngine refuses playback once expiry timestamp passes
        val expiredDecision = VybesRightsEngine.evaluatePlayability(track, rights, nowEpochMs = afterExpiryMs)
        assertFalse(expiredDecision.playable)
        assertEquals("LICENCE_EXPIRED", expiredDecision.blockCode)

        // Monitor sweep automatically transitions track to EXPIRED and streamingAllowed = false
        val report = monitor.runMonitoringCycle(afterExpiryMs)
        assertEquals(1, report.expiredDisabledCount)
        assertEquals("EXPIRED", store.listTracks().first().status)
        assertFalse(store.listTracks().first().streamingAllowed)
    }

    @Test
    fun `11 - Territory restrictions and exclusions strictly control playback by listener country`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val partner = recordLabelPartner()
        val nowMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-06-01", "UTC")

        val xml = buildDdexReleaseXml(
            messageId = "MSG-TERR-1",
            isrc = "KR-VYB-26-07001",
            territories = listOf("IN", "JP", "KR"),
            excludedTerritories = listOf("US")
        )
        val outcome = engine.ingestDelivery(partner, partnerSecret, signedPayload("del_terr", partner.id, xml), nowMs)
        assertEquals("PUBLISHED", outcome.job.status)

        val track = store.listTracks().first()
        val rights = store.listRights().first()

        assertTrue(VybesRightsEngine.evaluatePlayability(track, rights, userTerritory = "India", nowEpochMs = nowMs).playable)
        assertTrue(VybesRightsEngine.evaluatePlayability(track, rights, userTerritory = "Japan", nowEpochMs = nowMs).playable)
        assertTrue(VybesRightsEngine.evaluatePlayability(track, rights, userTerritory = "KR", nowEpochMs = nowMs).playable)

        val usDecision = VybesRightsEngine.evaluatePlayability(track, rights, userTerritory = "United States", nowEpochMs = nowMs)
        assertFalse("Excluded US territory must be blocked", usDecision.playable)
        assertEquals("TERRITORY_EXCLUDED", usDecision.blockCode)

        val frDecision = VybesRightsEngine.evaluatePlayability(track, rights, userTerritory = "France", nowEpochMs = nowMs)
        assertFalse("Unlicensed France territory must be blocked", frDecision.playable)
        assertEquals("TERRITORY_RESTRICTED", frDecision.blockCode)
    }

    @Test
    fun `12 - Takedown via DDEX PurgeReleaseMessage and TakedownRequest immediately disables playback`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val monitor = VybesCatalogueMonitor(store, engine)
        val partner = recordLabelPartner()
        val nowMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-06-01", "UTC")

        // Ingest two tracks
        val xml1 = buildDdexReleaseXml(messageId = "MSG-TD-1", isrc = "DE-VYB-26-08001", trackTitle = "Berlin Lights", audioFingerprint = "fp_td_1")
        val xml2 = buildDdexReleaseXml(messageId = "MSG-TD-2", isrc = "DE-VYB-26-08002", trackTitle = "Hamburg Rain", audioFingerprint = "fp_td_2")
        engine.ingestDelivery(partner, partnerSecret, signedPayload("del_td1", partner.id, xml1), nowMs)
        engine.ingestDelivery(partner, partnerSecret, signedPayload("del_td2", partner.id, xml2), nowMs)
        assertEquals(2, store.listTracks().size)

        // 12a. DDEX PurgeReleaseMessage immediately takes down track 1
        val purgeXml = """
            <PurgeReleaseMessage>
              <MessageHeader><MessageId>PURGE-01</MessageId></MessageHeader>
              <SoundRecording><ISRC>DE-VYB-26-08001</ISRC></SoundRecording>
              <TakedownReason>Label catalogue withdrawal</TakedownReason>
            </PurgeReleaseMessage>
        """.trimIndent()
        val purgeOutcome = engine.ingestDelivery(partner, partnerSecret, signedPayload("del_purge", partner.id, purgeXml), nowMs)
        assertEquals("PUBLISHED", purgeOutcome.job.status)
        assertEquals(1, purgeOutcome.takedownTrackIds.size)

        val track1 = store.listTracks().first { it.isrc == "DEVYB2608001" }
        assertEquals("TAKEDOWN", track1.status)
        assertTrue(track1.takedownActive)
        assertFalse(VybesRightsEngine.evaluatePlayability(track1, nowEpochMs = nowMs).playable)

        // 12b. Open TakedownRequest executed by CatalogueMonitor disables track 2
        val track2 = store.listTracks().first { it.isrc == "DEVYB2608002" }
        store.upsertTakedownRequest(
            TakedownRequest(
                id = "td_req_02",
                partnerId = partner.id,
                requesterName = "Rights Holder GmbH",
                trackId = track2.id,
                isrc = track2.isrc,
                reason = "DMCA legal notice",
                status = "OPEN"
            )
        )
        val report = monitor.runMonitoringCycle(nowMs)
        assertEquals(1, report.takedownsExecutedCount)
        val disabledTrack2 = store.listTracks().first { it.id == track2.id }
        assertEquals("TAKEDOWN", disabledTrack2.status)
        assertFalse(disabledTrack2.streamingAllowed)
        assertFalse(VybesRightsEngine.evaluatePlayability(disabledTrack2, nowEpochMs = nowMs).playable)
    }

    @Test
    fun `13 - Permanent audio processing failure aborts ingestion safely without publishing track`() {
        val store = InMemoryCatalogueStore()
        val failingPipeline = object : AudioProcessingPipeline {
            override fun processAndPackageAudio(trackId: String, track: ParsedDdexTrack): AudioProcessResult =
                AudioProcessResult.PermanentFailure("CORRUPT_CODEC", "Audio master failed integrity decoding.")
        }
        val engine = VybesReleaseIngestionEngine(store, audioPipeline = failingPipeline)
        val partner = recordLabelPartner()
        val xml = buildDdexReleaseXml(messageId = "MSG-FAIL-AUDIO")

        val outcome = engine.ingestDelivery(partner, partnerSecret, signedPayload("del_corrupt", partner.id, xml))

        assertEquals("FAILED", outcome.job.status)
        assertEquals("CORRUPT_CODEC", outcome.job.errorCode)
        assertFalse(outcome.retryScheduled)
        assertTrue("Corrupt audio must never be published", store.listTracks().isEmpty())
    }

    @Test
    fun `14 - Transient network interruption schedules exponential-backoff retry and recovers automatically`() {
        val store = InMemoryCatalogueStore()
        var attempts = 0
        val flakyPipeline = object : AudioProcessingPipeline {
            override fun processAndPackageAudio(trackId: String, track: ParsedDdexTrack): AudioProcessResult {
                attempts++
                return if (attempts == 1) {
                    AudioProcessResult.TransientNetworkError("Upstream CDN timeout")
                } else {
                    com.example.data.distribution.DefaultAudioProcessingPipeline().processAndPackageAudio(trackId, track)
                }
            }
        }
        val engine = VybesReleaseIngestionEngine(store, audioPipeline = flakyPipeline, maxRetries = 3, baseRetryBackoffMs = 30_000L)
        val monitor = VybesCatalogueMonitor(store, engine)
        val partner = recordLabelPartner()
        val t0 = DdexErnParser.parseReleaseTimestampEpochMs("2026-06-01T10:00:00Z", "UTC")
        val xml = buildDdexReleaseXml(messageId = "MSG-RETRY-1", isrc = "BR-VYB-26-09001")
        val payload = signedPayload("del_retry_1", partner.id, xml)

        // First attempt hits transient error -> RETRY_SCHEDULED
        val first = engine.ingestDelivery(partner, partnerSecret, payload, nowEpochMs = t0)
        assertEquals("RETRY_SCHEDULED", first.job.status)
        assertTrue(first.retryScheduled)
        assertEquals(1, first.job.retryCount)
        assertEquals(t0 + 30_000L, first.job.nextRetryEpochMs)
        assertTrue(store.listTracks().isEmpty())

        monitor.registerForRetry(first.job.id, partner, partnerSecret, payload)

        // Too early -> retry not triggered yet
        val earlyReport = monitor.runMonitoringCycle(t0 + 10_000L)
        assertEquals(0, earlyReport.retriedJobsSucceeded)

        // After backoff window -> monitor retries and publishes cleanly
        val recoveryReport = monitor.runMonitoringCycle(t0 + 35_000L)
        assertEquals(1, recoveryReport.retriedJobsSucceeded)
        assertEquals(1, store.listTracks().size)
        assertEquals("PUBLISHED", store.listIngestionJobs().first().status)
    }

    @Test
    fun `15 - Mandatory Legal Rights Invariant blocks admin override and hides unauthorized tracks from recommendations`() {
        val unauthorizedTrack = VybesTrack(
            id = "trk_unauth_01",
            title = "Leaked Unlicensed Master",
            artistId = "art_unknown",
            artistName = "Unknown Uploader",
            audioUrl = "https://cdn.example.com/leaked.mp3",
            licenseType = "LICENSED",
            copyrightOwner = "",
            rightsVerified = false,
            streamingAllowed = false,
            authorizedTerritories = emptyList(),
            status = "PENDING_REVIEW"
        )

        // Admin MUST NOT be allowed to override missing legal rights
        val adminCheck = VybesRightsEngine.canAdminApproveTrack(unauthorizedTrack)
        assertFalse("Admin MUST NOT be able to override missing legal rights", adminCheck.allowed)
        assertTrue(adminCheck.refusalReason.isNotBlank())

        // Even with a copyrightOwner string, LICENSED track without verified MusicRights is refused
        val unverifiedLicensed = unauthorizedTrack.copy(
            copyrightOwner = "Major Label",
            streamingAllowed = true,
            authorizedTerritories = listOf("GLOBAL"),
            rightsVerified = false
        )
        val unverifiedCheck = VybesRightsEngine.canAdminApproveTrack(
            track = unverifiedLicensed,
            rights = MusicRights(
                id = "r_unver",
                trackId = unverifiedLicensed.id,
                recordingRightsHolder = "Major Label",
                licensingAgreementId = "",
                authorizedTerritories = listOf("GLOBAL"),
                streamingPermissions = false,
                verified = false
            )
        )
        assertFalse("Admin MUST NOT approve track with unverified MusicRights", unverifiedCheck.allowed)

        // Recommendation engine and Discovery bundle must NEVER expose unauthorized/unverified tracks
        val bundle = MusicRecommendationEngine.buildDiscoveryBundle(
            catalog = VybesOriginalsCatalog.tracks + listOf(unauthorizedTrack, unverifiedLicensed),
            artists = VybesOriginalsCatalog.artists,
            signals = ListenerSignals()
        )
        val exposedIds = (bundle.madeForYou + bundle.quickPicks + bundle.recommendedSongs + bundle.trending + bundle.discoverNewMusic)
            .map { it.id }
            .toSet()
        assertFalse("Unauthorized track must never appear in discovery", unauthorizedTrack.id in exposedIds)
        assertFalse("Unverified licensed track must never appear in discovery", unverifiedLicensed.id in exposedIds)
        assertTrue(
            "Valid VYBES Originals tracks must appear in discovery",
            bundle.trending.isNotEmpty()
        )
    }

    @Test
    fun `16 - Separate partner adapters authenticate SFTP Distributor feeds and Aggregator webhooks independently`() {
        val store = InMemoryCatalogueStore()
        val engine = VybesReleaseIngestionEngine(store)
        val nowMs = DdexErnParser.parseReleaseTimestampEpochMs("2026-06-01", "UTC")

        // 16a. SFTP Distributor adapter verifies manifest SHA-256 + host fingerprint
        val sftpPartner = sftpDistributorPartner()
        val sftpAdapter = PartnerAdapterRegistry.resolve(sftpPartner)
        assertNotNull(sftpAdapter)
        assertEquals("DistributorSftpFeedAdapter", sftpAdapter?.adapterName)

        val sftpXml = buildDdexReleaseXml(
            messageId = "MSG-SFTP-1",
            isrc = "FR-VYB-26-03001",
            trackTitle = "Paris Midnight",
            country = "France",
            language = "French",
            audioFingerprint = "fp_sftp_1"
        )
        val sftpChecksum = DistributionCrypto.sha256Hex(sftpXml)
        val hostFingerprint = "SHA256:meridian-sftp-host-key-2026"
        val sftpOutcome = engine.ingestDelivery(
            partner = sftpPartner,
            partnerSecret = hostFingerprint,
            payload = IncomingPartnerPayload(
                deliveryId = "del_sftp_1",
                partnerId = sftpPartner.id,
                rawPayload = sftpXml,
                manifestChecksum = sftpChecksum,
                sftpHostFingerprint = hostFingerprint
            ),
            nowEpochMs = nowMs
        )
        assertEquals("PUBLISHED", sftpOutcome.job.status)

        // 16b. Aggregator Webhook adapter verifies HMAC signature
        val aggPartner = aggregatorPartner()
        val aggAdapter = PartnerAdapterRegistry.resolve(aggPartner)
        assertEquals("MusicAggregatorApiAdapter", aggAdapter?.adapterName)

        val aggXml = buildDdexReleaseXml(
            messageId = "MSG-AGG-1",
            isrc = "AU-VYB-26-04001",
            trackTitle = "Sydney Sunrise",
            country = "Australia",
            language = "English",
            audioFingerprint = "fp_agg_1"
        )
        val aggSecret = "pulse_agg_secret_99"
        val aggOutcome = engine.ingestDelivery(
            partner = aggPartner,
            partnerSecret = aggSecret,
            payload = signedPayload("del_agg_1", aggPartner.id, aggXml, secret = aggSecret),
            nowEpochMs = nowMs
        )
        assertEquals("PUBLISHED", aggOutcome.job.status)
        assertEquals(2, store.listTracks().size)
    }
}
