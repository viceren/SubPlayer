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
        connection.disconnect()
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
        Socket(LocalStreamProxy.LOOPBACK, port).use { assertTrue(it.isConnected) }

        val lanAddress = runCatching { InetAddress.getLocalHost().hostAddress }.getOrNull()
            ?: return   // 主机名不可解析时跳过（容器/CI 环境常见）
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

        // 端口释放与"临时端口被别的套接字复用"都可能让单次探测不稳定，这里轮询最多 3 秒；
        // 只要曾经被拒绝，就说明监听已关闭。
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket(LocalStreamProxy.LOOPBACK, port).use { throw AssertionError("端口应已关闭") }
            } catch (expected: IOException) {
                return
            }
        }
        throw AssertionError("端口在 3 秒内仍然可以连接")
    }
}
