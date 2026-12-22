package com.replica.core.ai

import com.replica.core.common.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 端侧 ASR 模型包管理器（sherpa-onnx 官方 tar.bz2 模型包）。
 *
 * 与 [AsrModelManager]（单文件下载）不同，端侧推理需要一整个模型目录
 * （onnx 模型 + tokens.txt 等）。这里负责：
 * - 下载 `.tar.bz2` 到 app 专属目录（`.part` 临时文件，可取消）；
 * - 解压到 `modelsDir/<model.id>/`，**只保留顶层目录下的模型文件**
 *   （`*.onnx` 与 `tokens.txt`），跳过 `test_wavs/` 等示例与脚本，节省空间；
 * - 解压前做路径穿越防护（拒绝 `..`/绝对路径/空名），解压到临时目录成功后再替换旧目录；
 * - 下载后可选 SHA-256 校验；非 Wi-Fi 默认拒绝大文件；
 * - 删除模型目录。
 *
 * 模型包体积 78 MB ~ 1 GB，禁止随包发布。
 */
class AsrModelPackManager(
    private val modelsDir: File,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder().build(),
) {

    sealed interface InstallResult {
        data class Ok(val dir: File, val bytes: Long) : InstallResult
        data class Failure(val reason: String) : InstallResult
        data object Cancelled : InstallResult
    }

    private val cancelled = ConcurrentHashMap<String, AtomicBoolean>()
    private val preCancelled = ConcurrentHashMap.newKeySet<String>()

    /** 模型安装目录：`modelsDir/<id>/`。 */
    fun installedDir(model: AsrModel): File = File(modelsDir, model.id)

    /** 模型目录里必须存在的文件（相对目录）。 */
    fun requiredFiles(model: AsrModel): List<String> = when (model.engine) {
        AsrEngine.SENSE_VOICE, AsrEngine.PARAFORMER -> listOf("model.int8.onnx", "tokens.txt")
        AsrEngine.MOONSHINE -> listOf(
            "encode.int8.onnx", "cached_decode.int8.onnx", "uncached_decode.int8.onnx",
            "preprocess.onnx", "tokens.txt",
        )
        AsrEngine.REAZON_SPEECH -> listOf(
            "encoder-epoch-99-avg-1.int8.onnx",
            "decoder-epoch-99-avg-1.int8.onnx",
            "joiner-epoch-99-avg-1.int8.onnx",
            "tokens.txt",
        )
        AsrEngine.STREAMING_ZIPFORMER_ZH -> listOf(
            "ctc-epoch-30-avg-3-chunk-16-left-128.int8.onnx",
            "tokens.txt",
        )
        null -> emptyList()
    }

    /** 是否已安装（模型目录存在、必需文件非空、且至少有一个 onnx 模型文件）。 */
    fun isInstalled(model: AsrModel): Boolean {
        if (model.engine == null) return false
        val dir = installedDir(model)
        if (!dir.isDirectory) return false
        return requiredFiles(model).all { f -> File(dir, f).let { it.isFile && it.length() > 0L } }
    }

    fun installedModels(): List<AsrModel> = AsrModelCatalog.all.filter { isInstalled(it) }

    fun installedBytes(): Long = AsrModelCatalog.all
        .filter { isInstalled(it) }
        .sumOf { m -> installedDir(m).walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    fun cancel(modelId: String) {
        val flag = cancelled[modelId]
        if (flag != null) flag.set(true) else preCancelled.add(modelId)
    }

    /**
     * 下载并安装模型包。
     * @param url tar.bz2 的 http(s) 地址
     * @param onProgress (已下载字节, 总字节)，总字节未知时为 0
     */
    suspend fun install(
        model: AsrModel,
        url: String,
        expectedSha256: String? = null,
        allowMetered: Boolean = false,
        onWifi: () -> Boolean = { true },
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> },
    ): InstallResult = withContext(Dispatchers.IO) {
        if (model.engine == null) return@withContext InstallResult.Failure("该模型暂不支持端侧推理")
        if (!allowMetered && !onWifi()) {
            return@withContext InstallResult.Failure("当前非 Wi-Fi，模型约 ${model.approximateBytes / 1_048_576} MB，请在 Wi-Fi 下下载")
        }
        val normalized = DownloadLogic.normalizeUrl(url)
            ?: return@withContext InstallResult.Failure("模型下载地址无效（仅 http/https）")

        val flag = AtomicBoolean(false)
        if (preCancelled.remove(model.id)) return@withContext InstallResult.Cancelled
        cancelled[model.id] = flag

        val partFile = File(modelsDir, "${model.id}.tar.bz2.part")
        val tempDir = File(modelsDir, "${model.id}.tmp")
        try {
            modelsDir.mkdirs()
            partFile.delete()
            val req = Request.Builder().url(normalized).get().build()
            okHttpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext InstallResult.Failure("HTTP ${response.code}")
                }
                val body = response.body ?: return@withContext InstallResult.Failure("空响应")
                val total = body.contentLength()
                var downloaded = 0L
                FileOutputStream(partFile).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            if (flag.get()) return@withContext InstallResult.Cancelled
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                    }
                }
                if (total > 0 && downloaded != total) {
                    return@withContext InstallResult.Failure("下载不完整：$downloaded/$total")
                }
            }
            if (expectedSha256 != null) {
                val actual = sha256(partFile)
                if (!actual.equals(expectedSha256, ignoreCase = true)) {
                    return@withContext InstallResult.Failure("校验失败：期望 ${expectedSha256.take(8)}… 实际 ${actual.take(8)}…")
                }
            }

            // 解压到临时目录；只保留顶层目录下的模型文件（*.onnx / tokens.txt）
            tempDir.deleteRecursively()
            tempDir.mkdirs()
            val ok = extractModelFiles(partFile, tempDir, flag)
            if (!ok) return@withContext InstallResult.Cancelled
            val installed = checkRequired(tempDir, model)
            if (!installed) {
                tempDir.deleteRecursively()
                return@withContext InstallResult.Failure("模型包内容不完整（缺少 ${requiredFiles(model).joinToString("/")}）")
            }
            val finalDir = installedDir(model)
            if (finalDir.exists() && !finalDir.deleteRecursively()) {
                tempDir.deleteRecursively()
                return@withContext InstallResult.Failure("无法替换旧模型目录")
            }
            if (!tempDir.renameTo(finalDir)) {
                tempDir.copyRecursively(finalDir, overwrite = true)
                tempDir.deleteRecursively()
            }
            InstallResult.Ok(finalDir, finalDir.walkTopDown().filter { it.isFile }.sumOf { it.length() })
        } catch (e: Exception) {
            AppLog.w(TAG, "install ${model.id} failed", e)
            InstallResult.Failure(e.message ?: "安装失败")
        } finally {
            cancelled.remove(model.id)
            partFile.delete()
            if (tempDir.exists()) tempDir.deleteRecursively()
        }
    }

    /** 删除模型目录（含未完成的临时文件）。 */
    fun delete(model: AsrModel): Boolean {
        val dir = installedDir(model)
        val part = File(modelsDir, "${model.id}.tar.bz2.part")
        val tmp = File(modelsDir, "${model.id}.tmp")
        var ok = true
        if (dir.exists()) ok = dir.deleteRecursively() && ok
        if (part.exists()) ok = part.delete() && ok
        if (tmp.exists()) ok = tmp.deleteRecursively() && ok
        return ok
    }

    /** 解压 tar.bz2 的顶层模型文件到 [destDir]；返回 false 表示被取消。 */
    internal fun extractModelFiles(archive: File, destDir: File, flag: AtomicBoolean? = null): Boolean {
        BufferedInputStream(FileInputStream(archive)).use { raw ->
            BZip2CompressorInputStream(raw, true).use { bz ->
                TarArchiveInputStream(bz).use { tar ->
                    while (true) {
                        if (flag?.get() == true) return false
                        val entry = tar.nextEntry ?: break
                        if (!entry.isFile) continue
                        val name = entry.name.replace('\\', '/').removePrefix("./")
                        val parts = name.split('/').filter { it.isNotEmpty() }
                        // 拒绝包含 .. 的路径段（路径穿越）
                        if (parts.any { it == ".." }) continue
                        // 只取顶层目录直接包含的文件；跳过 test_wavs/ 等子目录
                        if (parts.size != 2) continue
                        val fileName = parts[1]
                        if (!isModelFileName(fileName)) continue
                        val target = File(destDir, fileName)
                        // 防路径穿越：目标必须仍在 destDir 内
                        if (!target.canonicalPath.startsWith(destDir.canonicalPath + File.separator)) continue
                        FileOutputStream(target).use { out ->
                            tar.copyTo(out)
                        }
                    }
                }
            }
        }
        return true
    }

    private fun isModelFileName(name: String): Boolean =
        name == "tokens.txt" || name.endsWith(".onnx")

    private fun checkRequired(dir: File, model: AsrModel): Boolean {
        if (requiredFiles(model).any { f -> !File(dir, f).let { it.isFile && it.length() > 0L } }) return false
        return dir.listFiles()?.any { it.isFile && it.name.endsWith(".onnx") && it.length() > 0L } == true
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
        const val TAG = "AsrModelPackManager"
    }
}
