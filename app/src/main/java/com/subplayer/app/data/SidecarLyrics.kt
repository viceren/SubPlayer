package com.subplayer.app.data

import java.io.File

/**
 * Sidecar lyrics discovery (NeoPlayer report §12.3: Local lyrics rank above network
 * sources in `LyricOrder`). Looks for a same-stem `.lrc` / `.qrc` / `.txt` next to the
 * audio file, mirroring how [SidecarSubtitles] finds subtitles.
 */
object SidecarLyrics {

  private val EXTENSIONS = listOf("lrc", "qrc", "txt")

  /** Candidate file names for a track named [audioFileName], in priority order. */
  fun candidateNames(audioFileName: String): List<String> {
    val stem = audioFileName.substringBeforeLast('.', audioFileName)
    if (stem.isEmpty()) return emptyList()
    return EXTENSIONS.map { "$stem.$it" }
  }

  /**
   * Find a lyrics file for [audioFile]; exact stem first, then language-suffixed
   * siblings (e.g. `Song.zh.lrc`), shortest name first.
   */
  fun findFor(audioFile: File): File? {
    val dir = audioFile.parentFile ?: return null
    val stem = audioFile.nameWithoutExtension
    if (stem.isEmpty()) return null

    for (name in candidateNames(audioFile.name)) {
      val candidate = File(dir, name)
      if (candidate.isFile && candidate.canRead()) return candidate
    }

    val siblings = dir.listFiles { child ->
      child.isFile &&
        child.name.startsWith("$stem.") &&
        child.extension.lowercase() in EXTENSIONS
    }.orEmpty()

    return siblings.minByOrNull { it.name.length }
  }

  /** Load and parse lyrics for [audioFile]; returns an empty list when none exist. */
  fun loadFor(audioFile: File): List<LyricLine> {
    val file = findFor(audioFile) ?: return emptyList()
    val text = runCatching { file.readText() }.getOrNull() ?: return emptyList()
    return parseAnyLyrics(text)
  }
}

/** Parse lyrics regardless of format (QRC word tags vs plain LRC). */
fun parseAnyLyrics(text: String): List<LyricLine> {
  val looksQrc = Regex("""\[\d+,\d+\]""").containsMatchIn(text)
  val parsed = if (looksQrc) parseQrc(text) else parseLrc(text)
  return parsed.ifEmpty { parseLrc(text) }.ifEmpty { parseQrc(text) }
}
