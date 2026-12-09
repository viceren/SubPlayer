package com.subplayer.app.data

import android.net.Uri
import androidx.core.net.toUri
import android.util.Xml
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Read-only WebDAV client: PROPFIND Depth:1 listing plus URL/credential helpers
 * used to hand a streamable URL to the media player.
 */
class WebDavClient(
  private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build(),
) {

  fun list(connection: RemoteConnection, path: String): List<RemoteEntry> {
    val url = baseUrl(connection) + path.trimStart('/')
    val request = Request.Builder()
      .url(url)
      .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE))
      .header("Depth", "1")
      .apply { authHeader(connection)?.let { header("Authorization", it) } }
      .build()

    client.newCall(request).execute().use { response ->
      when {
        response.code == 401 || response.code == 403 -> throw IOException("认证失败 (HTTP ${response.code})")
        response.code == 404 -> throw IOException("路径不存在 (404)")
        !response.isSuccessful -> throw IOException("服务器返回 HTTP ${response.code}")
      }
      return parse(response.body.byteStream(), path)
    }
  }

  fun fileUrl(connection: RemoteConnection, path: String): String =
    baseUrl(connection) + path.trimStart('/')

  fun authHeader(connection: RemoteConnection): String? =
    if (connection.username.isBlank()) null
    else Credentials.basic(connection.username, connection.password)

  fun baseUrl(connection: RemoteConnection): String =
    connection.address.trim().let { if (it.endsWith("/")) it else "$it/" }

  private fun parse(stream: InputStream, requestedPath: String): List<RemoteEntry> {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    parser.setInput(stream, null)

    val entries = mutableListOf<RemoteEntry>()
    var inResponse = false
    var href: String? = null
    var displayName: String? = null
    var size = 0L
    var isCollection = false

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      if (event == XmlPullParser.START_TAG) {
        when (parser.name) {
          "response" -> {
            inResponse = true
            href = null
            displayName = null
            size = 0L
            isCollection = false
          }
          "href" -> if (inResponse) href = parser.nextText()
          "displayname" -> if (inResponse) displayName = parser.nextText()
          "getcontentlength" -> if (inResponse) size = parser.nextText().trim().toLongOrNull() ?: 0L
          "collection" -> if (inResponse) isCollection = true
        }
      } else if (event == XmlPullParser.END_TAG && parser.name == "response" && inResponse) {
        inResponse = false
        val rawHref = href
        if (!rawHref.isNullOrBlank()) {
          val encodedPath = encodedPathOf(rawHref)
          // Skip the collection describing the folder we asked about.
          if (encodedPath.trimEnd('/') != requestedPath.trimEnd('/')) {
            val fallbackName = Uri.decode(encodedPath.trimEnd('/').substringAfterLast('/'))
            entries += RemoteEntry(
              name = displayName?.takeIf { it.isNotBlank() } ?: fallbackName,
              path = encodedPath,
              isDirectory = isCollection,
              sizeBytes = size,
            )
          }
        }
      }
      event = parser.next()
    }

    return entries.sortedWith(
      compareByDescending<RemoteEntry> { it.isDirectory }
        .thenBy { it.name.lowercase() },
    )
  }

  /** Some servers return an absolute URL in <href>, others only a path. */
  private fun encodedPathOf(href: String): String {
    val withoutQuery = href.substringBefore('?')
    val path = if (withoutQuery.startsWith("http://") || withoutQuery.startsWith("https://")) {
      withoutQuery.toUri().encodedPath.orEmpty()
    } else {
      withoutQuery
    }
    val normalized = if (path.startsWith("/")) path else "/$path"
    return normalized
  }

  private companion object {
    val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
    const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?>
<D:propfind xmlns:D="DAV:">
  <D:prop>
    <D:displayname/>
    <D:resourcetype/>
    <D:getcontentlength/>
    <D:getlastmodified/>
  </D:prop>
</D:propfind>"""
  }
}
