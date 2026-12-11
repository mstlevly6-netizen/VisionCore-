package com.visioncore.app.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

interface PinVaultStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun getInt(key: String, default: Int): Int
    fun putInt(key: String, value: Int)
    fun getLong(key: String, default: Long): Long
    fun putLong(key: String, value: Long)
}

class KeystorePinVaultStorage(
    private val keystoreManager: KeystoreManager
) : PinVaultStorage {
    override fun getString(key: String): String? = keystoreManager.getDecryptedSecret(key)
    override fun putString(key: String, value: String) = keystoreManager.saveEncryptedSecret(key, value)
    override fun getInt(key: String, default: Int): Int =
        keystoreManager.getDecryptedSecret(key)?.toIntOrNull() ?: default
    override fun putInt(key: String, value: Int) =
        keystoreManager.saveEncryptedSecret(key, value.toString())
    override fun getLong(key: String, default: Long): Long =
        keystoreManager.getDecryptedSecret(key)?.toLongOrNull() ?: default
    override fun putLong(key: String, value: Long) =
        keystoreManager.saveEncryptedSecret(key, value.toString())
}

sealed class PinVerifyResult {
    data object Success : PinVerifyResult()
    data class WrongPin(
        val failedAttempts: Int,
        val lockDurationMillis: Long,
        val keysDeleted: Boolean = false
    ) : PinVerifyResult()

    data class TempLocked(
        val remainingMillis: Long,
        val failedAttempts: Int,
        val keysDeleted: Boolean = false
    ) : PinVerifyResult()
}

class PinAndLockManager(
    private val storage: PinVaultStorage,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val onWipeKeysConfirmedAttack: () -> Unit
) {
    private val secureRandom = SecureRandom()

    fun hasPinConfigured(): Boolean {
        return !storage.getString(KEY_PIN_HASH).isNullOrBlank()
    }

    fun setPin(rawPin: String): Boolean {
        val cleaned = rawPin.trim()
        if (cleaned.length < 4 || cleaned.length > 16) return false
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val hash = pbkdf2(cleaned, salt)
        storage.putString(KEY_PIN_SALT, salt.toHex())
        storage.putString(KEY_PIN_HASH, hash.toHex())
        storage.putInt(KEY_FAILED_ATTEMPTS, 0)
        storage.putLong(KEY_LOCK_UNTIL, 0L)
        return true
    }

    fun getFailedAttempts(): Int = storage.getInt(KEY_FAILED_ATTEMPTS, 0)

    fun getRemainingLockMillis(): Long {
        val lockUntil = storage.getLong(KEY_LOCK_UNTIL, 0L)
        val remaining = lockUntil - nowMillis()
        return if (remaining > 0L) remaining else 0L
    }

    /**
     * Verifies PIN for revealing masked API keys.
     * - 5 wrong attempts => 5 minute temp lock ONLY (never deletes keys)
     * - 15 wrong attempts => 30 minute longer lock ONLY (never deletes keys)
     */
    fun verifyPin(rawPin: String): PinVerifyResult {
        val remaining = getRemainingLockMillis()
        val currentAttempts = getFailedAttempts()
        if (remaining > 0L) {
            return PinVerifyResult.TempLocked(
                remainingMillis = remaining,
                failedAttempts = currentAttempts,
                keysDeleted = false
            )
        }

        val savedSaltHex = storage.getString(KEY_PIN_SALT) ?: return PinVerifyResult.WrongPin(0, 0L)
        val savedHashHex = storage.getString(KEY_PIN_HASH) ?: return PinVerifyResult.WrongPin(0, 0L)

        val candidateHash = pbkdf2(rawPin.trim(), savedSaltHex.hexToBytes())
        val matches = MessageDigest.isEqual(candidateHash, savedHashHex.hexToBytes())

        if (matches) {
            storage.putInt(KEY_FAILED_ATTEMPTS, 0)
            storage.putLong(KEY_LOCK_UNTIL, 0L)
            return PinVerifyResult.Success
        }

        val nextAttempts = currentAttempts + 1
        storage.putInt(KEY_FAILED_ATTEMPTS, nextAttempts)

        val lockDuration = when {
            nextAttempts >= LONG_LOCK_THRESHOLD -> LONG_LOCK_MILLIS
            nextAttempts >= TEMP_LOCK_THRESHOLD && nextAttempts % TEMP_LOCK_THRESHOLD == 0 ->
                TEMP_LOCK_FIVE_MIN_MILLIS
            else -> 0L
        }

        if (lockDuration > 0L) {
            storage.putLong(KEY_LOCK_UNTIL, nowMillis() + lockDuration)
        }

        // CRITICAL POLICY: Never delete keys for password typos!
        return PinVerifyResult.WrongPin(
            failedAttempts = nextAttempts,
            lockDurationMillis = lockDuration,
            keysDeleted = false
        )
    }

    /**
     * Only deletes keys when a REAL CONFIRMED ATTACK is verified by SecurityEngine.
     */
    fun wipeKeysForConfirmedAttack(attackConfirmed: Boolean): Boolean {
        if (!attackConfirmed) return false
        onWipeKeysConfirmedAttack()
        return true
    }

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray {
        val len = length
        val out = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            out[i / 2] = ((Character.digit(this[i], 16) shl 4) + Character.digit(this[i + 1], 16)).toByte()
            i += 2
        }
        return out
    }

    companion object {
        const val TEMP_LOCK_THRESHOLD = 5
        const val LONG_LOCK_THRESHOLD = 15
        const val TEMP_LOCK_FIVE_MIN_MILLIS = 5 * 60 * 1000L
        const val LONG_LOCK_MILLIS = 30 * 60 * 1000L
        private const val PBKDF2_ITERATIONS = 12_000
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_FAILED_ATTEMPTS = "pin_failed_attempts"
        private const val KEY_LOCK_UNTIL = "pin_lock_until"
    }
}
