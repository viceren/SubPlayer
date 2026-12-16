package com.replica.core.download.engine

import com.replica.core.common.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 多 Range 并发直连下载（复刻文档第 8 节）。
 * 仅用于服务端声明 `Accept-Ranges: bytes` 的情况；否则由调用方退化为单流模式。
 */
class DirectChunkEngine(
    private val okHttpClient: OkHttpClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : DownloadEngine {

    private val events = MutableSharedFlow<DownloadEvent>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val cancelled = ConcurrentHashMap<Long, AtomicBoolean>()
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
        cancelled[request.taskId] = AtomicBoolean(false)
        active.add(request.taskId)

        val length = probeLength(request)
        if (length <= 0) {
            // 服务端不给长度或不支持 Range：单流下载
            downloadSingleStream(request, target)
            return@withContext Handle(request.taskId)
        }

        val connections = request.maxConnections.coerceIn(1, MAX_CONNECTIONS)
        val chunks = splitChunks(length, connections)
        RandomAccessFile(target, "rw").use { raf -> raf.setLength(length) }

        val semaphore = Semaphore(connections)
        val perChunk = chunks.map { chunk ->
            scope.launch {
                semaphore.withPermit { fetchChunk(request, target, chunk) }
            }
        }
        try {
            perChunk.forEach { it.join() }
            if (cancelled[request.taskId]?.get() == true) {
                events.emit(DownloadEvent.Failed(request.taskId, "cancelled", null))
            } else {
                events.emit(DownloadEvent.Completed(request.taskId, target.absolutePath))
                request.onCompletion(target.absolutePath)
            }
        } finally {
            active.remove(request.taskId)
            cancelled.remove(request.taskId)
        }
        Handle(request.taskId)
    }

    private suspend fun probeLength(request: DownloadRequest): Long = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(request.url)
            .headers(request.headers.toOkHeaders())
            .head()
            .build()
        okHttpClient.newCall(req).execute().use { response ->
            if (response.header("Accept-Ranges")?.contains("bytes") != true) return@withContext -1L
            response.header("Content-Length")?.toLongOrNull() ?: -1L
        }
    }

    private suspend fun downloadSingleStream(request: DownloadRequest, target: File) {
        val req = Request.Builder()
            .url(request.url)
            .headers(request.headers.toOkHeaders())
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
            val total = body.contentLength().takeIf { it > 0 } ?: -1L
            events.emit(DownloadEvent.Started(request.taskId, total, 1))
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        if (cancelled[request.taskId]?.get() == true) {
                            events.emit(DownloadEvent.Failed(request.taskId, "cancelled", null))
                            return
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        copied += read
                        events.tryEmit(
                            DownloadEvent.Progress(
                                DownloadProgress(request.taskId, copied, if (total > 0) total else copied, 1, 1),
                            ),
                        )
                    }
                }
            }
            events.emit(DownloadEvent.Completed(request.taskId, target.absolutePath))
            request.onCompletion(target.absolutePath)
        }
    }

    private suspend fun fetchChunk(request: DownloadRequest, target: File, chunk: Chunk) {
        val flag = cancelled[request.taskId]
        val req = Request.Builder()
            .url(request.url)
            .headers(request.headers.toOkHeaders())
            .header("Range", "bytes=${chunk.start}-${chunk.endInclusive}")
            .build()
        try {
            okHttpClient.newCall(req).execute().use { response ->
                if (response.code != 206) throw java.io.IOException("range not supported: ${response.code}")
                val body = response.body ?: throw java.io.IOException("empty body")
                RandomAccessFile(target, "rw").use { raf ->
                    raf.seek(chunk.start)
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        val expected = chunk.endInclusive - chunk.start + 1
                        var remaining = expected
                        while (remaining > 0 && flag?.get() != true) {
                            val want = minOf(buffer.size.toLong(), remaining).toInt()
                            val read = input.read(buffer, 0, want)
                            if (read == -1) break
                            raf.write(buffer, 0, read)
                            remaining -= read
                            events.tryEmit(
                                DownloadEvent.Progress(
                                    DownloadProgress(request.taskId, chunk.copied + (expected - remaining), expected, request.maxConnections, request.maxConnections),
                                ),
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            AppLog.w("DirectChunkEngine", "chunk ${chunk.index} failed", e)
            events.emit(DownloadEvent.Failed(request.taskId, "chunk ${chunk.index}: ${e.message}", e))
            throw e
        }
    }

    override fun cancel(taskId: Long) {
        cancelled[taskId]?.set(true)
        active.remove(taskId)
    }

    override fun activeCount(): Int = active.size

    private inner class Handle(override val id: Long) : DownloadHandle {
        override fun cancel() = this@DirectChunkEngine.cancel(id)
    }

    private data class Chunk(
        val index: Int,
        val start: Long,
        val endInclusive: Long,
        var copied: Long = 0,
    )

    private companion object {
        const val MAX_CONNECTIONS = 8

        fun splitChunks(length: Long, connections: Int): List<Chunk> {
            val size = length / connections
            val remainder = (length % connections).toInt()
            var offset = 0L
            return (0 until connections).map { index ->
                val chunkSize = size + if (index < remainder) 1 else 0
                val start = offset
                val end = start + chunkSize - 1
                offset += chunkSize
                Chunk(index, start, end)
            }.filter { it.endInclusive >= it.start }
        }

        fun Map<String, String>.toOkHeaders(): okhttp3.Headers {
            val builder = okhttp3.Headers.Builder()
            forEach { (k, v) -> builder.add(k, v) }
            return builder.build()
        }
    }
}
