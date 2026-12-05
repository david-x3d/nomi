#!/usr/bin/env python3
"""Zero-dependency local server + CORS proxy for Nomi Model Benchmark."""

from __future__ import annotations

import http.server
import pathlib
import socketserver
import sys
import urllib.error
import urllib.request

HOST = "127.0.0.1"
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8787
HTML_PATH = pathlib.Path(__file__).resolve().parent / "nomi_model_bench.html"

PROXY_ROUTES = {
    "/api/exa/search": ("https://api.exa.ai/search", ["x-api-key"]),
    "/api/openrouter/chat/completions": (
        "https://openrouter.ai/api/v1/chat/completions",
        ["authorization", "http-referer", "x-title"],
    ),
}


class ThreadingHTTPServer(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True


class BenchHandler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        print(f"[bench] {self.command} {self.path} -> {fmt % args}", flush=True)

    def _send_cors(self):
        origin = self.headers.get("Origin")
        self.send_header("Access-Control-Allow-Origin", origin if origin and origin != "null" else "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type, Authorization, x-api-key, HTTP-Referer, X-Title")
        self.send_header("Access-Control-Allow-Private-Network", "true")

    def do_OPTIONS(self):
        self.send_response(204)
        self._send_cors()
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_GET(self):
        if self.path in ("/", "/index.html", "/nomi_model_bench.html"):
            data = HTML_PATH.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return
        if self.path == "/api/health":
            body = b'{"ok":true}'
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self._send_cors()
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        self.send_error(404)

    def do_POST(self):
        route = PROXY_ROUTES.get(self.path)
        if not route:
            self.send_error(404)
            return
        target_url, pass_headers = route
        length = int(self.headers.get("Content-Length", "0"))
        payload = self.rfile.read(length) if length > 0 else b""
        headers = {
            "Content-Type": "application/json",
            "User-Agent": "Nomi-Model-Bench/1.0",
        }
        for h in pass_headers:
            val = self.headers.get(h)
            if val:
                headers[h] = val

        req = urllib.request.Request(target_url, data=payload, headers=headers, method="POST")
        try:
            with urllib.request.urlopen(req, timeout=120) as resp:
                body = resp.read()
                self.send_response(resp.status)
                self.send_header("Content-Type", resp.headers.get("Content-Type", "application/json"))
                prov = resp.headers.get("X-Provider-Name")
                if prov:
                    self.send_header("X-Provider-Name", prov)
                    self.send_header("Access-Control-Expose-Headers", "X-Provider-Name")
                self._send_cors()
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)
        except urllib.error.HTTPError as err:
            body = err.read()
            self.send_response(err.code)
            self.send_header("Content-Type", err.headers.get("Content-Type", "application/json"))
            self._send_cors()
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        except Exception as exc:
            body = f'{{"error":"Proxy error: {exc}"}}'.encode("utf-8")
            self.send_response(502)
            self.send_header("Content-Type", "application/json")
            self._send_cors()
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)


if __name__ == "__main__":
    server = ThreadingHTTPServer((HOST, PORT), BenchHandler)
    print(f"Nomi Model Benchmark running at http://{HOST}:{PORT}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
