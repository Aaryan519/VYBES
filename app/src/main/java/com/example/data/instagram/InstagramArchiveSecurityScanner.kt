package com.example.data.instagram

import com.example.data.model.MigrationError
import com.example.data.model.MigrationFile
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

data class ZipSecurityPolicy(
    val maxArchiveSizeBytes: Long = 250L * 1024L * 1024L,
    val maxUncompressedTotalBytes: Long = 500L * 1024L * 1024L,
    val maxSingleEntryBytes: Long = 100L * 1024L * 1024L,
    val maxEntryCount: Int = 10_000,
    val maxCompressionRatio: Double = 100.0,
    val maxEntryPathLength: Int = 512,
    val maxPathSegmentBytes: Int = 200,
    val maxPathDepth: Int = 24
)

data class SecureExtractionResult(
    val jobId: String,
    val archiveFileName: String,
    val archiveSizeBytes: Long,
    val archiveSha256: String,
    val extractedRootDir: File,
    val inspectedFiles: List<MigrationFile>,
    val rejectedErrors: List<MigrationError>,
    val securityWarnings: List<String>,
    val htmlFilesSkippedCount: Int = 0
)

sealed interface SecurityScanOutcome {
    data class Safe(val result: SecureExtractionResult) : SecurityScanOutcome
    data class Blocked(val errorCode: String, val reason: String) : SecurityScanOutcome
}

/**
 * Hardened ZIP archive validator, malware/payload scanner, and Zip-Slip-safe extractor
 * for official Instagram data export archives.
 */
class InstagramArchiveSecurityScanner(
    private val policy: ZipSecurityPolicy = ZipSecurityPolicy()
) {

    fun extractAndScanZip(
        inputStream: InputStream,
        tempParentDir: File,
        ownerId: String,
        jobId: String,
        archiveFileName: String
    ): SecurityScanOutcome {
        if (!archiveFileName.lowercase(Locale.US).endsWith(".zip")) {
            return SecurityScanOutcome.Blocked(
                errorCode = "INVALID_FILE_EXTENSION",
                reason = "Only official Instagram .zip data export archives are supported."
            )
        }

        val jobRoot = File(tempParentDir, "vybes_ig_$jobId").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val stagedZip = File(jobRoot, "staged_export.zip")
        val extractDir = File(jobRoot, "extracted").apply { mkdirs() }

        return try {
            // Step 1: Copy stream with strict compressed size cap and compute archive SHA-256
            val sha256Digest = MessageDigest.getInstance("SHA-256")
            var totalArchiveBytes = 0L
            val headerBytes = ByteArray(10)
            var headerRead = 0

            FileOutputStream(stagedZip).use { out ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = inputStream.read(buffer)
                    if (read <= 0) break
                    if (headerRead < headerBytes.size) {
                        val toCopy = minOf(headerBytes.size - headerRead, read)
                        System.arraycopy(buffer, 0, headerBytes, headerRead, toCopy)
                        headerRead += toCopy
                    }
                    totalArchiveBytes += read
                    if (totalArchiveBytes > policy.maxArchiveSizeBytes) {
                        secureWipeDirectory(jobRoot)
                        return SecurityScanOutcome.Blocked(
                            errorCode = "ARCHIVE_TOO_LARGE",
                            reason = "Export ZIP exceeds the ${policy.maxArchiveSizeBytes / (1024 * 1024)} MB safety limit."
                        )
                    }
                    sha256Digest.update(buffer, 0, read)
                    out.write(buffer, 0, read)
                }
            }

            // Step 2: Validate ZIP magic header (PK\x03\x04 or empty archive PK\x05\x06)
            if (headerRead < 4 || !isZipMagicHeader(headerBytes)) {
                secureWipeDirectory(jobRoot)
                return SecurityScanOutcome.Blocked(
                    errorCode = "CORRUPTED_OR_NON_ZIP",
                    reason = "The selected file is not a valid ZIP archive (invalid ZIP signature)."
                )
            }

            // Detect password-protected/encrypted ZIP from local file header general purpose bit flag (bit 0)
            if (headerRead >= 8 && isEncryptedZipLocalHeader(headerBytes)) {
                secureWipeDirectory(jobRoot)
                return SecurityScanOutcome.Blocked(
                    errorCode = "PASSWORD_PROTECTED_ZIP",
                    reason = "Password-protected or encrypted ZIP archives cannot be imported. Please upload an unencrypted Instagram JSON ZIP export."
                )
            }

            val archiveSha256 = sha256Digest.digest().joinToString("") { "%02x".format(it) }

            // Step 3: Stream-extract with Zip Slip defense, Zip Bomb defense, duplicate/length guards, and Malware scanning
            val canonicalExtractRoot = extractDir.canonicalPath + File.separator
            val inspectedFiles = mutableListOf<MigrationFile>()
            val rejectedErrors = mutableListOf<MigrationError>()
            val warnings = mutableListOf<String>()
            val seenPaths = mutableSetOf<String>()

            var entryCount = 0
            var htmlFilesSkipped = 0
            var totalUncompressedBytes = 0L
            var validZipStructureFound = false

            ZipInputStream(BufferedInputStream(FileInputStream(stagedZip))).use { zis ->
                while (true) {
                    val entry: ZipEntry = try {
                        zis.nextEntry ?: break
                    } catch (e: ZipException) {
                        secureWipeDirectory(jobRoot)
                        val isEncrypted = e.message?.contains("encrypted", ignoreCase = true) == true
                        return SecurityScanOutcome.Blocked(
                            errorCode = if (isEncrypted) "PASSWORD_PROTECTED_ZIP" else "CORRUPTED_ZIP_ENTRY",
                            reason = if (isEncrypted) {
                                "Password-protected ZIP archives are not supported. Please export an unencrypted Instagram JSON ZIP."
                            } else {
                                "ZIP archive is corrupted or unreadable: ${e.message ?: "invalid entry"}"
                            }
                        )
                    } catch (e: Exception) {
                        secureWipeDirectory(jobRoot)
                        return SecurityScanOutcome.Blocked(
                            errorCode = "CORRUPTED_ZIP_ENTRY",
                            reason = "ZIP archive is corrupted or unreadable: ${e.message ?: "invalid entry"}"
                        )
                    }
                    validZipStructureFound = true
                    val rawName = entry.name ?: continue

                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }

                    entryCount++
                    if (entryCount > policy.maxEntryCount) {
                        secureWipeDirectory(jobRoot)
                        return SecurityScanOutcome.Blocked(
                            errorCode = "ZIP_BOMB_ENTRY_LIMIT",
                            reason = "Archive exceeds maximum allowed file count (${policy.maxEntryCount})."
                        )
                    }

                    // Zip Slip / Path traversal / control-char guard
                    if (containsPathTraversal(rawName)) {
                        secureWipeDirectory(jobRoot)
                        return SecurityScanOutcome.Blocked(
                            errorCode = "ZIP_PATH_TRAVERSAL",
                            reason = "Security alert: Blocked ZIP archive containing path traversal entry '$rawName'."
                        )
                    }

                    val normalizedRelPath = rawName.replace('\\', '/').trimStart('/')
                    val segments = normalizedRelPath.split('/').filter { it.isNotEmpty() }

                    // Path length, segment byte-length, and nesting depth guards (prevents Android ext4 DoS)
                    if (normalizedRelPath.length > policy.maxEntryPathLength ||
                        segments.size > policy.maxPathDepth ||
                        segments.any { it.toByteArray(Charsets.UTF_8).size > policy.maxPathSegmentBytes }
                    ) {
                        drainEntrySafely(zis, policy.maxSingleEntryBytes)
                        zis.closeEntry()
                        rejectedErrors.add(
                            MigrationError(
                                ownerId = ownerId,
                                migrationJobId = jobId,
                                categoryCode = "SECURITY",
                                filePath = normalizedRelPath.take(160),
                                errorCode = "FILENAME_TOO_LONG",
                                message = "Skipped entry with overly long filename or excessive directory depth.",
                                retryable = false
                            )
                        )
                        warnings.add("Skipped overly long filename: ${normalizedRelPath.take(80)}...")
                        continue
                    }

                    // Duplicate filename inside the same ZIP archive guard (prevents silent overwrite)
                    val dedupKey = normalizedRelPath.lowercase(Locale.US)
                    if (!seenPaths.add(dedupKey)) {
                        drainEntrySafely(zis, policy.maxSingleEntryBytes)
                        zis.closeEntry()
                        rejectedErrors.add(
                            MigrationError(
                                ownerId = ownerId,
                                migrationJobId = jobId,
                                categoryCode = "VALIDATION",
                                filePath = normalizedRelPath,
                                errorCode = "DUPLICATE_ZIP_ENTRY",
                                message = "Skipped duplicate entry inside ZIP archive: $normalizedRelPath",
                                retryable = false
                            )
                        )
                        warnings.add("Skipped duplicate ZIP entry: $normalizedRelPath")
                        continue
                    }

                    val outFile = File(extractDir, normalizedRelPath)
                    if (!outFile.canonicalPath.startsWith(canonicalExtractRoot)) {
                        secureWipeDirectory(jobRoot)
                        return SecurityScanOutcome.Blocked(
                            errorCode = "ZIP_PATH_TRAVERSAL",
                            reason = "Security alert: Blocked entry escaping extraction sandbox: '$rawName'."
                        )
                    }

                    // Distinguish HTML Instagram exports cleanly (never render/execute HTML, guide user to JSON)
                    val lowerPath = normalizedRelPath.lowercase(Locale.US)
                    val ext = lowerPath.substringAfterLast('.', "")
                    if (ext == "html" || ext == "htm") {
                        drainEntrySafely(zis, policy.maxSingleEntryBytes)
                        zis.closeEntry()
                        htmlFilesSkipped++
                        warnings.add("Skipped HTML file (JSON format required): $normalizedRelPath")
                        continue
                    }

                    // Dangerous executable/script extension filter
                    if (ext in BLOCKED_EXECUTABLE_EXTENSIONS) {
                        drainEntrySafely(zis, policy.maxSingleEntryBytes)
                        zis.closeEntry()
                        rejectedErrors.add(
                            MigrationError(
                                ownerId = ownerId,
                                migrationJobId = jobId,
                                categoryCode = "SECURITY",
                                filePath = normalizedRelPath,
                                errorCode = "BLOCKED_EXECUTABLE_FILE",
                                message = "Blocked potentially malicious file type (.$ext): $normalizedRelPath",
                                retryable = false
                            )
                        )
                        warnings.add("Blocked unsafe file: $normalizedRelPath")
                        continue
                    }

                    outFile.parentFile?.mkdirs()
                    val fileSha = MessageDigest.getInstance("SHA-256")
                    var entryBytes = 0L
                    val probeBuffer = ByteArray(1024)
                    var probeLen = 0
                    val buf = ByteArray(8192)

                    try {
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val n = zis.read(buf)
                                if (n <= 0) break
                                entryBytes += n
                                totalUncompressedBytes += n

                                if (entryBytes > policy.maxSingleEntryBytes ||
                                    totalUncompressedBytes > policy.maxUncompressedTotalBytes
                                ) {
                                    fos.close()
                                    secureWipeDirectory(jobRoot)
                                    return SecurityScanOutcome.Blocked(
                                        errorCode = "ZIP_BOMB_SIZE_LIMIT",
                                        reason = "Archive exceeded uncompressed safety limit (possible zip bomb)."
                                    )
                                }

                                if (probeLen < probeBuffer.size) {
                                    val copyLen = minOf(probeBuffer.size - probeLen, n)
                                    System.arraycopy(buf, 0, probeBuffer, probeLen, copyLen)
                                    probeLen += copyLen
                                }
                                fileSha.update(buf, 0, n)
                                fos.write(buf, 0, n)
                            }
                        }
                    } catch (e: ZipException) {
                        secureWipeDirectory(jobRoot)
                        val isEncrypted = e.message?.contains("encrypted", ignoreCase = true) == true
                        return SecurityScanOutcome.Blocked(
                            errorCode = if (isEncrypted) "PASSWORD_PROTECTED_ZIP" else "CORRUPTED_ZIP_ENTRY",
                            reason = if (isEncrypted) {
                                "Password-protected ZIP archives are not supported. Please export an unencrypted Instagram JSON ZIP."
                            } else {
                                "Corrupted compressed stream for '$normalizedRelPath': ${e.message ?: "invalid data"}"
                            }
                        )
                    }

                    // Compression ratio check for zip bombs (only on large entries > 1 MB)
                    val compressedSize = entry.compressedSize
                    if (compressedSize > 0L && entryBytes > 1024L * 1024L) {
                        val ratio = entryBytes.toDouble() / compressedSize.toDouble()
                        if (ratio > policy.maxCompressionRatio) {
                            secureWipeDirectory(jobRoot)
                            return SecurityScanOutcome.Blocked(
                                errorCode = "ZIP_BOMB_RATIO",
                                reason = "Archive entry '$normalizedRelPath' triggered zip-bomb compression ratio guard (${"%.1f".format(ratio)}:1)."
                            )
                        }
                    }

                    // Malware / binary magic-byte / full-file script payload inspection
                    val threat = inspectExtractedFileThreat(
                        relativePath = normalizedRelPath,
                        ext = ext,
                        headBytes = probeBuffer.copyOf(probeLen),
                        file = outFile
                    )
                    if (threat != null) {
                        outFile.delete()
                        rejectedErrors.add(
                            MigrationError(
                                ownerId = ownerId,
                                migrationJobId = jobId,
                                categoryCode = "SECURITY",
                                filePath = normalizedRelPath,
                                errorCode = threat.first,
                                message = threat.second,
                                retryable = false
                            )
                        )
                        warnings.add("Quarantined & deleted unsafe file: $normalizedRelPath (${threat.first})")
                        zis.closeEntry()
                        continue
                    }

                    inspectedFiles.add(
                        MigrationFile(
                            ownerId = ownerId,
                            migrationJobId = jobId,
                            relativePath = normalizedRelPath,
                            mimeType = guessMimeType(ext),
                            categoryCode = classifyRelativePath(lowerPath),
                            sizeBytes = entryBytes,
                            sha256 = fileSha.digest().joinToString("") { "%02x".format(it) },
                            scanStatus = "CLEAN",
                            importStatus = "DETECTED"
                        )
                    )
                    zis.closeEntry()
                }
            }

            // Delete staged copy immediately; keep only scanned extracted dir until import completes
            stagedZip.delete()

            if (!validZipStructureFound || inspectedFiles.isEmpty()) {
                val hasBlockedSecurity = rejectedErrors.isNotEmpty()
                secureWipeDirectory(jobRoot)
                return when {
                    htmlFilesSkipped > 0 && !hasBlockedSecurity -> SecurityScanOutcome.Blocked(
                        errorCode = "HTML_EXPORT_NOT_SUPPORTED",
                        reason = "This ZIP contains an Instagram HTML export ($htmlFilesSkipped HTML files). Please request your Instagram export with Format set to JSON so VYBES can securely import all your data."
                    )
                    hasBlockedSecurity -> SecurityScanOutcome.Blocked(
                        errorCode = "ALL_FILES_BLOCKED_SECURITY",
                        reason = rejectedErrors.first().message
                    )
                    else -> SecurityScanOutcome.Blocked(
                        errorCode = "EMPTY_ARCHIVE",
                        reason = "ZIP archive contains no readable Instagram export files."
                    )
                }
            }

            SecurityScanOutcome.Safe(
                SecureExtractionResult(
                    jobId = jobId,
                    archiveFileName = archiveFileName,
                    archiveSizeBytes = totalArchiveBytes,
                    archiveSha256 = archiveSha256,
                    extractedRootDir = extractDir,
                    inspectedFiles = inspectedFiles,
                    rejectedErrors = rejectedErrors,
                    securityWarnings = warnings,
                    htmlFilesSkippedCount = htmlFilesSkipped
                )
            )
        } catch (e: Exception) {
            secureWipeDirectory(jobRoot)
            SecurityScanOutcome.Blocked(
                errorCode = "EXTRACTION_FAILED",
                reason = "Failed to validate or extract ZIP archive: ${e.message ?: "unexpected error"}"
            )
        }
    }

    private fun inspectExtractedFileThreat(
        relativePath: String,
        ext: String,
        headBytes: ByteArray,
        file: File
    ): Pair<String, String>? {
        if (headBytes.isEmpty()) return null

        // 1. Check binary executable magic bytes regardless of file extension (catches disguised binaries!)
        if (matchesPrefix(headBytes, MAGIC_ELF)) {
            return "MALWARE_ELF_BINARY" to "Blocked disguised Linux/Android native executable: $relativePath"
        }
        if (matchesPrefix(headBytes, MAGIC_PE_MZ) && ext !in setOf("txt", "json")) {
            return "MALWARE_PE_BINARY" to "Blocked disguised Windows executable (PE/MZ): $relativePath"
        }
        if (matchesPrefix(headBytes, MAGIC_DEX)) {
            return "MALWARE_DEX_BYTECODE" to "Blocked disguised Android DEX executable: $relativePath"
        }
        if (matchesPrefix(headBytes, MAGIC_MACHO_1) || matchesPrefix(headBytes, MAGIC_MACHO_2)) {
            return "MALWARE_MACHO_BINARY" to "Blocked disguised Mach-O executable: $relativePath"
        }
        if (matchesPrefix(headBytes, MAGIC_SHEBANG) && ext != "json") {
            return "MALWARE_SCRIPT_SHEBANG" to "Blocked executable shell script: $relativePath"
        }

        // 2. Check EICAR standard antivirus test signature & script injection across the ENTIRE text/JSON file
        val headText = runCatching { String(headBytes, Charsets.UTF_8) }.getOrDefault("")
        if (headText.contains(EICAR_SIGNATURE_PREFIX)) {
            return "MALWARE_EICAR_DETECTED" to "Malware signature detected in archive entry: $relativePath"
        }
        if (ext == "json" || ext == "txt") {
            if (containsMaliciousScript(headText)) {
                return "MALICIOUS_SCRIPT_PAYLOAD" to "Blocked embedded script payload inside $relativePath"
            }
            // Scan entire file in streaming chunks (prevents padding bypass past first 1024 bytes!)
            if (file.length() > headBytes.size) {
                val threat = scanTextFileStreaming(file, relativePath)
                if (threat != null) return threat
            }
        }

        // 3. Validate image & video magic bytes so renamed scripts/binaries cannot slip through
        if (ext in IMAGE_EXTENSIONS && !isSupportedImageMagic(headBytes)) {
            return "INVALID_MEDIA_SIGNATURE" to "File '$relativePath' does not match a valid image header."
        }
        if (ext in VIDEO_EXTENSIONS && !isSupportedVideoMagic(headBytes)) {
            return "INVALID_VIDEO_SIGNATURE" to "File '$relativePath' does not match a valid video container header."
        }
        return null
    }

    private fun scanTextFileStreaming(file: File, relativePath: String): Pair<String, String>? {
        return runCatching {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                val chunk = CharArray(16 * 1024)
                var overlap = ""
                while (true) {
                    val read = reader.read(chunk)
                    if (read <= 0) break
                    val window = overlap + String(chunk, 0, read)
                    if (window.contains(EICAR_SIGNATURE_PREFIX)) {
                        return@use "MALWARE_EICAR_DETECTED" to "Malware signature detected in $relativePath"
                    }
                    if (containsMaliciousScript(window)) {
                        return@use "MALICIOUS_SCRIPT_PAYLOAD" to "Blocked embedded script payload inside $relativePath"
                    }
                    overlap = if (window.length > 64) window.takeLast(64) else window
                }
                null
            }
        }.getOrNull()
    }

    private fun containsMaliciousScript(text: String): Boolean {
        val lower = text.lowercase(Locale.US)
        return lower.contains("<script") || lower.contains("javascript:")
    }

    private fun drainEntrySafely(zis: ZipInputStream, cap: Long) {
        var drained = 0L
        val buf = ByteArray(4096)
        while (drained < cap) {
            val n = zis.read(buf)
            if (n <= 0) break
            drained += n
        }
    }

    companion object {
        private val BLOCKED_EXECUTABLE_EXTENSIONS = setOf(
            "exe", "apk", "dex", "so", "sh", "bat", "cmd", "ps1", "js", "mjs",
            "vbs", "jar", "scr", "elf", "dll", "msi", "com", "pif", "svg", "php", "py"
        )
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")
        private val VIDEO_EXTENSIONS = setOf("mp4", "mov", "m4v", "webm")

        private val MAGIC_ELF = byteArrayOf(0x7F, 0x45, 0x4C, 0x46)
        private val MAGIC_PE_MZ = byteArrayOf(0x4D, 0x5A)
        private val MAGIC_DEX = byteArrayOf(0x64, 0x65, 0x78, 0x0A)
        private val MAGIC_MACHO_1 = byteArrayOf(0xFE.toByte(), 0xED.toByte(), 0xFA.toByte(), 0xCE.toByte())
        private val MAGIC_MACHO_2 = byteArrayOf(0xCF.toByte(), 0xFA.toByte(), 0xED.toByte(), 0xFE.toByte())
        private val MAGIC_SHEBANG = byteArrayOf(0x23, 0x21) // #!
        private const val EICAR_SIGNATURE_PREFIX = "X5O!P%@AP[4\\PZX54(P^)7CC)7}\$EICAR-STANDARD-ANTIVIRUS-TEST-FILE"

        fun containsPathTraversal(entryName: String): Boolean {
            if (entryName.isBlank() || entryName.any { it.code < 0x20 }) return true
            if (entryName.startsWith("/") || entryName.startsWith("\\")) return true
            val normalized = entryName.replace('\\', '/')
            if (normalized.matches(Regex("^[A-Za-z]:.*"))) return true
            return normalized.split('/').any { it == ".." }
        }

        fun isZipMagicHeader(bytes: ByteArray): Boolean {
            if (bytes.size < 4) return false
            val isLocalHeader = bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()
            val isEmptyArchive = bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x05.toByte() && bytes[3] == 0x06.toByte()
            return isLocalHeader || isEmptyArchive
        }

        fun isEncryptedZipLocalHeader(bytes: ByteArray): Boolean {
            if (bytes.size < 8) return false
            val isLocalHeader = bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()
            if (!isLocalHeader) return false
            val generalPurposeFlagLow = bytes[6].toInt() and 0xFF
            return (generalPurposeFlagLow and 0x01) != 0
        }

        fun isSupportedImageMagic(bytes: ByteArray): Boolean {
            if (bytes.size < 4) return false
            val isJpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
            val isPng = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
            val isGif = bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() &&
                bytes[2] == 0x46.toByte() && bytes[3] == 0x38.toByte()
            val isWebp = bytes.size >= 12 &&
                bytes[0] == 0x52.toByte() && bytes[1] == 0x49.toByte() &&
                bytes[2] == 0x46.toByte() && bytes[3] == 0x46.toByte() &&
                bytes[8] == 0x57.toByte() && bytes[9] == 0x45.toByte() &&
                bytes[10] == 0x42.toByte() && bytes[11] == 0x50.toByte()
            return isJpeg || isPng || isGif || isWebp
        }

        fun isSupportedVideoMagic(bytes: ByteArray): Boolean {
            if (bytes.size < 8) return false
            // ISO Base Media File Format (MP4 / MOV / M4V): box type at bytes 4..7 is ftyp, moov, mdat, free, or wide
            val boxType = runCatching { String(bytes, 4, 4, Charsets.US_ASCII) }.getOrDefault("")
            if (boxType in setOf("ftyp", "moov", "mdat", "free", "wide")) return true
            // WebM / Matroska EBML header: 0x1A 0x45 0xDF 0xA3
            val isWebm = bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() &&
                bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte()
            return isWebm
        }

        private fun matchesPrefix(bytes: ByteArray, prefix: ByteArray): Boolean {
            if (bytes.size < prefix.size) return false
            for (i in prefix.indices) {
                if (bytes[i] != prefix[i]) return false
            }
            return true
        }

        fun guessMimeType(ext: String): String = when (ext.lowercase(Locale.US)) {
            "json" -> "application/json"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4", "mov", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mp3", "m4a", "aac", "ogg", "wav" -> "audio/mp4"
            "txt" -> "text/plain"
            else -> "application/octet-stream"
        }

        fun classifyRelativePath(lowerPath: String): String = when {
            lowerPath.contains("personal_information") || lowerPath.endsWith("profile.json") -> "PROFILE_INFO"
            lowerPath.contains("profile_photo") || lowerPath.contains("media/profile") -> "PROFILE_PICTURE"
            lowerPath.contains("reels") -> "REELS"
            lowerPath.contains("stories") -> "STORIES"
            lowerPath.contains("highlight") || lowerPath.contains("archived_posts") -> "HIGHLIGHTS"
            lowerPath.contains("posts") || lowerPath.endsWith("media.json") -> "POSTS"
            lowerPath.contains("followers_") || lowerPath.endsWith("/followers.json") || lowerPath.endsWith("followers.json") -> "FOLLOWERS"
            lowerPath.contains("following") || lowerPath.endsWith("connections.json") -> "FOLLOWING"
            lowerPath.contains("comments") -> "COMMENTS"
            lowerPath.contains("likes") || lowerPath.contains("liked_") -> "LIKES"
            lowerPath.contains("saved") -> "SAVED_CONTENT"
            lowerPath.contains("messages/") || lowerPath.endsWith("messages.json") -> "DIRECT_MESSAGES"
            else -> "TIMESTAMPS_METADATA"
        }

        fun secureWipeDirectory(dir: File?) {
            if (dir == null || !dir.exists()) return
            runCatching { dir.deleteRecursively() }
        }
    }
}
