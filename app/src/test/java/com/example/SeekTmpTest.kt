package com.example

import android.net.Uri
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.extractor.*
import com.example.ui.player.SeekableMkvExtractorsFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SeekTmpTest {
  @Test
  fun seeksInMkvWithoutCues() {
    val file = File(javaClass.classLoader!!.getResource("nocues.mkv")!!.toURI())
    val times = mutableListOf<Long>()
    var map: SeekMap? = null
    val track = object : TrackOutput {
      override fun format(format: Format) {}
      override fun sampleData(input: DataReader, length: Int, allowEnd: Boolean, part: Int): Int {
        return input.read(ByteArray(length), 0, length)
      }
      override fun sampleData(data: ParsableByteArray, length: Int, part: Int) { data.skipBytes(length) }
      override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, crypto: TrackOutput.CryptoData?) { times.add(timeUs) }
    }
    val output = object : ExtractorOutput {
      override fun track(id: Int, type: Int) = track
      override fun endTracks() {}
      override fun seekMap(seekMap: SeekMap) { map = seekMap }
    }
    val extractor = SeekableMkvExtractorsFactory().createExtractors(Uri.fromFile(file), emptyMap()).first { e ->
      val (source, input) = open(file, 0)
      try { e.sniff(input) } catch (_: java.io.EOFException) { false } finally { source.close() }
    }
    extractor.init(output)
    fun run(position: Long, want: Int) {
      val (source, input) = open(file, position)
      val holder = PositionHolder()
      while (times.size < want) assertEquals(Extractor.RESULT_CONTINUE, extractor.read(input, holder))
      source.close()
    }
    run(0, 5)
    assertTrue(map!!.isSeekable)
    for (seconds in listOf(30L, 10L, 20L)) {
      times.clear()
      val point = map!!.getSeekPoints(seconds * 1_000_000).first
      extractor.seek(point.position, seconds * 1_000_000)
      run(point.position, 5)
      println("seek $seconds s -> ${times.first()}")
      assertTrue("$seconds -> ${times.first()}", times.first() in (seconds - 8) * 1_000_000..(seconds + 2) * 1_000_000)
    }
  }

  private fun open(file: File, position: Long): Pair<FileDataSource, DefaultExtractorInput> {
    val source = FileDataSource()
    val left = source.open(DataSpec(Uri.fromFile(file), position, -1))
    return source to DefaultExtractorInput(source, position, position + left)
  }
}
