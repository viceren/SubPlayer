package com.subplayer.app.data

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * SMB browsing plus a loopback HTTP bridge.
 *
 * ExoPlayer cannot open `smb://`, so playback goes through [SmbBridge]: a tiny
 * HTTP/1.1 server on 127.0.0.1 that streams a file out of an SMB share with
 * Range support (needed for seeking).
 */
class SmbClient {

  data class Target(val host: String, val port: Int, val share: String, val path: String)

  fun parse(address: String, path: String): Target {
    val cleaned = address.removePrefix("smb://").trimEnd('/')
    val hostPort = cleaned.substringBefore('/')
    val share = cleaned.substringAfter('/', "").substringBefore('/')
    val host = hostPort.substringBefore(':')
    val port = hostPort.substringAfter(':', "445").toIntOrNull() ?: 445
    return Target(host, port, share, path.trim('/'))
  }

  fun list(connection: RemoteConnection, path: String): List<RemoteEntry> {
    val target = parse(connection.address, path)
    if (target.share.isEmpty()) {
      throw IOException("地址需包含共享名，例如 smb://192.168.1.10:445/share")
    }
    SMBClient().use { client ->
      client.connect(target.host, target.port).use { conn ->
        val auth = AuthenticationContext(connection.username, connection.password.toCharArray(), null)
        conn.authenticate(auth).use { session ->
          val share = session.connectShare(target.share) as? DiskShare
            ?: throw IOException("无法打开共享 ${target.share}")
          share.use {
            val entries = mutableListOf<RemoteEntry>()
            share.list(target.path).forEach { info ->
              val name = info.fileName
              if (name == "." || name == "..") return@forEach
              val isDirectory =
                (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
              val childPath = if (target.path.isEmpty()) name else "${target.path}/$name"
              entries += RemoteEntry(
                name = name,
                path = "/$childPath" + if (isDirectory) "/" else "",
                isDirectory = isDirectory,
                sizeBytes = info.endOfFile,
              )
            }
            return entries.sortedWith(
              compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase() },
            )
          }
        }
      }
    }
  }

  fun openStream(connection: RemoteConnection, entryPath: String): Pair<InputStream, Long> {
    val target = parse(connection.address, entryPath)
    val client = SMBClient()
    val conn = client.connect(target.host, target.port)
    val auth = AuthenticationContext(connection.username, connection.password.toCharArray(), null)
    val session = conn.authenticate(auth)
    val share = session.connectShare(target.share) as? DiskShare
      ?: throw IOException("无法打开共享 ${target.share}")
    val file = share.openFile(
      target.path.replace('/', '\\'),
      setOf(AccessMask.GENERIC_READ),
      null,
      SMB2ShareAccess.ALL,
      SMB2CreateDisposition.FILE_OPEN,
      null,
    )
    return file.inputStream to file.fileInformation.standardInformation.endOfFile
  }
}

/** Loopback HTTP server that exposes registered SMB files to the media player. */
object SmbBridge {

  private data class Registration(
    val connection: RemoteConnection,
    val path: String,
    val sizeHint: Long,
  )

  private val registrations = ConcurrentHashMap<String, Registration>()
  private val client = SmbClient()
  private var server: ServerSocket? = null

  @Synchronized
  fun register(connection: RemoteConnection, entry: RemoteEntry): String {
    val id = UUID.randomUUID().toString().replace("-", "")
    registrations[id] = Registration(connection, entry.path, entry.sizeBytes)
    if (registrations.size > 64) {
      registrations.keys.take(registrations.size - 64).forEach { registrations.remove(it) }
    }
    val port = ensureStarted()
    return "http://127.0.0.1:$port/s/$id/${entry.name}"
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
    // A player may abort a request at any time (probe, seek, close). Whatever happens
    // on one connection must never take the process down.
    runCatching { socket.use { peer -> handleInner(peer) } }
  }

  private fun handleInner(peer: Socket) {
    run {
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

      val id = parts[1].removePrefix("/s/").substringBefore('/')
      val registration = registrations[id]
      val output = peer.getOutputStream()
      if (registration == null) {
        writeSimple(output, 404, "not found")
        return
      }

      val opened = runCatching { client0(registration) }.getOrNull()
      if (opened == null) {
        writeSimple(output, 502, "smb read failed")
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

/** Dispatches to the right backend for a saved connection. */
object RemoteAccess {

  private val dav = WebDavClient()
  private val smb = SmbClient()
  private val jellyfin = JellyfinClient()
  private val ftp = FtpClient()
  private val openList = OpenListClient()

  fun list(connection: RemoteConnection, path: String): List<RemoteEntry> = when (connection.kind) {
    RemoteConnection.Kind.WEBDAV -> dav.list(connection, path)
    RemoteConnection.Kind.SMB -> smb.list(connection, path)
    RemoteConnection.Kind.JELLYFIN -> jellyfin.list(connection, path)
    RemoteConnection.Kind.FTP -> ftp.list(connection, path)
    RemoteConnection.Kind.OPENLIST -> openList.list(connection, path)
  }

  fun playUrl(connection: RemoteConnection, entry: RemoteEntry): String =
    when (connection.kind) {
      RemoteConnection.Kind.WEBDAV -> dav.fileUrl(connection, entry.path)
      RemoteConnection.Kind.SMB -> SmbBridge.register(connection, entry)
      RemoteConnection.Kind.JELLYFIN -> jellyfin.streamUrl(connection, entry.path)
      RemoteConnection.Kind.FTP -> FtpBridge.register(connection, entry)
      RemoteConnection.Kind.OPENLIST -> openList.streamUrl(connection, entry.path)
    }

  fun headers(connection: RemoteConnection): Map<String, String> =
    when (connection.kind) {
      RemoteConnection.Kind.WEBDAV ->
        dav.authHeader(connection)?.let { mapOf("Authorization" to it) } ?: emptyMap()
      RemoteConnection.Kind.SMB, RemoteConnection.Kind.JELLYFIN,
      RemoteConnection.Kind.FTP, RemoteConnection.Kind.OPENLIST -> emptyMap()
    }
}
