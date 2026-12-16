package com.replica.core.network.client.ftp

import com.replica.core.network.client.OpenedStream
import com.replica.core.network.client.ProtocolClient
import com.replica.core.network.model.DirectoryListing
import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.RemoteFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply

/** FTP 客户端（commons-net）。下载用 retrieveFileStream + completePendingCommand。 */
class FtpClient(
    override val connection: NetworkConnection,
    private val secretProvider: suspend (String) -> String = { "" },
) : ProtocolClient {

    private val client = FTPClient()

    private suspend fun connectIfNeeded() = withContext(Dispatchers.IO) {
        if (client.isConnected) return@withContext
        client.connect(connection.host, connection.port)
        val reply = client.replyCode
        if (!FTPReply.isPositiveCompletion(reply)) {
            client.disconnect()
            throw java.io.IOException("FTP connect refused: $reply")
        }
        val password = if (connection.anonymous) "" else secretProvider(connection.secretRef)
        val login = if (connection.anonymous) client.login("anonymous", "") else client.login(connection.username, password)
        if (!login) {
            client.disconnect()
            throw java.io.IOException("FTP login failed for ${connection.username}")
        }
        client.setBufferSize(256 * 1024)
        client.enterLocalPassiveMode()
    }

    override suspend fun list(path: String): DirectoryListing = withContext(Dispatchers.IO) {
        connectIfNeeded()
        val target = normalize(path)
        val files = client.listFiles(target).map { file ->
            RemoteFile(
                name = file.name,
                path = joinPath(path, file.name),
                isDirectory = file.isDirectory,
                size = if (file.size > 0) file.size else -1L,
                lastModified = file.timestamp?.timeInMillis ?: 0L,
            )
        }
        DirectoryListing(path = path, files = files)
    }

    override suspend fun stat(path: String): RemoteFile = withContext(Dispatchers.IO) {
        connectIfNeeded()
        val parent = parentOf(path)
        val name = path.trimEnd('/').substringAfterLast('/')
        list(parent).files.firstOrNull { it.name == name }
            ?: throw java.io.IOException("not found: $path")
    }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        connectIfNeeded()
        client.listFiles(normalize(path)).isNotEmpty()
    }

    override suspend fun openRead(path: String): OpenedStream = withContext(Dispatchers.IO) {
        connectIfNeeded()
        val stream = client.retrieveFileStream(normalize(path))
            ?: throw java.io.IOException("FTP retrieve failed for $path: ${client.replyString}")
        OpenedStream(
            input = object : java.io.FilterInputStream(stream) {
                override fun close() {
                    super.close()
                    client.completePendingCommand()
                }
            },
            length = -1L,
            mimeType = null,
            supportsRange = false,
        )
    }

    override fun close() {
        // 非挂起接口成员，同步清理；调用方通常在 IO 协程里
        runCatching { if (client.isConnected) client.logout() }
        runCatching { client.disconnect() }
    }

    private fun normalize(path: String): String =
        if (path.startsWith("/")) path else connection.basePath.trimEnd('/') + "/" + path

    private fun joinPath(dir: String, name: String): String =
        dir.trimEnd('/') + "/" + name

    private fun parentOf(path: String): String {
        val normalized = path.trimEnd('/')
        val idx = normalized.lastIndexOf('/')
        return if (idx <= 0) "/" else normalized.substring(0, idx)
    }
}
