package com.flowlolo.keyboard.flowlolo

import android.content.Context
import androidx.core.os.UserManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class RunLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val mode: String,
    val targetPackage: String = "",
    val sttEngine: String = "",
    val llmEngine: String = "",
    val spokenPreview: String = "",
    val finalOutput: String = "",
    val latencyMs: Long = 0L,
    val wordCount: Int = 0
)

data class DictationStats(
    val totalDictations: Int = 0,
    val totalWords: Int = 0,
    val avgLatencyMs: Long = 0L,
    val estimatedMinutesSaved: Int = 0
)

/**
 * Local-only dictation & AI run log (never sent anywhere; disabled automatically in passwords/incognito).
 */
class RunLogRepository(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val lock = Any()

    private val _entries = MutableStateFlow<List<RunLogEntry>>(emptyList())
    val entries: StateFlow<List<RunLogEntry>> = _entries.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        if (!UserManagerCompat.isUserUnlocked(appContext)) return
        synchronized(lock) {
            val file = storageFile() ?: return
            if (!file.exists()) {
                _entries.value = emptyList()
                return
            }
            val parsed = runCatching {
                json.decodeFromString<List<RunLogEntry>>(file.readText())
            }.getOrDefault(emptyList())
            _entries.value = parsed
        }
    }

    fun record(entry: RunLogEntry) {
        if (!UserManagerCompat.isUserUnlocked(appContext)) return
        if (!FlowLoLoPrefs.snapshot.value.saveRunHistory) return
        synchronized(lock) {
            val updated = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
            _entries.value = updated
            storageFile()?.writeText(json.encodeToString(updated))
        }
    }

    fun deleteById(id: String) {
        if (!UserManagerCompat.isUserUnlocked(appContext)) return
        if (id.isBlank()) return
        synchronized(lock) {
            val current = _entries.value
            val updated = current.filterNot { it.id == id }
            if (updated.size == current.size) return
            _entries.value = updated
            val file = storageFile() ?: return
            if (updated.isEmpty()) {
                runCatching { file.delete() }
            } else {
                runCatching { file.writeText(json.encodeToString(updated)) }
            }
        }
    }

    fun clearAll() {
        if (!UserManagerCompat.isUserUnlocked(appContext)) return
        synchronized(lock) {
            _entries.value = emptyList()
            storageFile()?.delete()
        }
    }

    fun computeStats(list: List<RunLogEntry> = _entries.value): DictationStats {
        if (list.isEmpty()) return DictationStats()
        val totalWords = list.sumOf { it.wordCount }
        val avgLat = list.map { it.latencyMs }.filter { it > 0L }.average().let {
            if (it.isNaN()) 0L else it.toLong()
        }
        // Avg typing ~35 WPM vs speaking ~130 WPM => ~1.5 min saved per 100 words
        val minutesSaved = ((totalWords * 1.5) / 100.0).toInt().coerceAtLeast(if (totalWords > 0) 1 else 0)
        return DictationStats(
            totalDictations = list.size,
            totalWords = totalWords,
            avgLatencyMs = avgLat,
            estimatedMinutesSaved = minutesSaved
        )
    }

    private fun storageFile(): File? {
        if (!UserManagerCompat.isUserUnlocked(appContext)) return null
        return File(appContext.filesDir, FILE_NAME)
    }

    companion object {
        private const val FILE_NAME = "flowlolo_run_log.json"
        private const val MAX_ENTRIES = 120
    }
}
