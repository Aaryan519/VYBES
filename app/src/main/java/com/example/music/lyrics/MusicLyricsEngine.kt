package com.example.music.lyrics

import android.content.Context
import com.example.data.model.TrackLyricsDocument
import com.example.data.model.VybesTrack
import com.example.music.provider.GeniusSongInsights
import com.example.music.provider.ProviderLyricsPayload
import com.example.music.provider.SafeProviderHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class LyricLine(
    val timestampMs: Long,
    val text: String
)

enum class LyricsSource(val label: String) {
    TRACK_OFFICIAL("Official Track Lyrics"),
    FIRESTORE_ADMIN("VYBES Official Lyrics"),
    SAAVN_PLAY_SYNCED("saavn_play Synchronized"),
    SAAVN_PLAY_PLAIN("saavn_play Lyrics"),
    LRCLIB_SYNCED("LRCLIB Synchronized"),
    LRCLIB_PLAIN("LRCLIB Plain"),
    LOCAL_CACHE("Cached Lyrics"),
    INSTRUMENTAL("Instrumental"),
    UNAVAILABLE("Unavailable")
}

data class ResolvedMusicLyrics(
    val trackId: String,
    val trackTitle: String,
    val artistName: String,
    val syncedLines: List<LyricLine> = emptyList(),
    val plainText: String = "",
    val romanizedText: String = "",
    val translations: Map<String, String> = emptyMap(),
    val primaryLanguage: String = "Original",
    val activeLanguage: String = "Original",
    val source: LyricsSource = LyricsSource.UNAVAILABLE,
    val isInstrumental: Boolean = false,
    val attribution: String = "",
    val copyright: String = "",
    val error: String? = null,
    val geniusInsights: GeniusSongInsights? = null
) {
    val hasSyncedLyrics: Boolean get() = syncedLines.isNotEmpty()
    val hasPlainLyrics: Boolean get() = plainText.isNotBlank()
    val hasAnyLyrics: Boolean get() = hasSyncedLyrics || hasPlainLyrics

    val availableLanguages: List<String>
        get() = buildList {
            add("Original")
            if (romanizedText.isNotBlank()) add("Romanized")
            translations.keys.sorted().forEach { lang ->
                if (lang.isNotBlank() && !equalsAnyIgnoreCase(lang)) add(lang)
            }
        }

    private fun List<String>.equalsAnyIgnoreCase(candidate: String): Boolean =
        any { it.equals(candidate, ignoreCase = true) }

    fun displayTextForLanguage(language: String = activeLanguage): String = when {
        language.equals("Original", ignoreCase = true) -> plainText
        language.equals("Romanized", ignoreCase = true) -> romanizedText.ifBlank { plainText }
        else -> translations.entries.firstOrNull { it.key.equals(language, ignoreCase = true) }?.value ?: plainText
    }
}

data class LyricsSearchCandidate(
    val id: String,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSeconds: Int,
    val syncedLyrics: String,
    val plainLyrics: String,
    val instrumental: Boolean
)

/**
 * Dedicated Beatly-inspired Lyrics Engine for VYBES Music.
 *
 * Resolution order:
 * 1. Official Admin/Track Firestore lyrics (`TrackLyricsDocument` or embedded track LRC/plain + multilingual translations)
 * 2. In-memory & app-private disk cache (`cacheDir/vybes_lyrics_cache`)
 * 3. Official public LRCLIB API (`https://lrclib.net/api/get` then `/api/search`)
 * 4. Explicit Instrumental or Unavailable state — NEVER fabricates placeholder lyrics.
 */
class MusicLyricsEngine(
    private val context: Context? = null,
    private val fetchRemoteJson: suspend (String) -> Pair<Int, String>? = { url -> SafeProviderHttp.getJson(url) }
) {
    private val memoryCache = ConcurrentHashMap<String, ResolvedMusicLyrics>()

    suspend fun resolveLyrics(
        track: VybesTrack,
        firestoreDoc: TrackLyricsDocument? = null,
        forceRefresh: Boolean = false,
        providerLyricsFetcher: (suspend (VybesTrack) -> ProviderLyricsPayload?)? = null
    ): ResolvedMusicLyrics {
        // 1. Official Admin / Firestore lyrics take highest priority
        val officialDoc = firestoreDoc?.takeIf {
            it.status.equals("APPROVED", ignoreCase = true) &&
                (it.syncedLyricsLrc.isNotBlank() || it.plainLyrics.isNotBlank())
        }
        if (officialDoc != null) {
            val synced = parseLrcLines(officialDoc.syncedLyricsLrc)
            val plain = officialDoc.plainLyrics.ifBlank { synced.joinToString("\n") { it.text } }
            val resolved = ResolvedMusicLyrics(
                trackId = track.id,
                trackTitle = track.title,
                artistName = track.artistName,
                syncedLines = synced,
                plainText = plain,
                romanizedText = officialDoc.romanizedLyrics,
                translations = officialDoc.translations,
                primaryLanguage = officialDoc.language.ifBlank { track.language.ifBlank { "Original" } },
                source = LyricsSource.FIRESTORE_ADMIN,
                attribution = officialDoc.providerName.ifBlank { "VYBES Official Lyrics" },
                copyright = track.copyrightOwner
            )
            memoryCache[track.id] = resolved
            return resolved
        }

        // 2. Embedded authorized lyrics on the VybesTrack itself
        if (track.lyricsLrc.isNotBlank() || track.lyricsPlain.isNotBlank()) {
            val synced = parseLrcLines(track.lyricsLrc)
            val plain = track.lyricsPlain.ifBlank { synced.joinToString("\n") { it.text } }
            val resolved = ResolvedMusicLyrics(
                trackId = track.id,
                trackTitle = track.title,
                artistName = track.artistName,
                syncedLines = synced,
                plainText = plain,
                romanizedText = track.lyricsRomanized,
                translations = track.lyricsTranslations,
                primaryLanguage = track.language.ifBlank { "Original" },
                source = LyricsSource.TRACK_OFFICIAL,
                attribution = track.lyricsProvider.ifBlank { "VYBES Studio Official" },
                copyright = track.copyrightOwner
            )
            memoryCache[track.id] = resolved
            return resolved
        }

        // 3. In-memory & disk cache
        if (!forceRefresh) {
            memoryCache[track.id]?.let { return it }
            readDiskCache(track.id)?.let { cached ->
                memoryCache[track.id] = cached
                return cached
            }
        }

        // 4. Native provider lyrics (e.g., saavn_play 1.2.0 lyrics with attribution & copyright)
        if (providerLyricsFetcher != null) {
            val providerPayload = runCatching { providerLyricsFetcher(track) }.getOrNull()
            if (providerPayload != null && providerPayload.available) {
                val synced = parseLrcLines(providerPayload.syncedLyrics)
                val plain = providerPayload.plainLyrics.ifBlank { synced.joinToString("\n") { it.text } }
                if (synced.isNotEmpty() || plain.isNotBlank()) {
                    val resolved = ResolvedMusicLyrics(
                        trackId = track.id,
                        trackTitle = track.title,
                        artistName = track.artistName,
                        syncedLines = synced,
                        plainText = plain,
                        primaryLanguage = providerPayload.language.ifBlank { track.language.ifBlank { "Original" } },
                        source = if (synced.isNotEmpty()) LyricsSource.SAAVN_PLAY_SYNCED else LyricsSource.SAAVN_PLAY_PLAIN,
                        attribution = providerPayload.attribution.ifBlank { "Lyrics via saavn_play 1.2.0" },
                        copyright = providerPayload.copyright.ifBlank { track.copyrightOwner }
                    )
                    memoryCache[track.id] = resolved
                    writeDiskCache(resolved)
                    return resolved
                }
            }
        }

        // 5. LRCLIB exact lookup then fuzzy search
        val cleanedTitle = cleanTitle(track.title)
        val cleanedArtist = cleanArtist(track.artistName)
        val durationSec = (track.durationMs / 1000L).toInt().coerceAtLeast(0)

        val lrcLibResult = fetchFromLrcLib(
            trackId = track.id,
            rawTitle = track.title,
            cleanedTitle = cleanedTitle,
            cleanedArtist = cleanedArtist,
            albumName = track.albumTitle,
            durationSeconds = durationSec
        )

        if (lrcLibResult.hasAnyLyrics || lrcLibResult.isInstrumental) {
            memoryCache[track.id] = lrcLibResult
            writeDiskCache(lrcLibResult)
        }
        return lrcLibResult
    }

    suspend fun searchLyrics(query: String, limit: Int = 10): List<LyricsSearchCandidate> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val response = fetchRemoteJson("https://lrclib.net/api/search?q=$encoded") ?: return@withContext emptyList()
        if (response.first !in 200..299 || response.second.isBlank()) return@withContext emptyList()
        parseLrcLibSearchArray(response.second).take(limit)
    }

    fun applyCandidate(track: VybesTrack, candidate: LyricsSearchCandidate): ResolvedMusicLyrics {
        val synced = parseLrcLines(candidate.syncedLyrics)
        val plain = candidate.plainLyrics.ifBlank { synced.joinToString("\n") { it.text } }
        val resolved = ResolvedMusicLyrics(
            trackId = track.id,
            trackTitle = track.title,
            artistName = track.artistName,
            syncedLines = synced,
            plainText = plain,
            source = when {
                candidate.instrumental -> LyricsSource.INSTRUMENTAL
                synced.isNotEmpty() -> LyricsSource.LRCLIB_SYNCED
                plain.isNotBlank() -> LyricsSource.LRCLIB_PLAIN
                else -> LyricsSource.UNAVAILABLE
            },
            isInstrumental = candidate.instrumental,
            attribution = "Lyrics powered by LRCLIB (lrclib.net)"
        )
        memoryCache[track.id] = resolved
        return resolved
    }

    private suspend fun fetchFromLrcLib(
        trackId: String,
        rawTitle: String,
        cleanedTitle: String,
        cleanedArtist: String,
        albumName: String,
        durationSeconds: Int
    ): ResolvedMusicLyrics = withContext(Dispatchers.IO) {
        val encTitle = URLEncoder.encode(cleanedTitle.ifBlank { rawTitle }, "UTF-8")
        val encArtist = URLEncoder.encode(cleanedArtist, "UTF-8")
        val albumPart = if (albumName.isNotBlank()) "&album_name=${URLEncoder.encode(albumName, "UTF-8")}" else ""
        val durPart = if (durationSeconds > 10) "&duration=$durationSeconds" else ""

        // Step A: Exact /api/get
        val getUrl = "https://lrclib.net/api/get?track_name=$encTitle&artist_name=$encArtist$albumPart$durPart"
        val exactResp = fetchRemoteJson(getUrl)
        if (exactResp != null && exactResp.first in 200..299 && exactResp.second.trim().startsWith("{")) {
            val candidate = runCatching { parseSingleCandidate(JSONObject(exactResp.second)) }.getOrNull()
            if (candidate != null && (candidate.syncedLyrics.isNotBlank() || candidate.plainLyrics.isNotBlank() || candidate.instrumental)) {
                return@withContext candidateToResolved(trackId, rawTitle, cleanedArtist, candidate)
            }
        }

        // Step B: Fuzzy /api/search fallback
        val q = URLEncoder.encode("$cleanedTitle $cleanedArtist".trim(), "UTF-8")
        val searchResp = fetchRemoteJson("https://lrclib.net/api/search?q=$q")
        if (searchResp != null && searchResp.first in 200..299) {
            val candidates = parseLrcLibSearchArray(searchResp.second)
            val best = selectBestCandidate(candidates, cleanedTitle, cleanedArtist, durationSeconds)
            if (best != null) {
                return@withContext candidateToResolved(trackId, rawTitle, cleanedArtist, best)
            }
        }

        ResolvedMusicLyrics(
            trackId = trackId,
            trackTitle = rawTitle,
            artistName = cleanedArtist,
            source = LyricsSource.UNAVAILABLE,
            attribution = "LRCLIB",
            error = "No verified lyrics found for this track yet."
        )
    }

    private fun candidateToResolved(
        trackId: String,
        trackTitle: String,
        artistName: String,
        candidate: LyricsSearchCandidate
    ): ResolvedMusicLyrics {
        if (candidate.instrumental) {
            return ResolvedMusicLyrics(
                trackId = trackId,
                trackTitle = trackTitle,
                artistName = artistName,
                source = LyricsSource.INSTRUMENTAL,
                isInstrumental = true,
                attribution = "LRCLIB (Instrumental)"
            )
        }
        val synced = parseLrcLines(candidate.syncedLyrics)
        val plain = candidate.plainLyrics.ifBlank { synced.joinToString("\n") { it.text } }
        return ResolvedMusicLyrics(
            trackId = trackId,
            trackTitle = trackTitle,
            artistName = artistName,
            syncedLines = synced,
            plainText = plain,
            source = if (synced.isNotEmpty()) LyricsSource.LRCLIB_SYNCED else LyricsSource.LRCLIB_PLAIN,
            attribution = "Lyrics powered by LRCLIB (lrclib.net)"
        )
    }

    private fun selectBestCandidate(
        candidates: List<LyricsSearchCandidate>,
        cleanedTitle: String,
        cleanedArtist: String,
        durationSeconds: Int
    ): LyricsSearchCandidate? {
        if (candidates.isEmpty()) return null
        val normTitle = cleanedTitle.lowercase(Locale.US)
        val normArtist = cleanedArtist.lowercase(Locale.US)
        return candidates
            .filter { it.syncedLyrics.isNotBlank() || it.plainLyrics.isNotBlank() || it.instrumental }
            .maxByOrNull { c ->
                var score = 0
                val ct = cleanTitle(c.trackName).lowercase(Locale.US)
                val ca = cleanArtist(c.artistName).lowercase(Locale.US)
                if (ct == normTitle) score += 45 else if (ct.contains(normTitle) || normTitle.contains(ct)) score += 20
                if (normArtist.isNotBlank() && (ca == normArtist || ca.contains(normArtist) || normArtist.contains(ca))) score += 30
                if (c.syncedLyrics.isNotBlank()) score += 25
                if (durationSeconds > 10 && c.durationSeconds > 10) {
                    val diff = kotlin.math.abs(c.durationSeconds - durationSeconds)
                    if (diff <= 4) score += 20 else if (diff <= 10) score += 10 else if (diff > 30) score -= 20
                }
                score
            }
    }

    private fun parseLrcLibSearchArray(rawJson: String): List<LyricsSearchCandidate> = runCatching {
        val arr = JSONArray(rawJson)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(parseSingleCandidate(obj))
            }
        }
    }.getOrDefault(emptyList())

    private fun parseSingleCandidate(obj: JSONObject): LyricsSearchCandidate = LyricsSearchCandidate(
        id = obj.optString("id", obj.optLong("id", 0L).toString()),
        trackName = obj.optString("trackName").ifBlank { obj.optString("name") },
        artistName = obj.optString("artistName"),
        albumName = obj.optString("albumName"),
        durationSeconds = obj.optDouble("duration", 0.0).toInt(),
        syncedLyrics = obj.optString("syncedLyrics").takeUnless { it == "null" }.orEmpty(),
        plainLyrics = obj.optString("plainLyrics").takeUnless { it == "null" }.orEmpty(),
        instrumental = obj.optBoolean("instrumental", false)
    )

    private fun cacheDir(): File? = context?.cacheDir?.let { File(it, "vybes_lyrics_cache").apply { mkdirs() } }

    private fun safeCacheFile(trackId: String): File? {
        val dir = cacheDir() ?: return null
        val safeName = trackId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(80)
        if (safeName.isBlank()) return null
        return File(dir, "$safeName.json")
    }

    private suspend fun readDiskCache(trackId: String): ResolvedMusicLyrics? = withContext(Dispatchers.IO) {
        val file = safeCacheFile(trackId) ?: return@withContext null
        if (!file.exists()) return@withContext null
        runCatching {
            val obj = JSONObject(file.readText())
            val syncedArr = obj.optJSONArray("synced")
            val synced = buildList {
                if (syncedArr != null) {
                    for (i in 0 until syncedArr.length()) {
                        val lineObj = syncedArr.optJSONObject(i) ?: continue
                        add(LyricLine(lineObj.optLong("t"), lineObj.optString("l")))
                    }
                }
            }
            ResolvedMusicLyrics(
                trackId = trackId,
                trackTitle = obj.optString("title"),
                artistName = obj.optString("artist"),
                syncedLines = synced,
                plainText = obj.optString("plain"),
                romanizedText = obj.optString("romanized"),
                source = if (obj.optBoolean("instrumental")) LyricsSource.INSTRUMENTAL else LyricsSource.LOCAL_CACHE,
                isInstrumental = obj.optBoolean("instrumental"),
                attribution = obj.optString("attribution", "Cached Lyrics"),
                copyright = obj.optString("copyright", "")
            )
        }.getOrNull()
    }

    private suspend fun writeDiskCache(lyrics: ResolvedMusicLyrics) = withContext(Dispatchers.IO) {
        val file = safeCacheFile(lyrics.trackId) ?: return@withContext
        runCatching {
            val obj = JSONObject().apply {
                put("title", lyrics.trackTitle)
                put("artist", lyrics.artistName)
                put("plain", lyrics.plainText)
                put("romanized", lyrics.romanizedText)
                put("instrumental", lyrics.isInstrumental)
                put("attribution", lyrics.attribution)
                put("copyright", lyrics.copyright)
                put("synced", JSONArray().apply {
                    lyrics.syncedLines.forEach { line ->
                        put(JSONObject().put("t", line.timestampMs).put("l", line.text))
                    }
                })
            }
            file.writeText(obj.toString())
        }
    }

    fun clearMemoryCache() {
        memoryCache.clear()
    }

    companion object {
        private val timestampRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
        private val noiseSuffixRegex = Regex(
            pattern = "\\s*[(\\[](?:official\\s*(?:music\\s*)?(?:video|audio|lyric(?:s)?\\s*video|visualizer)|lyric(?:s)?|audio|hd|hq|4k|remastered(?:\\s*\\d{4})?|full\\s*(?:song|audio|video)|feat\\.?[^)\\]]*|ft\\.?[^)\\]]*)[)\\]]",
            option = RegexOption.IGNORE_CASE
        )

        /**
         * Strips YouTube/catalog metadata clutter from song titles before LRCLIB matching.
         */
        fun cleanTitle(raw: String): String {
            var cleaned = raw.trim()
            cleaned = cleaned.substringBefore(" | ").substringBefore(" // ").trim()
            cleaned = noiseSuffixRegex.replace(cleaned, "")
            cleaned = cleaned.replace(Regex("\\s+(?:feat\\.|ft\\.|featuring)\\s+.*$", RegexOption.IGNORE_CASE), "")
            cleaned = cleaned.replace(Regex("\\s+-\\s*(?:official\\s*(?:audio|video)|lyrics?)\\s*$", RegexOption.IGNORE_CASE), "")
            return cleaned.replace(Regex("\\s{2,}"), " ").trim()
        }

        fun cleanArtist(raw: String): String = raw.trim()
            .replace(Regex("\\s*-\\s*Topic$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*(?:feat\\.?|ft\\.?|&|,).*$", RegexOption.IGNORE_CASE), "")
            .trim()

        /**
         * Parses standard & multi-timestamp LRC text into chronologically ordered [LyricLine] entries.
         */
        fun parseLrcLines(lrcText: String): List<LyricLine> {
            if (lrcText.isBlank()) return emptyList()
            val results = mutableListOf<LyricLine>()
            lrcText.lineSequence().forEach { rawLine ->
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) return@forEach
                val matches = timestampRegex.findAll(trimmed).toList()
                if (matches.isEmpty()) return@forEach
                val lyricBody = timestampRegex.replace(trimmed, "").trim()
                if (lyricBody.isEmpty()) return@forEach
                matches.forEach { match ->
                    val mins = match.groupValues[1].toLongOrNull() ?: return@forEach
                    val secs = match.groupValues[2].toLongOrNull() ?: return@forEach
                    val fracStr = match.groupValues.getOrNull(3).orEmpty()
                    val millis = when (fracStr.length) {
                        0 -> 0L
                        1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                        else -> fracStr.take(3).toLongOrNull() ?: 0L
                    }
                    val totalMs = mins * 60_000L + secs * 1_000L + millis
                    results.add(LyricLine(timestampMs = totalMs, text = lyricBody))
                }
            }
            return results.sortedBy { it.timestampMs }
        }

        /**
         * Returns the active line index for the given playback position in milliseconds, or -1 before line 0.
         */
        fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
            if (lines.isEmpty()) return -1
            var lo = 0
            var hi = lines.lastIndex
            var ans = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (lines[mid].timestampMs <= positionMs) {
                    ans = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            return ans
        }
    }
}
