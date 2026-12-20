package com.replica.core.network.client.openlist

import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.NetworkProtocol
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * OpenList/Alist 客户端：MockWebServer 验证登录、列目录、stat、raw_url Range 与 401 重登。
 */
class OpenListClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun connection(anonymous: Boolean = false): NetworkConnection = NetworkConnection(
        id = 1,
        displayName = "openlist",
        host = "127.0.0.1",
        port = server.port,
        username = "admin",
        secretRef = "secret",
        protocol = NetworkProtocol.OPENLIST,
        basePath = "/",
        anonymous = anonymous,
    )

    private fun client(c: NetworkConnection = connection()) =
        OpenListClient(c, okHttpClient = com.replica.core.network.client.webdav.WebDavClient.defaultClient()) { "pw" }

    private fun enqueueJson(body: String, code: Int = 200) {
        server.enqueue(
            MockResponse().setResponseCode(code)
                .setHeader("Content-Type", "application/json; charset=utf-8")
                .setBody(body),
        )
    }

    private fun loginBody(token: String = "tok-1") =
        """{"code":200,"message":"success","data":{"token":"$token"}}"""

    @Test
    fun `login then list parses directories files and times`() = runTest {
        enqueueJson(loginBody())
        enqueueJson(
            """
            {"code":200,"message":"success","data":{"content":[
              {"name":"Movies","size":0,"is_dir":true,"modified":"2024-05-01T08:00:00Z"},
              {"name":"clip.mp4","size":12345,"is_dir":false,"modified":"2024-05-02T09:30:00+08:00"}
            ],"total":2}}
            """.trimIndent(),
        )
        val listing = client().list("/")
        assertEquals("/", listing.path)
        assertEquals(2, listing.files.size)
        val dir = listing.files[0]
        assertTrue(dir.isDirectory)
        assertEquals("Movies", dir.name)
        assertEquals("/Movies", dir.path)
        val file = listing.files[1]
        assertFalse(file.isDirectory)
        assertEquals(12345L, file.size)
        assertEquals("/clip.mp4", file.path)
        assertTrue("modified should parse", file.lastModified > 0)

        // 第 1 个请求是登录，第 2 个是列表，带 Bearer token
        val login = server.takeRequest()
        assertEquals("/api/auth/login", login.path)
        assertTrue(login.body.readUtf8().contains("\"username\":\"admin\""))
        val listReq = server.takeRequest()
        assertEquals("/api/fs/list", listReq.path)
        assertEquals("Bearer tok-1", listReq.getHeader("Authorization"))
        assertTrue(listReq.body.readUtf8().contains("\"path\":\"/\""))
    }

    @Test
    fun `stat parses fs get data`() = runTest {
        enqueueJson(loginBody())
        enqueueJson(
            """{"code":200,"data":{"name":"a.mp4","size":999,"is_dir":false,"modified":"2024-05-01T08:00:00Z"}}""",
        )
        val f = client().stat("/a.mp4")
        assertEquals("a.mp4", f.name)
        assertEquals(999L, f.size)
        assertEquals("/a.mp4", f.path)
        assertFalse(f.isDirectory)
    }

    @Test
    fun `openReadRange fetches raw url with range header`() = runTest {
        enqueueJson(loginBody())
        // fs/get 返回 raw_url（指向同一个 MockWebServer 的 /d/a.mp4?sign=x）
        enqueueJson(
            """{"code":200,"data":{"name":"a.mp4","size":100,"is_dir":false,"raw_url":"${server.url("/d/a.mp4?sign=x")}"}}""",
        )
        server.enqueue(
            MockResponse().setResponseCode(206)
                .setHeader("Content-Type", "video/mp4")
                .setHeader("Content-Range", "bytes 10-19/100")
                .setBody(Buffer().write(ByteArray(10) { it.toByte() })),
        )
        val stream = client().openReadRange("/a.mp4", 10, 19)
        val bytes = stream.input.readBytes()
        assertEquals(10, bytes.size)
        assertTrue(stream.supportsRange)

        server.takeRequest() // login
        server.takeRequest() // fs/get
        val rangeReq = server.takeRequest()
        assertEquals("/d/a.mp4?sign=x", rangeReq.path)
        assertEquals("bytes=10-19", rangeReq.getHeader("Range"))
    }

    @Test
    fun `token expired triggers one re-login and retry`() = runTest {
        enqueueJson(loginBody("tok-old"))
        enqueueJson("""{"code":401,"message":"token expired"}""")
        enqueueJson(loginBody("tok-new"))
        enqueueJson("""{"code":200,"data":{"content":[],"total":0}}""")
        val listing = client().list("/")
        assertTrue(listing.files.isEmpty())

        server.takeRequest() // login old
        server.takeRequest() // list with old token
        val relogin = server.takeRequest()
        assertEquals("/api/auth/login", relogin.path)
        val retried = server.takeRequest()
        assertEquals("Bearer tok-new", retried.getHeader("Authorization"))
    }

    @Test
    fun `anonymous connection does not login`() = runTest {
        enqueueJson("""{"code":200,"data":{"content":[],"total":0}}""")
        client(connection(anonymous = true)).list("/")
        val req = server.takeRequest()
        assertEquals("/api/fs/list", req.path)
        assertEquals(null, req.getHeader("Authorization"))
    }

    @Test
    fun `api error surfaces message`() = runTest {
        enqueueJson(loginBody())
        enqueueJson("""{"code":500,"message":"disk error"}""")
        val error = runCatching { client().list("/") }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
        assertTrue(error!!.message!!.contains("disk error"))
    }
}
