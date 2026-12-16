"""Tests for reports.py: served per day, average wait, average service time, no-shows."""

from datetime import datetime, timedelta

from app import queue_logic as q
from app import reports

T0 = datetime(2026, 12, 15, 9, 0, 0)


def at(minutes):
    return T0 + timedelta(minutes=minutes)


def ids(conn):
    d = conn.execute("SELECT id FROM services WHERE prefix = 'D'").fetchone()["id"]
    c1 = conn.execute("SELECT id FROM counters WHERE name = 'Counter 1'").fetchone()["id"]
    uid = conn.execute("SELECT id FROM users WHERE username = 'staff1'").fetchone()["id"]
    conn.execute("INSERT INTO counter_sessions (counter_id, user_id, opened_at) VALUES (?, ?, ?)",
                 (c1, uid, q.now_text(T0)))
    conn.commit()
    return d, c1


def test_report_numbers(conn):
    d, c1 = ids(conn)
    # Ticket 1: issued 9:00, called 9:10 (waited 10), served 9:10 -> 9:16 (6 min)
    q.issue_ticket(conn, d, now=at(0))
    # Ticket 2: issued 9:02, called 9:16 (waited 14), no-show at 9:20
    q.issue_ticket(conn, d, now=at(2))
    # Ticket 3: issued 9:04, called 9:20 (waited 16), served 9:21 -> 9:25 (4 min)
    q.issue_ticket(conn, d, now=at(4))
    # Ticket 4: issued 9:30, never called (still waiting)
    q.issue_ticket(conn, d, now=at(30))

    q.call_next(conn, c1, now=at(10)); q.start_service(conn, c1, now=at(10)); q.mark_served(conn, c1, now=at(16))
    q.call_next(conn, c1, now=at(16)); q.mark_no_show(conn, c1, now=at(20))
    q.call_next(conn, c1, now=at(20)); q.start_service(conn, c1, now=at(21)); q.mark_served(conn, c1, now=at(25))

    r = reports.build_report(conn, "2026-12-15", "2026-12-15")
    t = r["totals"]
    assert t["issued"] == 4 and t["served"] == 2 and t["no_shows"] == 1 and t["still_waiting"] == 1
    assert t["avg_wait_min"] == round((10 + 14 + 16) / 3, 1)        # 13.3, no-show waited too
    assert t["avg_service_min"] == 5.0                              # (6 + 4) / 2, served only
    assert r["days"] == [dict(date="2026-12-15", **t)]
    svc = r["services"][0]
    assert svc["service"] == "Cash Deposit" and svc["service_rate_per_hour"] == 12.0   # 60 / 5


def test_report_splits_days_and_respects_range(conn):
    d, c1 = ids(conn)
    q.issue_ticket(conn, d, now=at(0))
    q.issue_ticket(conn, d, now=at(24 * 60))      # next day
    q.issue_ticket(conn, d, now=at(48 * 60))      # day after (outside the range below)
    r = reports.build_report(conn, "2026-12-15", "2026-12-16")
    assert [day["date"] for day in r["days"]] == ["2026-12-15", "2026-12-16"]
    assert r["totals"]["issued"] == 2


def test_empty_report_has_no_averages(conn):
    r = reports.build_report(conn, "2020-01-01", "2020-01-02")
    assert r["totals"]["issued"] == 0 and r["totals"]["avg_wait_min"] is None and r["days"] == []
