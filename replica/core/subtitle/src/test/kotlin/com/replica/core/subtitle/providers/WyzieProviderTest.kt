package com.replica.core.subtitle.providers

import com.replica.core.subtitle.ApiKeyStore
import com.replica.core.subtitle.SubtitleQuery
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

/** Wyzie 2026 契约：必须 key + id（IMDb/TMDB），不支持 query 文本检索。 */
class WyzieProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var dir: File

    private class FakeKeys : ApiKeyStore {
        override suspend fun get(providerId: String): String? = if (providerId == "wyzie") "fake-key" else null
        override suspend fun put(providerId: String, key: String) = Unit
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start(java.net.InetAddress.getByName("127.0.0.1"), 0) }
        dir = File(System.getProperty("java.io.tmpdir"), "wyzie-${System.nanoTime()}")
    }

    @After
    fun tearDown() {
        server.shutdown()
        dir.deleteRecursively()
    }

    private fun provider() = WyzieProvider(
        FakeKeys(),
        HttpSubtitleClient.create(),
        File(dir, "subs"),
        baseUrl = server.url("/").toString().trimEnd('/'),
    )

    private fun queryMap(raw: String): Map<String, String> =
        raw.substringAfter('?', "").split('&').mapNotNull { kv ->
            val i = kv.indexOf('=')
            if (i <= 0) null else {
                URLDecoder.decode(kv.substring(0, i), "UTF-8") to URLDecoder.decode(kv.substring(i + 1), "UTF-8")
            }
        }.toMap()

    private fun enqueue(json: String) {
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(json))
    }

    @Test
    fun `search sends id and key and parses official fields`() = runTest {
        enqueue(
            """
            [{"id":"1955024019","url":"https://sub.wyzie.io/c/abc?tok=x","language":"en",
              "display":"English","format":"srt","fileName":"the.martian.srt",
              "downloadCount":48213,"isHearingImpaired":true,"machine":false}]
            """.trimIndent(),
        )
        val results = provider().search(
            SubtitleQuery(mediaTitle = "The Martian", imdbId = "tt3659388", languages = listOf("en")),
        )
        assertEquals(1, results.size)
        assertEquals("the.martian.srt", results[0].fileName)
        assertEquals("English", results[0].languageName)
        assertEquals("en", results[0].language)
        assertEquals(48213, results[0].downloadCount)
        assertTrue(results[0].hearingImpaired)

        val q = queryMap(server.takeRequest().path ?: "")
        assertEquals("tt3659388", q["id"])   // tt 前缀保留
        assertEquals("fake-key", q["key"])
        assertEquals("en", q["language"])
    }

    @Test
    fun `search without imdb id returns empty without hitting network`() = runTest {
        val results = provider().search(SubtitleQuery(mediaTitle = "Interstellar"))
        assertTrue(results.isEmpty())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `season and episode are forwarded`() = runTest {
        enqueue("[]")
        provider().search(
            SubtitleQuery(mediaTitle = "Show", imdbId = "tt0121955", season = 1, episode = 2),
        )
        val q = queryMap(server.takeRequest().path ?: "")
        assertEquals("1", q["season"])
        assertEquals("2", q["episode"])
    }

    @Test
    fun `format falls back to file name extension`() = runTest {
        enqueue(
            """[{"id":"1","url":"https://x/1","language":"zh","fileName":"a.ass"}]""".trimIndent(),
        )
        val results = provider().search(SubtitleQuery(mediaTitle = "x", imdbId = "tt1"))
        assertEquals(com.replica.core.subtitle.SubtitleFormat.ASS, results[0].format)
    }
}
