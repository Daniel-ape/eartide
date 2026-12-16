#!/usr/bin/env bash
# Runs the tests on a simulator: bash test.sh iPhone | iPad
set -uo pipefail
UDID=$(xcrun simctl list devices available -j | KIND="$1" python3 -c '
import json, os, sys
kind = os.environ["KIND"]
devs = [d for rt, ds in sorted(json.load(sys.stdin)["devices"].items()) if "iOS" in rt for d in ds if d["name"].startswith(kind)]
want = [d for d in devs if "Pro" in d["name"] and "Max" not in d["name"]] if kind == "iPhone" else [d for d in devs if "Pro" in d["name"] and "11" in d["name"]]
d = (want or devs)[-1]
print(d["udid"]); print(d["name"], file=sys.stderr)')
xcrun simctl boot "$UDID" || true
xcrun simctl bootstatus "$UDID" -b
xcrun simctl ui "$UDID" appearance dark || true
xcrun simctl spawn "$UDID" defaults write com.apple.keyboard.preferences DidShowContinuousPathIntroduction -bool true || true
xcrun simctl status_bar "$UDID" override --time "9:41" --batteryState charged --batteryLevel 100 --wifiBars 3 || true
xcodebuild test -project Eartide.xcodeproj -scheme Eartide -destination "id=$UDID" -derivedDataPath build CODE_SIGNING_ALLOWED=NO 2>&1 \
  | tee test.log | grep -E "error:|Test Case|PLAYING|BUILD|TEST"
