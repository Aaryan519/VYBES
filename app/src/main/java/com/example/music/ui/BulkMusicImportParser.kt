package com.example.music.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.data.VybesMusicRepository
import com.example.data.distribution.DdexErnParser
import com.example.data.model.VybesTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

data class BulkTrackDefaults(
    val genre: String = "Pop",
    val mood: String = "Upbeat",
    val category: String = "SINGLE",
    val region: String = "Global",
    val language: String = "English",
    val licenseType: String = "ORIGINAL_ARTIST",
    val copyrightOwner: String = "",
    val authorizedTerritories: List<String> = listOf("GLOBAL"),
    val publishImmediately: Boolean = true,
    val downloadAllowed: Boolean = true,
    val releaseDate: String = ""
)

data class BulkImportRowError(
    val rowNumber: Int,
    val titleHint: String,
    val reason: String
)

data class BulkImportParseResult(
    val validTracks: List<WorldwideTrackUploadRequest> = emptyList(),
    val duplicateSkippedCount: Int = 0,
    val errors: List<BulkImportRowError> = emptyList(),
    val truncatedCount: Int = 0
) {
    val totalProcessed: Int get() = validTracks.size + duplicateSkippedCount + errors.size
}

data class BulkUploadProgress(
    val inProgress: Boolean = false,
    val totalTracks: Int = 0,
    val uploadedCount: Int = 0,
    val failedCount: Int = 0,
    val currentBatch: Int = 0,
    val totalBatches: Int = 0,
    val statusMessage: String = "",
    val lastError: String? = null
)

/**
 * High-capacity parser & validator supporting bulk worldwide uploads (500–1,000+ songs)
 * from CSV files, JSON catalogs, pasted text, or batch-selected audio files with optional CDN base URL.
 */
object BulkMusicImportParser {

    const val MAX_TRACKS_PER_IMPORT = 1_000
    const val MAX_IMPORT_FILE_BYTES = 5 * 1024 * 1024 // 5 MB DoS bound

    const val CSV_HEADER =
        "title,artist,audioUrl,album,genre,language,region,mood,artworkUrl,durationSec,licenseType,copyrightOwner,territories,downloadAllowed,explicit,isrc"

    val SAMPLE_CSV = """
        $CSV_HEADER
        "Midnight Horizon","Aria Pulse","https://cdn.example.com/music/midnight_horizon.mp3","Night Drive","Electronic","English","Global","Chill","https://cdn.example.com/art/midnight.jpg",214,"ORIGINAL_ARTIST","Aria Pulse Music","GLOBAL",true,false,""
        "Dil Ki Roshni","Kabir Verma","https://cdn.example.com/music/dil_ki_roshni.mp3","Monsoon Echoes","Bollywood","Hindi","India","Romantic","https://cdn.example.com/art/roshni.jpg",242,"LICENSED","VYBES India Records","GLOBAL",true,false,""
        "Seoul Neon Lights","Hana Kim","https://cdn.example.com/music/seoul_neon.mp3","City Pulse","K-Pop","Korean","South Korea","Upbeat","https://cdn.example.com/art/seoul.jpg",198,"ROYALTY_FREE","Seoul Sound Lab","GLOBAL",true,false,""
    """.trimIndent()

    suspend fun readBoundedTextFromUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw IllegalArgumentException("Could not open selected import file.")
            stream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16_384)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    total += read
                    if (total > MAX_IMPORT_FILE_BYTES) {
                        throw IllegalArgumentException("Import file exceeds the 5 MB size limit. Split into smaller batches.")
                    }
                    out.write(buf, 0, read)
                }
                out.toString("UTF-8").removePrefix("\uFEFF")
            }
        }
    }

    /**
     * Parses CSV or JSON text into validated [WorldwideTrackUploadRequest] objects,
     * deduplicating against both existing catalog tracks and within the same batch.
     */
    fun parseText(
        rawText: String,
        defaults: BulkTrackDefaults = BulkTrackDefaults(),
        existingTracks: List<VybesTrack> = emptyList()
    ): BulkImportParseResult {
        val cleaned = rawText.removePrefix("\uFEFF").trim()
        if (cleaned.isBlank()) {
            return BulkImportParseResult(
                errors = listOf(BulkImportRowError(1, "Input", "Paste CSV/JSON data or import a file first."))
            )
        }
        return when {
            cleaned.startsWith("[") || cleaned.startsWith("{") ->
                parseJson(cleaned, defaults, existingTracks)
            looksLikePlainUrlList(cleaned) ->
                parseUrlLines(cleaned, defaults, existingTracks)
            else ->
                parseCsv(cleaned, defaults, existingTracks)
        }
    }

    private val SUPPORTED_AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "m3u8")

    fun isSupportedAudioFileName(fileName: String, mimeType: String? = null): Boolean {
        val normMime = mimeType?.trim()?.lowercase(Locale.US).orEmpty()
        if (normMime.startsWith("audio/")) return true
        val ext = fileName.substringAfterLast('.', "").trim().lowercase(Locale.US)
        return ext in SUPPORTED_AUDIO_EXTENSIONS
    }

    /**
     * Scans a SAF-selected music folder (`OpenDocumentTree`, zero storage permissions required)
     * up to 4 subfolder levels deep and stages up to [MAX_TRACKS_PER_IMPORT] audio files at once.
     */
    suspend fun buildFromSelectedFolderUri(
        context: Context,
        treeUri: Uri,
        cdnBaseUrl: String,
        defaults: BulkTrackDefaults,
        existingTracks: List<VybesTrack>
    ): BulkImportParseResult = withContext(Dispatchers.IO) {
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext BulkImportParseResult(
                errors = listOf(BulkImportRowError(1, "Folder", "Could not read selected folder."))
            )

        val audioUris = mutableListOf<Uri>()
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add(rootDocId to 0)
        val maxDepth = 4
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        while (queue.isNotEmpty() && audioUris.size < MAX_TRACKS_PER_IMPORT + 100) {
            val (docId, depth) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext() && audioUris.size < MAX_TRACKS_PER_IMPORT + 100) {
                        val childId = cursor.getString(0) ?: continue
                        val name = cursor.getString(1).orEmpty()
                        val mime = cursor.getString(2).orEmpty()
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < maxDepth) {
                                queue.add(childId to (depth + 1))
                            }
                        } else if (isSupportedAudioFileName(name, mime)) {
                            audioUris.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, childId))
                        }
                    }
                }
            }
        }

        if (audioUris.isEmpty()) {
            return@withContext BulkImportParseResult(
                errors = listOf(BulkImportRowError(1, "Folder", "No supported audio files (.mp3, .m4a, .wav, .flac, .aac, .ogg) found in the selected folder."))
            )
        }
        buildFromSelectedAudioUris(context, audioUris, cdnBaseUrl, defaults, existingTracks)
    }

    internal fun looksLikePlainUrlList(text: String): Boolean {
        val nonBlank = text.lines().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }
        if (nonBlank.isEmpty()) return false
        val first = nonBlank.first()
        if (first.contains(",") && !first.startsWith("http://", ignoreCase = true) && !first.startsWith("https://", ignoreCase = true)) {
            return false
        }
        val urlLineCount = nonBlank.count { line ->
            val candidate = if (line.contains("|")) line.substringAfterLast("|").trim() else line
            candidate.startsWith("https://", ignoreCase = true) || candidate.startsWith("http://", ignoreCase = true)
        }
        return urlLineCount > 0 && urlLineCount * 2 >= nonBlank.size
    }

    internal fun parseUrlLines(
        text: String,
        defaults: BulkTrackDefaults,
        existingTracks: List<VybesTrack>
    ): BulkImportParseResult {
        val today = defaults.releaseDate.ifBlank { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        val existingKeys = buildDuplicateKeySet(existingTracks)
        val valid = mutableListOf<WorldwideTrackUploadRequest>()
        val errors = mutableListOf<BulkImportRowError>()
        var duplicates = 0
        var truncated = 0

        text.lines().forEachIndexed { idx, rawLine ->
            val line = rawLine.trim()
            if (line.isBlank() || line.startsWith("#")) return@forEachIndexed
            if (valid.size >= MAX_TRACKS_PER_IMPORT) {
                truncated++
                return@forEachIndexed
            }
            val rowNum = idx + 1
            val (labelPart, urlPart) = if (line.contains("|")) {
                line.substringBeforeLast("|").trim() to line.substringAfterLast("|").trim()
            } else {
                "" to line
            }
            val cleanUrl = urlPart.trim()
            val derivedFileName = runCatching {
                val pathSegment = cleanUrl.substringBefore("?").substringAfterLast("/")
                URLDecoder.decode(pathSegment, "UTF-8")
            }.getOrDefault("Track $rowNum")
            val stem = labelPart.ifBlank {
                derivedFileName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').replace(Regex("\\s+"), " ").trim()
            }
            val rawStemForSplit = labelPart.ifBlank {
                derivedFileName.substringBeforeLast('.').replace('_', ' ').trim()
            }
            val (parsedArtist, parsedTitle) = splitArtistAndTitle(rawStemForSplit)
            val safeTitle = parsedTitle.ifBlank { stem }.ifBlank { "Track $rowNum" }.take(120)
            val safeArtist = parsedArtist.ifBlank { defaults.copyrightOwner.ifBlank { "VYBES Artist" } }.take(60)
            val isHls = cleanUrl.lowercase(Locale.US).contains(".m3u8")

            val req = WorldwideTrackUploadRequest(
                title = safeTitle,
                artistName = safeArtist,
                albumTitle = "Single",
                genre = defaults.genre,
                mood = defaults.mood,
                category = defaults.category,
                region = defaults.region,
                country = defaults.region,
                language = defaults.language,
                authorizedTerritories = defaults.authorizedTerritories.ifEmpty { listOf("GLOBAL") },
                releaseDate = today,
                durationMs = 210_000L,
                audioUrl = cleanUrl,
                hlsManifestUrl = if (isHls) cleanUrl else "",
                licenseType = defaults.licenseType,
                copyrightOwner = defaults.copyrightOwner.ifBlank { safeArtist },
                publishImmediately = defaults.publishImmediately,
                downloadAllowed = defaults.downloadAllowed,
                rightsAttested = true
            )
            validateAndAppend(req, rowNum, existingKeys, valid, errors) { duplicates++ }
        }
        return BulkImportParseResult(valid, duplicates, errors, truncated)
    }

    /**
     * Converts a batch of SAF-selected local audio URIs into validated upload requests.
     * When [cdnBaseUrl] is provided (e.g. `https://cdn.mydomain.com/songs/`), each file's name
     * is automatically mapped to a worldwide HTTPS URL so all listeners globally can stream it.
     */
    suspend fun buildFromSelectedAudioUris(
        context: Context,
        uris: List<Uri>,
        cdnBaseUrl: String,
        defaults: BulkTrackDefaults,
        existingTracks: List<VybesTrack>
    ): BulkImportParseResult = withContext(Dispatchers.IO) {
        val normalizedBase = cdnBaseUrl.trim().let { base ->
            if (base.isBlank()) "" else if (base.endsWith("/")) base else "$base/"
        }
        val today = defaults.releaseDate.ifBlank { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        val existingKeys = buildDuplicateKeySet(existingTracks)
        val valid = mutableListOf<WorldwideTrackUploadRequest>()
        val errors = mutableListOf<BulkImportRowError>()
        var duplicates = 0
        var truncated = 0

        uris.forEachIndexed { idx, uri ->
            if (valid.size >= MAX_TRACKS_PER_IMPORT) {
                truncated++
                return@forEachIndexed
            }
            val rowNum = idx + 1
            val fileName = resolveDisplayName(context, uri) ?: "track_$rowNum.mp3"
            val stem = fileName.substringBeforeLast('.').replace('_', ' ').trim()
            val (parsedArtist, parsedTitle) = splitArtistAndTitle(stem)
            val safeTitle = parsedTitle.ifBlank { stem }.take(120)
            val safeArtist = parsedArtist.ifBlank { defaults.copyrightOwner.ifBlank { "VYBES Artist" } }.take(60)
            val streamUrl = if (normalizedBase.isNotBlank()) {
                val encodedName = runCatching { URLEncoder.encode(fileName, "UTF-8").replace("+", "%20") }
                    .getOrDefault(fileName)
                "$normalizedBase$encodedName"
            } else {
                uri.toString()
            }

            val req = WorldwideTrackUploadRequest(
                title = safeTitle,
                artistName = safeArtist,
                albumTitle = "Single",
                genre = defaults.genre,
                mood = defaults.mood,
                category = defaults.category,
                region = defaults.region,
                country = defaults.region,
                language = defaults.language,
                authorizedTerritories = defaults.authorizedTerritories.ifEmpty { listOf("GLOBAL") },
                releaseDate = today,
                durationMs = 210_000L,
                audioUrl = streamUrl,
                licenseType = defaults.licenseType,
                copyrightOwner = defaults.copyrightOwner.ifBlank { safeArtist },
                publishImmediately = defaults.publishImmediately,
                downloadAllowed = defaults.downloadAllowed,
                rightsAttested = true
            )
            validateAndAppend(req, rowNum, existingKeys, valid, errors) { duplicates++ }
        }
        BulkImportParseResult(valid, duplicates, errors, truncated)
    }

    internal fun parseJson(
        jsonText: String,
        defaults: BulkTrackDefaults,
        existingTracks: List<VybesTrack>
    ): BulkImportParseResult {
        val array = runCatching {
            val trimmed = jsonText.trim()
            if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("tracks")
                    ?: obj.optJSONArray("songs")
                    ?: obj.optJSONArray("items")
                    ?: JSONArray().put(obj)
            }
        }.getOrElse { err ->
            return BulkImportParseResult(
                errors = listOf(BulkImportRowError(1, "JSON", "Invalid JSON syntax: ${err.localizedMessage}"))
            )
        }

        val today = defaults.releaseDate.ifBlank { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        val existingKeys = buildDuplicateKeySet(existingTracks)
        val valid = mutableListOf<WorldwideTrackUploadRequest>()
        val errors = mutableListOf<BulkImportRowError>()
        var duplicates = 0
        var truncated = 0

        for (i in 0 until array.length()) {
            if (valid.size >= MAX_TRACKS_PER_IMPORT) {
                truncated++
                continue
            }
            val obj = array.optJSONObject(i)
            if (obj == null) {
                errors.add(BulkImportRowError(i + 1, "Item ${i + 1}", "Expected a JSON object for each song."))
                continue
            }
            val map = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.opt(k)
                if (v != null && v !== JSONObject.NULL) {
                    val strVal = if (v is JSONArray) {
                        (0 until v.length()).mapNotNull { j -> v.optString(j).takeIf { it.isNotBlank() } }.joinToString("|")
                    } else {
                        v.toString()
                    }
                    map[normalizeKey(k)] = strVal
                }
            }
            val req = mapToRequest(map, defaults, today)
            validateAndAppend(req, i + 1, existingKeys, valid, errors) { duplicates++ }
        }
        return BulkImportParseResult(valid, duplicates, errors, truncated)
    }

    internal fun parseCsv(
        csvText: String,
        defaults: BulkTrackDefaults,
        existingTracks: List<VybesTrack>
    ): BulkImportParseResult {
        val rows = parseCsvRows(csvText)
        if (rows.isEmpty()) {
            return BulkImportParseResult(
                errors = listOf(BulkImportRowError(1, "CSV", "No rows found in CSV input."))
            )
        }
        val firstRowNormalized = rows.first().map { normalizeKey(it) }
        val hasHeader = firstRowNormalized.any {
            it in setOf("title", "song", "songtitle", "track", "name", "audiourl", "url", "streamurl", "artist", "artistname")
        }
        val headers = if (hasHeader) {
            firstRowNormalized
        } else {
            listOf(
                "title", "artist", "audiourl", "album", "genre", "language", "region",
                "mood", "artworkurl", "durationsec", "licensetype", "copyrightowner",
                "territories", "downloadallowed", "explicit", "isrc"
            )
        }
        val dataRows = if (hasHeader) rows.drop(1) else rows
        val startRowIndex = if (hasHeader) 2 else 1

        val today = defaults.releaseDate.ifBlank { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        val existingKeys = buildDuplicateKeySet(existingTracks)
        val valid = mutableListOf<WorldwideTrackUploadRequest>()
        val errors = mutableListOf<BulkImportRowError>()
        var duplicates = 0
        var truncated = 0

        dataRows.forEachIndexed { idx, cols ->
            if (cols.all { it.isBlank() }) return@forEachIndexed
            if (valid.size >= MAX_TRACKS_PER_IMPORT) {
                truncated++
                return@forEachIndexed
            }
            val map = linkedMapOf<String, String>()
            headers.forEachIndexed { colIdx, header ->
                if (colIdx < cols.size && header.isNotBlank()) {
                    map[header] = cols[colIdx].trim()
                }
            }
            val req = mapToRequest(map, defaults, today)
            validateAndAppend(req, startRowIndex + idx, existingKeys, valid, errors) { duplicates++ }
        }
        return BulkImportParseResult(valid, duplicates, errors, truncated)
    }

    private fun mapToRequest(
        map: Map<String, String>,
        defaults: BulkTrackDefaults,
        today: String
    ): WorldwideTrackUploadRequest {
        fun firstOf(vararg keys: String): String =
            keys.firstNotNullOfOrNull { k -> map[k]?.trim()?.takeIf { it.isNotBlank() } }.orEmpty()

        val title = firstOf("title", "song", "songtitle", "track", "tracktitle", "name").take(120)
        val artist = firstOf("artist", "artistname", "singer", "author").take(60)
        val featuredRaw = firstOf("featuredartists", "featured", "feat")
        val featured = featuredRaw.split('|', ';').map { it.trim() }.filter { it.isNotBlank() }.take(10)
        val album = firstOf("album", "albumtitle").take(100)
        val genre = firstOf("genre", "style").ifBlank { defaults.genre }.take(40)
        val mood = firstOf("mood", "vibe").ifBlank { defaults.mood }.take(40)
        val category = firstOf("category", "type").uppercase(Locale.US).ifBlank { defaults.category }.take(32)
        val region = firstOf("region", "country", "origin").ifBlank { defaults.region }.take(60)
        val country = firstOf("country", "region").ifBlank { region }.take(60)
        val language = firstOf("language", "lang").ifBlank { defaults.language }.take(40)
        val audioUrl = firstOf("audiourl", "url", "streamurl", "mp3url", "audio", "src", "fileurl").take(1000)
        val hlsUrl = firstOf("hlsmanifesturl", "hlsurl", "hls", "m3u8").take(1000)
        val artworkUrl = firstOf("artworkurl", "cover", "coverurl", "image", "imageurl", "thumbnail").take(120000)
        val rawDur = firstOf("durationsec", "durationseconds", "duration", "durationms")
        val durationMs = parseDurationMs(rawDur)
        val rawLicense = firstOf("licensetype", "license").uppercase(Locale.US).ifBlank { defaults.licenseType }
        val copyrightOwner = firstOf("copyrightowner", "label", "owner", "rightsholder")
            .ifBlank { defaults.copyrightOwner.ifBlank { artist } }
            .take(120)
        val territoriesRaw = firstOf("authorizedterritories", "territories", "countries")
        val territories = if (territoriesRaw.isNotBlank()) {
            territoriesRaw.split('|', ';', ' ')
                .map { it.trim().uppercase(Locale.US) }
                .filter { it.isNotBlank() }
                .distinct()
                .take(50)
                .ifEmpty { listOf("GLOBAL") }
        } else {
            defaults.authorizedTerritories.ifEmpty { listOf("GLOBAL") }
        }
        val releaseDate = firstOf("releasedate", "date", "year").ifBlank { today }.take(32)
        val downloadAllowed = parseBooleanOrDefault(firstOf("downloadallowed", "downloadable", "download"), defaults.downloadAllowed)
        val explicit = parseBooleanOrDefault(firstOf("explicit", "advisory"), false)
        val isrc = firstOf("isrc").take(20)
        val lyricsPlain = firstOf("lyricsplain", "lyrics").take(16000)
        val lyricsLrc = firstOf("lyricslrc", "lrc", "syncedlyrics").take(16000)

        return WorldwideTrackUploadRequest(
            title = title,
            artistName = artist,
            featuredArtists = featured,
            albumTitle = album,
            genre = genre,
            mood = mood,
            category = category,
            region = region,
            country = country,
            language = language,
            authorizedTerritories = territories,
            releaseDate = releaseDate,
            durationMs = durationMs,
            audioUrl = audioUrl,
            hlsManifestUrl = hlsUrl,
            artworkUrl = artworkUrl,
            licenseType = rawLicense,
            copyrightOwner = copyrightOwner,
            isrc = isrc,
            explicit = explicit,
            publishImmediately = defaults.publishImmediately,
            downloadAllowed = downloadAllowed,
            rightsAttested = true,
            lyricsLrc = lyricsLrc,
            lyricsPlain = lyricsPlain
        )
    }

    private fun validateAndAppend(
        req: WorldwideTrackUploadRequest,
        rowNumber: Int,
        seenKeys: MutableSet<String>,
        validOut: MutableList<WorldwideTrackUploadRequest>,
        errorsOut: MutableList<BulkImportRowError>,
        onDuplicate: () -> Unit
    ) {
        val hint = req.title.ifBlank { "Row $rowNumber" }
        if (req.artistName.trim().isBlank()) {
            errorsOut.add(BulkImportRowError(rowNumber, hint, "Artist name is required."))
            return
        }
        val validationError = VybesMusicRepository.validateTrackSubmissionInput(
            title = req.title,
            audioUrl = req.audioUrl,
            copyrightOwner = req.copyrightOwner,
            rightsAttested = true,
            licenseType = req.licenseType,
            hlsManifestUrl = req.hlsManifestUrl,
            artworkUrl = req.artworkUrl
        )
        if (validationError != null) {
            errorsOut.add(BulkImportRowError(rowNumber, hint, validationError))
            return
        }
        val normIsrc = DdexErnParser.normalizeIsrc(req.isrc)
        if (normIsrc.isNotEmpty() && !DdexErnParser.isValidIsrc(normIsrc)) {
            errorsOut.add(BulkImportRowError(rowNumber, hint, "Invalid ISRC format ($normIsrc)."))
            return
        }
        val urlKey = "url:${req.audioUrl.trim().lowercase(Locale.US)}"
        val metaKey = "meta:${req.title.trim().lowercase(Locale.US)}|${req.artistName.trim().lowercase(Locale.US)}"
        if (urlKey in seenKeys || metaKey in seenKeys) {
            onDuplicate()
            return
        }
        seenKeys.add(urlKey)
        seenKeys.add(metaKey)
        validOut.add(req)
    }

    private fun buildDuplicateKeySet(existingTracks: List<VybesTrack>): MutableSet<String> {
        val keys = HashSet<String>(existingTracks.size * 2)
        existingTracks.forEach { t ->
            val u = t.audioUrl.trim().lowercase(Locale.US)
            if (u.isNotBlank()) keys.add("url:$u")
            val m = "${t.title.trim().lowercase(Locale.US)}|${t.artistName.trim().lowercase(Locale.US)}"
            if (m != "|") keys.add("meta:$m")
        }
        return keys
    }

    private fun normalizeKey(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    private fun parseDurationMs(raw: String): Long {
        if (raw.isBlank()) return 210_000L
        if (raw.contains(":")) {
            val parts = raw.split(":").mapNotNull { it.trim().toLongOrNull() }
            if (parts.size == 2) return ((parts[0] * 60L + parts[1]) * 1000L).coerceIn(5_000L, 3_600_000L)
            if (parts.size == 3) return ((parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L).coerceIn(5_000L, 3_600_000L)
        }
        val numeric = raw.toLongOrNull() ?: return 210_000L
        val ms = if (numeric >= 5_000L) numeric else numeric * 1000L
        return ms.coerceIn(5_000L, 3_600_000L)
    }

    private fun parseBooleanOrDefault(raw: String, default: Boolean): Boolean = when (raw.trim().lowercase(Locale.US)) {
        "true", "1", "yes", "y" -> true
        "false", "0", "no", "n" -> false
        else -> default
    }

    private fun splitArtistAndTitle(stem: String): Pair<String, String> {
        val parts = stem.split(" - ", limit = 2)
        return if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
            parts[0].trim() to parts[1].trim()
        } else {
            "" to stem
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /**
     * RFC-4180 compliant CSV parser handling quoted commas, escaped quotes (`""`), and CRLF/LF newlines.
     */
    internal fun parseCsvRows(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = input.length
        while (i < len) {
            val ch = input[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && input[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < len && input[i + 1] == '\n') i++
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }
}
