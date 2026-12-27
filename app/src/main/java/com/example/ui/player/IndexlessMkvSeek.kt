package com.example.ui.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.text.SubtitleParser

/**
 * Some MKV files have no usable seek index (Cues). ExoPlayer then restarts them from 0:00 on every
 * seek. For those files only, we estimate the byte position from the time and jump to the next
 * Cluster (a block of video with its own timestamp). Files with an index are not affected.
 */
class SeekableMkvExtractorsFactory(
    private val base: DefaultExtractorsFactory = DefaultExtractorsFactory()
) : ExtractorsFactory {
    override fun createExtractors(): Array<Extractor> = wrap(base.createExtractors())

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        wrap(base.createExtractors(uri, responseHeaders))

    override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory): ExtractorsFactory {
        base.setSubtitleParserFactory(subtitleParserFactory)
        return this
    }

    @Deprecated("Forwarded to the default factory")
    @Suppress("DEPRECATION")
    override fun experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled: Boolean): ExtractorsFactory {
        base.experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled)
        return this
    }

    private fun wrap(list: Array<Extractor>): Array<Extractor> =
        Array(list.size) { i -> list[i].let { if (it is MatroskaExtractor) IndexlessMkvExtractor(it) else it } }
}

private class IndexlessMkvExtractor(private val mkv: Extractor) : Extractor {
    private var length = C.LENGTH_UNSET.toLong()
    private var estimating = false
    private var findCluster = false
    private val buffer = ByteArray(64 * 1024)

    override fun sniff(input: ExtractorInput) = mkv.sniff(input)

    override fun init(output: ExtractorOutput) {
        mkv.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = output.track(id, type)
            override fun endTracks() = output.endTracks()
            override fun seekMap(seekMap: SeekMap) {
                val duration = seekMap.durationUs
                estimating = !seekMap.isSeekable && duration != C.TIME_UNSET && duration > 0 && length > 0
                output.seekMap(if (estimating) EstimatedSeekMap(duration, length) else seekMap)
            }
        })
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (input.length != C.LENGTH_UNSET.toLong()) length = input.length
        if (findCluster) {
            if (!skipToCluster(input)) return Extractor.RESULT_END_OF_INPUT
            findCluster = false
        }
        return mkv.read(input, seekPosition)
    }

    override fun seek(position: Long, timeUs: Long) {
        mkv.seek(position, timeUs)
        findCluster = estimating && position > 0
    }

    override fun release() = mkv.release()

    override fun getUnderlyingImplementation(): Extractor = mkv

    /** Moves [input] to the start of the next Cluster. Returns false if there is none. */
    private fun skipToCluster(input: ExtractorInput): Boolean {
        while (true) {
            input.resetPeekPosition()
            var filled = 0
            while (filled < buffer.size) {
                val read = input.peek(buffer, filled, buffer.size - filled)
                if (read == C.RESULT_END_OF_INPUT) break
                filled += read
            }
            input.resetPeekPosition()
            for (i in 0..filled - 16) {
                if (isCluster(i)) {
                    input.skipFully(i)
                    return true
                }
            }
            if (filled < buffer.size) return false
            input.skipFully(filled - 15)
        }
    }

    /** Cluster ID, then its size, then a Timestamp (E7) or CRC (BF) child. */
    private fun isCluster(i: Int): Boolean {
        if (buffer[i] != 0x1F.toByte() || buffer[i + 1] != 0x43.toByte() ||
            buffer[i + 2] != 0xB6.toByte() || buffer[i + 3] != 0x75.toByte()
        ) return false
        val first = buffer[i + 4].toInt() and 0xFF
        if (first == 0) return false
        val sizeLength = Integer.numberOfLeadingZeros(first) - 23
        val child = buffer[i + 4 + sizeLength].toInt() and 0xFF
        return child == 0xE7 || child == 0xBF
    }
}

private class EstimatedSeekMap(private val durationUs: Long, private val length: Long) : SeekMap {
    override fun isSeekable() = true

    override fun getDurationUs() = durationUs

    override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
        // Aim 3 seconds early so the picture does not land past the chosen time
        val early = (timeUs - 3_000_000L).coerceIn(0L, durationUs)
        val position = (length.toDouble() * early / durationUs).toLong()
        return SeekMap.SeekPoints(SeekPoint(timeUs, position))
    }
}
