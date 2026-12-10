package com.subplayer.app.data

/**
 * Subtitle cache bookkeeping (mirrors NeoPlayer's `subtitle_cache` policy: keep the
 * most recently used N files, drop the rest).
 *
 * The pruning decision is a pure function so it can be unit-tested on the JVM;
 * [SubtitleCache] only adds the file-system side effects.
 */
data class SubtitleCacheEntry(
  val fileName: String,
  /** Epoch millis of the last access/use. */
  val accessTime: Long,
)

/**
 * Returns the entries that should be deleted so at most [maxEntries] remain,
 * keeping the most recently accessed ones.
 */
fun pruneSubtitleCache(
  entries: List<SubtitleCacheEntry>,
  maxEntries: Int,
): List<SubtitleCacheEntry> {
  if (maxEntries < 0) return emptyList()
  if (entries.size <= maxEntries) return emptyList()
  val keep = entries
    .sortedByDescending { it.accessTime }
    .take(maxEntries)
    .map { it.fileName }
    .toSet()
  return entries.filterNot { it.fileName in keep }
}

/**
 * On-disk subtitle cache: copies picked/downloaded subtitles into `filesDir/subtitle_cache`
 * and prunes old entries.
 */
class SubtitleCache(private val rootDir: java.io.File) {

  private val dir: java.io.File
    get() = rootDir.apply { if (!exists()) mkdirs() }

  /** Copy [source] into the cache under a timestamped name; returns the cached file. */
  fun put(source: java.io.File, displayName: String): java.io.File? {
    if (!source.isFile) return null
    val sanitized = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(80)
    val target = java.io.File(dir, "${System.currentTimeMillis()}_$sanitized")
    return runCatching {
      source.inputStream().use { input ->
        target.outputStream().use { output -> input.copyTo(output) }
      }
      target
    }.getOrNull()
  }

  fun entries(): List<SubtitleCacheEntry> =
    dir.listFiles()
      ?.filter { it.isFile }
      ?.map { SubtitleCacheEntry(it.name, it.lastModified()) }
      .orEmpty()

  /** Drop everything beyond [maxEntries] (most recently used survive). */
  fun prune(maxEntries: Int): Int {
    val doomed = pruneSubtitleCache(entries(), maxEntries)
    var removed = 0
    doomed.forEach { entry ->
      if (java.io.File(dir, entry.fileName).delete()) removed++
    }
    return removed
  }

  fun clear(): Int {
    val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
    return files.count { it.delete() }
  }
}
