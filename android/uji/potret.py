#!/usr/bin/env python3
"""Pictures for the README, taken from the real app in an emulator. Usage: potret.py <signed-apk> <demo-dir> <out-dir>
Opens our own demo video (android/uji/demo), so no one else's content appears in the pictures."""
import http.server, os, re, subprocess, sys, threading, time, functools

APK, DEMO, OUT = sys.argv[1:4]
PKG = "com.musacmyk.ambilin"
os.makedirs(OUT, exist_ok=True)

class Slow(http.server.SimpleHTTPRequestHandler):
    """A real connection is not instant either: gives time to photograph the progress bar."""
    def do_GET(self):
        if self.path.endswith(".ts"): time.sleep(1.2)
        super().do_GET()
    def log_message(self, *a): pass
threading.Thread(target=http.server.ThreadingHTTPServer(("127.0.0.1", 8000), functools.partial(Slow, directory=DEMO)).serve_forever, daemon=True).start()

def sh(*a, timeout=400): return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=timeout, errors="replace").stdout
def shell(c): return sh("shell", c)
def shot(n):
    with open(f"{OUT}/{n}.png", "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f)
    print("potret", n, flush=True)
def ui(): shell("uiautomator dump /sdcard/u.xml"); return sh("exec-out", "cat", "/sdcard/u.xml")
def find(t):
    m = re.search(r'(?:text|content-desc)="' + t + r'"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', ui())
    return m and ((int(m[1]) + int(m[3])) // 2, (int(m[2]) + int(m[4])) // 2)
def wait(t, sec=60):
    end = time.time() + sec
    while time.time() < end:
        p = find(t)
        if p: return p
        time.sleep(1)
    shot("gagal"); print(re.findall(r'(?:text|content-desc)="([^"]+)"', ui())); sys.exit(f"tidak ditemukan: {t}")
def tap(t, sec=60): p = wait(t, sec); shell(f"input tap {p[0]} {p[1]}"); time.sleep(1.5)
def swipe(a, b): shell(f"input swipe 540 {a} 540 {b} 900"); time.sleep(1.5)
def clean_bar():
    shell("settings put global sysui_demo_allowed 1")
    for c in ("enter", "clock -e hhmm 0900", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4 -e fully true",
              "network -e mobile hide", "notifications -e visible false"): shell(f"am broadcast -a com.android.systemui.demo -e command {c}")

sh("root"); time.sleep(5); sh("wait-for-device")
shell("settings put global hide_error_dialogs 1"); time.sleep(25)
print(sh("install", APK)); sh("reverse", "tcp:8000", "tcp:8000")
shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS"); clean_bar()

shell(f"am start -n {PKG}/.MainActivity"); time.sleep(20)
shell(f"am start -n {PKG}/.MainActivity -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'http://127.0.0.1:8000/daur-air.html'")
wait('[^"]*Bahan ajar[^"]*', 150); time.sleep(3); clean_bar(); shot("hp-cek")
swipe(1700, 900); shot("hp-pilihan")
swipe(1700, 700); shot("hp-pilihan-2")
tap("Unduh", 30); swipe(800, 2000); time.sleep(14); shot("hp-antrean")
end = time.time() + 150
while time.time() < end and "mp4" not in shell("ls /sdcard/Download/Ambilin"): time.sleep(2)
time.sleep(4); tap('Hasil[^"]*', 30); time.sleep(3); shot("hp-hasil")
tap('Unduh[^"]*'); tap('[^"]*tema gelap[^"]*', 30)
shell(f"am start -n {PKG}/.MainActivity -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'http://127.0.0.1:8000/daur-air.html'")
wait('[^"]*Bahan ajar[^"]*', 150); time.sleep(3); swipe(800, 2000); clean_bar(); shot("hp-gelap")
tap("Bagikan Ambilin"); time.sleep(2); shot("hp-bagikan")
