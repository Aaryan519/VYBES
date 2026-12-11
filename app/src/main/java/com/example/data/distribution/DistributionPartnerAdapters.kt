package com.example.data.distribution

import com.example.data.model.DistributionPartner
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class IncomingPartnerPayload(
    val deliveryId: String,
    val partnerId: String,
    val rawPayload: String,
    val signatureHeader: String = "",
    val authToken: String = "",
    val manifestChecksum: String = "",
    val sftpHostFingerprint: String = "",
    val receivedAtEpochMs: Long = System.currentTimeMillis()
)

data class PartnerAuthResult(
    val authenticated: Boolean,
    val errorCode: String = "",
    val message: String = ""
)

object DistributionCrypto {

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun computeHmacSha256Hex(payload: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val bytes = mac.doFinal(payload.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Constant-time signature verification preventing timing side-channel attacks.
     */
    fun verifyHmacSha256(payload: String, providedSignatureHex: String, secret: String): Boolean {
        if (providedSignatureHex.isBlank() || secret.isBlank()) return false
        val expected = computeHmacSha256Hex(payload, secret)
        return MessageDigest.isEqual(
            expected.lowercase().toByteArray(Charsets.UTF_8),
            providedSignatureHex.trim().lowercase().toByteArray(Charsets.UTF_8)
        )
    }
}

/**
 * Dedicated adapter contract per distribution partner type & delivery protocol.
 * Partners never share assumptions about transport, authentication, or payload layout.
 */
interface DistributionPartnerAdapter {
    val adapterName: String
    val supportedPartnerType: String
    val supportedDeliveryMethod: String

    fun authenticate(
        partner: DistributionPartner,
        payload: IncomingPartnerPayload,
        partnerSecret: String
    ): PartnerAuthResult

    fun parsePayload(payload: IncomingPartnerPayload): DdexParseResult
}

/**
 * Adapter for Record Labels delivering DDEX ERN XML over authenticated HTTPS API webhooks.
 */
class RecordLabelDdexApiAdapter : DistributionPartnerAdapter {
    override val adapterName = "RecordLabelDdexApiAdapter"
    override val supportedPartnerType = "RECORD_LABEL"
    override val supportedDeliveryMethod = "DDEX_ERN_API"

    override fun authenticate(
        partner: DistributionPartner,
        payload: IncomingPartnerPayload,
        partnerSecret: String
    ): PartnerAuthResult {
        if (!partner.active || !partner.verified) {
            return PartnerAuthResult(false, "PARTNER_INACTIVE", "Record label partner is not verified or active.")
        }
        val validSig = DistributionCrypto.verifyHmacSha256(payload.rawPayload, payload.signatureHeader, partnerSecret)
        return if (validSig) {
            PartnerAuthResult(true, message = "HMAC-SHA256 DDEX API signature verified.")
        } else {
            PartnerAuthResult(false, "INVALID_HMAC_SIGNATURE", "HMAC-SHA256 webhook signature mismatch.")
        }
    }

    override fun parsePayload(payload: IncomingPartnerPayload): DdexParseResult =
        DdexErnParser.parseXml(payload.rawPayload)
}

/**
 * Adapter for Music Distributors delivering DDEX ERN XML batches via secure SFTP dropboxes.
 */
class DistributorSftpFeedAdapter : DistributionPartnerAdapter {
    override val adapterName = "DistributorSftpFeedAdapter"
    override val supportedPartnerType = "DISTRIBUTOR"
    override val supportedDeliveryMethod = "SFTP_FEED"

    override fun authenticate(
        partner: DistributionPartner,
        payload: IncomingPartnerPayload,
        partnerSecret: String
    ): PartnerAuthResult {
        if (!partner.active || !partner.verified) {
            return PartnerAuthResult(false, "PARTNER_INACTIVE", "Distributor SFTP partner is not verified or active.")
        }
        val computedHash = DistributionCrypto.sha256Hex(payload.rawPayload)
        if (payload.manifestChecksum.isBlank() ||
            !MessageDigest.isEqual(
                computedHash.toByteArray(Charsets.UTF_8),
                payload.manifestChecksum.trim().lowercase().toByteArray(Charsets.UTF_8)
            )
        ) {
            return PartnerAuthResult(false, "SFTP_MANIFEST_MISMATCH", "SFTP batch manifest SHA-256 checksum mismatch.")
        }
        val expectedFingerprint = partnerSecret.trim()
        if (expectedFingerprint.isNotEmpty() &&
            !MessageDigest.isEqual(
                expectedFingerprint.toByteArray(Charsets.UTF_8),
                payload.sftpHostFingerprint.trim().toByteArray(Charsets.UTF_8)
            )
        ) {
            return PartnerAuthResult(false, "SFTP_HOST_UNTRUSTED", "SFTP host key fingerprint does not match registered partner.")
        }
        return PartnerAuthResult(true, message = "SFTP feed manifest and host key verified.")
    }

    override fun parsePayload(payload: IncomingPartnerPayload): DdexParseResult =
        DdexErnParser.parseXml(payload.rawPayload)
}

/**
 * Adapter for Music Aggregators delivering DDEX ERN feeds via signed webhook notifications.
 */
class MusicAggregatorApiAdapter : DistributionPartnerAdapter {
    override val adapterName = "MusicAggregatorApiAdapter"
    override val supportedPartnerType = "AGGREGATOR"
    override val supportedDeliveryMethod = "AGGREGATOR_WEBHOOK"

    override fun authenticate(
        partner: DistributionPartner,
        payload: IncomingPartnerPayload,
        partnerSecret: String
    ): PartnerAuthResult {
        if (!partner.active || !partner.verified) {
            return PartnerAuthResult(false, "PARTNER_INACTIVE", "Aggregator partner is not verified or active.")
        }
        val sigOk = DistributionCrypto.verifyHmacSha256(payload.rawPayload, payload.signatureHeader, partnerSecret)
        if (!sigOk) {
            return PartnerAuthResult(false, "AGGREGATOR_AUTH_FAILED", "Aggregator webhook signature rejected.")
        }
        return PartnerAuthResult(true, message = "Aggregator webhook authenticated.")
    }

    override fun parsePayload(payload: IncomingPartnerPayload): DdexParseResult =
        DdexErnParser.parseXml(payload.rawPayload)
}

/**
 * Adapter for Licensed Catalogue Providers supplying bulk rights-cleared international catalogues.
 */
class LicensedCatalogueProviderAdapter : DistributionPartnerAdapter {
    override val adapterName = "LicensedCatalogueProviderAdapter"
    override val supportedPartnerType = "LICENSED_PROVIDER"
    override val supportedDeliveryMethod = "DDEX_ERN_API"

    override fun authenticate(
        partner: DistributionPartner,
        payload: IncomingPartnerPayload,
        partnerSecret: String
    ): PartnerAuthResult {
        if (!partner.active || !partner.verified) {
            return PartnerAuthResult(false, "PARTNER_INACTIVE", "Licensed catalogue provider is inactive or unverified.")
        }
        val tokenMatch = payload.authToken.isNotBlank() &&
            MessageDigest.isEqual(
                DistributionCrypto.sha256Hex(payload.authToken).toByteArray(Charsets.UTF_8),
                DistributionCrypto.sha256Hex(partnerSecret).toByteArray(Charsets.UTF_8)
            )
        val hmacMatch = DistributionCrypto.verifyHmacSha256(payload.rawPayload, payload.signatureHeader, partnerSecret)
        return if (tokenMatch || hmacMatch) {
            PartnerAuthResult(true, message = "Licensed catalogue provider authenticated.")
        } else {
            PartnerAuthResult(false, "PROVIDER_AUTH_FAILED", "Licensed provider API credentials invalid.")
        }
    }

    override fun parsePayload(payload: IncomingPartnerPayload): DdexParseResult =
        DdexErnParser.parseXml(payload.rawPayload)
}

/**
 * Adapter for Independent Artists submitting original works via VYBES Artist Studio.
 */
class IndependentArtistDirectAdapter : DistributionPartnerAdapter {
    override val adapterName = "IndependentArtistDirectAdapter"
    override val supportedPartnerType = "INDEPENDENT_ARTIST"
    override val supportedDeliveryMethod = "DIRECT_STUDIO"

    override fun authenticate(
        partner: DistributionPartner,
        payload: IncomingPartnerPayload,
        partnerSecret: String
    ): PartnerAuthResult {
        if (!partner.active) {
            return PartnerAuthResult(false, "ARTIST_CHANNEL_DISABLED", "Direct studio intake is disabled.")
        }
        val sigOk = DistributionCrypto.verifyHmacSha256(payload.rawPayload, payload.signatureHeader, partnerSecret)
        return if (sigOk) {
            PartnerAuthResult(true, message = "Independent artist direct studio submission verified.")
        } else {
            PartnerAuthResult(false, "STUDIO_TOKEN_INVALID", "Artist studio submission signature invalid.")
        }
    }

    override fun parsePayload(payload: IncomingPartnerPayload): DdexParseResult =
        DdexErnParser.parseXml(payload.rawPayload)
}

object PartnerAdapterRegistry {
    private val adapters: List<DistributionPartnerAdapter> = listOf(
        RecordLabelDdexApiAdapter(),
        DistributorSftpFeedAdapter(),
        MusicAggregatorApiAdapter(),
        LicensedCatalogueProviderAdapter(),
        IndependentArtistDirectAdapter()
    )

    fun resolve(partner: DistributionPartner): DistributionPartnerAdapter? {
        return adapters.firstOrNull {
            it.supportedPartnerType.equals(partner.partnerType, ignoreCase = true) &&
                it.supportedDeliveryMethod.equals(partner.deliveryMethod, ignoreCase = true)
        } ?: adapters.firstOrNull {
            it.supportedDeliveryMethod.equals(partner.deliveryMethod, ignoreCase = true)
        } ?: adapters.firstOrNull {
            it.supportedPartnerType.equals(partner.partnerType, ignoreCase = true)
        }
    }

    fun allAdapters(): List<DistributionPartnerAdapter> = adapters
}
