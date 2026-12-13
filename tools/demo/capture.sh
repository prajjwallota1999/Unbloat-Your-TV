#!/bin/bash
# Host-side capture harness: starts screenrecord, runs the device sequence in
# the foreground, stops the recorder and pulls the raw take.
#   ./capture.sh <tv-ip> [outfile]
# See docs/demo-recording.md.
set -u
TV="${1:?usage: capture.sh <tv-ip> [outfile]}"
OUT="${2:-raw.mp4}"
SER="$TV:5555"
D="$(cd "$(dirname "$0")" && pwd)"

adb connect "$SER" >/dev/null 2>&1
adb -s "$SER" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
adb -s "$SER" shell settings put system screen_off_timeout 65000
adb -s "$SER" shell am force-stop dev.sks.tvlauncher; sleep 1
adb -s "$SER" shell am start -n dev.sks.tvlauncher/.HomeActivity >/dev/null 2>&1; sleep 4

adb -s "$SER" push "$D/sequence.sh" /sdcard/sequence.sh >/dev/null
adb -s "$SER" shell rm -f /sdcard/raw.mp4 /sdcard/demo_taps.log

# 720p is the only size that reaches real 60 fps on this TV.
adb -s "$SER" shell "screenrecord --time-limit 180 --size 1280x720 --bit-rate 30M /sdcard/raw.mp4 </dev/null >/dev/null 2>&1 &"
sleep 2
adb -s "$SER" shell ps -A 2>/dev/null | grep -q screenrecord \
  && echo "recording" || { echo "RECORDER NOT RUNNING"; exit 1; }

# Foreground on purpose: backgrounding lets two instances interleave.
adb -s "$SER" shell "sh /sdcard/sequence.sh"

adb -s "$SER" shell "pkill -INT screenrecord"; sleep 4
adb -s "$SER" shell settings put system screen_off_timeout 65000
adb -s "$SER" shell settings get system screen_off_timeout
adb -s "$SER" exec-out cat /sdcard/demo_taps.log > "${OUT%.mp4}_taps.log" 2>/dev/null
adb -s "$SER" pull /sdcard/raw.mp4 "$OUT"
ls -l "$OUT"
