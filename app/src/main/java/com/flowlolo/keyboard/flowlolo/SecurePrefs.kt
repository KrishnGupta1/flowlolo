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

    // ---- Independent Per-Slot Credential Storage (zero cross-preset overwrite) ----

    fun getApiKeyForSlot(slotId: String): String? =
        getEncryptedPrefs()?.getString("slot_${normalizeSlotId(slotId)}_key", null)?.takeIf { it.isNotBlank() }

    fun putApiKeyForSlot(slotId: String, key: String) {
        val clean = key.trim()
        val p = getEncryptedPrefs() ?: return
        val k = "slot_${normalizeSlotId(slotId)}_key"
        if (clean.isEmpty()) p.edit().remove(k).apply()
        else p.edit().putString(k, clean).apply()
    }

    fun hasApiKeyForSlot(slotId: String): Boolean = !getApiKeyForSlot(slotId).isNullOrBlank()

    fun getEndpointForSlot(slotId: String): String? =
        getEncryptedPrefs()?.getString("slot_${normalizeSlotId(slotId)}_endpoint", null)?.takeIf { it.isNotBlank() }

    fun putEndpointForSlot(slotId: String, url: String) {
        val clean = url.trim()
        val p = getEncryptedPrefs() ?: return
        val k = "slot_${normalizeSlotId(slotId)}_endpoint"
        if (clean.isEmpty()) p.edit().remove(k).apply()
        else p.edit().putString(k, clean).apply()
    }

    fun getModelForSlot(slotId: String): String? =
        getEncryptedPrefs()?.getString("slot_${normalizeSlotId(slotId)}_model", null)?.takeIf { it.isNotBlank() }

    fun putModelForSlot(slotId: String, model: String) {
        val clean = model.trim()
        val p = getEncryptedPrefs() ?: return
        val k = "slot_${normalizeSlotId(slotId)}_model"
        if (clean.isEmpty()) p.edit().remove(k).apply()
        else p.edit().putString(k, clean).apply()
    }

    fun getSttModelForSlot(slotId: String): String? =
        getEncryptedPrefs()?.getString("slot_${normalizeSlotId(slotId)}_stt_model", null)?.takeIf { it.isNotBlank() }

    fun putSttModelForSlot(slotId: String, model: String) {
        val clean = model.trim()
        val p = getEncryptedPrefs() ?: return
        val k = "slot_${normalizeSlotId(slotId)}_stt_model"
        if (clean.isEmpty()) p.edit().remove(k).apply()
        else p.edit().putString(k, clean).apply()
    }

    fun getCustomHeaderForSlot(slotId: String): String? =
        getEncryptedPrefs()?.getString("slot_${normalizeSlotId(slotId)}_header", null)?.takeIf { it.isNotBlank() }

    fun putCustomHeaderForSlot(slotId: String, header: String) {
        val clean = header.trim()
        val p = getEncryptedPrefs() ?: return
        val k = "slot_${normalizeSlotId(slotId)}_header"
        if (clean.isEmpty()) p.edit().remove(k).apply()
        else p.edit().putString(k, clean).apply()
    }

    fun getProviderNameForSlot(slotId: String): String? =
        getEncryptedPrefs()?.getString("slot_${normalizeSlotId(slotId)}_name", null)?.takeIf { it.isNotBlank() }

    fun putProviderNameForSlot(slotId: String, name: String) {
        val clean = name.trim()
        val p = getEncryptedPrefs() ?: return
        val k = "slot_${normalizeSlotId(slotId)}_name"
        if (clean.isEmpty()) p.edit().remove(k).apply()
        else p.edit().putString(k, clean).apply()
    }

    fun clearSlot(slotId: String) {
        val prefix = "slot_${normalizeSlotId(slotId)}_"
        getEncryptedPrefs()?.edit()?.apply {
            remove("${prefix}key")
            remove("${prefix}endpoint")
            remove("${prefix}model")
            remove("${prefix}stt_model")
            remove("${prefix}header")
            remove("${prefix}name")
        }?.apply()
    }

    fun isSlotConfigured(slotId: String): Boolean {
        val normalized = normalizeSlotId(slotId)
        val url = getEndpointForSlot(normalized).orEmpty()
        if (url.isBlank()) return false
        val isLocal = normalized == SLOT_CUSTOM_OLLAMA ||
            url.contains("127.0.0.1") || url.contains("localhost") || url.contains("10.0.2.2")
        return isLocal || hasApiKeyForSlot(normalized)
    }

    // ---- Role-Isolated Custom Slot Assignments (Voice STT vs Text AI LLM) ----

    fun getActiveVoiceCustomSlot(): String =
        getEncryptedPrefs()?.getString(KEY_ACTIVE_VOICE_CUSTOM_SLOT, null)
            ?.takeIf { it.isNotBlank() }
            ?.let(::normalizeSlotId)
            ?: DEFAULT_CUSTOM_SLOT_ID

    fun setActiveVoiceCustomSlot(slotId: String) {
        val normalized = normalizeSlotId(slotId)
        getEncryptedPrefs()?.edit()?.putString(KEY_ACTIVE_VOICE_CUSTOM_SLOT, normalized)?.apply()
        syncRoleMirrorFromSlot(normalized, forVoice = true, forText = false)
    }

    fun getActiveTextCustomSlot(): String =
        getEncryptedPrefs()?.getString(KEY_ACTIVE_TEXT_CUSTOM_SLOT, null)
            ?.takeIf { it.isNotBlank() }
            ?.let(::normalizeSlotId)
            ?: DEFAULT_CUSTOM_SLOT_ID

    fun setActiveTextCustomSlot(slotId: String) {
        val normalized = normalizeSlotId(slotId)
        getEncryptedPrefs()?.edit()?.putString(KEY_ACTIVE_TEXT_CUSTOM_SLOT, normalized)?.apply()
        syncRoleMirrorFromSlot(normalized, forVoice = false, forText = true)
    }

    var activeVoiceCustomSlotId: String
        get() = getActiveVoiceCustomSlot()
        set(value) = setActiveVoiceCustomSlot(value)

    var activeTextCustomSlotId: String
        get() = getActiveTextCustomSlot()
        set(value) = setActiveTextCustomSlot(value)

    fun syncRoleMirrorFromSlot(slotId: String, forVoice: Boolean, forText: Boolean) {
        val normalized = normalizeSlotId(slotId)
        val builtin = AiCatalog.findCustomPresetById(normalized)
        val name = getProviderNameForSlot(normalized) ?: builtin?.name.orEmpty()
        val url = getEndpointForSlot(normalized) ?: builtin?.endpoint.orEmpty()
        val key = getApiKeyForSlot(normalized).orEmpty()
        val llmModel = getModelForSlot(normalized) ?: builtin?.model.orEmpty()
        val sttModel = getSttModelForSlot(normalized)
            ?: builtin?.sttModel?.takeIf { it.isNotBlank() }
            ?: llmModel
        val header = getCustomHeaderForSlot(normalized) ?: builtin?.defaultHeader.orEmpty()

        if (forVoice) {
            putProviderName(PROVIDER_CUSTOM_STT, name)
            putEndpoint(PROVIDER_CUSTOM_STT, url)
            putApiKey(PROVIDER_CUSTOM_STT, key)
            putModel(PROVIDER_CUSTOM_STT, sttModel)
            putCustomHeader(PROVIDER_CUSTOM_STT, header)
        }
        if (forText) {
            putProviderName(PROVIDER_CUSTOM_LLM, name)
            putEndpoint(PROVIDER_CUSTOM_LLM, url)
            putApiKey(PROVIDER_CUSTOM_LLM, key)
            putModel(PROVIDER_CUSTOM_LLM, llmModel)
            putCustomHeader(PROVIDER_CUSTOM_LLM, header)
        }
    }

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

        // Always persist into its own isolated encrypted slot namespace
        putProviderNameForSlot(saved.id, saved.name)
        putEndpointForSlot(saved.id, saved.baseUrl)
        putApiKeyForSlot(saved.id, saved.apiKey)
        putModelForSlot(saved.id, saved.model)
        putCustomHeaderForSlot(saved.id, saved.headerLine)

        syncActiveCustomProviders(
            name = saved.name,
            baseUrl = saved.baseUrl,
            apiKey = saved.apiKey,
            model = saved.model,
            headerLine = saved.headerLine
        )
        return saved
    }

    /**
     * Saves a named user preset strictly into its own encrypted UUID slot without overwriting
     * unrelated built-in slots or currently assigned Voice/Text role mirrors.
     */
    fun saveIsolatedCustomPreset(
        name: String,
        baseUrl: String,
        apiKey: String = "",
        model: String = "",
        sttModel: String = "",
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
        val cleanSttModel = sttModel.trim()
        val cleanHeader = headerLine.trim()
        val p = getEncryptedPrefs() ?: return null

        val saved = synchronized(presetLock) {
            val current = p.getString(CUSTOM_PRESETS_KEY, null)
                ?.let { raw -> runCatching { json.decodeFromString<List<SavedCustomPreset>>(raw) }.getOrDefault(emptyList()) }
                .orEmpty()
                .toMutableList()
            val matchIndex = when {
                !id.isNullOrBlank() && id !in BUILTIN_CUSTOM_SLOT_IDS -> current.indexOfFirst { it.id == id }
                else -> current.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
            }
            val resolvedId = when {
                matchIndex >= 0 -> current[matchIndex].id
                !id.isNullOrBlank() && id !in BUILTIN_CUSTOM_SLOT_IDS -> normalizeSlotId(id)
                else -> "preset_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            }
            val entry = SavedCustomPreset(
                id = resolvedId,
                name = cleanName,
                baseUrl = cleanUrl,
                apiKey = cleanKey,
                model = cleanModel,
                headerLine = cleanHeader,
                updatedAtMs = System.currentTimeMillis()
            )
            if (matchIndex >= 0) current[matchIndex] = entry else current.add(0, entry)
            p.edit().putString(CUSTOM_PRESETS_KEY, json.encodeToString(current)).apply()
            entry
        }

        putProviderNameForSlot(saved.id, saved.name)
        putEndpointForSlot(saved.id, saved.baseUrl)
        putApiKeyForSlot(saved.id, saved.apiKey)
        putModelForSlot(saved.id, saved.model)
        if (cleanSttModel.isNotEmpty()) putSttModelForSlot(saved.id, cleanSttModel)
        putCustomHeaderForSlot(saved.id, saved.headerLine)

        val voiceSlot = getActiveVoiceCustomSlot()
        val textSlot = getActiveTextCustomSlot()
        if (voiceSlot == saved.id || textSlot == saved.id) {
            syncRoleMirrorFromSlot(
                slotId = saved.id,
                forVoice = (voiceSlot == saved.id),
                forText = (textSlot == saved.id)
            )
        }
        return saved
    }

    fun applyCustomEndpointPreset(preset: SavedCustomPreset) {
        putProviderNameForSlot(preset.id, preset.name)
        putEndpointForSlot(preset.id, preset.baseUrl)
        putApiKeyForSlot(preset.id, preset.apiKey)
        putModelForSlot(preset.id, preset.model)
        putCustomHeaderForSlot(preset.id, preset.headerLine)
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
        val removed = synchronized(presetLock) {
            val current = p.getString(CUSTOM_PRESETS_KEY, null)
                ?.let { raw -> runCatching { json.decodeFromString<List<SavedCustomPreset>>(raw) }.getOrDefault(emptyList()) }
                .orEmpty()
            val updated = current.filterNot { it.id == id }
            if (updated.size == current.size) return false
            p.edit().apply {
                if (updated.isEmpty()) remove(CUSTOM_PRESETS_KEY)
                else putString(CUSTOM_PRESETS_KEY, json.encodeToString(updated))
            }.apply()
            true
        }
        if (removed) {
            clearSlot(id)
            if (getActiveVoiceCustomSlot() == normalizeSlotId(id)) {
                setActiveVoiceCustomSlot(DEFAULT_CUSTOM_SLOT_ID)
            }
            if (getActiveTextCustomSlot() == normalizeSlotId(id)) {
                setActiveTextCustomSlot(DEFAULT_CUSTOM_SLOT_ID)
            }
        }
        return removed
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
        private const val KEY_ACTIVE_VOICE_CUSTOM_SLOT = "active_voice_custom_slot_id"
        private const val KEY_ACTIVE_TEXT_CUSTOM_SLOT = "active_text_custom_slot_id"

        const val PROVIDER_GROQ = "groq"
        const val PROVIDER_OPENROUTER = "openrouter"
        const val PROVIDER_GEMINI = "gemini"
        const val PROVIDER_CUSTOM_STT = "custom_stt"
        const val PROVIDER_CUSTOM_LLM = "custom_llm"
        const val PROVIDER_CUSTOM_TTS = "custom_tts"
        const val PROVIDER_KLIPY = "klipy"

        const val SLOT_CUSTOM_GROQ = "custom_groq"
        const val SLOT_CUSTOM_SARVAM = "custom_sarvam"
        const val SLOT_CUSTOM_TOGETHER = "custom_together"
        const val SLOT_CUSTOM_OPENAI = "custom_openai"
        const val SLOT_CUSTOM_OPENROUTER = "custom_openrouter"
        const val SLOT_CUSTOM_OLLAMA = "custom_ollama"
        const val DEFAULT_CUSTOM_SLOT_ID = SLOT_CUSTOM_GROQ

        val BUILTIN_CUSTOM_SLOT_IDS: List<String> = listOf(
            SLOT_CUSTOM_GROQ,
            SLOT_CUSTOM_SARVAM,
            SLOT_CUSTOM_TOGETHER,
            SLOT_CUSTOM_OPENAI,
            SLOT_CUSTOM_OPENROUTER,
            SLOT_CUSTOM_OLLAMA
        )

        private fun normalizeSlotId(slotId: String): String {
            val cleaned = slotId.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "_")
            return cleaned.takeIf { it.isNotBlank() } ?: DEFAULT_CUSTOM_SLOT_ID
        }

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
