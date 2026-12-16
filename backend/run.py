"""
run.py - starts the QueueEase server.

    python run.py

Then the server listens on port 8000 of this PC. Leave this window open
while the system is in use. Press Ctrl+C to stop it.
The Android app reaches it through the tunnel (see README.md).
"""

import socket

import uvicorn

from app import config
from app.main import create_app


def lan_address():
    """This PC's address on the local network, just to print it (best effort)."""
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except OSError:
        return "127.0.0.1"


if __name__ == "__main__":
    app = create_app()
    print("")
    print("  QueueEase server is starting...")
    print("  Database :", config.DB_PATH)
    print("  Backups  :", config.BACKUP_DIR)
    print("  On this PC: http://127.0.0.1:%d" % config.PORT)
    print("  On Wi-Fi  : http://%s:%d" % (lan_address(), config.PORT))
    print("  Next step: run start_tunnel.bat in another window to get the https link for the app.")
    print("")
    uvicorn.run(app, host="0.0.0.0", port=config.PORT, log_level="info")
