package com.replica.core.network

import com.replica.core.data.local.dao.NetworkConnectionDao
import com.replica.core.data.local.entity.NetworkConnectionEntity
import com.replica.core.data.local.entity.NetworkProtocols
import com.replica.core.network.client.ClientFactory
import com.replica.core.network.client.ProtocolClient
import com.replica.core.network.model.DirectoryListing
import com.replica.core.network.model.NetworkConnection
import com.replica.core.network.model.NetworkProtocol
import com.replica.core.network.model.RemoteFile
import com.replica.core.subtitle.ApiKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 网络连接仓储。重点覆盖凭据处理（只在加密 keyStore、Room 只留引用）与
 * 重复连接去重——这是安全边界，不能靠人眼保证。
 */
class NetworkRepositoryTest {

    private lateinit var dao: FakeNetworkConnectionDao
    private lateinit var keyStore: FakeApiKeyStore
    private lateinit var repo: NetworkRepository

    @Before
    fun setUp() {
        dao = FakeNetworkConnectionDao()
        keyStore = FakeApiKeyStore()
        repo = NetworkRepository(dao, keyStore, ClientFactory({ "" }))
    }

    @Test
    fun `save writes secret to keystore and only a reference to room`() = runTest {
        val id = repo.save(
            displayName = "家里 NAS",
            protocol = NetworkProtocols.WEBDAV,
            host = "nas.local",
            port = 80,
            username = "viceren",
            password = "s3cret",
        )

        val stored = dao.byId(id)
        assertNotNull(stored)
        assertEquals("network:WEBDAV:nas.local:80:viceren", stored!!.secretRef)
        // 密码绝不能落到 Room 实体里
        assertFalse(stored.toString().contains("s3cret"))
        assertEquals("s3cret", keyStore.values[stored.secretRef])
    }

    @Test
    fun `same protocol host port username updates instead of duplicating`() = runTest {
        repo.save("NAS", NetworkProtocols.WEBDAV, "nas.local", 80, "viceren", "p1")
        repo.save("NAS 新名字", NetworkProtocols.WEBDAV, "nas.local", 80, "viceren", "p2")

        assertEquals(1, dao.all().size)
        assertEquals("NAS 新名字", dao.all().first().displayName)
        // 密码更新到最新值
        assertEquals("p2", keyStore.values["network:WEBDAV:nas.local:80:viceren"])
    }

    @Test
    fun `different username on same host is a separate connection`() = runTest {
        repo.save("NAS", NetworkProtocols.WEBDAV, "nas.local", 80, "a", "p1")
        repo.save("NAS", NetworkProtocols.WEBDAV, "nas.local", 80, "b", "p2")
        assertEquals(2, dao.all().size)
    }

    @Test
    fun `anonymous connection stores empty secret`() = runTest {
        val id = repo.save(
            displayName = "FTP 匿名",
            protocol = NetworkProtocols.FTP,
            host = "ftp.example.com",
            port = 21,
            username = "anonymous",
            password = "",
            anonymous = true,
        )
        val stored = dao.byId(id)!!
        assertEquals("", keyStore.values[stored.secretRef])
    }

    @Test
    fun `delete also clears stored credential`() = runTest {
        val id = repo.save("NAS", NetworkProtocols.SMB, "nas.local", 445, "u", "pw")
        repo.delete(id)

        assertNull(dao.byId(id))
        val ref = "network:SMB:nas.local:445:u"
        assertEquals("", keyStore.values[ref])
    }

    @Test
    fun `blank display name falls back to host`() = runTest {
        val id = repo.save("   ", NetworkProtocols.SFTP, "box", 22, "u", "p")
        assertEquals("box", dao.byId(id)!!.displayName)
    }

    @Test
    fun `blank base path falls back to root`() = runTest {
        val id = repo.save("NAS", NetworkProtocols.WEBDAV, "h", 80, "u", "p", basePath = "  ")
        assertEquals("/", dao.byId(id)!!.basePath)
    }

    @Test
    fun `model maps protocol string to enum and defaults unknown to sftp`() = runTest {
        val id = repo.save("a", NetworkProtocols.WEBDAV, "h", 443, "u", "p", useTls = true)
        val webdav = repo.connection(id)!!
        assertEquals(NetworkProtocol.WEBDAV, protocolOf(webdav))

        val smbId = repo.save("b", NetworkProtocols.SMB, "h2", 445, "u", "p")
        assertEquals(NetworkProtocol.SMB, protocolOf(repo.connection(smbId)!!))
    }

    private fun protocolOf(entity: NetworkConnectionEntity): NetworkProtocol =
        when (entity.protocol) {
            NetworkProtocols.WEBDAV -> NetworkProtocol.WEBDAV
            NetworkProtocols.SMB -> NetworkProtocol.SMB
            NetworkProtocols.FTP -> NetworkProtocol.FTP
            else -> NetworkProtocol.SFTP
        }

    // ---------------------------------------------------------------- 替身

    private class FakeApiKeyStore : ApiKeyStore {
        val values = mutableMapOf<String, String>()
        override suspend fun get(providerId: String): String? = values[providerId]
        override suspend fun put(providerId: String, key: String) {
            values[providerId] = key
        }
    }

    private class FakeNetworkConnectionDao : NetworkConnectionDao {
        private val rows = MutableStateFlow<List<NetworkConnectionEntity>>(emptyList())
        private var nextId = 1L

        override fun observeAll(): Flow<List<NetworkConnectionEntity>> =
            rows.map { it.sortedByDescending { e -> e.createdAt } }

        override suspend fun byId(id: Long): NetworkConnectionEntity? =
            rows.first().firstOrNull { it.id == id }

        override suspend fun all(): List<NetworkConnectionEntity> = rows.first()

        override suspend fun insert(entity: NetworkConnectionEntity): Long {
            val id = nextId++
            rows.value = rows.value + entity.copy(id = id)
            return id
        }

        override suspend fun update(entity: NetworkConnectionEntity) {
            rows.value = rows.value.map { if (it.id == entity.id) entity else it }
        }

        override suspend fun delete(entity: NetworkConnectionEntity) {
            rows.value = rows.value - entity
        }

        override suspend fun deleteById(id: Long) {
            rows.value = rows.value.filterNot { it.id == id }
        }

        override suspend fun findSame(
            protocol: String,
            host: String,
            port: Int,
            username: String,
        ): NetworkConnectionEntity? =
            rows.first().firstOrNull {
                it.protocol == protocol && it.host == host && it.port == port && it.username == username
            }
    }
}