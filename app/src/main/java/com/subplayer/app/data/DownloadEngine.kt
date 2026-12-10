package com.subplayer.app.data

import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Lifecycle of one download task. */
enum class DownloadStatus { PENDING, DOWNLOADING, PAUSED, COMPLETED, FAILED }

/** One download job. */
data class DownloadTask(
  val id: String,
  val url: String,
  val fileName: String,
  val totalBytes: Long = 0L,
  val downloadedBytes: Long = 0L,
  val status: DownloadStatus = DownloadStatus.PENDING,
  val isM3u8: Boolean = false,
)

/** A contiguous byte range, both ends inclusive (HTTP Range semantics). */
data class ByteRange(val start: Long, val endInclusive: Long) {
  val length: Long get() = endInclusive - start + 1
}

/**
 * Split a file of [size] bytes into at most [chunks] contiguous ranges.
 * Remainder bytes are spread over the leading ranges so sizes differ by at most 1.
 */
fun planRanges(size: Long, chunks: Int): List<ByteRange> {
  if (size <= 0 || chunks <= 0) return emptyList()
  val n = minOf(chunks.toLong(), size)
  val base = size / n
  val remainder = size % n
  var pos = 0L
  val out = mutableListOf<ByteRange>()
  for (i in 0 until n.toInt()) {
    val len = base + if (i < remainder) 1L else 0L
    out += ByteRange(pos, pos + len - 1)
    pos += len
  }
  return out
}

/**
 * Parse the next expected byte position from an HTTP `Content-Range` header.
 * Accepts `bytes 100-199/500` and `bytes 100-199` followed by a slash-star token
 * (unknown total); returns null for invalid input.
 */
fun parseContentRange(header: String?): Long? {
  if (header.isNullOrBlank()) return null
  val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)
    .find(header.trim()) ?: return null
  return match.groupValues[2].toLongOrNull()?.plus(1)
}

/** One HLS media segment. */
data class HlsSegment(
  val uri: String,
  val durationSec: Double,
  val sequence: Int,
  val keyUri: String? = null,
  val keyIv: String? = null,
)

/** A parsed HLS media playlist. */
data class HlsPlaylist(
  val segments: List<HlsSegment>,
  val isLive: Boolean,
  val version: Int,
)

/**
 * Parse an m3u8 media playlist: EXT-X-KEY (AES-128), EXTINF, MEDIA-SEQUENCE, ENDLIST.
 * Master playlists (with EXT-X-STREAM-INF) are not handled; only media playlists.
 */
fun parseM3u8(text: String): HlsPlaylist {
  val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
  var version = 1
  var mediaSequence = 0
  var keyUri: String? = null
  var keyIv: String? = null
  var duration = 0.0
  var ended = false
  val segments = mutableListOf<HlsSegment>()
  var index = 0

  for (line in lines) {
    when {
      line.startsWith("#EXT-X-VERSION:") ->
        version = line.substringAfter(':').trim().toIntOrNull() ?: version
      line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
        mediaSequence = line.substringAfter(':').trim().toIntOrNull() ?: mediaSequence
      line.startsWith("#EXT-X-KEY:") -> {
        val attrs = line.substringAfter(':')
        keyUri = Regex("""URI="([^"]+)"""").find(attrs)?.groupValues?.getOrNull(1)
        keyIv = Regex("""IV=([^,]+)""").find(attrs)?.groupValues?.getOrNull(1)
          ?.trim()?.removePrefix("0x")
      }
      line.startsWith("#EXTINF:") ->
        duration = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
      line == "#EXT-X-ENDLIST" -> ended = true
      line.startsWith("#") -> Unit // other tags (MAP, BYTERANGE…) ignored
      else -> {
        segments += HlsSegment(
          uri = line,
          durationSec = duration,
          sequence = mediaSequence + index,
          keyUri = keyUri,
          keyIv = keyIv,
        )
        index++
        duration = 0.0
      }
    }
  }
  return HlsPlaylist(segments = segments, isLive = !ended, version = version)
}

/** Default AES IV for a segment: 32-bit big-endian sequence in the last 4 bytes, zeros before. */
fun defaultIv(sequence: Int): ByteArray {
  val iv = ByteArray(16)
  val value = sequence.toLong() and 0xFFFFFFFFL
  iv[12] = (value shr 24).toByte()
  iv[13] = (value shr 16).toByte()
  iv[14] = (value shr 8).toByte()
  iv[15] = value.toByte()
  return iv
}

/** Parse a hex IV string (optional 0x prefix) into 16 bytes. */
fun parseHexIv(hex: String): ByteArray? = runCatching {
  val normalized = hex.trim().removePrefix("0x").padStart(32, '0').take(32)
  ByteArray(16) { i -> normalized.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}.getOrNull()

private fun aesCipher(mode: Int, key: ByteArray, iv: ByteArray): Cipher {
  // Android (Conscrypt) accepts PKCS7Padding; the JVM's stock JCE only knows PKCS5Padding,
  // which is byte-equivalent for AES. Try both so the pure functions stay JVM-testable.
  val cipher = runCatching { Cipher.getInstance("AES/CBC/PKCS7Padding") }
    .getOrElse { Cipher.getInstance("AES/CBC/PKCS5Padding") }
  cipher.init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
  return cipher
}

/** AES-128-CBC padding decryption for HLS segments. */
fun decryptAes128(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray =
  aesCipher(Cipher.DECRYPT_MODE, key, iv).doFinal(data)

/** AES-128-CBC padding encryption — used by tests and local fixtures. */
fun encryptAes128(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray =
  aesCipher(Cipher.ENCRYPT_MODE, key, iv).doFinal(data)
