package com.replica.app.ui.scan

import java.net.URLDecoder

/**
 * 解析"扫码添加网络连接"二维码文本（纯函数，便于单测）。
 *
 * 支持两种格式：
 * 1. 完整：`subplayer://connect?protocol=WEBDAV&host=192.168.1.5&port=5005&path=/&username=a&password=b`
 * 2. 简写：`http://192.168.1.5:5005/dav`（推断为 WebDAV，端口按 scheme）
 */
data class ScannedConnection(
    val protocol: String,
    val host: String,
    val port: Int?,
    val path: String,
    val username: String?,
    val password: String?,
    val displayName: String?,
)

object ConnectionQrParser {

    fun parse(raw: String): ScannedConnection? {
        val text = raw.trim()
        if (text.isBlank()) return null
        return runCatching {
            when {
                text.startsWith("subplayer://", ignoreCase = true) -> parseDeepLink(text)
                text.startsWith("http://", true) || text.startsWith("https://", true) -> parseHttp(text)
                else -> null
            }
        }.getOrDefault(null)
    }

    private fun parseDeepLink(text: String): ScannedConnection {
        val query = text.substringAfter("?", "")
        val params = query.split("&").mapNotNull { part ->
            val key = part.substringBefore("=")
            val value = part.substringAfter("=", "")
            if (key.isBlank()) null else key to decode(value)
        }.toMap()
        val host = params["host"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("扫码内容缺少 host")
        return ScannedConnection(
            protocol = params["protocol"]?.uppercase() ?: "WEBDAV",
            host = host,
            port = params["port"]?.toIntOrNull(),
            path = params["path"]?.takeIf { it.isNotBlank() } ?: "/",
            username = params["username"],
            password = params["password"],
            displayName = params["name"],
        )
    }

    private fun parseHttp(text: String): ScannedConnection {
        val uri = java.net.URI(text)
        val host = uri.host ?: throw IllegalArgumentException("扫码 URL 缺少 host")
        val schemePort = if (uri.scheme.equals("https", true)) 443 else 80
        return ScannedConnection(
            protocol = "WEBDAV",
            host = host,
            port = if (uri.port > 0) uri.port else schemePort,
            path = uri.path?.takeIf { it.isNotBlank() } ?: "/",
            username = null,
            password = null,
            displayName = null,
        )
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}
