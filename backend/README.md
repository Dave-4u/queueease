# QueueEase backend (the server)

This is the part that runs on the **local PC**. It keeps every ticket in a small database file and answers the Android app's questions, like "give me a ticket", "who's next?" or "how's ticket K7MP-29XQ doing?".

It's written in **Python** with **FastAPI**, a library that turns Python functions into web addresses. The data goes into **SQLite**, which keeps a whole database in one file, so there's no database server to install.

---

## Step 1: install Python (once)

1. Download Python 3.10 or newer from https://www.python.org/downloads/
2. During the install, **tick "Add python.exe to PATH"**. That matters.

## Step 2: start the server

1. Open this backend folder.
2. Double-click **start.bat**.
   - The **first time**, it makes a private Python folder called .venv and installs FastAPI and Uvicorn. This needs internet once, about 10 MB.
   - After that it starts straight away and uses no data.
3. You'll see something like this:

        QueueEase server is starting...
        Database : ...\backend\data\queueease.db
        Backups  : ...\backend\backups
        On this PC: http://127.0.0.1:8000

4. **Leave that window open.** Closing it stops the server.
5. To check it works, open http://127.0.0.1:8000/api/health in a browser on the PC. You should see "ok": true.

On the very first run, the server creates the database with a starting set-up: 4 bank services, 3 counters, one admin login and one staff login. There are no fake customers or tickets. To start with school services instead, open start.bat in Notepad and remove the REM in front of set QUEUEEASE_PRESET=school **before** the first run.

## Step 3: start the tunnel

Phones on mobile data can't see a PC at home or in a lab. A **tunnel** fixes that. A small program on the PC connects out to Cloudflare or ngrok, and they give you a public **https** link that leads back to your server.

**Option A: Cloudflare (free, no account)**

1. Install it once. Open Command Prompt and type:

        winget install --id Cloudflare.cloudflared

   (Or download cloudflared-windows-amd64.exe from https://github.com/cloudflare/cloudflared/releases, rename it to cloudflared.exe and put it in this folder.)
2. With the server running, double-click **start_tunnel.bat**.
3. Look for a line with **https://something.trycloudflare.com**. That's your link.
4. Note that this link **changes every time** you restart the tunnel.

**Option B: ngrok (free account, and the link can stay the same)**

1. Sign up at https://ngrok.com, download ngrok for Windows, and run the "add-authtoken" command they show you (once).
2. In the ngrok dashboard, claim your **free static domain**, something like your-name.ngrok-free.app.
3. Start it with: ngrok http --url=your-name.ngrok-free.app 8000
4. Your link is then **https://your-name.ngrok-free.app** every time.

Then type the link into the app (see android/README.md, "Set the server link").

**Testing on Wi-Fi only (no tunnel):** if the phones are on the same Wi-Fi as the PC, you can use the "On Wi-Fi" address that start.bat prints (for example http://192.168.0.5:8000). Windows Firewall may ask you to allow Python. Say yes for private networks.

## Step 4: backups

- Every hour the server checks whether today's backup exists. If it doesn't, it makes one, so you get **one copy per day**: backups\queueease-2026-12-16.db and so on.
- It keeps the **last 30** copies and deletes older ones.
- The admin can also tap **Admin > Settings > Back up now**.
- **Best practice:** keep backups on a different drive. In start.bat, remove the REM in front of set QUEUEEASE_BACKUP_DIR=E:\QueueEaseBackups and change the folder to your USB stick or second drive.
- **To restore:** stop the server, copy a backup file over data\queueease.db, then start the server again.

---

## How the code is organised

    backend/
      run.py              starts the server (start.bat runs this)
      start.bat           Windows: set up once, then start
      start_tunnel.bat    Windows: start Cloudflare or ngrok
      requirements.txt    the two packages the server needs
      app/
        config.py         the few settings, all with sensible defaults
        database.py       opens the database, creates the tables, first-run set-up
        seed_data.py      the starting services, counters and logins (bank or school)
        auth.py           password scrambling (hashing) and login tokens
        queue_logic.py    THE HEART: tickets, staff actions, wait estimate, display
        admin_logic.py    adding and editing services, counters and people
        reports.py        the report numbers
        backup.py         the daily copy of the database
        main.py           the web addresses the app calls; checks who's allowed
      tests/              automatic tests (pytest)
      data/               the database file (made on first run)
      backups/            daily copies (made automatically)

Each file has comments at the top and above every function, explaining what it does in plain words.

### The tables (database.py)

| Table | What's in it |
|---|---|
| settings | Small facts, like the organisation's name |
| users | Staff and admin logins: username, scrambled password, role (staff or admin), name, on/off |
| login_tokens | Who's logged in right now, and until when |
| services | What people can queue for: name, ticket letter (D), description, usual minutes, shown on kiosk or not |
| counters | The desks or windows |
| counter_services | Which counter handles which service |
| counter_sessions | When each counter was **opened and closed**, and by whom. This tells us how many counters were really working |
| tickets | Every ticket, with all its times (see below) |
| call_events | Every "D-004, go to Counter 2" moment, including recalls. The display uses it to flash and beep |

### A ticket's life (queue_logic.py)

    waiting --Call next--> called --Start service--> serving --Served--> served
                             |
                             +--No-show--> no_show

Each step saves its **own time** in the tickets table:

| Column | Saved when |
|---|---|
| issued_at | the kiosk made the ticket |
| called_at | the ticket was **first** called (a recall doesn't change it, so waiting times stay fair) |
| service_start_at | staff pressed Start service (the customer reached the counter) |
| served_at | staff pressed Served (service ended) |
| no_show_at | staff pressed No-show. A no-show has no start or end time |

From these we get:

    waiting time = called_at - issued_at
    service time = served_at - service_start_at     (Served tickets only)

The rules the code enforces, each with a friendly message if broken:
- A counter must be **opened** before it can call anyone, and only the person who opened it (or an admin) can work it.
- A counter can't call the next person while it still has someone. Finish them first with Served or No-show.
- **Served** is only allowed after **Start service**. **No-show** is only allowed before service starts.
- You can't close a counter while a customer is still at it.
- Ticket numbers start again at 001 each day, separately for each service.
- Two kiosks pressing at the same moment can never get the same number. The database is locked for that split second (BEGIN IMMEDIATE).

### One active ticket per phone

When the app first opens, it makes a random **installation ID** (just random letters, not a name or phone number). When a customer links a ticket, the server saves that ID on the ticket. The server refuses to link:
- a **second** unfinished ticket to the same installation ("You're already following ticket D-004...")
- a ticket that's already followed on **another** phone
- a ticket that's already **finished**

Once the ticket is served or marked no-show, the same phone can link a new one.

### The wait estimate (queue_logic.estimate_wait)

    wait = (people ahead / open counters for this service) x average service time

- **people ahead** = waiting tickets of the same service issued earlier today, plus that service's tickets being called or served right now
- **open counters** = counters with an open session that handle this service. If none are open, we use the number of counters that normally handle it, and never less than 1
- **average service time** = the average of the last 50 **Served** tickets for that service. If there are fewer than 3, we use the admin's "usual minutes" instead. The answer says which one it used (basis: measured or default), and the app words it differently

### Reports (reports.py)

For a date range (Today, 7 days or 30 days in the app), per day and per service:
- **issued**, **served**, **no-shows**, still waiting
- **average wait** (ticket to first call). No-shows count here, because they did wait
- **average service time**, from Served tickets only
- per service, **service rate per hour** = 60 / average service time. This is the μ used in the project's queueing analysis

### Who can call what (main.py)

| Address | Who | What it does |
|---|---|---|
| GET /api/health | anyone | "Is the server alive?" plus the organisation's name |
| GET /api/kiosk/services | anyone | Services for the kiosk buttons, with how many are waiting and a wait guess |
| POST /api/kiosk/tickets | anyone | Make a ticket. Body: {"service_id": 1} |
| GET /api/tickets/{code} | anyone with the code | The ticket's status, position and wait |
| POST /api/tickets/link | anyone with the code | Link the ticket to this phone. Body: {"code", "installation_id"} |
| POST /api/tickets/unlink | the linked phone | Remove it from the phone (the ticket stays in the queue) |
| GET /api/display | anyone | What the big screen shows |
| POST /api/auth/login | anyone | Username and password, gives back a token |
| POST /api/auth/logout | logged in | Throws the token away |
| GET /api/staff/counters | staff or admin | Counters, and whether they're open and by whom |
| GET /api/staff/counters/{id} | staff or admin | Everything the counter desk shows |
| POST /api/staff/counters/{id}/{action} | staff or admin | action is one of open, close, call-next, recall, start, served, no-show |
| GET, POST, PUT /api/admin/services | admin | List, add, edit services |
| GET, POST, PUT /api/admin/counters | admin | List, add, edit counters |
| GET, POST, PUT /api/admin/users | admin | List, add, edit people (a new password logs them out everywhere) |
| GET, PUT /api/admin/settings | admin | The organisation's name |
| GET /api/admin/reports?date_from=&date_to= | admin | The report (default: last 7 days) |
| POST /api/admin/backup | admin | Make today's backup now |

Protected addresses need the header **Authorization: Bearer <token>**. Without a valid token the answer is 401 ("Please log in again"). With a staff token on an admin address, it's 403 ("Only an admin can do that"). Errors always come back as {"detail": "plain words"}, and the app shows those words.

Services and counters are never deleted, only **switched off**, so old tickets and reports still make sense.

## Settings (you normally change none)

All of them are in app/config.py, and each can be set in start.bat without touching the code:

| Setting | Default | Meaning |
|---|---|---|
| QUEUEEASE_DATA_DIR | backend\data | Where the database file lives |
| QUEUEEASE_BACKUP_DIR | backend\backups | Where daily backups go |
| QUEUEEASE_PRESET | bank | First-run example: bank or school |
| QUEUEEASE_PORT | 8000 | The server's port. If you change it, change the tunnel too |

## Running the tests

    cd backend
    .venv\Scripts\python -m pip install -r requirements-dev.txt
    .venv\Scripts\python -m pytest -q

Every test uses its own temporary database, so your real data is never touched. There are 28 tests:
- **test_queue_logic.py**: numbering, codes, call next, served and no-show times, recall, closing rules, the wait estimate (default and measured, and no-shows left out), people ahead, the one-ticket-per-phone rule
- **test_reports.py**: served per day, average wait, average service time, no-shows, date ranges
- **test_api.py**: hashed passwords, logins, tokens, roles, the whole customer journey through the real web addresses, the limit on wrong codes, admin changes, backups
