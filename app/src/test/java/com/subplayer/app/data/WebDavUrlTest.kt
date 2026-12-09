package com.subplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WebDavUrlTest {

  private fun conn(address: String): RemoteConnection =
    RemoteConnection(
      id = "1",
      kind = RemoteConnection.Kind.WEBDAV,
      name = "test",
      address = address,
      username = "",
      password = "",
    )

  @Test
  fun `baseUrl appends trailing slash`() {
    assertEquals("http://host:18080/dav/", WebDavClient().baseUrl(conn("http://host:18080/dav")))
    assertEquals("http://host:18080/dav/", WebDavClient().baseUrl(conn("http://host:18080/dav/")))
    assertEquals("http://host:18080/", WebDavClient().baseUrl(conn("  http://host:18080  ")))
  }
}
