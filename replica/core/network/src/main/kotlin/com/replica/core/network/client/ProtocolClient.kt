package com.replica.core.network.client

import com.replica.core.network.model.DirectoryListing
import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.RemoteFile

/**
 * 四个协议客户端（WebDAV/SMB/FTP/SFTP）的统一抽象。
 * 只定义必要能力：列目录、取元信息、按 Range 读流。
 */
interface ProtocolClient : AutoCloseable {

    val connection: NetworkConnection

    suspend fun list(path: String): DirectoryListing

    suspend fun stat(path: String): RemoteFile

    suspend fun exists(path: String): Boolean

    /** 打开 [path] 的输入流；长度未知时返回 -1。 */
    suspend fun openRead(path: String): OpenedStream
}

data class OpenedStream(
    val input: java.io.InputStream,
    val length: Long,
    val mimeType: String? = null,
    val supportsRange: Boolean,
)
