#!/usr/bin/env python3
"""Minimal DLNA MediaRenderer emulator for SubPlayer cast testing.

Answers SSDP M-SEARCH, serves a device description with an AVTransport
control URL, and logs SOAP Play/Pause/Stop requests.

Usage: dlna_renderer.py <port> [friendly-name]
"""
import socket
import sys
import threading
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 18090
NAME = sys.argv[2] if len(sys.argv) > 2 else "Mock DLNA TV"
UDN = "uuid:mock-subplayer-renderer"

DESCRIPTION = f"""<?xml version="1.0"?>
<root xmlns="urn:schemas-upnp-org:device-1-0">
  <specVersion><major>1</major><minor>0</minor></specVersion>
  <device>
    <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
    <friendlyName>{NAME}</friendlyName>
    <manufacturer>SubPlayer</manufacturer>
    <modelName>MockRenderer</modelName>
    <UDN>{UDN}</UDN>
    <serviceList>
      <service>
        <serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
        <serviceId>urn:upnp-org:serviceId:AVTransport</serviceId>
        <controlURL>/AVTransport/control</controlURL>
        <eventSubURL>/AVTransport/event</eventSubURL>
        <SCPDURL>/AVTransport/scpd.xml</SCPDURL>
      </service>
    </serviceList>
  </device>
</root>
"""


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stderr.write("[renderer] %s - %s\n" % (self.address_string(), fmt % args))

    def _send(self, body: str, ctype="text/xml; charset=utf-8", code=200):
        data = body.encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        path = urllib.parse.urlparse(self.path).path
        if path in ("/description.xml", "/rootDesc.xml"):
            self._send(DESCRIPTION)
            return
        if path == "/AVTransport/scpd.xml":
            self._send("<scpd xmlns='urn:schemas-upnp-org:service-1-0'><actionList/></scpd>")
            return
        self._send("not found", "text/plain", 404)

    def do_POST(self):
        length = int(self.headers.get("Content-Length", "0"))
        body = self.rfile.read(length).decode("utf-8", "replace") if length else ""
        soap_action = self.headers.get("SOAPACTION", "").strip('"')
        action = soap_action.rsplit("#", 1)[-1] if "#" in soap_action else "?"
        sys.stderr.write(f"[renderer] SOAP {action}\n")
        if "<CurrentURI>" in body:
            uri = body.split("<CurrentURI>", 1)[1].split("</CurrentURI>", 1)[0]
            sys.stderr.write(f"[renderer] currentURI={uri}\n")
        response = (
            '<?xml version="1.0"?>'
            '<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">'
            f"<s:Body><u:{action}Response xmlns:u=\"urn:schemas-upnp-org:service:AVTransport:1\"/>"
            "</s:Body></s:Envelope>"
        )
        self._send(response)


def ssdp_responder():
    """Listen for M-SEARCH and reply as a MediaRenderer."""
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    try:
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEPORT, 1)
    except (AttributeError, OSError):
        pass
    sock.bind(("0.0.0.0", 1900))
    mreq = socket.inet_aton("239.255.255.250") + socket.inet_aton("0.0.0.0")
    sock.setsockopt(socket.IPPROTO_IP, socket.IP_ADD_MEMBERSHIP, mreq)
    sys.stderr.write("[renderer] SSDP listening on 1900\n")
    while True:
        try:
            data, addr = sock.recvfrom(2048)
        except OSError:
            break
        text = data.decode("utf-8", "replace")
        if "M-SEARCH" not in text:
            continue
        if "MediaRenderer" not in text and "ssdp:all" not in text and "upnp:rootdevice" not in text:
            continue
        sys.stderr.write(f"[renderer] M-SEARCH from {addr[0]}\n")
        reply = (
            "HTTP/1.1 200 OK\r\n"
            "CACHE-CONTROL: max-age=1800\r\n"
            f"LOCATION: http://{addr[0]}:{PORT}/description.xml\r\n"
            "SERVER: Linux/1.0 UPnP/1.0 MockRenderer/1.0\r\n"
            "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n"
            f"USN: {UDN}::urn:schemas-upnp-org:device:MediaRenderer:1\r\n"
            "EXT:\r\n\r\n"
        )
        sock.sendto(reply.encode(), addr)


if __name__ == "__main__":
    threading.Thread(target=ssdp_responder, daemon=True).start()
    print(f"DLNA renderer '{NAME}' desc=http://0.0.0.0:{PORT}/description.xml", flush=True)
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
