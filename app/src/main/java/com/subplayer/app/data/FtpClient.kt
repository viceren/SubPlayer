package com.subplayer.app.data

import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPFile
import org.apache.commons.net.ftp.FTPSClient
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Read-only FTP / FTPS client plus a loopback HTTP bridge.
 *
 * ExoPlayer cannot open `ftp://`, so playback goes through [FtpBridge]: a tiny
 * HTTP/1.1 server on 127.0.0.1 that streams a file out of an FTP server with
 * Range support (needed for seeking).
 *
 * Accepted address forms:
 *  - `ftp://host:port`  (plain FTP, default port 21)
 *  - `ftps://host:port` (FTPS; explicit AUTH TLS, or implicit TLS on port 990)
 *  - `host:port`        (plain FTP)
 */
class FtpClient {

  data class Target(val host: String, val port: Int, val secure: Boolean, val implicit: Boolean)

  fun parse(address: String): Target {
    val raw = address.trim()
    val (secure, cleaned) = when {
      raw.startsWith("ftps://", ignoreCase = true) -> true to raw.removePrefix("ftps://")
      raw.startsWith("ftp://", ignoreCase = true) -> false to raw.removePrefix("ftp://")
      else -> false to raw
    }
    val hostPort = cleaned.substringBefore('/').trim()
    val host = hostPort.substringBefore(':')
    val port = hostPort.substringAfter(':', "").toIntOrNull()
      ?: if (secure) 21 else 21
    require(host.isNotEmpty()) { "FTP 地址缺少主机名" }
    return Target(host, port, secure, secure && port == 990)
  }

  private fun newClient(target: Target): FTPClient =
    if (!target.secure) FTPClient() else FTPSClient("TLS", target.implicit)

  private fun connect(connection: RemoteConnection, target: Target): FTPClient {
    val client = newClient(target)
    // commons-net defaults to ISO-8859-1; use UTF-8 so non-ASCII names survive.
    client.setControlEncoding("UTF-8")
    return try {
      client.connect(target.host, target.port)
      if (!client.isConnected) throw IOException("无法连接 FTP 服务器 ${target.host}:${target.port}")
      val user = connection.username.ifBlank { "anonymous" }
      val pass = if (connection.username.isBlank()) "anonymous@" else connection.password
      if (!client.login(user, pass)) {
        throw IOException("FTP 登录失败 (${client.replyCode})")
      }
      client.setFileType(FTP.BINARY_FILE_TYPE)
      client.enterLocalPassiveMode()
      client
    } catch (t: Throwable) {
      runCatching { client.disconnect() }
      throw t
    }
  }

  fun list(connection: RemoteConnection, path: String): List<RemoteEntry> {
    val target = parse(connection.address)
    val client = connect(connection, target)
    return try {
      val remotePath = normalizePath(path)
      val files: Array<FTPFile> = client.listFiles(remotePath)
        ?: throw IOException("FTP 列目录失败 (${client.replyCode})")
      val entries = buildList {
        files.forEach { file ->
          val name = file.name
          if (name == "." || name == ".." || name.isNullOrBlank()) return@forEach
          val isDirectory = file.isDirectory
          val childPath = if (remotePath == "/") name else "${remotePath.trimEnd('/')}/$name"
          var size = if (isDirectory) 0L else file.size.coerceAtLeast(0L)
          if (!isDirectory && size == 0L) {
            size = runCatching { client.getSize(remotePath.trimEnd('/') + "/" + name) }
              .getOrNull()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
          }
          add(
            RemoteEntry(
              name = name,
              path = "/$childPath" + if (isDirectory) "/" else "",
              isDirectory = isDirectory,
              sizeBytes = size,
            ),
          )
        }
      }
      entries.sortedWith(
        compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase() },
      )
    } finally {
      runCatching {
        client.logout()
        client.disconnect()
      }
    }
  }

  /** Opens a binary stream; the caller must close it to finish the transfer. */
  fun openStream(connection: RemoteConnection, entryPath: String): Pair<InputStream, Long> {
    val target = parse(connection.address)
    val client = connect(connection, target)
    val remotePath = normalizePath(entryPath)
    val stream = runCatching { client.retrieveFileStream(remotePath) }
      .getOrElse {
        runCatching { client.disconnect() }
        throw IOException("FTP 打开文件失败: ${it.message}", it)
      }
      ?: throw IOException("FTP 打开文件失败: $remotePath (${client.replyCode})")
    // The data connection is only finalized once the stream is fully consumed.
    val wrapped = object : FilterInputStream(stream) {
      @Volatile
      var closed = false

      override fun close() {
        if (closed) return
        closed = true
        try {
          super.close()
        } finally {
          runCatching { client.completePendingCommand() }
          runCatching {
            client.logout()
            client.disconnect()
          }
        }
      }
    }
    return wrapped to 0L
  }

  private fun normalizePath(path: String): String {
    val trimmed = path.trim()
    if (trimmed.isEmpty() || trimmed == "/") return "/"
    return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
  }
}

/** Loopback HTTP server that exposes registered FTP files to the media player. */
object FtpBridge {

  private data class Registration(
    val connection: RemoteConnection,
    val path: String,
    val sizeHint: Long,
  )

  private val registrations = ConcurrentHashMap<String, Registration>()
  private val client = FtpClient()
  private var server: ServerSocket? = null

  @Synchronized
  fun register(connection: RemoteConnection, entry: RemoteEntry): String {
    val id = UUID.randomUUID().toString().replace("-", "")
    registrations[id] = Registration(connection, entry.path, entry.sizeBytes)
    if (registrations.size > 64) {
      registrations.keys.take(registrations.size - 64).forEach { registrations.remove(it) }
    }
    val port = ensureStarted()
    val encodedName = java.net.URLEncoder.encode(entry.name, "UTF-8")
    return "http://127.0.0.1:$port/f/$id/$encodedName"
  }

  @Synchronized
  private fun ensureStarted(): Int {
    server?.let { return it.localPort }
    val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    server = socket
    Thread {
      while (!socket.isClosed) {
        val accepted = runCatching { socket.accept() }.getOrNull() ?: break
        Thread { handle(accepted) }.apply { isDaemon = true }.start()
      }
    }.apply { isDaemon = true }.start()
    return socket.localPort
  }

  private fun handle(socket: Socket) {
    runCatching { socket.use { peer -> handleInner(peer) } }
  }

  private fun handleInner(peer: Socket) {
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

    val id = parts[1].removePrefix("/f/").substringBefore('/')
    val registration = registrations[id]
    val output = peer.getOutputStream()
    if (registration == null) {
      writeSimple(output, 404, "not found")
      return
    }

    val opened = runCatching { client0(registration) }.getOrNull()
    if (opened == null) {
      writeSimple(output, 502, "ftp read failed")
      return
    }
    val (stream, totalSize) = opened
    stream.use {
      var start = 0L
      var end = totalSize - 1
      var status = "200 OK"
      if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
        val spec = rangeHeader.removePrefix("bytes=").split(',').first()
        val firstPart = spec.substringBefore('-')
        val lastPart = spec.substringAfter('-', "")
        if (firstPart.isNotEmpty()) {
          start = firstPart.toLongOrNull() ?: 0L
          end = lastPart.toLongOrNull()?.coerceAtMost(totalSize - 1) ?: (totalSize - 1)
        } else if (lastPart.isNotEmpty()) {
          start = (totalSize - (lastPart.toLongOrNull() ?: 0L)).coerceAtLeast(0L)
        }
        end = end.coerceAtMost(totalSize - 1)
        status = "206 Partial Content"
      }
      val length = (end - start + 1).coerceAtLeast(0L)

      val header = buildString {
        append("HTTP/1.1 $status\r\n")
        append("Content-Type: video/mp4\r\n")
        append("Accept-Ranges: bytes\r\n")
        append("Content-Length: $length\r\n")
        if (status.startsWith("206")) {
          append("Content-Range: bytes $start-$end/$totalSize\r\n")
        }
        append("Connection: close\r\n\r\n")
      }
      output.write(header.toByteArray())
      output.flush()

      var toSkip = start
      while (toSkip > 0) {
        val skipped = it.skip(toSkip)
        if (skipped <= 0) {
          val probe = it.read()
          if (probe < 0) break
          toSkip--
        } else {
          toSkip -= skipped
        }
      }

      val buffer = ByteArray(64 * 1024)
      var remaining = length
      while (remaining > 0) {
        val read = it.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (read < 0) break
        output.write(buffer, 0, read)
        remaining -= read
      }
      output.flush()
    }
  }

  private fun client0(registration: Registration): Pair<InputStream, Long> =
    client.openStream(registration.connection, registration.path).let { (stream, size) ->
      stream to (if (size > 0) size else registration.sizeHint)
    }

  private fun writeSimple(output: OutputStream, code: Int, message: String) {
    val body = message.toByteArray()
    val header = "HTTP/1.1 $code Error\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
    output.write(header.toByteArray())
    output.write(body)
    output.flush()
  }
}
