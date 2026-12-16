#!/usr/bin/env bash
# Installs the app in an emulator, walks through the main screens and saves pictures in shots/
set -u
mkdir -p shots
PKG=com.danielape.eartide
adb install -r Eartide.apk
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -n $PKG/.ui.MainActivity
sleep 12

shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/$1.png"; }

# Taps the middle of the first element with exactly this text or description
tap() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  local xy
  xy=$(python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]
for node in re.findall(r"<node [^>]*>", open("/tmp/ui.xml", encoding="utf8").read()):
    text = re.search(r' text="([^"]*)"', node)
    desc = re.search(r' content-desc="([^"]*)"', node)
    if want in (text and text[1], desc and desc[1]):
        a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
        print((a + c) // 2, (b + d) // 2)
        break
PY
)
  if [ -n "$xy" ]; then adb shell input tap $xy; else echo "not found: $1"; fi
}

shot 01-welcome
tap "Get started"; shot 02-home 12
tap "Podcasts"; shot 03-podcasts 8
tap "Audiobooks"; shot 04-audiobooks 3
tap "Library"; shot 05-library 3
tap "Settings"; shot 06-settings 3
tap "Appearance"; shot 07-appearance 3
tap "Dynamic"; shot 08-appearance-dynamic 3

adb shell input keyevent KEYCODE_BACK; sleep 2
tap "Sources"; shot 09-sources-empty 3
BASE="https://raw.githubusercontent.com/${GITHUB_REPOSITORY:-Daniel-ape/eartide}/${GITHUB_SHA:-main}/android/test/sources"
for f in provider metadata; do
  tap "https://example.com/podcasts.json"; sleep 1
  adb shell input text "$BASE/$f.json"; sleep 1
  adb shell input keyevent KEYCODE_ENTER; sleep 6
  adb shell input keyevent KEYCODE_ESCAPE
done
shot 10-sources-added 2
tap "Audiobooks"; shot 11-audiobooks-from-source 6
tap "The Art of War"; shot 12-audiobook 6
tap "Börja lyssna"; tap "Start listening"; shot 13-playing 8

adb logcat -d -s TopCharts:W | cut -c1-200 | head -30

# A crash makes the job fail
if adb logcat -d | grep -A 30 "FATAL EXCEPTION" | grep -q $PKG; then
  adb logcat -d | grep -A 40 "FATAL EXCEPTION"
  exit 1
fi
