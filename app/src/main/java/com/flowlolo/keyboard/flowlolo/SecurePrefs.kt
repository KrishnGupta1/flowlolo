@file:Suppress("DEPRECATION")

package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.content.SharedPreferences
import androidx.core.os.UserManagerCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URI
import java.util.UUID

@Serializable
data class SavedCustomPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val apiKey: String = "",
    val model: String = "",
    val headerLine: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Hardware-backed API key & provider secret storage using EncryptedSharedPreferences (AES-256).
 * Strictly operates in Credential-Encrypted (CE) storage after device unlock (never DE storage).
 * Automatically migrates & wipes any legacy plaintext entries from prior prototype versions.
 * Never logs keys, tokens, or prompts.
 */
class SecurePrefs private constructor(
    context: Context,
    private val prefsOverride: SharedPreferences?
) {
    constructor(context: Context) : this(context, null)

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val presetLock = Any()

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

            val created = prefsOverride ?: createOrRecoverEncryptedPrefs(appContext) ?: return null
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

    fun putProviderName(provider: String, name: String) {
        val clean = name.trim()
        val p = getEncryptedPrefs() ?: return
        if (clean.isEmpty()) {
            p.edit().remove("name_$provider").apply()
        } else {
            p.edit().putString("name_$provider", clean).apply()
        }
    }

    fun getProviderName(provider: String): String? =
        getEncryptedPrefs()?.getString("name_$provider", null)?.takeIf { it.isNotBlank() }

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

    fun listCustomEndpointPresets(): List<SavedCustomPreset> {
        val p = getEncryptedPrefs() ?: return emptyList()
        synchronized(presetLock) {
            val raw = p.getString(CUSTOM_PRESETS_KEY, null) ?: return emptyList()
            return runCatching { json.decodeFromString<List<SavedCustomPreset>>(raw) }
                .getOrDefault(emptyList())
        }
    }

    fun saveCustomEndpointPreset(
        name: String,
        baseUrl: String,
        apiKey: String = "",
        model: String = "",
        headerLine: String = "",
        id: String? = null
    ): SavedCustomPreset? {
        val cleanUrl = baseUrl.trim()
        if (cleanUrl.isEmpty()) return null
        val cleanName = name.trim().ifBlank {
            runCatching { URI(cleanUrl).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Custom API"
        }
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim()
        val cleanHeader = headerLine.trim()
        val p = getEncryptedPrefs() ?: return null

        val saved = synchronized(presetLock) {
            val current = p.getString(CUSTOM_PRESETS_KEY, null)
                ?.let { raw -> runCatching { json.decodeFromString<List<SavedCustomPreset>>(raw) }.getOrDefault(emptyList()) }
                .orEmpty()
                .toMutableList()
            val matchIndex = when {
                !id.isNullOrBlank() -> current.indexOfFirst { it.id == id }
                else -> current.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
            }
            val entry = SavedCustomPreset(
                id = if (matchIndex >= 0) current[matchIndex].id else (id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()),
                name = cleanName,
                baseUrl = cleanUrl,
                apiKey = cleanKey,
                model = cleanModel,
                headerLine = cleanHeader,
                updatedAtMs = System.currentTimeMillis()
            )
            if (matchIndex >= 0) {
                current[matchIndex] = entry
            } else {
                current.add(0, entry)
            }
            p.edit().putString(CUSTOM_PRESETS_KEY, json.encodeToString(current)).apply()
            entry
        }

        syncActiveCustomProviders(
            name = saved.name,
            baseUrl = saved.baseUrl,
            apiKey = saved.apiKey,
            model = saved.model,
            headerLine = saved.headerLine
        )
        return saved
    }

    fun applyCustomEndpointPreset(preset: SavedCustomPreset) {
        syncActiveCustomProviders(
            name = preset.name,
            baseUrl = preset.baseUrl,
            apiKey = preset.apiKey,
            model = preset.model,
            headerLine = preset.headerLine
        )
    }

    fun deleteCustomEndpointPreset(id: String): Boolean {
        val p = getEncryptedPrefs() ?: return false
        synchronized(presetLock) {
            val current = p.getString(CUSTOM_PRESETS_KEY, null)
                ?.let { raw -> runCatching { json.decodeFromString<List<SavedCustomPreset>>(raw) }.getOrDefault(emptyList()) }
                .orEmpty()
            val updated = current.filterNot { it.id == id }
            if (updated.size == current.size) return false
            p.edit().apply {
                if (updated.isEmpty()) remove(CUSTOM_PRESETS_KEY)
                else putString(CUSTOM_PRESETS_KEY, json.encodeToString(updated))
            }.apply()
            return true
        }
    }

    fun syncActiveCustomProviders(
        name: String,
        baseUrl: String,
        apiKey: String,
        model: String,
        headerLine: String
    ) {
        putProviderName(PROVIDER_CUSTOM_LLM, name)
        putProviderName(PROVIDER_CUSTOM_STT, name)
        putEndpoint(PROVIDER_CUSTOM_LLM, baseUrl)
        putEndpoint(PROVIDER_CUSTOM_STT, baseUrl)
        putApiKey(PROVIDER_CUSTOM_LLM, apiKey)
        putApiKey(PROVIDER_CUSTOM_STT, apiKey)
        putModel(PROVIDER_CUSTOM_LLM, model)
        putModel(PROVIDER_CUSTOM_STT, model)
        putCustomHeader(PROVIDER_CUSTOM_LLM, headerLine)
        putCustomHeader(PROVIDER_CUSTOM_STT, headerLine)
    }

    fun isBiometricProtected(): Boolean =
        getEncryptedPrefs()?.getBoolean("biometric_lock_keys", false) ?: false

    fun setBiometricProtected(enabled: Boolean) {
        getEncryptedPrefs()?.edit()?.putBoolean("biometric_lock_keys", enabled)?.apply()
    }

    fun clearAll() {
        synchronized(presetLock) {
            getEncryptedPrefs()?.edit()?.clear()?.apply()
        }
        runCatching { appContext.deleteSharedPreferences(LEGACY_PLAIN_PREFS) }
    }

    companion object {
        private const val ENCRYPTED_PREFS_NAME = "flowlolo_secure_v2"
        private const val LEGACY_PLAIN_PREFS = "flowlolo_secure"
        private const val CUSTOM_PRESETS_KEY = "custom_endpoint_presets_json"

        const val PROVIDER_GROQ = "groq"
        const val PROVIDER_OPENROUTER = "openrouter"
        const val PROVIDER_GEMINI = "gemini"
        const val PROVIDER_CUSTOM_STT = "custom_stt"
        const val PROVIDER_CUSTOM_LLM = "custom_llm"
        const val PROVIDER_CUSTOM_TTS = "custom_tts"

        @androidx.annotation.VisibleForTesting
        internal fun createForTest(context: Context, prefs: SharedPreferences): SecurePrefs =
            SecurePrefs(context, prefs)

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
