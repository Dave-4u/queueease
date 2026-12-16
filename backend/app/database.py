"""
database.py - opens the SQLite database and creates the tables.

SQLite keeps the whole database in ONE file (backend/data/queueease.db).
There is no database server to install, which is why it suits a local PC.

The tables (each explained in backend/README.md):
  settings         small key/value facts, e.g. the organisation's name
  users            staff and admin logins (passwords are stored hashed)
  login_tokens     who is logged in right now
  services         what a customer can queue for (Cash Deposit ...)
  counters         the desks/windows where staff serve people
  counter_services which counter handles which service
  counter_sessions when each counter was opened and closed (and by whom)
  tickets          every ticket ever issued, with all its times
  call_events      every "ticket X, please go to counter Y" moment
"""

import sqlite3

from . import auth, config
from .seed_data import DEFAULT_USERS, PRESETS


def connect(db_path=None):
    """Open the database and give back a connection.

    - row_factory lets us read a column by name, like row["label"].
    - foreign_keys makes SQLite check links between tables.
    - We open a fresh connection for every request; it is cheap and safe.
    """
    conn = sqlite3.connect(str(db_path or config.DB_PATH), timeout=10, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON")
    return conn


# "IF NOT EXISTS" means running this again on an old database is harmless.
SCHEMA = """
CREATE TABLE IF NOT EXISTS settings (
    key   TEXT PRIMARY KEY,
    value TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS users (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    username      TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,            -- never the real password
    role          TEXT NOT NULL CHECK (role IN ('admin', 'staff')),
    full_name     TEXT NOT NULL DEFAULT '',
    active        INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS login_tokens (
    token      TEXT PRIMARY KEY,            -- the random "wristband" the app shows
    user_id    INTEGER NOT NULL REFERENCES users(id),
    expires_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS services (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    name            TEXT NOT NULL,
    prefix          TEXT NOT NULL UNIQUE,       -- letter on the ticket, e.g. "D"
    description     TEXT NOT NULL DEFAULT '',
    default_minutes INTEGER NOT NULL DEFAULT 5, -- used for the wait guess until real data exists
    active          INTEGER NOT NULL DEFAULT 1, -- 1 = shown on the kiosk
    sort_order      INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS counters (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    name       TEXT NOT NULL,
    active     INTEGER NOT NULL DEFAULT 1,
    sort_order INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS counter_services (
    counter_id INTEGER NOT NULL REFERENCES counters(id),
    service_id INTEGER NOT NULL REFERENCES services(id),
    PRIMARY KEY (counter_id, service_id)
);

CREATE TABLE IF NOT EXISTS counter_sessions (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    counter_id INTEGER NOT NULL REFERENCES counters(id),
    user_id    INTEGER NOT NULL REFERENCES users(id),
    opened_at  TEXT NOT NULL,
    closed_at  TEXT                          -- empty while the counter is open
);

CREATE TABLE IF NOT EXISTS tickets (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    service_id       INTEGER NOT NULL REFERENCES services(id),
    ticket_date      TEXT NOT NULL,          -- the day, e.g. "2026-12-16"
    number           INTEGER NOT NULL,       -- 1, 2, 3 ... starts again every day
    label            TEXT NOT NULL,          -- what people see, e.g. "D-004"
    code             TEXT NOT NULL UNIQUE,   -- random code in the QR, e.g. "K7MP-29XQ"
    status           TEXT NOT NULL DEFAULT 'waiting',
                     -- waiting -> called -> serving -> served
                     -- waiting -> called -> no_show
    issued_at        TEXT NOT NULL,
    called_at        TEXT,                   -- FIRST time it was called
    service_start_at TEXT,                   -- staff pressed "Start service"
    served_at        TEXT,                   -- staff pressed "Served" (service end)
    no_show_at       TEXT,                   -- staff pressed "No-show"
    counter_id       INTEGER REFERENCES counters(id),
    installation_id  TEXT,                   -- the phone that linked this ticket
    linked_at        TEXT
);

CREATE UNIQUE INDEX IF NOT EXISTS one_number_per_service_per_day
    ON tickets (service_id, ticket_date, number);

CREATE TABLE IF NOT EXISTS call_events (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    ticket_id  INTEGER NOT NULL REFERENCES tickets(id),
    counter_id INTEGER NOT NULL REFERENCES counters(id),
    kind       TEXT NOT NULL,                -- 'call' or 'recall'
    at         TEXT NOT NULL
);
"""


def create_tables(conn):
    conn.executescript(SCHEMA)
    conn.commit()


def seed_if_empty(conn, preset_name=None):
    """On the very first run only: add the starting services, counters and logins."""
    if conn.execute("SELECT COUNT(*) FROM services").fetchone()[0] > 0:
        return False  # already set up, leave the real data alone
    preset = PRESETS.get(preset_name or config.PRESET, PRESETS["bank"])

    conn.execute("INSERT OR REPLACE INTO settings (key, value) VALUES ('org_name', ?)",
                 (preset["org_name"],))
    prefix_to_id = {}
    for order, (name, prefix, description, minutes) in enumerate(preset["services"]):
        cur = conn.execute(
            "INSERT INTO services (name, prefix, description, default_minutes, sort_order) "
            "VALUES (?, ?, ?, ?, ?)", (name, prefix, description, minutes, order))
        prefix_to_id[prefix] = cur.lastrowid
    for order, (name, prefixes) in enumerate(preset["counters"]):
        cur = conn.execute("INSERT INTO counters (name, sort_order) VALUES (?, ?)", (name, order))
        for p in prefixes:
            conn.execute("INSERT INTO counter_services (counter_id, service_id) VALUES (?, ?)",
                         (cur.lastrowid, prefix_to_id[p]))
    if conn.execute("SELECT COUNT(*) FROM users").fetchone()[0] == 0:
        for username, password, role, full_name in DEFAULT_USERS:
            conn.execute(
                "INSERT INTO users (username, password_hash, role, full_name) VALUES (?, ?, ?, ?)",
                (username, auth.hash_password(password), role, full_name))
    conn.commit()
    return True


def init_db(db_path=None, preset_name=None):
    """Make sure the folder, tables and first-run set-up all exist."""
    path = db_path or config.DB_PATH
    path.parent.mkdir(parents=True, exist_ok=True)
    conn = connect(path)
    try:
        create_tables(conn)
        seed_if_empty(conn, preset_name)
    finally:
        conn.close()


def get_setting(conn, key, default=""):
    row = conn.execute("SELECT value FROM settings WHERE key = ?", (key,)).fetchone()
    return row["value"] if row else default
