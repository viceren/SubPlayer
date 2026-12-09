package com.subplayer.app.data

/**
 * Lightweight danmaku (bullet comment) parser for the common XML and JSON shapes.
 * Kept deliberately small: only time, text and color are used by the renderer.
 */
data class DanmakuItem(
  val timeMs: Long,
  val text: String,
  val color: Int = 0xFFFFFFFF.toInt(),
)

object DanmakuParser {

  /** Bilibili-style XML: <d p="time,mode,fontsize,color,...">text</d> */
  fun parseXml(xml: String): List<DanmakuItem> {
    val regex = Regex("<d\\s+p=\"([^\"]+)\"[^>]*>(.*?)</d>", RegexOption.DOT_MATCHES_ALL)
    return regex.findAll(xml).mapNotNull { match ->
      val params = match.groupValues[1].split(',')
      val seconds = params.firstOrNull()?.toFloatOrNull() ?: return@mapNotNull null
      // p = time, mode, fontsize, color, ... — color is index 3 (an int in ARGB order).
      val color = params.getOrNull(3)?.toIntOrNull()?.let { (0xFF000000.toInt() or it) }
        ?: 0xFFFFFFFF.toInt()
      val text = decodeXml(match.groupValues[2])
      if (text.isBlank()) null else DanmakuItem((seconds * 1000).toLong(), text, color)
    }.sortedBy { it.timeMs }.toList()
  }

  /** JSON array without Android org.json, so it runs on the JVM: [{"time":..,"text":"..","color":..}] */
  fun parseJson(json: String): List<DanmakuItem> {
    val trimmed = json.trim()
    if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) return emptyList()
    // Minimal tokenizer: split top-level objects by }, skip non-object tokens.
    val result = mutableListOf<DanmakuItem>()
    val body = trimmed.substring(1, trimmed.length - 1)
    body.splitToSequence("}").forEach { chunk ->
      val objText = chunk.substringAfter("{", "").trim()
      if (objText.isEmpty()) return@forEach
      val seconds = keyValue(objText, "time") ?: keyValue(objText, "t") ?: return@forEach
      val text = keyValue(objText, "text") ?: keyValue(objText, "c") ?: return@forEach
      val colorRaw = (keyValue(objText, "color") ?: keyValue(objText, "c_color") ?: "16777215")
        .toLongOrNull() ?: 16777215L
      result += DanmakuItem(
        timeMs = ((seconds.toDoubleOrNull() ?: 0.0) * 1000.0).toLong(),
        text = text.trim('"'),
        color = (0xFF000000L or colorRaw).toInt(),
      )
    }
    return result.sortedBy { it.timeMs }
  }

  /** Pull `"key": value` out of a tiny object fragment; values may be quoted strings or numbers. */
  private fun keyValue(fragment: String, key: String): String? {
    // Match either a quoted string value or a bare number.
    val pattern = Regex("\"$key\"\\s*:\\s*(\"([^\"]*)\"|([-\\d.]+))")
    val match = pattern.find(fragment) ?: return null
    val quoted = match.groupValues[2]
    val number = match.groupValues[3]
    return if (quoted.isNotEmpty() || match.groupValues[1].startsWith("\"")) {
      quoted
    } else {
      number
    }
  }

  fun parse(content: String): List<DanmakuItem> = when {
    content.trimStart().startsWith("<") -> parseXml(content)
    content.trimStart().startsWith("[") -> parseJson(content)
    else -> emptyList()
  }

  private fun decodeXml(text: String): String = text
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&amp;", "&")
    .replace("&quot;", "\"")
    .replace("&apos;", "'")
}
