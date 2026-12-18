package com.replica.core.network.dlna

import javax.xml.parsers.DocumentBuilderFactory

/**
 * DLNA/UPnP 协议的纯逻辑（复刻文档第 12 节）。
 *
 * 这里只放能 JVM 单测的部分：SSDP 消息构造/解析、设备描述 XML 解析、
 * SOAP 动作构造。真正发 UDP 多播 / HTTP 请求的部分在 [DlnaController]。
 *
 * 意图：投屏时把播放地址交给渲染端而非转码（原版语义），所以只需要
 * AVTransport 的 SetAVTransportURI / Play / Stop 三个动作 + RenderingControl 音量。
 */
object DlnaProtocol {

    /** SSDP M-SEARCH 请求（发现 MediaRenderer）。 */
    fun mSearch(st: String = RENDERER_TYPE, mx: Int = 2): String = buildString {
        append("M-SEARCH * HTTP/1.1\r\n")
        append("HOST: 239.255.255.250:1900\r\n")
        append("MAN: \"ssdp:discover\"\r\n")
        append("MX: $mx\r\n")
        append("ST: $st\r\n")
        append("\r\n")
    }

    data class SsdpResponse(
        val location: String?,
        val st: String?,
        val usn: String?,
    )

    /**
     * 解析一条 SSDP 响应（可能带多个头、首行是 HTTP/1.1 200 OK）。
     * 大小写不敏感；只认我们关心的 3 个头。
     */
    fun parseSsdpResponse(raw: String): SsdpResponse? {
        val lines = raw.lineSequence()
            .map { it.trim('\r') }
            .filter { it.isNotBlank() }
            .toList()
        if (lines.isEmpty()) return null
        // 首行必须是状态行：HTTP/1.1 200 OK
        if (!lines.first().startsWith("HTTP/", ignoreCase = true)) return null
        val headers = java.util.TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER)
        lines.drop(1).forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                headers[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            }
        }
        val location = headers["location"]
        val st = headers["st"]
        val usn = headers["usn"]
        // 没有 location 就无法拿设备描述，视为无效
        if (location.isNullOrBlank()) return null
        return SsdpResponse(location, st, usn)
    }

    /** 是不是一个 MediaRenderer 的 SSDP 响应（过滤只投 qos 设备）。 */
    fun isMediaRenderer(response: SsdpResponse): Boolean {
        val target = response.st.orEmpty()
        return target.equals(RENDERER_TYPE, ignoreCase = true) ||
            target.equals(ALL_TYPE, ignoreCase = true) ||
            target.startsWith("urn:schemas-upnp-org:device:", ignoreCase = true)
    }

    data class DlnaDevice(
        val friendlyName: String,
        val location: String,
        val baseUrl: String,
        val controlUrl: String,
        val avTransportControlUrl: String,
        val renderingControlUrl: String,
        val udn: String = "",
    )

    /** controlURL 可能是相对路径，按 baseURL 拼成绝对 URL。 */
    fun resolveUrl(baseUrl: String, url: String): String = when {
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true) -> url
        url.startsWith("/") -> baseUrl.trimEnd('/') + url
        else -> baseUrl.trimEnd('/') + "/" + url
    }

    /**
     * 解析设备描述 XML（`location` 指向的 XML）。
     * 容忍命名空间前缀（`<device>` / `<D:device>` 等），只取需要的字段。
     * 解析失败返回 null（设备不兼容，UI 跳过它）。
     */
    fun parseDeviceDescription(xml: String, location: String): DlnaDevice? = try {
        // 用 JDK 自带 DOM（namespaceAware=false），生产与 JVM 单测都不需要额外依赖
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }
        val doc = factory.newDocumentBuilder().parse(xml.byteInputStream())
        val baseUrl = location.substringBeforeLast('/', location) +
            if (location.substringAfterLast('/').contains('.')) "" else ""
        val rootBase = location.substringBeforeLast('/', location)
        val names = mutableMapOf<String, String>()
        val controlUrls = mutableMapOf<String, String>()
        var currentService: String? = null
        // 按文档顺序遍历节点；serviceType 与 controlURL 同属一个 <service>，用最近一次 serviceType 归类
        val nodes = doc.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            when (localName(el.nodeName)) {
                "friendlyName" -> names.putIfAbsent("friendlyName", el.textContent.trim())
                "UDN" -> names.putIfAbsent("UDN", el.textContent.trim())
                "URLBase" -> names.putIfAbsent("URLBase", el.textContent.trim())
                "serviceType" -> {
                    val t = el.textContent.trim()
                    currentService = when {
                        t.contains("AVTransport", ignoreCase = true) -> "av"
                        t.contains("RenderingControl", ignoreCase = true) -> "rc"
                        else -> null
                    }
                }
                "controlURL" -> {
                    val url = el.textContent.trim()
                    if (url.isNotBlank() && currentService != null && !controlUrls.containsKey(currentService)) {
                        controlUrls[currentService!!] = url
                    }
                }
            }
        }
        val name = names["friendlyName"]?.takeIf { it.isNotBlank() } ?: return null
        val av = controlUrls["av"]?.takeIf { it.isNotBlank() } ?: return null
        val rc = controlUrls["rc"]?.takeIf { it.isNotBlank() } ?: return null
        val base = names["URLBase"]?.takeIf { it.isNotBlank() } ?: baseUrl.ifBlank { rootBase }
        DlnaDevice(
            friendlyName = name,
            location = location,
            baseUrl = base,
            controlUrl = av,
            avTransportControlUrl = resolveUrl(base, av),
            renderingControlUrl = resolveUrl(base, rc),
            udn = names["UDN"].orEmpty(),
        )
    } catch (e: Exception) {
        null
    }

    private fun localName(name: String): String = name.substringAfter(':')

    // ------------------------------------------------------- SOAP 动作

    /** SOAP 信封头（XML 声明 + Envelope + Body 开始）。 */
    fun soapHeader(): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\r\n")
        append("<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" ")
        append("s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">")
        append("<s:Body>")
    }

    private fun soapFooter(): String = "</s:Body></s:Envelope>"

    /** SetAVTransportURI：把播放地址交给渲染端。 */
    fun setUriAction(uri: String, title: String = ""): String = buildString {
        append(soapHeader())
        append("<u:SetAVTransportURI xmlns:u=\"urn:schemas-upnp-org:service:AVTransport:1\">")
        append("<InstanceID>0</InstanceID>")
        append("<CurrentURI>").append(xmlEscape(uri)).append("</CurrentURI>")
        append("<CurrentURIMetaData>")
        append(xmlEscape(didl(title, uri)))
        append("</CurrentURIMetaData>")
        append("</u:SetAVTransportURI>")
        append(soapFooter())
    }

    /** DIDL-Lite 元数据（渲染端用来显示标题）。 */
    fun didl(title: String, uri: String): String = buildString {
        append("<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\">")
        append("<item id=\"0\" parentID=\"-1\" restricted=\"1\">")
        append("<dc:title xmlns:dc=\"http://purl.org/dc/elements/1.1/\">")
        // 不在这里转义：didl() 会作为 CurrentURIMetaData 的**文本**被外层 xmlEscape 一次，
        // 若这里再转义就是双重转义，渲染端会显示 "&lt;" 字面量（真机联调踩过）。
        append(title).append("</dc:title>")
        append("<upnp:class xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">")
        append("object.item.videoItem").append("</upnp:class>")
        append("<res protocolInfo=\"http-get:*:video/mp4:DLNA.ORG_OP=01\">")
        append(uri).append("</res>")
        append("</item></DIDL-Lite>")
    }

    /** Play / Stop / Pause / Seek 动作。 */
    fun playAction(): String = simpleAction("Play", "urn:schemas-upnp-org:service:AVTransport:1", "Speed", "1")
    fun stopAction(): String = simpleAction("Stop", "urn:schemas-upnp-org:service:AVTransport:1")
    fun pauseAction(): String = simpleAction("Pause", "urn:schemas-upnp-org:service:AVTransport:1")
    fun setVolumeAction(volume: Int): String = simpleAction(
        "SetVolume", "urn:schemas-upnp-org:service:RenderingControl:1",
        "Volume", volume.coerceIn(0, 100).toString(),
    )

    private fun simpleAction(name: String, service: String, vararg args: String): String = buildString {
        append(soapHeader())
        append("<u:$name xmlns:u=\"$service\">")
        append("<InstanceID>0</InstanceID>")
        var i = 0
        while (i < args.size) {
            append('<').append(args[i]).append('>')
            append(xmlEscape(args.getOrNull(i + 1).orEmpty()))
            append("</").append(args[i]).append('>')
            i += 2
        }
        append("</u:$name>")
        append(soapFooter())
    }

    /** XML 文本转义（防止标题/URI 里的 & < > 破坏 SOAP）。 */
    fun xmlEscape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    const val RENDERER_TYPE = "urn:schemas-upnp-org:device:MediaRenderer:1"
    const val ALL_TYPE = "ssdp:all"
    const val SSDP_HOST = "239.255.255.250"
    const val SSDP_PORT = 1900
}
