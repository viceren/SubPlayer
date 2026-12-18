package com.replica.core.network.dlna

import com.replica.core.common.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.util.concurrent.TimeUnit

/**
 * DLNA 控制器（复刻文档第 12 节）：SSDP 发现 MediaRenderer + SOAP 控制。
 *
 * 与复刻方案一致：投屏时把播放地址交给渲染端（不转码），本类只负责发
 * SetAVTransportURI / Play / Stop / SetVolume 四个动作。
 *
 * 兼容策略：
 * - 发现：发 M-SEARCH 到 239.255.255.250:1900，收集响应里 MediaRenderer 的 location；
 * - 控制：对 location 的描述 XML 解析出控制 URL（可能是相对路径，按 base 拼）；
 * - 所有网络错误都收敛到 Result，不抛到 UI。
 */
class DlnaController(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build(),
    private val discoverTimeoutMs: Long = 3_000,
) {

    sealed interface DiscoverResult {
        data class Success(val devices: List<DlnaProtocol.DlnaDevice>) : DiscoverResult
        data class Failure(val reason: String) : DiscoverResult
    }

    /** 发现局域网里的 MediaRenderer（UDP 多播，超时 [discoverTimeoutMs]）。 */
    suspend fun discover(): DiscoverResult = withContext(Dispatchers.IO) {
        val socket = try {
            MulticastSocket().apply {
                soTimeout = 1_000
                joinGroup(InetAddress.getByName(DlnaProtocol.SSDP_HOST))
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "SSDP 开启失败（Wi-Fi 多播锁或未连接）", e)
            return@withContext DiscoverResult.Failure("无法开启设备发现：${e.message ?: "多播不可用"}")
        }

        val locations = LinkedHashSet<String>()
        try {
            val request = DlnaProtocol.mSearch().toByteArray(Charsets.UTF_8)
            val packet = DatagramPacket(
                request, request.size,
                InetAddress.getByName(DlnaProtocol.SSDP_HOST), DlnaProtocol.SSDP_PORT,
            )
            socket.send(packet)

            val deadline = System.currentTimeMillis() + discoverTimeoutMs
            val buffer = ByteArray(4096)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val response = DatagramPacket(buffer, buffer.size)
                    socket.receive(response)
                    val text = String(response.data, 0, response.length, Charsets.UTF_8)
                    val parsed = DlnaProtocol.parseSsdpResponse(text) ?: continue
                    if (DlnaProtocol.isMediaRenderer(parsed)) parsed.location?.let { locations += it }
                } catch (_: java.net.SocketTimeoutException) {
                    // 正常：继续等到 deadline
                } catch (e: Exception) {
                    AppLog.w(TAG, "SSDP 接收异常", e)
                }
            }
        } finally {
            runCatching { socket.leaveGroup(InetAddress.getByName(DlnaProtocol.SSDP_HOST)) }
            runCatching { socket.close() }
        }

        if (locations.isEmpty()) {
            return@withContext DiscoverResult.Success(emptyList())
        }
        // 并发拉描述 XML，单台失败不影响其他设备
        val devices = locations.mapNotNull { location ->
            runCatching { fetchDescription(location) }.getOrNull()
        }
        DiscoverResult.Success(devices)
    }

    private fun fetchDescription(location: String): DlnaProtocol.DlnaDevice? {
        val req = Request.Builder().url(location).get().build()
        okHttpClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) return null
            val xml = response.body?.string() ?: return null
            return DlnaProtocol.parseDeviceDescription(xml, location)
        }
    }

    /** 把媒体地址交给渲染端播放。 */
    suspend fun play(device: DlnaProtocol.DlnaDevice, mediaUrl: String, title: String): Boolean =
        withContext(Dispatchers.IO) {
            val uriOk = soap(device.avTransportControlUrl, SOAP_ACTION_SET_URI, DlnaProtocol.setUriAction(mediaUrl, title))
            val playOk = soap(device.avTransportControlUrl, SOAP_ACTION_PLAY, DlnaProtocol.playAction())
            uriOk && playOk
        }

    suspend fun stop(device: DlnaProtocol.DlnaDevice): Boolean = withContext(Dispatchers.IO) {
        soap(device.avTransportControlUrl, SOAP_ACTION_STOP, DlnaProtocol.stopAction())
    }

    suspend fun setVolume(device: DlnaProtocol.DlnaDevice, volume: Int): Boolean = withContext(Dispatchers.IO) {
        soap(device.renderingControlUrl, SOAP_ACTION_SET_VOLUME, DlnaProtocol.setVolumeAction(volume))
    }

    private fun soap(controlUrl: String, soapAction: String, body: String): Boolean = try {
        val req = Request.Builder()
            .url(controlUrl)
            .header("SOAPACTION", "\"$soapAction\"")
            .header("Content-Type", "text/xml; charset=utf-8")
            .post(body.toRequestBody("text/xml".toMediaType()))
            .build()
        okHttpClient.newCall(req).execute().use { response ->
            // UPnP 成功通常返回 200；部分设备返回 500 但 body 里是 Fault，这里一律按 HTTP 状态判断
            val ok = response.isSuccessful
            if (!ok) AppLog.w(TAG, "SOAP $soapAction failed: HTTP ${response.code}")
            ok
        }
    } catch (e: Exception) {
        AppLog.w(TAG, "SOAP $soapAction error", e)
        false
    }

    private companion object {
        const val TAG = "DlnaController"
        const val SOAP_ACTION_SET_URI = "urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI"
        const val SOAP_ACTION_PLAY = "urn:schemas-upnp-org:service:AVTransport:1#Play"
        const val SOAP_ACTION_STOP = "urn:schemas-upnp-org:service:AVTransport:1#Stop"
        const val SOAP_ACTION_SET_VOLUME = "urn:schemas-upnp-org:service:RenderingControl:1#SetVolume"
    }
}
