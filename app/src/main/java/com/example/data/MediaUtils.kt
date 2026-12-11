package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.VybesGradients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.math.min

object MediaUtils {

    const val PRESET_HERO = "vybes://preset/hero"
    const val PRESET_MUSIC_BANNER = "vybes://preset/music_banner"
    const val PRESET_HIPHOP = "vybes://preset/hiphop"
    const val PRESET_ELECTRONIC = "vybes://preset/electronic"
    const val PRESET_ICON = "vybes://preset/icon"

    private const val MAX_IMAGE_PICKER_BYTES = 15 * 1024 * 1024 // 15 MB DoS/OOM guard
    private const val MAX_DATA_URI_LENGTH = 150_000
    private const val MAX_SAFE_REDIRECTS = 5
    private val ALLOWED_RASTER_DATA_URI_PREFIXES = listOf(
        "data:image/jpeg;base64,",
        "data:image/jpg;base64,",
        "data:image/png;base64,",
        "data:image/webp;base64,"
    )
    private val IPV4_DECIMAL_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
    private val PURE_DIGITS_OR_HEX_REGEX = Regex("^(0x[0-9a-f]+|\\d+)$")
    private val OBFUSCATED_IPV4_REGEX = Regex("^(0x[0-9a-f]+|0[0-7]+|\\d+)(\\.((0x[0-9a-f]+|0[0-7]+|\\d+))){0,3}$")

    /**
     * Compresses a user-selected image URI from the zero-permission Android Photo Picker
     * into a lightweight JPEG data URI (< 75 KB) that safely persists in Firestore documents.
     * Uses bounded stream reading and inSampleSize downsampling to prevent OOM DoS on large images.
     */
    suspend fun uriToCompressedDataUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                readBoundedBytes(stream, MAX_IMAGE_PICKER_BYTES)
            } ?: return@runCatching null

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW <= 0 || rawH <= 0) return@runCatching null

            var sampleSize = 1
            val maxDim = 960
            while (rawW / (sampleSize * 2) >= maxDim || rawH / (sampleSize * 2) >= maxDim) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                ?: return@runCatching null
            bitmapToCompressedDataUri(rawBitmap)
        }.getOrNull()
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16_384)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    /**
     * Extracts a compressed JPEG poster frame from a picked video URI.
     */
    suspend fun extractVideoThumbnailDataUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, uri)
            val frame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return@runCatching null
            bitmapToCompressedDataUri(frame)
        }.also {
            runCatching { retriever.release() }
        }.getOrNull()
    }

    private fun bitmapToCompressedDataUri(source: Bitmap): String {
        val maxDim = 480
        val scale = min(1f, maxDim.toFloat() / maxOf(source.width, source.height).coerceAtLeast(1))
        val targetW = (source.width * scale).toInt().coerceAtLeast(1)
        val targetH = (source.height * scale).toInt().coerceAtLeast(1)
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(source, targetW, targetH, true) else source
        var quality = 70
        var encoded: String
        do {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val data = out.toByteArray()
            encoded = "data:image/jpeg;base64," + Base64.encodeToString(data, Base64.NO_WRAP)
            quality -= 12
        } while (encoded.length > 90_000 && quality >= 22)
        return encoded
    }

    fun isAllowedRasterDataUri(dataUri: String): Boolean {
        val trimmed = dataUri.trim()
        if (trimmed.length > MAX_DATA_URI_LENGTH) return false
        val lower = trimmed.lowercase()
        val matchedPrefix = ALLOWED_RASTER_DATA_URI_PREFIXES.firstOrNull { lower.startsWith(it) } ?: return false
        return trimmed.length > matchedPrefix.length
    }

    fun decodeDataUriToImageBitmap(dataUri: String): ImageBitmap? {
        if (!isAllowedRasterDataUri(dataUri)) return null
        val commaIndex = dataUri.indexOf(',')
        if (commaIndex == -1) return null
        return runCatching {
            val bytes = Base64.decode(dataUri.substring(commaIndex + 1), Base64.DEFAULT)
            if (bytes.isEmpty() || bytes.size > 120_000) return@runCatching null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    fun resolvePresetDrawable(url: String): Int? = when (url) {
        PRESET_HERO -> R.drawable.img_vybes_hero_1796054990654
        PRESET_MUSIC_BANNER -> R.drawable.img_music_banner_1796054986973
        PRESET_HIPHOP -> R.drawable.img_community_hiphop_1796054990211
        PRESET_ELECTRONIC -> R.drawable.img_community_electronic_1796054990247
        PRESET_ICON -> R.drawable.img_vybes_icon_1796054987332
        else -> null
    }

    /**
     * Validates a hostname/IP literal strictly against loopback, RFC1918 private networks,
     * CGNAT (100.64.0.0/10), link-local/cloud-metadata (169.254.0.0/16), IPv6 loopback/ULA/link-local/
     * IPv4-mapped addresses, and obfuscated numeric IP literals (decimal, hex, octal, short-form).
     */
    fun isSafeExternalHost(rawHost: String): Boolean {
        val host = rawHost.trim().lowercase().trim('[', ']').trimEnd('.')
        if (host.isBlank() || host.length > 253) return false
        if (host.any { it.isISOControl() || it.isWhitespace() || it == '@' || it == '/' || it == '\\' }) return false

        // Reject well-known internal / loopback / cloud metadata names
        if (host == "localhost" ||
            host == "ip6-localhost" ||
            host == "ip6-loopback" ||
            host == "metadata" ||
            host == "instance-data" ||
            host == "metadata.google.internal" ||
            host == "metadata.goog" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host.endsWith(".arpa")
        ) {
            return false
        }

        // Reject pure integer, hex, octal, or short-form IPv4 literals (e.g. 2130706433, 0x7f000001, 0177.0.0.1, 127.1)
        if (PURE_DIGITS_OR_HEX_REGEX.matches(host)) return false
        if (OBFUSCATED_IPV4_REGEX.matches(host)) {
            val match = IPV4_DECIMAL_REGEX.matchEntire(host) ?: return false
            val parts = (1..4).map { idx -> match.groupValues[idx] }
            // Reject octal leading zeros (e.g., 0177.0.0.1)
            if (parts.any { it.length > 1 && it.startsWith('0') }) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            return !isPrivateOrReservedIpv4(octets[0], octets[1], octets[2], octets[3])
        }

        // Handle IPv6 literals (including ::ffff:127.0.0.1, fe80::1, fc00::/7, ::1, ::, 0:0:0:0:0:0:0:1)
        if (host.contains(':')) {
            val noZone = host.substringBefore('%')
            val bytes = parseIpv6LiteralBytes(noZone) ?: return false
            return !isPrivateOrReservedIpv6(bytes)
        }

        // Public hostnames must contain at least one dot (blocks single-label intranet hosts like "http://redis/")
        if (!host.contains('.')) return false
        return true
    }

    private fun isPrivateOrReservedIpv4(a: Int, b: Int, c: Int, d: Int): Boolean {
        if (a == 0) return true                              // 0.0.0.0/8 ("this network")
        if (a == 10) return true                             // 10.0.0.0/8 (RFC1918)
        if (a == 100 && b in 64..127) return true            // 100.64.0.0/10 (CGNAT / RFC6598)
        if (a == 127) return true                            // 127.0.0.0/8 (Loopback)
        if (a == 169 && b == 254) return true                // 169.254.0.0/16 (Link-local / AWS/GCP Metadata)
        if (a == 172 && b in 16..31) return true             // 172.16.0.0/12 (RFC1918)
        if (a == 192 && b == 0 && c == 0) return true        // 192.0.0.0/24 (IETF Protocol)
        if (a == 192 && b == 168) return true                // 192.168.0.0/16 (RFC1918)
        if (a == 198 && (b == 18 || b == 19)) return true    // 198.18.0.0/15 (Benchmarking)
        if (a >= 224) return true                            // 224.0.0.0/4 Multicast & Reserved
        return false
    }

    private fun isPrivateOrReservedIpv6(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return true
        val allZero = bytes.all { it.toInt() == 0 }
        if (allZero) return true // :: unspecified

        val isLoopback = (0 until 15).all { bytes[it].toInt() == 0 } && bytes[15].toInt() == 1
        if (isLoopback) return true // ::1 loopback

        val firstByte = bytes[0].toInt() and 0xFF
        val secondByte = bytes[1].toInt() and 0xFF

        // fc00::/7 (Unique Local Address: fc00:: - fdff::, includes AWS IPv6 metadata fd00:ec2::254)
        if ((firstByte and 0xFE) == 0xFC) return true
        // fe80::/10 (Link-local: fe80:: - febf::)
        if (firstByte == 0xFE && (secondByte and 0xC0) == 0x80) return true
        // fec0::/10 (Deprecated site-local)
        if (firstByte == 0xFE && (secondByte and 0xC0) == 0xC0) return true
        // ff00::/8 (Multicast)
        if (firstByte == 0xFF) return true

        // ::ffff:0:0/96 (IPv4-mapped IPv6) or ::0:0/96 (IPv4-compatible IPv6)
        val first10Zero = (0 until 10).all { bytes[it].toInt() == 0 }
        val isIpv4Mapped = first10Zero && (bytes[10].toInt() and 0xFF) == 0xFF && (bytes[11].toInt() and 0xFF) == 0xFF
        val isIpv4Compat = first10Zero && bytes[10].toInt() == 0 && bytes[11].toInt() == 0
        if (isIpv4Mapped || isIpv4Compat) {
            val a = bytes[12].toInt() and 0xFF
            val b = bytes[13].toInt() and 0xFF
            val c = bytes[14].toInt() and 0xFF
            val d = bytes[15].toInt() and 0xFF
            return isPrivateOrReservedIpv4(a, b, c, d)
        }
        return false
    }

    /**
     * Pure-Kotlin IPv6 literal parser (never performs DNS lookups).
     */
    private fun parseIpv6LiteralBytes(raw: String): ByteArray? {
        var addr = raw.lowercase()
        // Convert embedded IPv4 tail (e.g. ::ffff:127.0.0.1) into two 16-bit hex groups
        val lastColon = addr.lastIndexOf(':')
        if (lastColon != -1 && addr.substring(lastColon + 1).contains('.')) {
            val ipv4Part = addr.substring(lastColon + 1)
            val m = IPV4_DECIMAL_REGEX.matchEntire(ipv4Part) ?: return null
            val o1 = m.groupValues[1].toIntOrNull() ?: return null
            val o2 = m.groupValues[2].toIntOrNull() ?: return null
            val o3 = m.groupValues[3].toIntOrNull() ?: return null
            val o4 = m.groupValues[4].toIntOrNull() ?: return null
            if (listOf(o1, o2, o3, o4).any { it !in 0..255 }) return null
            val hi = (o1 shl 8) or o2
            val lo = (o3 shl 8) or o4
            addr = addr.substring(0, lastColon + 1) + "%x:%x".format(hi, lo)
        }

        val doubleColonParts = addr.split("::")
        if (doubleColonParts.size > 2) return null

        val groups = mutableListOf<Int>()
        if (doubleColonParts.size == 2) {
            val left = if (doubleColonParts[0].isEmpty()) emptyList() else doubleColonParts[0].split(":")
            val right = if (doubleColonParts[1].isEmpty()) emptyList() else doubleColonParts[1].split(":")
            val missing = 8 - (left.size + right.size)
            if (missing < 1) return null
            for (g in left) {
                val v = g.toIntOrNull(16) ?: return null
                if (v !in 0..0xFFFF) return null
                groups.add(v)
            }
            repeat(missing) { groups.add(0) }
            for (g in right) {
                val v = g.toIntOrNull(16) ?: return null
                if (v !in 0..0xFFFF) return null
                groups.add(v)
            }
        } else {
            val all = addr.split(":")
            if (all.size != 8) return null
            for (g in all) {
                val v = g.toIntOrNull(16) ?: return null
                if (v !in 0..0xFFFF) return null
                groups.add(v)
            }
        }
        if (groups.size != 8) return null
        val out = ByteArray(16)
        for (i in 0 until 8) {
            out[i * 2] = ((groups[i] shr 8) and 0xFF).toByte()
            out[i * 2 + 1] = (groups[i] and 0xFF).toByte()
        }
        return out
    }

    /**
     * Validates an external link against unsafe schemes (javascript:, file:, intent:, http:),
     * credential-in-URL spoofing (userInfo), and loopback/link-local/private IPv4 & IPv6 hosts.
     */
    fun isSafeExternalUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 2048 || trimmed.any { it.isISOControl() }) return false
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return false
        if (parsed.rawUserInfo != null) return false
        val scheme = parsed.scheme?.lowercase() ?: return false
        if (scheme != "https") return false
        val host = parsed.host ?: return false
        return isSafeExternalHost(host)
    }

    /**
     * Validates an encrypted WebSocket URL (`wss://` only) against private/loopback hosts
     * and credential-in-URL spoofing.
     */
    fun isSafeWebSocketUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 2048 || trimmed.any { it.isISOControl() }) return false
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return false
        if (parsed.rawUserInfo != null) return false
        val scheme = parsed.scheme?.lowercase() ?: return false
        if (scheme != "wss") return false
        val host = parsed.host ?: return false
        return isSafeExternalHost(host)
    }

    /**
     * Opens an HTTPS [HttpURLConnection] with manual redirect validation so EVERY redirect hop
     * is verified against [isSafeExternalUrl], blocking 302-to-localhost / cloud-metadata / HTTP downgrades.
     */
    fun openSafeHttpsConnection(
        initialUrl: String,
        connectTimeoutMs: Int = 8_000,
        readTimeoutMs: Int = 15_000,
        headers: Map<String, String> = emptyMap(),
        maxRedirects: Int = MAX_SAFE_REDIRECTS
    ): HttpURLConnection? {
        var currentUrl = initialUrl.trim()
        var hops = 0
        while (hops <= maxRedirects) {
            if (!isSafeExternalUrl(currentUrl)) return null
            val conn = (URL(currentUrl).openConnection() as? HttpURLConnection) ?: return null
            conn.requestMethod = "GET"
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.instanceFollowRedirects = false
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }

            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")?.trim()
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                val resolved = runCatching { URI(currentUrl).resolve(location).toString() }.getOrNull()
                    ?: return null
                if (!isSafeExternalUrl(resolved)) return null
                currentUrl = resolved
                hops++
                continue
            }
            return conn
        }
        return null
    }

    /**
     * Validates an audio streaming source URI for VYBES MUSIC:
     * accepts internal synthesized originals (`vybes://original/...`), safe HTTPS audio endpoints,
     * and safe Android content URIs (`content://...`) while blocking unsafe/SSRF schemes.
     */
    fun isPlayableAudioUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 2048 || trimmed.any { it.isISOControl() }) return false
        return when {
            trimmed.startsWith("vybes://original/") -> trimmed.length > "vybes://original/".length
            trimmed.startsWith("vybes://synth/") -> trimmed.length > "vybes://synth/".length
            trimmed.startsWith("content://") -> isSafeContentUri(trimmed)
            else -> isSafeExternalUrl(trimmed)
        }
    }

    fun isSafeContentUri(rawUri: String): Boolean {
        val trimmed = rawUri.trim()
        if (!trimmed.startsWith("content://") || trimmed.length <= "content://".length || trimmed.length > 2048) {
            return false
        }
        if (trimmed.any { it.isISOControl() } || trimmed.contains("..")) return false
        return true
    }

    /**
     * Validates an image/artwork URI: accepts VYBES presets, safe HTTPS URLs,
     * compressed JPEG/PNG/WebP data URIs (never SVG), and safe Android content URIs.
     */
    fun isSafeMediaUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        return when {
            resolvePresetDrawable(trimmed) != null -> true
            trimmed.startsWith("data:image/", ignoreCase = true) -> isAllowedRasterDataUri(trimmed)
            trimmed.startsWith("content://") -> isSafeContentUri(trimmed)
            else -> isSafeExternalUrl(trimmed)
        }
    }

    /**
     * Safely launches external links, validating scheme and host to block unsafe URIs.
     */
    fun openExternalUrl(context: Context, rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (!isSafeExternalUrl(trimmed)) return false
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun normalizeHttpsUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> trimmed
        }
    }

    fun shareText(context: Context, text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(intent, "Share via VYBES").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }
}

@Composable
fun VybesMediaImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackDrawable: Int? = null
) {
    val normalizedUrl = remember(url) { MediaUtils.normalizeHttpsUrl(url) }
    val presetRes = remember(normalizedUrl) { MediaUtils.resolvePresetDrawable(normalizedUrl) }
    val decodedBitmap = remember(normalizedUrl) {
        if (MediaUtils.isAllowedRasterDataUri(normalizedUrl)) {
            MediaUtils.decodeDataUriToImageBitmap(normalizedUrl)
        } else null
    }
    val canLoadRemoteOrContent = remember(normalizedUrl) {
        (normalizedUrl.startsWith("https://") && MediaUtils.isSafeExternalUrl(normalizedUrl)) ||
            MediaUtils.isSafeContentUri(normalizedUrl)
    }
    val context = androidx.compose.ui.platform.LocalContext.current

    when {
        presetRes != null -> {
            Image(
                painter = painterResource(id = presetRes),
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = contentScale
            )
        }
        decodedBitmap != null -> {
            Image(
                bitmap = decodedBitmap,
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = contentScale
            )
        }
        canLoadRemoteOrContent -> {
            val fallbackPainter = fallbackDrawable?.let { painterResource(id = it) }
            val request = remember(normalizedUrl, context) {
                coil.request.ImageRequest.Builder(context)
                    .data(normalizedUrl)
                    .crossfade(true)
                    .allowHardware(true)
                    .build()
            }
            Box(
                modifier = modifier.background(VybesGradients.CardGlow),
                contentAlignment = Alignment.Center
            ) {
                if (fallbackPainter == null) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    )
                }
                AsyncImage(
                    model = request,
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = contentScale,
                    placeholder = fallbackPainter,
                    error = fallbackPainter
                )
            }
        }
        fallbackDrawable != null -> {
            Image(
                painter = painterResource(id = fallbackDrawable),
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = contentScale
            )
        }
        else -> {
            Box(
                modifier = modifier.background(VybesGradients.CardGlow),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
