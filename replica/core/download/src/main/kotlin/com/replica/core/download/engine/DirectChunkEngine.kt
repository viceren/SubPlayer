package com.replica.core.download.engine

import com.replica.core.common.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * 多 Range 并发直连下载（复刻文档第 8 节）。
 * 仅用于服务端声明 `Accept-Ranges: bytes` 的情况；否则退化为单流模式。
 *
 * 实现要点（每条都有单测覆盖，也都是这轮修掉的真问题）：
 * 1. 进度是**全文件**口径：downloadedBytes 是各分片之和，totalBytes 是文件总长，不是分片长；
 * 2. 任一分片失败必须整体判失败，不能把有缺口的文件当完成（旧实现只 join() 不抛错 → 误报 Completed）；
 * 3. 分片写进 `*.partN` 临时文件，全部成功后才按序合并成目标文件。旧实现预分配目标文件、
 *    直接按偏移写，暂停后 resumeFromBytes 拿到的字节数其实带着空洞，续传会静默损坏文件；
 * 4. 续传按分片粒度：`*.partN` 已有的字节用 Range 从断点补，够长的整片直接跳过；
 * 5. 取消在 download() 注册旗标之前调用也不丢（记住预取消）。
 */
class DirectChunkEngine(
    private val okHttpClient: OkHttpClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : DownloadEngine {

    private val events = MutableSharedFlow<DownloadEvent>(
        replay = 0,
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val cancelled = ConcurrentHashMap<Long, AtomicBoolean>()

    /**
     * 取消旗标按 taskId 常驻（不在 download 结束时删除），统一"预取消"与"运行中取消"：
     * cancel() 先拿到/创建这个 flag 并置位，download() 始终读同一个 flag。
     * 这样即使 cancel() 恰好发生在 download() 注册之前，也不会丢信号（原 preCancelled
     * 方案有一个检查窗口：download 过了 preCancelled.remove() 但还没注册 cancelled 时，
     * cancel 写进 preCancelled 却再也读不到，导致取消丢失、测试超时）。
     */
    private val cancelFlags = ConcurrentHashMap<Long, AtomicBoolean>()
    private val active = ConcurrentHashMap.newKeySet<Long>()

    override fun events(taskId: Long): Flow<DownloadEvent> = events
        .filter { event ->
            when (event) {
                is DownloadEvent.Progress -> event.progress.taskId == taskId
                is DownloadEvent.Started -> event.taskId == taskId
                is DownloadEvent.Completed -> event.taskId == taskId
                is DownloadEvent.Failed -> event.taskId == taskId
                DownloadEvent.Paused -> true
            }
        }

    override suspend fun download(request: DownloadRequest): DownloadHandle = withContext(Dispatchers.IO) {
        val target = File(request.targetPath)
        target.parentFile?.mkdirs()
        // 取同一个常驻 flag：取消发生在此之前的，flag 已置位，立即生效
        val flag = cancelFlags.computeIfAbsent(request.taskId) { AtomicBoolean(false) }
        if (flag.get()) {
            events.emit(DownloadEvent.Failed(request.taskId, "cancelled", null))
            return@withContext Handle(request.taskId)
        }
        cancelled[request.taskId] = flag
        active.add(request.taskId)
        try {
            val length = probeLength(request)
            if (length <= 0) {
                downloadSingleStream(request, target, flag)
            } else {
                downloadChunked(request, target, length, flag)
            }
        } finally {
            active.remove(request.taskId)
            cancelled.remove(request.taskId)
        }
        Handle(request.taskId)
    }

    /** 探测总长度；只有声明支持 byte range 且长度合法才走多分片。 */
    private suspend fun probeLength(request: DownloadRequest): Long = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(request.url)
            .headers(request.headers.toOkHeaders())
            .head()
            .build()
        runCatching {
            okHttpClient.newCall(req).execute().use { response ->
                if (response.header("Accept-Ranges")?.contains("bytes") != true) return@use -1L
                response.header("Content-Length")?.toLongOrNull() ?: -1L
            }
        }.getOrElse { e ->
            AppLog.w(TAG, "HEAD 探测失败，回退单流：${request.url}", e)
            -1L
        }
    }

    // ------------------------------------------------------------ 多分片

    private suspend fun downloadChunked(
        request: DownloadRequest,
        target: File,
        length: Long,
        flag: AtomicBoolean,
    ) {
        val connections = request.maxConnections.coerceIn(1, MAX_CONNECTIONS)
        val chunks = splitChunks(0L, length, connections)
        val parts = chunks.map { File(target.parentFile, "${target.name}.part${it.index}") }
        // 残片在就按续传处理（不能只看 resumeFromBytes：暂停时可能还没收到过进度事件，
        // 但分片文件已经落盘了）。旧实现会在这种场景下把已下的分片删掉重来。
        val resuming = request.resumeFromBytes > 0L || parts.any { it.exists() && it.length() > 0L }

        // 续传：复用上次留下的 *.partN；全新下载则先清掉同名残片（避免串内容）
        if (!resuming) parts.forEach { runCatching { it.delete() } }

        val seeded = AtomicLong(0)
        chunks.forEachIndexed { index, chunk ->
            val expected = chunk.endInclusive - chunk.start + 1
            val part = parts[index]
            val have = if (part.exists()) part.length() else 0L
            if (have in 1..expected) seeded.addAndGet(have)
        }
        if (seeded.get() >= length) {
            // 残片已覆盖全量：直接合并收敛
            mergeParts(target, parts, length)
            events.emit(DownloadEvent.Started(request.taskId, length, chunks.size))
            events.emit(DownloadEvent.Progress(DownloadProgress(request.taskId, length, length, chunks.size, chunks.size)))
            events.emit(DownloadEvent.Completed(request.taskId, target.absolutePath))
            request.onCompletion(target.absolutePath)
            return
        }

        events.emit(DownloadEvent.Started(request.taskId, length, chunks.size))

        val downloaded = AtomicLong(seeded.get())
        val completedChunks = AtomicInteger(0)
        val failure = AtomicReference<String?>(null)
        val semaphore = Semaphore(connections.coerceAtLeast(1))

        val jobs = chunks.mapIndexed { index, chunk ->
            scope.launch {
                semaphore.withPermit {
                    try {
                        if (fetchChunk(request, chunk, parts[index], length, downloaded, completedChunks, chunks.size, flag)) {
                            completedChunks.incrementAndGet()
                        }
                    } catch (e: Exception) {
                        if (!flag.get()) {
                            failure.compareAndSet(null, "分片 ${index + 1}/${chunks.size} 失败：${e.message ?: "网络错误"}")
                        }
                        flag.set(true) // 让其余分片尽快停下
                        AppLog.w(TAG, "chunk $index failed", e)
                    }
                }
            }
        }
        jobs.joinAll()

        when {
            flag.get() && failure.get() == null ->
                events.emit(DownloadEvent.Failed(request.taskId, "cancelled", null))
            failure.get() != null ->
                events.emit(DownloadEvent.Failed(request.taskId, failure.get()!!, null))
            else -> {
                try {
                    mergeParts(target, parts, length)
                } catch (e: Exception) {
                    events.emit(DownloadEvent.Failed(request.taskId, "合并分片失败：${e.message}", e))
                    return
                }
                events.emit(DownloadEvent.Completed(request.taskId, target.absolutePath))
                request.onCompletion(target.absolutePath)
            }
        }
    }

    /**
     * 下载一个分片（或从残片断点继续）。返回 true 表示这个分片已经完整。
     * 残片里已有 [existing] 字节，从 `chunk.start + existing` 继续请求。
     */
    private suspend fun fetchChunk(
        request: DownloadRequest,
        chunk: Chunk,
        part: File,
        length: Long,
        downloaded: AtomicLong,
        completedChunks: AtomicInteger,
        chunkCount: Int,
        flag: AtomicBoolean,
    ): Boolean {
        val expected = chunk.endInclusive - chunk.start + 1
        var existing = if (part.exists()) part.length() else 0L
        if (existing > expected) {
            // 残片比应有的还大：不可信，丢掉重下
            part.delete()
            downloaded.addAndGet(-existing)
            existing = 0L
        }
        if (existing == expected) return true // 这一片上次已下完

        val from = chunk.start + existing
        val req = Request.Builder()
            .url(request.url)
            .headers(request.headers.toOkHeaders())
            .header("Range", "bytes=$from-${chunk.endInclusive}")
            .build()
        okHttpClient.newCall(req).execute().use { response ->
            // 分片必须拿到 206；服务端若忽略 Range 返回 200 会写错偏移，直接判失败
            if (response.code != 206) {
                throw java.io.IOException("服务端未按 Range 返回 206（实际 ${response.code}）")
            }
            val body = response.body ?: throw java.io.IOException("响应体为空")
            var remaining = expected - existing
            FileOutputStream(part, existing > 0L).use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (remaining > 0 && !flag.get()) {
                        val want = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = input.read(buffer, 0, want)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        out.flush()
                        remaining -= read
                        val now = downloaded.addAndGet(read.toLong())
                        events.tryEmit(
                            DownloadEvent.Progress(
                                DownloadProgress(
                                    taskId = request.taskId,
                                    downloadedBytes = now.coerceAtMost(length),
                                    totalBytes = length,
                                    chunkCount = chunkCount,
                                    chunksCompleted = completedChunks.get(),
                                ),
                            ),
                        )
                    }
                }
            }
            if (remaining > 0 && !flag.get()) {
                throw java.io.IOException("分片数据不完整：还差 $remaining 字节")
            }
        }
        return true
    }

    /** 按分片顺序合并成最终文件，成功后删掉临时分片。 */
    private fun mergeParts(target: File, parts: List<File>, length: Long) {
        val tmp = File(target.parentFile, "${target.name}.merging")
        tmp.outputStream().use { out ->
            parts.forEach { part ->
                if (!part.exists()) throw java.io.IOException("分片缺失：${part.name}")
                part.inputStream().use { it.copyTo(out) }
            }
        }
        if (tmp.length() != length) throw java.io.IOException("合并后长度不符：${tmp.length()} != $length")
        if (target.exists() && !target.delete()) throw java.io.IOException("无法替换目标文件")
        if (!tmp.renameTo(target)) {
            // renameTo 跨卷/被占用时退回复制
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        parts.forEach { runCatching { it.delete() } }
    }

    // ------------------------------------------------------------ 单流

    private suspend fun downloadSingleStream(
        request: DownloadRequest,
        target: File,
        flag: AtomicBoolean,
    ) {
        val resumeFrom = request.resumeFromBytes.coerceAtLeast(0L)
        val req = Request.Builder()
            .url(request.url)
            .headers(request.headers.toOkHeaders())
            .apply { if (resumeFrom > 0L) header("Range", "bytes=$resumeFrom-") }
            .build()
        okHttpClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                events.emit(DownloadEvent.Failed(request.taskId, "HTTP ${response.code}", null))
                return
            }
            val body = response.body ?: run {
                events.emit(DownloadEvent.Failed(request.taskId, "empty body", null))
                return
            }
            // 206 才是在续传；服务端忽略 Range 返回 200 时必须从 0 重下
            val resumed = resumeFrom > 0L && response.code == 206
            val startOffset = if (resumed) resumeFrom else 0L
            val remainingTotal = body.contentLength().takeIf { it > 0 }
            val total = when {
                remainingTotal != null -> startOffset + remainingTotal
                resumed -> parseContentRangeTotal(response.header("Content-Range"))
                else -> -1L
            }
            events.emit(DownloadEvent.Started(request.taskId, total, 1))

            var copied = startOffset
            val append = resumed && target.length() == startOffset
            val output = if (append) FileOutputStream(target, true) else target.outputStream()
            output.use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (flag.get()) {
                            events.emit(DownloadEvent.Failed(request.taskId, "cancelled", null))
                            return
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        copied += read
                        events.tryEmit(
                            DownloadEvent.Progress(
                                DownloadProgress(
                                    taskId = request.taskId,
                                    downloadedBytes = copied,
                                    totalBytes = if (total > 0) total else copied,
                                    chunkCount = 1,
                                    chunksCompleted = 1,
                                ),
                            ),
                        )
                    }
                }
            }
            if (flag.get()) {
                events.emit(DownloadEvent.Failed(request.taskId, "cancelled", null))
                return
            }
            events.emit(DownloadEvent.Completed(request.taskId, target.absolutePath))
            request.onCompletion(target.absolutePath)
        }
    }

    /** `Content-Range: bytes 100-999/1000` → 1000；解析失败返回 -1。 */
    private fun parseContentRangeTotal(header: String?): Long =
        header?.substringAfterLast('/')?.trim()?.toLongOrNull() ?: -1L

    override fun cancel(taskId: Long) {
        // 统一置位常驻 flag：运行中分片会轮询它，预取消在 download() 入口读取它
        cancelFlags.computeIfAbsent(taskId) { AtomicBoolean(false) }.set(true)
    }

    override fun activeCount(): Int = active.size

    private inner class Handle(override val id: Long) : DownloadHandle {
        override fun cancel() = this@DirectChunkEngine.cancel(id)
    }

    internal data class Chunk(
        val index: Int,
        val start: Long,
        val endInclusive: Long,
    )

    internal companion object {
        private const val TAG = "DirectChunkEngine"
        private const val MAX_CONNECTIONS = 8

        /**
         * 把 `[startOffset, length)` 切成至多 [connections] 段。
         * 旧实现从 0 开始切，续传时会把已经下过的部分重下一遍。
         */
        internal fun splitChunks(startOffset: Long, length: Long, connections: Int): List<Chunk> {
            val remaining = length - startOffset
            if (remaining <= 0) return emptyList()
            val count = minOf(connections.toLong(), remaining).toInt().coerceAtLeast(1)
            val size = remaining / count
            val remainder = (remaining % count).toInt()
            var offset = startOffset
            return (0 until count).map { index ->
                val chunkSize = size + if (index < remainder) 1 else 0
                val start = offset
                val end = start + chunkSize - 1
                offset += chunkSize
                Chunk(index, start, end)
            }.filter { it.endInclusive >= it.start }
        }

        internal fun Map<String, String>.toOkHeaders(): okhttp3.Headers {
            val builder = okhttp3.Headers.Builder()
            forEach { (k, v) -> builder.add(k, v) }
            return builder.build()
        }
    }
}
