"""
reports.py - the simple numbers the admin sees.

For a range of days we count, per day and per service:
  issued            tickets printed... well, shown on the kiosk
  served            tickets marked Served
  no_shows          tickets marked No-show
  avg_wait_min      average of (called_at - issued_at) for tickets that were called
  avg_service_min   average of (served_at - service_start_at) for SERVED tickets only
  service_rate_per_hour  (per service) 60 / avg_service_min, the "mu" used in the
                    queueing chapter of the project. Only Served tickets count.

Waiting times include no-shows (they did wait before being called), but
service times never do (they were never served).
"""

from .queue_logic import minutes_between


def _avg(values):
    return round(sum(values) / len(values), 1) if values else None


def summarise(tickets):
    waits = [minutes_between(t["issued_at"], t["called_at"]) for t in tickets if t["called_at"]]
    services = [minutes_between(t["service_start_at"], t["served_at"]) for t in tickets
                if t["status"] == "served" and t["service_start_at"] and t["served_at"]]
    return {
        "issued": len(tickets),
        "served": sum(1 for t in tickets if t["status"] == "served"),
        "no_shows": sum(1 for t in tickets if t["status"] == "no_show"),
        "still_waiting": sum(1 for t in tickets if t["status"] in ("waiting", "called", "serving")),
        "avg_wait_min": _avg(waits),
        "avg_service_min": _avg(services),
    }


def build_report(conn, date_from, date_to):
    tickets = conn.execute(
        "SELECT t.*, s.name AS service_name FROM tickets t JOIN services s ON s.id = t.service_id "
        "WHERE t.ticket_date >= ? AND t.ticket_date <= ? ORDER BY t.id",
        (date_from, date_to)).fetchall()

    by_day, by_service = {}, {}
    for t in tickets:
        by_day.setdefault(t["ticket_date"], []).append(t)
        by_service.setdefault(t["service_name"], []).append(t)

    services = []
    for name, items in sorted(by_service.items()):
        row = dict(service=name, **summarise(items))
        avg = row["avg_service_min"]
        row["service_rate_per_hour"] = round(60 / avg, 2) if avg else None
        services.append(row)

    return {
        "date_from": date_from,
        "date_to": date_to,
        "totals": summarise(tickets),
        "days": [dict(date=d, **summarise(items)) for d, items in sorted(by_day.items())],
        "services": services,
    }
