r"""
config.py - the few settings the backend needs, all in one place.

Every setting has a sensible default, so you normally change NOTHING here.
If you ever need to, you can set an "environment variable" before starting
(start.bat shows how). That way you never have to edit the code.

  QUEUEEASE_DATA_DIR    folder for the database file      (default: backend/data)
  QUEUEEASE_BACKUP_DIR  folder for the daily backups      (default: backend/backups)
                        Point this at a USB stick or another drive, e.g. E:\QueueEaseBackups,
                        so a copy survives if the PC's own disk dies.
  QUEUEEASE_PRESET      "bank" or "school" - which example services to create on
                        the very first run only                         (default: bank)
  QUEUEEASE_PORT        the port the server listens on                   (default: 8000)
"""

import os
from pathlib import Path

# The "backend" folder (one level above this "app" folder).
BACKEND_DIR = Path(__file__).resolve().parent.parent

DATA_DIR = Path(os.environ.get("QUEUEEASE_DATA_DIR", BACKEND_DIR / "data"))
DB_PATH = DATA_DIR / "queueease.db"
BACKUP_DIR = Path(os.environ.get("QUEUEEASE_BACKUP_DIR", BACKEND_DIR / "backups"))
PRESET = os.environ.get("QUEUEEASE_PRESET", "bank").strip().lower()
PORT = int(os.environ.get("QUEUEEASE_PORT", "8000"))

# How long a staff/admin login lasts before they must log in again (hours).
LOGIN_HOURS = 12

# How many daily backups to keep. Older ones are deleted so the disk doesn't fill up.
BACKUPS_TO_KEEP = 30

# Wait-time guess: we only trust the real average service time once at least
# this many customers have been marked "Served" for that service. Before that
# we use the admin's default minutes for the service.
MIN_SERVED_FOR_AVERAGE = 3

# Only the most recent Served tickets are used for the average (so it follows
# how fast staff are working lately, not three months ago).
AVERAGE_FROM_LAST = 50

# Guessing protection for ticket codes: after this many wrong codes from the
# same phone within LOOKUP_WINDOW_MINUTES, that phone must wait a bit.
MAX_FAILED_LOOKUPS = 8
LOOKUP_WINDOW_MINUTES = 10
