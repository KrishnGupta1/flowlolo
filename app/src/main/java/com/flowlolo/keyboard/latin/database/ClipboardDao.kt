// SPDX-License-Identifier: GPL-3.0-only
package com.flowlolo.keyboard.latin.database

import android.content.ClipDescription
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.SystemClock
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.database.getStringOrNull
import com.flowlolo.keyboard.compat.isUserLocked
import com.flowlolo.keyboard.latin.ClipboardHistoryEntry
import com.flowlolo.keyboard.latin.common.FileUtils
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.utils.ChecksumCalculator
import com.flowlolo.keyboard.latin.utils.Log
import com.flowlolo.keyboard.latin.utils.prefs
import java.io.File
import kotlin.collections.joinToString

/** Class providing cached access to the clipboard table */
class ClipboardDao private constructor(private val db: Database) {
    interface Listener {
        fun onClipInserted(position: Int)
        fun onClipsRemoved(position: Int, count: Int)
        fun onClipMoved(oldPosition: Int, newPosition: Int)
    }

    var listener: Listener? = null

    // we clean up old clips when a new clip is added, but not too frequently
    private var lastClearOldClips = 0L

    // cache is loaded at start and never dropped; CASE+SUBSTR prevents CursorWindow SQLiteBlobTooBigException
    private val cache = mutableListOf<ClipboardHistoryEntry>().apply {
        val textExpr = "CASE WHEN LENGTH($COLUMN_TEXT) > $MAX_STORED_CLIP_TEXT_CHARS " +
            "THEN SUBSTR($COLUMN_TEXT, 1, $MAX_STORED_CLIP_TEXT_CHARS) ELSE $COLUMN_TEXT END"
        runCatching {
            db.readableDatabase.query(
                TABLE,
                arrayOf(COLUMN_ID, COLUMN_TIMESTAMP, COLUMN_PINNED, textExpr, COLUMN_FILE, COLUMN_MIME_TYPE),
                null,
                null,
                null,
                null,
                "$COLUMN_PINNED, $COLUMN_TIMESTAMP DESC"
            ).use {
                while (it.moveToNext()) {
                    val parsedMimes = it.getStringOrNull(5)
                        ?.split('§')
                        ?.filter { m -> m.isNotBlank() }
                        ?.takeIf { list -> list.isNotEmpty() }
                    add(ClipboardHistoryEntry(
                        it.getLong(0),
                        it.getLong(1),
                        it.getInt(2) != 0,
                        it.getStringOrNull(3),
                        it.getStringOrNull(4)?.takeIf { f -> f.isNotBlank() },
                        parsedMimes
                    ))
                }
            }
        }.onFailure { err ->
            Log.e(TAG, "error loading clipboard cache", err)
        }
        sort()
    }

    init {
        pruneExcessUnpinnedLocked()
    }

    fun addClip(timestamp: Long, pinned: Boolean, text: String) = synchronized(this) {
        val safeText = normalizeClipText(text) ?: return@synchronized
        clearOldClips()
        val existingIndex = cache.indexOfFirst { it.text == safeText }
        if (existingIndex >= 0 && cache[existingIndex].timeStamp == timestamp)
            return@synchronized // nothing to do
        if (existingIndex >= 0) {
            updateTimestampAt(existingIndex, timestamp)
            return@synchronized
        }
        insertNewEntry(timestamp, pinned, safeText, null, null, null)
    }

    fun addClipUri(timestamp: Long, pinned: Boolean, uri: Uri, description: ClipDescription, context: Context) = synchronized(this) {
        clearOldClips()
        val extRaw = if (description.mimeTypeCount == 0) null
            else MimeTypeMap.getSingleton().getExtensionFromMimeType(description.getMimeType(0))
        val extension = if (!extRaw.isNullOrBlank()) ".$extRaw" else ""
        val dir = resolveClipFilesDir(context)
        val tempFile = File(dir, "temp_clip_${System.nanoTime()}")
        tempFile.delete()
        runCatching { FileUtils.copyContentUriToNewFile(uri, context, tempFile) }.onFailure {
            tempFile.delete()
            return@synchronized
        }
        if (!tempFile.exists() || tempFile.length() <= 0L) {
            tempFile.delete()
            return@synchronized
        }

        // we set the file name to the sha256 of the content to have virtually unique names and an easy way to find duplicates
        val sha256 = runCatching { ChecksumCalculator.checksum(tempFile) }.getOrNull()
        if (sha256.isNullOrBlank()) {
            tempFile.delete()
            return@synchronized
        }
        val file = File(dir, sha256 + extension)

        val existingIndex = cache.indexOfFirst { it.filename == file.name }
        if (existingIndex >= 0) {
            if (cache[existingIndex].timeStamp != timestamp)
                updateTimestampAt(existingIndex, timestamp)
            tempFile.delete()
            return@synchronized
        }
        if (!tempFile.renameTo(file)) {
            tempFile.delete()
            return@synchronized
        }
        insertNewEntry(
            timestamp,
            pinned,
            description.label?.toString()?.let { normalizeClipText(it) },
            file.name,
            description.getMimeTypes(),
            context
        )
    }

    // keep pinned and the first non-pinned, others can be deleted
    private fun deleteIfSizeExceeded(prefs: SharedPreferences) {
        if (!isClipFilesDirInitialized()) return
        val sizeLimit = prefs.getInt(Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT, Defaults.PREF_CLIPBOARD_FILES_SIZE_LIMIT) * 1000000
        var size = 0L
        var keepMin = 1
        val toRemove = mutableListOf<ClipboardHistoryEntry>()
        cache.forEach {
            val fname = it.filename?.takeIf { n -> n.isNotBlank() }?.let { n -> File(n).name } ?: return@forEach
            val file = File(clipFilesDir, fname)
            size += file.length()
            if (it.isPinned)
                return@forEach
            if (size > sizeLimit) {
                if (keepMin > 0) --keepMin
                else toRemove.add(it)
            }
        }
        delete(toRemove)
    }

    /** only public for restoring backups */
    fun insertNewEntry(timestamp: Long, pinned: Boolean, text: String?, filename: String?, mimeTypes: List<String>?, context: Context?) = synchronized(this) {
        val normalizedText = if (filename == null) normalizeClipText(text) else text?.take(MAX_STORED_CLIP_TEXT_CHARS)
        val safeMimes = mimeTypes?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }
        val safeFilename = filename?.takeIf { it.isNotBlank() }?.let { File(it).name }
        val cv = ContentValues(5)
        cv.put(COLUMN_TIMESTAMP, timestamp)
        cv.put(COLUMN_PINNED, pinned)
        cv.put(COLUMN_TEXT, normalizedText)
        cv.put(COLUMN_FILE, safeFilename)
        // § should be a safe separator, not allowed in mime types: https://datatracker.ietf.org/doc/html/rfc6838#section-4.2
        cv.put(COLUMN_MIME_TYPE, safeMimes?.joinToString("§"))
        val rowId = runCatching { db.writableDatabase.insert(TABLE, null, cv) }.getOrElse {
            Log.e(TAG, "insertNewEntry sqlite insert failed", it)
            -1L
        }
        if (rowId < 0) return@synchronized

        val entry = ClipboardHistoryEntry(rowId, timestamp, pinned, normalizedText, safeFilename, safeMimes)
        if (safeFilename != null && context != null)
            runCatching { deleteIfSizeExceeded(context.prefs()) }
        cache.add(entry)
        cache.sort()
        val insertedIdx = cache.indexOf(entry)
        if (insertedIdx >= 0) {
            listener?.onClipInserted(insertedIdx)
        }
        pruneExcessUnpinnedLocked()
    }

    private fun updateTimestampAt(index: Int, timestamp: Long) {
        if (index !in cache.indices) return
        val entry = cache[index]
        entry.timeStamp = timestamp
        cache.sort()
        val newIndex = cache.indexOf(entry)
        if (newIndex >= 0) {
            listener?.onClipMoved(index, newIndex)
        }
        val cv = ContentValues(1)
        cv.put(COLUMN_TIMESTAMP, timestamp)
        runCatching {
            db.writableDatabase.update(TABLE, cv, "$COLUMN_ID = ?", arrayOf(entry.id.toString()))
        }.onFailure {
            Log.w(TAG, "updateTimestampAt sqlite failed", it)
        }
    }

    fun isPinned(index: Int): Boolean = synchronized(this) { cache.getOrNull(index)?.isPinned == true }

    fun getAt(index: Int): ClipboardHistoryEntry? = synchronized(this) { cache.getOrNull(index) }

    fun get(id: Long): ClipboardHistoryEntry? = synchronized(this) { cache.firstOrNull { it.id == id } }

    fun getAll(): List<ClipboardHistoryEntry> = synchronized(this) { cache.toList() }

    fun count(): Int = synchronized(this) { cache.size }

    fun sort() = synchronized(this) { cache.sort() }

    fun togglePinned(id: Long) = synchronized(this) {
        val entry = cache.firstOrNull { it.id == id } ?: return@synchronized
        entry.isPinned = !entry.isPinned
        entry.timeStamp = System.currentTimeMillis()
        if (listener != null) {
            val oldPos = cache.indexOf(entry)
            cache.sort()
            val newPos = cache.indexOf(entry)
            if (oldPos >= 0 && newPos >= 0) {
                listener?.onClipMoved(oldPos, newPos)
            }
        } else {
            cache.sort()
        }
        val cv = ContentValues(2)
        cv.put(COLUMN_PINNED, entry.isPinned)
        cv.put(COLUMN_TIMESTAMP, entry.timeStamp)
        runCatching {
            db.writableDatabase.update(TABLE, cv, "$COLUMN_ID = ?", arrayOf(entry.id.toString()))
        }.onFailure {
            Log.w(TAG, "togglePinned sqlite failed", it)
        }
        if (!entry.isPinned) {
            pruneExcessUnpinnedLocked()
        }
    }

    // RecyclerView swipe-delete removes holder directly; deleteClipById always notifies listener
    fun deleteClipAt(index: Int) = synchronized(this) {
        val entry = cache.getOrNull(index) ?: return@synchronized
        delete(listOf(entry))
    }

    fun deleteClipById(id: Long) = synchronized(this) {
        val index = cache.indexOfFirst { it.id == id }
        if (index < 0) return@synchronized
        val entry = cache[index]
        delete(listOf(entry))
        listener?.onClipsRemoved(index, 1)
    }

    private fun delete(entries: List<ClipboardHistoryEntry>) = synchronized(this) {
        if (entries.isEmpty()) return@synchronized
        cache.removeAll(entries)
        val ids = entries.joinToString(",") { it.id.toString() }
        runCatching {
            db.writableDatabase.delete(TABLE, "$COLUMN_ID IN ($ids)", null)
        }.onFailure {
            Log.w(TAG, "delete sqlite failed", it)
        }
        if (isClipFilesDirInitialized()) {
            entries.forEach {
                val safeName = it.filename?.takeIf { n -> n.isNotBlank() }?.let { n -> File(n).name }
                if (safeName != null) {
                    runCatching { File(clipFilesDir, safeName).delete() }
                }
            }
        }
    }

    private fun pruneExcessUnpinnedLocked() {
        val unpinned = cache.filter { !it.isPinned }.sortedByDescending { it.timeStamp }
        if (unpinned.size <= MAX_UNPINNED_CLIPS) return
        val excess = unpinned.drop(MAX_UNPINNED_CLIPS)
        val removedIndices = excess.mapNotNull { victim ->
            cache.indexOfFirst { it.id == victim.id }.takeIf { it >= 0 }
        }.sortedDescending()
        delete(excess)
        removedIndices.forEach { idx -> listener?.onClipsRemoved(idx, 1) }
    }

    fun clearOldClips(now: Boolean = false) = synchronized(this) {
        pruneExcessUnpinnedLocked()
        if (listener != null)
            return@synchronized // avoid shifting visible rows by timer when open
        if (!now && lastClearOldClips > SystemClock.elapsedRealtime() - 5 * 1000)
            return@synchronized

        lastClearOldClips = SystemClock.elapsedRealtime()
        val retentionTime = runCatching { Settings.getValues()?.mClipboardHistoryRetentionTime }.getOrNull() ?: 121L
        if (retentionTime > 120) return@synchronized
        val minTime = System.currentTimeMillis() - retentionTime * 60 * 1000L
        // Pinned clips are NEVER auto-deleted by retention timer or count limit.
        val toRemove = cache.filter { it.timeStamp < minTime && !it.isPinned }
        delete(toRemove)
    }

    fun clearNonPinned() = synchronized(this) {
        val indicesToRemove = mutableListOf<Int>()
        cache.forEachIndexed { idx, clip ->
            if (!clip.isPinned)
                indicesToRemove.add(idx)
        }
        if (indicesToRemove.isEmpty())
            return@synchronized // nothing to remove
        delete(cache.filter { !it.isPinned })
        listener?.onClipsRemoved(indicesToRemove[0], indicesToRemove.size)
    }

    fun clear() = synchronized(this) {
        val removedCount = cache.size
        if (removedCount == 0) return@synchronized
        cache.clear()
        listener?.onClipsRemoved(0, removedCount)
        runCatching { db.writableDatabase.delete(TABLE, null, null) }
            .onFailure { Log.w(TAG, "clear sqlite failed", it) }
    }

    fun cleanupFiles(prefs: SharedPreferences) {
        if (!prefs.getBoolean(Settings.PREF_CLIPBOARD_USE_FILES, Defaults.PREF_CLIPBOARD_USE_FILES)) {
            delete(cache.filter { it.filename != null && !it.isPinned })
            return
        }
        if (!isClipFilesDirInitialized()) return
        val files = clipFilesDir.listFiles()?.toMutableList() ?: return
        val fnames = files.mapTo(HashSet()) { it.name }
        val entries = cache.filter { it.filename != null }
        val enames = entries.mapTo(HashSet()) { it.filename }

        val filesToRemove = files.filter { it.name !in enames }
        val entriesToRemove = entries.filter { it.filename != null && it.filename !in fnames }
        if (filesToRemove.isEmpty() && entriesToRemove.isEmpty()) {
            deleteIfSizeExceeded(prefs)
            return
        }

        Log.w(TAG, "deleting ${filesToRemove.size} files and ${entriesToRemove.size} clipboard entries")
        filesToRemove.forEach { runCatching { it.delete() } }
        delete(entriesToRemove)

        deleteIfSizeExceeded(prefs)
    }

    companion object {
        private const val TAG = "ClipboardDao"
        const val MAX_UNPINNED_CLIPS = 30
        const val MAX_STORED_CLIP_TEXT_CHARS = 100_000

        private const val TABLE = "CLIPBOARD"
        // it's possible timestamp is not unique, so we use a separate ID
        // ID is generated and returned on insert, see https://sqlite.org/rowidtable.html
        private const val COLUMN_ID = "ID"
        private const val COLUMN_TIMESTAMP = "TIMESTAMP"
        private const val COLUMN_PINNED = "PINNED"
        private const val COLUMN_TEXT = "TEXT" // we could enforce unique text, but that's only necessary if we can drop the cache (later)
        private const val COLUMN_FILE = "FILE" // path relative to files dir
        private const val COLUMN_MIME_TYPE = "MIME_TYPE" // for files, actually a list of mime types according to clipboard description
        const val CREATE_TABLE = """
            CREATE TABLE $TABLE (
                $COLUMN_ID INTEGER PRIMARY KEY,
                $COLUMN_TIMESTAMP INTEGER NOT NULL,
                $COLUMN_PINNED TINYINT NOT NULL,
                $COLUMN_TEXT TEXT
            )
        """

        const val ADD_FILE_COLUMN = "ALTER TABLE $TABLE ADD COLUMN $COLUMN_FILE TEXT"
        const val ADD_MIME_TYPE_COLUMN = "ALTER TABLE $TABLE ADD COLUMN $COLUMN_MIME_TYPE TEXT"

        private var instance: ClipboardDao? = null
        lateinit var clipFilesDir: File
            private set

        private fun isClipFilesDirInitialized(): Boolean = ::clipFilesDir.isInitialized

        fun normalizeClipText(text: String?): String? {
            if (text.isNullOrEmpty()) return null
            return if (text.length > MAX_STORED_CLIP_TEXT_CHARS) {
                text.take(MAX_STORED_CLIP_TEXT_CHARS)
            } else {
                text
            }
        }

        fun resolveClipFilesDir(context: Context): File {
            if (isClipFilesDirInitialized()) return clipFilesDir
            return File(context.filesDir, "clipboard").apply { mkdirs() }
        }

        /** Returns the instance or creates a new one. Returns null if instance can't be created (e.g. no access to db due to device being locked) */
        @Synchronized
        fun getInstance(context: Context): ClipboardDao? {
            if (isUserLocked(context)) return null
            if (instance == null)
                try {
                    clipFilesDir = File(context.filesDir, "clipboard")
                    clipFilesDir.mkdirs()
                    instance = ClipboardDao(Database.getInstance(context))
                    instance?.cleanupFiles(context.prefs())
                } catch (e: Throwable) {
                    Log.e(TAG, "can't create ClipboardDao", e)
                }
            return instance
        }

        @androidx.annotation.VisibleForTesting
        @Synchronized
        fun resetInstanceForTests() {
            instance = null
        }

        private fun ClipDescription.getMimeTypes(): List<String> {
            val types = mutableListOf<String>()
            for (i in 0..<mimeTypeCount) {
                val type = getMimeType(i)
                if (!type.isNullOrBlank()) types.add(type)
            }
            if (types.isEmpty())
                types.add("*/*")
            return types
        }
    }
}

class ClipboardContentProvider : FileProvider()
