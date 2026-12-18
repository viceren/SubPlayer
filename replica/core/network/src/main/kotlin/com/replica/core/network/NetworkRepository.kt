package com.replica.core.network

import com.replica.core.common.AppLog
import com.replica.core.data.local.dao.NetworkConnectionDao
import com.replica.core.data.local.entity.NetworkConnectionEntity
import com.replica.core.data.local.entity.NetworkProtocols
import com.replica.core.network.client.ClientFactory
import com.replica.core.network.client.ProtocolClient
import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.NetworkProtocol
import com.replica.core.network.model.RemoteFile
import com.replica.core.subtitle.ApiKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 本地网络浏览仓储：连接的增删查 + 目录列举 + 文件流。
 *
 * 凭据不落 Room：[NetworkConnectionEntity.secretRef] 只存到 [ApiKeyStore] 的键名，
 * 真实密码经加密偏好读取，[secretProvider] 在每次客户端调用时按需取用。
 */
class NetworkRepository(
    private val dao: NetworkConnectionDao,
    private val keyStore: ApiKeyStore,
    private val clientFactory: ClientFactory,
) {

    fun observeConnections(): Flow<List<NetworkConnectionEntity>> = dao.observeAll()

    suspend fun connections(): List<NetworkConnectionEntity> = dao.all()

    suspend fun connection(id: Long): NetworkConnectionEntity? = dao.byId(id)

    /** 保存一条连接；凭据加密后只留 secretRef。返回实体 id。 */
    suspend fun save(
        displayName: String,
        protocol: String,
        host: String,
        port: Int,
        username: String,
        password: String,
        basePath: String = "/",
        useTls: Boolean = false,
        anonymous: Boolean = false,
    ): Long {
        val existing = dao.findSame(protocol, host.trim(), port, username.trim())
        val secretRef = secretRefFor(protocol, host.trim(), port, username.trim())
        // 匿名也写一次空串：把这条引用上的旧密码清掉，避免切到匿分钟后仍用旧凭据登录
        keyStore.put(secretRef, if (anonymous) "" else password)
        val now = System.currentTimeMillis()
        val entity = NetworkConnectionEntity(
            id = existing?.id ?: 0,
            displayName = displayName.trim().ifBlank { host.trim() },
            protocol = protocol,
            host = host.trim(),
            port = port,
            username = username.trim(),
            secretRef = secretRef,
            basePath = basePath.trim().ifBlank { "/" },
            useTls = useTls,
            anonymous = anonymous,
            createdAt = existing?.createdAt ?: now,
        )
        return if (existing == null) dao.insert(entity) else {
            dao.update(entity)
            entity.id
        }
    }

    suspend fun delete(id: Long) {
        val entity = dao.byId(id)
        // 凭据跟着连接一起清掉，避免留下无人引用的密钥
        if (entity != null) {
            runCatching { keyStore.put(entity.secretRef, "") }
                .onFailure { AppLog.w(TAG, "清理凭据失败：${entity.secretRef}", it) }
        }
        dao.deleteById(id)
    }

    /** 列出连接下 [path] 的内容。客户端用完即关，避免长连接占用。 */
    suspend fun list(connectionId: Long, path: String): List<RemoteFile> {
        val entity = dao.byId(connectionId)
            ?: throw IllegalStateException("连接不存在：$connectionId")
        val connection = entity.toModel()
        val client = clientFactory.create(connection)
        return try {
            client.list(path).files
        } finally {
            runCatching { client.close() }
                .onFailure { AppLog.w(TAG, "关闭客户端失败：${entity.host}", it) }
        }
    }

    /** 打开一个远程文件流，供播放器通过 ContentProvider 消费。 */
    suspend fun openStream(connectionId: Long, path: String): NetworkStream {
        val entity = dao.byId(connectionId)
            ?: throw IllegalStateException("连接不存在：$connectionId")
        val client = clientFactory.create(entity.toModel())
        val opened = client.openRead(path)
        return NetworkStream(
            input = opened.input,
            length = opened.length,
            mimeType = opened.mimeType,
            close = { runCatching { opened.input.close() }; runCatching { client.close() } },
        )
    }

    private fun NetworkConnectionEntity.toModel(): NetworkConnection = NetworkConnection(
        id = id,
        displayName = displayName,
        host = host,
        port = port,
        username = username,
        secretRef = secretRef,
        protocol = when (protocol) {
            NetworkProtocols.WEBDAV -> NetworkProtocol.WEBDAV
            NetworkProtocols.SMB -> NetworkProtocol.SMB
            NetworkProtocols.FTP -> NetworkProtocol.FTP
            else -> NetworkProtocol.SFTP
        },
        basePath = basePath,
        useTls = useTls,
        allowSelfSigned = false,
        anonymous = anonymous,
    )

    private fun secretRefFor(protocol: String, host: String, port: Int, username: String): String =
        "network:$protocol:$host:$port:$username"

    private companion object {
        const val TAG = "NetworkRepository"
    }
}

/** 一次远程文件读取：流 + 长度 + 关闭回调（客户端要跟着关）。 */
data class NetworkStream(
    val input: java.io.InputStream,
    val length: Long,
    val mimeType: String?,
    val close: () -> Unit,
)
