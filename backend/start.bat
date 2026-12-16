@echo off
REM ============================================================
REM  start.bat - starts the QueueEase server on this Windows PC.
REM  Double-click it. Leave the black window open while you work.
REM ============================================================
cd /d "%~dp0"
title QueueEase server

REM First time only: make a private Python folder (.venv) and install FastAPI + Uvicorn.
REM After that, this step is skipped, so it uses no internet data.
if not exist ".venv\Scripts\python.exe" (
    echo Setting up for the first time. This needs internet once...
    python -m venv .venv
    if errorlevel 1 (
        echo.
        echo Python was not found. Install Python 3.10 or newer from python.org
        echo and tick "Add python.exe to PATH" during the install. Then run this again.
        pause
        exit /b 1
    )
    ".venv\Scripts\python.exe" -m pip install -r requirements.txt
)

REM Optional: where to keep the daily backups. A USB stick or second drive is best.
REM Remove the REM at the start of the next line and change the folder to use it.
REM set QUEUEEASE_BACKUP_DIR=E:\QueueEaseBackups

REM Optional: use the school example instead of the bank (only matters on the very first run).
REM set QUEUEEASE_PRESET=school

".venv\Scripts\python.exe" run.py
pause
