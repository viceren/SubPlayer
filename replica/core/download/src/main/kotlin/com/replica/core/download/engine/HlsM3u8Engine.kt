package com.replica.core.download.engine

import com.replica.core.common.AppLog
import com.replica.core.download.m3u8.PlaylistParser
import com.replica.core.download.m3u8.Segment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * HLS 下载（复刻文档第 8 节）：解析 master → 选码率 → 并发拉分片 → 按序拼接。
 * 拼接目标是 `.ts`；播放侧交给 mpv/FFmpeg，不需要本地 remux。
 */
class HlsM3u8Engine(
    private val okHttpClient: OkHttpClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : DownloadEngine {

    private val events = MutableSharedFlow<DownloadEvent>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val active = ConcurrentHashSet()
    /** 每个任务的取消旗标；旧实现 cancel() 只从 active 集合移除，分片照下、仍会报 Completed。 */
    private val cancelled = ConcurrentHashMap<Long, AtomicBoolean>()
    private class ConcurrentHashSet {
        private val set = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
        fun add(id: Long) = set.add(id)
        fun remove(id: Long) = set.remove(id)
        val size: Int get() = set.size
    }

    override fun events(taskId: Long): Flow<DownloadEvent> = events.filter { event ->
        when (event) {
            is DownloadEvent.Progress -> event.progress.taskId == taskId
            is DownloadEvent.Started -> event.taskId == taskId
            is DownloadEvent.Completed -> event.taskId == taskId
            is DownloadEvent.Failed -> event.taskId == taskId
            DownloadEvent.Paused -> true
        }
    }

    override suspend fun download(request: DownloadRequest): DownloadHandle = withContext(Dispatchers.IO) {
        active.add(request.taskId)
        val flag = AtomicBoolean(false)
        cancelled[request.taskId] = flag
        try {
            val master = fetchText(request.url, request.headers)
            val playlist = PlaylistParser.parse(master)
            val mediaUrl = when (playlist.kind) {
                com.replica.core.download.m3u8.PlaylistKind.MASTER -> pickVariant(playlist)
                com.replica.core.download.m3u8.PlaylistKind.MEDIA -> request.url
            }
            val segments: List<Segment> = if (mediaUrl == request.url) {
                playlist.segments
            } else {
                PlaylistParser.parse(fetchText(mediaUrl, request.headers)).segments
            }
            if (segments.isEmpty()) {
                events.emit(DownloadEvent.Failed(request.taskId, "no segments", null))
                return@withContext Handle(request.taskId)
            }

            val target = File(request.targetPath)
            target.parentFile?.mkdirs()
            events.emit(DownloadEvent.Started(request.taskId, -1L, segments.size))

            val semaphore = Semaphore(SEGMENT_CONCURRENCY)
            val completedSegments = AtomicInteger(0)
            val base = mediaUrl.substringBeforeLast('/')
            val jobs = segments.mapIndexed { index, segment ->
                scope.launch {
                    semaphore.withPermit {
                        if (flag.get()) return@withPermit
                        val absolute = resolveUri(base, segment.uri)
                        val bytes = fetchBytes(absolute, request.headers)
                        if (flag.get()) return@withPermit
                        val part = File(target.parentFile, "${target.name}.part$index")
                        part.writeBytes(bytes)
                        part.deleteOnExit()
                        val done = completedSegments.incrementAndGet()
                        events.tryEmit(
                            DownloadEvent.Progress(
                                DownloadProgress(
                                    taskId = request.taskId,
                                    downloadedBytes = bytes.size.toLong(),
                                    totalBytes = -1,
                                    chunkCount = segments.size,
                                    chunksCompleted = done,
                                ),
                            ),
                        )
                    }
                }
            }
            jobs.forEach { it.join() }
            if (flag.get()) {
                // 取消：清掉临时分片，明确发 Failed("cancelled")，由上层映射成 PAUSED
                segments.indices.forEach { runCatching { File(target.parentFile, "${target.name}.part$it").delete() } }
                events.emit(DownloadEvent.Failed(request.taskId, "cancelled", null))
                return@withContext Handle(request.taskId)
            }

            target.outputStream().use { out ->
                segments.indices.forEach { index ->
                    val part = File(target.parentFile, "${target.name}.part$index")
                    if (!part.exists()) throw java.io.IOException("分片缺失：${part.name}")
                    part.inputStream().use { it.copyTo(out) }
                    part.delete()
                }
            }
            events.emit(DownloadEvent.Completed(request.taskId, target.absolutePath))
            request.onCompletion(target.absolutePath)
        } catch (e: Exception) {
            AppLog.w("HlsM3u8Engine", "download failed", e)
            events.emit(DownloadEvent.Failed(request.taskId, e.message ?: "hls failed", e))
        } finally {
            active.remove(request.taskId)
            cancelled.remove(request.taskId)
        }
        Handle(request.taskId)
    }

    override fun cancel(taskId: Long) {
        cancelled[taskId]?.set(true)
        active.remove(taskId)
    }

    override fun activeCount(): Int = active.size

    private suspend fun fetchText(url: String, headers: Map<String, String>): String =
        withContext(Dispatchers.IO) {
                val request = Request.Builder().url(url).headers(headers.toHeaders()).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code}")
                response.body!!.string()
            }
        }

    private suspend fun fetchBytes(url: String, headers: Map<String, String>): ByteArray =
        withContext(Dispatchers.IO) {
                    val request = Request.Builder().url(url).headers(headers.toHeaders()).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code} for $url")
                response.body!!.bytes()
            }
        }

    private fun pickVariant(playlist: com.replica.core.download.m3u8.Playlist): String {
        // 选最高码率，与原版"默认最佳"策略一致
        val best = playlist.variants.maxByOrNull { it.bandwidth ?: 0L }
            ?: throw java.io.IOException("no variant")
        return best.uri
    }

    private fun resolveUri(base: String, uri: String): String =
        if (uri.startsWith("http")) uri else "$base/$uri"

    private inner class Handle(override val id: Long) : DownloadHandle {
        override fun cancel() {
            this@HlsM3u8Engine.cancel(id)
        }
    }

    private companion object {
        const val SEGMENT_CONCURRENCY = 4

        fun Map<String, String>.toHeaders(): okhttp3.Headers {
            val builder = okhttp3.Headers.Builder()
            forEach { (k, v) -> builder.add(k, v) }
            return builder.build()
        }
    }
}
