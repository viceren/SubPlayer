package com.replica.core.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** 端侧 ASR 模型管理：下载、校验、取消、Wi-Fi 限制、删除。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AsrModelManagerTest {

    private lateinit var server: MockWebServer
    private lateinit var dir: File
    private lateinit var manager: AsrModelManager
    private val payload = ByteArray(32 * 1024) { (it % 251).toByte() }
    private val model = AsrModelCatalog.MOONSHINE_TINY

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer().apply { start(java.net.InetAddress.getByName("127.0.0.1"), 0) }
        dir = File(System.getProperty("java.io.tmpdir"), "asr-${System.nanoTime()}")
        dir.mkdirs()
        manager = AsrModelManager(dir, OkHttpClient.Builder().build())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun enqueue(data: ByteArray = payload, code: Int = 200) {
        server.enqueue(
            MockResponse()
                .setResponseCode(code)
                .setHeader("Content-Length", data.size.toString())
                .setBody(Buffer().write(data)),
        )
    }

    private fun sha256(data: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    @Test
    fun `downloads model to app directory and reports progress`() = runTest {
        enqueue()
        val progress = mutableListOf<Long>()
        val result = manager.download(
            AsrModelManager.DownloadRequest(model, server.url("/m.model").toString()),
            onWifi = { true },
            onProgress = { downloaded, _ -> progress += downloaded },
        )
        assertTrue(result is AsrModelManager.DownloadResult.Ok)
        assertTrue(payload.contentEquals(manager.localFile(model).readBytes()))
        assertTrue(manager.isDownloaded(model))
        assertTrue(progress.isNotEmpty())
        assertEquals(payload.size.toLong(), progress.maxOrNull())
        assertFalse(File(dir, "${model.fileName}.part").exists())
    }

    @Test
    fun `verifies sha256 when provided`() = runTest {
        enqueue()
        val ok = manager.download(
            AsrModelManager.DownloadRequest(model, server.url("/m").toString(), expectedSha256 = sha256(payload)),
        )
        assertTrue(ok is AsrModelManager.DownloadResult.Ok)
    }

    @Test
    fun `wrong sha256 rejects download and removes part file`() = runTest {
        enqueue()
        val bad = manager.download(
            AsrModelManager.DownloadRequest(model, server.url("/m").toString(), expectedSha256 = "0000000000"),
        )
        assertTrue(bad is AsrModelManager.DownloadResult.Failure)
        assertTrue((bad as AsrModelManager.DownloadResult.Failure).reason.contains("校验失败"))
        assertFalse(manager.isDownloaded(model))
        assertFalse(File(dir, "${model.fileName}.part").exists())
    }

    @Test
    fun `metered network blocks large models unless overridden`() = runTest {
        val blocked = manager.download(
            AsrModelManager.DownloadRequest(model, server.url("/m").toString()),
            onWifi = { false },
        )
        assertTrue(blocked is AsrModelManager.DownloadResult.Failure)
        assertTrue((blocked as AsrModelManager.DownloadResult.Failure).reason.contains("Wi-Fi"))

        enqueue()
        val allowed = manager.download(
            AsrModelManager.DownloadRequest(model, server.url("/m").toString(), allowMetered = true),
            onWifi = { false },
        )
        assertTrue(allowed is AsrModelManager.DownloadResult.Ok)
    }

    @Test
    fun `rejects non http urls`() = runTest {
        val r = manager.download(AsrModelManager.DownloadRequest(model, "file:///etc/passwd"))
        assertTrue(r is AsrModelManager.DownloadResult.Failure)
        assertTrue((r as AsrModelManager.DownloadResult.Failure).reason.contains("无效"))
    }

    @Test
    fun `http error becomes failure`() = runTest {
        enqueue(code = 404)
        val r = manager.download(AsrModelManager.DownloadRequest(model, server.url("/m").toString()))
        assertTrue(r is AsrModelManager.DownloadResult.Failure)
        assertTrue((r as AsrModelManager.DownloadResult.Failure).reason.contains("404"))
    }

    @Test
    fun `delete removes both downloaded and partial files`() {
        val final = manager.localFile(model)
        final.writeBytes(payload)
        File(dir, "${model.fileName}.part").writeBytes(payload)
        assertTrue(manager.delete(model))
        assertFalse(final.exists())
        assertFalse(File(dir, "${model.fileName}.part").exists())
    }

    @Test
    fun `cancel before download stops it`() = runTest {
        manager.cancel(model.id)
        val r = manager.download(AsrModelManager.DownloadRequest(model, server.url("/m").toString()))
        assertTrue(r is AsrModelManager.DownloadResult.Cancelled)
        assertFalse(manager.isDownloaded(model))
    }

    @Test
    fun `normalizeUrl accepts only http and https`() {
        assertEquals("http://a/b", com.replica.core.ai.DownloadLogic.normalizeUrl("http://a/b"))
        assertEquals("https://a/b", com.replica.core.ai.DownloadLogic.normalizeUrl("  https://a/b  "))
        org.junit.Assert.assertNull(com.replica.core.ai.DownloadLogic.normalizeUrl("ftp://a/b"))
        org.junit.Assert.assertNull(com.replica.core.ai.DownloadLogic.normalizeUrl(""))
    }
}
