package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import com.flowlolo.keyboard.latin.utils.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * Thread-safe audio playback helper supporting WAV, raw 16-bit PCM (e.g. Gemini TTS 24kHz / Sherpa FloatArray),
 * and MP3/AAC files (e.g. OpenRouter TTS) with instant cancellation and ambient volume clamping.
 */
object AudioPlaybackHelper {

    private const val TAG = "AudioPlayback"
    private val lock = Any()

    @Volatile
    private var activeTrack: AudioTrack? = null

    @Volatile
    private var activePlayer: MediaPlayer? = null

    fun stopAll() {
        synchronized(lock) {
            runCatching {
                activeTrack?.pause()
                activeTrack?.flush()
                activeTrack?.stop()
                activeTrack?.release()
            }
            activeTrack = null
            runCatching {
                if (activePlayer?.isPlaying == true) activePlayer?.stop()
                activePlayer?.release()
            }
            activePlayer = null
        }
    }

    suspend fun playFloatPcm(
        samples: FloatArray,
        sampleRate: Int,
        volumeLimit: Float
    ) = withContext(Dispatchers.IO) {
        if (samples.isEmpty()) return@withContext
        val gain = volumeLimit.coerceIn(0.05f, 1.0f)
        val shorts = ShortArray(samples.size)
        for (i in samples.indices) {
            val clamped = (samples[i] * gain).coerceIn(-1f, 1f)
            shorts[i] = (clamped * 32767f).toInt().toShort()
        }
        val pcmBytes = ByteArray(shorts.size * 2)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(shorts)
        playPcm16Bytes(pcmBytes, sampleRate, volume = 1.0f)
    }

    suspend fun playEncodedAudioBytes(
        context: Context,
        audioBytes: ByteArray,
        volumeLimit: Float
    ) = withContext(Dispatchers.IO) {
        if (audioBytes.size >= 44 &&
            audioBytes[0] == 'R'.code.toByte() &&
            audioBytes[1] == 'I'.code.toByte() &&
            audioBytes[2] == 'F'.code.toByte() &&
            audioBytes[3] == 'F'.code.toByte()
        ) {
            val rate = ByteBuffer.wrap(audioBytes, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int
                .takeIf { it in 8000..48000 } ?: 24000
            val pcmData = audioBytes.copyOfRange(44, audioBytes.size)
            playPcm16Bytes(pcmData, rate, volumeLimit.coerceIn(0.05f, 1.0f))
            return@withContext
        }

        // Play MP3/OGG/AAC via MediaPlayer using temporary cache file
        stopAll()
        val tempFile = File.createTempFile("flowlolo_tts_", ".mp3", context.cacheDir)
        try {
            tempFile.writeBytes(audioBytes)
            suspendCancellableCoroutine { cont ->
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    val vol = volumeLimit.coerceIn(0.05f, 1.0f)
                    setVolume(vol, vol)
                    setDataSource(tempFile.absolutePath)
                    setOnCompletionListener {
                        stopAll()
                        if (cont.isActive) cont.resume(Unit)
                    }
                    setOnErrorListener { _, what, extra ->
                        Log.w(TAG, "MediaPlayer error $what/$extra")
                        stopAll()
                        if (cont.isActive) cont.resume(Unit)
                        true
                    }
                }
                synchronized(lock) { activePlayer = player }
                cont.invokeOnCancellation { stopAll() }
                player.prepare()
                player.start()
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    suspend fun playPcm16Bytes(
        pcmBytes: ByteArray,
        sampleRate: Int,
        volume: Float = 1.0f
    ) = withContext(Dispatchers.IO) {
        if (pcmBytes.isEmpty()) return@withContext
        stopAll()
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(minBuf * 2)
            .build()

        synchronized(lock) { activeTrack = track }
        try {
            val scaled = scalePcmVolume(pcmBytes, volume.coerceIn(0.05f, 1.0f))
            track.play()
            var offset = 0
            while (offset < scaled.size && activeTrack === track) {
                val chunk = minOf(4096, scaled.size - offset)
                val written = track.write(scaled, offset, chunk)
                if (written <= 0) break
                offset += written
            }
            val durationMs = ((scaled.size / 2L) * 1000L) / sampleRate
            if (activeTrack === track && durationMs > 0) {
                kotlinx.coroutines.delay(180L)
            }
        } finally {
            synchronized(lock) {
                if (activeTrack === track) activeTrack = null
            }
            runCatching {
                track.stop()
                track.release()
            }
        }
    }

    private fun scalePcmVolume(pcm: ByteArray, gain: Float): ByteArray {
        if (abs(gain - 1.0f) < 0.02f) return pcm
        val out = ByteArray(pcm.size)
        val inBuf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        while (inBuf.hasRemaining()) {
            val s = (inBuf.get() * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            outBuf.put(s.toShort())
        }
        return out
    }
}
