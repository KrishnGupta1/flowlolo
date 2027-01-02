package com.flowlolo.keyboard.flowlolo

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Klipy GIF API v1 client (optional key stored in [SecurePrefs.PROVIDER_KLIPY]) with
 * zero-key fallback, ad filtering, in-memory TTL caching, and strict GIF/WebP header validation.
 * Never logs API keys or full request URLs (Klipy places the key in the URL path).
 */
object KlipyGifClient {

    private const val BASE_URL = "https://api.klipy.com/api/v1"
    private const val CACHE_TTL_MS = 5 * 60 * 1000L
    private const val MAX_CACHE_ENTRIES = 24
    private const val MAX_MEDIA_BYTES = 6L * 1024L * 1024L
    private const val CUSTOMER_ID = "flowlolo"

    private val json = Json { ignoreUnknownKeys = true }

    private data class CacheEntry(
        val items: List<AnimatedGifItem>,
        val savedAtMs: Long
    )

    private val memoryCache = object : LinkedHashMap<String, CacheEntry>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    fun hasKlipyKey(context: Context): Boolean {
        if (FlowLoLoPrefs.snapshot.value.offlineOnly) return false
        return runCatching {
            !SecurePrefs(context.applicationContext).getApiKey(SecurePrefs.PROVIDER_KLIPY).isNullOrBlank()
        }.getOrDefault(false)
    }

    fun clearCache() {
        synchronized(memoryCache) { memoryCache.clear() }
    }

    /**
     * Fetches live GIFs from Klipy when an API key is configured and offline-only mode is off.
     * Returns an empty list gracefully when unconfigured, offline, or on any HTTP/parse failure.
     */
    suspend fun searchOrTrending(
        context: Context,
        query: String,
        category: String = "All",
        limit: Int = 20,
        apiKeyOverride: String? = null
    ): List<AnimatedGifItem> = withContext(Dispatchers.IO) {
        if (FlowLoLoPrefs.snapshot.value.offlineOnly) return@withContext emptyList()
        val apiKey = apiKeyOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: runCatching {
                SecurePrefs(context.applicationContext).getApiKey(SecurePrefs.PROVIDER_KLIPY)?.trim()
            }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: return@withContext emptyList()

        val effectiveQuery = buildEffectiveQuery(query, category)
        val localeTag = currentKlipyLocale()
        val cacheKey = "${effectiveQuery.lowercase(Locale.ROOT)}|$category|$localeTag|$limit"
        val nowMs = System.currentTimeMillis()
        synchronized(memoryCache) {
            val cached = memoryCache[cacheKey]
            if (cached != null && nowMs - cached.savedAtMs < CACHE_TTL_MS) {
                return@withContext cached.items
            }
        }

        val url = buildEndpointUrl(apiKey, effectiveQuery, localeTag, limit.coerceIn(1, 32))
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "FlowLoLo/2.6.1")
            .build()

        val parsed = runCatching {
            SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string() ?: return@use emptyList()
                parseKlipyResponseJson(body, category.ifBlank { "Reactions" })
            }
        }.getOrDefault(emptyList())

        if (parsed.isNotEmpty()) {
            synchronized(memoryCache) {
                memoryCache[cacheKey] = CacheEntry(parsed, nowMs)
            }
        }
        parsed
    }

    internal fun buildEffectiveQuery(query: String, category: String): String {
        val clean = query.trim()
        if (clean.isNotEmpty()) return clean
        return when (category.lowercase(Locale.ROOT)) {
            "reactions" -> "reaction laugh wow"
            "desi" -> "indian desi bollywood"
            "love" -> "love heart cute"
            "celebrate" -> "celebrate party birthday"
            "memes" -> "funny meme"
            "work" -> "office work done boss"
            else -> ""
        }
    }

    private fun buildEndpointUrl(apiKey: String, effectiveQuery: String, localeTag: String, limit: Int): String {
        val encodedKey = URLEncoder.encode(apiKey, StandardCharsets.UTF_8.name())
        val encodedLocale = URLEncoder.encode(localeTag, StandardCharsets.UTF_8.name())
        return if (effectiveQuery.isBlank()) {
            "$BASE_URL/$encodedKey/gifs/trending?page=1&per_page=$limit&customer_id=$CUSTOMER_ID&locale=$encodedLocale&content_filter=medium"
        } else {
            val encodedQ = URLEncoder.encode(effectiveQuery, StandardCharsets.UTF_8.name())
            "$BASE_URL/$encodedKey/gifs/search?q=$encodedQ&page=1&per_page=$limit&customer_id=$CUSTOMER_ID&locale=$encodedLocale&content_filter=medium"
        }
    }

    private fun currentKlipyLocale(): String {
        val loc = Locale.getDefault()
        val lang = loc.language.takeIf { it.length == 2 } ?: "en"
        val country = loc.country.takeIf { it.length == 2 } ?: "IN"
        return "${lang.lowercase(Locale.ROOT)}_${country.uppercase(Locale.ROOT)}"
    }

    /**
     * Parses Klipy API v1 payloads (`data.data[]` with `file.{hd,md,sm,xs}.{gif,webp}.url`)
     * as well as flat `data[]` or Tenor-compatible `results[].media_formats`.
     * Strictly drops ad entries and non-HTTPS URLs.
     */
    fun parseKlipyResponseJson(rawJson: String, fallbackCategory: String = "Reactions"): List<AnimatedGifItem> {
        if (rawJson.isBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return emptyList()
        val itemsArray: JsonArray = when {
            root["data"] is JsonObject && root["data"]?.jsonObject?.get("data") is JsonArray ->
                root["data"]!!.jsonObject["data"]!!.jsonArray
            root["data"] is JsonArray -> root["data"]!!.jsonArray
            root["results"] is JsonArray -> root["results"]!!.jsonArray
            else -> return emptyList()
        }

        val out = ArrayList<AnimatedGifItem>(itemsArray.size)
        val seenUrls = HashSet<String>()
        val seenHexes = HashSet<String>()

        for ((index, elem) in itemsArray.withIndex()) {
            val obj = elem as? JsonObject ?: continue
            val itemType = obj.str("type")?.lowercase(Locale.ROOT).orEmpty()
            // FlowLoLo is strictly zero-ads: drop Klipy ad payloads defensively.
            if (itemType == "ad" || itemType == "ads") continue
            if (obj.str("is_ad")?.equals("true", ignoreCase = true) == true) continue

            val slug = obj.str("slug")?.trim().orEmpty()
            val idStr = obj.str("id")?.trim().orEmpty()
            val title = obj.str("title")?.trim()
                ?.ifBlank { obj.str("content_description")?.trim().orEmpty() }
                ?.ifBlank { slug.replace('-', ' ').replaceFirstChar { it.uppercase() } }
                ?.ifBlank { "GIF" }
                ?.take(40) ?: "GIF"

            val tagsList = (obj["tags"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            val tagsStr = (tagsList + title).joinToString(" ").lowercase(Locale.ROOT)

            var previewUrl: String? = null
            var gifUrl: String? = null
            var webpUrl: String? = null

            val fileObj = obj["file"] as? JsonObject
            if (fileObj != null) {
                gifUrl = firstValidHttpsUrl(
                    extractKlipyVariantUrl(fileObj, "md", "gif"),
                    extractKlipyVariantUrl(fileObj, "sm", "gif"),
                    extractKlipyVariantUrl(fileObj, "hd", "gif"),
                    extractKlipyVariantUrl(fileObj, "xs", "gif")
                )
                previewUrl = firstValidHttpsUrl(
                    extractKlipyVariantUrl(fileObj, "sm", "gif"),
                    extractKlipyVariantUrl(fileObj, "xs", "gif"),
                    extractKlipyVariantUrl(fileObj, "md", "gif"),
                    extractKlipyVariantUrl(fileObj, "sm", "webp"),
                    extractKlipyVariantUrl(fileObj, "md", "webp"),
                    extractKlipyVariantUrl(fileObj, "hd", "gif")
                )
                webpUrl = firstValidHttpsUrl(
                    extractKlipyVariantUrl(fileObj, "md", "webp"),
                    extractKlipyVariantUrl(fileObj, "sm", "webp"),
                    extractKlipyVariantUrl(fileObj, "hd", "webp"),
                    extractKlipyVariantUrl(fileObj, "xs", "webp")
                )
            } else {
                val mediaFormats = obj["media_formats"] as? JsonObject
                if (mediaFormats != null) {
                    gifUrl = firstValidHttpsUrl(
                        extractFormatUrl(mediaFormats, "mediumgif"),
                        extractFormatUrl(mediaFormats, "gif"),
                        extractFormatUrl(mediaFormats, "tinygif"),
                        extractFormatUrl(mediaFormats, "nanogif")
                    )
                    previewUrl = firstValidHttpsUrl(
                        extractFormatUrl(mediaFormats, "tinygif"),
                        extractFormatUrl(mediaFormats, "nanogif"),
                        extractFormatUrl(mediaFormats, "mediumgif"),
                        extractFormatUrl(mediaFormats, "gif")
                    )
                    webpUrl = firstValidHttpsUrl(
                        extractFormatUrl(mediaFormats, "webp"),
                        extractFormatUrl(mediaFormats, "tinywebp")
                    )
                }
            }

            val chosenPrimary = gifUrl ?: webpUrl ?: continue
            if (!seenUrls.add(chosenPrimary)) continue

            val rawKey = (slug.ifBlank { idStr.ifBlank { chosenPrimary.hashCode().toString() } })
                .replace(Regex("[^a-zA-Z0-9_-]"), "_")
                .take(44)
                .ifBlank { "item_$index" }
            var uniqueHex = "klipy_$rawKey"
            if (!seenHexes.add(uniqueHex)) {
                uniqueHex = "klipy_${rawKey}_$index"
                seenHexes.add(uniqueHex)
            }
            out += AnimatedGifItem(
                hexCode = uniqueHex,
                emoji = "🎬",
                title = title,
                tags = tagsStr,
                category = fallbackCategory,
                remoteGifUrl = gifUrl ?: webpUrl,
                remotePreviewUrl = previewUrl ?: chosenPrimary,
                remoteWebpUrl = webpUrl,
                isKlipy = true
            )
        }
        return out
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun extractKlipyVariantUrl(fileObj: JsonObject, sizeKey: String, formatKey: String): String? {
        val sizeObj = fileObj[sizeKey] as? JsonObject ?: return null
        return extractFormatUrl(sizeObj, formatKey)
    }

    private fun extractFormatUrl(container: JsonObject, key: String): String? {
        val entry: JsonElement = container[key] ?: return null
        val obj = entry as? JsonObject ?: return null
        return obj.str("url")
    }

    private fun firstValidHttpsUrl(vararg candidates: String?): String? =
        candidates.firstOrNull { isValidHttpsUrl(it) }?.trim()

    fun isValidHttpsUrl(url: String?): Boolean {
        val clean = url?.trim() ?: return false
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        return runCatching {
            val uri = URI(clean)
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    /**
     * Validates magic bytes for animated media so HTML error pages / truncated blobs never get cached or sent.
     * Supports GIF (`GIF87a` / `GIF89a`) and WebP (`RIFF....WEBP`).
     */
    fun isValidGifOrWebpHeader(header: ByteArray, length: Int = header.size): Boolean {
        if (length >= 6 &&
            header[0] == 'G'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == '8'.code.toByte()
        ) {
            return header[4] == '7'.code.toByte() || header[4] == '9'.code.toByte()
        }
        if (length >= 12 &&
            header[0] == 'R'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() &&
            header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() &&
            header[11] == 'P'.code.toByte()
        ) {
            return true
        }
        return false
    }

    fun isValidGifOrWebpFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 128L) return false
        val header = ByteArray(12)
        val read = runCatching {
            file.inputStream().use { it.read(header) }
        }.getOrDefault(0)
        return isValidGifOrWebpHeader(header, read)
    }

    fun mimeTypeForFile(file: File): String {
        val header = ByteArray(12)
        val read = runCatching {
            file.inputStream().use { it.read(header) }
        }.getOrDefault(0)
        if (read >= 12 &&
            header[0] == 'R'.code.toByte() &&
            header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() &&
            header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() &&
            header[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        return "image/gif"
    }

    /**
     * Downloads a GIF/WebP atomically into [target] with strict size and header checks.
     * Cleans up partial/invalid files automatically so corrupt blobs never poison the cache.
     */
    fun downloadAndValidateMedia(url: String, target: File, maxBytes: Long = MAX_MEDIA_BYTES): Boolean {
        if (!isValidHttpsUrl(url)) return false
        val tmp = File(target.parentFile, "${target.name}.tmp")
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "FlowLoLo/2.6.1")
            .build()
        return runCatching {
            SharedHttpClients.apiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val body = resp.body ?: return@use false
                var total = 0L
                val buf = ByteArray(16 * 1024)
                body.byteStream().use { input ->
                    FileOutputStream(tmp).use { out ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > maxBytes) {
                                return@use false
                            }
                            out.write(buf, 0, n)
                        }
                    }
                }
                if (total >= 128L && isValidGifOrWebpFile(tmp)) {
                    target.delete()
                    tmp.renameTo(target)
                } else {
                    false
                }
            }
        }.getOrDefault(false).also { ok ->
            if (!ok) {
                runCatching { tmp.delete() }
            }
        }
    }
}
