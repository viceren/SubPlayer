package com.replica.core.network.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

/** 一行歌词（时间毫秒 + 文本）。 */
data class LyricLine(val timeMs: Long, val text: String)

/**
 * LRClib 歌词客户端（SPEC 9.3）：公开 API，无需 key。
 * `GET /api/get?track_name=..&artist_name=..&album_name=..&duration=..` 返回 `syncedLyrics`（LRC）。
 */
class LrcLibClient(private val okHttp: OkHttpClient = OkHttpClient()) {

    suspend fun fetch(track: String, artist: String, album: String = "", durationSec: Int = 0): String? =
        withContext(Dispatchers.IO) {
            val url = buildString {
                append("https://api.lrclib.net/api/get?track_name=${enc(track)}&artist_name=${enc(artist)}")
                if (album.isNotBlank()) append("&album_name=${enc(album)}")
                if (durationSec > 0) append("&duration=$durationSec")
            }
            val req = Request.Builder().url(url).header("User-Agent", "SubPlayer/1.0").get().build()
            runCatching {
                okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val text = resp.body?.string().orEmpty()
                    val obj = json.parseToJsonElement(text).jsonObject
                    obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull
                        ?: obj["plainLyrics"]?.jsonPrimitive?.contentOrNull
                }
            }.getOrNull()
        }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")

        /**
         * 纯函数：解析 LRC 文本。支持 multiple timestamps `[mm:ss.xx]text` / `[mm:ss:xx]`
         * 与 `[00:00.00]` 前缀元信息行（跳过非时间行）。
         */
        fun parse(lrc: String): List<LyricLine> {
            val result = mutableListOf<LyricLine>()
            val lineRegex = Regex("\\[(\\d{1,3}):(\\d{2})[.:](\\d{1,3})\\]")
            lrc.lineSequence().forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty()) return@forEach
                val matches = lineRegex.findAll(line).toList()
                if (matches.isEmpty()) return@forEach
                val text = line.substringAfterLast(']').trim()
                matches.forEach { m ->
                    val min = m.groupValues[1].toLong()
                    val sec = m.groupValues[2].toLong()
                    val fracRaw = m.groupValues[3]
                    val frac = if (fracRaw.length >= 3) fracRaw.substring(0, 2).toLong()
                    else fracRaw.padEnd(2, '0').toLong()
                    val timeMs = min * 60_000 + sec * 1000 + frac * 10
                    result += LyricLine(timeMs, text)
                }
            }
            return result.sortedBy { it.timeMs }
        }
    }
}
