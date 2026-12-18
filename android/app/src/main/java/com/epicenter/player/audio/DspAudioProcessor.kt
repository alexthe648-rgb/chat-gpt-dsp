package com.epicenter.player.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.epicenter.player.dsp.DspChain
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Mete la cadena de DSP (Epicenter, EQ, Hall...) dentro del reproductor.
 * Recibe PCM de 16 bits o float, usa los dos primeros canales y entrega estéreo de 16 bits.
 */
@UnstableApi
class DspAudioProcessor(private val chain: DspChain) : BaseAudioProcessor() {

    private var inputEncoding = C.ENCODING_PCM_16BIT
    private var inputChannels = 2
    private var left = FloatArray(4096)
    private var right = FloatArray(4096)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        if (inputAudioFormat.channelCount < 1) throw UnhandledAudioFormatException(inputAudioFormat)
        inputEncoding = encoding
        inputChannels = inputAudioFormat.channelCount
        chain.configure(inputAudioFormat.sampleRate)
        return AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT)
    }

    override fun onFlush() {
        chain.reset()
    }

    override fun onReset() {
        chain.reset()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytesPerSample = if (inputEncoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameSize = bytesPerSample * inputChannels
        val frames = inputBuffer.remaining() / frameSize
        if (frames <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        if (left.size < frames) {
            left = FloatArray(frames)
            right = FloatArray(frames)
        }

        val input = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        val start = inputBuffer.position()
        for (i in 0 until frames) {
            val base = start + i * frameSize
            if (inputEncoding == C.ENCODING_PCM_FLOAT) {
                left[i] = input.getFloat(base)
                right[i] = if (inputChannels > 1) input.getFloat(base + 4) else left[i]
            } else {
                left[i] = input.getShort(base) / 32768f
                right[i] = if (inputChannels > 1) input.getShort(base + 2) / 32768f else left[i]
            }
        }
        inputBuffer.position(start + frames * frameSize)

        chain.process(left, right, frames)

        val output = replaceOutputBuffer(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            output.putShort(toShort(left[i]))
            output.putShort(toShort(right[i]))
        }
        output.flip()
    }

    private fun toShort(x: Float): Short {
        val v = Math.round(x * 32767f)
        return (if (v > 32767) 32767 else if (v < -32768) -32768 else v).toShort()
    }
}
