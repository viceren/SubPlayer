#!/usr/bin/env python3
"""Minimal WebDAV server for SubPlayer integration testing.

Supports OPTIONS / PROPFIND (Depth 0|1) / GET with Range / HEAD, Basic auth.
Not a general-purpose server: read-only, no LOCK/PUT/MKCOL.
"""
import base64
import os
import sys
import urllib.parse
from datetime import datetime, timezone
from email.utils import format_datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ROOT = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else ".")
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 18080
USER = sys.argv[3] if len(sys.argv) > 3 else "test"
PASSWORD = sys.argv[4] if len(sys.argv) > 4 else "test123"

DAV_NS = "DAV:"


def local_path(url_path: str) -> str:
    clean = urllib.parse.unquote(url_path.split("?")[0]).lstrip("/")
    joined = os.path.abspath(os.path.join(ROOT, clean))
    if not joined.startswith(ROOT):
        raise ValueError("escape")
    return joined


def prop_xml(href: str, path: str) -> str:
    is_dir = os.path.isdir(path)
    stat = os.stat(path)
    modified = format_datetime(datetime.fromtimestamp(stat.st_mtime, timezone.utc), usegmt=True)
    resource_type = "<D:collection/>" if is_dir else ""
    length = "" if is_dir else f"<D:getcontentlength>{stat.st_size}</D:getcontentlength>"
    content_type = (
        "<D:getcontenttype>httpd/unix-directory</D:getcontenttype>"
        if is_dir
        else "<D:getcontenttype>application/octet-stream</D:getcontenttype>"
    )
    return (
        "<D:response>"
        f"<D:href>{href}</D:href>"
        "<D:propstat><D:prop>"
        f"<D:displayname>{os.path.basename(path) or '/'}</D:displayname>"
        f"<D:resourcetype>{resource_type}</D:resourcetype>"
        f"{length}{content_type}"
        f"<D:getlastmodified>{modified}</D:getlastmodified>"
        "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>"
        "</D:response>"
    )


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

    def _authorized(self) -> bool:
        header = self.headers.get("Authorization", "")
        if not header.startswith("Basic "):
            self.send_response(401)
            self.send_header("WWW-Authenticate", 'Basic realm="subplayer"')
            self.send_header("Content-Length", "0")
            self.end_headers()
            return False
        decoded = base64.b64decode(header[6:]).decode("utf-8", "replace")
        user, _, password = decoded.partition(":")
        if user == USER and password == PASSWORD:
            return True
        self.send_response(403)
        self.send_header("Content-Length", "0")
        self.end_headers()
        return False

    def do_OPTIONS(self):
        self.send_response(200)
        self.send_header("DAV", "1")
        self.send_header("Allow", "OPTIONS, GET, HEAD, PROPFIND, PUT, MKCOL, DELETE")
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_MKCOL(self):
        if not self._authorized():
            return
        try:
            target = local_path(self.path)
        except ValueError:
            self.send_response(400)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        if os.path.isdir(target):
            self.send_response(405)
        else:
            os.makedirs(target, exist_ok=True)
            self.send_response(201)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_PUT(self):
        if not self._authorized():
            return
        try:
            target = local_path(self.path)
        except ValueError:
            self.send_response(400)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        length = int(self.headers.get("Content-Length", "0"))
        payload = self.rfile.read(length) if length else b""
        existed = os.path.isfile(target)
        os.makedirs(os.path.dirname(target), exist_ok=True)
        with open(target, "wb") as handle:
            handle.write(payload)
        self.send_response(204 if existed else 201)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_DELETE(self):
        if not self._authorized():
            return
        try:
            target = local_path(self.path)
        except ValueError:
            self.send_response(400)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        if os.path.isfile(target):
            os.remove(target)
            self.send_response(204)
        else:
            self.send_response(404)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_PROPFIND(self):
        if not self._authorized():
            return
        try:
            target = local_path(self.path)
        except ValueError:
            self.send_response(400)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        if not os.path.exists(target):
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return

        depth = self.headers.get("Depth", "1")
        base_href = urllib.parse.quote(self.path if self.path.endswith("/") else self.path + "/")
        if os.path.isfile(target):
            parts = [prop_xml(urllib.parse.quote(self.path), target)]
        else:
            parts = [prop_xml(base_href, target)]
            if depth != "0":
                for name in sorted(os.listdir(target)):
                    if name.startswith("."):
                        continue
                    child = os.path.join(target, name)
                    child_href = base_href + urllib.parse.quote(name) + ("/" if os.path.isdir(child) else "")
                    parts.append(prop_xml(child_href, child))

        body = (
            '<?xml version="1.0" encoding="utf-8"?>\n'
            f'<D:multistatus xmlns:D="{DAV_NS}">' + "".join(parts) + "</D:multistatus>"
        ).encode("utf-8")

        self.send_response(207)
        self.send_header("Content-Type", 'application/xml; charset="utf-8"')
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _serve_file(self, with_body: bool):
        if not self._authorized():
            return
        try:
            target = local_path(self.path)
        except ValueError:
            self.send_response(400)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        if not os.path.isfile(target):
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return

        size = os.path.getsize(target)
        start, end = 0, size - 1
        range_header = self.headers.get("Range")
        status = 200
        if range_header and range_header.startswith("bytes="):
            spec = range_header[len("bytes="):].split(",")[0]
            first, _, last = spec.partition("-")
            if first:
                start = int(first)
                end = int(last) if last else size - 1
            elif last:
                start = max(0, size - int(last))
            end = min(end, size - 1)
            if start > end:
                self.send_response(416)
                self.send_header("Content-Range", f"bytes */{size}")
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            status = 206

        length = end - start + 1
        self.send_response(status)
        self.send_header("Content-Type", "video/mp4")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(length))
        if status == 206:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.end_headers()

        if not with_body:
            return
        with open(target, "rb") as handle:
            handle.seek(start)
            remaining = length
            while remaining > 0:
                chunk = handle.read(min(65536, remaining))
                if not chunk:
                    break
                self.wfile.write(chunk)
                remaining -= len(chunk)

    def do_GET(self):
        self._serve_file(True)

    def do_HEAD(self):
        self._serve_file(False)


if __name__ == "__main__":
    print(f"WebDAV root={ROOT} port={PORT} user={USER}", flush=True)
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
