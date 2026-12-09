#!/usr/bin/env python3
"""Minimal Jellyfin/Emby-compatible API mock for SubPlayer integration testing.

Implements just the four calls the app uses:
  POST /Users/AuthenticateByName
  GET  /Users/{userId}/Views
  GET  /Users/{userId}/Items?parentId=...
  GET  /Videos/{itemId}/stream        (Range supported)

Usage: jellyfin_mock.py <mediaRoot> [port] [user] [password]
"""
import json
import os
import sys
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ROOT = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else ".")
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 19096
USER = sys.argv[3] if len(sys.argv) > 3 else "test"
PASSWORD = sys.argv[4] if len(sys.argv) > 4 else "test123"

USER_ID = "u-1"
TOKEN = "mock-token-abc123"
LIBRARY_ID = "lib-movies"
ITEM_ID = "item-1"

VIDEO_FILES = {
    "mp4": "video/mp4",
    "mkv": "video/x-matroska",
}


def first_video() -> str:
    for name in sorted(os.listdir(ROOT)):
        if name.lower().rsplit(".", 1)[-1] in VIDEO_FILES:
            return os.path.join(ROOT, name)
    raise SystemExit("no video in media root")


VIDEO_PATH = first_video()
VIDEO_NAME = os.path.splitext(os.path.basename(VIDEO_PATH))[0]


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

    def _json(self, payload, code=200):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        path = urllib.parse.urlparse(self.path).path
        if path != "/Users/AuthenticateByName":
            self._json({"error": "not found"}, 404)
            return
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length else b"{}"
        try:
            payload = json.loads(raw or b"{}")
        except json.JSONDecodeError:
            payload = {}
        username = payload.get("Username", "")
        password = payload.get("Pw", "")
        if username != USER or password != PASSWORD:
            self._json({"error": "invalid credentials"}, 401)
            return
        self._json(
            {
                "AccessToken": TOKEN,
                "ServerId": "mock-server",
                "User": {"Id": USER_ID, "Name": username},
            }
        )

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path
        query = urllib.parse.parse_qs(parsed.query)

        if path.startswith("/Videos/") and path.endswith("/stream"):
            return self._serve_video()

        token = query.get("api_key", [None])[0]
        if token is None:
            auth = self.headers.get("X-Emby-Token") or self.headers.get("Authorization", "")
            token = TOKEN if TOKEN in auth else None
        if token != TOKEN:
            self._json({"error": "unauthorized"}, 401)
            return

        if path.endswith("/Views"):
            self._json(
                {
                    "Items": [
                        {
                            "Id": LIBRARY_ID,
                            "Name": "测试媒体库",
                            "Type": "CollectionFolder",
                            "CollectionType": "movies",
                            "IsFolder": True,
                        }
                    ],
                    "TotalRecordCount": 1,
                }
            )
            return

        if path.endswith("/Items"):
            parent = query.get("parentId", [LIBRARY_ID])[0]
            if parent == LIBRARY_ID:
                self._json(
                    {
                        "Items": [
                            {
                                "Id": ITEM_ID,
                                "Name": VIDEO_NAME,
                                "Type": "Movie",
                                "MediaType": "Video",
                                "IsFolder": False,
                                "RunTimeTicks": 100_000_000,
                                "Container": "mp4",
                            }
                        ],
                        "TotalRecordCount": 1,
                    }
                )
            else:
                self._json({"Items": [], "TotalRecordCount": 0})
            return

        self._json({"error": "not found"}, 404)

    def _serve_video(self):
        size = os.path.getsize(VIDEO_PATH)
        start, end = 0, size - 1
        status = 200
        range_header = self.headers.get("Range")
        if range_header and range_header.startswith("bytes="):
            spec = range_header[len("bytes="):].split(",")[0]
            first, _, last = spec.partition("-")
            if first:
                start = int(first)
                end = int(last) if last else size - 1
            end = min(end, size - 1)
            status = 206

        length = end - start + 1
        self.send_response(status)
        self.send_header("Content-Type", "video/mp4")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(length))
        if status == 206:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.end_headers()

        with open(VIDEO_PATH, "rb") as handle:
            handle.seek(start)
            remaining = length
            while remaining > 0:
                chunk = handle.read(min(65536, remaining))
                if not chunk:
                    break
                self.wfile.write(chunk)
                remaining -= len(chunk)


if __name__ == "__main__":
    print(f"Jellyfin mock root={ROOT} port={PORT} user={USER} video={VIDEO_NAME}", flush=True)
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
