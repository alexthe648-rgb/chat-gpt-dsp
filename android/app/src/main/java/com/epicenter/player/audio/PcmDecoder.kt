package com.epicenter.player.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder

/**
 * Lee un archivo de audio y lo entrega como float estéreo (usa los dos primeros canales;
 * si es mono repite el canal). Sirve para exportar y para el Auto-tune.
 */
class PcmDecoder(file: File) : AutoCloseable {
    private val extractor = MediaExtractor()
    private val codec: MediaCodec
    private val info = MediaCodec.BufferInfo()

    var sampleRate = 44100; private set
    var channels = 2; private set
    val durationUs: Long

    private var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
    private var inputDone = false
    private var outputDone = false

    // Lo ya decodificado que todavía no se ha entregado (interleaved, `channels` por cuadro)
    private var pending = FloatArray(0)
    private var pendingPos = 0
    private var pendingLen = 0

    init {
        extractor.setDataSource(file.absolutePath)
        var track = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                track = i
                format = f
                break
            }
        }
        if (track < 0 || format == null) {
            extractor.release()
            throw IllegalStateException("El archivo no tiene audio")
        }
        extractor.selectTrack(track)
        sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
    }

    fun seekToUs(us: Long) {
        extractor.seekTo(us.coerceAtLeast(0), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        codec.flush()
        inputDone = false
        outputDone = false
        pendingPos = 0
        pendingLen = 0
    }

    /** Llena `left`/`right` con hasta `max` cuadros. Devuelve cuántos puso, o -1 si ya no hay más. */
    fun read(left: FloatArray, right: FloatArray, max: Int): Int {
        var written = 0
        while (written < max) {
            if (pendingPos >= pendingLen) {
                if (!decodeMore()) break
                continue
            }
            val ch = channels.coerceAtLeast(1)
            val available = (pendingLen - pendingPos) / ch
            val n = minOf(available, max - written)
            for (i in 0 until n) {
                val base = pendingPos + i * ch
                left[written + i] = pending[base]
                right[written + i] = if (ch > 1) pending[base + 1] else pending[base]
            }
            pendingPos += n * ch
            written += n
        }
        return if (written == 0 && outputDone) -1 else written
    }

    /** Decodifica un buffer más. Devuelve false cuando ya no queda nada. */
    private fun decodeMore(): Boolean {
        var spins = 0
        while (true) {
            if (!inputDone) {
                val index = codec.dequeueInputBuffer(0)
                if (index >= 0) {
                    val buffer = codec.getInputBuffer(index)!!
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            if (outputDone) return false
            val out = codec.dequeueOutputBuffer(info, 10_000)
            when {
                out >= 0 -> {
                    val buffer = codec.getOutputBuffer(out)
                    var got = false
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        convert(buffer.order(ByteOrder.nativeOrder()))
                        got = pendingLen > 0
                    }
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    codec.releaseOutputBuffer(out, false)
                    if (got) return true
                    if (outputDone) return false
                }
                out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val f = codec.outputFormat
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    pcmEncoding = if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    } else AudioFormat.ENCODING_PCM_16BIT
                }
                else -> {
                    // INFO_TRY_AGAIN_LATER: damos unas vueltas y salimos si el códec no avanza
                    spins++
                    if (spins > 500) return false
                }
            }
        }
    }

    private fun convert(buffer: java.nio.ByteBuffer) {
        val float = pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT
        val count = buffer.remaining() / if (float) 4 else 2
        if (pending.size < count) pending = FloatArray(count)
        if (float) {
            val fb = buffer.asFloatBuffer()
            fb.get(pending, 0, count)
        } else {
            val sb = buffer.asShortBuffer()
            for (i in 0 until count) pending[i] = sb.get() / 32768f
        }
        pendingPos = 0
        pendingLen = count
    }

    override fun close() {
        try { codec.stop() } catch (_: Exception) {}
        try { codec.release() } catch (_: Exception) {}
        try { extractor.release() } catch (_: Exception) {}
    }
}
