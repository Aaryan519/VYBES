package com.example.data.distribution

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory

data class ParsedDdexTrack(
    val isrc: String,
    val title: String,
    val primaryArtist: String,
    val featuredArtists: List<String> = emptyList(),
    val artistIpiOrIsni: String = "",
    val albumTitle: String = "",
    val genre: String = "Pop",
    val mood: String = "Chill",
    val language: String = "English",
    val country: String = "Global",
    val category: String = "SONG",
    val durationMs: Long = 0L,
    val explicit: Boolean = false,
    val audioUrl: String = "",
    val audioSha256: String = "",
    val audioFingerprint: String = "",
    val artworkUrl: String = "",
    val availableQualities: List<String> = listOf("STANDARD_128", "HIGH_256"),
    val lyricsLrc: String = "",
    val lyricsAuthorized: Boolean = false
)

data class ParsedDdexDeal(
    val licensingAgreementId: String = "",
    val recordingRightsHolder: String = "",
    val compositionRightsHolder: String = "",
    val publishingRightsHolder: String = "",
    val authorizedTerritories: List<String> = emptyList(),
    val excludedTerritories: List<String> = emptyList(),
    val streamingAllowed: Boolean = false,
    val downloadAllowed: Boolean = false,
    val royaltyTerms: String = "STANDARD_STREAMING",
    val startEpochMs: Long = 0L,
    val expirationEpochMs: Long = 0L,
    val takedownFlag: Boolean = false,
    val takedownReason: String = ""
)

data class ParsedDdexRelease(
    val messageId: String,
    val messageType: String, // NEW_RELEASE, UPDATE, TAKEDOWN
    val senderPartyId: String,
    val senderPartyName: String,
    val upc: String,
    val releaseTitle: String,
    val releaseType: String, // SINGLE, EP, ALBUM, COMPILATION, SOUNDTRACK, PODCAST
    val primaryArtist: String,
    val artistAliases: List<String> = emptyList(),
    val artistIpiOrIsni: String = "",
    val labelName: String = "",
    val copyrightOwner: String = "",
    val licenseType: String = "LICENSED",
    val genre: String = "Pop",
    val language: String = "English",
    val country: String = "Global",
    val artworkUrl: String = "",
    val releaseDate: String = "",
    val releaseTimezone: String = "UTC",
    val releaseTimestampEpochMs: Long = 0L,
    val tracks: List<ParsedDdexTrack> = emptyList(),
    val deal: ParsedDdexDeal = ParsedDdexDeal()
)

sealed interface DdexParseResult {
    data class Success(val release: ParsedDdexRelease) : DdexParseResult
    data class Failure(val code: String, val message: String) : DdexParseResult
}

/**
 * Industry-standard DDEX ERN XML release parser with strict XXE hardening,
 * ISO 3901 ISRC / UPC validation, and API-24-compatible timezone-aware date parsing.
 */
object DdexErnParser {

    // ISO 3901: CC-XXX-YY-NNNNN (12 chars without hyphens)
    private val ISRC_REGEX = Regex("^[A-Z]{2}[A-Z0-9]{3}\\d{7}$")
    private val UPC_REGEX = Regex("^\\d{12,14}$")
    private val ISO_DURATION_REGEX = Regex("^PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+(?:\\.\\d+)?)S)?$", RegexOption.IGNORE_CASE)

    fun normalizeIsrc(raw: String): String = raw.trim().uppercase(Locale.US).replace("-", "").replace(" ", "")

    fun isValidIsrc(raw: String): Boolean = ISRC_REGEX.matches(normalizeIsrc(raw))

    fun normalizeUpc(raw: String): String = raw.trim().replace("-", "").replace(" ", "")

    fun isValidUpc(raw: String): Boolean = UPC_REGEX.matches(normalizeUpc(raw))

    /**
     * Parses YYYY-MM-DD or full ISO-8601 datetime (with Z or +/-HH:MM) into UTC epoch milliseconds,
     * applying [timezoneId] when only a calendar date is provided.
     */
    fun parseReleaseTimestampEpochMs(dateOrIso: String, timezoneId: String = "UTC"): Long {
        val clean = dateOrIso.trim()
        if (clean.isEmpty()) return 0L
        val tz = TimeZone.getTimeZone(timezoneId.ifBlank { "UTC" })

        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX" to false,
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX" to false,
            "yyyy-MM-dd'T'HH:mm:ss'Z'" to true,
            "yyyy-MM-dd'T'HH:mm:ss" to false,
            "yyyy-MM-dd" to false
        )
        for ((pattern, forceUtc) in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = if (forceUtc) TimeZone.getTimeZone("UTC") else tz
                }
                val parsed = sdf.parse(clean)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try next ISO format
            }
        }
        return 0L
    }

    fun formatEpochToIsoDate(epochMs: Long, timezoneId: String = "UTC"): String {
        if (epochMs <= 0L) return "2026-01-01"
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone(timezoneId.ifBlank { "UTC" })
        }
        return sdf.format(java.util.Date(epochMs))
    }

    fun parseIsoDurationMs(iso: String): Long {
        val clean = iso.trim()
        if (clean.isEmpty()) return 0L
        clean.toLongOrNull()?.let { ms -> return ms }
        val match = ISO_DURATION_REGEX.matchEntire(clean) ?: return 0L
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        val seconds = match.groupValues[3].toDoubleOrNull() ?: 0.0
        return ((hours * 3600 + minutes * 60) * 1000L) + (seconds * 1000.0).toLong()
    }

    fun parseXml(xmlPayload: String): DdexParseResult {
        val trimmed = xmlPayload.trim()
        if (trimmed.isEmpty()) {
            return DdexParseResult.Failure("EMPTY_PAYLOAD", "DDEX ERN XML payload is empty.")
        }
        val upper = trimmed.uppercase(Locale.US)
        if (upper.contains("<!DOCTYPE") || upper.contains("<!ENTITY") || upper.contains("SYSTEM \"")) {
            return DdexParseResult.Failure(
                "SECURITY_XXE_BLOCKED",
                "Rejected DDEX XML containing disallowed DOCTYPE/ENTITY declarations."
            )
        }

        val doc: Document = try {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isExpandEntityReferences = false
                isXIncludeAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            }
            dbf.newDocumentBuilder().parse(InputSource(StringReader(trimmed)))
        } catch (e: Exception) {
            return DdexParseResult.Failure("MALFORMED_XML", "Malformed DDEX ERN XML: ${e.message}")
        }

        val root = doc.documentElement
            ?: return DdexParseResult.Failure("MISSING_ROOT", "DDEX XML missing root element.")
        val rootTag = root.tagName.substringAfter(":")
        if (rootTag != "NewReleaseMessage" && rootTag != "PurgeReleaseMessage") {
            return DdexParseResult.Failure(
                "UNSUPPORTED_DDEX_ROOT",
                "Unsupported DDEX root element <$rootTag>. Expected NewReleaseMessage or PurgeReleaseMessage."
            )
        }

        val messageId = firstText(root, "MessageId")
        if (messageId.isBlank()) {
            return DdexParseResult.Failure("MISSING_MESSAGE_ID", "DDEX MessageHeader/MessageId is required.")
        }

        val senderPartyId = firstText(root, "PartyId")
        val senderPartyName = firstText(root, "PartyName").ifBlank { firstText(root, "FullName") }
        val explicitMessageType = firstText(root, "MessageType").uppercase(Locale.US)
        val isPurge = rootTag == "PurgeReleaseMessage" ||
            explicitMessageType == "TAKEDOWN" ||
            firstText(root, "TakedownFlag").equals("true", ignoreCase = true)
        val messageType = when {
            isPurge -> "TAKEDOWN"
            explicitMessageType == "UPDATE" -> "UPDATE"
            else -> "NEW_RELEASE"
        }

        val upc = normalizeUpc(firstText(root, "ICPN").ifBlank { firstText(root, "UPC") })
        val releaseTitle = firstText(root, "ReleaseTitle").ifBlank { firstText(root, "TitleText") }
        val releaseType = firstText(root, "ReleaseType").uppercase(Locale.US).ifBlank { "SINGLE" }
        val primaryArtist = firstText(root, "DisplayArtistName").ifBlank { firstText(root, "ArtistName") }
        val artistAliases = allTexts(root, "ArtistAlias").filter { it.isNotBlank() }
        val artistIpiOrIsni = firstText(root, "ISNI").ifBlank { firstText(root, "IPI") }
        val labelName = firstText(root, "LabelName")
        val copyrightOwner = firstText(root, "PLineText")
            .ifBlank { firstText(root, "CLineText") }
            .ifBlank { firstText(root, "CopyrightOwner") }
            .ifBlank { labelName }
        val licenseType = firstText(root, "LicenseType").uppercase(Locale.US).ifBlank { "LICENSED" }
        val genre = firstText(root, "GenreText").ifBlank { "Pop" }
        val language = firstText(root, "LanguageOfPerformance").ifBlank { "English" }
        val country = firstText(root, "OriginCountry").ifBlank { "Global" }
        val releaseArtworkUrl = firstText(root, "ReleaseArtworkUrl").ifBlank { firstText(root, "ArtworkUrl") }
        val releaseDate = firstText(root, "ReleaseDate")
        val releaseTimezone = firstText(root, "ReleaseTimezone").ifBlank { "UTC" }
        val releaseTimestampEpochMs = parseReleaseTimestampEpochMs(releaseDate, releaseTimezone)

        // Parse Deal / Licensing block
        val authorizedTerritories = allTexts(root, "TerritoryCode")
            .map { it.trim().uppercase(Locale.US) }
            .filter { it.isNotBlank() }
            .distinct()
        val excludedTerritories = allTexts(root, "ExcludedTerritoryCode")
            .map { it.trim().uppercase(Locale.US) }
            .filter { it.isNotBlank() }
            .distinct()
        val startEpochMs = parseReleaseTimestampEpochMs(firstText(root, "ValidityStartDate"), "UTC")
        val expirationEpochMs = parseReleaseTimestampEpochMs(firstText(root, "ValidityEndDate"), "UTC")
        val useTypes = allTexts(root, "UseType").map { it.trim().uppercase(Locale.US) }
        val streamingAllowed = firstText(root, "StreamingAllowed").equals("true", ignoreCase = true) ||
            useTypes.any { it.contains("STREAM") }
        val downloadAllowed = firstText(root, "DownloadAllowed").equals("true", ignoreCase = true) ||
            useTypes.any { it.contains("DOWNLOAD") }
        val deal = ParsedDdexDeal(
            licensingAgreementId = firstText(root, "LicensingAgreementId"),
            recordingRightsHolder = firstText(root, "RecordingRightsHolder").ifBlank { copyrightOwner },
            compositionRightsHolder = firstText(root, "CompositionRightsHolder").ifBlank { copyrightOwner },
            publishingRightsHolder = firstText(root, "PublishingRightsHolder").ifBlank { copyrightOwner },
            authorizedTerritories = authorizedTerritories,
            excludedTerritories = excludedTerritories,
            streamingAllowed = streamingAllowed,
            downloadAllowed = downloadAllowed,
            royaltyTerms = firstText(root, "RoyaltyTerms").ifBlank { "STANDARD_STREAMING" },
            startEpochMs = startEpochMs,
            expirationEpochMs = expirationEpochMs,
            takedownFlag = isPurge,
            takedownReason = firstText(root, "TakedownReason")
        )

        // Parse SoundRecordings
        val recordingNodes = root.getElementsByTagName("SoundRecording")
        val tracks = mutableListOf<ParsedDdexTrack>()
        for (i in 0 until recordingNodes.length) {
            val el = recordingNodes.item(i) as? Element ?: continue
            val isrc = normalizeIsrc(firstText(el, "ISRC"))
            val title = firstText(el, "TitleText").ifBlank { firstText(el, "Title") }
            val trackArtist = firstText(el, "DisplayArtistName").ifBlank { primaryArtist }
            val featured = allTexts(el, "FeaturedArtistName").filter { it.isNotBlank() }
            val durationMs = parseIsoDurationMs(firstText(el, "Duration"))
            val explicitFlag = firstText(el, "ParentalWarningType").equals("Explicit", ignoreCase = true) ||
                firstText(el, "Explicit").equals("true", ignoreCase = true)
            val audioUrl = firstText(el, "AudioUrl").ifBlank { firstText(el, "FileUri") }
            val audioSha256 = firstText(el, "AudioSha256").ifBlank { firstText(el, "HashSum") }
            val audioFp = firstText(el, "AudioFingerprint")
            val trackArtwork = firstText(el, "ArtworkUrl").ifBlank { releaseArtworkUrl }
            val qualities = allTexts(el, "AudioQuality").map { it.uppercase(Locale.US) }.filter { it.isNotBlank() }
                .ifEmpty { listOf("STANDARD_128", "HIGH_256") }

            tracks.add(
                ParsedDdexTrack(
                    isrc = isrc,
                    title = title,
                    primaryArtist = trackArtist,
                    featuredArtists = featured,
                    artistIpiOrIsni = firstText(el, "ISNI").ifBlank { artistIpiOrIsni },
                    albumTitle = firstText(el, "AlbumTitle").ifBlank { releaseTitle },
                    genre = firstText(el, "GenreText").ifBlank { genre },
                    mood = firstText(el, "Mood").ifBlank { "Chill" },
                    language = firstText(el, "LanguageOfPerformance").ifBlank { language },
                    country = firstText(el, "OriginCountry").ifBlank { country },
                    category = firstText(el, "Category").uppercase(Locale.US).ifBlank {
                        if (releaseType == "SINGLE") "SINGLE" else "SONG"
                    },
                    durationMs = durationMs,
                    explicit = explicitFlag,
                    audioUrl = audioUrl,
                    audioSha256 = audioSha256,
                    audioFingerprint = audioFp,
                    artworkUrl = trackArtwork,
                    availableQualities = qualities,
                    lyricsLrc = firstText(el, "LyricsLrc"),
                    lyricsAuthorized = firstText(el, "LyricsAuthorized").equals("true", ignoreCase = true)
                )
            )
        }

        return DdexParseResult.Success(
            ParsedDdexRelease(
                messageId = messageId,
                messageType = messageType,
                senderPartyId = senderPartyId,
                senderPartyName = senderPartyName,
                upc = upc,
                releaseTitle = releaseTitle,
                releaseType = releaseType,
                primaryArtist = primaryArtist,
                artistAliases = artistAliases,
                artistIpiOrIsni = artistIpiOrIsni,
                labelName = labelName,
                copyrightOwner = copyrightOwner,
                licenseType = licenseType,
                genre = genre,
                language = language,
                country = country,
                artworkUrl = releaseArtworkUrl,
                releaseDate = releaseDate,
                releaseTimezone = releaseTimezone,
                releaseTimestampEpochMs = releaseTimestampEpochMs,
                tracks = tracks,
                deal = deal
            )
        )
    }

    private fun firstText(parent: Element, tagName: String): String {
        val list = parent.getElementsByTagName(tagName)
        if (list.length == 0) return ""
        return list.item(0)?.textContent?.trim().orEmpty()
    }

    private fun allTexts(parent: Element, tagName: String): List<String> {
        val list = parent.getElementsByTagName(tagName)
        val out = mutableListOf<String>()
        for (i in 0 until list.length) {
            val text = list.item(i)?.textContent?.trim().orEmpty()
            if (text.isNotEmpty()) out.add(text)
        }
        return out
    }

    fun startOfDayUtcEpochMs(nowEpochMs: Long): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = nowEpochMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
