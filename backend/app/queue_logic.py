"""
queue_logic.py - the heart of QueueEase: tickets moving through the queue.

A ticket's life:

    waiting  --(staff: Call next)-->  called  --(Start service)-->  serving  --(Served)-->  served
                                        |
                                        +--(No-show)--> no_show

Every step saves its own time, so later we can work out:
    waiting time  = called_at  - issued_at
    service time  = served_at  - service_start_at   (Served tickets ONLY)
No-shows get their own time (no_show_at) and never count as "served".

None of the functions here know about the web. They take a database
connection, do one job, and either return plain Python data or raise
QueueError with a friendly message. main.py turns them into web addresses.
"""

import math
import secrets
from datetime import datetime

from . import config

TIME_FORMAT = "%Y-%m-%d %H:%M:%S"
ACTIVE_STATUSES = ("waiting", "called", "serving")   # the ticket is not finished yet

# Letters and digits that are hard to mix up (no 0/O, no 1/I/L).
CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"


class QueueError(Exception):
    """A problem we can explain to the person in plain words.

    'status' is the web status code main.py will send back
    (400 = bad request, 404 = not found, 409 = clashes with the current state).
    """

    def __init__(self, message, status=400):
        super().__init__(message)
        self.message = message
        self.status = status


# --- small helpers -----------------------------------------------------------

def now_text(now=None):
    return (now or datetime.now()).strftime(TIME_FORMAT)


def today_text(now=None):
    return (now or datetime.now()).strftime("%Y-%m-%d")


def minutes_between(start_text, end_text):
    """Minutes (with decimals) between two saved times."""
    start = datetime.strptime(start_text, TIME_FORMAT)
    end = datetime.strptime(end_text, TIME_FORMAT)
    return (end - start).total_seconds() / 60.0


def make_label(prefix, number):
    """'D' and 4 -> 'D-004'."""
    return "%s-%03d" % (prefix, number)


def new_code(conn):
    """A random 8-character code like 'K7MP-29XQ' that no other ticket has.

    31 possible characters in 8 places is over 800 billion combinations,
    so guessing someone else's code is not realistic (and wrong guesses are
    limited anyway, see main.py).
    """
    while True:
        raw = "".join(secrets.choice(CODE_ALPHABET) for _ in range(8))
        code = raw[:4] + "-" + raw[4:]
        if conn.execute("SELECT 1 FROM tickets WHERE code = ?", (code,)).fetchone() is None:
            return code


def clean_code(text):
    """Accept 'k7mp29xq', 'K7MP 29XQ' or the full QR text 'QUEUEEASE:K7MP-29XQ'."""
    text = (text or "").strip().upper()
    if text.startswith("QUEUEEASE:"):
        text = text[len("QUEUEEASE:"):]
    raw = "".join(ch for ch in text if ch.isalnum())
    if len(raw) != 8:
        return None
    return raw[:4] + "-" + raw[4:]


def qr_text(code):
    """What goes inside the QR code. The prefix stops random QR codes being accepted."""
    return "QUEUEEASE:" + code


# --- counters: which are open, which serve what ---------------------------------

def open_counter_ids(conn):
    """Ids of counters that someone has opened and not yet closed."""
    rows = conn.execute(
        "SELECT DISTINCT cs.counter_id FROM counter_sessions cs "
        "JOIN counters c ON c.id = cs.counter_id "
        "WHERE cs.closed_at IS NULL AND c.active = 1").fetchall()
    return {r["counter_id"] for r in rows}


def counters_for_service(conn, service_id, only_open):
    """How many counters handle this service (optionally: only the open ones)."""
    rows = conn.execute(
        "SELECT c.id FROM counters c JOIN counter_services cs ON cs.counter_id = c.id "
        "WHERE cs.service_id = ? AND c.active = 1", (service_id,)).fetchall()
    ids = {r["id"] for r in rows}
    if only_open:
        ids &= open_counter_ids(conn)
    return len(ids)


# --- the wait-time guess ---------------------------------------------------------

def average_service_minutes(conn, service_id):
    """Average minutes per customer for a service, from SERVED tickets only.

    Returns (minutes, basis). basis is "measured" when we had enough real
    Served tickets, or "default" when we fell back to the admin's number.
    No-shows are left out on purpose: they were never served, so they would
    make staff look faster than they are.
    """
    rows = conn.execute(
        "SELECT service_start_at, served_at FROM tickets "
        "WHERE service_id = ? AND status = 'served' "
        "AND service_start_at IS NOT NULL AND served_at IS NOT NULL "
        "ORDER BY served_at DESC LIMIT ?",
        (service_id, config.AVERAGE_FROM_LAST)).fetchall()
    if len(rows) >= config.MIN_SERVED_FOR_AVERAGE:
        total = sum(minutes_between(r["service_start_at"], r["served_at"]) for r in rows)
        return total / len(rows), "measured"
    service = conn.execute("SELECT default_minutes FROM services WHERE id = ?",
                           (service_id,)).fetchone()
    return float(service["default_minutes"] if service else 5), "default"


def estimate_wait(conn, service_id, people_ahead):
    """The guess shown to customers:

        wait = (people ahead / counters open for this service) x average service time

    - people ahead also counts customers being served right now (see people_ahead_of)
    - if no counter is open yet, we pretend the usual counters will open,
      so customers still get a rough number instead of nothing
    Returns a dict: minutes (whole number, rounded up), basis, counters.
    """
    avg, basis = average_service_minutes(conn, service_id)
    counters = counters_for_service(conn, service_id, only_open=True)
    counters_open = counters > 0
    if not counters_open:
        counters = max(1, counters_for_service(conn, service_id, only_open=False))
    minutes = math.ceil(people_ahead / counters * avg) if people_ahead > 0 else 0
    return {"minutes": minutes, "basis": basis, "counters": counters,
            "counters_open": counters_open, "avg_service_min": round(avg, 1)}


def waiting_ahead_of(conn, ticket):
    """Waiting tickets of the same service, same day, issued before this one."""
    return conn.execute(
        "SELECT COUNT(*) FROM tickets WHERE service_id = ? AND ticket_date = ? "
        "AND status = 'waiting' AND id < ?",
        (ticket["service_id"], ticket["ticket_date"], ticket["id"])).fetchone()[0]


def people_ahead_of(conn, ticket):
    """Everyone still in front: waiting before us + being called/served now (same service, same day)."""
    being_served = conn.execute(
        "SELECT COUNT(*) FROM tickets WHERE service_id = ? AND ticket_date = ? "
        "AND status IN ('called', 'serving')",
        (ticket["service_id"], ticket["ticket_date"])).fetchone()[0]
    return waiting_ahead_of(conn, ticket) + being_served


# --- turning a ticket into something the app can show -------------------------

def _ticket_row(conn, where, args):
    return conn.execute(
        "SELECT t.*, s.name AS service_name, s.prefix AS prefix, c.name AS counter_name "
        "FROM tickets t JOIN services s ON s.id = t.service_id "
        "LEFT JOIN counters c ON c.id = t.counter_id WHERE " + where, args).fetchone()


def ticket_view(conn, row, now=None):
    """Everything a customer screen needs about one ticket (no secrets of others)."""
    view = {
        "id": row["id"], "label": row["label"], "code": row["code"], "qr": qr_text(row["code"]),
        "service_id": row["service_id"], "service_name": row["service_name"],
        "status": row["status"], "issued_at": row["issued_at"], "called_at": row["called_at"],
        "counter_name": row["counter_name"], "ticket_date": row["ticket_date"],
        "people_ahead": 0, "waiting_ahead": 0, "position": 0, "is_next": False,
        "wait_minutes": 0, "wait_basis": None,
    }
    # A waiting ticket from an earlier day is stale: the day is over.
    view["expired"] = row["status"] == "waiting" and row["ticket_date"] != today_text(now)
    if row["status"] == "waiting" and not view["expired"]:
        ahead = people_ahead_of(conn, row)
        waiting_ahead = waiting_ahead_of(conn, row)
        estimate = estimate_wait(conn, row["service_id"], ahead)
        view.update(people_ahead=ahead, waiting_ahead=waiting_ahead, position=waiting_ahead + 1,
                    is_next=waiting_ahead == 0, wait_minutes=estimate["minutes"],
                    wait_basis=estimate["basis"])
    return view


# --- Kiosk: issue a ticket ----------------------------------------------------------

def kiosk_services(conn, now=None):
    """Active services for the kiosk buttons, each with people waiting and a wait guess."""
    today = today_text(now)
    out = []
    for s in conn.execute("SELECT * FROM services WHERE active = 1 ORDER BY sort_order, id"):
        waiting = conn.execute(
            "SELECT COUNT(*) FROM tickets WHERE service_id = ? AND ticket_date = ? "
            "AND status IN ('waiting', 'called', 'serving')", (s["id"], today)).fetchone()[0]
        estimate = estimate_wait(conn, s["id"], waiting)
        out.append({"id": s["id"], "name": s["name"], "prefix": s["prefix"],
                    "description": s["description"], "waiting": waiting,
                    "wait_minutes": estimate["minutes"],
                    "counters_open": estimate["counters_open"]})
    return out


def issue_ticket(conn, service_id, now=None):
    """Create the next ticket for a service and return its view."""
    service = conn.execute("SELECT * FROM services WHERE id = ? AND active = 1",
                           (service_id,)).fetchone()
    if service is None:
        raise QueueError("That service is not available right now.", 404)
    when = now or datetime.now()
    today = today_text(when)
    # BEGIN IMMEDIATE locks the database for a moment, so two kiosks pressing
    # at the same time can never get the same number.
    conn.execute("BEGIN IMMEDIATE")
    try:
        last = conn.execute(
            "SELECT COALESCE(MAX(number), 0) FROM tickets WHERE service_id = ? AND ticket_date = ?",
            (service_id, today)).fetchone()[0]
        number = last + 1
        cur = conn.execute(
            "INSERT INTO tickets (service_id, ticket_date, number, label, code, issued_at) "
            "VALUES (?, ?, ?, ?, ?, ?)",
            (service_id, today, number, make_label(service["prefix"], number),
             new_code(conn), now_text(when)))
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    return ticket_view(conn, _ticket_row(conn, "t.id = ?", (cur.lastrowid,)), when)


# --- Customer: look up and link a ticket -----------------------------------------------

def find_by_code(conn, code_text):
    """The ticket row for a code, or None."""
    code = clean_code(code_text)
    if code is None:
        return None
    return _ticket_row(conn, "t.code = ?", (code,))


def active_ticket_for_installation(conn, installation_id, now=None):
    """The unfinished ticket (today) already linked to this phone, or None."""
    return _ticket_row(
        conn, "t.installation_id = ? AND t.status IN ('waiting','called','serving') "
              "AND t.ticket_date = ? ORDER BY t.id DESC",
        (installation_id, today_text(now)))


def link_ticket(conn, code_text, installation_id, now=None):
    """Tie a ticket to one phone. Rule: ONE active ticket per app installation."""
    installation_id = (installation_id or "").strip()
    if len(installation_id) < 8:
        raise QueueError("This phone has no app ID yet. Please reopen the app.")
    row = find_by_code(conn, code_text)
    if row is None:
        raise QueueError("We couldn't find a ticket with that code. Check it and try again.", 404)
    if row["installation_id"] == installation_id:
        return ticket_view(conn, row, now)  # already linked to this phone: fine
    if row["status"] not in ACTIVE_STATUSES or row["ticket_date"] != today_text(now):
        raise QueueError("That ticket is already finished, so it can't be followed.", 409)
    if row["installation_id"]:
        raise QueueError("That ticket is already being followed on another phone.", 409)
    current = active_ticket_for_installation(conn, installation_id, now)
    if current is not None:
        raise QueueError("You're already following ticket %s. You can add another one once it "
                         "is finished." % current["label"], 409)
    conn.execute("UPDATE tickets SET installation_id = ?, linked_at = ? WHERE id = ?",
                 (installation_id, now_text(now), row["id"]))
    conn.commit()
    return ticket_view(conn, _ticket_row(conn, "t.id = ?", (row["id"],)), now)


def unlink_ticket(conn, code_text, installation_id):
    """The customer removes the ticket from their phone (the ticket itself stays in the queue)."""
    row = find_by_code(conn, code_text)
    if row is None or row["installation_id"] != installation_id:
        raise QueueError("That ticket isn't linked to this phone.", 404)
    conn.execute("UPDATE tickets SET installation_id = NULL, linked_at = NULL WHERE id = ?",
                 (row["id"],))
    conn.commit()


# --- Staff: open/close a counter ---------------------------------------------------

def get_counter(conn, counter_id):
    row = conn.execute("SELECT * FROM counters WHERE id = ? AND active = 1",
                       (counter_id,)).fetchone()
    if row is None:
        raise QueueError("That counter doesn't exist or is switched off.", 404)
    return row


def open_session(conn, counter_id):
    return conn.execute(
        "SELECT cs.*, u.full_name, u.username FROM counter_sessions cs "
        "JOIN users u ON u.id = cs.user_id WHERE cs.counter_id = ? AND cs.closed_at IS NULL "
        "ORDER BY cs.id DESC", (counter_id,)).fetchone()


def open_counter(conn, counter_id, user_id, now=None):
    """Staff sits down at a counter. Recorded so we know how many counters were really open."""
    get_counter(conn, counter_id)
    session = open_session(conn, counter_id)
    if session is not None:
        if session["user_id"] == user_id:
            return  # already open by me
        raise QueueError("%s is already open by %s." % (get_counter(conn, counter_id)["name"],
                                                        session["full_name"] or session["username"]), 409)
    conn.execute("INSERT INTO counter_sessions (counter_id, user_id, opened_at) VALUES (?, ?, ?)",
                 (counter_id, user_id, now_text(now)))
    conn.commit()


def close_counter(conn, counter_id, now=None):
    """Staff leaves the counter. Not allowed while a customer is still at it."""
    if current_ticket(conn, counter_id) is not None:
        raise QueueError("Please finish the current customer (Served or No-show) before closing.", 409)
    conn.execute("UPDATE counter_sessions SET closed_at = ? WHERE counter_id = ? AND closed_at IS NULL",
                 (now_text(now), counter_id))
    conn.commit()


def require_open_by(conn, counter_id, user):
    """Only the person who opened a counter (or an admin) may work it."""
    session = open_session(conn, counter_id)
    if session is None:
        raise QueueError("Open this counter first.", 409)
    if session["user_id"] != user["id"] and user["role"] != "admin":
        raise QueueError("This counter is open by someone else.", 409)


# --- Staff: work the queue ----------------------------------------------------------

def current_ticket(conn, counter_id):
    """The ticket this counter is dealing with now (called or serving), or None."""
    return _ticket_row(conn, "t.counter_id = ? AND t.status IN ('called', 'serving') "
                             "ORDER BY t.id DESC", (counter_id,))


def waiting_for_counter(conn, counter_id, now=None, limit=None):
    """Today's waiting tickets this counter is allowed to take, oldest first."""
    sql = ("SELECT t.*, s.name AS service_name FROM tickets t "
           "JOIN services s ON s.id = t.service_id "
           "JOIN counter_services cs ON cs.service_id = t.service_id AND cs.counter_id = ? "
           "WHERE t.status = 'waiting' AND t.ticket_date = ? ORDER BY t.issued_at, t.id")
    args = [counter_id, today_text(now)]
    if limit:
        sql += " LIMIT ?"
        args.append(limit)
    return conn.execute(sql, args).fetchall()


def log_call(conn, ticket_id, counter_id, kind, now=None):
    conn.execute("INSERT INTO call_events (ticket_id, counter_id, kind, at) VALUES (?, ?, ?, ?)",
                 (ticket_id, counter_id, kind, now_text(now)))


def call_next(conn, counter_id, now=None):
    """Give this counter the oldest waiting ticket it is allowed to serve."""
    get_counter(conn, counter_id)
    if current_ticket(conn, counter_id) is not None:
        raise QueueError("Finish the current customer first (Served or No-show).", 409)
    conn.execute("BEGIN IMMEDIATE")  # stop two counters grabbing the same ticket
    try:
        nxt = waiting_for_counter(conn, counter_id, now, limit=1)
        if not nxt:
            conn.rollback()
            raise QueueError("Nobody is waiting for this counter right now. Enjoy the breather!", 404)
        ticket = nxt[0]
        conn.execute("UPDATE tickets SET status = 'called', called_at = ?, counter_id = ? WHERE id = ?",
                     (now_text(now), counter_id, ticket["id"]))
        log_call(conn, ticket["id"], counter_id, "call", now)
        conn.commit()
    except QueueError:
        raise
    except Exception:
        conn.rollback()
        raise
    return _ticket_row(conn, "t.id = ?", (ticket["id"],))


def recall(conn, counter_id, now=None):
    """Call the same customer again. called_at keeps the FIRST call time (fair waiting time)."""
    ticket = current_ticket(conn, counter_id)
    if ticket is None or ticket["status"] != "called":
        raise QueueError("There is no called customer to recall.", 409)
    log_call(conn, ticket["id"], counter_id, "recall", now)
    conn.commit()
    return ticket


def start_service(conn, counter_id, now=None):
    """The customer has arrived at the counter: service time starts now."""
    ticket = current_ticket(conn, counter_id)
    if ticket is None or ticket["status"] != "called":
        raise QueueError("Call a customer first.", 409)
    conn.execute("UPDATE tickets SET status = 'serving', service_start_at = ? WHERE id = ?",
                 (now_text(now), ticket["id"]))
    conn.commit()
    return _ticket_row(conn, "t.id = ?", (ticket["id"],))


def mark_served(conn, counter_id, now=None):
    """Service finished. Only tickets that really started service can be Served."""
    ticket = current_ticket(conn, counter_id)
    if ticket is None or ticket["status"] != "serving":
        raise QueueError("Press Start service when the customer arrives, then Served.", 409)
    conn.execute("UPDATE tickets SET status = 'served', served_at = ? WHERE id = ?",
                 (now_text(now), ticket["id"]))
    conn.commit()
    return _ticket_row(conn, "t.id = ?", (ticket["id"],))


def mark_no_show(conn, counter_id, now=None):
    """The called customer never came. Saved with its OWN time, never counted as served."""
    ticket = current_ticket(conn, counter_id)
    if ticket is None or ticket["status"] != "called":
        raise QueueError("Only a called customer who hasn't started service can be a no-show.", 409)
    conn.execute("UPDATE tickets SET status = 'no_show', no_show_at = ? WHERE id = ?",
                 (now_text(now), ticket["id"]))
    conn.commit()
    return _ticket_row(conn, "t.id = ?", (ticket["id"],))


def counter_state(conn, counter_id, now=None):
    """Everything the Staff screen needs in one go."""
    counter = get_counter(conn, counter_id)
    session = open_session(conn, counter_id)
    cur = current_ticket(conn, counter_id)
    waiting = waiting_for_counter(conn, counter_id, now)
    services = conn.execute(
        "SELECT s.name FROM services s JOIN counter_services cs ON cs.service_id = s.id "
        "WHERE cs.counter_id = ? ORDER BY s.sort_order", (counter_id,)).fetchall()
    served_today = conn.execute(
        "SELECT COUNT(*) FROM tickets WHERE counter_id = ? AND status = 'served' AND ticket_date = ?",
        (counter_id, today_text(now))).fetchone()[0]
    return {
        "id": counter["id"], "name": counter["name"],
        "services": [s["name"] for s in services],
        "open": session is not None,
        "opened_by": (session["full_name"] or session["username"]) if session else None,
        "current": None if cur is None else {
            "label": cur["label"], "service_name": cur["service_name"], "status": cur["status"],
            "called_at": cur["called_at"], "service_start_at": cur["service_start_at"]},
        "waiting_count": len(waiting),
        "next_labels": [w["label"] for w in waiting[:5]],
        "served_today": served_today,
    }


def staff_counters(conn):
    """All active counters with whether they're open and by whom (for the Staff picker)."""
    out = []
    for c in conn.execute("SELECT * FROM counters WHERE active = 1 ORDER BY sort_order, id"):
        session = open_session(conn, c["id"])
        services = conn.execute(
            "SELECT s.name FROM services s JOIN counter_services cs ON cs.service_id = s.id "
            "WHERE cs.counter_id = ? ORDER BY s.sort_order", (c["id"],)).fetchall()
        out.append({"id": c["id"], "name": c["name"], "services": [s["name"] for s in services],
                    "open": session is not None,
                    "opened_by": (session["full_name"] or session["username"]) if session else None,
                    "opened_by_user_id": session["user_id"] if session else None})
    return out


# --- Display screen -------------------------------------------------------------------

def display_state(conn, now=None):
    """What the big screen shows: each open counter's number, plus who is next."""
    today = today_text(now)
    open_ids = open_counter_ids(conn)
    counters = []
    for c in conn.execute("SELECT * FROM counters WHERE active = 1 ORDER BY sort_order, id"):
        if c["id"] not in open_ids:
            continue
        cur = current_ticket(conn, c["id"])
        counters.append({"name": c["name"],
                         "label": cur["label"] if cur else None,
                         "status": cur["status"] if cur else None})
    upcoming = conn.execute(
        "SELECT t.label, s.name AS service_name FROM tickets t "
        "JOIN services s ON s.id = t.service_id "
        "WHERE t.status = 'waiting' AND t.ticket_date = ? ORDER BY t.issued_at, t.id LIMIT 8",
        (today,)).fetchall()
    last = conn.execute(
        "SELECT e.id, e.kind, t.label, c.name AS counter_name FROM call_events e "
        "JOIN tickets t ON t.id = e.ticket_id JOIN counters c ON c.id = e.counter_id "
        "WHERE substr(e.at, 1, 10) = ? ORDER BY e.id DESC LIMIT 1", (today,)).fetchone()
    from .database import get_setting
    return {
        "org_name": get_setting(conn, "org_name", "QueueEase"),
        "counters": counters,
        "next": [{"label": u["label"], "service_name": u["service_name"]} for u in upcoming],
        "last_call": None if last is None else {
            "id": last["id"], "kind": last["kind"], "label": last["label"],
            "counter_name": last["counter_name"]},
        "now": now_text(now),
    }
