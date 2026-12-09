@echo off
setlocal
cd /d "%~dp0"
title Ambilin

set "PY="
where py >nul 2>nul && set "PY=py -3"
if not defined PY where python >nul 2>nul && set "PY=python"
if not defined PY (
  echo.
  echo  Python belum terpasang.
  echo  Unduh di https://www.python.org/downloads/
  echo  Saat memasang, CENTANG "Add python.exe to PATH".
  echo.
  pause
  exit /b 1
)

if not exist ".venv\Scripts\python.exe" (
  echo  Persiapan pertama kali, mohon tunggu 1-3 menit...
  %PY% -m venv .venv
  if errorlevel 1 ( echo Gagal membuat lingkungan Python. & pause & exit /b 1 )
  ".venv\Scripts\python.exe" -m pip install --disable-pip-version-check -q --upgrade pip
  ".venv\Scripts\python.exe" -m pip install --disable-pip-version-check -q -r requirements.txt
  if errorlevel 1 ( echo Gagal memasang paket. Periksa internet lalu jalankan lagi. & pause & exit /b 1 )
) else (
  echo  Memeriksa pembaruan mesin unduh...
  ".venv\Scripts\python.exe" -m pip install --disable-pip-version-check -q -U "yt-dlp[default]" gallery-dl 2>nul
)

".venv\Scripts\python.exe" app.py
pause
