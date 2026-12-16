package com.replica.core.network.client.smb

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.replica.core.network.client.OpenedStream
import com.replica.core.network.client.ProtocolClient
import com.replica.core.network.model.DirectoryListing
import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.RemoteFile
import java.util.EnumSet

/**
 * SMB 客户端（SMBJ）。要求服务端启用 SMB 2.0/3.0，与原版的提示一致。
 * 路径约定：[NetworkConnection.basePath] 形如 `/Share/子目录`。
 */
class SmbClient(
    override val connection: NetworkConnection,
    private val secretProvider: suspend (String) -> String = { "" },
) : ProtocolClient {

    private val client = SMBClient()
    private var smbConnection: Connection? = null
    private var smbSession: Session? = null
    private var diskShare: DiskShare? = null

    private fun shareName(): String =
        connection.basePath.trim('/').substringBefore('/')
            .ifEmpty { error("SMB basePath 需形如 /Share/dir") }

    /** 把调用方路径转成 share 内相对路径。 */
    private fun relative(path: String): String =
        path.trim('/').removePrefix(shareName()).removePrefix("/")

    private suspend fun ensureShare(): DiskShare = withContext(Dispatchers.IO) {
        diskShare?.takeIf { it.isConnected }?.let { return@withContext it }

        val existing = smbSession?.takeIf { it.connection.isConnected }
        val session = existing ?: run {
            val recycled = smbConnection?.takeIf { it.isConnected }
            val active = recycled ?: client.connect(connection.host, connection.port)
                .also { smbConnection = it }
            active.authenticate(
                AuthenticationContext(
                    connection.username,
                    (if (connection.anonymous) "" else secretProvider(connection.secretRef)).toCharArray(),
                    null,
                ),
            )
        }.also { smbSession = it }

        (session.connectShare(shareName()) as DiskShare).also { diskShare = it }
    }

    override suspend fun list(path: String): DirectoryListing = withContext(Dispatchers.IO) {
        val share = ensureShare()
        val target = relative(path).ifEmpty { "." }
        val files = share.list(target).map { info ->
            val isDir = (info.fileAttributes and FILE_ATTRIBUTE_DIRECTORY) != 0L
            RemoteFile(
                name = info.fileName,
                path = path.trimEnd('/') + "/" + info.fileName,
                isDirectory = isDir,
                size = info.endOfFile,
                lastModified = 0L,
            )
        }
        DirectoryListing(path = path, files = files)
    }

    override suspend fun stat(path: String): RemoteFile = withContext(Dispatchers.IO) {
        val share = ensureShare()
        val info = share.getFileInformation<com.hierynomus.msfscc.fileinformation.FileStandardInformation>(
            relative(path),
            com.hierynomus.msfscc.fileinformation.FileStandardInformation::class.java,
        )
        RemoteFile(
            name = relative(path).substringAfterLast('/'),
            path = path,
            isDirectory = info.isDirectory,
            size = info.endOfFile,
            lastModified = 0L,
        )
    }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        val share = ensureShare()
        runCatching { share.getFileInformation(relative(path)) }.isSuccess
    }

    override suspend fun openRead(path: String): OpenedStream = withContext(Dispatchers.IO) {
        val share = ensureShare()
        val file: File = share.openFile(
            relative(path),
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null,
        )
        val length = runCatching { file.getLength() }.getOrDefault(-1L)
        OpenedStream(
            input = file.inputStream,
            length = length,
            mimeType = null,
            supportsRange = true,
        )
    }

    override fun close() {
        runCatching {
            runCatching { diskShare?.close() }
            runCatching { smbSession?.connection?.close() }
            runCatching { client.close() }
            diskShare = null
            smbSession = null
            smbConnection = null
        }
    }

    private companion object {
        const val FILE_ATTRIBUTE_DIRECTORY = 0x10L
    }
}
