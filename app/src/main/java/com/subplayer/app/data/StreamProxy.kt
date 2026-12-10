package com.subplayer.app.data

import java.io.File

/**
 * Minimal HTTP range serving for "download while playing" (NeoPlayer report §13:
 * `LocalStreamProxy`). The socket loop lives in [LocalStreamProxy]; this file holds the
 * pure request/response arithmetic so the tricky 206/Range behaviour is unit-testable.
 */

/** Parsed `Range: bytes=start-end` header. */
data class HttpRange(val start: Long, val endInclusive: Long)

/**
 * Parse a Range header against a known [totalBytes].
 * Accepts `bytes=0-`, `bytes=100-199`, `bytes=-500` (suffix).
 * Returns null when the header is absent/invalid or the range is unsatisfiable.
 */
fun parseRangeHeader(header: String?, totalBytes: Long): HttpRange? {
  if (header.isNullOrBlank() || totalBytes <= 0) return null
  val value = header.trim()
  if (!value.startsWith("bytes=", ignoreCase = true)) return null
  val spec = value.substringAfter('=').trim().substringBefore(',')
  if (spec.isEmpty()) return null
  if (spec.startsWith("-")) {
    // Suffix range: last N bytes.
    val suffix = spec.drop(1).toLongOrNull() ?: return null
    if (suffix <= 0) return null
    val start = (totalBytes - suffix).coerceAtLeast(0)
    return HttpRange(start, totalBytes - 1)
  }
  val startText = spec.substringBefore('-')
  val endText = spec.substringAfter('-', "")
  val start = startText.toLongOrNull() ?: return null
  if (start >= totalBytes) return null
  val end = if (endText.isBlank()) totalBytes - 1
  else (endText.toLongOrNull() ?: return null).coerceAtMost(totalBytes - 1)
  if (end < start) return null
  return HttpRange(start, end)
}

/** Response plan for a request: which file slice and which status code. */
data class RangeResponse(
  val start: Long,
  val endInclusive: Long,
  val totalBytes: Long,
  val contentLength: Long,
  /** 206 for ranged requests, 200 for a full-body response. */
  val status: Int,
) {
  val contentRangeHeader: String?
    get() = if (status == 206) "bytes $start-$endInclusive/$totalBytes" else null
}

/**
 * Decide how to answer [rangeHeader] for a file of [totalBytes].
 * Missing/invalid header → 200 with the whole file, matching HTTP conventions.
 */
fun planRangeResponse(rangeHeader: String?, totalBytes: Long): RangeResponse {
  if (totalBytes <= 0) return RangeResponse(0, 0, 0, 0, 200)
  val range = parseRangeHeader(rangeHeader, totalBytes)
  return if (range == null) {
    RangeResponse(0, totalBytes - 1, totalBytes, totalBytes, 200)
  } else {
    RangeResponse(
      start = range.start,
      endInclusive = range.endInclusive,
      totalBytes = totalBytes,
      contentLength = range.endInclusive - range.start + 1,
      status = 206,
    )
  }
}

/**
 * Wait until [available] reports at least [need] bytes, or the download finished/failed.
 * Returns true when enough bytes are ready to serve. Used by the proxy to block a read
 * until the downloader has caught up.
 */
fun waitForBytes(
  need: Long,
  available: () -> Long,
  isActive: () -> Boolean,
  sleepMs: Long = 60L,
  maxWaitMs: Long = 30_000L,
): Boolean {
  var waited = 0L
  while (available() < need) {
    if (!isActive()) return available() >= need
    if (waited >= maxWaitMs) return false
    Thread.sleep(sleepMs)
    waited += sleepMs
  }
  return true
}

/** Content type guess from a file name; video files get a real mime type, not a wildcard. */
fun guessMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
  "mp4", "m4v" -> "video/mp4"
  "mkv" -> "video/x-matroska"
  "webm" -> "video/webm"
  "avi" -> "video/x-msvideo"
  "mov" -> "video/quicktime"
  "ts" -> "video/mp2t"
  "flv" -> "video/x-flv"
  "mp3" -> "audio/mpeg"
  "flac" -> "audio/flac"
  "m4a" -> "audio/mp4"
  "aac" -> "audio/aac"
  "wav" -> "audio/wav"
  "srt" -> "application/x-subrip"
  "vtt" -> "text/vtt"
  "ass", "ssa" -> "text/x-ssa"
  else -> "application/octet-stream"
}

/** Size of the on-disk (possibly partial) file used by the proxy. */
fun servedBytes(file: File): Long = if (file.isFile) file.length() else 0L
