#!/usr/bin/env python3
"""Minimal FTP server for SubPlayer integration testing."""
import sys
from pyftpdlib.authorizers import DummyAuthorizer
from pyftpdlib.handlers import FTPHandler
from pyftpdlib.servers import FTPServer

ROOT = sys.argv[1] if len(sys.argv) > 1 else "."
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 2121

authorizer = DummyAuthorizer()
authorizer.add_user("test", "test123", ROOT, perm="elradfmwMT")
authorizer.add_anonymous(ROOT, perm="elr")

handler = FTPHandler
handler.authorizer = authorizer
handler.passive_ports = range(30000, 30100)

server = FTPServer(("127.0.0.1", PORT), handler)
print(f"FTP root={ROOT} port={PORT} user=test pass=test123", flush=True)
server.serve_forever()
