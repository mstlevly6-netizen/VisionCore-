package com.visioncore.app.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.visioncore.app.data.model.BrainType
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecretCipher {
    fun encrypt(plainText: String, keyAlias: String): String
    fun decrypt(cipherPayload: String, keyAlias: String): String
    fun deleteKeyAlias(keyAlias: String)
}

class AndroidKeyStoreCipher : SecretCipher {

    private fun getOrCreateKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    override fun encrypt(plainText: String, keyAlias: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(keyAlias))
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        return "$ivB64:$dataB64"
    }

    override fun decrypt(cipherPayload: String, keyAlias: String): String {
        val parts = cipherPayload.split(":", limit = 2)
        require(parts.size == 2) { "Corrupted encrypted payload" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(keyAlias), spec)
        val plainBytes = cipher.doFinal(cipherBytes)
        return String(plainBytes, StandardCharsets.UTF_8)
    }

    override fun deleteKeyAlias(keyAlias: String) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) {
            keyStore.deleteEntry(keyAlias)
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}

class KeystoreManager(
    context: Context,
    private val cipher: SecretCipher = AndroidKeyStoreCipher()
) {
    private val prefs: SharedPreferences = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private var activeKeyVersion: Int
        get() = prefs.getInt(KEY_ALIAS_VERSION, 1)
        set(value) {
            prefs.edit().putInt(KEY_ALIAS_VERSION, value).apply()
        }

    private fun currentAlias(): String = "$BASE_KEY_ALIAS_PREFIX$activeKeyVersion"

    @Synchronized
    fun saveApiKey(brain: BrainType, rawApiKey: String) {
        val trimmed = rawApiKey.trim()
        if (trimmed.isEmpty()) {
            clearApiKey(brain)
            return
        }
        val encrypted = cipher.encrypt(trimmed, currentAlias())
        prefs.edit()
            .putString(keyPrefName(brain), encrypted)
            .putString(maskPrefName(brain), maskApiKey(trimmed))
            .apply()
    }

    @Synchronized
    fun getDecryptedApiKey(brain: BrainType): String? {
        val payload = prefs.getString(keyPrefName(brain), null) ?: return null
        return runCatching {
            cipher.decrypt(payload, currentAlias())
        }.getOrNull()
    }

    fun getMaskedApiKey(brain: BrainType): String {
        return prefs.getString(maskPrefName(brain), "") ?: ""
    }

    fun hasApiKey(brain: BrainType): Boolean {
        return prefs.contains(keyPrefName(brain))
    }

    @Synchronized
    fun clearApiKey(brain: BrainType) {
        prefs.edit()
            .remove(keyPrefName(brain))
            .remove(maskPrefName(brain))
            .apply()
    }

    @Synchronized
    fun saveEncryptedSecret(slot: String, value: String) {
        val encrypted = cipher.encrypt(value, currentAlias())
        prefs.edit().putString("$SECRET_PREFIX$slot", encrypted).apply()
    }

    @Synchronized
    fun getDecryptedSecret(slot: String): String? {
        val payload = prefs.getString("$SECRET_PREFIX$slot", null) ?: return null
        return runCatching {
            cipher.decrypt(payload, currentAlias())
        }.getOrNull()
    }

    @Synchronized
    fun saveSelectedModel(brain: BrainType, modelName: String) {
        prefs.edit().putString("model_${brain.id}", modelName.trim()).apply()
    }

    fun getSelectedModel(brain: BrainType, fallback: String): String {
        return prefs.getString("model_${brain.id}", null) ?: fallback
    }

    @Synchronized
    fun saveCustomUrl(url: String) {
        prefs.edit().putString("custom_brain_url", url.trim()).apply()
    }

    fun getCustomUrl(): String {
        return prefs.getString("custom_brain_url", "") ?: ""
    }

    fun getKeyRotationVersion(): Int = activeKeyVersion

    fun getLastRotationTimestamp(): Long = prefs.getLong(LAST_ROTATION_TS, 0L)

    /**
     * Key Auto Rotate: generates a new Keystore AES-256-GCM wrapping key alias,
     * re-encrypts all existing API keys and protected secrets, and deletes the previous key alias.
     */
    @Synchronized
    fun rotateMasterKeyAndRewrap(): Int {
        val oldVersion = activeKeyVersion
        val oldAlias = "$BASE_KEY_ALIAS_PREFIX$oldVersion"
        val newVersion = oldVersion + 1
        val newAlias = "$BASE_KEY_ALIAS_PREFIX$newVersion"

        val plainBrainKeys = mutableMapOf<BrainType, String>()
        BrainType.entries.forEach { brain ->
            prefs.getString(keyPrefName(brain), null)?.let { payload ->
                runCatching { cipher.decrypt(payload, oldAlias) }
                    .getOrNull()
                    ?.let { plainBrainKeys[brain] = it }
            }
        }

        val plainSecrets = mutableMapOf<String, String>()
        prefs.all.keys.filter { it.startsWith(SECRET_PREFIX) }.forEach { fullKey ->
            val payload = prefs.getString(fullKey, null)
            if (payload != null) {
                runCatching { cipher.decrypt(payload, oldAlias) }
                    .getOrNull()
                    ?.let { plainSecrets[fullKey] = it }
            }
        }

        val editor = prefs.edit()
        plainBrainKeys.forEach { (brain, plain) ->
            editor.putString(keyPrefName(brain), cipher.encrypt(plain, newAlias))
        }
        plainSecrets.forEach { (fullKey, plain) ->
            editor.putString(fullKey, cipher.encrypt(plain, newAlias))
        }
        editor.putInt(KEY_ALIAS_VERSION, newVersion)
        editor.putLong(LAST_ROTATION_TS, System.currentTimeMillis())
        editor.apply()

        runCatching { cipher.deleteKeyAlias(oldAlias) }
        return newVersion
    }

    /**
     * Only invoked when a REAL CONFIRMED CYBER ATTACK is verified.
     * Never called on normal password typos.
     */
    @Synchronized
    fun wipeAllKeysOnConfirmedAttack() {
        val editor = prefs.edit()
        BrainType.entries.forEach { brain ->
            editor.remove(keyPrefName(brain))
            editor.remove(maskPrefName(brain))
        }
        editor.apply()
        runCatching { cipher.deleteKeyAlias(currentAlias()) }
    }

    companion object {
        private const val PREFS_NAME = "vision_core_keystore_vault"
        private const val BASE_KEY_ALIAS_PREFIX = "vc_master_aes_v"
        private const val KEY_ALIAS_VERSION = "key_alias_version"
        private const val LAST_ROTATION_TS = "last_rotation_ts"
        private const val SECRET_PREFIX = "sec_"

        private fun keyPrefName(brain: BrainType) = "enc_api_key_${brain.id}"
        private fun maskPrefName(brain: BrainType) = "mask_api_key_${brain.id}"

        /**
         * Shows ONLY the last 3 characters (e.g. ...DKQ) to protect keys in UI.
         */
        fun maskApiKey(rawKey: String): String {
            val trimmed = rawKey.trim()
            if (trimmed.isEmpty()) return ""
            return if (trimmed.length <= 3) {
                "..."
            } else {
                "...${trimmed.takeLast(3)}"
            }
        }
    }
}
