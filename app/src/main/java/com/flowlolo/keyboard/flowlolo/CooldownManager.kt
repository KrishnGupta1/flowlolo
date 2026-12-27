package com.flowlolo.keyboard.flowlolo

import java.util.concurrent.ConcurrentHashMap

/**
 * Two-tier rate-limit & capability cooldown tracker (inspired by NoType's CooldownManager).
 * Prevents hammering rate-limited (HTTP 429) models or repeating known HTTP 400 feature rejections.
 */
class CooldownManager(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class CooldownEntry(val untilMs: Long, val consecutiveHits: Int)

    private val cooldowns = ConcurrentHashMap<String, CooldownEntry>()
    private val unsupportedFeatures = ConcurrentHashMap<String, Long>() // featureKey -> expiryMs

    private fun key(provider: String, model: String): String =
        "${provider.trim().lowercase()}:${model.trim().lowercase()}"

    fun isCoolingDown(provider: String, model: String): Boolean {
        val k = key(provider, model)
        val entry = cooldowns[k] ?: return false
        if (clockMs() >= entry.untilMs) {
            return false
        }
        return true
    }

    fun remainingSeconds(provider: String, model: String): Long {
        val k = key(provider, model)
        val entry = cooldowns[k] ?: return 0L
        val diff = entry.untilMs - clockMs()
        return if (diff <= 0L) 0L else (diff + 999L) / 1000L
    }

    fun markRateLimited(provider: String, model: String, retryAfterSeconds: Long? = null): Long {
        val k = key(provider, model)
        val prevHits = cooldowns[k]?.consecutiveHits ?: 0
        val nextHits = (prevHits + 1).coerceAtMost(5)
        val waitSec = retryAfterSeconds?.coerceIn(5L, 300L)
            ?: (30L * (1L shl (nextHits - 1))).coerceAtMost(240L)
        cooldowns[k] = CooldownEntry(
            untilMs = clockMs() + waitSec * 1000L,
            consecutiveHits = nextHits
        )
        return waitSec
    }

    fun markSuccess(provider: String, model: String) {
        cooldowns.remove(key(provider, model))
    }

    fun markUnsupportedFeature(provider: String, model: String, feature: String, ttlDays: Long = 7L) {
        val fk = "${key(provider, model)}#$feature"
        unsupportedFeatures[fk] = clockMs() + ttlDays * 86_400_000L
    }

    fun isUnsupportedFeature(provider: String, model: String, feature: String): Boolean {
        val fk = "${key(provider, model)}#$feature"
        val expiry = unsupportedFeatures[fk] ?: return false
        if (clockMs() >= expiry) {
            unsupportedFeatures.remove(fk)
            return false
        }
        return true
    }

    fun clearAll() {
        cooldowns.clear()
        unsupportedFeatures.clear()
    }
}
