package com.replica.app.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionQrParserTest {

    @Test
    fun `parses full deeplink with all fields`() {
        val c = ConnectionQrParser.parse(
            "subplayer://connect?protocol=SMB&host=192.168.1.5&port=445&path=/share&username=alice&password=p%40ss&name=NAS",
        )!!
        assertEquals("SMB", c.protocol)
        assertEquals("192.168.1.5", c.host)
        assertEquals(445, c.port)
        assertEquals("/share", c.path)
        assertEquals("alice", c.username)
        assertEquals("p@ss", c.password)
        assertEquals("NAS", c.displayName)
    }

    @Test
    fun `parses http shorthand as webdav with port`() {
        val c = ConnectionQrParser.parse("http://192.168.1.5:5005/dav")!!
        assertEquals("WEBDAV", c.protocol)
        assertEquals("192.168.1.5", c.host)
        assertEquals(5005, c.port)
        assertEquals("/dav", c.path)
    }

    @Test
    fun `defaults and invalid input`() {
        val c = ConnectionQrParser.parse("subplayer://connect?host=1.2.3.4")!!
        assertEquals("WEBDAV", c.protocol)
        assertEquals("/", c.path)
        assertNull(ConnectionQrParser.parse(""))
        assertNull(ConnectionQrParser.parse("not a url"))
        assertNull(ConnectionQrParser.parse("subplayer://connect?path=/"))
    }
}
