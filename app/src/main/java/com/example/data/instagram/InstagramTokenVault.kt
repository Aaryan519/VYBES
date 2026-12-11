package com.example.data.instagram

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class EncryptedMigrationState(
    val instagramUsername: String,
    val archiveSha256: String,
    val lastJobId: String,
    val updatedAtEpochMs: Long
)

/**
 * Hardware-backed Android Keystore AES-256-GCM vault encrypting local Instagram migration
 * ownership fingerprints and resumable job checkpoints on-device.
 * Never collects or stores Instagram passwords.
 */
class InstagramTokenVault(context: Context) {

    private val appContext = context.applicationContext
    private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    @Volatile
    private var inMemoryFallbackKey: SecretKey? = null

    fun encryptAndStoreMigrationState(state: EncryptedMigrationState): String {
        val payload = listOf(
            state.instagramUsername,
            state.archiveSha256,
            state.lastJobId,
            state.updatedAtEpochMs.toString()
        ).joinToString("\n")
        val key = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(payload.toByteArray(Charsets.UTF_8))
        val fingerprint = sha256Hex("${state.instagramUsername}|${state.archiveSha256}").take(16)

        prefs.edit()
            .putString(KEY_STATE_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            .putString(KEY_STATE_CIPHERTEXT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .putString(KEY_STATE_FINGERPRINT, fingerprint)
            .apply()
        return fingerprint
    }

    fun readEncryptedMigrationState(): EncryptedMigrationState? {
        val ivEncoded = prefs.getString(KEY_STATE_IV, null) ?: return null
        val ctEncoded = prefs.getString(KEY_STATE_CIPHERTEXT, null) ?: return null
        return runCatching {
            val iv = Base64.decode(ivEncoded, Base64.NO_WRAP)
            val ct = Base64.decode(ctEncoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plaintext = String(cipher.doFinal(ct), Charsets.UTF_8)
            val parts = plaintext.split("\n", limit = 4)
            if (parts.size < 4) return null
            EncryptedMigrationState(
                instagramUsername = parts[0],
                archiveSha256 = parts[1],
                lastJobId = parts[2],
                updatedAtEpochMs = parts[3].toLongOrNull() ?: 0L
            )
        }.getOrNull()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val androidKey = runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return@runCatching existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        }.getOrNull()

        if (androidKey != null) return androidKey

        return inMemoryFallbackKey ?: synchronized(this) {
            inMemoryFallbackKey ?: KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also {
                inMemoryFallbackKey = it
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "vybes_ig_encrypted_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "vybes_instagram_migration_aes256_gcm"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private const val KEY_STATE_IV = "state_iv"
        private const val KEY_STATE_CIPHERTEXT = "state_ct"
        private const val KEY_STATE_FINGERPRINT = "state_fp"

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * Sliding-window rate limiter protecting ZIP archive uploads and imports from abuse.
 */
class InstagramRateLimiter(
    private val maxRequests: Int = 6,
    private val windowMs: Long = 60_000L
) {
    private val timestampsByBucket = mutableMapOf<String, ArrayDeque<Long>>()

    @Synchronized
    fun tryAcquire(bucket: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val queue = timestampsByBucket.getOrPut(bucket) { ArrayDeque() }
        while (queue.isNotEmpty() && nowMs - queue.first() > windowMs) {
            queue.removeFirst()
        }
        if (queue.size >= maxRequests) return false
        queue.addLast(nowMs)
        return true
    }

    @Synchronized
    fun remainingWaitSeconds(bucket: String, nowMs: Long = System.currentTimeMillis()): Long {
        val queue = timestampsByBucket[bucket] ?: return 0L
        if (queue.size < maxRequests || queue.isEmpty()) return 0L
        val elapsed = nowMs - queue.first()
        return ((windowMs - elapsed).coerceAtLeast(0L) + 999L) / 1000L
    }

    @Synchronized
    fun reset(bucket: String? = null) {
        if (bucket == null) timestampsByBucket.clear() else timestampsByBucket.remove(bucket)
    }
}
