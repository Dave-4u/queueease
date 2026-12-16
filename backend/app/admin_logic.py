"""
admin_logic.py - what Admin mode can change: services, counters, people, the name.

Rules we keep so old records still make sense:
  - We never DELETE a service or counter that has tickets. We switch it off
    ("active = 0") instead. Old tickets still point at it, so reports stay right.
  - Ticket letters (prefix) must be unique, one or two capital letters.
"""

import re

from . import auth
from .queue_logic import QueueError


def _clean_prefix(prefix):
    prefix = (prefix or "").strip().upper()
    if not re.fullmatch(r"[A-Z]{1,2}", prefix):
        raise QueueError("The ticket letter must be one or two letters, like D or CC.")
    return prefix


def _clean_name(name, what):
    name = (name or "").strip()
    if not name:
        raise QueueError("Please give the %s a name." % what)
    if len(name) > 60:
        raise QueueError("That %s name is a bit long. Keep it under 60 letters." % what)
    return name


# --- services ------------------------------------------------------------------------

def list_services(conn):
    return [dict(r) for r in conn.execute("SELECT * FROM services ORDER BY sort_order, id")]


def save_service(conn, data, service_id=None):
    name = _clean_name(data.get("name"), "service")
    prefix = _clean_prefix(data.get("prefix"))
    minutes = int(data.get("default_minutes") or 5)
    if not 1 <= minutes <= 240:
        raise QueueError("Default minutes should be between 1 and 240.")
    clash = conn.execute("SELECT id FROM services WHERE prefix = ? AND id IS NOT ?",
                         (prefix, service_id)).fetchone()
    if clash:
        raise QueueError("Another service already uses the letter %s." % prefix, 409)
    values = (name, prefix, (data.get("description") or "").strip(), minutes,
              1 if data.get("active", True) else 0)
    if service_id is None:
        order = conn.execute("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM services").fetchone()[0]
        cur = conn.execute("INSERT INTO services (name, prefix, description, default_minutes, active, "
                           "sort_order) VALUES (?, ?, ?, ?, ?, ?)", values + (order,))
        service_id = cur.lastrowid
    else:
        if conn.execute("SELECT 1 FROM services WHERE id = ?", (service_id,)).fetchone() is None:
            raise QueueError("That service no longer exists.", 404)
        conn.execute("UPDATE services SET name = ?, prefix = ?, description = ?, default_minutes = ?, "
                     "active = ? WHERE id = ?", values + (service_id,))
    conn.commit()
    return dict(conn.execute("SELECT * FROM services WHERE id = ?", (service_id,)).fetchone())


# --- counters ------------------------------------------------------------------------

def list_counters(conn):
    out = []
    for r in conn.execute("SELECT * FROM counters ORDER BY sort_order, id"):
        ids = [x["service_id"] for x in conn.execute(
            "SELECT service_id FROM counter_services WHERE counter_id = ?", (r["id"],))]
        out.append(dict(r, service_ids=ids))
    return out


def save_counter(conn, data, counter_id=None):
    name = _clean_name(data.get("name"), "counter")
    service_ids = [int(x) for x in data.get("service_ids") or []]
    if not service_ids:
        raise QueueError("Pick at least one service this counter will handle.")
    for sid in service_ids:
        if conn.execute("SELECT 1 FROM services WHERE id = ?", (sid,)).fetchone() is None:
            raise QueueError("One of the chosen services no longer exists.", 404)
    active = 1 if data.get("active", True) else 0
    if counter_id is None:
        order = conn.execute("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM counters").fetchone()[0]
        counter_id = conn.execute("INSERT INTO counters (name, active, sort_order) VALUES (?, ?, ?)",
                                  (name, active, order)).lastrowid
    else:
        if conn.execute("SELECT 1 FROM counters WHERE id = ?", (counter_id,)).fetchone() is None:
            raise QueueError("That counter no longer exists.", 404)
        conn.execute("UPDATE counters SET name = ?, active = ? WHERE id = ?", (name, active, counter_id))
        conn.execute("DELETE FROM counter_services WHERE counter_id = ?", (counter_id,))
    for sid in sorted(set(service_ids)):
        conn.execute("INSERT INTO counter_services (counter_id, service_id) VALUES (?, ?)",
                     (counter_id, sid))
    conn.commit()
    return next(c for c in list_counters(conn) if c["id"] == counter_id)


# --- people (staff and admin logins) ------------------------------------------------------

def list_users(conn):
    return [dict(id=r["id"], username=r["username"], role=r["role"], full_name=r["full_name"],
                 active=r["active"])
            for r in conn.execute("SELECT * FROM users ORDER BY role, username")]


def save_user(conn, data, user_id=None, acting_user_id=None):
    username = (data.get("username") or "").strip().lower()
    role = data.get("role") or "staff"
    if role not in ("staff", "admin"):
        raise QueueError("Role must be staff or admin.")
    full_name = (data.get("full_name") or "").strip()
    password = data.get("password") or ""
    active = 1 if data.get("active", True) else 0
    if user_id is None:
        if not re.fullmatch(r"[a-z0-9_.]{3,30}", username):
            raise QueueError("Usernames are 3 to 30 small letters, numbers, dots or underscores.")
        if len(password) < 6:
            raise QueueError("Passwords need at least 6 characters.")
        if conn.execute("SELECT 1 FROM users WHERE username = ?", (username,)).fetchone():
            raise QueueError("That username is taken.", 409)
        user_id = conn.execute(
            "INSERT INTO users (username, password_hash, role, full_name, active) VALUES (?, ?, ?, ?, ?)",
            (username, auth.hash_password(password), role, full_name, active)).lastrowid
    else:
        if conn.execute("SELECT 1 FROM users WHERE id = ?", (user_id,)).fetchone() is None:
            raise QueueError("That person no longer exists.", 404)
        if user_id == acting_user_id and (role != "admin" or not active):
            raise QueueError("You can't remove your own admin access.")
        conn.execute("UPDATE users SET role = ?, full_name = ?, active = ? WHERE id = ?",
                     (role, full_name, active, user_id))
        if password:
            if len(password) < 6:
                raise QueueError("Passwords need at least 6 characters.")
            conn.execute("UPDATE users SET password_hash = ? WHERE id = ?",
                         (auth.hash_password(password), user_id))
            conn.execute("DELETE FROM login_tokens WHERE user_id = ?", (user_id,))  # log them out everywhere
        if not active:
            conn.execute("DELETE FROM login_tokens WHERE user_id = ?", (user_id,))
    conn.commit()
    return next(u for u in list_users(conn) if u["id"] == user_id)


def set_org_name(conn, name):
    name = _clean_name(name, "organisation")
    conn.execute("INSERT OR REPLACE INTO settings (key, value) VALUES ('org_name', ?)", (name,))
    conn.commit()
    return name
