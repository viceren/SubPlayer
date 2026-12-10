package com.subplayer.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.nio.charset.StandardCharsets

class DownloadEngineTest {

  @Test
  fun `planRanges splits evenly`() {
    val ranges = planRanges(100, 4)
    assertEquals(4, ranges.size)
    assertEquals(25L, ranges[0].length)
    assertEquals(0L, ranges[0].start)
    assertEquals(99L, ranges[3].endInclusive)
    assertEquals(100L, ranges.sumOf { it.length })
  }

  @Test
  fun `planRanges spreads remainder over leading ranges`() {
    val ranges = planRanges(10, 3)
    assertEquals(listOf(4L, 3L, 3L), ranges.map { it.length })
    assertEquals(listOf(0L, 4L, 7L), ranges.map { it.start })
  }

  @Test
  fun `planRanges caps chunks at size and handles zero`() {
    assertEquals(3, planRanges(3, 10).size)
    assertTrue(planRanges(0, 4).isEmpty())
    assertTrue(planRanges(100, 0).isEmpty())
  }

  @Test
  fun `parseContentRange extracts next position`() {
    assertEquals(200L, parseContentRange("bytes 100-199/500"))
    assertEquals(200L, parseContentRange("bytes 100-199/*"))
    assertNull(parseContentRange("none"))
    assertNull(parseContentRange(null))
  }

  @Test
  fun `parseM3u8 reads keys segments and live flag`() {
    val m3u8 = """
      #EXTM3U
      #EXT-X-VERSION:3
      #EXT-X-MEDIA-SEQUENCE:5
      #EXT-X-KEY:METHOD=AES-128,URI="key.bin",IV=0x000102030405060708090a0b0c0d0e0f
      #EXTINF:10.0,
      seg0.ts
      #EXTINF:9.5,
      seg1.ts
    """.trimIndent()

    val list = parseM3u8(m3u8)

    assertEquals(2, list.segments.size)
    assertTrue(list.isLive) // no ENDLIST
    assertEquals(3, list.version)
    assertEquals(5, list.segments[0].sequence)
    assertEquals(6, list.segments[1].sequence)
    assertEquals("key.bin", list.segments[0].keyUri)
    assertEquals(10.0, list.segments[0].durationSec, 0.0)
  }

  @Test
  fun `parseM3u8 marks vod when endlist present`() {
    val list = parseM3u8("#EXTM3U\n#EXTINF:4,\na.ts\n#EXT-X-ENDLIST")
    assertFalse(list.isLive)
    assertEquals(1, list.segments.size)
  }

  @Test
  fun `defaultIv uses big endian sequence`() {
    val iv = defaultIv(1)
    assertEquals(1.toByte(), iv[15])
    assertEquals(0.toByte(), iv[12])
  }

  @Test
  fun `parseHexIv handles 0x prefix`() {
    val iv = parseHexIv("0x000102030405060708090a0b0c0d0e0f")
    assertArrayEquals(
      byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
      iv,
    )
    assertNull(parseHexIv("not-hex"))
  }

  @Test
  fun `aes128 roundtrip`() {
    val key = "0123456789abcdef".toByteArray(StandardCharsets.US_ASCII)
    val iv = ByteArray(16)
    val plain = "hello hls world!".toByteArray(StandardCharsets.UTF_8)

    val encrypted = encryptAes128(plain, key, iv)
    val decrypted = decryptAes128(encrypted, key, iv)

    assertArrayEquals(plain, decrypted)
  }
}
