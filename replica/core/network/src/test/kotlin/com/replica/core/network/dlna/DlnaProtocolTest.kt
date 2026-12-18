package com.replica.core.network.dlna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DLNA 协议的纯逻辑：SSDP 消息、设备描述 XML、SOAP 动作。 */
class DlnaProtocolTest {

    @Test
    fun `m-search contains required ssdp headers`() {
        val msg = DlnaProtocol.mSearch()
        assertTrue(msg.startsWith("M-SEARCH * HTTP/1.1\r\n"))
        assertTrue(msg.contains("HOST: 239.255.255.250:1900", ignoreCase = true))
        assertTrue(msg.contains("MAN: \"ssdp:discover\"", ignoreCase = true))
        assertTrue(msg.contains("ST: ${DlnaProtocol.RENDERER_TYPE}"))
        assertTrue(msg.contains("MX: 2"))
        assertTrue(msg.endsWith("\r\n\r\n"))
    }

    @Test
    fun `parses ssdp response case insensitively`() {
        val raw = """
            HTTP/1.1 200 OK
            CACHE-CONTROL: max-age=1800
            LOCATION: http://192.168.1.50:8080/desc.xml
            ST: urn:schemas-upnp-org:device:MediaRenderer:1
            USN: uuid:abc::urn:schemas-upnp-org:device:MediaRenderer:1
        """.trimIndent()
        val parsed = DlnaProtocol.parseSsdpResponse(raw)
        assertNotNull(parsed)
        assertEquals("http://192.168.1.50:8080/desc.xml", parsed!!.location)
        assertEquals(DlnaProtocol.RENDERER_TYPE, parsed.st)
        assertTrue(parsed.usn!!.startsWith("uuid:"))
        assertTrue(DlnaProtocol.isMediaRenderer(parsed))
    }

    @Test
    fun `rejects invalid ssdp responses`() {
        assertNull(DlnaProtocol.parseSsdpResponse(""))
        assertNull(DlnaProtocol.parseSsdpResponse("not a status line\r\nLOCATION: http://x"))
        // 没有 location 不可用
        assertNull(DlnaProtocol.parseSsdpResponse("HTTP/1.1 200 OK\r\nST: ssdp:all\r\n"))
    }

    @Test
    fun `ssdp all and device types are recognized as renderers`() {
        val all = DlnaProtocol.SsdpResponse("http://x", "ssdp:all", "uuid:1")
        assertTrue(DlnaProtocol.isMediaRenderer(all))
        val other = DlnaProtocol.SsdpResponse("http://x", "urn:schemas-upnp-org:device:MediaServer:1", "uuid:2")
        assertTrue(DlnaProtocol.isMediaRenderer(other)) // 保守：先纳入再按描述过滤
        val unrelated = DlnaProtocol.SsdpResponse("http://x", "urn:foo:bar", "uuid:3")
        assertFalse(DlnaProtocol.isMediaRenderer(unrelated))
    }

    @Test
    fun `resolves relative control urls against base`() {
        val base = "http://192.168.1.50:8080"
        assertEquals("http://192.168.1.50:8080/av", DlnaProtocol.resolveUrl(base, "/av"))
        assertEquals("http://192.168.1.50:8080/ctl/av", DlnaProtocol.resolveUrl(base, "ctl/av"))
        assertEquals("http://other/x", DlnaProtocol.resolveUrl(base, "http://other/x"))
    }

    @Test
    fun `parses device description with namespace prefixes`() {
        val xml = """
            <?xml version="1.0"?>
            <D:root xmlns:D="urn:schemas-upnp-org:device-1-0">
              <D:device>
                <D:friendlyName>客厅电视</D:friendlyName>
                <D:UDN>uuid:tv-123</D:UDN>
                <D:serviceList>
                  <D:service>
                    <D:serviceType>urn:schemas-upnp-org:service:AVTransport:1</D:serviceType>
                    <D:controlURL>/ctl/AVTransport</D:controlURL>
                  </D:service>
                  <D:service>
                    <D:serviceType>urn:schemas-upnp-org:service:RenderingControl:1</D:serviceType>
                    <D:controlURL>/ctl/RenderingControl</D:controlURL>
                  </D:service>
                </D:serviceList>
              </D:device>
            </D:root>
        """.trimIndent()
        val device = DlnaProtocol.parseDeviceDescription(xml, "http://192.168.1.50:8080/desc.xml")
        assertNotNull(device)
        assertEquals("客厅电视", device!!.friendlyName)
        assertEquals("uuid:tv-123", device.udn)
        assertEquals("http://192.168.1.50:8080/ctl/AVTransport", device.avTransportControlUrl)
        assertEquals("http://192.168.1.50:8080/ctl/RenderingControl", device.renderingControlUrl)
    }

    @Test
    fun `malformed description returns null`() {
        assertNull(DlnaProtocol.parseDeviceDescription("<html>not upnp</html>", "http://x/desc.xml"))
        // 缺 AVTransport 控制 URL 的也视为不兼容
        val partial = "<root><device><friendlyName>TV</friendlyName></device></root>"
        assertNull(DlnaProtocol.parseDeviceDescription(partial, "http://x/desc.xml"))
    }

    @Test
    fun `soap actions contain required elements and escape xml`() {
        val uri = "http://host/v.mp4?a=1&b=2"
        val setUri = DlnaProtocol.setUriAction(uri, "电影<特别版>")
        assertTrue(setUri.contains("<?xml version=\"1.0\""))
        assertTrue(setUri.contains("s:Envelope"))
        assertTrue(setUri.contains("u:SetAVTransportURI"))
        assertTrue(setUri.contains("http://host/v.mp4?a=1&amp;b=2"))
        // DIDL 作为 CurrentURIMetaData 的文本整体转义一次：标题 &lt; 不能变成 &amp;lt;（双重转义）
        assertTrue(DlnaProtocol.didl("电影<特别版>", uri).contains("电影<特别版>"))
        assertTrue(setUri.contains("CurrentURIMetaData"))
        assertTrue(setUri.contains("电影&lt;特别版&gt;"))
        assertFalse(setUri.contains("&amp;lt;")) // 不允许双重转义
        assertTrue(setUri.contains("object.item.videoItem"))

        assertTrue(DlnaProtocol.playAction().contains("<u:Play"))
        assertTrue(DlnaProtocol.stopAction().contains("<u:Stop"))
        assertTrue(DlnaProtocol.pauseAction().contains("<u:Pause"))
        val vol = DlnaProtocol.setVolumeAction(150)
        assertTrue(vol.contains("u:SetVolume"))
        assertTrue(vol.contains("<Volume>100</Volume>")) // 夹紧到 100
    }

    @Test
    fun `xml escape covers all five entities`() {
        assertEquals("&amp;&lt;&gt;&quot;&apos;", DlnaProtocol.xmlEscape("&<>\"'"))
    }
}
