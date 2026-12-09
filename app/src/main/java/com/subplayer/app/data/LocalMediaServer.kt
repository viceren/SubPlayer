package com.subplayer.app.data

import android.util.Log
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Serves local files over HTTP on the phone's LAN address so a DLNA renderer can
 * pull them. SSDP/AVTransport can only hand out URLs, and a renderer on the same
 * Wi-Fi cannot read `content://` or the phone's private storage.
 *
 * Verified with HTTP Range: renderers seek, and a single 200-only server would
 * make seeking fail.
 */
object LocalMediaServer {

  private const val TAG = "LocalMediaServer"

  private val files = ConcurrentHashMap<String, File>()
  private var server: ServerSocket? = null

  /** Port the server listens on, or 0 when not started. */
  val port: Int @Synchronized get() = server?.localPort ?: 0

  /** The phone's LAN IPv4, used to build a URL a renderer can reach. */
  fun lanAddress(): String? {
    return runCatching {
      NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.asSequence() }
        .filter { !it.isLoopbackAddress && it.address.size == 4 }
        .map { it.hostAddress.orEmpty() }
        .firstOrNull { it.startsWith("192.168.") || it.startsWith("10.") || it.startsWith("172.") }
    }.getOrNull()
  }

  /** Registers a file and returns a LAN URL the renderer can fetch. */
  @Synchronized
  fun publish(file: File, name: String): String? {
    val startPort = ensureStarted() ?: return null
    val id = UUID.randomUUID().toString().replace("-", "")
    files[id] = file
    if (files.size > 32) {
      files.keys.take(files.size - 32).forEach { files.remove(it) }
    }
    val host = lanAddress() ?: "127.0.0.1"
    val safeName = java.net.URLEncoder.encode(name, "UTF-8")
    val url = "http://$host:$startPort/m/$id/$safeName"
    Log.d(TAG, "published $name -> $url")
    return url
  }

  @Synchronized
  private fun ensureStarted(): Int? {
    server?.let { return it.localPort }
    return runCatching {
      val socket = ServerSocket(0, 16, InetAddress.getByName("0.0.0.0"))
      server = socket
      Thread {
        while (!socket.isClosed) {
          val accepted = runCatching { socket.accept() }.getOrNull() ?: break
          Thread { handle(accepted) }.apply { isDaemon = true }.start()
        }
      }.apply { isDaemon = true }.start()
      socket.localPort
    }.onFailure { Log.e(TAG, "start failed", it) }.getOrNull()
  }

  private fun handle(socket: Socket) {
    runCatching { socket.use { serve(it) } }
      .onFailure { Log.d(TAG, "connection ended: ${it.message}") }
  }

  private fun serve(peer: Socket) {
    val input = peer.getInputStream().bufferedReader()
    val requestLine = input.readLine() ?: return
    val parts = requestLine.split(' ')
    if (parts.size < 2) return
    var rangeHeader: String? = null
    while (true) {
      val line = input.readLine() ?: break
      if (line.isEmpty()) break
      if (line.lowercase().startsWith("range:")) rangeHeader = line.substringAfter(':').trim()
    }

    val path = parts[1]
    val id = path.removePrefix("/m/").substringBefore('/')
    val file = files[id]
    val output = peer.getOutputStream()
    if (file == null || !file.isFile) {
      writeSimple(output, 404, "not found")
      return
    }

    val total = file.length()
    var start = 0L
    var end = total - 1
    var code = "200 OK"
    if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
      val spec = rangeHeader.removePrefix("bytes=").split(',').first()
      val first = spec.substringBefore('-')
      val last = spec.substringAfter('-', "")
      if (first.isNotEmpty()) {
        start = first.toLongOrNull() ?: 0L
        end = last.toLongOrNull()?.coerceAtMost(total - 1) ?: (total - 1)
      } else if (last.isNotEmpty()) {
        start = (total - (last.toLongOrNull() ?: 0L)).coerceAtLeast(0L)
      }
      code = "206 Partial Content"
    }
    val length = (end - start + 1).coerceAtLeast(0L)

    val header = buildString {
      append("HTTP/1.1 $code\r\n")
      append("Content-Type: application/octet-stream\r\n")
      append("Accept-Ranges: bytes\r\n")
      append("Content-Length: $length\r\n")
      if (code.startsWith("206")) append("Content-Range: bytes $start-$end/$total\r\n")
      append("Connection: close\r\n\r\n")
    }
    output.write(header.toByteArray())
    output.flush()

    file.inputStream().use { stream ->
      skipFully(stream, start)
      var remaining = length
      val buffer = ByteArray(64 * 1024)
      while (remaining > 0) {
        val read = stream.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (read < 0) break
        output.write(buffer, 0, read)
        remaining -= read
      }
      output.flush()
    }
  }

  private fun skipFully(stream: InputStream, count: Long) {
    var toSkip = count
    while (toSkip > 0) {
      val skipped = stream.skip(toSkip)
      if (skipped <= 0) {
        if (stream.read() < 0) return
        toSkip--
      } else {
        toSkip -= skipped
      }
    }
  }

  private fun writeSimple(output: OutputStream, code: Int, message: String) {
    val body = message.toByteArray()
    val header = "HTTP/1.1 $code Error\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
    output.write(header.toByteArray())
    output.write(body)
    output.flush()
  }
}
