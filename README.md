# QueueEase

A digital queue system built around a self-service kiosk. Think of a bank hall or a school office.

- A customer walks in and taps a service on a **kiosk** tablet (for example "Cash Deposit").
- The kiosk shows a **ticket on the screen**: a number like **D-004**, a **QR code** and a short **code** like **K7MP-29XQ**. There's no printer.
- The customer can scan the QR code with the **QueueEase app on their own phone**. The phone shows how many people are ahead and roughly how long the wait is. It buzzes when they're next and again when they're called.
- **Staff** log in, pick their counter, and press **Call next**. When the customer walks up they press **Start service**, and then **Served** when they're done. If nobody comes, they press **No-show**. **Recall** calls the same number again.
- A **display** screen in the waiting area shows the number each counter is serving and who's next.
- The **admin** manages services, counters and staff logins, and sees simple reports: customers served per day, average wait, average service time and no-shows.

Everything lives on **one local PC**: a small Python server (FastAPI) and a database file (SQLite). There's no cloud database and no Firebase. Phones reach the PC through a **tunnel** (Cloudflare or ngrok), which gives the PC a public https link.

## What's in this folder

| Folder / file | What it is |
|---|---|
| backend/ | The Python server and database. See backend/README.md |
| android/ | The Android app (Kotlin + Jetpack Compose). See android/README.md |
| QueueEase-debug.apk | The ready-built app. Install it on Android phones and tablets |
| docs/screenshots/ | Pictures of the app screens, taken by the automatic end-to-end test |

## The big picture

    [Kiosk tablet]   [Customer phones]   [Staff phones]   [Display TV/tablet]   [Admin phone]
           \               |                  |                  |                  /
            \______________|__________________|__________________|_________________/
                                         |  https (internet)
                                 [ Tunnel: Cloudflare or ngrok ]
                                         |
                           [ Local PC: start.bat -> FastAPI server ]
                                         |
                              [ SQLite file: backend/data/queueease.db ]
                              [ Daily copy:  backend/backups/          ]

Every device runs the **same app**. You pick what the device is for on the first screen: Kiosk, Customer, Staff, Display or Admin.

## Getting it running (the short version)

1. **Start the server on the PC.** Open the backend folder and double-click start.bat. The first run needs internet once, to install two Python packages. Leave the window open.
2. **Start the tunnel.** Double-click backend/start_tunnel.bat and copy the https link it prints. It looks like https://some-words.trycloudflare.com.
3. **Install the app.** Copy QueueEase-debug.apk to each Android device and open it. You may need to allow "Install unknown apps".
4. **Set the server link in the app.** On the first screen, tap the chip at the top that says "Can't reach the server". Paste the link and tap **Save & test**. When it's working the chip turns green and says "Connected to QueueEase Bank".
5. Pick a mode on each device and you're ready.

The longer, step-by-step version is in backend/README.md (server and tunnel) and android/README.md (app).

## Starting logins

| Who | Username | Password |
|---|---|---|
| Admin | admin | admin123 |
| Staff | staff1 | staff123 |

**Change both passwords** after your first login (Admin > People > tap a person > New password).

## How the wait time is worked out

    wait = (people ahead / counters open for that service) x average service time

- **People ahead** means everyone still waiting in front of you for the same service, plus anyone being called or served for that service right now.
- **Counters open** means counters that a staff member has actually opened, not every counter that exists. If none are open yet, the app assumes the counters that normally handle that service will open, so customers still see a rough number.
- **Average service time** comes from real **Served** tickets only (from Start service to Served, using the last 50). No-shows are left out, because nobody was served. Until a service has at least 3 Served tickets, the app uses the admin's "usual minutes" for that service instead, and tells the customer it's a rough guess.

## Security in plain words

- **Passwords are never stored as they are typed.** They're scrambled with PBKDF2 and a random salt.
- After logging in, the app gets a random **token** (like a wristband) and shows it with every staff or admin request. It runs out after 12 hours.
- **Roles:** staff can only run counters. Only an admin can change services, counters and people, or see reports.
- **Ticket codes** are random (31 possible characters in 8 places), and a phone that types too many wrong codes has to wait 10 minutes.
- **HTTPS:** the tunnel link is https, so traffic between phones and the tunnel is encrypted.
- **Daily backup:** every day the server copies the database into backend/backups (or a folder you choose, ideally a USB stick). It keeps the last 30 copies.

## Tests that were run

- **Backend:** 28 automatic tests (pytest). They cover issuing tickets, call next, served and no-show times, the wait estimate, reports, logins, roles, the limit on wrong codes, admin changes and backups.
- **App:** the debug APK builds (./gradlew assembleDebug).
- **End to end:** an automatic test draws the real app screens (with Robolectric, no phone needed) against a real running server. It goes through kiosk, customer, staff, display and admin, and saves the screenshots in docs/screenshots.

## Known gaps (honest list)

- This is an **MVP**. It has not yet been tried on a real phone or emulator, only in the automatic screen test described above. The camera scanner and the background notifications in particular need a check on a real Android phone.
- The kiosk endpoint is open. Anyone with the link could ask for a ticket, the same way anyone can press a real kiosk button.
- A Cloudflare quick-tunnel link **changes every time** you restart it, so you have to type the new link into each device. An ngrok free account gives you one fixed domain, which avoids this.
- "You're next" is worked out per service. If one counter serves two services, a ticket from the other service that was issued earlier can still be called first.
- No sound file or voice announcements. The display plays a short beep when a number is called.
