package com.example.ui.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Volume boost done on the audio samples themselves, so it works on every phone.
 * 100% = unchanged, 200% = +10 dB (sounds about twice as loud). Peaks are rounded off, not clipped.
 */
@OptIn(UnstableApi::class)
class BoostAudioProcessor : BaseAudioProcessor() {

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat
        else AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        // With nothing to process the output buffer can be the input itself, and put() would crash
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val percent = EqualizerEngine.audioBoostPercent
        if (percent <= 100f) {
            output.put(inputBuffer)
        } else {
            val gain = 10f.pow((percent - 100f) / 100f * 10f / 20f)
            while (inputBuffer.remaining() >= 2) {
                var x = inputBuffer.short / 32768f * gain
                val a = abs(x)
                if (a > KNEE) x = sign(x) * (KNEE + (1f - KNEE) * tanh((a - KNEE) / (1f - KNEE)))
                output.putShort((x * 32767f).toInt().toShort())
            }
        }
        output.flip()
    }

    private companion object {
        const val KNEE = 0.8f
    }
}
