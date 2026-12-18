package com.epicenter.player.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.provider.MediaStore
import com.epicenter.player.dsp.AutoTuner
import com.epicenter.player.dsp.DspChain
import com.epicenter.player.dsp.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

enum class ExportFormat(val title: String, val extension: String, val mime: String) {
    M4A("M4A (AAC)", "m4a", "audio/mp4"),
    WAV("WAV (sin pérdida)", "wav", "audio/wav")
}

class ExportResult(val uri: Uri, val name: String, val mime: String)

/**
 * Procesa la canción completa con tus ajustes (más una cola para que el Hall se apague)
 * y la guarda en Música/Epicenter. Como el DSP es determinista, suena igual que en vivo.
 */
object Exporter {

    suspend fun export(
        context: Context,
        source: File,
        title: String,
        settings: Settings,
        format: ExportFormat,
        progress: (Float) -> Unit
    ): ExportResult = withContext(Dispatchers.IO) {
        val temp = File(context.cacheDir, "export_${System.currentTimeMillis()}.${format.extension}")
        try {
            PcmDecoder(source).use { decoder ->
                val rate = decoder.sampleRate
                val chain = DspChain(liveTaps = false)
                chain.applyVolume = false
                chain.settings = settings
                chain.configure(rate)

                val writer: Sink = if (format == ExportFormat.WAV) WavSink(temp, rate) else AacSink(temp, rate)
                try {
                    val block = 4096
                    val left = FloatArray(block)
                    val right = FloatArray(block)
                    val total = max(1L, decoder.durationUs * rate / 1_000_000L)
                    var done = 0L
                    while (true) {
                        val n = decoder.read(left, right, block)
                        if (n < 0) break
                        if (n == 0) continue
                        chain.process(left, right, n)
                        writer.write(left, right, n)
                        done += n
                        progress((done.toFloat() / total).coerceIn(0f, 0.97f))
                    }
                    // Cola: silencio hasta que el Hall se apague
                    var tail = (chain.tailSeconds() * rate).toInt()
                    while (tail > 0) {
                        val n = minOf(block, tail)
                        left.fill(0f, 0, n)
                        right.fill(0f, 0, n)
                        chain.process(left, right, n)
                        writer.write(left, right, n)
                        tail -= n
                    }
                    writer.finish()
                } catch (e: Exception) {
                    writer.abort()
                    throw e
                }
            }
            progress(0.99f)
            val result = saveToMusic(context, temp, title, format)
            progress(1f)
            result
        } finally {
            temp.delete()
        }
    }

    private fun saveToMusic(context: Context, file: File, title: String, format: ExportFormat): ExportResult {
        val safe = title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "Audio" }
        val name = "$safe (Epicenter).${format.extension}"
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, format.mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Epicenter")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("No pude crear el archivo en Música")
        try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return ExportResult(uri, name, format.mime)
    }

    // -----------------------------------------------------------------------------------------

    private interface Sink {
        fun write(left: FloatArray, right: FloatArray, n: Int)
        fun finish()
        fun abort()
    }

    private fun toShort(x: Float): Short {
        val v = (x * 32767f).coerceIn(-32768f, 32767f)
        return Math.round(v).toShort()
    }

    private class WavSink(private val file: File, private val rate: Int) : Sink {
        private val raf = RandomAccessFile(file, "rw")
        private var bytes = 0L

        init {
            raf.setLength(0)
            raf.write(ByteArray(44))
        }

        override fun write(left: FloatArray, right: FloatArray, n: Int) {
            val buf = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until n) {
                buf.putShort(toShort(left[i]))
                buf.putShort(toShort(right[i]))
            }
            raf.write(buf.array(), 0, n * 4)
            bytes += n * 4L
        }

        override fun finish() {
            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()).putInt((36 + bytes).toInt()).put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(2)
            h.putInt(rate).putInt(rate * 4).putShort(4).putShort(16)
            h.put("data".toByteArray()).putInt(bytes.toInt())
            raf.seek(0)
            raf.write(h.array())
            raf.close()
        }

        override fun abort() {
            try { raf.close() } catch (_: Exception) {}
        }
    }

    private class AacSink(file: File, private val rate: Int) : Sink {
        private val encoder: MediaCodec
        private val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        private val info = MediaCodec.BufferInfo()
        private var track = -1
        private var muxerStarted = false
        private var frames = 0L

        init {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 256_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 65536)
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
        }

        override fun write(left: FloatArray, right: FloatArray, n: Int) {
            var offset = 0
            while (offset < n) {
                val index = encoder.dequeueInputBuffer(10_000)
                if (index < 0) {
                    drain(false)
                    continue
                }
                val buffer = encoder.getInputBuffer(index)!!
                buffer.clear()
                val count = minOf(n - offset, buffer.capacity() / 4)
                buffer.order(ByteOrder.nativeOrder())
                for (i in 0 until count) {
                    buffer.putShort(toShort(left[offset + i]))
                    buffer.putShort(toShort(right[offset + i]))
                }
                val pts = frames * 1_000_000L / rate
                encoder.queueInputBuffer(index, 0, count * 4, pts, 0)
                frames += count
                offset += count
                drain(false)
            }
        }

        private fun drain(end: Boolean) {
            while (true) {
                val out = encoder.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                when {
                    out == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) return
                    out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    out >= 0 -> {
                        val data = encoder.getOutputBuffer(out)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && muxerStarted) {
                            data.position(info.offset)
                            data.limit(info.offset + info.size)
                            muxer.writeSampleData(track, data, info)
                        }
                        encoder.releaseOutputBuffer(out, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        override fun finish() {
            // Avisamos fin de stream y vaciamos lo que quede
            while (true) {
                val index = encoder.dequeueInputBuffer(10_000)
                if (index >= 0) {
                    encoder.queueInputBuffer(index, 0, 0, frames * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    break
                }
                drain(false)
            }
            drain(true)
            close()
        }

        override fun abort() = close()

        private fun close() {
            try { encoder.stop() } catch (_: Exception) {}
            try { encoder.release() } catch (_: Exception) {}
            try { if (muxerStarted) muxer.stop() } catch (_: Exception) {}
            try { muxer.release() } catch (_: Exception) {}
        }
    }
}

/** Decodifica trozos de la canción para el Auto-tune. */
object AutoTuneReader {
    fun chunks(file: File): Pair<List<FloatArray>, Float>? {
        return try {
            PcmDecoder(file).use { decoder ->
                if (decoder.durationUs <= 0) return null
                val size = 4096
                val left = FloatArray(size)
                val right = FloatArray(size)
                val out = ArrayList<FloatArray>()
                for (position in AutoTuner.positions()) {
                    decoder.seekToUs((decoder.durationUs * position).toLong())
                    var got = 0
                    val mono = FloatArray(size)
                    while (got < size) {
                        val n = decoder.read(left, right, size - got)
                        if (n <= 0) break
                        for (i in 0 until n) mono[got + i] = 0.5f * (left[i] + right[i])
                        got += n
                    }
                    if (got == size) out.add(mono)
                }
                if (out.isEmpty()) null else Pair(out, decoder.sampleRate.toFloat())
            }
        } catch (_: Exception) {
            null
        }
    }
}
