package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SmbParseTest {

  @Test
  fun `parses smb url with port and share`() {
    val t = SmbClient().parse("smb://192.168.1.10:445/share", "/folder/video.mp4")
    assertEquals("192.168.1.10", t.host)
    assertEquals(445, t.port)
    assertEquals("share", t.share)
    assertEquals("folder/video.mp4", t.path)
  }

  @Test
  fun `defaults port to 445 when absent`() {
    val t = SmbClient().parse("smb://nas.local/share", "/x.mp4")
    assertEquals("nas.local", t.host)
    assertEquals(445, t.port)
    assertEquals("share", t.share)
  }

  @Test
  fun `custom port and trailing slashes`() {
    val t = SmbClient().parse("smb://192.168.1.5:1445/media/", "/dir/")
    assertEquals("192.168.1.5", t.host)
    assertEquals(1445, t.port)
    assertEquals("media", t.share)
    assertEquals("dir", t.path)
  }

  @Test
  fun `missing share leaves it empty`() {
    val t = SmbClient().parse("smb://192.168.1.10:445", "/x.mp4")
    assertEquals("", t.share)
  }
}
