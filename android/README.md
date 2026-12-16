# QueueEase Android app

One app, five modes. You install the same APK on every device and choose on the first screen what that device is for:

| Mode | Where it runs | What it does |
|---|---|---|
| 01 Kiosk | Tablet on a stand by the door | Customers tap a service and the ticket appears on screen with a number, a QR code and a code |
| 02 Customer | The customer's own phone | Scan the QR (or type the code), see your place and wait, get alerts when you're next and when you're called |
| 03 Staff | Staff phone or tablet | Log in, open a counter, Call next, Start service, Served, No-show, Recall |
| 04 Display | Tablet or Android TV box on a big screen | The number each counter is serving, who's next, and a pop-up with a beep when a number is called |
| 05 Admin | Admin's phone | Reports, services, counters, people, organisation name, back up now |

Built with **Kotlin** and **Jetpack Compose** (Android's modern way of drawing screens in code). It needs Android 8.0 or newer.

## Install the APK

1. Copy **QueueEase-debug.apk** to the phone or tablet (WhatsApp to yourself, USB cable, Google Drive...).
2. Tap it. If Android says it's blocked, allow **Install unknown apps** for the app you opened it from (Files, Chrome or WhatsApp), then tap it again.
3. Open **QueueEase**.

"Debug" just means it's signed with a test key rather than a Play Store key. It works the same.

## Set the server link (the only setting)

1. Start the server and the tunnel on the PC (see backend/README.md).
2. In the app, on the first screen, tap the chip at the top. It says "Can't reach the server..." in coral, or "Connected to..." in green.
3. Paste the https tunnel link, for example https://some-words.trycloudflare.com, and tap **Save & test**.
4. The chip turns green: "Connected to QueueEase Bank". Do this once on every device. The app remembers it.

If you already know your link before building (for example a fixed ngrok domain), put it in android/gradle.properties as queueeaseServerUrl=https://your-name.ngrok-free.app and rebuild. Every new install then starts with that link. The built-in default is http://10.0.2.2:8000, which is how the Android emulator reaches the PC it runs on.

## Using each mode

**Kiosk.** Lock the tablet on this screen. Customers tap a service and get a ticket. The ticket clears after 60 seconds or when they tap Done. The back button does nothing here. To leave, **press and hold** the small "Staff: hold to exit" text at the bottom.

**Customer.** Tap **Scan the QR code** and point the camera at the kiosk screen, or type the code under the QR. The ticket card then shows:
- "Sit tight", with your place in line and about how many minutes
- "You're next!", so start walking over
- "It's your turn! Please go to Counter 1 now."
- "All done!" or "We missed you" (no-show)

On Android 13 and newer, tap **Allow alerts** so the phone can buzz. While you wait, a quiet note ("Keeping an eye on D-004...") stays in the notification bar. That's the background checker, and it stops by itself when your ticket is finished. One phone can follow one unfinished ticket at a time.

**Staff.** Log in (starting login: staff1 / staff123), tap your counter to open it, then:
1. **Call next**: the next ticket for your counter's services shows up, on the display and on the customer's phone.
2. When they walk up, press **They're here: start service**. If they don't come, press **Recall** (calls again) or **No-show**.
3. When you're done, press **Served**.
4. When you leave, press **Close counter for now**, so the wait estimate knows one counter fewer is working.

**Display.** Put it on a big screen. It refreshes every 3 seconds. To leave, press and hold the organisation's name at the top.

**Admin.** Log in (admin / admin123). The tabs are:
- **Reports**: Today, 7 days or 30 days. Customers served, no-shows, average wait, average service time, a served-per-day chart, a day-by-day table and a by-service table (including μ, served per hour)
- **Services**: add or edit, with the ticket letter, the usual minutes (used until real times come in) and a switch to show it on the kiosk or hide it
- **Counters**: add or edit, and tick which services each counter handles
- **People**: add staff, give admin access, set a new password, switch someone off
- **Settings**: the organisation's name, Back up now, and log out

---

## How the code is organised

    android/
      gradle.properties            build settings, including queueeaseServerUrl (the starting server link)
      app/build.gradle.kts         the app's settings and the libraries it uses
      app/src/main/
        AndroidManifest.xml        app name, icon, permissions (internet, camera, notifications)
        res/                       icon, colours, fonts (Poppins + DM Serif Display)
        java/com/officialdev/queueease/
          MainActivity.kt          the single Android screen that holds everything
          AppViewModel.kt          THE BRAIN: which screen is showing, server calls, auto-refresh
          data/
            Api.kt                 every call to the server, with friendly error messages
            Models.kt              the shapes of the server's answers (TicketView, CounterState...)
            Prefs.kt               what the phone remembers: server link, installation ID, login, ticket
            Qr.kt                  draws the QR code (ZXing library)
          notify/
            Notifier.kt            the "You're next!" and "It's your turn" alerts (local, no cloud)
            TicketWatchService.kt  keeps checking the ticket every 15 s while the app is in the background
          ui/
            QueueEaseApp.kt        picks which screen to draw
            theme/Theme.kt         colours and fonts
            components/            shared pieces: page frame, buttons, cards, the ticket shape
            start/  kiosk/  customer/  staff/  display/  admin/    one folder per mode
      app/src/test/                automatic tests, including the end-to-end screen test

### How a screen gets its data

1. You press a button, for example **Call next**.
2. The screen calls a function in **AppViewModel**: vm.deskAction("call-next").
3. AppViewModel asks **Api** to send POST /api/staff/counters/1/call-next to the server. This happens on a background thread, so the screen doesn't freeze.
4. The server answers with the new counter state, and AppViewModel stores it in desk.
5. desk is a Compose **state**, so the screen redraws by itself with the new number.
6. If something goes wrong, the server's plain-words message shows in the strip at the bottom.

### How the app stays up to date (no cloud)

The app simply **asks again every few seconds**. This is called polling. It only happens on the screen that's open:

| Screen | Every |
|---|---|
| Display | 3 seconds |
| Staff desk | 5 seconds |
| Customer | 8 seconds (plus 15 seconds in the background, through TicketWatchService) |
| Kiosk, counter list | 10 seconds |

Each answer is small (a few hundred bytes), so it uses very little data.

### How alerts work (notify/)

- Notifier.check() looks at the latest ticket news. If the status turned **called**, or the ticket became **next**, it shows an Android notification.
- It remembers which alerts it already showed for each ticket, so a phone doesn't buzz every 15 seconds with the same news.
- TicketWatchService is a **foreground service**. Android lets it keep running in the background as long as it shows a small notification. It starts when you link a ticket and stops when the ticket is finished or removed.
- Alerts can be late or missing if the person turns off notifications, force-stops the app, or loses internet. That's why the display stays the main way of calling numbers.

### The look

- Colours: warm **sand** background, deep **ink** text, **coral** for main buttons and "your turn", **mango** for highlights, **leaf green** for "done" and "connected". The display uses a dark **night** background so the numbers stand out from across the room.
- Fonts: **DM Serif Display** for headings and ticket numbers, **Poppins** for everything else. Both are free (OFL licence; the licence files are in this folder).
- Cards are cut in the **shape of a ticket**, with a notch on each side (TicketShape in components/Components.kt).
- The icon is a cream ticket with three people in a queue. The front one is bigger and coral, because they're up next.

## Building it yourself

You need Android Studio, or the Android SDK plus JDK 17.

    cd android
    gradlew.bat assembleDebug          (Windows)
    ./gradlew assembleDebug            (Mac/Linux)

The APK ends up in app/build/outputs/apk/debug/app-debug.apk. The first build downloads a lot (Gradle and libraries, several hundred MB), so use Wi-Fi.

## Tests

    ./gradlew testDebugUnitTest

- ApiErrorTest: server errors become plain words.
- EndToEndTest: runs only if QUEUEEASE_E2E_URL is set, for example QUEUEEASE_E2E_URL=http://127.0.0.1:8000, with a **fresh** server database. It draws the real screens with Robolectric (no phone needed) and goes through kiosk, customer (typed code), staff (login, call, start), display, the customer getting "next", "called" and "no-show", and admin reports. Set QUEUEEASE_SHOTS_DIR to choose where the screenshots go.

## Libraries used

| Library | Why |
|---|---|
| Jetpack Compose + Material 3 | Drawing the screens (restyled with our own colours and fonts) |
| OkHttp | Talking to the server |
| kotlinx.serialization | Reading the JSON answers |
| Kotlin coroutines | Background work without freezing the screen |
| ZXing core | Drawing the QR code on the kiosk |
| zxing-android-embedded (JourneyApps) | The camera QR scanner in Customer mode |
| Robolectric (tests only) | Running screens on a computer for the end-to-end test |
