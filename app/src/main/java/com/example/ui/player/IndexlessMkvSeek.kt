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
 * Cluster (a block of video with its own timestamp). The Cluster's timestamp is then checked and
 * the guess corrected until it is just before the wanted time. Files with an index are not affected.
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

    private var durationUs = 0L
    private var timestampScaleNs = 1_000_000L
    private var scaleChecked = false

    // Search state for the current seek: the target time and the closest known points around it
    private var targetUs = 0L
    private var guess = 0L
    private var lowPos = 0L
    private var lowUs = 0L
    private var highPos = 0L
    private var highUs = 0L
    private var tries = 0

    override fun sniff(input: ExtractorInput) = mkv.sniff(input)

    override fun init(output: ExtractorOutput) {
        mkv.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = output.track(id, type)
            override fun endTracks() = output.endTracks()
            override fun seekMap(seekMap: SeekMap) {
                val duration = seekMap.durationUs
                durationUs = duration
                estimating = !seekMap.isSeekable && duration != C.TIME_UNSET && duration > 0 && length > 0
                output.seekMap(if (estimating) EstimatedSeekMap(duration, length) else seekMap)
            }
        })
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (input.length != C.LENGTH_UNSET.toLong()) length = input.length
        if (!scaleChecked && input.position == 0L) readTimestampScale(input)
        if (findCluster) {
            val found = skipToCluster(input)
            val timeUs = if (found) clusterTimeUs(input) else null
            val next = nextGuess(found, input.position, timeUs)
            if (next != null) {
                guess = next
                seekPosition.position = next
                return Extractor.RESULT_SEEK
            }
            if (!found) return Extractor.RESULT_END_OF_INPUT
            findCluster = false
        }
        return mkv.read(input, seekPosition)
    }

    override fun seek(position: Long, timeUs: Long) {
        mkv.seek(position, timeUs)
        findCluster = estimating && position > 0
        targetUs = timeUs
        guess = position
        lowPos = 0L
        lowUs = 0L
        highPos = length
        highUs = durationUs
        tries = 0
    }

    override fun release() = mkv.release()

    override fun getUnderlyingImplementation(): Extractor = mkv

    /**
     * Returns the next byte position to try, or null when the Cluster just found is good enough
     * (at most [WINDOW_US] before the target, and not after it).
     */
    private fun nextGuess(found: Boolean, clusterPos: Long, timeUs: Long?): Long? {
        if (found && timeUs == null) return null
        if (timeUs != null && timeUs <= targetUs && targetUs - timeUs <= WINDOW_US) return null
        // Out of tries: keep whatever is at the last known point before the target
        if (tries > MAX_TRIES) return null
        tries++

        if (timeUs != null && timeUs <= targetUs) {
            lowPos = clusterPos
            lowUs = timeUs
        } else {
            highPos = guess
            if (timeUs != null) highUs = timeUs
        }
        if (tries > MAX_TRIES || highPos - lowPos < MIN_GAP) return lowPos.also { tries = MAX_TRIES + 1 }

        val aimUs = (targetUs - WINDOW_US / 2).coerceAtLeast(0L)
        // Interpolate at first, then halve the range if the bitrate is too uneven for that
        val fraction = if ((tries <= 4 || tries % 2 == 1) && highUs > lowUs) {
            ((aimUs - lowUs).toDouble() / (highUs - lowUs)).coerceIn(0.05, 0.95)
        } else {
            0.5
        }
        return lowPos + ((highPos - lowPos) * fraction).toLong()
    }

    /** Reads the Timestamp of the Cluster that starts at the current position. */
    private fun clusterTimeUs(input: ExtractorInput): Long? {
        input.resetPeekPosition()
        var filled = 0
        while (filled < 64) {
            val read = input.peek(buffer, filled, 64 - filled)
            if (read == C.RESULT_END_OF_INPUT) break
            filled += read
        }
        input.resetPeekPosition()
        if (filled < 16) return null
        var p = 4 + vintLength(buffer[4])
        if (buffer[p] == 0xBF.toByte()) p += 6 // skip the CRC element
        if (buffer[p] != 0xE7.toByte()) return null
        val size = (buffer[p + 1].toInt() and 0xFF) - 0x80
        if (size !in 1..8 || p + 2 + size > filled) return null
        return number(p + 2, size) * timestampScaleNs / 1000
    }

    /** How many of the file's time units make up a Timestamp; usually 1 ms. */
    private fun readTimestampScale(input: ExtractorInput) {
        scaleChecked = true
        input.resetPeekPosition()
        var filled = 0
        while (filled < 4096) {
            val read = input.peek(buffer, filled, 4096 - filled)
            if (read == C.RESULT_END_OF_INPUT) break
            filled += read
        }
        input.resetPeekPosition()
        for (i in 0..filled - 12) {
            if (buffer[i] == 0x2A.toByte() && buffer[i + 1] == 0xD7.toByte() && buffer[i + 2] == 0xB1.toByte()) {
                val size = (buffer[i + 3].toInt() and 0xFF) - 0x80
                if (size in 1..8) timestampScaleNs = number(i + 4, size)
                return
            }
        }
    }

    private fun number(start: Int, size: Int): Long {
        var value = 0L
        for (k in start until start + size) value = (value shl 8) or (buffer[k].toLong() and 0xFF)
        return value
    }

    private fun vintLength(first: Byte): Int = Integer.numberOfLeadingZeros(first.toInt() and 0xFF) - 23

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
        val sizeLength = vintLength(buffer[i + 4])
        val child = buffer[i + 4 + sizeLength].toInt() and 0xFF
        return child == 0xE7 || child == 0xBF
    }
}

private const val WINDOW_US = 10_000_000L
private const val MAX_TRIES = 20
private const val MIN_GAP = 32 * 1024L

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
