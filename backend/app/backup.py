"""
backup.py - one copy of the database every day.

If the PC's disk dies, all the ticket records die with it. So once a day we
copy the database file to the backup folder (backend/backups by default).
Point QUEUEEASE_BACKUP_DIR at a USB stick or a second drive so the copy
lives somewhere else - that's the whole point of a backup.

We use SQLite's own "backup" feature rather than a plain file copy: it makes
a clean copy even if someone is pressing buttons at that exact moment.

The server checks every hour; if today's backup isn't there yet, it makes it.
Old backups beyond BACKUPS_TO_KEEP are deleted, oldest first.
"""

import sqlite3
import threading
import time
from datetime import datetime
from pathlib import Path

from . import config


def backup_now(db_path=None, backup_dir=None, now=None):
    """Make today's backup if it doesn't exist yet. Returns the file path."""
    db_path = Path(db_path or config.DB_PATH)
    backup_dir = Path(backup_dir or config.BACKUP_DIR)
    backup_dir.mkdir(parents=True, exist_ok=True)
    target = backup_dir / ("queueease-%s.db" % (now or datetime.now()).strftime("%Y-%m-%d"))
    if target.exists():
        return target
    source = sqlite3.connect(str(db_path))
    copy = sqlite3.connect(str(target))
    try:
        source.backup(copy)
    finally:
        copy.close()
        source.close()
    # Keep only the newest few backups.
    old = sorted(backup_dir.glob("queueease-*.db"))
    for extra in old[:-config.BACKUPS_TO_KEEP]:
        extra.unlink(missing_ok=True)
    return target


def start_daily_backups(check_every_seconds=3600):
    """Run backup_now() now and then every hour, quietly, in the background."""
    def loop():
        while True:
            try:
                backup_now()
            except Exception as error:  # never let a backup problem stop the server
                print("Backup failed:", error)
            time.sleep(check_every_seconds)

    thread = threading.Thread(target=loop, name="daily-backup", daemon=True)
    thread.start()
    return thread
