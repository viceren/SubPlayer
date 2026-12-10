package com.subplayer.app.ai

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Downloads ASR model weights from HuggingFace on first use.
 *
 * Weights are far too large to bundle (~240MB), so they are fetched lazily. Resumable via
 * HTTP Range and verified by size (and sha256 when the manifest provides one).
 */
class AsrModelDownloader(
  private val context: Context,
  private val store: AsrModelStore = AsrModelStore(context),
  private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
    .readTimeout(300, java.util.concurrent.TimeUnit.SECONDS)
    .build(),
) {
  companion object {
    private const val TAG = "AsrDownloader"
  }

  /**
   * Download whatever is missing for [model]. [onProgress] gets 0f..1f across all files.
   */
  suspend fun download(
    model: AsrModel,
    onProgress: (Float) -> Unit = {},
  ): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val total = store.totalBytes(model)
      var completed = 0L

      for (spec in model.files) {
        val target = store.fileFor(model, spec.name)
        // A same-size file is considered complete (size is our integrity check).
        if (target.isFile && target.length() == spec.exactSize) {
          completed += spec.exactSize
          onProgress((completed.toFloat() / total).coerceIn(0f, 1f))
          continue
        }

        val url = store.urlFor(model, spec.name)
        val existing = if (target.isFile) target.length() else 0L
        val request = Request.Builder()
          .url(url)
          .apply { if (existing > 0) header("Range", "bytes=$existing-") }
          .build()

        client.newCall(request).execute().use { response ->
          if (!response.isSuccessful) error("下载失败 HTTP ${response.code}（${spec.name}）")
          val body = response.body ?: error("响应为空")
          val appending = existing > 0 && response.code == 206

          body.byteStream().use { input ->
            File(target.parentFile, spec.name + ".part").let { part ->
              if (!appending && part.exists()) part.delete()
              part.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                  val read = input.read(buffer)
                  if (read <= 0) break
                  output.write(buffer, 0, read)
                  completed += read
                  onProgress((completed.toFloat() / total).coerceIn(0f, 1f))
                }
                output.flush()
              }
              if (part.length() != spec.exactSize) {
                error("文件大小不符：${spec.name} 期望 ${spec.exactSize} 实际 ${part.length()}")
              }
              if (spec.sha256.isNotBlank() && !verifySha256(part, spec.sha256)) {
                part.delete()
                error("校验失败：${spec.name}")
              }
              if (target.exists()) target.delete()
              if (!part.renameTo(target)) error("无法写入 ${spec.name}")
            }
          }
        }
        Log.d(TAG, "downloaded ${spec.name} (${spec.exactSize} bytes)")
      }
      onProgress(1f)
    }
  }

  private fun verifySha256(file: File, expected: String): Boolean = runCatching {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buffer = ByteArray(64 * 1024)
      while (true) {
        val read = input.read(buffer)
        if (read <= 0) break
        digest.update(buffer, 0, read)
      }
    }
    digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
  }.getOrDefault(false)
}
