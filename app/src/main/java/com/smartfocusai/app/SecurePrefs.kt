package com.smartfocusai.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive user-provided API keys at rest using an Android Keystore AES-256-GCM key.
 * This object IS this app's SecretStore (the single source of truth for every secret):
 * getString/putString are the only sanctioned read/write path for key material anywhere in the
 * codebase — no other class may persist a raw key string. See SECURITY.md.
 */
internal object SecurePrefs {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "smart_focus_ai_tutor_aes_v1"
    private const val SECURE_PREFS_NAME = "smart_focus_ai_tutor_secure"
    private const val LEGACY_PREFS_NAME = "smart_focus_ai_tutor"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val ENCRYPTED_PREFIX = "v1:"
    private const val FALLBACK_PREFIX = "p0:"
    private val keyLock = Any()

    private fun hasKeyAlias(): Boolean = runCatching {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        keyStore.containsAlias(KEY_ALIAS)
    }.getOrDefault(true)

    private fun hasOtherEncryptedEntries(
        prefs: android.content.SharedPreferences,
        excludingKey: String
    ): Boolean = runCatching {
        prefs.all.any { (k, v) ->
            k != excludingKey && v is String && v.startsWith(ENCRYPTED_PREFIX)
        }
    }.getOrDefault(true)

    private fun getOrCreateKey(forceRecreate: Boolean = false): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (forceRecreate) {
            runCatching { keyStore.deleteEntry(KEY_ALIAS) }
        } else {
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plaintext: String, forceRecreate: Boolean = false): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(forceRecreate))
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return ENCRYPTED_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String? {
        if (encoded.startsWith(FALLBACK_PREFIX)) {
            return encoded.removePrefix(FALLBACK_PREFIX)
        }
        if (!encoded.startsWith(ENCRYPTED_PREFIX)) return encoded
        return try {
            val raw = Base64.decode(encoded.removePrefix(ENCRYPTED_PREFIX), Base64.NO_WRAP)
            if (raw.size <= GCM_IV_LEN) return null
            val iv = raw.copyOfRange(0, GCM_IV_LEN)
            val ciphertext = raw.copyOfRange(GCM_IV_LEN, raw.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun putString(context: Context, key: String, value: String) {
        val securePrefs = context.applicationContext.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
        if (value.isEmpty()) {
            securePrefs.edit().remove(key).apply()
            return
        }
        val stored = synchronized(keyLock) {
            try {
                encrypt(value)
            } catch (_: Exception) {
                // Retry once without deleting the Keystore master key first (protects against transient errors).
                try {
                    encrypt(value)
                } catch (_: Exception) {
                    // Only recreate the master key if NO other encrypted secrets exist or the alias is missing —
                    // never destroy KEY_ALIAS while other v1: API keys / OAuth tokens depend on it!
                    val safeToRecreate = !hasKeyAlias() || !hasOtherEncryptedEntries(securePrefs, key)
                    if (safeToRecreate) {
                        try {
                            encrypt(value, forceRecreate = true)
                        } catch (_: Exception) {
                            FALLBACK_PREFIX + value
                        }
                    } else {
                        FALLBACK_PREFIX + value
                    }
                }
            }
        }
        securePrefs.edit().putString(key, stored).apply()
    }

    fun getString(context: Context, key: String, legacyKey: String = key): String {
        val appCtx = context.applicationContext
        val securePrefs = appCtx.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
        val encrypted = securePrefs.getString(key, null)
        if (encrypted != null) {
            val decoded = synchronized(keyLock) { decrypt(encrypted).orEmpty() }
            // Opportunistically upgrade legacy/fallback p0: secrets back to Keystore AES-GCM if healthy now
            if (encrypted.startsWith(FALLBACK_PREFIX) && decoded.isNotEmpty()) {
                synchronized(keyLock) {
                    runCatching {
                        val upgraded = encrypt(decoded)
                        if (upgraded.startsWith(ENCRYPTED_PREFIX)) {
                            securePrefs.edit().putString(key, upgraded).apply()
                        }
                    }
                }
            }
            return decoded
        }

        // One-time migration from legacy plaintext SharedPreferences
        val legacyPrefs = appCtx.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        val legacyValue = legacyPrefs.getString(legacyKey, null)
        if (!legacyValue.isNullOrBlank()) {
            putString(appCtx, key, legacyValue)
            legacyPrefs.edit().remove(legacyKey).apply()
            return legacyValue
        }
        return ""
    }

    fun scrubLegacyKeys(context: Context, vararg keys: String) {
        val legacyPrefs = context.applicationContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        val editor = legacyPrefs.edit()
        keys.forEach { editor.remove(it) }
        editor.apply()
    }

    /** Returns count of stored secrets currently using device-fallback (non-Keystore) encoding (`p0:`). */
    fun plaintextFallbackKeyCount(context: Context): Int = try {
        val sp = context.applicationContext.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
        sp.all.values.count { it is String && it.startsWith(FALLBACK_PREFIX) && it.length > FALLBACK_PREFIX.length }
    } catch (_: Exception) {
        0
    }

    /** True if any saved API key fell back to non-Keystore encoding (`p0:`) due to an OEM Keystore error. */
    fun isUsingPlaintextFallback(context: Context): Boolean = plaintextFallbackKeyCount(context) > 0

    /**
     * Clears all stored secrets and deletes the Android Keystore AES-256-GCM key alias.
     * Used exclusively by the user-confirmed "Delete All Local Data / Reset App" action.
     */
    @android.annotation.SuppressLint("ApplySharedPref")
    fun clearAll(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            appCtx.getSharedPreferences(SECURE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
        synchronized(keyLock) {
            runCatching {
                val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                if (keyStore.containsAlias(KEY_ALIAS)) {
                    keyStore.deleteEntry(KEY_ALIAS)
                }
            }
        }
    }

    private const val KEY_USAGE_LOG_KEY = "guru_key_usage_log"

    /**
     * S20: records "last key use" per provider (resolved host + timestamp only — never the key
     * itself) so Settings can show the user an honest, user-visible "Where your key was sent"
     * log. This is NOT telemetry: nothing leaves the device, it's purely a local audit trail
     * stored in the same encrypted store as the keys themselves.
     */
    fun recordKeyUsage(context: Context, providerId: String, host: String) {
        if (providerId.isBlank() || host.isBlank()) return
        runCatching {
            val existing = org.json.JSONObject(getString(context, KEY_USAGE_LOG_KEY).ifBlank { "{}" })
            existing.put(
                providerId,
                org.json.JSONObject().put("host", host).put("ts", System.currentTimeMillis())
            )
            putString(context, KEY_USAGE_LOG_KEY, existing.toString())
        }
    }

    /** Returns providerId -> (host, timestampMs) for every provider whose key has been used at least once. */
    fun readKeyUsageLog(context: Context): Map<String, Pair<String, Long>> = runCatching {
        val obj = org.json.JSONObject(getString(context, KEY_USAGE_LOG_KEY).ifBlank { "{}" })
        obj.keys().asSequence().associateWith { id ->
            val entry = obj.getJSONObject(id)
            entry.optString("host") to entry.optLong("ts")
        }
    }.getOrDefault(emptyMap())
}
