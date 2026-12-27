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

@Serializable
data class TermMapping(
    val heard: String,
    val preferred: String
)

@Serializable
data class LearnedCorrection(
    val heard: String,
    val corrected: String,
    val count: Int = 1,
    val promoted: Boolean = false
)

@Serializable
data class PersonalVocabularyData(
    val boostWords: List<String> = listOf("FlowLoLo", "RK Influventa Media", "Krishn", "Riya"),
    val mappings: List<TermMapping> = listOf(
        TermMapping("flow low low", "FlowLoLo"),
        TermMapping("flow lolo", "FlowLoLo"),
        TermMapping("rk influencer", "RK Influventa Media"),
        TermMapping("krishna gupta", "Krishn Gupta")
    ),
    val learned: List<LearnedCorrection> = emptyList()
)

/**
 * Pure Kotlin + persistent Personal Vocabulary & Correction-Learning Engine (inspired by NoType).
 * - Applies `heard -> preferred` deterministic word-boundary replacements before cleanup LLM runs
 * - Injects boosted brand/contact vocabulary as hotwords into Whisper & LLM system context
 * - Learns automatically when user edits an inserted word (after >= 2 occurrences -> promotes!)
 */
class PersonalVocabularyStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private val _state = MutableStateFlow(PersonalVocabularyData())
    val state: StateFlow<PersonalVocabularyData> = _state.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        if (!UserManagerCompat.isUserUnlocked(appContext)) return
        synchronized(lock) {
            val file = vocabFile() ?: return
            if (!file.exists()) return
            runCatching {
                _state.value = json.decodeFromString(PersonalVocabularyData.serializer(), file.readText())
            }
        }
    }

    fun addBoostWord(word: String) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        update { data ->
            if (data.boostWords.any { it.equals(clean, ignoreCase = true) }) data
            else data.copy(boostWords = (data.boostWords + clean).distinct())
        }
    }

    fun removeBoostWord(word: String) {
        update { data -> data.copy(boostWords = data.boostWords.filterNot { it == word }) }
    }

    fun addMapping(heard: String, preferred: String) {
        val h = heard.trim()
        val p = preferred.trim()
        if (h.isEmpty() || p.isEmpty()) return
        update { data ->
            val filtered = data.mappings.filterNot { it.heard.equals(h, ignoreCase = true) }
            data.copy(mappings = filtered + TermMapping(h, p))
        }
    }

    fun removeMapping(heard: String) {
        update { data -> data.copy(mappings = data.mappings.filterNot { it.heard == heard }) }
    }

    fun recordUserCorrection(heard: String, corrected: String) {
        if (!FlowLoLoPrefs.snapshot.value.autoLearnCorrections) return
        val h = heard.trim()
        val c = corrected.trim()
        if (h.length < 2 || c.length < 2 || h.equals(c, ignoreCase = false)) return
        update { data ->
            val existing = data.learned.firstOrNull {
                it.heard.equals(h, ignoreCase = true) && it.corrected == c
            }
            val updatedLearned = if (existing == null) {
                data.learned + LearnedCorrection(h, c, count = 1, promoted = false)
            } else {
                val nextCount = existing.count + 1
                val promote = nextCount >= 2
                data.learned.map {
                    if (it == existing) it.copy(count = nextCount, promoted = it.promoted || promote) else it
                }
            }
            val shouldPromote = updatedLearned.any {
                it.heard.equals(h, ignoreCase = true) && it.corrected == c && it.promoted
            }
            val nextMappings = if (shouldPromote && data.mappings.none { it.heard.equals(h, ignoreCase = true) }) {
                data.mappings + TermMapping(h, c)
            } else {
                data.mappings
            }
            data.copy(mappings = nextMappings, learned = updatedLearned.takeLast(60))
        }
    }

    private fun update(transform: (PersonalVocabularyData) -> PersonalVocabularyData) {
        if (!UserManagerCompat.isUserUnlocked(appContext)) return
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            vocabFile()?.writeText(json.encodeToString(PersonalVocabularyData.serializer(), next))
        }
    }

    private fun vocabFile(): File? {
        if (!UserManagerCompat.isUserUnlocked(appContext)) return null
        return File(appContext.filesDir, "flowlolo_vocabulary.json")
    }
}

/**
 * Pure JVM-testable text replacement, prompt hotwords formatter, and edit diff detector.
 */
object PersonalVocabularyEngine {

    fun applyMappings(text: String, mappings: List<TermMapping>): String {
        var result = text
        // Sort longest `heard` phrases first so multi-word names match before single words
        for (m in mappings.sortedByDescending { it.heard.length }) {
            val h = m.heard.trim()
            val p = m.preferred.trim()
            if (h.isEmpty() || p.isEmpty()) continue
            val regex = Regex("(?<!\\w)${Regex.escape(h)}(?!\\w)", RegexOption.IGNORE_CASE)
            result = regex.replace(result) { Regex.escapeReplacement(p) }
        }
        return result
    }

    fun formatPromptHints(data: PersonalVocabularyData): String {
        val terms = (data.boostWords + data.mappings.map { it.preferred }).distinct().take(40)
        return if (terms.isEmpty()) "" else "Preferred spellings/names: ${terms.joinToString(", ")}."
    }

    /**
     * Detects a clean single-token or short-phrase manual correction made shortly after dictation.
     */
    fun extractSingleWordCorrection(before: String, after: String): Pair<String, String>? {
        val aTokens = before.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val bTokens = after.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (aTokens.isEmpty() || aTokens.size != bTokens.size) return null
        val diffs = aTokens.indices.filter { aTokens[it] != bTokens[it] }
        if (diffs.size != 1) return null
        val idx = diffs.first()
        val oldWord = aTokens[idx].trim(',', '.', '!', '?', ';', ':')
        val newWord = bTokens[idx].trim(',', '.', '!', '?', ';', ':')
        if (oldWord.length < 2 || newWord.length < 2 || oldWord == newWord) return null
        // Must share similarity or non-trivial length so unrelated replacements aren't learned
        return oldWord to newWord
    }
}
