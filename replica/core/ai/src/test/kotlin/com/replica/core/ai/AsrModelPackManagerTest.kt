package com.replica.core.ai

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/** 端侧 ASR 模型包管理：tar.bz2 下载、安全解压、校验、取消、删除。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AsrModelPackManagerTest {

    private lateinit var server: MockWebServer
    private lateinit var dir: File
    private lateinit var manager: AsrModelPackManager
    private val model = AsrModelCatalog.PARAFORMER

    @Before
    fun setUp() {
        server = MockWebServer().apply { start(java.net.InetAddress.getByName("127.0.0.1"), 0) }
        dir = File(System.getProperty("java.io.tmpdir"), "asr-pack-${System.nanoTime()}")
        dir.mkdirs()
        manager = AsrModelPackManager(dir, OkHttpClient.Builder().build())
    }

    @After
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun tarBz2(entries: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        BZip2CompressorOutputStream(baos).use { bz ->
            TarArchiveOutputStream(bz).use { tar ->
                tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                for ((name, data) in entries) {
                    val entry = TarArchiveEntry(name)
                    entry.size = data.size.toLong()
                    tar.putArchiveEntry(entry)
                    tar.write(data)
                    tar.closeArchiveEntry()
                }
            }
        }
        return baos.toByteArray()
    }

    private fun samplePack(): ByteArray = tarBz2(
        listOf(
            "pkg/model.int8.onnx" to ByteArray(4096) { 7 },
            "pkg/tokens.txt" to "a 1\n".toByteArray(),
            "pkg/test_wavs/0.wav" to ByteArray(100) { 1 },
            "pkg/README.md" to "readme".toByteArray(),
        ),
    )

    private fun enqueue(data: ByteArray) {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Length", data.size.toString())
                .setBody(Buffer().write(data)),
        )
    }

    private fun sha256(data: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    @Test
    fun `installs pack extracting only top level model files`() = runTest {
        val pack = samplePack()
        enqueue(pack)
        val progress = mutableListOf<Long>()
        val result = manager.install(
            model,
            server.url("/m.tar.bz2").toString(),
            onProgress = { downloaded, _ -> progress += downloaded },
        )
        assertTrue(result is AsrModelPackManager.InstallResult.Ok)
        assertTrue(manager.isInstalled(model))
        val installed = manager.installedDir(model)
        assertTrue(File(installed, "model.int8.onnx").exists())
        assertTrue(File(installed, "tokens.txt").exists())
        // 示例/文档/子目录不落盘
        assertFalse(File(installed, "test_wavs").exists())
        assertFalse(File(installed, "README.md").exists())
        assertEquals(pack.size.toLong(), progress.maxOrNull())
        assertFalse(File(dir, "${model.id}.tar.bz2.part").exists())
    }

    @Test
    fun `rejects path traversal entries`() = runTest {
        val pack = tarBz2(
            listOf(
                "pkg/model.int8.onnx" to ByteArray(128) { 1 },
                "pkg/tokens.txt" to "a 1\n".toByteArray(),
                "../evil.onnx" to ByteArray(64) { 2 },
                "pkg/../../evil2.onnx" to ByteArray(64) { 3 },
            ),
        )
        enqueue(pack)
        val result = manager.install(model, server.url("/m.tar.bz2").toString())
        assertTrue(result is AsrModelPackManager.InstallResult.Ok)
        assertFalse(File(dir.parentFile, "evil.onnx").exists())
        assertFalse(File(dir, "evil2.onnx").exists())
        val installed = manager.installedDir(model)
        assertEquals(128L, File(installed, "model.int8.onnx").length())
    }

    @Test
    fun `wrong sha256 rejects install and cleans temp files`() = runTest {
        enqueue(samplePack())
        val bad = manager.install(
            model,
            server.url("/m.tar.bz2").toString(),
            expectedSha256 = "0000000000",
        )
        assertTrue(bad is AsrModelPackManager.InstallResult.Failure)
        assertTrue((bad as AsrModelPackManager.InstallResult.Failure).reason.contains("校验失败"))
        assertFalse(manager.isInstalled(model))
        assertFalse(File(dir, "${model.id}.tar.bz2.part").exists())
        assertFalse(File(dir, "${model.id}.tmp").exists())
    }

    @Test
    fun `correct sha256 passes`() = runTest {
        val pack = samplePack()
        enqueue(pack)
        val ok = manager.install(model, server.url("/m.tar.bz2").toString(), expectedSha256 = sha256(pack))
        assertTrue(ok is AsrModelPackManager.InstallResult.Ok)
    }

    @Test
    fun `metered network blocks large pack unless overridden`() = runTest {
        val blocked = manager.install(model, server.url("/m.tar.bz2").toString(), onWifi = { false })
        assertTrue(blocked is AsrModelPackManager.InstallResult.Failure)
        assertTrue((blocked as AsrModelPackManager.InstallResult.Failure).reason.contains("Wi-Fi"))

        enqueue(samplePack())
        val allowed = manager.install(
            model,
            server.url("/m.tar.bz2").toString(),
            allowMetered = true,
            onWifi = { false },
        )
        assertTrue(allowed is AsrModelPackManager.InstallResult.Ok)
    }

    @Test
    fun `http error becomes failure`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        val r = manager.install(model, server.url("/m.tar.bz2").toString())
        assertTrue(r is AsrModelPackManager.InstallResult.Failure)
        assertTrue((r as AsrModelPackManager.InstallResult.Failure).reason.contains("404"))
    }

    @Test
    fun `rejects non http urls`() = runTest {
        val r = manager.install(model, "file:///etc/passwd")
        assertTrue(r is AsrModelPackManager.InstallResult.Failure)
        assertTrue((r as AsrModelPackManager.InstallResult.Failure).reason.contains("无效"))
    }

    @Test
    fun `incomplete pack fails and leaves nothing installed`() = runTest {
        enqueue(tarBz2(listOf("pkg/tokens.txt" to "a 1\n".toByteArray())))
        val r = manager.install(model, server.url("/m.tar.bz2").toString())
        assertTrue(r is AsrModelPackManager.InstallResult.Failure)
        assertFalse(manager.isInstalled(model))
    }

    @Test
    fun `cancel before install stops it`() = runTest {
        manager.cancel(model.id)
        val r = manager.install(model, server.url("/m.tar.bz2").toString())
        assertTrue(r is AsrModelPackManager.InstallResult.Cancelled)
        assertFalse(manager.isInstalled(model))
    }

    @Test
    fun `delete removes installed directory and partial files`() {
        val installed = manager.installedDir(model)
        installed.mkdirs()
        File(installed, "model.int8.onnx").writeBytes(ByteArray(16))
        File(dir, "${model.id}.tar.bz2.part").writeBytes(ByteArray(16))
        assertTrue(manager.delete(model))
        assertFalse(installed.exists())
        assertFalse(File(dir, "${model.id}.tar.bz2.part").exists())
    }

    @Test
    fun `installedModels lists only installed packs`() = runTest {
        assertTrue(manager.installedModels().isEmpty())
        enqueue(samplePack())
        manager.install(model, server.url("/m.tar.bz2").toString())
        assertEquals(listOf(model), manager.installedModels())
    }

    @Test
    fun `required files match each engine model layout`() {
        assertEquals(
            listOf("model.int8.onnx", "tokens.txt"),
            manager.requiredFiles(AsrModelCatalog.PARAFORMER),
        )
        assertEquals(
            listOf("encode.int8.onnx", "cached_decode.int8.onnx", "uncached_decode.int8.onnx", "preprocess.onnx", "tokens.txt"),
            manager.requiredFiles(AsrModelCatalog.MOONSHINE_TINY),
        )
        assertEquals(
            listOf(
                "encoder-epoch-99-avg-1.int8.onnx",
                "decoder-epoch-99-avg-1.int8.onnx",
                "joiner-epoch-99-avg-1.int8.onnx",
                "tokens.txt",
            ),
            manager.requiredFiles(AsrModelCatalog.REAZON_SPEECH),
        )
        assertEquals(
            listOf("ctc-epoch-30-avg-3-chunk-16-left-128.int8.onnx", "tokens.txt"),
            manager.requiredFiles(AsrModelCatalog.STREAMING_ZIPFORMER_ZH),
        )
    }
}
