#!/system/bin/sh
# Device-side demo sequence. Push to /sdcard/sequence.sh and run it in the
# FOREGROUND of `adb shell` while screenrecord is capturing.
# See docs/demo-recording.md for the motion this produces.
LOG=/sdcard/demo_taps.log
: > $LOG
mark(){ echo "$(date +%s.%N) $1" >> $LOG; }
sd(){ sendevent /dev/input/event4 1 $1 1; sendevent /dev/input/event4 0 0 0; sendevent /dev/input/event4 1 $1 0; sendevent /dev/input/event4 0 0 0; }
ok(){ mark OK; input keyevent 23; }
bk(){ mark BACK; input keyevent 4; }
hm(){ mark HOME; input keyevent 3; }
left(){ mark LEFT; sd 105; }
right(){ mark RIGHT; sd 106; }
up(){ mark UP; sd 103; }
down(){ mark DOWN; sd 108; }
cur(){ dumpsys window | grep -m1 mCurrentFocus; }
waitfor(){ i=0; while [ $i -lt ${2:-20} ]; do cur | grep -q "$1" && return 0; sleep 0.4; i=$((i+1)); done; return 1; }
waitdream(){ i=0; while [ $i -lt 60 ]; do dumpsys power | grep -m1 -q "mWakefulness=Dreaming" && return 0; sleep 0.5; i=$((i+1)); done; return 1; }

sleep 2
up; up
sleep 1
# 1) Kapil 2s -> home
ok
sleep 2
bk
sleep 1
# 2) tiles 1s each till ADD, sudden return home
down
sleep 1
left; left; left
sleep 1
right; sleep 1
right; sleep 1
right; sleep 1
right; sleep 1
right; sleep 1
left; left; left; left; left
sleep 2
# 3) MENU: every option launched, 1s idle, HOME out
down
ok
sleep 1.5
up
ok
sleep 3
mark ALLAPPS_SHOWN
hm
sleep 1.5
down
ok
sleep 1.5
up; down
sleep 0.8
ok
waitfor "settings" 25
mark SETTINGS_SHOWN
sleep 1
hm
sleep 1.5
down
ok
sleep 1.5
up; down; down
sleep 0.8
ok
waitfor "eddy.dream" 25
mark PICKER_SHOWN
sleep 1
hm
sleep 1.5
# 4) Eddy dream: wait until actually dreaming, play whole 8s clip, then home
settings put system screen_off_timeout 4000
mark DREAMSET
waitdream
mark DREAMSTART
sleep 8.6
input keyevent 224
hm
sleep 1
settings put system screen_off_timeout 65000
mark TIMEOUTRESTORED
waitfor "tvlauncher" 15
sleep 1.5
# 5) About: voiceover once, stay to the end, then home 2s
up; up
right
ok
mark ABOUT_OPEN
sleep 23
bk
sleep 2
mark DONE
