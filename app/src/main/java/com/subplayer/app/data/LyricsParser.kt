package com.subplayer.app.data

/**
 * Lyrics parsing (NeoPlayer report §12.3: LRC + QRC word-by-word + bilingual).
 * Pure JVM functions; the player only needs ordered cues with optional word timings.
 */

/** One timed lyric line. */
data class LyricLine(
  val timeMs: Long,
  val text: String,
  /** Word-level timings for QRC: (charIndex, timeMs). Empty for plain LRC. */
  val wordTimings: List<Pair<Int, Long>> = emptyList(),
)

/** Parse standard LRC timestamps [mm:ss.xx] or [mm:ss:xx] at line start. */
fun parseLrc(text: String): List<LyricLine> {
  val out = mutableListOf<LyricLine>()
  val ts = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]""")
  for (line in text.lineSequence()) {
    val matches = ts.findAll(line).toList()
    if (matches.isEmpty()) continue
    val content = ts.replace(line, "").trim()
    if (content.isEmpty()) continue
    for (m in matches) {
      val min = m.groupValues[1].toLongOrNull() ?: continue
      val sec = m.groupValues[2].toLongOrNull() ?: continue
      val fracRaw = m.groupValues[3]
      val frac = if (fracRaw.isEmpty()) 0L else {
        // 1 digit = tenths, 2 = hundredths, 3 = milliseconds.
        when (fracRaw.length) {
          1 -> fracRaw.toLong() * 100L
          2 -> fracRaw.toLong() * 10L
          else -> fracRaw.toLong()
        }
      }
      out += LyricLine(min * 60_000L + sec * 1000L + frac, content)
    }
  }
  return out.sortedBy { it.timeMs }
}

/** QRC word timing tag: <ms,ms,duration>char. */
private val qrcWord = Regex("""<(\d+),(\d+),\d+>([^<]*)""")

/** Parse QRC lyrics (逐字), falling back to plain text timing when no word tags. */
fun parseQrc(text: String): List<LyricLine> {
  val out = mutableListOf<LyricLine>()
  val lineRe = Regex("""\[(\d+),(\d+)\](.*)""")
  for (line in text.lineSequence()) {
    val m = lineRe.find(line.trim()) ?: continue
    val timeMs = (m.groupValues[1].toLongOrNull() ?: continue) * 1000L +
      (m.groupValues[2].toLongOrNull() ?: 0L)
    val body = m.groupValues[3]
    // Strip trailing [offset:..] metadata and word tags to build the display text.
    val content = body.replace(qrcWord) { it.groupValues[3] }.trim()
    val words = mutableListOf<Pair<Int, Long>>()
    var charIndex = 0
    for (wm in qrcWord.findAll(body)) {
      // QRC word tag = <startMs, durationMs, reserved>; the first field is already ms.
      val at = wm.groupValues[1].toLongOrNull() ?: 0L
      words += charIndex to at
      charIndex += wm.groupValues[3].length
    }
    if (content.isNotEmpty()) out += LyricLine(timeMs, content, words)
  }
  return out.sortedBy { it.timeMs }
}

/**
 * Merge two lyric tracks (e.g. original + translated) into bilingual cue text.
 * Lines are paired by nearest timestamp within [toleranceMs].
 */
fun mergeBilingual(
  primary: List<LyricLine>,
  secondary: List<LyricLine>,
  toleranceMs: Long = 1500L,
): List<LyricLine> {
  if (secondary.isEmpty()) return primary
  val consumed = BooleanArray(secondary.size)
  return primary.map { line ->
    var bestIdx = -1
    var bestDelta = toleranceMs + 1
    for (i in secondary.indices) {
      if (consumed[i]) continue
      val delta = kotlin.math.abs(secondary[i].timeMs - line.timeMs)
      if (delta < bestDelta) {
        bestDelta = delta
        bestIdx = i
      }
    }
    if (bestIdx >= 0 && bestDelta <= toleranceMs) {
      consumed[bestIdx] = true
      line.copy(text = "${line.text}\n${secondary[bestIdx].text}")
    } else line
  }
}

/** Find the active lyric line at [positionMs]; returns null before the first cue. */
fun activeLyric(lines: List<LyricLine>, positionMs: Long): LyricLine? =
  lines.lastOrNull { it.timeMs <= positionMs }
