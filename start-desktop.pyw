from __future__ import annotations

import functools
import http.server
import os
from pathlib import Path
import socket
import subprocess
import sys
import webbrowser

HOST = "127.0.0.1"
PORT = 4183
URL = f"http://localhost:{PORT}"
ROOT_DIR = Path(__file__).resolve().parent
EXE_PATH = ROOT_DIR / "desktop" / "release" / "win-unpacked" / "HealthHub Crystal.exe"
DIST_DIR = ROOT_DIR / "desktop" / "dist"


def _silence_missing_stdio() -> None:
    """Redirect None stdio streams created by pythonw.exe to os.devnull."""
    if sys.stdout is None:
        sys.stdout = open(os.devnull, "w", encoding="utf-8")
    if sys.stderr is None:
        sys.stderr = open(os.devnull, "w", encoding="utf-8")


def is_server_running(port: int) -> bool:
    """Return True if a local server is already listening on port."""
    for addr in ("127.0.0.1", "::1"):
        try:
            with socket.create_connection((addr, port), timeout=0.3):
                return True
        except OSError:
            continue
    return False


class QuietHandler(http.server.SimpleHTTPRequestHandler):
    """Static file handler that suppresses stderr request logging."""

    def log_message(self, format: str, *args: object) -> None:
        pass


class ReusableThreadingHTTPServer(http.server.ThreadingHTTPServer):
    allow_reuse_address = True


def main() -> None:
    _silence_missing_stdio()
    if EXE_PATH.exists():
        subprocess.Popen([str(EXE_PATH)], cwd=str(EXE_PATH.parent))
        return

    open_browser = "--no-browser" not in sys.argv[1:]
    if is_server_running(PORT):
        if open_browser:
            webbrowser.open(URL)
        return

    serve_dir = DIST_DIR if DIST_DIR.exists() else ROOT_DIR / "desktop"
    handler = functools.partial(QuietHandler, directory=str(serve_dir))
    try:
        server = ReusableThreadingHTTPServer((HOST, PORT), handler)
    except OSError:
        if open_browser:
            webbrowser.open(URL)
        return

    if open_browser:
        webbrowser.open(URL)

    with server:
        server.serve_forever()


if __name__ == "__main__":
    main()
