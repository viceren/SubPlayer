package com.replica.app.ui.network

import com.replica.core.data.local.entity.NetworkProtocols
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 连接向导的表单校验/默认端口等纯逻辑。 */
class NetworkFormLogicTest {

    @Test
    fun `minimal valid webdav form passes`() {
        val form = ConnectionForm(
            host = "nas.local",
            port = "",
            username = "viceren",
            password = "p",
        )
        assertNull(validateConnectionForm(form))
        assertEquals(80, form.effectivePort)
    }

    @Test
    fun `blank host is rejected`() {
        val form = ConnectionForm(host = "   ", username = "u")
        assertEquals("请填写服务器地址", validateConnectionForm(form))
    }

    @Test
    fun `host with space is rejected`() {
        val form = ConnectionForm(host = "nas local", username = "u")
        assertEquals("服务器地址不能包含空格", validateConnectionForm(form))
    }

    @Test
    fun `out of range port is rejected`() {
        assertEquals("端口应在 1–65535 之间", validateConnectionForm(ConnectionForm(host = "h", port = "70000", username = "u")))
        assertEquals("端口应在 1–65535 之间", validateConnectionForm(ConnectionForm(host = "h", port = "0", username = "u")))
    }

    @Test
    fun `blank username rejected unless anonymous`() {
        val named = ConnectionForm(host = "h", username = "")
        assertEquals("请填写用户名，或勾选匿名访问", validateConnectionForm(named))

        val anon = named.copy(anonymous = true)
        assertNull(validateConnectionForm(anon))
    }

    @Test
    fun `base path must start with slash`() {
        val bad = ConnectionForm(host = "h", username = "u", basePath = "media/films")
        assertEquals("路径应以 / 开头", validateConnectionForm(bad))

        val good = bad.copy(basePath = "/media/films")
        assertNull(validateConnectionForm(good))
    }

    @Test
    fun `default ports per protocol`() {
        assertEquals(80, defaultPortFor(NetworkProtocols.WEBDAV, useTls = false))
        assertEquals(443, defaultPortFor(NetworkProtocols.WEBDAV, useTls = true))
        assertEquals(445, defaultPortFor(NetworkProtocols.SMB, useTls = false))
        assertEquals(21, defaultPortFor(NetworkProtocols.FTP, useTls = false))
        assertEquals(22, defaultPortFor(NetworkProtocols.SFTP, useTls = false))
    }

    @Test
    fun `remote files sort directories first then by name`() {
        val files = listOf(
            file("b.mp4", isDirectory = false),
            file("Zebra", isDirectory = true),
            file("apple", isDirectory = false),
            file("Alpha", isDirectory = true),
        )
        val sorted = sortRemoteFiles(files)
        assertEquals(listOf("Alpha", "Zebra", "apple", "b.mp4"), sorted.map { it.name })
    }

    @Test
    fun `breadcrumbs show every level for deep path`() {
        val crumbs = breadcrumbs("/media/films/2024")
        assertEquals(
            listOf("/" to "根目录", "/media" to "media", "/media/films" to "films", "/media/films/2024" to "2024"),
            crumbs,
        )
    }

    @Test
    fun `breadcrumbs normalize odd inputs`() {
        assertEquals(listOf("/" to "根目录"), breadcrumbs(""))
        assertEquals(listOf("/" to "根目录"), breadcrumbs("/"))
        // 不以 / 开头视作相对路径，归一成根目录（避免拼出 //media 这种脏 URL）
        assertEquals(listOf("/" to "根目录"), breadcrumbs("relative/path"))
        // 连续 / 与结尾 / 都归一：空段被过滤，不会出现 "/a" → "/a/" 重复项
        assertEquals(
            listOf("/" to "根目录", "/a" to "a", "/a/b" to "b"),
            breadcrumbs("/a//b/"),
        )
    }

    private fun file(name: String, isDirectory: Boolean) =
        com.replica.core.network.model.RemoteFile(
            name = name,
            path = "/$name",
            isDirectory = isDirectory,
            size = 100,
        )
}
