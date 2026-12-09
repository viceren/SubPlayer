#!/usr/bin/env python3
"""Minimal AList/OpenList API mock for SubPlayer integration testing.

Implements:
  POST /api/auth/login   {username,password} -> {code:200,data:{token}}
  POST /api/fs/list      {path,...}          -> {code:200,data:{content:[{name,is_dir,size}]}}
  GET  /d/<path>                             -> file stream (Range supported)
"""
import json
import os
import sys
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ROOT = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else ".")
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 15244
USER = sys.argv[3] if len(sys.argv) > 3 else "admin"
PASSWORD = sys.argv[4] if len(sys.argv) > 4 else "admin123"
TOKEN = "mock-alist-token"

VIDEO_EXT = {"mp4", "mkv", "avi", "ts", "mov", "webm", "m4v", "flv"}


def safe_path(rel: str) -> str:
    rel = urllib.parse.unquote(rel).strip("/")
    target = os.path.abspath(os.path.join(ROOT, rel))
    if not target.startswith(ROOT):
        raise ValueError("escape")
    return target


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

    def _authorized(self) -> bool:
        return self.headers.get("Authorization", "") == TOKEN

    def do_POST(self):
        path = urllib.parse.urlparse(self.path).path
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length else b"{}"
        payload = json.loads(raw or b"{}")

        if path == "/api/auth/login":
            if payload.get("username") == USER and payload.get("password") == PASSWORD:
                self._json({"code": 200, "message": "success", "data": {"token": TOKEN}})
            else:
                self._json({"code": 400, "message": "password is incorrect"}, 400)
            return

        if path == "/api/fs/list":
            if not self._authorized():
                self._json({"code": 401, "message": "token is invalidated"}, 401)
                return
            try:
                target = safe_path(payload.get("path", "/"))
            except ValueError:
                self._json({"code": 400, "message": "invalid path"}, 400)
                return
            if not os.path.isdir(target):
                self._json({"code": 500, "message": "not a directory"}, 500)
                return
            content = []
            for name in sorted(os.listdir(target)):
                if name.startswith("."):
                    continue
                full = os.path.join(target, name)
                is_dir = os.path.isdir(full)
                if not is_dir and name.rsplit(".", 1)[-1].lower() not in VIDEO_EXT | {"srt", "ass", "vtt"}:
                    continue
                content.append({
                    "name": name,
                    "is_dir": is_dir,
                    "size": 0 if is_dir else os.path.getsize(full),
                })
            self._json({"code": 200, "message": "success", "data": {"content": content}})
            return

        self._json({"code": 404, "message": "not found"}, 404)

    def do_GET(self):
        path = urllib.parse.urlparse(self.path).path
        if not path.startswith("/d/"):
            self._json({"code": 404, "message": "not found"}, 404)
            return
        try:
            target = safe_path(path[3:])
        except ValueError:
            self._json({"code": 400, "message": "invalid"}, 400)
            return
        if not os.path.isfile(target):
            self._json({"code": 404, "message": "file not found"}, 404)
            return

        size = os.path.getsize(target)
        start, end = 0, size - 1
        status = 200
        rng = self.headers.get("Range")
        if rng and rng.startswith("bytes="):
            spec = rng[6:].split(",")[0]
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
        with open(target, "rb") as fh:
            fh.seek(start)
            remaining = length
            while remaining > 0:
                chunk = fh.read(min(65536, remaining))
                if not chunk:
                    break
                self.wfile.write(chunk)
                remaining -= len(chunk)


if __name__ == "__main__":
    print(f"AList mock root={ROOT} port={PORT} user={USER}", flush=True)
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
