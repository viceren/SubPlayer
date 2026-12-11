package com.subplayer.app.data

import android.content.Context
import java.io.File

/**
 * Editor for the user's `mpv.conf` (NeoPlayer report §7.2: `PlayerActivity` syncs
 * mpv.conf/input.conf/fonts into filesDir).
 *
 * `BaseMPVView.initialize()` only points mpv at the config dir with `config=yes`;
 * mpv then loads `<filesDir>/mpv.conf` itself on start. Writing the file is therefore
 * enough — no option juggling through the JNI layer.
 *
 * Lines are preserved as authored (comments and blanks included) so hand-edited files
 * survive a save.
 */
class MpvConfigEditor(context: Context) {

  private val configDir = context.filesDir
  private val confFile: File = File(configDir, "mpv.conf")

  /** True when a config file already exists on disk. */
  val exists: Boolean get() = confFile.isFile

  /** Raw file content, or an empty scaffold when nothing is there yet. */
  fun load(): String = if (confFile.isFile) {
    runCatching { confFile.readText() }.getOrDefault("")
  } else {
    ""
  }

  /** Write [content] back; returns false when the write failed. */
  fun save(content: String): Boolean {
    confFile.parentFile?.mkdirs()
    return runCatching {
      confFile.writeText(normalizeNewlines(content))
      true
    }.getOrDefault(false)
  }

  fun delete(): Boolean = confFile.delete()

  /** Parse into the entries a simple editor UI can bind to (see companion). */
  fun parseLines(content: String): List<MpvConfigLine> = parseForTest(content)

  /** Quick validation for the common pitfalls people hit in mpv.conf. */
  fun validate(content: String): List<String> = validateForTest(content)

  /** Well-known options shown as a cheat sheet under the editor. */
  val cheatSheet: List<Pair<String, String>> = cheatSheetForTest()

  private fun normalizeNewlines(content: String): String =
    content.replace("\r\n", "\n").replace("\r", "\n")

  companion object {
    /** Parse without needing a Context — used by the editor UI and unit tests. */
    fun parseForTest(content: String): List<MpvConfigLine> {
      val out = mutableListOf<MpvConfigLine>()
      content.lineSequence().forEach { raw ->
        val line = raw.trim()
        when {
          line.isEmpty() || line.startsWith("#") -> out += MpvConfigLine.Raw(raw)
          line.contains('=') -> {
            val key = line.substringBefore('=').trim()
            val value = line.substringAfter('=').trim()
            out += if (key.isNotEmpty()) {
              MpvConfigLine.Setting(key, value, raw)
            } else {
              MpvConfigLine.Raw(raw)
            }
          }
          else -> out += MpvConfigLine.Raw(raw)
        }
      }
      return out
    }

    fun validateForTest(content: String): List<String> {
      val issues = mutableListOf<String>()
      var lineNo = 0
      content.lineSequence().forEach { raw ->
        lineNo++
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#")) return@forEach
        if (!line.contains('=')) {
          issues += "第 $lineNo 行：应为 key=value"
          return@forEach
        }
        val key = line.substringBefore('=').trim()
        val value = line.substringAfter('=').trim()
        if (key.isEmpty()) issues += "第 $lineNo 行：键名为空"
        if (key.contains(' ')) issues += "第 $lineNo 行：键名不应含空格（$key）"
        if (value.isEmpty()) issues += "第 $lineNo 行：$key 值为空"
      }
      return issues
    }

    fun cheatSheetForTest(): List<Pair<String, String>> = listOf(
    "hwdec" to "auto-safe（硬解策略）",
    "vo" to "gpu（视频输出驱动）",
    "gpu-api" to "opengl / vulkan",
    "profile" to "fast / high-quality",
    "scale" to "ewa_lanczossharp（缩放算法）",
    "dscale" to "mitchell（下采样）",
    "cscale" to "ewa_lanczossharp（色度缩放）",
    "sigmoid-upscaling" to "yes / no",
    "deband" to "yes / no",
    "interpolation" to "yes / no（MEMC 插帧）",
    "demuxer-max-bytes" to "512MiB（缓存上限）",
    "cache-pause" to "yes / no",
    "sub-auto" to "fuzzy（字幕自动挂载）",
    "sub-font" to "字体名",
    "sub-font-size" to "字幕字号",
    "sub-ass-override" to "force / scale",
    "keep-open" to "yes / no（播完保持窗口）",
    "save-position-on-quit" to "yes / no",
  )
  }
}

/** One line of mpv.conf as the editor models it. */
sealed class MpvConfigLine {
  data class Setting(val key: String, val value: String, val raw: String) : MpvConfigLine()
  data class Raw(val raw: String) : MpvConfigLine()
}