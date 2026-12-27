@file:Suppress("DEPRECATION")

package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.content.SharedPreferences
import androidx.core.os.UserManagerCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Hardware-backed API key & provider secret storage using EncryptedSharedPreferences (AES-256).
 * Strictly operates in Credential-Encrypted (CE) storage after device unlock (never DE storage).
 * Automatically migrates & wipes any legacy plaintext entries from prior prototype versions.
 * Never logs keys, tokens, or prompts.
 */
class SecurePrefs(context: Context) {

    private val appContext = context.applicationContext
    @Volatile
    private var cachedEncryptedPrefs: SharedPreferences? = null

    val isUnlocked: Boolean
        get() = UserManagerCompat.isUserUnlocked(appContext)

    private fun getEncryptedPrefs(): SharedPreferences? {
        if (!isUnlocked) return null
        cachedEncryptedPrefs?.let { return it }

        synchronized(this) {
            cachedEncryptedPrefs?.let { return it }
            if (!isUnlocked) return null

            val created = createOrRecoverEncryptedPrefs(appContext) ?: return null
            migrateLegacyPlaintextIfNeeded(appContext, created)
            cachedEncryptedPrefs = created
            return created
        }
    }

    fun putApiKey(provider: String, key: String) {
        val clean = key.trim()
        val p = getEncryptedPrefs() ?: return
        if (clean.isEmpty()) {
            p.edit().remove("key_$provider").apply()
        } else {
            p.edit().putString("key_$provider", clean).apply()
        }
    }

    fun getApiKey(provider: String): String? =
        getEncryptedPrefs()?.getString("key_$provider", null)?.takeIf { it.isNotBlank() }

    fun hasApiKey(provider: String): Boolean = !getApiKey(provider).isNullOrBlank()

    fun removeApiKey(provider: String) {
        getEncryptedPrefs()?.edit()?.remove("key_$provider")?.apply()
    }

    fun putEndpoint(provider: String, endpoint: String) {
        val clean = endpoint.trim()
        val p = getEncryptedPrefs() ?: return
        if (clean.isEmpty()) {
            p.edit().remove("endpoint_$provider").apply()
        } else {
            p.edit().putString("endpoint_$provider", clean).apply()
        }
    }

    fun getEndpoint(provider: String): String? =
        getEncryptedPrefs()?.getString("endpoint_$provider", null)?.takeIf { it.isNotBlank() }

    fun putModel(provider: String, model: String) {
        val clean = model.trim()
        val p = getEncryptedPrefs() ?: return
        if (clean.isEmpty()) {
            p.edit().remove("model_$provider").apply()
        } else {
            p.edit().putString("model_$provider", clean).apply()
        }
    }

    fun getModel(provider: String): String? =
        getEncryptedPrefs()?.getString("model_$provider", null)?.takeIf { it.isNotBlank() }

    fun putCustomHeader(provider: String, headerLine: String) {
        val clean = headerLine.trim()
        val p = getEncryptedPrefs() ?: return
        if (clean.isEmpty()) {
            p.edit().remove("header_$provider").apply()
        } else {
            p.edit().putString("header_$provider", clean).apply()
        }
    }

    fun getCustomHeader(provider: String): String? =
        getEncryptedPrefs()?.getString("header_$provider", null)?.takeIf { it.isNotBlank() }

    fun isBiometricProtected(): Boolean =
        getEncryptedPrefs()?.getBoolean("biometric_lock_keys", false) ?: false

    fun setBiometricProtected(enabled: Boolean) {
        getEncryptedPrefs()?.edit()?.putBoolean("biometric_lock_keys", enabled)?.apply()
    }

    fun clearAll() {
        getEncryptedPrefs()?.edit()?.clear()?.apply()
        runCatching { appContext.deleteSharedPreferences(LEGACY_PLAIN_PREFS) }
    }

    companion object {
        private const val ENCRYPTED_PREFS_NAME = "flowlolo_secure_v2"
        private const val LEGACY_PLAIN_PREFS = "flowlolo_secure"

        const val PROVIDER_GROQ = "groq"
        const val PROVIDER_OPENROUTER = "openrouter"
        const val PROVIDER_GEMINI = "gemini"
        const val PROVIDER_CUSTOM_STT = "custom_stt"
        const val PROVIDER_CUSTOM_LLM = "custom_llm"
        const val PROVIDER_CUSTOM_TTS = "custom_tts"

        private fun createOrRecoverEncryptedPrefs(context: Context): SharedPreferences? {
            return runCatching { buildEncryptedPrefs(context) }.getOrElse {
                // Recover cleanly if Android Keystore key was invalidated on OEM restore
                runCatching { context.deleteSharedPreferences(ENCRYPTED_PREFS_NAME) }
                runCatching { buildEncryptedPrefs(context) }.getOrNull()
            }
        }

        private fun buildEncryptedPrefs(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                ENCRYPTED_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }

        private fun migrateLegacyPlaintextIfNeeded(context: Context, encrypted: SharedPreferences) {
            runCatching {
                val legacy = context.getSharedPreferences(LEGACY_PLAIN_PREFS, Context.MODE_PRIVATE)
                val entries = legacy.all
                if (!entries.isNullOrEmpty()) {
                    encrypted.edit().apply {
                        entries.forEach { (k, v) ->
                            if (v is String && v.isNotBlank() && !encrypted.contains(k)) {
                                putString(k, v)
                            }
                        }
                    }.apply()
                    legacy.edit().clear().apply()
                }
                context.deleteSharedPreferences(LEGACY_PLAIN_PREFS)
            }
        }
    }
}
