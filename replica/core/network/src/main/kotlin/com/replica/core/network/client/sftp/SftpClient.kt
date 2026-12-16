package com.replica.core.network.client.sftp

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.replica.core.network.client.OpenedStream
import com.replica.core.network.client.ProtocolClient
import com.replica.core.network.model.DirectoryListing
import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.RemoteFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** SFTP 客户端（JSch，mwiede 分支，支持 OpenSSH 私钥）。 */
class SftpClient(
    override val connection: NetworkConnection,
    private val secretProvider: suspend (String) -> String = { "" },
) : ProtocolClient {

    private val jsch = JSch()
    private var session: com.jcraft.jsch.Session? = null
    private var channel: ChannelSftp? = null

    private suspend fun ensureChannel(): ChannelSftp = withContext(Dispatchers.IO) {
        channel?.takeIf { it.isConnected }?.let { return@withContext it }
        val password = if (connection.anonymous) "" else secretProvider(connection.secretRef)
        val newSession = jsch.getSession(connection.username, connection.host, connection.port)
        newSession.setPassword(password)
        newSession.setConfig("StrictHostKeyChecking", "no")
        newSession.connect(NETWORK_TIMEOUT)
        session = newSession
        val opened = newSession.openChannel("sftp") as ChannelSftp
        opened.connect(NETWORK_TIMEOUT)
        channel = opened
        opened
    }

    override suspend fun list(path: String): DirectoryListing = withContext(Dispatchers.IO) {
        val sftp = ensureChannel()
        @Suppress("UNCHECKED_CAST")
        val entries = sftp.ls(path) as java.util.Vector<ChannelSftp.LsEntry>
        val files = entries
            .filter { it.filename != "." && it.filename != ".." }
            .filterNot { it.attrs.isDir && it.filename.startsWith(".") }
            .map { entry ->
                val attrs = entry.getAttrs()
                RemoteFile(
                    name = entry.filename,
                    path = path.trimEnd('/') + "/" + entry.filename,
                    isDirectory = attrs.isDir,
                    size = attrs.size,
                    lastModified = attrs.mTime * 1000L,
                )
            }
        DirectoryListing(path = path, files = files)
    }

    override suspend fun stat(path: String): RemoteFile = withContext(Dispatchers.IO) {
        val sftp = ensureChannel()
        val attrs = sftp.stat(path)
        RemoteFile(
            name = path.trimEnd('/').substringAfterLast('/'),
            path = path,
            isDirectory = attrs.isDir,
            size = attrs.size,
            lastModified = attrs.mTime * 1000L,
        )
    }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        val sftp = ensureChannel()
        runCatching { sftp.stat(path) }.isSuccess
    }

    override suspend fun openRead(path: String): OpenedStream = withContext(Dispatchers.IO) {
        val sftp = ensureChannel()
        val stream = sftp.get(path)
        val attrs = runCatching { sftp.stat(path) }.getOrNull()
        OpenedStream(
            input = stream,
            length = attrs?.size ?: -1L,
            mimeType = null,
            supportsRange = false,
        )
    }

    override fun close() {
        // close() 是非挂起接口成员，直接同步清理；调用方通常在 IO 协程里
        runCatching {
            runCatching { channel?.disconnect() }
            runCatching { session?.disconnect() }
            channel = null
            session = null
        }
    }

    private companion object {
        const val NETWORK_TIMEOUT = 20_000
    }
}
