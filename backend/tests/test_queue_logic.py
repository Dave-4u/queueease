"""Tests for queue_logic.py: tickets, staff actions, the wait guess and linking."""

from datetime import datetime, timedelta

import pytest

from app import queue_logic as q
from app.queue_logic import QueueError

T0 = datetime(2026, 12, 16, 9, 0, 0)   # a fixed "now" so the tests always give the same answer


def at(minutes):
    return T0 + timedelta(minutes=minutes)


def service_id(conn, prefix):
    return conn.execute("SELECT id FROM services WHERE prefix = ?", (prefix,)).fetchone()["id"]


def open_counter(conn, name, now=T0):
    cid = conn.execute("SELECT id FROM counters WHERE name = ?", (name,)).fetchone()["id"]
    user_id = conn.execute("SELECT id FROM users WHERE username = 'staff1'").fetchone()["id"]
    conn.execute("UPDATE counter_sessions SET closed_at = ? WHERE counter_id = ? AND closed_at IS NULL",
                 (q.now_text(now), cid))
    conn.execute("INSERT INTO counter_sessions (counter_id, user_id, opened_at) VALUES (?, ?, ?)",
                 (cid, user_id, q.now_text(now)))
    conn.commit()
    return cid


# --- issuing tickets -----------------------------------------------------------------------

def test_tickets_count_up_per_service_and_have_unique_codes(conn):
    d = service_id(conn, "D")
    w = service_id(conn, "W")
    t1 = q.issue_ticket(conn, d, now=at(0))
    t2 = q.issue_ticket(conn, d, now=at(1))
    t3 = q.issue_ticket(conn, w, now=at(2))
    assert [t1["label"], t2["label"], t3["label"]] == ["D-001", "D-002", "W-001"]
    codes = {t1["code"], t2["code"], t3["code"]}
    assert len(codes) == 3
    for code in codes:
        assert len(code) == 9 and code[4] == "-"
    assert t1["qr"] == "QUEUEEASE:" + t1["code"]


def test_numbers_restart_the_next_day(conn):
    d = service_id(conn, "D")
    q.issue_ticket(conn, d, now=at(0))
    tomorrow = q.issue_ticket(conn, d, now=at(24 * 60))
    assert tomorrow["label"] == "D-001"


def test_hidden_service_cannot_issue(conn):
    d = service_id(conn, "D")
    conn.execute("UPDATE services SET active = 0 WHERE id = ?", (d,))
    with pytest.raises(QueueError):
        q.issue_ticket(conn, d, now=at(0))


def test_code_cleaning_accepts_qr_and_typed_forms():
    assert q.clean_code("QUEUEEASE:K7MP-29XQ") == "K7MP-29XQ"
    assert q.clean_code(" k7mp 29xq ") == "K7MP-29XQ"
    assert q.clean_code("short") is None


# --- staff actions ---------------------------------------------------------------------

def test_call_next_takes_oldest_ticket_the_counter_may_serve(conn):
    c3 = open_counter(conn, "Counter 3")      # Counter 3 serves A and C only
    q.issue_ticket(conn, service_id(conn, "D"), now=at(0))
    a1 = q.issue_ticket(conn, service_id(conn, "A"), now=at(1))
    called = q.call_next(conn, c3, now=at(2))
    assert called["label"] == a1["label"]
    assert called["status"] == "called" and called["called_at"] == q.now_text(at(2))


def test_cannot_call_next_while_busy_or_when_nobody_waits(conn):
    c1 = open_counter(conn, "Counter 1")
    with pytest.raises(QueueError) as nobody:
        q.call_next(conn, c1, now=at(0))
    assert nobody.value.status == 404
    q.issue_ticket(conn, service_id(conn, "D"), now=at(0))
    q.issue_ticket(conn, service_id(conn, "D"), now=at(0))
    q.call_next(conn, c1, now=at(1))
    with pytest.raises(QueueError):
        q.call_next(conn, c1, now=at(2))


def test_served_flow_records_start_and_end_times(conn):
    c1 = open_counter(conn, "Counter 1")
    t = q.issue_ticket(conn, service_id(conn, "D"), now=at(0))
    q.call_next(conn, c1, now=at(5))
    with pytest.raises(QueueError):          # can't be Served before service starts
        q.mark_served(conn, c1, now=at(6))
    q.start_service(conn, c1, now=at(6))
    q.mark_served(conn, c1, now=at(10))
    row = conn.execute("SELECT * FROM tickets WHERE id = ?", (t["id"],)).fetchone()
    assert row["status"] == "served"
    assert row["service_start_at"] == q.now_text(at(6))
    assert row["served_at"] == q.now_text(at(10))
    assert row["no_show_at"] is None


def test_no_show_gets_its_own_timestamp_and_no_service_times(conn):
    c1 = open_counter(conn, "Counter 1")
    t = q.issue_ticket(conn, service_id(conn, "D"), now=at(0))
    q.call_next(conn, c1, now=at(3))
    q.mark_no_show(conn, c1, now=at(8))
    row = conn.execute("SELECT * FROM tickets WHERE id = ?", (t["id"],)).fetchone()
    assert row["status"] == "no_show"
    assert row["no_show_at"] == q.now_text(at(8))
    assert row["served_at"] is None and row["service_start_at"] is None


def test_no_show_not_allowed_once_service_started(conn):
    c1 = open_counter(conn, "Counter 1")
    q.issue_ticket(conn, service_id(conn, "D"), now=at(0))
    q.call_next(conn, c1, now=at(1))
    q.start_service(conn, c1, now=at(2))
    with pytest.raises(QueueError):
        q.mark_no_show(conn, c1, now=at(3))


def test_recall_keeps_first_call_time_and_logs_event(conn):
    c1 = open_counter(conn, "Counter 1")
    t = q.issue_ticket(conn, service_id(conn, "D"), now=at(0))
    q.call_next(conn, c1, now=at(2))
    q.recall(conn, c1, now=at(4))
    row = conn.execute("SELECT called_at FROM tickets WHERE id = ?", (t["id"],)).fetchone()
    assert row["called_at"] == q.now_text(at(2))
    kinds = [r["kind"] for r in conn.execute("SELECT kind FROM call_events ORDER BY id")]
    assert kinds == ["call", "recall"]


def test_closing_counter_blocked_while_serving(conn):
    c1 = open_counter(conn, "Counter 1")
    q.issue_ticket(conn, service_id(conn, "D"), now=at(0))
    q.call_next(conn, c1, now=at(1))
    with pytest.raises(QueueError):
        q.close_counter(conn, c1, now=at(2))


# --- the wait guess ------------------------------------------------------------------------

def serve_one(conn, counter_id, start_min, minutes, prefix="D"):
    """Issue, call, start and serve a ticket that takes 'minutes' to serve."""
    q.issue_ticket(conn, service_id(conn, prefix), now=at(start_min))
    q.call_next(conn, counter_id, now=at(start_min))
    q.start_service(conn, counter_id, now=at(start_min))
    q.mark_served(conn, counter_id, now=at(start_min + minutes))


def test_wait_uses_default_minutes_when_no_served_data(conn):
    d = service_id(conn, "D")   # default 4 minutes, handled by Counter 1 and Counter 2
    # Nobody open yet: we assume the 2 usual counters -> 3 people x 4 min / 2 = 6
    est = q.estimate_wait(conn, d, 3)
    assert est["basis"] == "default" and est["minutes"] == 6 and est["counters_open"] is False
    # Only one counter actually open -> 3 x 4 / 1 = 12
    open_counter(conn, "Counter 1")
    est = q.estimate_wait(conn, d, 3)
    assert est["minutes"] == 12 and est["counters"] == 1


def test_wait_uses_measured_average_from_served_only(conn):
    c1 = open_counter(conn, "Counter 1")
    for i, minutes in enumerate([10, 10, 10]):
        serve_one(conn, c1, start_min=i * 20, minutes=minutes)
    # A no-show must NOT drag the average down
    q.issue_ticket(conn, service_id(conn, "D"), now=at(100))
    q.call_next(conn, c1, now=at(100))
    q.mark_no_show(conn, c1, now=at(101))
    avg, basis = q.average_service_minutes(conn, service_id(conn, "D"))
    assert basis == "measured" and avg == pytest.approx(10.0)
    est = q.estimate_wait(conn, service_id(conn, "D"), 2)    # 2 x 10 / 1 open counter
    assert est["minutes"] == 20
    open_counter(conn, "Counter 2")
    assert q.estimate_wait(conn, service_id(conn, "D"), 2)["minutes"] == 10  # two counters share it


def test_people_ahead_counts_waiting_and_being_served(conn):
    c1 = open_counter(conn, "Counter 1", now=datetime.now())
    d = service_id(conn, "D")
    q.issue_ticket(conn, d)
    q.issue_ticket(conn, d)
    mine = q.issue_ticket(conn, d)
    assert mine["people_ahead"] == 2 and mine["position"] == 3
    q.call_next(conn, c1)           # first person now at the counter
    row = q.find_by_code(conn, mine["code"])
    view = q.ticket_view(conn, row)
    assert view["people_ahead"] == 2       # 1 waiting + 1 being served
    assert view["waiting_ahead"] == 1 and view["is_next"] is False


# --- linking a ticket to a phone ------------------------------------------------------------

def test_one_active_ticket_per_installation(conn):
    d = service_id(conn, "D")
    t1 = q.issue_ticket(conn, d)
    t2 = q.issue_ticket(conn, d)
    q.link_ticket(conn, t1["code"], "phone-aaaa-1111")
    with pytest.raises(QueueError) as clash:
        q.link_ticket(conn, t2["code"], "phone-aaaa-1111")
    assert clash.value.status == 409
    # same ticket on another phone is refused too
    with pytest.raises(QueueError):
        q.link_ticket(conn, t1["code"], "phone-bbbb-2222")
    # linking the same ticket again on the same phone is fine
    assert q.link_ticket(conn, t1["code"], "phone-aaaa-1111")["label"] == t1["label"]


def test_can_link_new_ticket_after_first_is_finished(conn):
    c1 = open_counter(conn, "Counter 1", now=datetime.now())
    d = service_id(conn, "D")
    t1 = q.issue_ticket(conn, d)
    q.link_ticket(conn, t1["code"], "phone-aaaa-1111")
    q.call_next(conn, c1)
    q.mark_no_show(conn, c1)
    t2 = q.issue_ticket(conn, d)
    assert q.link_ticket(conn, t2["code"], "phone-aaaa-1111")["label"] == t2["label"]
    with pytest.raises(QueueError):       # a finished ticket can't be linked
        q.link_ticket(conn, t1["code"], "phone-cccc-3333")


def test_wrong_code_is_not_found(conn):
    with pytest.raises(QueueError) as err:
        q.link_ticket(conn, "ZZZZ-ZZZZ", "phone-aaaa-1111")
    assert err.value.status == 404
