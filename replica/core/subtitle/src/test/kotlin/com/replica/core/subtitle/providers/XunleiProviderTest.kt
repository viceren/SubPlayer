package com.replica.core.subtitle.providers

import com.replica.core.subtitle.ApiKeyStore
import com.replica.core.subtitle.SubtitleQuery
import com.replica.core.subtitle.SubtitleResult
import com.replica.core.subtitle.SubtitleFormat
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.File
import java.net.URLDecoder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 迅雷接口校正：/oracle/subtitle?name=、{code,result,data}、按 score 降序。 */
class XunleiProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var dir: File

    private class FakeKeys : ApiKeyStore {
        override suspend fun get(providerId: String): String? = null
        override suspend fun put(providerId: String, key: String) = Unit
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start(java.net.InetAddress.getByName("127.0.0.1"), 0) }
        dir = File(System.getProperty("java.io.tmpdir"), "xunlei-${System.nanoTime()}")
    }

    @After
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun provider() = XunleiProvider(
        FakeKeys(),
        HttpSubtitleClient.create(),
        File(dir, "subs"),
        baseUrl = server.url("/").toString().trimEnd('/'),
    )

    private fun enqueue(json: String) {
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(json))
    }

    @Test
    fun `search uses oracle endpoint and name param`() = runTest {
        enqueue(
            """
            {"code":0,"result":"ok","data":[
              {"gcid":"g1","cid":"c1","url":"https://cdn.x/1.srt","ext":"srt","name":"a.srt","languages":["zh"],"score":90},
              {"gcid":"g2","cid":"c2","url":"https://cdn.x/2.ass","ext":"ass","name":"b.ass","languages":["en"],"score":95}
            ]}
            """.trimIndent(),
        )
        val results = provider().search(SubtitleQuery(mediaTitle = "Interstellar 2014"))
        assertEquals(2, results.size)
        // 按 score 降序：95 在前
        assertEquals("b.ass", results[0].fileName)
        assertEquals(SubtitleFormat.ASS, results[0].format)
        assertEquals("zh", results[1].language)

        val path = server.takeRequest().path ?: ""
        assertTrue(path.startsWith("/oracle/subtitle"))
        assertTrue(path.contains("name=Interstellar"))
    }

    @Test
    fun `api error code returns empty list`() = runTest {
        enqueue("""{"code":1,"result":"error","data":[]}""")
        assertTrue(provider().search(SubtitleQuery(mediaTitle = "x")).isEmpty())
    }

    @Test
    fun `malformed json returns empty list`() = runTest {
        enqueue("<html>403 Forbidden</html>")
        assertTrue(provider().search(SubtitleQuery(mediaTitle = "x")).isEmpty())
    }

    @Test
    fun `download rejects non http url`() = runTest {
        try {
            provider().download(
                SubtitleResult(
                    providerId = "xunlei",
                    providerItemId = "1",
                    language = "zh",
                    languageName = "ZH",
                    format = SubtitleFormat.SRT,
                    fileName = "a.srt",
                    downloadUrl = "/relative/path",
                ),
            )
            org.junit.Assert.fail("expected exception")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("无效"))
        }
        assertEquals(0, server.requestCount)
    }
}
