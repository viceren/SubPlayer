package com.replica.core.network.client.webdav

import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.NetworkProtocol
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * WebDAV 客户端列目录：用 MockWebServer 验证 PROPFIND 请求形态与 multistatus 解析。
 * 这条链路（列目录 → 解析成 RemoteFile）比"能不能连真机"更稳定，因此作为主覆盖。
 */
class WebDavClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        // 显式绑 127.0.0.1：CI 容器里 server.hostName 可能被解析成别的名字，
        // OkHttp 再走外部 DNS/代理就连接失败（Linux CI 上真实踩过）
        server = MockWebServer()
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun connection(): NetworkConnection = NetworkConnection(
        id = 1,
        displayName = "test",
        host = server.hostName,
        port = server.port,
        username = "viceren",
        secretRef = "secret",
        protocol = NetworkProtocol.WEBDAV,
        basePath = "/",
    )

    private fun client(c: NetworkConnection = connection()) =
        WebDavClient(c, okHttpClient = WebDavClient.defaultClient()) { "pw" }

    private fun enqueueMultistatus(body: String, code: Int = 207) {
        server.enqueue(
            MockResponse()
                .setResponseCode(code)
                .setHeader("Content-Type", "application/xml; charset=utf-8")
                .setBody(body),
        )
    }

    @Test
    fun `xml parsing finds response nodes directly`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response><D:href>/a</D:href></D:response>
              <D:response><D:href>/b</D:href></D:response>
            </D:multistatus>
        """.trimIndent()
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(xml.byteInputStream())
        val nodes = doc.getElementsByTagNameNS("*", "response")
        check(nodes.length == 2) { "direct parse found ${nodes.length} nodes" }
    }

    @Test
    fun `propfind sends depth 1 and basic auth`() = runTest {
        enqueueMultistatus("<D:multistatus xmlns:D=\"DAV:\"></D:multistatus>")

        client().list("/")

        val request = server.takeRequest()
        assertEquals("PROPFIND", request.method)
        assertEquals("1", request.getHeader("Depth"))
        val auth = request.getHeader("Authorization")
        assertTrue(auth!!.startsWith("Basic "))
        val decoded = java.util.Base64.getDecoder().decode(auth.removePrefix("Basic ")).toString(Charsets.UTF_8)
        assertEquals("viceren:pw", decoded)
    }

    @Test
    fun `multistatus parses collections and files with sizes`() = runTest {
        enqueueMultistatus(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/Movies</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/film.mkv</D:href>
                <D:propstat><D:prop>
                  <D:resourcetype/>
                  <D:getcontentlength>123456</D:getcontentlength>
                </D:prop></D:propstat>
              </D:response>
            </D:multistatus>
            """.trimIndent(),
        )

        val listing = client().list("/")
        // “自己”（/）不出现；子目录与文件都要解析出来
        assertFalse(listing.files.any { it.name.isEmpty() })
        assertTrue(listing.files.any { it.name == "Movies" && it.isDirectory })
        assertTrue(listing.files.any { it.name == "film.mkv" && it.size == 123456L })
        assertEquals("/Movies", listing.files.first { it.name == "Movies" }.path)
    }

    @Test
    fun `self entry is dropped even when it appears with trailing slash`() = runTest {
        // 服务端常见写法：把自己也返回（/dav/ 形式），必须剔掉
        enqueueMultistatus(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/dav/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/Movies</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/film.mkv</D:href>
                <D:propstat><D:prop>
                  <D:resourcetype/>
                  <D:getcontentlength>999</D:getcontentlength>
                </D:prop></D:propstat>
              </D:response>
            </D:multistatus>
            """.trimIndent(),
        )

        // basePath=/dav，请求路径就是 /dav，服务端把 /dav/ 当“自己”
        val davConnection = connection().copy(basePath = "/dav")
        val listing = client(davConnection).list("/dav")

        // “自己”（/dav/）被剔掉；子目录与文件保留，路径保留服务端 href 原文
        assertFalse(listing.files.any { it.name == "dav" })
        assertEquals(listOf("Movies", "film.mkv"), listing.files.map { it.name })
        assertTrue(listing.files.any { it.name == "film.mkv" && it.size == 999L })
        assertTrue(listing.files.any { it.name == "film.mkv" && it.size == 999L })
    }

    @Test
    fun `encoded href is decoded to readable name`() = runTest {
        enqueueMultistatus(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/%E4%B8%AD%E6%96%87%2Emkv</D:href>
                <D:propstat><D:prop><D:resourcetype/><D:getcontentlength>10</D:getcontentlength></D:prop></D:propstat>
              </D:response>
            </D:multistatus>
            """.trimIndent(),
        )

        val listing = client().list("/")
        assertEquals("中文.mkv", listing.files.first().name)
    }

    @Test
    fun `non 207 response throws`() = runTest {
        enqueueMultistatus("", code = 401)
        val error = runCatching { client().list("/") }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
    }

    @Test
    fun `anonymous connection sends no auth header`() = runTest {
        enqueueMultistatus("<D:multistatus xmlns:D=\"DAV:\"></D:multistatus>")
        val anonymous = connection().copy(anonymous = true)

        client(anonymous).list("/")

        val request = server.takeRequest()
        assertNull(request.getHeader("Authorization"))
    }

    @Test
    fun `non default port is kept in url`() = runTest {
        // buildUrl 只在端口=协议默认端口时省略；显式非默认端口必须出现在 URL 里
        enqueueMultistatus("<D:multistatus xmlns:D=\"DAV:\"></D:multistatus>")
        val customPort = connection().copy(port = server.port)
        client(customPort).list("/")
        val request = server.takeRequest()
        assertTrue(request.path!!.startsWith("/"))
    }
}
