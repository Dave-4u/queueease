"""
main.py - the web addresses (the "API") the Android app talks to.

Each function below is one address, e.g. POST /api/kiosk/tickets.
They are thin: they check who is asking, then hand the real work to
queue_logic.py, admin_logic.py or reports.py.

Who may call what:
  anyone          /api/health, /api/kiosk/..., /api/tickets/..., /api/display
  staff or admin  /api/staff/...   (needs a login token)
  admin only      /api/admin/...   (needs an admin login token)

The token travels in a header:  Authorization: Bearer <token>
"""

import time
from collections import defaultdict, deque
from contextlib import asynccontextmanager
from datetime import date, datetime, timedelta
from typing import List, Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel

from . import admin_logic, auth, backup, config, database, queue_logic, reports
from .queue_logic import QueueError

VERSION = "1.0.0"


# --- the shapes of data the app sends us --------------------------------------------------

class IssueIn(BaseModel):
    service_id: int


class LinkIn(BaseModel):
    code: str
    installation_id: str


class LoginIn(BaseModel):
    username: str
    password: str


class ServiceIn(BaseModel):
    name: str
    prefix: str
    description: str = ""
    default_minutes: int = 5
    active: bool = True


class CounterIn(BaseModel):
    name: str
    service_ids: List[int]
    active: bool = True


class UserIn(BaseModel):
    username: str = ""
    full_name: str = ""
    role: str = "staff"
    password: str = ""
    active: bool = True


class SettingsIn(BaseModel):
    org_name: str


# --- guessing protection for ticket codes -------------------------------------------------
# We remember the times of wrong codes per phone (or per network address if the
# phone didn't say who it is). Too many in a short time = "please wait".

_failed = defaultdict(deque)


def _who(request, installation_id):
    if installation_id:
        return "inst:" + installation_id
    forwarded = request.headers.get("cf-connecting-ip") or request.headers.get("x-forwarded-for", "")
    return "ip:" + (forwarded.split(",")[0].strip() or (request.client.host if request.client else "?"))


def _too_many_failures(key):
    window = config.LOOKUP_WINDOW_MINUTES * 60
    times = _failed[key]
    while times and times[0] < time.time() - window:
        times.popleft()
    return len(times) >= config.MAX_FAILED_LOOKUPS


def _note_failure(key):
    _failed[key].append(time.time())


# --- building the app ---------------------------------------------------------------------

def create_app(db_path=None, start_backups=True, backup_dir=None):
    """Make the FastAPI app. Tests call this with a temporary database and backup folder."""
    database.init_db(db_path)
    _failed.clear()

    # "lifespan" runs once when the server starts: begin the daily backups.
    @asynccontextmanager
    async def lifespan(app):
        if start_backups:
            backup.start_daily_backups()
        yield

    app = FastAPI(title="QueueEase", version=VERSION, lifespan=lifespan)

    # One database connection per request, closed afterwards.
    def get_db():
        conn = database.connect(db_path)
        try:
            yield conn
        finally:
            conn.close()

    # Friendly errors: a QueueError becomes {"detail": "plain words"} with its status code.
    @app.exception_handler(QueueError)
    def _queue_error(request: Request, error: QueueError):
        return JSONResponse(status_code=error.status, content={"detail": error.message})

    # Login checks used by the staff/admin addresses.
    def current_user(authorization: Optional[str] = Header(None), conn=Depends(get_db)):
        token = (authorization or "").removeprefix("Bearer ").strip()
        user = auth.user_for_token(conn, token)
        if user is None:
            raise HTTPException(401, "Please log in again.")
        return user

    def staff_user(user=Depends(current_user)):
        return user  # admins can do staff work too

    def admin_user(user=Depends(current_user)):
        if user["role"] != "admin":
            raise HTTPException(403, "Only an admin can do that.")
        return user

    # ---------------- open to everyone ----------------

    @app.get("/")
    def home(conn=Depends(get_db)):
        return {"message": "QueueEase server is running. The Android app talks to /api/...",
                "org_name": database.get_setting(conn, "org_name", "QueueEase")}

    @app.get("/api/health")
    def health(conn=Depends(get_db)):
        return {"ok": True, "version": VERSION,
                "org_name": database.get_setting(conn, "org_name", "QueueEase"),
                "server_time": queue_logic.now_text()}

    @app.get("/api/kiosk/services")
    def kiosk_services(conn=Depends(get_db)):
        return {"org_name": database.get_setting(conn, "org_name", "QueueEase"),
                "services": queue_logic.kiosk_services(conn)}

    @app.post("/api/kiosk/tickets")
    def issue(body: IssueIn, conn=Depends(get_db)):
        return queue_logic.issue_ticket(conn, body.service_id)

    @app.get("/api/tickets/{code}")
    def ticket_status(code: str, request: Request, installation_id: str = "", conn=Depends(get_db)):
        key = _who(request, installation_id)
        if _too_many_failures(key):
            raise HTTPException(429, "Too many wrong codes. Please wait a few minutes and try again.")
        row = queue_logic.find_by_code(conn, code)
        if row is None:
            _note_failure(key)
            raise HTTPException(404, "We couldn't find a ticket with that code.")
        return queue_logic.ticket_view(conn, row)

    @app.post("/api/tickets/link")
    def link(body: LinkIn, request: Request, conn=Depends(get_db)):
        key = _who(request, body.installation_id)
        if _too_many_failures(key):
            raise HTTPException(429, "Too many wrong codes. Please wait a few minutes and try again.")
        try:
            return queue_logic.link_ticket(conn, body.code, body.installation_id)
        except QueueError as error:
            if error.status == 404:
                _note_failure(key)
            raise

    @app.post("/api/tickets/unlink")
    def unlink(body: LinkIn, conn=Depends(get_db)):
        queue_logic.unlink_ticket(conn, body.code, body.installation_id)
        return {"ok": True}

    @app.get("/api/display")
    def display(conn=Depends(get_db)):
        return queue_logic.display_state(conn)

    # ---------------- logging in ----------------

    @app.post("/api/auth/login")
    def login(body: LoginIn, conn=Depends(get_db)):
        token, user = auth.login(conn, body.username, body.password)
        if token is None:
            raise HTTPException(401, "That username and password don't match.")
        return {"token": token, "username": user["username"], "role": user["role"],
                "full_name": user["full_name"]}

    @app.post("/api/auth/logout")
    def logout(authorization: Optional[str] = Header(None), conn=Depends(get_db)):
        auth.logout(conn, (authorization or "").removeprefix("Bearer ").strip())
        return {"ok": True}

    @app.get("/api/auth/me")
    def me(user=Depends(current_user)):
        return {"username": user["username"], "role": user["role"], "full_name": user["full_name"]}

    # ---------------- staff ----------------

    @app.get("/api/staff/counters")
    def staff_counters(user=Depends(staff_user), conn=Depends(get_db)):
        return queue_logic.staff_counters(conn)

    @app.get("/api/staff/counters/{counter_id}")
    def counter_state(counter_id: int, user=Depends(staff_user), conn=Depends(get_db)):
        return queue_logic.counter_state(conn, counter_id)

    @app.post("/api/staff/counters/{counter_id}/{action}")
    def counter_action(counter_id: int, action: str, user=Depends(staff_user), conn=Depends(get_db)):
        if action == "open":
            queue_logic.open_counter(conn, counter_id, user["id"])
        else:
            queue_logic.require_open_by(conn, counter_id, user)
            steps = {
                "close": queue_logic.close_counter,
                "call-next": queue_logic.call_next,
                "recall": queue_logic.recall,
                "start": queue_logic.start_service,
                "served": queue_logic.mark_served,
                "no-show": queue_logic.mark_no_show,
            }
            if action not in steps:
                raise HTTPException(404, "Unknown action.")
            steps[action](conn, counter_id)
        return queue_logic.counter_state(conn, counter_id)

    # ---------------- admin ----------------

    @app.get("/api/admin/services")
    def services(user=Depends(admin_user), conn=Depends(get_db)):
        return admin_logic.list_services(conn)

    @app.post("/api/admin/services")
    def add_service(body: ServiceIn, user=Depends(admin_user), conn=Depends(get_db)):
        return admin_logic.save_service(conn, body.model_dump())

    @app.put("/api/admin/services/{service_id}")
    def edit_service(service_id: int, body: ServiceIn, user=Depends(admin_user), conn=Depends(get_db)):
        return admin_logic.save_service(conn, body.model_dump(), service_id)

    @app.get("/api/admin/counters")
    def counters(user=Depends(admin_user), conn=Depends(get_db)):
        return admin_logic.list_counters(conn)

    @app.post("/api/admin/counters")
    def add_counter(body: CounterIn, user=Depends(admin_user), conn=Depends(get_db)):
        return admin_logic.save_counter(conn, body.model_dump())

    @app.put("/api/admin/counters/{counter_id}")
    def edit_counter(counter_id: int, body: CounterIn, user=Depends(admin_user), conn=Depends(get_db)):
        return admin_logic.save_counter(conn, body.model_dump(), counter_id)

    @app.get("/api/admin/users")
    def users(user=Depends(admin_user), conn=Depends(get_db)):
        return admin_logic.list_users(conn)

    @app.post("/api/admin/users")
    def add_user(body: UserIn, user=Depends(admin_user), conn=Depends(get_db)):
        return admin_logic.save_user(conn, body.model_dump())

    @app.put("/api/admin/users/{user_id}")
    def edit_user(user_id: int, body: UserIn, user=Depends(admin_user), conn=Depends(get_db)):
        return admin_logic.save_user(conn, body.model_dump(), user_id, acting_user_id=user["id"])

    @app.get("/api/admin/settings")
    def get_settings(user=Depends(admin_user), conn=Depends(get_db)):
        return {"org_name": database.get_setting(conn, "org_name", "QueueEase")}

    @app.put("/api/admin/settings")
    def put_settings(body: SettingsIn, user=Depends(admin_user), conn=Depends(get_db)):
        return {"org_name": admin_logic.set_org_name(conn, body.org_name)}

    @app.get("/api/admin/reports")
    def report(date_from: str = "", date_to: str = "", user=Depends(admin_user), conn=Depends(get_db)):
        # Default: the last 7 days including today.
        today = date.today()
        date_to = date_to or today.isoformat()
        date_from = date_from or (today - timedelta(days=6)).isoformat()
        for d in (date_from, date_to):
            try:
                datetime.strptime(d, "%Y-%m-%d")
            except ValueError:
                raise HTTPException(400, "Dates look like 2026-12-16.")
        return reports.build_report(conn, date_from, date_to)

    @app.post("/api/admin/backup")
    def backup_now(user=Depends(admin_user)):
        path = backup.backup_now(db_path, backup_dir)
        return {"ok": True, "file": path.name}

    return app

