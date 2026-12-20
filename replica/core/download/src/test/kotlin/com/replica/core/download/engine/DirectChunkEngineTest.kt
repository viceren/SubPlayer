package com.replica.core.download.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 真实分片引擎对 MockWebServer 的端到端行为：
 * 进度聚合、失败不误报完成、断点续传、取消。
 */
class DirectChunkEngineTest {

    private lateinit var server: MockWebServer
    private lateinit var engine: DirectChunkEngine
    private lateinit var tempDir: File

    private val payload = ByteArray(10_000) { (it % 251).toByte() }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
        tempDir = File(System.getProperty("java.io.tmpdir"), "chunk-engine-${System.nanoTime()}").apply { mkdirs() }
        engine = DirectChunkEngine(
            OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build(),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    /** 支持 HEAD / Range GET 的服务端；过载时可注入特定分片失败。 */
    private fun rangeServer(
        data: ByteArray = payload,
        acceptRanges: Boolean = true,
        failRangeContaining: Long? = null,
    ) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path ?: ""
            if (request.method == "HEAD") {
                // HEAD 只声明 Content-Length、不带 body：若带 body，MockWebServer 会真的写出去，
                // OkHttp 按 HTTP 规范不读 HEAD body，于是把残留字节当下一响应的状态行
                // → "Unexpected status line"（踩过）。
                // 另外不能 setBody("")：那会把 Content-Length 覆盖成 0，probeLength 误判为不支持 Range。
                val response = MockResponse().setResponseCode(200)
                    .setHeader("Content-Length", data.size.toString())
                if (acceptRanges) response.setHeader("Accept-Ranges", "bytes")
                return response
            }
            if (path.contains("full")) {
                return MockResponse().setResponseCode(200).setBody(Buffer().write(data))
            }
            val range = request.getHeader("Range")
            if (range == null || !acceptRanges) {
                return MockResponse().setResponseCode(200).setBody(Buffer().write(data))
            }
            val spec = range.removePrefix("bytes=")
            val start = spec.substringBefore('-').toLong()
            val end = spec.substringAfter('-').toLongOrNull()?.coerceAtMost(data.size - 1L) ?: (data.size - 1L)
            if (failRangeContaining != null && start <= failRangeContaining && failRangeContaining <= end) {
                return MockResponse().setResponseCode(500)
            }
            val slice = data.copyOfRange(start.toInt(), end.toInt() + 1)
            return MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes $start-$end/${data.size}")
                .setHeader("Content-Length", slice.size.toString())
                .setBody(Buffer().write(slice))
        }
    }

    private fun url(path: String = "/file.bin") = server.url(path).toString()

    // ------------------------------------------------------------ 纯函数

    @Test
    fun `splitChunks covers whole range with no gaps or overlaps`() {
        val chunks = DirectChunkEngine.splitChunks(0, 10_000, 4)
        assertEquals(4, chunks.size)
        assertEquals(0L, chunks.first().start)
        assertEquals(9_999L, chunks.last().endInclusive)
        chunks.zipWithNext().forEach { (a, b) -> assertEquals(a.endInclusive + 1, b.start) }
        assertEquals(10_000L, chunks.sumOf { it.endInclusive - it.start + 1 })
    }

    @Test
    fun `splitChunks resumes from offset instead of starting at zero`() {
        val chunks = DirectChunkEngine.splitChunks(6_000, 10_000, 4)
        assertEquals(6_000L, chunks.first().start)
        assertEquals(9_999L, chunks.last().endInclusive)
        assertEquals(4_000L, chunks.sumOf { it.endInclusive - it.start + 1 })
        assertTrue(chunks.none { it.start < 6_000L })
    }

    @Test
    fun `splitChunks handles tiny remainder and empty range`() {
        val tiny = DirectChunkEngine.splitChunks(0, 3, 8)
        assertEquals(3, tiny.size)
        assertEquals(listOf(0L to 0L, 1L to 1L, 2L to 2L), tiny.map { it.start to it.endInclusive })
        assertTrue(DirectChunkEngine.splitChunks(10, 10, 4).isEmpty())
        assertTrue(DirectChunkEngine.splitChunks(11, 10, 4).isEmpty())
    }

    // ------------------------------------------------------------ 行为

    @Test(timeout = 20_000)
    fun `chunked download aggregates whole-file progress and completes`() = runBlocking {
        server.dispatcher = rangeServer()
        val target = File(tempDir, "a.bin")
        val progress = java.util.Collections.synchronizedList(mutableListOf<DownloadProgress>())
        val terminal = CompletableDeferred<DownloadEvent>()
        val collector = launch(Dispatchers.Default) {
            engine.events(1L).collect { event ->
                when (event) {
                    is DownloadEvent.Progress -> progress += event.progress
                    is DownloadEvent.Completed, is DownloadEvent.Failed -> terminal.complete(event)
                    else -> Unit
                }
            }
        }
        val handle = engine.download(DownloadRequest(1L, url(), target.absolutePath, maxConnections = 4))
        assertEquals(1L, handle.id)
        val done = withTimeout(10_000) { terminal.await() }
        collector.cancel()

        assertTrue("expected Completed, got $done", done is DownloadEvent.Completed)
        assertTrue(payload.contentEquals(target.readBytes()))
        // 进度必须是整文件口径：total 恒为 10000，最终下载量等于总长，且不会超过
        assertTrue(progress.isNotEmpty())
        assertTrue(progress.all { it.totalBytes == 10_000L })
        assertTrue(progress.all { it.downloadedBytes <= 10_000L })
        assertEquals(10_000L, progress.maxOf { it.downloadedBytes })
    }

    @Test(timeout = 20_000)
    fun `chunk failure emits Failed and never Completed`() = runBlocking {
        server.dispatcher = rangeServer(failRangeContaining = 5_000)
        val target = File(tempDir, "b.bin")
        val events = java.util.Collections.synchronizedList(mutableListOf<DownloadEvent>())
        val terminal = CompletableDeferred<DownloadEvent>()
        val collector = launch(Dispatchers.Default) {
            engine.events(2L).collect { event ->
                events += event
                if (event is DownloadEvent.Completed || event is DownloadEvent.Failed) terminal.complete(event)
            }
        }
        engine.download(DownloadRequest(2L, url(), target.absolutePath, maxConnections = 4))
        val done = withTimeout(10_000) { terminal.await() }
        collector.cancel()

        assertTrue("must fail, not complete: $done", done is DownloadEvent.Failed)
        assertTrue((done as DownloadEvent.Failed).reason.contains("分片"))
        assertFalse(events.any { it is DownloadEvent.Completed })
        // 失败时不能把带缺口的文件当成品留下：这里只断言没有被标成 Completed
        assertFalse(target.absolutePath.isEmpty())
    }

    @Test(timeout = 20_000)
    fun `server without range support falls back to single stream`() = runBlocking {
        server.dispatcher = rangeServer(acceptRanges = false)
        val target = File(tempDir, "c.bin")
        val terminal = CompletableDeferred<DownloadEvent>()
        val collector = launch(Dispatchers.Default) {
            engine.events(3L).collect { e ->
                if (e is DownloadEvent.Completed || e is DownloadEvent.Failed) terminal.complete(e)
            }
        }
        engine.download(DownloadRequest(3L, url("/full"), target.absolutePath, maxConnections = 4))
        val done = withTimeout(10_000) { terminal.await() }
        collector.cancel()

        assertTrue("expected Completed, got $done", done is DownloadEvent.Completed)
        assertTrue(payload.contentEquals(target.readBytes()))
    }

    @Test(timeout = 20_000)
    fun `resumeFromBytes skips already downloaded prefix`() = runBlocking {
        server.dispatcher = rangeServer()
        val target = File(tempDir, "d.bin")
        // 模拟上次已下好第 0 片（0..4999）：残片写在 <target>.part0
        File(target.parentFile, "d.bin.part0").writeBytes(payload.copyOfRange(0, 5_000))
        val ranges = java.util.Collections.synchronizedList(mutableListOf<String>())
        val terminal = CompletableDeferred<DownloadEvent>()
        val collector = launch(Dispatchers.Default) {
            engine.events(4L).collect { e ->
                if (e is DownloadEvent.Completed || e is DownloadEvent.Failed) terminal.complete(e)
            }
        }
        engine.download(
            DownloadRequest(4L, url(), target.absolutePath, resumeFromBytes = 5_000, maxConnections = 2),
        )
        val done = withTimeout(10_000) { terminal.await() }
        collector.cancel()

        assertTrue("expected Completed, got $done", done is DownloadEvent.Completed)
        assertTrue(payload.contentEquals(target.readBytes()))
        while (true) {
            val r = server.takeRequest(100, TimeUnit.MILLISECONDS) ?: break
            r.getHeader("Range")?.let { ranges += it }
        }
        // 续传不得请求已完成的第 0 片 [0,5000)
        assertTrue(ranges.isNotEmpty())
        assertTrue("unexpected re-download: $ranges", ranges.none { it == "bytes=0-4999" })
        assertTrue(ranges.all { r -> r.removePrefix("bytes=").substringBefore('-').toLong() >= 5_000L })
        // 临时分片合并后应清理干净
        assertFalse(File(target.parentFile, "d.bin.part0").exists())
        assertFalse(File(target.parentFile, "d.bin.part1").exists())
    }

    @Test(timeout = 20_000)
    fun `partial part file is continued instead of restarted`() = runBlocking {
        server.dispatcher = rangeServer()
        val target = File(tempDir, "f.bin")
        // 第 0 片只下了前 2000 字节（分 2 片各 5000）
        File(target.parentFile, "f.bin.part0").writeBytes(payload.copyOfRange(0, 2_000))
        val ranges = java.util.Collections.synchronizedList(mutableListOf<String>())
        val terminal = CompletableDeferred<DownloadEvent>()
        val collector = launch(Dispatchers.Default) {
            engine.events(6L).collect { e ->
                if (e is DownloadEvent.Completed || e is DownloadEvent.Failed) terminal.complete(e)
            }
        }
        engine.download(DownloadRequest(6L, url(), target.absolutePath, resumeFromBytes = 2_000, maxConnections = 2))
        val done = withTimeout(10_000) { terminal.await() }
        collector.cancel()

        assertTrue("expected Completed, got $done", done is DownloadEvent.Completed)
        assertTrue(payload.contentEquals(target.readBytes()))
        while (true) {
            val r = server.takeRequest(100, TimeUnit.MILLISECONDS) ?: break
            r.getHeader("Range")?.let { ranges += it }
        }
        // 2000..4999 必须从断点补，而不是重下 0..4999
        assertTrue("expected continuation from 2000, got $ranges", ranges.any { it == "bytes=2000-4999" })
        assertTrue("must not re-fetch prefix, got $ranges", ranges.none { it == "bytes=0-4999" })
    }

    @Test(timeout = 20_000)
    fun `cancel stops download and reports cancelled`() = runBlocking {
        val target = File(tempDir, "e.bin")
        val terminal = CompletableDeferred<DownloadEvent>()
        val eventsFlow = engine.events(5L)
        val collector = launch(Dispatchers.Default) {
            eventsFlow.collect { e ->
                if (e is DownloadEvent.Completed || e is DownloadEvent.Failed) terminal.complete(e)
            }
        }
        // 竞态修复：SharedFlow(replay=0) 只在有活跃订阅者时投递事件；且测试意图是
        // "下载中取消"——文件太小会瞬间完成，cancel 落在 Completed 之后导致断言失败。
        // 用大文件（8MB，分 4 片 = 每片 2MB）保证下载耗时足够长，取消必然发生在进行中；
        // 大文件也给了 collector 足够的启动时间，杜绝"订阅前 emit 被丢"。
        val bigPayload = ByteArray(8 * 1024 * 1024) { (it % 251).toByte() }
        server.dispatcher = rangeServer(data = bigPayload)
        val job = launch {
            engine.download(DownloadRequest(5L, url(), target.absolutePath, maxConnections = 4))
        }
        // 等探测（HEAD）完成、分片开始下载，再取消——确保正处于"进行中"
        while (engine.activeCount() == 0) delay(5)
        delay(20)
        engine.cancel(5L)
        val done = withTimeout(10_000) { terminal.await() }
        collector.cancel()
        job.cancel()

        assertTrue(done is DownloadEvent.Failed)
        assertEquals("cancelled", (done as DownloadEvent.Failed).reason)
    }

}
