#!/usr/bin/env bash
# Runs inside the emulator job: opens each real login page with an APK and takes screenshots.
# Usage: login.sh <apk> <label>
set -x
APK="$1"; L="$2"; OUT="$GITHUB_WORKSPACE/shots"; mkdir -p "$OUT"
PKG=com.musacmyk.ambilin
adb root; sleep 5; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
adb uninstall $PKG || true
adb install -r "$APK"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb logcat -c
for s in INSTAGRAM FACEBOOK X; do
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/.LoginActivity --es site $s
  sleep 40
  adb exec-out screencap -p > "$OUT/$L-$s.png"
  adb shell uiautomator dump /sdcard/u.xml && adb exec-out cat /sdcard/u.xml | grep -o 'text="[^"]\+"' | head -25 > "$OUT/$L-$s.txt"
  echo "=== $L $s"; cat "$OUT/$L-$s.txt"
done
adb logcat -d | grep -iE "chromium|AndroidRuntime|am_crash|FATAL|ANR in|ambilin.*died" | tail -70 > "$OUT/$L-log.txt"
if [ "$L" = baru ]; then
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/.MainActivity; sleep 20
  adb exec-out screencap -p > "$OUT/tema-1.png"
  adb shell uiautomator dump /sdcard/u.xml; adb exec-out cat /sdcard/u.xml > /tmp/u.xml
  read X Y < <(python3 - <<'PY'
import re
s=open('/tmp/u.xml').read()
m=re.search(r'content-desc="Ganti ke tema[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s)
a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2)
PY
)
  adb shell input tap $X $Y; sleep 3
  adb exec-out screencap -p > "$OUT/tema-2.png"
  adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity; sleep 12
  adb exec-out screencap -p > "$OUT/tema-3-setelah-dibuka-lagi.png"
fi
true
