@echo off
REM ============================================================
REM  start_tunnel.bat - gives the server a public https link,
REM  so phones on ANY network (mobile data, other Wi-Fi) can reach it.
REM  Start the server first (start.bat), then double-click this.
REM ============================================================
title QueueEase tunnel

REM Option 1: Cloudflare quick tunnel (free, no account needed).
REM The link looks like https://some-words.trycloudflare.com and CHANGES every time.
where cloudflared >nul 2>nul
if %errorlevel%==0 (
    echo Starting Cloudflare tunnel. Look for the https://....trycloudflare.com link below,
    echo then type it into the app: Start screen, tap the server chip at the top.
    cloudflared tunnel --url http://localhost:8000
    goto done
)

REM Option 2: ngrok (free account). With your free fixed domain the link stays the same.
REM Put your domain after --url, e.g. ngrok http --url=your-name.ngrok-free.app 8000
where ngrok >nul 2>nul
if %errorlevel%==0 (
    echo Starting ngrok. Copy the https "Forwarding" link into the app.
    ngrok http 8000
    goto done
)

echo Neither cloudflared nor ngrok is installed.
echo Install one of them (see README.md, "Step 3: start the tunnel"), then run this again.

:done
pause
