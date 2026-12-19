package com.replica.core.subtitle.providers

import com.replica.core.subtitle.ApiKeyStore
import com.replica.core.subtitle.SubtitleQuery
import com.replica.core.subtitle.SubtitleResult
import com.replica.core.subtitle.SubtitleFormat
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.io.File
import java.net.URLDecoder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** SubDL 端点的实测校正：/api/v1、film_name、大写语言、status 字段、相对下载路径。 */
class SubdlProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var dir: File

    private class FakeKeys : ApiKeyStore {
        override suspend fun get(providerId: String): String? = if (providerId == "subdl") "fake-key" else null
        override suspend fun put(providerId: String, key: String) = Unit
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start(java.net.InetAddress.getByName("127.0.0.1"), 0) }
        dir = File(System.getProperty("java.io.tmpdir"), "subdl-${System.nanoTime()}")
    }

    @After
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun provider(): SubdlProvider = SubdlProvider(
        FakeKeys(),
        HttpSubtitleClient.create(),
        File(dir, "subs"),
        baseUrl = server.url("/api/v1").toString().trimEnd('/'),
        downloadBase = server.url("/dl").toString().trimEnd('/'),
    )

    private fun enqueue(json: String) {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(json),
        )
    }

    /** 解析 query 为 map（处理 URL 编码）。 */
    private fun RecordedRequest.queryMap(): Map<String, String> {
        val raw = path?.substringAfter('?', "") ?: ""
        if (raw.isEmpty()) return emptyMap()
        return raw.split('&').mapNotNull { kv ->
            val i = kv.indexOf('=')
            if (i <= 0) null else {
                URLDecoder.decode(kv.substring(0, i), "UTF-8") to URLDecoder.decode(kv.substring(i + 1), "UTF-8")
            }
        }.toMap()
    }

    @Test
    fun `search uses v1 endpoint and official parameter names`() = runTest {
        enqueue(
            """
            {"status":true,"subtitles":[
              {"name":"Interstellar.2014.srt","language":"EN","url":"/sd/123/4"},
              {"name":"星际穿越.srt","language":"ZH","url":"/sd/456/7"}
            ]}
            """.trimIndent(),
        )
        val results = provider().search(SubtitleQuery(mediaTitle = "Interstellar 2014", languages = listOf("zh", "en")))
        assertEquals(2, results.size)
        assertEquals("EN", results[0].languageName)
        assertEquals("en", results[0].language)
        assertEquals("/sd/123/4", results[0].downloadUrl)

        val q = server.takeRequest().queryMap()
        assertEquals("fake-key", q["api_key"])
        assertEquals("Interstellar 2014", q["film_name"])
        assertEquals("ZH,EN", q["languages"]) // 大写 ISO 代码
        assertEquals("30", q["subs_per_page"])
    }

    @Test
    fun `imdb id takes precedence over film name`() = runTest {
        enqueue("""{"status":true,"subtitles":[]}""")
        provider().search(SubtitleQuery(mediaTitle = "Ignored", imdbId = "tt0816692"))
        val q = server.takeRequest().queryMap()
        assertEquals("tt0816692", q["imdb_id"])
        assertEquals(null, q["film_name"])
    }

    @Test
    fun `status false not found returns empty list`() = runTest {
        enqueue("""{"status":false,"error":"Can't find the movie"}""")
        assertTrue(provider().search(SubtitleQuery(mediaTitle = "unknown")).isEmpty())
    }

    @Test
    fun `status false real error throws`() = runTest {
        enqueue("""{"status":false,"error":"API key quota exceeded"}""")
        try {
            provider().search(SubtitleQuery(mediaTitle = "x"))
            org.junit.Assert.fail("expected exception")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("quota"))
        }
    }

    @Test
    fun `download rejects absolute url to prevent ssrf`() = runTest {
        try {
            provider().download(
                SubtitleResult(
                    providerId = "subdl",
                    providerItemId = "1",
                    language = "en",
                    languageName = "EN",
                    format = SubtitleFormat.SRT,
                    fileName = "a.srt",
                    downloadUrl = "http://evil.example/x",
                ),
            )
            org.junit.Assert.fail("expected exception")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("不是相对路径"))
        }
        assertEquals(0, server.requestCount)
    }
}
