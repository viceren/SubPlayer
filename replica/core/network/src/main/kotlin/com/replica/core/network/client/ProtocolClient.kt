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

    /**
     * 打开 [start, endInclusive] 区间的输入流（供播放器 seek）。
     * 默认实现降级为「从头读 + 跳过前 start 字节」，功能正确但效率低；
     * 支持 Range 的协议（WebDAV/SMB）应覆写为真正的范围请求。
     */
    suspend fun openReadRange(path: String, start: Long, endInclusive: Long): OpenedStream {
        val opened = openRead(path)
        if (start <= 0L) return opened
        var remaining = start
        val buffer = ByteArray(8 * 1024)
        while (remaining > 0L) {
            val want = minOf(remaining, buffer.size.toLong()).toInt()
            val read = opened.input.read(buffer, 0, want)
            if (read < 0) break
            remaining -= read.toLong()
        }
        return opened
    }
}

data class OpenedStream(
    val input: java.io.InputStream,
    val length: Long,
    val mimeType: String? = null,
    val supportsRange: Boolean,
)
