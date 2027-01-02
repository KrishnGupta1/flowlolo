// SPDX-License-Identifier: GPL-3.0-only
package com.flowlolo.keyboard.keyboard.emoji

import androidx.core.content.edit
import com.flowlolo.keyboard.flowlolo.FlowLoLoPrefs
import com.flowlolo.keyboard.latin.common.StringUtils
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.prefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class TimedRecentEmoji(
    val glyph: String,
    val tsMs: Long
)

// manages recently used emojis with automatic retention expiration (default 24h, cap 32 items)
object RecentEmojis {
    private const val MAX_COUNT = 32 // v2.6.1 cap for clean auto-expiring recents
    private const val MAX_STICKER_RECENTS = 16
    private const val DEFAULT_RETENTION_HOURS = 24
    private const val PREF_RECENT_STICKERS = "recent_stickers_timed"
    private const val HOUR_MS = 3_600_000L
    private val VALID_RETENTION_HOURS = setOf(6, 24, 168)

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private fun prefs() = Settings.getCurrentContext().prefs()

    private fun currentRetentionHours(): Int {
        val raw = runCatching { FlowLoLoPrefs.snapshot.value.recentEmojiRetentionHours }
            .getOrDefault(DEFAULT_RETENTION_HOURS)
        return if (raw in VALID_RETENTION_HOURS) raw else DEFAULT_RETENTION_HOURS
    }

    private fun writeTimedEntries(entries: List<TimedRecentEmoji>) {
        prefs().edit {
            putString(Settings.PREF_RECENT_EMOJIS, json.encodeToString(entries.take(MAX_COUNT)))
        }
    }

    private fun readTimedEntries(nowMs: Long): Pair<MutableList<TimedRecentEmoji>, Boolean> {
        val pref = prefs().getString(Settings.PREF_RECENT_EMOJIS, Defaults.PREF_RECENT_EMOJIS)
        if (pref.isNullOrEmpty()) return mutableListOf<TimedRecentEmoji>() to false

        runCatching { json.decodeFromString<List<TimedRecentEmoji>>(pref) }.getOrNull()?.let { parsed ->
            return parsed.toMutableList() to false
        }

        // Seamless migration from legacy List<String> format -> timestamped entries at nowMs
        val legacy = runCatching { json.decodeFromString<List<String>>(pref) }.getOrNull()
        if (legacy != null) {
            val migrated = legacy
                .filter { it.isNotEmpty() }
                .distinct()
                .take(MAX_COUNT)
                .mapIndexed { idx, glyph -> TimedRecentEmoji(glyph, nowMs - idx) }
                .toMutableList()
            return migrated to true
        }

        return mutableListOf<TimedRecentEmoji>() to true
    }

    private fun pruneList(
        entries: List<TimedRecentEmoji>,
        retentionHours: Int,
        nowMs: Long,
        maxCount: Int = MAX_COUNT
    ): Pair<MutableList<TimedRecentEmoji>, Boolean> {
        val effectiveHours = retentionHours.coerceAtLeast(0).toLong()
        val cutoffMs = nowMs - effectiveHours * HOUR_MS
        val seen = HashSet<String>()
        val kept = mutableListOf<TimedRecentEmoji>()
        val ordered = entries
            .filter { it.glyph.isNotEmpty() }
            .sortedByDescending { it.tsMs }
        for (item in ordered) {
            if (item.tsMs < cutoffMs) continue
            if (seen.add(item.glyph)) {
                kept += item
                if (kept.size >= maxCount) break
            }
        }
        val changed = kept.size != entries.size || kept.indices.any { kept[it] != entries[it] }
        return kept to changed
    }

    fun set(emojis: List<String>) {
        synchronized(lock) {
            val nowMs = System.currentTimeMillis()
            val timed = emojis
                .filter { it.isNotEmpty() }
                .distinct()
                .take(MAX_COUNT)
                .mapIndexed { idx, glyph -> TimedRecentEmoji(glyph, nowMs - idx) }
            writeTimedEntries(timed)
        }
    }

    @JvmStatic
    fun setTimed(entries: List<TimedRecentEmoji>) {
        synchronized(lock) {
            val cleaned = entries
                .filter { it.glyph.isNotEmpty() }
                .sortedByDescending { it.tsMs }
                .distinctBy { it.glyph }
                .take(MAX_COUNT)
            writeTimedEntries(cleaned)
        }
    }

    @JvmStatic
    fun add(emoji: String) {
        if (emoji.isEmpty()) return
        synchronized(lock) {
            val nowMs = System.currentTimeMillis()
            val (entries, _) = readTimedEntries(nowMs)
            val (pruned, _) = pruneList(entries, currentRetentionHours(), nowMs)
            pruned.removeAll { it.glyph == emoji }
            pruned.add(0, TimedRecentEmoji(emoji, nowMs))
            writeTimedEntries(pruned.take(MAX_COUNT))
        }
    }

    @JvmStatic
    fun addCodepoint(emoji: Int) {
        if (emoji > 0) add(StringUtils.newSingleCodePointString(emoji))
    }

    @JvmStatic
    fun remove(emoji: String) {
        if (emoji.isEmpty()) return
        synchronized(lock) {
            val nowMs = System.currentTimeMillis()
            val (entries, migrated) = readTimedEntries(nowMs)
            val (pruned, pruneChanged) = pruneList(entries, currentRetentionHours(), nowMs)
            val removed = pruned.removeAll { it.glyph == emoji }
            if (removed || migrated || pruneChanged) {
                writeTimedEntries(pruned)
            }
        }
    }

    @JvmStatic
    fun removeCodepoint(emoji: Int) {
        if (emoji > 0) remove(StringUtils.newSingleCodePointString(emoji))
    }

    @JvmStatic
    fun clear() {
        synchronized(lock) {
            writeTimedEntries(emptyList())
            prefs().edit { remove(PREF_RECENT_STICKERS) }
        }
    }

    @JvmStatic
    fun pruneExpired(retentionHours: Int = currentRetentionHours()): Int {
        synchronized(lock) {
            val nowMs = System.currentTimeMillis()
            val (entries, migrated) = readTimedEntries(nowMs)
            val (pruned, pruneChanged) = pruneList(entries, retentionHours, nowMs)
            val removed = (entries.size - pruned.size).coerceAtLeast(0)
            if (migrated || pruneChanged) {
                writeTimedEntries(pruned)
            }
            return removed
        }
    }

    @JvmStatic
    fun pruneAndGet(retentionHours: Int): MutableList<String> {
        synchronized(lock) {
            val nowMs = System.currentTimeMillis()
            val (entries, migrated) = readTimedEntries(nowMs)
            val (pruned, pruneChanged) = pruneList(entries, retentionHours, nowMs)
            if (migrated || pruneChanged) {
                writeTimedEntries(pruned)
            }
            return pruned.mapTo(mutableListOf()) { it.glyph }
        }
    }

    @JvmStatic
    fun get(): MutableList<String> = pruneAndGet(currentRetentionHours())

    @JvmStatic
    fun addRecentSticker(stickerId: String) {
        if (stickerId.isBlank()) return
        synchronized(lock) {
            val nowMs = System.currentTimeMillis()
            val raw = prefs().getString(PREF_RECENT_STICKERS, null)
            val current = raw?.let {
                runCatching { json.decodeFromString<List<TimedRecentEmoji>>(it) }.getOrNull()
            }.orEmpty()
            val (pruned, _) = pruneList(current, currentRetentionHours(), nowMs, MAX_STICKER_RECENTS)
            pruned.removeAll { it.glyph == stickerId }
            pruned.add(0, TimedRecentEmoji(stickerId, nowMs))
            prefs().edit {
                putString(PREF_RECENT_STICKERS, json.encodeToString(pruned.take(MAX_STICKER_RECENTS)))
            }
        }
    }

    @JvmStatic
    fun getRecentStickers(retentionHours: Int = currentRetentionHours()): List<String> {
        synchronized(lock) {
            val nowMs = System.currentTimeMillis()
            val raw = prefs().getString(PREF_RECENT_STICKERS, null) ?: return emptyList()
            val current = runCatching { json.decodeFromString<List<TimedRecentEmoji>>(raw) }.getOrNull()
                ?: return emptyList()
            val (pruned, changed) = pruneList(current, retentionHours, nowMs, MAX_STICKER_RECENTS)
            if (changed) {
                prefs().edit {
                    putString(PREF_RECENT_STICKERS, json.encodeToString(pruned))
                }
            }
            return pruned.map { it.glyph }
        }
    }
}
