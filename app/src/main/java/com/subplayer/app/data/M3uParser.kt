package com.subplayer.app.data

import androidx.core.content.edit

import java.io.BufferedReader
import java.io.StringReader

/** One IPTV channel parsed from an M3U playlist. */
data class ChannelItem(
  val name: String,
  val url: String,
  val group: String,
  val logo: String?,
)

/** Extremely small M3U/M3U8 parser: #EXTINF plus the URL line that follows. */
object M3uParser {

  fun parse(text: String): List<ChannelItem> {
    val result = mutableListOf<ChannelItem>()
    var pendingName: String? = null
    var pendingGroup: String = ""
    var pendingLogo: String? = null

    BufferedReader(StringReader(text)).useLines { lines ->
      for (raw in lines) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        if (line.startsWith("#EXTINF")) {
          // #EXTINF:-1 tvg-logo="url" group-title="新闻",CCTV-1
          pendingName = line.substringAfterLast(',', "").ifBlank { null }
          pendingLogo = extractAttr(line, "tvg-logo")
          pendingGroup = extractAttr(line, "group-title") ?: ""
        } else if (!line.startsWith("#")) {
          val name = pendingName ?: line.substringAfterLast('/').substringBefore('?')
          result += ChannelItem(
            name = name,
            url = line,
            group = pendingGroup,
            logo = pendingLogo,
          )
          pendingName = null
          pendingGroup = ""
          pendingLogo = null
        }
      }
    }
    return result
  }

  private fun extractAttr(line: String, key: String): String? {
    val regex = Regex("$key=\"([^\"]*)\"")
    return regex.find(line)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
  }
}

/** Persistence for locally imported M3U playlists (URL or raw text). */
class ChannelStore(private val context: android.content.Context) {
  private val prefs = context.getSharedPreferences("iptv_channels", android.content.Context.MODE_PRIVATE)

  fun raw(): String? = prefs.getString(KEY, null)

  fun save(text: String) {
    prefs.edit { putString(KEY, text) }
  }

  fun clear() {
    prefs.edit { remove(KEY) }
  }

  private companion object {
    const val KEY = "m3u_text"
  }
}
