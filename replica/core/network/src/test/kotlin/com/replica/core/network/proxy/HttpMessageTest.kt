package com.replica.core.network.proxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpMessageTest {

    @Test
    fun `parse request line splits method target version`() {
        val line = HttpMessage.parseRequestLine("GET /stream?MARK=42 HTTP/1.1")
        assertEquals("GET", line!!.method)
        assertEquals("/stream", line.path)
        assertEquals("MARK=42", line.query)
        assertEquals("HTTP/1.1", line.httpVersion)
    }

    @Test
    fun `parse request line rejects garbage`() {
        assertNull(HttpMessage.parseRequestLine("GARBAGE"))
    }

    @Test
    fun `parse headers lowercases keys`() {
        val headers = HttpMessage.parseHeaders(
            listOf("Range: bytes=0-99", "USER-AGENT: test/1.0", "bad-line"),
        )
        assertEquals("bytes=0-99", headers["range"])
        assertEquals("test/1.0", headers["user-agent"])
        assertTrue(headers.size == 2)
    }

    @Test
    fun `parse task id ignores unknown params`() {
        assertNull(HttpMessage.parseTaskId("/stream"))
        assertNull(HttpMessage.parseTaskId("/stream?other=1"))
        assertEquals(42L, HttpMessage.parseTaskId("/stream?other=1&MARK=42"))
        assertEquals(7L, HttpMessage.parseTaskId("/stream?MARK=7&other=1"))
    }

    @Test
    fun `parse task id tolerates missing and malformed values`() {
        assertNull(HttpMessage.parseTaskId("/stream?MARK="))
        assertNull(HttpMessage.parseTaskId("/stream?MARK=abc"))
        assertEquals(0L, HttpMessage.parseTaskId("/stream?MARK=0"))
    }

    @Test
    fun `parse range handles start end suffix and rejection`() {
        assertEquals(0L..99L, HttpMessage.parseRange("bytes=0-99", 100))
        assertEquals(50L..99L, HttpMessage.parseRange("bytes=50-", 100))
        assertEquals(90L..99L, HttpMessage.parseRange("bytes=-10", 100))
        assertNull(HttpMessage.parseRange("items=0-1", 100))
        assertNull(HttpMessage.parseRange("bytes=abc-def", 100))
        assertNull(HttpMessage.parseRange("bytes=0-1", 0))
        // 越界被夹紧到文件末尾
        assertEquals(0L..99L, HttpMessage.parseRange("bytes=0-999", 100))
    }
}
