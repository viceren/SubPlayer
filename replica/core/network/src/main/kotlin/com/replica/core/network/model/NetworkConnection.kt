package com.replica.core.network.model

/** 网络存储协议。顺序即 `NetworkStreamingProvider.openFile` 里的分发 ordinal。 */
enum class NetworkProtocol {
    WEBDAV,
    SMB,
    FTP,
    SFTP,
    OPENLIST,
}

/**
 * 一条网络连接。[secretRef] 不直接存密码：只存到 EncryptedPrefs 的键名，
 * 避免凭据随日志/备份外泄（对齐原版 iv/key 加密 + 备份排除的做法）。
 */
data class NetworkConnection(
    val id: Long,
    val displayName: String,
    val host: String,
    val port: Int,
    val username: String,
    val secretRef: String,
    val protocol: NetworkProtocol,
    val basePath: String = "/",
    val useTls: Boolean = false,
    val allowSelfSigned: Boolean = false,
    val anonymous: Boolean = false,
)

fun NetworkProtocol.defaultPort(useTls: Boolean = false): Int = when (this) {
    NetworkProtocol.WEBDAV -> if (useTls) 443 else 80
    NetworkProtocol.SMB -> 445
    NetworkProtocol.FTP -> 21
    NetworkProtocol.SFTP -> 22
    NetworkProtocol.OPENLIST -> if (useTls) 443 else 5244
}

fun NetworkProtocol.uriScheme(useTls: Boolean = false): String = when (this) {
    NetworkProtocol.WEBDAV -> if (useTls) "https" else "http"
    NetworkProtocol.SMB -> "smb"
    NetworkProtocol.FTP -> "ftp"
    NetworkProtocol.SFTP -> "sftp"
    NetworkProtocol.OPENLIST -> if (useTls) "https" else "http"
}
