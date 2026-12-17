#!/usr/bin/env bash
# Installs the app in an emulator, walks through the main screens and saves pictures in shots/
set -u
mkdir -p shots
PKG=com.danielape.eartide
adb install -r Eartide.apk
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
# System windows such as "Pixel Launcher is not responding" must not cover the app
adb shell settings put global hide_error_dialogs 1
sleep 20
adb logcat -c
adb shell am start -n $PKG/.ui.MainActivity
sleep 12

shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/$1.png"; }

# Closes "... isn't responding" windows from the emulator's own apps
clear_system_window() {
  for _ in 1 2 3; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    grep -q "Close app" /tmp/ui.xml || return 0
    if grep -q "Eartide isn" /tmp/ui.xml; then echo "FATAL: Eartide is not responding"; fi
    tap "Close app" raw; sleep 3
  done
}

MISSED=0
# Taps the middle of the first element with exactly this text or description
tap() {
  [ "${2:-}" = raw ] || clear_system_window
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  local xy
  xy=$(python3 - "$1" "${2:-}" <<'PY'
import re, sys
want, how = sys.argv[1:3]
def hit(t):
    if not t: return False
    return t.startswith(want) if how == "starts" else want in t if how == "contains" else t == want
for node in re.findall(r"<node [^>]*>", open("/tmp/ui.xml", encoding="utf8").read()):
    text = re.search(r' text="([^"]*)"', node)
    desc = re.search(r' content-desc="([^"]*)"', node)
    if how and how != "raw" and "EditText" in node: continue
    if hit(text and text[1]) or hit(desc and desc[1]):
        a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
        print((a + c) // 2, (b + d) // 2)
        break
PY
)
  if [ -n "$xy" ]; then adb shell input tap $xy; else echo "not found: $1"; MISSED=$((MISSED + 1)); fi
}

clear_system_window
shot 01-welcome
tap "Get started"; shot 01b-topics 8
tap "True crime"; tap "History"; shot 01c-topics 2
tap "Continue"; shot 01d-shows 4
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
ONE=$(grep -o 'content-desc="Follow [^"]*"' /tmp/ui.xml | head -1 | sed 's/content-desc="//; s/"$//' | python3 -c 'import html,sys; print(sys.stdin.read().strip())')
echo "First suggestion: $ONE"
tap "$ONE"; shot 01e-shows 2
tap "Start with 1 show"; shot 02-home 14
tap "Podcasts"; shot 03-podcasts 8
tap "Audiobooks"; shot 04-audiobooks 3
tap "Library"; shot 05-library 3
tap "Settings"; shot 06-settings 3
tap "Appearance"; shot 07-appearance 3
tap "Dynamic"; shot 08-appearance-dynamic 3

adb shell input keyevent KEYCODE_BACK; sleep 2
tap "Sources"; shot 09-sources-empty 3
BASE="https://raw.githubusercontent.com/${GITHUB_REPOSITORY:-Daniel-ape/eartide}/main/android/test/sources"
hide_keyboard() { adb shell dumpsys input_method | grep -q "mInputShown=true" && adb shell input keyevent KEYCODE_BACK; sleep 1; }
for f in provider metadata search librivox; do
  tap "Link to a source"; sleep 2
  # Short pieces, because the emulator drops letters in long texts
  LINK="$BASE/$f.json"; [ $f = librivox ] && LINK="${BASE%android/test/sources}examples/search-librivox.json"
  echo "$LINK" | fold -w 12 | while read -r part; do adb shell input text "$part" </dev/null; sleep 0.4; done
  hide_keyboard
  tap "Add link"; sleep 1
  grep -o 'class="android.widget.EditText"[^>]*' /tmp/ui.xml | head -1
  grep -o 'text="https[^"]*"' /tmp/ui.xml | head -1
  shot "09-$f" 6
done
shot 10-sources-added 1
tap "Audiobooks"; shot 11-audiobooks-from-source 12
adb shell input swipe 540 1800 540 700; shot 11b-search-source-lists 3
adb shell input swipe 540 700 540 2100; sleep 2
# A book from the search source, and the whole book from LibriVox
tap "Search audiobooks"; sleep 2; adb shell input text "Dracula%sBram%sStoker"; shot 11c-search 12; hide_keyboard
tap "Dracula" starts; shot 11d-sources 15
grep -c "match" <(adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml)
tap "% match" contains; shot 11e-whole-book 12
tap "Start listening"; sleep 25; echo "Whole book:"; adb shell dumpsys media_session | grep -E "state=PlaybackState" | head -1
tap "Pause"; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2
shot 11f-search-kept 1; tap "Clear"; sleep 2
adb shell input swipe 540 1700 540 400; sleep 1; adb shell input swipe 540 1700 540 400; sleep 2
tap "The Art of War"; shot 12-audiobook 6
tap "Start listening"; shot 13-mini-player 20
adb shell dumpsys media_session | grep -E "state=PlaybackState" | head -2
tap "Follow"; sleep 3
adb shell dumpsys media_session | grep -E "state=PlaybackState" | head -2
tap "Home"; shot 14-home-dynamic 5
tap "始計第一"; shot 15-player 6
adb shell input keyevent KEYCODE_BACK; sleep 2; adb shell am start -n $PKG/.ui.MainActivity >/dev/null; sleep 2
tap "Podcasts"; shot 16-podcasts 5
tap "Audiobooks"; shot 17-audiobooks-again 3
adb shell input swipe 540 700 540 2100; sleep 2

# A real podcast: the first one in the US chart, played for a while
FIRST=$(curl -s https://raw.githubusercontent.com/Daniel-ape/eartide/charts/charts.json | python3 -c 'import json,sys; print(json.load(sys.stdin)["charts"]["us"][0]["t"])')
echo "Testing with: $FIRST"
tap "Podcasts"; sleep 3
tap "Top 50 in the US"; shot 18-chart 4
tap "$FIRST"; shot 19-podcast 10
tap "Follow"; sleep 2
tap "Play latest"; sleep 25
adb shell dumpsys media_session | grep -E "state=PlaybackState" | head -1
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell am start -n $PKG/.ui.MainActivity >/dev/null; sleep 2; tap "Home"; shot 20-home-following 4
tap "30 min"; shot 21-player-real 15
adb shell dumpsys media_session | grep -E "state=PlaybackState" | head -1
adb logcat -d | grep -E "Playback|ExoPlayer|AudioFocus|AudioTrack" | grep -v "	at " | cut -c1-220 | tail -25

adb logcat -d -s TopCharts:W | cut -c1-200 | grep -v "	at " | head -10

# A crash makes the job fail
if adb logcat -d | grep -A 30 "FATAL EXCEPTION" | grep -q $PKG; then
  adb logcat -d | grep -A 40 "FATAL EXCEPTION"
  exit 1
fi

if [ "$MISSED" -gt 3 ]; then echo "Too many buttons were missing ($MISSED)"; exit 1; fi
