package com.subplayer.app.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * Resumable single-file HTTP downloader (NeoPlayer report §13 `DirectChunkEngine`).
 *
 * Behaviour that matters for playback-grade downloads:
 * - `.part` suffix while writing, renamed only on success (never a truncated "mp4");
 * - `Range: bytes=N-` resume when the server answers 206, full restart on 200;
 * - cancellation is cooperative but the file is kept so a later run resumes.
 */
class DirectDownloader(
  private val client: OkHttpClient = defaultClient(),
) {
  companion object {
    private const val TAG = "DirectDownloader"
    private const val PROGRESS_STEP_MS = 500L
    private const val BUFFER = 64 * 1024

    private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
      .connectTimeout(30, TimeUnit.SECONDS)
      .readTimeout(300, TimeUnit.SECONDS)
      .build()
  }

  data class Progress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    /** 0f..1f; negative total means "unknown length" (chunked server). */
    val fraction: Float,
  )

  /**
   * Download [url] into [target]. [onProgress] is throttled to ~2 calls/sec so large
   * transfers do not flood the UI; it always receives a final call.
   */
  suspend fun download(
    url: String,
    target: File,
    headers: Map<String, String> = emptyMap(),
    onProgress: (Progress) -> Unit = {},
  ): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      target.parentFile?.mkdirs()
      val partFile = File(target.parentFile, target.name + ".part")
      var existing = if (partFile.isFile) partFile.length() else 0L
      if (existing < 0) existing = 0L

      var lastReport = 0L
      fun report(downloaded: Long, total: Long) {
        val now = System.currentTimeMillis()
        if (now - lastReport >= PROGRESS_STEP_MS || downloaded == total) {
          lastReport = now
          val fraction = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else -1f
          onProgress(Progress(downloaded, total, fraction))
        }
      }

      report(existing, -1L)

      val request = Request.Builder()
        .url(url)
        .apply {
          headers.forEach { (name, value) -> header(name, value) }
          if (existing > 0) header("Range", "bytes=$existing-")
        }
        .build()

      client.newCall(request).execute().use { response ->
        if (response.code == 416) {
          // Range outside the file: our cached length is stale — restart from scratch.
          existing = 0
        } else if (!response.isSuccessful) {
          error("下载失败 HTTP ${response.code}")
        }

        // A 200 means the server ignored Range (or the file is complete); restart cleanly.
        if (response.code == 200) existing = 0L
        // A 206 with no bytes means the cached part is already complete.
        else if (response.code == 204) {
          finish(partFile, target, response.body?.contentLength() ?: existing)
          report(partFile.length(), partFile.length())
          return@runCatching
        }

        val body = response.body ?: error("响应为空")
        val total = when {
          body.contentLength() >= 0 -> existing + body.contentLength()
          else -> -1L
        }
        // Content-Range: bytes start-end/total is authoritative when present.
        val declaredTotal = parseContentRange(response.header("Content-Range"))
        val expectedTotal = if (declaredTotal != null) declaredTotal else total

        report(existing, expectedTotal)

        RandomAccessFile(partFile, "rw").use { raf ->
          raf.seek(existing)
          body.byteStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
              currentCoroutineContext().ensureActive()
              val read = input.read(buffer)
              if (read <= 0) break
              raf.write(buffer, 0, read)
              existing += read
              report(existing, expectedTotal)
            }
          }
          raf.fd.sync()
        }

        if (expectedTotal >= 0 && existing < expectedTotal) {
          error("连接提前结束（$existing/$expectedTotal）")
        }
        finish(partFile, target, expectedTotal)
        report(existing, expectedTotal)
      }
    }
  }

  /** Rename the completed temp file into place, replacing any previous target. */
  private fun finish(partFile: File, target: File, expectedTotal: Long) {
    if (expectedTotal >= 0 && partFile.length() != expectedTotal) {
      Log.w(TAG, "size mismatch: ${partFile.length()} vs $expectedTotal")
    }
    if (target.exists() && !target.delete()) {
      error("无法替换 ${target.name}")
    }
    if (!partFile.renameTo(target)) error("无法写入 ${target.name}")
  }
}