package com.subplayer.app.data

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

/** A DLNA/UPnP MediaRenderer discovered on the LAN. */
data class DlnaDevice(
  val friendlyName: String,
  val location: String,
  val controlUrl: String = "",
  val udn: String = "",
)

/**
 * Minimal SSDP discovery + AVTransport control for DLNA casting.
 *
 * No third-party UPnP library: sends an M-SEARCH for MediaRenderer,
 * reads the LOCATION header, fetches the device description XML to find the
 * AVTransport control URL, and drives Play/Pause/Stop through SOAP.
 */
object DlnaClient {

  private const val SSDP_ADDRESS = "239.255.255.250"
  private const val SSDP_PORT = 1900
  private const val SEARCH_TARGET = "urn:schemas-upnp-org:device:MediaRenderer:1"

  /** Blocking discovery; call from a background dispatcher. */
  fun discover(timeoutMs: Int = 3000): List<DlnaDevice> {
    val message = buildString {
      append("M-SEARCH * HTTP/1.1\r\n")
      append("HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n")
      append("MAN: \"ssdp:discover\"\r\n")
      append("MX: 2\r\n")
      append("ST: $SEARCH_TARGET\r\n")
      append("\r\n")
    }.toByteArray()

    val devices = linkedMapOf<String, DlnaDevice>()
    val socket = DatagramSocket()
    try {
      socket.soTimeout = 600
      val group = InetAddress.getByName(SSDP_ADDRESS)
      socket.send(DatagramPacket(message, message.size, InetSocketAddress(group, SSDP_PORT)))
      val deadline = System.currentTimeMillis() + timeoutMs
      val buffer = ByteArray(2048)
      while (System.currentTimeMillis() < deadline) {
        val packet = DatagramPacket(buffer, buffer.size)
        try {
          socket.receive(packet)
        } catch (_: SocketTimeoutException) {
          continue
        }
        val response = String(packet.data, 0, packet.length)
        val location = headerValue(response, "LOCATION") ?: continue
        val usn = headerValue(response, "USN") ?: location
        if (devices.containsKey(usn)) continue

        val description = runCatching { fetchDescription(location) }.getOrNull() ?: continue
        val name = regexFirst(description, "<friendlyName>([^<]+)</friendlyName>")
          ?: location.substringAfterLast('/')
        val control = regexFirst(description, "<controlURL>([^<]+)</controlURL>")
        devices[usn] = DlnaDevice(
          friendlyName = name,
          location = location,
          controlUrl = resolveControl(location, control, description),
          udn = regexFirst(description, "<UDN>([^<]+)</UDN>") ?: usn,
        )
      }
    } finally {
      runCatching { socket.close() }
    }
    return devices.values.toList()
  }

  /** Tell the renderer to play a URL. */
  fun play(device: DlnaDevice, mediaUrl: String, title: String = "SubPlayer"): Result<Unit> =
    soap(device, "Play", buildSetUriBody(mediaUrl, title))
      .mapCatching { }
      .recoverCatching { first ->
        // Some renderers require SetAVTransportURI first, then Play.
        soap(device, "SetAVTransportURI", buildSetUriBody(mediaUrl, title)).getOrThrow()
        soap(device, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>").getOrThrow()
        Unit
      }

  /**
   * Build a device straight from its description URL, skipping SSDP.
   * Lets the UI offer "manual address" casting (useful across subnets, emulators,
   * or when multicast is blocked).
   */
  fun fromLocation(location: String): Result<DlnaDevice> = runCatching {
    val description = fetchDescription(location)
    val name = regexFirst(description, "<friendlyName>([^<]+)</friendlyName>")
      ?: location.substringAfterLast('/')
    DlnaDevice(
      friendlyName = name,
      location = location,
      controlUrl = resolveControl(location, null, description),
      udn = regexFirst(description, "<UDN>([^<]+)</UDN>") ?: location,
    )
  }

  fun pause(device: DlnaDevice): Result<Unit> = soap(device, "Pause", "<InstanceID>0</InstanceID>").mapCatching { }

  fun stop(device: DlnaDevice): Result<Unit> = soap(device, "Stop", "<InstanceID>0</InstanceID>").mapCatching { }

  private fun buildSetUriBody(url: String, title: String) = buildString {
    append("<InstanceID>0</InstanceID>")
    append("<CurrentURI>").append(escapeXml(url)).append("</CurrentURI>")
    append("<CurrentURIMetaData>")
    append(escapeXml(didl(url, title)))
    append("</CurrentURIMetaData>")
  }

  private fun didl(url: String, title: String) =
    "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
      "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
      "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
      "<item id=\"1\" parentID=\"-1\" restricted=\"1\">" +
      "<dc:title>$title</dc:title><upnp:class>object.item.videoItem</upnp:class>" +
      "<res protocolInfo=\"http-get:*:video/*:*\">$url</res></item></DIDL-Lite>"

  private fun soap(device: DlnaDevice, action: String, body: String): Result<String> = runCatching {
    if (device.controlUrl.isBlank()) throw IOException("设备没有 AVTransport 控制地址")
    val envelope = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
<s:Body><u:$action xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">$body</u:$action></s:Body>
</s:Envelope>"""

    val url = java.net.URL(device.controlUrl)
    val connection = url.openConnection() as java.net.HttpURLConnection
    connection.requestMethod = "POST"
    connection.doOutput = true
    connection.connectTimeout = 5000
    connection.readTimeout = 5000
    connection.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
    connection.setRequestProperty(
      "SOAPACTION",
      "\"urn:schemas-upnp-org:service:AVTransport:1#$action\"",
    )
    connection.outputStream.use { it.write(envelope.toByteArray()) }
    val code = connection.responseCode
    val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
      ?.bufferedReader()?.use { it.readText() } ?: ""
    if (code !in 200..299) throw IOException("$action 失败 HTTP $code")
    text
  }

  private fun fetchDescription(location: String): String {
    val connection = java.net.URL(location).openConnection() as java.net.HttpURLConnection
    connection.connectTimeout = 3000
    connection.readTimeout = 3000
    return connection.inputStream.bufferedReader().use { it.readText() }
  }

  /** controlURL is usually relative to the description's location. */
  private fun resolveControl(location: String, control: String?, description: String): String {
    val raw = (control ?: regexFirst(description, "<controlURL>([^<]+)</controlURL>"))?.trim().orEmpty()
    if (raw.isEmpty()) return ""
    if (raw.startsWith("http://") || raw.startsWith("https://")) return raw
    return runCatching {
      val descriptionUrl = java.net.URL(location)
      val prefix = "${descriptionUrl.protocol}://${descriptionUrl.authority}"
      if (raw.startsWith("/")) "$prefix$raw" else "${location.substringBeforeLast('/')}/$raw"
    }.getOrDefault(raw)
  }

  private fun headerValue(raw: String, name: String): String? =
    raw.lineSequence()
      .firstOrNull { it.startsWith("$name:", ignoreCase = true) }
      ?.substringAfter(':')?.trim()?.takeIf { it.isNotEmpty() }

  private fun regexFirst(text: String, pattern: String): String? =
    Regex(pattern, RegexOption.IGNORE_CASE).find(text)?.groupValues?.getOrNull(1)?.trim()

  private fun escapeXml(text: String): String = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
}
