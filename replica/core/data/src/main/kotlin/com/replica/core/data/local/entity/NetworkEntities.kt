package com.replica.core.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 网络存储连接（复刻文档 7.1）。
 *
 * [secretRef] 不直接存密码：只存到 EncryptedApiKeyStore 的键名，凭据本身留在加密偏好里
 * （不进 Room、不进日志、随备份规则排除）。
 */
@Entity(
    tableName = "network_connections",
    indices = [Index("host"), Index("protocol")],
)
data class NetworkConnectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    val protocol: String,
    val host: String,
    val port: Int,
    val username: String,
    val secretRef: String,
    val basePath: String = "/",
    val useTls: Boolean = false,
    val anonymous: Boolean = false,
    val createdAt: Long,
)

/** 协议枚举的 Room 字符串形式；字符串而非 ordinal，便于跨版本改枚举顺序。 */
object NetworkProtocols {
    const val WEBDAV = "WEBDAV"
    const val SMB = "SMB"
    const val FTP = "FTP"
    const val SFTP = "SFTP"
    const val OPENLIST = "OPENLIST"

    val ALL = listOf(WEBDAV, SMB, FTP, SFTP, OPENLIST)
}
