package com.replica.core.danmu

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class DanmakuClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: DanmakuClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start(java.net.InetAddress.getByName("127.0.0.1"), 0) }
        client = DanmakuClient(
            source = DanmakuSource("test", "test", server.url("/").toString().trimEnd('/')),
            client = OkHttpClient(),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `search parses nested anime episodes`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """
                {"animes":[{"animeId":1,"animeTitle":"进击的巨人","episodes":[
                  {"episodeId":100,"episodeTitle":"第 16 话","episodeNumber":16}
                ]}]}
                """.trimIndent(),
            ),
        )
        val episodes = client.searchEpisodes("进击的巨人")
        assertEquals(1, episodes.size)
        assertEquals("进击的巨人", episodes[0].animeTitle)
        assertEquals(100L, episodes[0].episodeId)
        assertEquals(16, episodes[0].episodeNumber)
        val path = server.takeRequest().path.orEmpty()
        assertEquals(true, path.startsWith("/api/v2/search/episodes?anime="))
    }

    @Test
    fun `fetch danmaku parses xml`() = runBlocking {
        server.enqueue(MockResponse().setBody("<i><d p=\"3.5,1,25,16777215\">弹幕</d></i>"))
        val list = client.fetchDanmaku(100)
        assertEquals(1, list.size)
        assertEquals(3.5, list[0].timeSec, 0.0001)
        assertEquals("弹幕", list[0].text)
        assertEquals("/api/v2/comment/100?format=xml", server.takeRequest().path.orEmpty())
    }

    @Test
    fun `network failure degrades to empty list`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(emptyList<DanmakuEpisode>(), client.searchEpisodes("x"))
    }
}
