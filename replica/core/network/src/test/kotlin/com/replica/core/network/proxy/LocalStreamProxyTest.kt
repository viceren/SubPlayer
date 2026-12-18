package com.replica.core.network.proxy

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL

class LocalStreamProxyTest {

    private lateinit var proxy: LocalStreamProxy
    private val payload = ByteArray(1024) { it.toByte() }

    private val source = object : LocalStreamProxy.ProxyMediaSource {
        override fun open(start: Long, endInclusive: Long): InputStream {
            val end = if (endInclusive < 0) payload.size - 1L else endInclusive.coerceAtMost(payload.size - 1L)
            return ByteArrayInputStream(payload, start.toInt(), (end - start + 1).toInt())
        }

        override fun length(): Long = payload.size.toLong()
        override fun mimeType(): String = "video/mp4"
        override fun close() = Unit
    }

    @Before
    fun setUp() {
        proxy = LocalStreamProxy()
    }

    @After
    fun tearDown() {
        proxy.close()
    }

    @Test(timeout = 15000)
    fun `full get returns whole payload`() {
        val port = proxy.start()
        proxy.registerSource(1L, source)

        val connection = URL("http://127.0.0.1:$port/stream?MARK=1").openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        val body = connection.inputStream.use { it.readBytes() }

        assertEquals(HttpURLConnection.HTTP_OK, connection.responseCode)
        assertEquals(payload.size, body.size)
        assertTrue(payload.contentEquals(body))
        connection.disconnect()
    }

    @Test(timeout = 15000)
    fun `range get returns 206 and slice`() {
        val port = proxy.start()
        proxy.registerSource(2L, source)

        val connection = URL("http://127.0.0.1:$port/stream?MARK=2").openConnection() as HttpURLConnection
        connection.setRequestProperty("Range", "bytes=100-199")
        val body = connection.inputStream.use { it.readBytes() }

        assertEquals(HttpURLConnection.HTTP_PARTIAL, connection.responseCode)
        assertEquals(100, body.size)
        assertTrue(payload.copyOfRange(100, 200).contentEquals(body))
        assertEquals("bytes 100-199/1024", connection.getHeaderField("Content-Range"))
        // ExoPlayer 强依赖 206 响应带 Content-Length，缺失会导致 seek 失败/误判长度
        assertEquals("100", connection.getHeaderField("Content-Length"))
        connection.disconnect()
    }

    @Test(timeout = 15000)
    fun `stream url carries container extension for exoplayer`() {
        val port = proxy.start()
        proxy.registerSource(9L, source)

        val url = proxy.getStreamUrl(9L, "电影.mkv")!!
        assertTrue(url.contains("/stream/"))
        assertTrue(url.contains(".mkv"))
        assertTrue(url.contains("MARK=9"))
        // 中文被替换成下划线，但后缀保留
        assertTrue(url.substringAfter("/stream/").substringBefore("?").endsWith("_.mkv"))

        // 文件名无后缀时不加 path 后缀
        assertEquals("http://127.0.0.1:$port/stream?MARK=9", proxy.getStreamUrl(9L, "noext"))
        // 未注册任务不给 URL
        assertNull(proxy.getStreamUrl(404L, "x.mp4"))
    }

    @Test(timeout = 15000)
    fun `head returns headers only`() {
        val port = proxy.start()
        proxy.registerSource(3L, source)

        val connection = URL("http://127.0.0.1:$port/stream?MARK=3").openConnection() as HttpURLConnection
        connection.requestMethod = "HEAD"
        val body = connection.inputStream?.use { it.readBytes() } ?: ByteArray(0)

        assertEquals(HttpURLConnection.HTTP_OK, connection.responseCode)
        assertEquals(0, body.size)
        connection.disconnect()
    }

    @Test(timeout = 15000)
    fun `unknown task returns 404`() {
        val port = proxy.start()
        val connection = URL("http://127.0.0.1:$port/stream?MARK=999").openConnection() as HttpURLConnection
        assertEquals(HttpURLConnection.HTTP_NOT_FOUND, connection.responseCode)
        connection.disconnect()
    }

    @Test(timeout = 15000)
    fun `missing task id returns 400`() {
        val port = proxy.start()
        val connection = URL("http://127.0.0.1:$port/other").openConnection() as HttpURLConnection
        assertEquals(HttpURLConnection.HTTP_BAD_REQUEST, connection.responseCode)
        connection.disconnect()
    }

    @Test(timeout = 15000)
    fun `registered source drives stream url`() {
        val port = proxy.start()
        proxy.registerSource(4L, source)
        assertEquals("http://127.0.0.1:$port/stream?MARK=4", proxy.getStreamUrl(4L))
        assertNull(proxy.getStreamUrl(404L))
        assertEquals(1, proxy.registeredCount())
        proxy.unregisterSource(4L)
        assertEquals(0, proxy.registeredCount())
        assertTrue(proxy.isRunning())
    }

    @Test(timeout = 15000)
    fun `server binds loopback only`() {
        val port = proxy.start()
        // 绑定地址必须是回环（跨 OS 稳定，比"探测端口是否关闭"可靠）
        assertEquals(LocalStreamProxy.LOOPBACK, proxy.bindAddress())
        Socket(LocalStreamProxy.LOOPBACK, port).use { assertTrue(it.isConnected) }
        // 对外给出的地址同样是回环
        proxy.registerSource(1L, source)
        assertTrue(proxy.getStreamUrl(1L)!!.startsWith("http://127.0.0.1:"))

        // 主机名可解析时，额外验证非回环地址上没有监听
        val lanAddress = runCatching { InetAddress.getLocalHost().hostAddress }.getOrNull() ?: return
        InetAddress.getAllByName(lanAddress)
            .filterNot { it.isLoopbackAddress }
            .forEach { address ->
                try {
                    Socket(address, port).use { throw AssertionError("proxy 不应监听 ${address.hostAddress}") }
                } catch (expected: IOException) {
                    // 正确：非回环地址上无监听
                }
            }
    }

    @Test(timeout = 15000)
    fun `stop closes server`() {
        val port = proxy.start()
        proxy.stop()
        assertTrue(!proxy.isRunning())
        // 不依赖"连不接受"这类跨 OS 语义：断言监听器已消失、绑定地址未知、不再对外发 URL
        assertNull(proxy.bindAddress())
        proxy.registerSource(1L, source)
        assertNull(proxy.getStreamUrl(1L))
    }
}
