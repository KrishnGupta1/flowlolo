package com.flowlolo.keyboard.flowlolo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.flowlolo.keyboard.latin.utils.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Adaptive rolling peak normalizer (from NoType): yields crisp 0f..1f UI waveform levels
 * regardless of soft whisper vs loud room voice.
 */
class LiveAudioLevelNormalizer {
    private var rollingPeak = 900.0
    private var smoothed = 0f

    fun feed(samples: ShortArray, count: Int): Float {
        if (count <= 0) return smoothed
        var sumSq = 0.0
        var maxSample = 0
        for (i in 0 until count) {
            val s = samples[i].toInt()
            val a = abs(s)
            if (a > maxSample) maxSample = a
            sumSq += s.toDouble() * s.toDouble()
        }
        val rms = sqrt(sumSq / count.toDouble())
        rollingPeak = max(650.0, rollingPeak * 0.96 + rms * 0.08)
        val normalized = (rms / rollingPeak).toFloat().coerceIn(0f, 1f)
        smoothed = (smoothed * 0.45f + normalized * 0.55f).coerceIn(0f, 1f)
        return smoothed
    }

    fun reset() {
        rollingPeak = 900.0
        smoothed = 0f
    }
}

sealed interface CaptureStopOutcome {
    data class Recorded(
        val wavFile: File,
        val tailWavFile: File? = wavFile,
        val pcmSamples: ShortArray,
        val durationMs: Long,
        val peakAmplitude: Int,
        val rmsAmplitude: Double
    ) : CaptureStopOutcome

    data class TooShortOrSilent(val reason: String) : CaptureStopOutcome
    data class HardwareMuted(val message: String) : CaptureStopOutcome
    data class Error(val message: String) : CaptureStopOutcome
}

/**
 * Ultra-responsive 16 kHz mono PCM AudioRecord engine:
 * - Permission verified before capture
 * - Requests transient exclusive AudioFocus
 * - Detects Android 12+ hardware mic toggle (> 600ms strictly all-zero PCM)
 * - Supports pause-aware lookahead chunk callbacks (>= 15s NoType style) & live PCM frame callbacks (Gemini Live)
 */
class AudioCaptureController(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val levelNormalizer = LiveAudioLevelNormalizer()

    @Volatile
    private var audioRecord: AudioRecord? = null
    private var captureJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null

    private var capturedSamplesStream: ByteArrayOutputStream? = null
    private var startedAtMs: Long = 0L
    private var peakSample: Int = 0
    private var sumSquares: Double = 0.0
    private var totalSamplesCount: Long = 0L
    private var zeroRunMs: Long = 0L
    private var detectedHardwareMute: Boolean = false
    @Volatile
    private var lastAheadSentByteIndex: Int = 0

    val isRecording: Boolean
        get() = captureJob?.isActive == true

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(
        onLevel: (Float) -> Unit,
        onElapsedMs: (Long) -> Unit,
        onHardwareMuteWarning: () -> Unit,
        onAheadChunkWav: ((File) -> Unit)? = null,
        onLivePcmFrame: ((ByteArray) -> Unit)? = null
    ): Boolean {
        if (!hasMicPermission()) return false
        if (isRecording) return true

        val minBufBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SAMPLE_RATE / 5 * 2)

        val record = createAudioRecordWithFallback(minBufBytes * 2) ?: return false
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return false
        }

        requestTransientAudioFocus()
        levelNormalizer.reset()
        peakSample = 0
        sumSquares = 0.0
        totalSamplesCount = 0L
        zeroRunMs = 0L
        detectedHardwareMute = false
        lastAheadSentByteIndex = 0
        capturedSamplesStream = ByteArrayOutputStream(SAMPLE_RATE * 2 * 10)
        startedAtMs = System.currentTimeMillis()
        audioRecord = record

        try {
            record.startRecording()
        } catch (e: Exception) {
            Log.e(TAG, "AudioRecord.startRecording failed", e)
            record.release()
            audioRecord = null
            abandonAudioFocus()
            return false
        }

        captureJob = scope.launch {
            val shortBuf = ShortArray(FRAME_SAMPLES)
            val byteBuf = ByteArray(FRAME_SAMPLES * 2)
            val chunkBuffer = ByteArrayOutputStream()
            var lastChunkEmitAtMs = System.currentTimeMillis()
            var silenceDurationMs = 0L
            var muteAlerted = false

            try {
                while (isActive && audioRecord === record) {
                    val readCount = record.read(shortBuf, 0, shortBuf.size)
                    if (readCount <= 0) continue

                    val frameMs = (readCount * 1000L) / SAMPLE_RATE
                    var frameMax = 0
                    var frameSq = 0.0
                    for (i in 0 until readCount) {
                        val s = shortBuf[i]
                        val a = abs(s.toInt())
                        if (a > frameMax) frameMax = a
                        frameSq += s.toDouble() * s.toDouble()
                        byteBuf[i * 2] = (s.toInt() and 0xFF).toByte()
                        byteBuf[i * 2 + 1] = ((s.toInt() ushr 8) and 0xFF).toByte()
                    }
                    if (frameMax > peakSample) peakSample = frameMax
                    sumSquares += frameSq
                    totalSamplesCount += readCount

                    capturedSamplesStream?.write(byteBuf, 0, readCount * 2)
                    onLivePcmFrame?.invoke(byteBuf.copyOf(readCount * 2))

                    if (frameMax == 0) {
                        zeroRunMs += frameMs
                        if (zeroRunMs >= 650L && !muteAlerted) {
                            muteAlerted = true
                            detectedHardwareMute = true
                            onHardwareMuteWarning()
                        }
                    } else {
                        zeroRunMs = 0L
                    }

                    val frameRms = sqrt(frameSq / readCount.toDouble())
                    if (frameRms < 190.0) silenceDurationMs += frameMs else silenceDurationMs = 0L

                    val level = levelNormalizer.feed(shortBuf, readCount)
                    onLevel(level)
                    val elapsed = System.currentTimeMillis() - startedAtMs
                    onElapsedMs(elapsed)

                    // AheadTranscriber fast pause-aware live chunking (never interrupts continuous AudioRecord)
                    if (onAheadChunkWav != null) {
                        chunkBuffer.write(byteBuf, 0, readCount * 2)
                        val chunkAgeMs = System.currentTimeMillis() - lastChunkEmitAtMs
                        val hasPauseBoundary = elapsed >= 2_500L && chunkAgeMs >= 2_400L && silenceDurationMs >= 320L
                        val maxContinuousWindow = chunkAgeMs >= 7_000L
                        if (hasPauseBoundary || maxContinuousWindow) {
                            val bytes = chunkBuffer.toByteArray()
                            if (bytes.size >= SAMPLE_RATE * 2) {
                                val tempChunk = createWavTempFile(appContext, "ahead_chunk", bytes)
                                chunkBuffer.reset()
                                lastChunkEmitAtMs = System.currentTimeMillis()
                                lastAheadSentByteIndex = capturedSamplesStream?.size() ?: (lastAheadSentByteIndex + bytes.size)
                                onAheadChunkWav(tempChunk)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Audio capture loop ended with error", e)
            }
        }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecordWithFallback(bufferBytes: Int): AudioRecord? {
        val sources = listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        for (source in sources) {
            val rec = runCatching {
                AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) return rec
            rec?.release()
        }
        return null
    }

    suspend fun stopAndExportWav(vadSensitivity: Float = 0.50f): CaptureStopOutcome = withContext(Dispatchers.IO) {
        val job = captureJob
        val record = audioRecord
        audioRecord = null
        captureJob = null

        runCatching { record?.stop() }
        runCatching { job?.cancelAndJoin() }
        runCatching { record?.release() }
        abandonAudioFocus()

        val pcmBytes = capturedSamplesStream?.toByteArray() ?: ByteArray(0)
        capturedSamplesStream = null
        val tailStart = lastAheadSentByteIndex.coerceIn(0, pcmBytes.size)
        lastAheadSentByteIndex = 0
        val elapsedMs = (totalSamplesCount * 1000L) / SAMPLE_RATE

        if (detectedHardwareMute && peakSample == 0) {
            return@withContext CaptureStopOutcome.HardwareMuted(
                "Microphone appears muted by Android privacy switch or hardware mute."
            )
        }
        if (elapsedMs < 160L || pcmBytes.size < 3200) {
            return@withContext CaptureStopOutcome.TooShortOrSilent("Hold and speak a little longer.")
        }

        val rms = if (totalSamplesCount > 0L) sqrt(sumSquares / totalSamplesCount.toDouble()) else 0.0
        if (peakSample < 160 && rms < 30.0) {
            return@withContext CaptureStopOutcome.TooShortOrSilent("No voice detected — speak closer to the mic.")
        }

        val trimmedFullPcm = trimDeadAirPcm16(pcmBytes, vadSensitivity)
        val wavFile = createWavTempFile(appContext, "flowlolo_cap", trimmedFullPcm)
        val tailWavFile = when {
            tailStart == 0 -> wavFile
            pcmBytes.size - tailStart >= 6_400 -> {
                val rawTail = pcmBytes.copyOfRange(tailStart, pcmBytes.size)
                val trimmedTail = trimDeadAirPcm16(rawTail, vadSensitivity)
                if (trimmedTail.size >= 3_200) {
                    createWavTempFile(appContext, "flowlolo_tail", trimmedTail)
                } else {
                    null
                }
            }
            else -> null
        }
        val exportPcm = trimmedFullPcm
        val shorts = ShortArray(exportPcm.size / 2)
        ByteBuffer.wrap(exportPcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)

        CaptureStopOutcome.Recorded(
            wavFile = wavFile,
            tailWavFile = tailWavFile,
            pcmSamples = shorts,
            durationMs = elapsedMs,
            peakAmplitude = peakSample,
            rmsAmplitude = rms
        )
    }

    suspend fun cancelCapture() = withContext(Dispatchers.IO) {
        val job = captureJob
        val record = audioRecord
        audioRecord = null
        captureJob = null
        runCatching { record?.stop() }
        runCatching { job?.cancelAndJoin() }
        runCatching { record?.release() }
        capturedSamplesStream = null
        abandonAudioFocus()
    }

    private fun requestTransientAudioFocus() {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setWillPauseWhenDucked(false)
            .build()
        focusRequest = req
        runCatching { am.requestAudioFocus(req) }
    }

    private fun abandonAudioFocus() {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        focusRequest?.let { req -> runCatching { am.abandonAudioFocusRequest(req) } }
        focusRequest = null
    }

    companion object {
        private const val TAG = "AudioCaptureCtrl"
        const val SAMPLE_RATE = 16_000
        private const val FRAME_SAMPLES = 512

        /**
         * JVM-testable leading/trailing dead-air trimmer for 16-bit LE mono PCM audio.
         * Derives RMS threshold from [vadSensitivity] (higher sensitivity = lower threshold = preserves softer speech)
         * and keeps ~200ms safety padding around detected speech. Never returns empty if input contained audio.
         */
        fun trimDeadAirPcm16(
            pcmBytes: ByteArray,
            vadSensitivity: Float,
            sampleRate: Int = SAMPLE_RATE
        ): ByteArray {
            val evenLen = pcmBytes.size and 1.inv()
            if (evenLen < 2 || sampleRate <= 0) return pcmBytes
            val clampedSens = vadSensitivity.coerceIn(0.0f, 1.0f)
            val rmsThreshold = 320.0 - clampedSens * 220.0
            val windowSamples = ((sampleRate * 20) / 1000).coerceAtLeast(1)
            val windowBytes = windowSamples * 2
            val totalWindows = evenLen / windowBytes
            if (totalWindows <= 1) return if (evenLen == pcmBytes.size) pcmBytes else pcmBytes.copyOf(evenLen)

            var firstActive = -1
            var lastActive = -1
            for (w in 0 until totalWindows) {
                val start = w * windowBytes
                val end = (start + windowBytes).coerceAtMost(evenLen)
                var sumSq = 0.0
                var samples = 0
                var i = start
                while (i + 1 < end) {
                    val lo = pcmBytes[i].toInt() and 0xFF
                    val hi = pcmBytes[i + 1].toInt()
                    val s = ((hi shl 8) or lo).toShort().toDouble()
                    sumSq += s * s
                    samples++
                    i += 2
                }
                if (samples > 0 && sqrt(sumSq / samples.toDouble()) >= rmsThreshold) {
                    if (firstActive < 0) firstActive = w
                    lastActive = w
                }
            }

            if (firstActive < 0 || lastActive < 0) {
                // Never return empty when speech may have been soft; preserve full buffer safely
                return if (evenLen == pcmBytes.size) pcmBytes else pcmBytes.copyOf(evenLen)
            }

            // Keep ~200ms (10 x 20ms windows) speech safety padding on both sides
            val padWindows = 10
            val trimStartByte = ((firstActive - padWindows).coerceAtLeast(0) * windowBytes).coerceIn(0, evenLen)
            val trimEndByte = ((lastActive + 1 + padWindows) * windowBytes).coerceIn(trimStartByte, evenLen)
            return if (trimStartByte == 0 && trimEndByte == evenLen && evenLen == pcmBytes.size) {
                pcmBytes
            } else if (trimEndByte > trimStartByte) {
                pcmBytes.copyOfRange(trimStartByte, trimEndByte)
            } else {
                if (evenLen == pcmBytes.size) pcmBytes else pcmBytes.copyOf(evenLen)
            }
        }

        fun createWavTempFile(context: Context, prefix: String, pcm16LeBytes: ByteArray): File {
            val file = File.createTempFile(prefix, ".wav", context.cacheDir)
            FileOutputStream(file).use { out ->
                val header = wavHeader(pcm16LeBytes.size, SAMPLE_RATE, 1, 16)
                out.write(header)
                out.write(pcm16LeBytes)
            }
            return file
        }

        fun wavHeader(pcmByteCount: Int, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
            val byteRate = sampleRate * channels * bitsPerSample / 8
            val totalDataLen = pcmByteCount + 36
            val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("RIFF".toByteArray(Charsets.US_ASCII))
            buf.putInt(totalDataLen)
            buf.put("WAVE".toByteArray(Charsets.US_ASCII))
            buf.put("fmt ".toByteArray(Charsets.US_ASCII))
            buf.putInt(16)
            buf.putShort(1.toShort()) // PCM
            buf.putShort(channels.toShort())
            buf.putInt(sampleRate)
            buf.putInt(byteRate)
            buf.putShort((channels * bitsPerSample / 8).toShort())
            buf.putShort(bitsPerSample.toShort())
            buf.put("data".toByteArray(Charsets.US_ASCII))
            buf.putInt(pcmByteCount)
            return buf.array()
        }

        /** Validates RIFF/WAVE header, 16kHz sample rate, mono channel, 16-bit PCM, and non-empty payload. */
        fun isValidPcm16MonoWav(file: File?): Boolean {
            if (file == null || !file.exists() || !file.isFile || file.length() <= 44L) return false
            return runCatching {
                val header = ByteArray(44)
                file.inputStream().use { inp ->
                    if (inp.read(header) < 44) return@runCatching false
                }
                val isRiff = header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                    header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte()
                val isWave = header[8] == 'W'.code.toByte() && header[9] == 'A'.code.toByte() &&
                    header[10] == 'V'.code.toByte() && header[11] == 'E'.code.toByte()
                if (!isRiff || !isWave) return@runCatching false
                val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val audioFormat = bb.getShort(20).toInt()
                val channels = bb.getShort(22).toInt()
                val sampleRate = bb.getInt(24)
                val bitsPerSample = bb.getShort(34).toInt()
                audioFormat == 1 && channels == 1 && sampleRate == SAMPLE_RATE && bitsPerSample == 16
            }.getOrDefault(false)
        }

        /** Utility to slice ahead PCM cleanly if chunk WAVs were saved */
        fun deleteQuietly(file: File?) {
            runCatching { file?.delete() }
        }
    }
}

/**
 * Tactile zero-asset synthesized audio cues (gentle soft chime on start/finish, typewriter carriage ding option).
 */
object TypewriterAudioCues {

    private const val RATE = 22_050
    private val cueExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "FlowLoLo-Cue").apply { isDaemon = true }
    }

    fun playStartChime(enabled: Boolean, volumeLimit: Float) {
        if (!enabled) return
        playTone(freqHz = 740.0, durationMs = 36, gain = 0.22f * volumeLimit)
    }

    fun playDoneChime(enabled: Boolean, volumeLimit: Float) {
        if (!enabled) return
        playTone(freqHz = 987.7, durationMs = 45, gain = 0.20f * volumeLimit)
    }

    fun playErrorTone(enabled: Boolean, volumeLimit: Float) {
        if (!enabled) return
        playTone(freqHz = 330.0, durationMs = 60, gain = 0.20f * volumeLimit)
    }

    private fun playTone(freqHz: Double, durationMs: Int, gain: Float) {
        val sampleCount = (RATE * durationMs) / 1000
        if (sampleCount <= 0 || gain <= 0.01f) return
        cueExecutor.execute {
            runCatching {
                val pcm = ShortArray(sampleCount)
                for (i in 0 until sampleCount) {
                    val t = i.toDouble() / RATE
                    val env = sin((PI * i) / sampleCount) * exp(-t * 14.0)
                    val s = sin(2.0 * PI * freqHz * t) * env * Short.MAX_VALUE * gain.toDouble()
                    pcm[i] = s.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(durationMs.toLong() + 30L)
                track.release()
            }
        }
    }
}
