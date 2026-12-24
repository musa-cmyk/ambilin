#!/usr/bin/env python3
"""Emulator check: auto-detected login, ended-session reminder, in-app update, login kept after the update.
Usage: alur.py <old-signed-apk> <out-dir>. Uses a made-up session cookie, no real account."""
import json, os, re, subprocess, sys, time, urllib.request
import websocket

APK, OUT = sys.argv[1], sys.argv[2]
PKG = "com.musacmyk.ambilin"
FILES = f"/data/data/{PKG}/files"
os.makedirs(OUT, exist_ok=True)
fails = []

def sh(*a, timeout=120):
    return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout, errors="replace").stdout
def shell(c): return sh("shell", c)
def shot(n):
    with open(f"{OUT}/{n}.png", "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f)
def ui():
    shell("uiautomator dump /sdcard/u.xml"); return sh("exec-out", "cat", "/sdcard/u.xml")
def find(text):
    m = re.search(r'(?:text|content-desc)="[^"]*' + re.escape(text) + r'[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', ui())
    return m and ((int(m[1]) + int(m[3])) // 2, (int(m[2]) + int(m[4])) // 2)
def wait(text, sec=30):
    end = time.time() + sec
    while time.time() < end:
        p = find(text)
        if p: return p
        time.sleep(1)
def tap(text, sec=30):
    p = wait(text, sec)
    if p: shell(f"input tap {p[0]} {p[1]}")
    return bool(p)
def check(name, ok, extra=""):
    print(("LULUS " if ok else "GAGAL ") + name, extra, flush=True)
    if not ok: fails.append(name)
def top(): return shell("dumpsys activity activities | grep -m1 -E 'topResumedActivity|ResumedActivity'").strip()
def crash_log():
    print(shell("logcat -d -b crash | tail -40")); print(shell(f"logcat -d -b events,main | grep -iE 'am_kill|am_crash|am_proc_died|Force finishing|Killing .*{PKG}|render.*gone|{PKG}.*died' | tail -20"))
def cookies(): return shell(f"cat {FILES}/cookies.txt")
def version(): return re.search(r"versionName=(\S+)", shell(f"dumpsys package {PKG}") or "versionName=?")[1]

sh("root"); time.sleep(5); sh("wait-for-device")
shell("settings put global hide_error_dialogs 1"); time.sleep(25); shell("am force-stop com.google.android.apps.nexuslauncher"); shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
sh("uninstall", PKG); print(sh("install", APK, timeout=400))
shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
shell(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow")
print("versi awal", version())

# 0. Opening animation, filmed from a cold start (frames are cut out later by the workflow)
shell(f"am start -n {PKG}/.MainActivity"); time.sleep(15); shell(f"am force-stop {PKG}"); time.sleep(2)
shell("settings put global animator_duration_scale 1")  # the test machine turns animations off
rec = subprocess.Popen(["adb", "shell", "screenrecord --time-limit 9 --size 540x1200 /sdcard/buka.mp4"]); time.sleep(1.5)
shell(f"am start -n {PKG}/.MainActivity"); rec.wait(); sh("pull", "/sdcard/buka.mp4", f"{OUT}/buka.mp4")
check("menu tampil setelah animasi pembuka", bool(find("Cek Link")) and not find("Membuka Ambilin"))
shell("settings put global animator_duration_scale 0"); shell(f"am force-stop {PKG}"); time.sleep(3)

# 1. Login page closes by itself once a session exists
for attempt in range(4):
    shell("logcat -b events -c"); shell(f"am start -n {PKG}/.LoginActivity --es site INSTAGRAM"); time.sleep(25)
    why = shell(f"logcat -d -b events | grep am_kill | grep {PKG}").strip()
    # A fresh emulator's Play Services restarts now and then and takes apps using its fonts down with it.
    if "LoginActivity" in top() or "com.google.android.gms" not in why: break
    print("diulang, Play Services emulator mati:", why[-170:], flush=True)
check("layar login terbuka dan tidak menutup sebelum masuk", "LoginActivity" in top(), top())
if fails: crash_log(); shot("login-gagal"); print("HASIL: berhenti di login"); sys.exit(1)
pid = shell(f"pidof {PKG}").strip()
sh("forward", "tcp:9333", f"localabstract:webview_devtools_remote_{pid}")
page = [t for t in json.load(urllib.request.urlopen("http://127.0.0.1:9333/json")) if t["type"] == "page"][0]
ws = websocket.create_connection(page["webSocketDebuggerUrl"], suppress_origin=True)
ws.send(json.dumps({"id": 1, "method": "Network.setCookie", "params": {
    "name": "sessionid", "value": "sesi-uji-bukan-asli", "domain": ".instagram.com", "path": "/", "secure": True, "httpOnly": True,
    "expires": time.time() + 86400 * 30}}))
print("setCookie", ws.recv()); time.sleep(8); ws.close()
check("layar login menutup sendiri", "LoginActivity" not in top(), top())
check("sesi tersimpan", "sessionid" in cookies())

# 2. Session gone -> reminder with "Masuk lagi"
shell(f"cp {FILES}/cookies.txt /data/local/tmp/c.txt")
shell(f"am force-stop {PKG}"); shell(f"am start -n {PKG}/.MainActivity"); time.sleep(12)
check("tidak ada pengingat saat login aktif", not find("mungkin berakhir"))
shell(f"am force-stop {PKG}"); shell(f"sed -i '/sessionid/d' {FILES}/cookies.txt")
shell(f"am start -n {PKG}/.MainActivity"); time.sleep(12)
check("pengingat sesi berakhir tampil", bool(wait("mungkin berakhir", 15))); shot("1-sesi-berakhir")
shell(f"am force-stop {PKG}"); shell(f"cat /data/local/tmp/c.txt > {FILES}/cookies.txt")

# 2b. One-tap preset on a real link
LINK = "https://raw.githubusercontent.com/musa-cmyk/ambilin/main/desktop-app/tests/media/klip.mp4"
shell(f"am start -n {PKG}/.MainActivity -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '{LINK}'")
check("pilihan sekali ketuk tampil", bool(wait("Bahan ajar", 120))); shot("1b-sekali-ketuk")
tap("Audio saja")
end = time.time() + 90
while time.time() < end and "mp3" not in shell("ls -R /sdcard/Download/Ambilin"): time.sleep(2)
check("Audio saja menghasilkan MP3", "mp3" in shell("ls -R /sdcard/Download/Ambilin"), shell("ls -R /sdcard/Download/Ambilin").strip().replace("\n", " "))
shot("1c-hasil"); shell(f"am force-stop {PKG}")

# 2c. Share Ambilin itself
shell(f"am start -n {PKG}/.MainActivity"); time.sleep(12)
tap("Bagikan Ambilin"); check("dialog bagikan", bool(wait("Kirim aplikasinya", 15))); shot("1d-bagikan")
tap("Kirim aplikasinya"); time.sleep(12); shot("1e-kirim-apk")
own = shell(f"sha256sum $(pm path {PKG} | sed 's/package://')").split()
sent = shell(f"sha256sum /data/data/{PKG}/cache/bagikan/*.apk").split()
check("APK yang dikirim sama persis dengan yang terpasang", bool(own and sent) and own[0] == sent[0], sent[-1] if sent else "")
check("layar pilih aplikasi terbuka (APK)", "Chooser" in top() or "intentresolver" in top(), top()[-90:])
shell("input keyevent BACK"); time.sleep(3)
tap("Bagikan Ambilin"); tap("Kirim link unduhan"); time.sleep(8); shot("1f-kirim-link")
check("layar pilih aplikasi terbuka (link)", "Chooser" in top() or "intentresolver" in top(), top()[-90:])
shell("input keyevent BACK"); time.sleep(3)  # the share sheet is a system screen: it outlives force-stop
shell(f"am force-stop {PKG}")

# 3. Update from inside the app
shell(f"am start -n {PKG}/.MainActivity"); time.sleep(12)
tap("Notifikasi"); check("tombol Perbarui sekarang", bool(wait("Perbarui sekarang", 30))); shot("2-lonceng")
tap("Perbarui sekarang"); time.sleep(1); shot("3-mengunduh")
ready = None; end = time.time() + 240
while time.time() < end and not ready:
    x = ui()  # only the system installer's own window counts, not the "Update" label in our panel
    ready = next((b for b in ("Update", "Install") if "packageinstaller" in x and re.search(rf'text="{b}"', x)), None); time.sleep(1)
shot("4-pemasang")
check("pemasang Android terbuka", bool(ready), top())
if ready:
    m = re.search(rf'text="{ready}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', ui())
    if m: shell(f"input tap {(int(m[1])+int(m[3]))//2} {(int(m[2])+int(m[4]))//2}")
end = time.time() + 120
while time.time() < end and version() == "1.0.1": time.sleep(3)
shot("5-setelah-update")
check("versi naik", version() != "1.0.1", version())
check("login tetap ada setelah update", "sessionid" in cookies())
shell("logcat -d | grep -E 'FATAL|AndroidRuntime: ' | tail -20")
print(shell("logcat -d | grep -A12 'FATAL EXCEPTION' | tail -40"))
print("HASIL:", "SEMUA LULUS" if not fails else "GAGAL: " + ", ".join(fails))
sys.exit(1 if fails else 0)
