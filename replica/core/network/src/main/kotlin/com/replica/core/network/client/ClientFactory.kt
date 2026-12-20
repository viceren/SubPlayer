package com.replica.core.network.client

import com.replica.core.network.client.ftp.FtpClient
import com.replica.core.network.client.sftp.SftpClient
import com.replica.core.network.client.smb.SmbClient
import com.replica.core.network.client.openlist.OpenListClient
import com.replica.core.network.client.webdav.WebDavClient
import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.NetworkProtocol
import okhttp3.OkHttpClient

/**
 * 按协议分发客户端——与 `NetworkStreamingProvider.openFile` 里按 ordinal 分发的逻辑一一对应。
 * [secretProvider] 只返回密钥，凭据本身存在加密偏好里（不落 Room、不进日志）。
 */
class ClientFactory(
    private val secretProvider: suspend (String) -> String,
    private val okHttpClient: OkHttpClient = WebDavClient.defaultClient(),
) {

    fun create(connection: NetworkConnection): ProtocolClient = when (connection.protocol) {
        NetworkProtocol.WEBDAV -> WebDavClient(connection, okHttpClient, secretProvider)
        NetworkProtocol.FTP -> FtpClient(connection, secretProvider)
        NetworkProtocol.SFTP -> SftpClient(connection, secretProvider)
        NetworkProtocol.SMB -> SmbClient(connection, secretProvider)
        NetworkProtocol.OPENLIST -> OpenListClient(connection, okHttpClient, secretProvider)
    }

    companion object {
        /** 无密钥的兜底工厂，供测试/预览。 */
        fun emptySecret() = ClientFactory({ "" })
    }
}
