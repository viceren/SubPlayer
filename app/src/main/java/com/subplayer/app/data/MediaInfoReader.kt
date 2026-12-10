package com.subplayer.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Technical media information via MediaInfoLib (NeoPlayer report §7.4 `MediaInfoActivity`).
 *
 * `net.mediaarea.mediainfo.lib.MediaInfo` is a JNI wrapper around MediaInfoLib; it wants a
 * raw file descriptor, so `content://` URIs are detached before opening.
 */
object MediaInfoReader {

  /** Human-readable MediaInfo report for [uri], wrapped in a small header/footer. */
  suspend fun describe(
    context: Context,
    uri: Uri,
    displayName: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val pfd = context.contentResolver.openFileDescriptor(uri, "r")
        ?: error("无法打开文件")
      val fd = pfd.detachFd()
      val mediaInfo = net.mediaarea.mediainfo.lib.MediaInfo()
      try {
        mediaInfo.Open(fd, displayName)
        mediaInfo.Option("Inform", "Text")
        val body = mediaInfo.Inform().orEmpty()

        buildString {
          appendLine("=".repeat(56))
          appendLine("媒体信息 · $displayName")
          appendLine("=".repeat(56))
          appendLine()
          if (body.isBlank()) appendLine("（MediaInfo 未返回内容）") else append(body)
          appendLine()
        }
      } finally {
        runCatching { mediaInfo.Close() }
        runCatching { pfd.close() }
      }
    }
  }
}
