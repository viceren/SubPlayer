package com.replica.core.network.mediaserver

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 网络媒体库客户端：MockWebServer 验证 Plex/Emby/Navidrome 认证与列表解析。 */
class MediaServerClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun client(type: MediaServerType) = MediaServerClient(
        type,
        server.url("/").toString().trimEnd('/'),
        "user",
        "pass",
    )

    private fun json(body: String) = server.enqueue(
        MockResponse().setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody(body),
    )

    @Test
    fun `media server type parsing`() {
        assertEquals(MediaServerType.PLEX, MediaServerType.fromKey("plex"))
        assertEquals(MediaServerType.EMBY, MediaServerType.fromKey("jellyfin"))
        assertEquals(MediaServerType.NAVIDROME, MediaServerType.fromKey("subsonic"))
        assertEquals(MediaServerType.EMBY, MediaServerType.fromKey(null))
    }

    @Test
    fun `plex auth and list audio`() = runTest {
        json("""{"user":{"authentication_token":"plex-token"}}""")
        json(
            """{"MediaContainer":{"Metadata":[
                {"ratingKey":"12","title":"Song A","artist":"Artist X","album":"Album Y","duration":180000,
                 "Media":[{"Part":[{"id":"77"}]}]}
            ]}}""",
        )
        val c = client(MediaServerType.PLEX)
        assertTrue(c.authenticate())
        val tracks = c.listAudio()
        assertEquals(1, tracks.size)
        assertEquals("Song A", tracks[0].title)
        assertEquals("Artist X", tracks[0].artist)
        assertEquals(180_000L, tracks[0].durationMs)
        assertTrue(tracks[0].streamUrl.contains("X-Plex-Token=plex-token"))
        assertTrue(tracks[0].streamUrl.contains("/library/parts/77/"))

        server.takeRequest() // sign_in
        val listReq = server.takeRequest()
        assertTrue(listReq.path!!.contains("type=10"))
    }

    @Test
    fun `emby auth and list audio`() = runTest {
        json("""{"AccessToken":"emby-token","User":{"Id":"u1"}}""")
        json(
            """{"Items":[
                {"Id":"song1","Name":"Song B","Artists":["Artist Z"],"Album":"Album W","RunTimeTicks":12000000000}
            ]}""",
        )
        val c = client(MediaServerType.EMBY)
        assertTrue(c.authenticate())
        val tracks = c.listAudio()
        assertEquals(1, tracks.size)
        assertEquals("Song B", tracks[0].title)
        assertEquals("Artist Z", tracks[0].artist)
        assertEquals(1_200_000L, tracks[0].durationMs)
        assertTrue(tracks[0].streamUrl.contains("api_key=emby-token"))

        server.takeRequest() // auth
        val listReq = server.takeRequest()
        assertTrue(listReq.path!!.contains("Type=Audio"))
    }

    @Test
    fun `navidrome ping and search`() = runTest {
        json("""{"subsonic-response":{"status":"ok"}}""")
        json(
            """{"subsonic-response":{"searchResult3":{"song":[
                {"id":"s1","title":"Song C","artist":"Artist N","album":"Album Q","duration":200}
            ]}}}""",
        )
        val c = client(MediaServerType.NAVIDROME)
        assertTrue(c.authenticate())
        val tracks = c.listAudio()
        assertEquals(1, tracks.size)
        assertEquals("Song C", tracks[0].title)
        assertEquals(200_000L, tracks[0].durationMs)
        assertTrue(tracks[0].streamUrl.contains("&id=s1"))

        val ping = server.takeRequest()
        assertTrue(ping.path!!.contains("/rest/ping"))
        val search = server.takeRequest()
        assertTrue(search.path!!.contains("songCount=200"))
    }

    @Test
    fun `auth failure returns false`() = runTest {
        json("""{"user":{}}""")
        val c = client(MediaServerType.PLEX)
        org.junit.Assert.assertFalse(c.authenticate())
    }
}
