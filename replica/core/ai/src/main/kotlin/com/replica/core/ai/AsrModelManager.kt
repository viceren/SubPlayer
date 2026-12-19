package com.replica.core.ai

import com.replica.core.common.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 端侧 ASR 模型管理器（复刻文档 10.1）：按需下载、校验、删除。
 *
 * 模型体积数百 MB，**禁止随包发布**；这里只管文件的生命周期，
 * 真正的推理在 sherpa-onnx native 层（需 NDK，另立里程碑）。
 *
 * 设计要点（都有单测覆盖）：
 * - 只下载到 app 专属目录（无需存储权限）；
 * - 下载写 `.part` 临时文件，成功后原子改名 —— 中途取消不留半成品；
 * - 下载后校验 SHA-256（模型元数据里带校验和时）；
 * - Wi-Fi 限制：调用方传 `onWifi`，非 Wi-Fi 时拒绝大文件下载（用户可显式覆盖）；
 * - 取消用 [cancel]，二次下载会先删掉旧 `.part`。
 */
class AsrModelManager(
    private val modelsDir: File,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder().build(),
) {

    /** 下载结果。 */
    sealed interface DownloadResult {
        data class Ok(val file: File, val bytes: Long) : DownloadResult
        data class Failure(val reason: String) : DownloadResult
        data object Cancelled : DownloadResult
    }

    data class DownloadRequest(
        val model: AsrModel,
        val url: String,
        val expectedSha256: String? = null,
        /** 非 Wi-Fi 时是否仍允许下载（大文件默认拒绝）。 */
        val allowMetered: Boolean = false,
    )

    private val cancelled = java.util.concurrent.ConcurrentHashMap<String, AtomicBoolean>()

    /** 在 download() 建立旗标之前就被 cancel() 的模型：记住，开跑时立刻中止。 */
    private val preCancelled = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** 已下载到本地的模型文件。 */
    fun localFile(model: AsrModel): File = File(modelsDir, model.fileName)

    fun isDownloaded(model: AsrModel): Boolean {
        val f = localFile(model)
        return f.exists() && f.length() > 0L && !File(modelsDir, "${model.fileName}.part").exists()
    }

    fun downloadedBytes(): Long = modelsDir.listFiles()?.sumOf { it.length() } ?: 0L

    fun cancel(modelId: String) {
        val flag = cancelled[modelId]
        if (flag != null) flag.set(true) else preCancelled.add(modelId)
    }

    /** 下载模型（带进度回调）。 */
    suspend fun download(
        request: DownloadRequest,
        onWifi: () -> Boolean = { true },
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> },
    ): DownloadResult = withContext(Dispatchers.IO) {
        val model = request.model
        if (!request.allowMetered && !onWifi()) {
            return@withContext DownloadResult.Failure("当前非 Wi-Fi，模型约 ${model.approximateBytes / 1_048_576} MB，请在 Wi-Fi 下下载")
        }
        val url = DownloadLogic.normalizeUrl(request.url)
            ?: return@withContext DownloadResult.Failure("模型下载地址无效（仅 http/https）")

        val flag = AtomicBoolean(false)
        if (preCancelled.remove(model.id)) {
            return@withContext DownloadResult.Cancelled
        }
        cancelled[model.id] = flag
        val finalFile = localFile(model)
        val partFile = File(modelsDir, "${model.fileName}.part")
        try {
            modelsDir.mkdirs()
            if (partFile.exists()) partFile.delete()

            val req = Request.Builder().url(url).get().build()
            okHttpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext DownloadResult.Failure("HTTP ${response.code}")
                }
                val body = response.body ?: return@withContext DownloadResult.Failure("空响应")
                val total = body.contentLength()
                var downloaded = 0L
                FileOutputStream(partFile).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (flag.get()) return@withContext DownloadResult.Cancelled
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                    }
                }
                if (total > 0 && downloaded != total) {
                    return@withContext DownloadResult.Failure("下载不完整：$downloaded/$total")
                }
            }

            // 校验 SHA-256（大小写不敏感）
            if (request.expectedSha256 != null) {
                val actual = sha256(partFile)
                if (!actual.equals(request.expectedSha256, ignoreCase = true)) {
                    partFile.delete()
                    return@withContext DownloadResult.Failure("校验失败：期望 ${request.expectedSha256.take(8)}… 实际 ${actual.take(8)}…")
                }
            }

            if (finalFile.exists() && !finalFile.delete()) {
                partFile.delete()
                return@withContext DownloadResult.Failure("无法替换旧模型文件")
            }
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            DownloadResult.Ok(finalFile, finalFile.length())
        } catch (e: Exception) {
            AppLog.w(TAG, "download ${model.id} failed", e)
            DownloadResult.Failure(e.message ?: "下载失败")
        } finally {
            cancelled.remove(model.id)
        }
    }

    /** 删除已下载的模型（含半成品）。 */
    fun delete(model: AsrModel): Boolean {
        val final = localFile(model)
        val part = File(modelsDir, "${model.fileName}.part")
        var ok = true
        if (final.exists()) ok = final.delete()
        if (part.exists()) ok = part.delete() && ok
        return ok
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val TAG = "AsrModelManager"
    }
}

/** 供 AsrModelManager 用的 URL 校验（与 app 下载中心同语义，纯逻辑）。 */
internal object DownloadLogic {
    fun normalizeUrl(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        return runCatching { java.net.URI(trimmed) }
            .getOrNull()
            ?.takeIf { !it.host.isNullOrBlank() }
            ?.toString()
    }
}
