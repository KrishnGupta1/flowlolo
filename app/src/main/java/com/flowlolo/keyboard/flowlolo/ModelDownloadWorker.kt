package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.os.UserManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.flowlolo.keyboard.latin.utils.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ModelDownloadProgress(
    val modelId: String,
    val state: WorkInfo.State,
    val progressPercent: Int,
    val downloadedMb: Int,
    val totalMb: Int,
    val errorMessage: String? = null
)

/**
 * Resumable WorkManager model downloader with ForegroundServiceType.DATA_SYNC notification,
 * HTTP Range resume, disk-space pre-check, Zip-Slip safe tar.bz2 extraction, and SHA-256 verification.
 */
class ModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!UserManagerCompat.isUserUnlocked(applicationContext)) {
            return@withContext Result.retry()
        }
        val modelId = inputData.getString(KEY_MODEL_ID)
            ?: return@withContext Result.failure(errorData("Missing model ID"))
        val spec = ModelCatalog.findById(modelId)
            ?: return@withContext Result.failure(errorData("Unknown model: $modelId"))

        if (!ModelCatalog.hasEnoughDiskSpace(applicationContext, spec.expectedSizeBytes)) {
            return@withContext Result.failure(
                errorData("Need at least ${(spec.sizeMb * 2) + 20} MB free storage for ${spec.displayName}.")
            )
        }

        val root = ModelCatalog.modelsRootDir(applicationContext)
            ?: return@withContext Result.retry()

        setForegroundSafely(spec.displayName, "Starting download...", 0, true)

        // Ensure Silero VAD accompanies any offline ASR download automatically
        if (spec.kind in setOf(ModelKind.STT_WHISPER, ModelKind.STT_MOONSHINE, ModelKind.STT_DOLPHIN) &&
            !ModelCatalog.isInstalled(applicationContext, ModelCatalog.SILERO_VAD_ID)
        ) {
            runCatching { downloadAndInstallModel(ModelCatalog.VAD_MODEL, root, notify = false) }
        }

        return@withContext try {
            downloadAndInstallModel(spec, root, notify = true)
            FlowLoLoNotifications.notifyAlert(
                applicationContext,
                FlowLoLoNotifications.NOTIF_ID_ALERT_BASE + spec.id.hashCode().and(0xFF),
                "Offline Model Ready",
                "${spec.displayName} is verified and ready for offline voice use.",
                openTab = "voice"
            )
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Failed downloading ${spec.id}", e)
            if (isStopped) {
                Result.failure(errorData("Download cancelled"))
            } else if (runAttemptCount < 2) {
                Result.retry()
            } else {
                FlowLoLoNotifications.notifyAlert(
                    applicationContext,
                    FlowLoLoNotifications.NOTIF_ID_ALERT_BASE + 99,
                    "Model Download Failed",
                    e.message ?: "Check internet connection and retry.",
                    openTab = "voice"
                )
                Result.failure(errorData(e.message ?: "Download failed"))
            }
        }
    }

    private suspend fun downloadAndInstallModel(spec: SpeechModelSpec, root: File, notify: Boolean) {
        val downloadsDir = File(root, "_downloads").apply { mkdirs() }
        val tmpDir = File(root, "${spec.id}.tmp")
        val targetDir = File(root, spec.id)

        var totalBytesUsed = spec.expectedSizeBytes
        var usedTarBz2Fallback = false

        if (spec.format == ArchiveFormat.MULTI_FILE && spec.directFiles.isNotEmpty()) {
            val directRes = runCatching {
                if (tmpDir.exists()) tmpDir.deleteRecursively()
                tmpDir.mkdirs()
                val grandTotal = spec.directFiles.sumOf { it.sizeBytes }.coerceAtLeast(spec.expectedSizeBytes)
                var baseDownloaded = 0L
                for (df in spec.directFiles) {
                    val partFile = File(downloadsDir, "${spec.id}_${df.fileName}.part")
                    downloadUrlToFileWithResume(
                        url = df.url,
                        partFile = partFile,
                        expectedFileBytes = df.sizeBytes,
                        baseBytes = baseDownloaded,
                        grandTotalBytes = grandTotal,
                        spec = spec,
                        notify = notify
                    )
                    val dest = File(tmpDir, df.fileName)
                    if (!partFile.renameTo(dest)) {
                        partFile.copyTo(dest, overwrite = true)
                        partFile.delete()
                    }
                    baseDownloaded += dest.length()
                }
                totalBytesUsed = baseDownloaded
            }
            if (directRes.isFailure) {
                val err = directRes.exceptionOrNull()
                if (spec.fallbackUrl.isNullOrBlank()) throw err ?: IllegalStateException("Direct download failed")
                android.util.Log.w("ModelDownloadWorker", "Direct HF download failed, using mirror fallback", err)
                if (tmpDir.exists()) tmpDir.deleteRecursively()
                usedTarBz2Fallback = true
            }
        }

        if (spec.format != ArchiveFormat.MULTI_FILE || usedTarBz2Fallback) {
            val archiveUrl = if (usedTarBz2Fallback) {
                spec.fallbackUrl?.takeIf { it.isNotBlank() } ?: spec.downloadUrl
            } else {
                spec.downloadUrl
            }
            val partFile = File(downloadsDir, "${spec.id}.part")
            downloadUrlToFileWithResume(
                url = archiveUrl,
                partFile = partFile,
                expectedFileBytes = spec.expectedSizeBytes,
                baseBytes = 0L,
                grandTotalBytes = spec.expectedSizeBytes,
                spec = spec,
                notify = notify
            )
            if (isStopped) throw InterruptedException("Cancelled")
            if (tmpDir.exists()) tmpDir.deleteRecursively()
            tmpDir.mkdirs()

            if (notify) {
                setForegroundSafely("Verifying ${spec.displayName}", "Unpacking speech model...", 94, true)
            }

            when {
                spec.format == ArchiveFormat.SINGLE_FILE -> {
                    val outFile = File(tmpDir, "silero_vad.int8.onnx")
                    partFile.copyTo(outFile, overwrite = true)
                }
                else -> {
                    try {
                        extractTarBz2Safely(partFile, tmpDir)
                    } catch (t: Throwable) {
                        partFile.delete()
                        File(partFile.parentFile, "${partFile.name}.etag").delete()
                        throw t
                    }
                }
            }
            totalBytesUsed = partFile.length()
            partFile.delete()
        }

        if (notify) {
            setForegroundSafely("Verifying ${spec.displayName}", "Finalizing weights...", 97, true)
        }

        if (!ModelCatalog.hasValidModelFiles(spec, tmpDir)) {
            val detail = ModelCatalog.describeMissingFiles(spec, tmpDir)
            tmpDir.deleteRecursively()
            throw IllegalStateException("Model files incomplete after extract for ${spec.displayName}$detail")
        }

        val sha = sha256OfPrimaryOnnx(tmpDir)
        if (!spec.expectedSha256.isNullOrBlank() && !sha.equals(spec.expectedSha256, ignoreCase = true)) {
            if (tmpDir.exists()) tmpDir.deleteRecursively()
            throw IllegalStateException("Checksum mismatch for ${spec.displayName}")
        }
        val stagedFiles = tmpDir.walkTopDown()
            .filter { it.isFile && !it.name.startsWith(".") }
            .toList()
        val largestArtifact = stagedFiles.maxByOrNull { it.length() }
        val hasCorruptFile = stagedFiles.any { f ->
            val lower = f.name.lowercase()
            val isBinary = lower.endsWith(".onnx") || lower.endsWith(".bin") || lower.endsWith(".tflite") || lower.endsWith(".ort")
            f.length() == 0L || ModelCatalog.looksLikeHtmlError(f) || (isBinary && f.length() < 256L)
        }
        if (largestArtifact == null || largestArtifact.length() < 1024L || hasCorruptFile) {
            if (tmpDir.exists()) tmpDir.deleteRecursively()
            throw IllegalStateException("Downloaded files invalid or incomplete for ${spec.displayName}")
        }
        var largestSha = sha
        val directShaMap = spec.directFiles.associateBy({ it.fileName }, { it.expectedSha256?.trim() })
        val allFileShas = tmpDir.walkTopDown()
            .filter { it.isFile && !it.name.startsWith(".") }
            .sortedBy { it.name }
            .joinToString("\n") { f ->
                val md = java.security.MessageDigest.getInstance("SHA-256")
                f.inputStream().use { inp ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        md.update(buf, 0, n)
                    }
                }
                val hex = md.digest().joinToString("") { "%02x".format(it) }
                if (f == largestArtifact) {
                    largestSha = hex
                }
                val expectedDf = directShaMap[f.name]
                if (!expectedDf.isNullOrBlank() && !hex.equals(expectedDf, ignoreCase = true)) {
                    if (tmpDir.exists()) tmpDir.deleteRecursively()
                    throw IllegalStateException("Checksum mismatch for ${f.name}")
                }
                "file:${f.name}=$hex"
            }
        val finalSha = if (sha.length == 64) sha else largestSha
        File(tmpDir, ModelCatalog.VERIFIED_MARKER).writeText(
            "id=${spec.id}\nsha256=$finalSha\nsize=$totalBytesUsed\n$allFileShas\n"
        )

        if (targetDir.exists()) targetDir.deleteRecursively()
        if (!tmpDir.renameTo(targetDir)) {
            tmpDir.copyRecursively(targetDir, overwrite = true)
            tmpDir.deleteRecursively()
        }
        if (!ModelCatalog.isDirectoryValid(spec, targetDir)) {
            targetDir.deleteRecursively()
            throw IllegalStateException("Could not finalize verified model folder for ${spec.displayName}")
        }
        ModelCatalog.refreshInstalledModels(applicationContext)
    }

    private suspend fun downloadUrlToFileWithResume(
        url: String,
        partFile: File,
        expectedFileBytes: Long,
        baseBytes: Long,
        grandTotalBytes: Long,
        spec: SpeechModelSpec,
        notify: Boolean
    ) {
        val etagFile = File(partFile.parentFile, "${partFile.name}.etag")
        if (partFile.exists() && expectedFileBytes > 0L && partFile.length() > expectedFileBytes) {
            partFile.delete()
            etagFile.delete()
        }
        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        if (existingBytes > 0L && (!etagFile.exists() || ModelCatalog.looksLikeHtmlError(partFile))) {
            partFile.delete()
            etagFile.delete()
            existingBytes = 0L
        }
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "FlowLoLo-Android/2.6.1")
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
            etagFile.takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }?.let { savedEtag ->
                reqBuilder.header("If-Range", savedEtag)
            }
        }

        val initialResp = httpClient.newCall(reqBuilder.build()).execute()
        val respToRead = if (initialResp.code == 416) {
            initialResp.close()
            if (expectedFileBytes > 0L && existingBytes == expectedFileBytes && !ModelCatalog.looksLikeHtmlError(partFile)) {
                return
            }
            partFile.delete()
            etagFile.delete()
            val freshReq = Request.Builder()
                .url(url)
                .header("User-Agent", "FlowLoLo-Android/2.5")
                .build()
            httpClient.newCall(freshReq).execute()
        } else {
            initialResp
        }

        respToRead.use { resp ->
            val code = resp.code
            if (code !in 200..299) {
                throw IllegalStateException("Server returned HTTP $code for ${spec.displayName}")
            }
            resp.header("ETag")?.trim()?.takeIf { it.isNotEmpty() }?.let { newEtag ->
                runCatching { etagFile.writeText(newEtag) }
            }
            val append = (code == 206)
            if (!append && partFile.exists()) {
                partFile.delete()
            }
            val body = resp.body ?: throw IllegalStateException("Empty download body")
            val fileTotal = if (append) {
                existingBytes + body.contentLength().coerceAtLeast(0L)
            } else {
                body.contentLength().takeIf { it > 0L } ?: expectedFileBytes
            }
            val expectedGrandTotal = maxOf(grandTotalBytes, baseBytes + fileTotal)

            if (!append && partFile.exists()) partFile.delete()

            var downloaded = if (append) existingBytes else 0L
            var lastReportMs = 0L

            body.byteStream().use { input ->
                java.io.BufferedOutputStream(FileOutputStream(partFile, append), 256 * 1024).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        if (isStopped) throw InterruptedException("Cancelled")
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (notify && now - lastReportMs >= 600L) {
                            lastReportMs = now
                            val combined = baseBytes + downloaded
                            val pct = if (expectedGrandTotal > 0L) {
                                ((combined * 92L) / expectedGrandTotal).toInt().coerceIn(0, 92)
                            } else {
                                0
                            }
                            val dlMb = (combined / 1_048_576L).toInt()
                            val totMb = (expectedGrandTotal / 1_048_576L).toInt().coerceAtLeast(1)
                            setProgressAsync(
                                Data.Builder()
                                    .putString(KEY_MODEL_ID, spec.id)
                                    .putInt(KEY_PERCENT, pct)
                                    .putInt(KEY_DL_MB, dlMb)
                                    .putInt(KEY_TOTAL_MB, totMb)
                                    .build()
                            )
                            setForegroundSafely(
                                "Downloading ${spec.displayName}",
                                "$dlMb / $totMb MB ($pct%)",
                                pct,
                                false
                            )
                        }
                    }
                    output.flush()
                }
            }
        }
    }

    private fun extractTarBz2Safely(archive: File, destDir: File) {
        val canonicalRoot = destDir.canonicalPath + File.separator
        FileInputStream(archive).use { fis ->
            BufferedInputStream(fis, 256 * 1024).use { bis ->
                BZip2CompressorInputStream(bis, true).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            if (isStopped) throw InterruptedException("Cancelled")
                            val entry = tarIn.nextEntry ?: break
                            val cleanName = entry.name.trimStart('/').removePrefix("./").trimStart('/')
                            if (cleanName.isBlank()) continue
                            val outFile = File(destDir, cleanName)
                            val canonicalOut = outFile.canonicalPath
                            if (!canonicalOut.startsWith(canonicalRoot) && canonicalOut != destDir.canonicalPath) {
                                throw SecurityException("Blocked unsafe archive entry: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val count = tarIn.read(buf)
                                        if (count < 0) break
                                        fos.write(buf, 0, count)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun sha256OfPrimaryOnnx(dir: File): String {
        val primary = dir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".onnx") }
            .sortedBy { it.name }
            .firstOrNull() ?: return "none"
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(primary).use { fis ->
            while (true) {
                val read = fis.read(buf)
                if (read < 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun setForegroundSafely(title: String, subtitle: String, percent: Int, indeterminate: Boolean) {
        val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val notification = FlowLoLoNotifications.buildDownloadNotification(
            applicationContext, title, subtitle, percent, indeterminate, cancelIntent
        )
        val notifId = FlowLoLoNotifications.NOTIF_ID_DOWNLOAD_BASE + (id.hashCode() and 0xFF)
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
        runCatching { setForeground(info) }
    }

    private fun errorData(message: String): Data =
        Data.Builder().putString(KEY_ERROR, message).build()

    companion object {
        private const val TAG = "ModelDownloadWorker"
        const val KEY_MODEL_ID = "model_id"
        const val KEY_PERCENT = "percent"
        const val KEY_DL_MB = "dl_mb"
        const val KEY_TOTAL_MB = "total_mb"
        const val KEY_ERROR = "error"

        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .connectionPool(okhttp3.ConnectionPool(6, 3, TimeUnit.MINUTES))
                .followRedirects(true)
                .build()
        }

        private fun uniqueWorkName(modelId: String) = "flowlolo_model_dl_$modelId"

        fun enqueueDownload(context: Context, modelId: String, wifiOnly: Boolean) {
            val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(Data.Builder().putString(KEY_MODEL_ID, modelId).build())
                .setConstraints(Constraints.Builder().setRequiredNetworkType(networkType).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .addTag("flowlolo_model_$modelId")
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(uniqueWorkName(modelId), ExistingWorkPolicy.REPLACE, request)
        }

        fun cancelDownload(context: Context, modelId: String) {
            WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(modelId))
        }

        fun observeProgress(context: Context, modelId: String): Flow<ModelDownloadProgress?> {
            return WorkManager.getInstance(context)
                .getWorkInfosForUniqueWorkFlow(uniqueWorkName(modelId))
                .map { infos ->
                    val info = infos.firstOrNull() ?: return@map null
                    ModelDownloadProgress(
                        modelId = modelId,
                        state = info.state,
                        progressPercent = info.progress.getInt(KEY_PERCENT, 0),
                        downloadedMb = info.progress.getInt(KEY_DL_MB, 0),
                        totalMb = info.progress.getInt(KEY_TOTAL_MB, 0),
                        errorMessage = info.outputData.getString(KEY_ERROR)
                    )
                }
        }
    }
}
