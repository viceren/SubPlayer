#!/usr/bin/env python3
"""Verify the DLNA discovery + description parsing pipeline from this machine.

Mimics exactly what subplayer's DlnaClient.discover() does, so we can prove the
protocol path works even when the phone is on a different subnet.
"""
import re
import socket
import sys
import urllib.request

ST = "urn:schemas-upnp-org:device:MediaRenderer:1"
ADDR = ("239.255.255.250", 1900)

msg = (
    "M-SEARCH * HTTP/1.1\r\n"
    f"HOST: {ADDR[0]}:{ADDR[1]}\r\n"
    'MAN: "ssdp:discover"\r\n'
    "MX: 2\r\n"
    f"ST: {ST}\r\n\r\n"
).encode()

sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
sock.settimeout(3)
sock.sendto(msg, ADDR)

found = {}
try:
    while True:
        data, addr = sock.recvfrom(2048)
        text = data.decode("utf-8", "replace")
        m = re.search(r"^LOCATION:\s*(\S+)", text, re.I | re.M)
        if not m:
            continue
        loc = m.group(1).strip()
        if "18090" not in loc:
            continue
        try:
            desc = urllib.request.urlopen(loc, timeout=3).read().decode("utf-8", "replace")
        except Exception as exc:  # noqa: BLE001
            print(f"FAIL description fetch: {exc}")
            continue
        name = re.search(r"<friendlyName>([^<]+)</friendlyName>", desc)
        ctrl = re.search(r"<controlURL>([^<]+)</controlURL>", desc)
        found[loc] = (
            name.group(1) if name else "?",
            ctrl.group(1) if ctrl else "?",
        )
except socket.timeout:
    pass
finally:
    sock.close()

if not found:
    print("NO_RENDERER_FOUND")
    sys.exit(1)

for loc, (name, ctrl) in found.items():
    print(f"OK name={name} control={ctrl} location={loc}")
