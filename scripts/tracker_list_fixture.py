#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Serve one controlled tracker list over TLS on host loopback."""
import argparse
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import ssl


def serve(body_file, certificate, key, port):
    class TrackerListHandler(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path != "/trackers.txt":
                self.send_error(404)
                return
            body = body_file.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            print(json.dumps({"event": "tracker_list_served", "status": 200, "bytes": len(body),
                              "sha256": hashlib.sha256(body).hexdigest()}), flush=True)

        def log_message(self, *_args):
            # Keep request URL, headers and addresses out of the evidence.
            pass

    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(certificate, key)
    with ThreadingHTTPServer(("127.0.0.1", port), TrackerListHandler) as server:
        server.socket = context.wrap_socket(server.socket, server_side=True)
        server.serve_forever()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("body", type=Path)
    parser.add_argument("certificate", type=Path)
    parser.add_argument("key", type=Path)
    parser.add_argument("--port", type=int, default=18443)
    args = parser.parse_args()
    serve(args.body, args.certificate, args.key, args.port)
