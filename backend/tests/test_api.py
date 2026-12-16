"""Tests for main.py: the real web addresses, logins, roles and a whole customer journey."""

from app import auth, database
from tests.conftest import login


def test_health_and_kiosk_services(client):
    assert client.get("/api/health").json()["ok"] is True
    data = client.get("/api/kiosk/services").json()
    assert data["org_name"] == "QueueEase Bank"
    assert [s["prefix"] for s in data["services"]] == ["D", "W", "A", "C"]


def test_passwords_are_hashed_in_the_database(db_path):
    conn = database.connect(db_path)
    row = conn.execute("SELECT password_hash FROM users WHERE username = 'admin'").fetchone()
    conn.close()
    assert "admin123" not in row["password_hash"]
    assert row["password_hash"].startswith("pbkdf2$")
    assert auth.check_password("admin123", row["password_hash"])
    assert not auth.check_password("wrong", row["password_hash"])


def test_login_tokens_and_roles(client):
    assert client.post("/api/auth/login", json={"username": "admin", "password": "nope"}).status_code == 401
    assert client.get("/api/staff/counters").status_code == 401                  # no token
    assert client.get("/api/staff/counters", headers={"Authorization": "Bearer junk"}).status_code == 401
    staff = login(client)
    assert client.get("/api/staff/counters", headers=staff).status_code == 200
    assert client.get("/api/admin/services", headers=staff).status_code == 403   # staff isn't admin
    admin = login(client, "admin", "admin123")
    assert client.get("/api/admin/services", headers=admin).status_code == 200
    assert client.get("/api/staff/counters", headers=admin).status_code == 200   # admin can do staff work
    client.post("/api/auth/logout", headers=staff)
    assert client.get("/api/staff/counters", headers=staff).status_code == 401   # token is gone


def test_full_customer_journey(client):
    services = client.get("/api/kiosk/services").json()["services"]
    deposit = next(s for s in services if s["prefix"] == "D")

    # Kiosk issues two tickets
    first = client.post("/api/kiosk/tickets", json={"service_id": deposit["id"]}).json()
    mine = client.post("/api/kiosk/tickets", json={"service_id": deposit["id"]}).json()
    assert mine["label"] == "D-002" and mine["people_ahead"] == 1 and mine["wait_minutes"] > 0

    # Customer links ticket by the QR text
    phone = "install-1234-abcd"
    linked = client.post("/api/tickets/link", json={"code": mine["qr"], "installation_id": phone})
    assert linked.status_code == 200 and linked.json()["position"] == 2
    # Same phone can't take a second active ticket
    other = client.post("/api/kiosk/tickets", json={"service_id": deposit["id"]}).json()
    clash = client.post("/api/tickets/link", json={"code": other["code"], "installation_id": phone})
    assert clash.status_code == 409 and "already following" in clash.json()["detail"]

    # Staff opens Counter 1 and calls the first person
    staff = login(client)
    counter = next(c for c in client.get("/api/staff/counters", headers=staff).json() if c["name"] == "Counter 1")
    base = "/api/staff/counters/%d/" % counter["id"]
    assert client.post(base + "call-next", headers=staff).status_code == 409    # not opened yet
    assert client.post(base + "open", headers=staff).json()["open"] is True
    state = client.post(base + "call-next", headers=staff).json()
    assert state["current"]["label"] == first["label"]

    # Now my ticket is next in line
    view = client.get("/api/tickets/" + mine["code"], params={"installation_id": phone}).json()
    assert view["is_next"] is True and view["status"] == "waiting"

    # Display shows Counter 1 with D-001, and D-002 next
    disp = client.get("/api/display").json()
    assert {"name": "Counter 1", "label": "D-001", "status": "called"} in disp["counters"]
    assert disp["next"][0]["label"] == "D-002"
    assert disp["last_call"]["label"] == "D-001"

    # First customer: start + served. Then call me.
    client.post(base + "start", headers=staff)
    assert client.post(base + "served", headers=staff).json()["current"] is None
    state = client.post(base + "call-next", headers=staff).json()
    assert state["current"]["label"] == "D-002"
    view = client.get("/api/tickets/" + mine["code"]).json()
    assert view["status"] == "called" and view["counter_name"] == "Counter 1"

    # Recall, then no-show
    assert client.post(base + "recall", headers=staff).status_code == 200
    assert client.post(base + "no-show", headers=staff).status_code == 200
    assert client.get("/api/tickets/" + mine["code"]).json()["status"] == "no_show"

    # Admin report for today
    admin = login(client, "admin", "admin123")
    report = client.get("/api/admin/reports", headers=admin).json()
    assert report["totals"]["served"] == 1 and report["totals"]["no_shows"] == 1
    assert report["totals"]["issued"] == 3


def test_wrong_codes_are_limited(client):
    for _ in range(8):
        assert client.get("/api/tickets/AAAA-AAAA", params={"installation_id": "guesser-0001"}).status_code == 404
    assert client.get("/api/tickets/AAAA-AAAA", params={"installation_id": "guesser-0001"}).status_code == 429


def test_only_opener_can_work_counter(client):
    admin = login(client, "admin", "admin123")
    client.post("/api/admin/users", headers=admin,
                json={"username": "staff2", "password": "secret22", "full_name": "Staff Two"})
    s1 = login(client)
    s2 = login(client, "staff2", "secret22")
    cid = client.get("/api/staff/counters", headers=s1).json()[0]["id"]
    client.post("/api/staff/counters/%d/open" % cid, headers=s1)
    assert client.post("/api/staff/counters/%d/open" % cid, headers=s2).status_code == 409
    assert client.post("/api/staff/counters/%d/call-next" % cid, headers=s2).status_code == 409


def test_admin_manages_services_counters_users(client):
    admin = login(client, "admin", "admin123")
    svc = client.post("/api/admin/services", headers=admin,
                      json={"name": "Loans", "prefix": "l", "default_minutes": 12}).json()
    assert svc["prefix"] == "L"
    dup = client.post("/api/admin/services", headers=admin, json={"name": "X", "prefix": "L"})
    assert dup.status_code == 409
    counter = client.post("/api/admin/counters", headers=admin,
                          json={"name": "Counter 4", "service_ids": [svc["id"]]}).json()
    assert counter["service_ids"] == [svc["id"]]
    # Hide the service: it disappears from the kiosk but stays in the admin list
    client.put("/api/admin/services/%d" % svc["id"], headers=admin,
               json={"name": "Loans", "prefix": "L", "default_minutes": 12, "active": False})
    assert "L" not in [s["prefix"] for s in client.get("/api/kiosk/services").json()["services"]]
    # New staff account can log in; password reset logs them out
    user = client.post("/api/admin/users", headers=admin,
                       json={"username": "amaka", "password": "queue123", "full_name": "Amaka"}).json()
    tok = login(client, "amaka", "queue123")
    client.put("/api/admin/users/%d" % user["id"], headers=admin,
               json={"full_name": "Amaka", "role": "staff", "password": "newpass1"})
    assert client.get("/api/auth/me", headers=tok).status_code == 401
    login(client, "amaka", "newpass1")
    # Org name
    assert client.put("/api/admin/settings", headers=admin, json={"org_name": "Elizade Bursary"}).json()["org_name"] == "Elizade Bursary"


def test_backup_endpoint_makes_a_copy(client, tmp_path):
    admin = login(client, "admin", "admin123")
    r = client.post("/api/admin/backup", headers=admin).json()
    copy = tmp_path / "backups" / r["file"]
    assert copy.exists()
    conn = database.connect(copy)
    assert conn.execute("SELECT COUNT(*) FROM services").fetchone()[0] == 4
    conn.close()
