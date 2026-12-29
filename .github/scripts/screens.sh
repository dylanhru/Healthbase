#!/bin/bash
# Runs on an Android emulator in CI: installs the APK, opens every screen with demo data,
# saves screenshots to $OUT and fails if the app crashed anywhere.
set -u
OUT=${OUT:-screenshots}
PKG=app.openring
MAIN=$PKG/app.openring.ui.MainActivity
mkdir -p "$OUT"
log() { echo "== $*"; }

adb wait-for-device
adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'
adb install -r build/OpenRing.apk || exit 1
for perm in BLUETOOTH_SCAN BLUETOOTH_CONNECT POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$perm 2>/dev/null; done
# a calm status bar: 09:41, full battery, no notifications
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0941 >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null
adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 >/dev/null
adb logcat -G 8M >/dev/null 2>&1   # room for the whole run, so early lines are still there at the end
adb logcat -c
sleep 20   # let the launcher and Play services finish their start up work first

# A slow emulator sometimes shows "<app> isn't responding" for a system app (the launcher, Play
# services). It is not about this app, but it would cover every screenshot: tap "Wait" until it is gone.
system_dialog() { adb shell dumpsys window 2>/dev/null | grep -q "Application Not Responding"; }
clear_dialogs() {
  for i in 1 2 3 4 5; do
    system_dialog || return 0
    log "system dialog on screen, tapping Wait"
    adb shell uiautomator dump /sdcard/dlg.xml >/dev/null 2>&1
    b=$(adb shell cat /sdcard/dlg.xml 2>/dev/null | grep -o 'text="Wait"[^>]*bounds="[^"]*"' | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
    set -- $b
    if [ $# -eq 4 ]; then adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); else adb shell input keyevent KEYCODE_BACK; fi
    sleep 2
  done
  system_dialog && { echo "::error::a system dialog stays on screen"; DIRTY=1; }
  return 0
}
DIRTY=0
shot() {
  sleep "${2:-3}"
  clear_dialogs
  adb exec-out screencap -p > "$OUT/$1.png"
  log "shot $1 ($(stat -c %s "$OUT/$1.png") bytes)"
}
swipe_up() { adb shell input swipe 30 1700 30 500 300; sleep 1; }  # along the left margin, never a tap on a night
launch() { adb shell am start -S -W -n $MAIN "$@" >/dev/null; }

log "first start: setup"
launch
shot setup 5

log "demo data, turning the phone twice while it is prepared (issue #29)"
adb shell settings put system accelerometer_rotation 0
launch --ez demo true
adb shell settings put system user_rotation 1   # landscape: the screen is recreated
sleep 3
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
if adb shell cat /sdcard/ui.xml 2>/dev/null | grep -q -e "demo data" -e "5 weeks" -e "demo nights"; then
  log "demo progress shown again after turning"
else
  log "no demo progress on screen after turning (it may already be done)"
fi
adb shell settings put system user_rotation 0   # back to portrait for every screenshot
sleep 2
# keep any leaked window line now, before later screens can push it out of the log buffer
adb logcat -d 2>/dev/null | grep -E "has leaked window" > "$OUT/leaked.txt"
# wait for the demo to be generated and analysed (up to 3 minutes)
for i in $(seq 1 90); do
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  if adb shell cat /sdcard/ui.xml 2>/dev/null | grep -q "made up person"; then break; fi
  sleep 2
done
shot today 2

launch --ei tab 1;                          shot sleep
swipe_up;                                 shot sleep-phone 1
launch --ei tab 1; sleep 3
swipe_up; swipe_up;                       shot sleep-details 1
launch --ei tab 1 --ez analysis true --ei period 1
for i in $(seq 1 12); do swipe_up; done;  shot sleep-analysis 2
launch --ei tab 2;                          shot readiness
swipe_up;                                 shot readiness-stress 1
launch --ei tab 3;                          shot activity
# third demo day: the note that the weekly parts are based on 3 days so far (issue #44)
launch --ei tab 3 --es day "$(date -d '32 days ago' +%F)"
# two slow swipes (no fling, about 1700 px): the note sits just above Contributors
adb shell input swipe 30 1700 30 850 1500; adb shell input swipe 30 1700 30 850 1500
shot activity-first-days 1
launch --ei tab 4;                          shot body
swipe_up;                                 shot body-pressure 1
swipe_up;                                 shot body-trends 1
launch --ei tab 5;                          shot screen
swipe_up;                                 shot screen-hours 1
swipe_up; swipe_up;                       shot screen-habits 1
swipe_up; swipe_up;                       shot screen-gaming 1
for i in $(seq 1 3); do swipe_up; done;   shot screen-clock 1
for i in $(seq 1 6); do swipe_up; done;   shot screen-apps 1
launch --ei tab 7;                          shot caffeine
launch --ei tab 10;                         shot food
swipe_up;                                 shot food-same-meal 1
launch --ei tab 10 --ez food true;             shot food-form 2
launch --ei tab 8;                          shot live
launch --ei tab 9;                          shot train
swipe_up;                                 shot train-more 1
launch --ei tab 9; sleep 2
swipe_up;                                 shot train-calendar 1
swipe_up; swipe_up; swipe_up;             shot train-progress 1
launch --ei tab 9 --ei train_view 1;       shot train-warmup
launch --ei tab 9 --ei train_view 1 --ei train_page 0; shot train-summary
launch --ei tab 9 --ei train_view 1 --ei train_page 2; shot train-workout
# the first exercise photo, opened full screen
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
set -- $(adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep 'content-desc="Open photo' | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
if [ $# -eq 4 ]; then
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); shot train-photo 2
  adb shell input swipe 540 900 540 2000 250; sleep 1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  if adb shell cat /sdcard/ui.xml 2>/dev/null | grep -q "Pull down to close"; then echo "::error::pulling the picture down did not close it"; exit 1; fi
else
  log "no exercise photo found to open"
fi
launch --ei tab 9 --ei train_view 2;       shot train-library
# a workout of a day that is over, and a planned day
launch --ei tab 9 --ei train_view 1 --es day "$(date -d 'yesterday' +%F)"; shot train-past
on_screen() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null | grep -q "text=\"$1\""; }
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  set -- "$1" $(adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep "text=\"$1\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  if [ $# -eq 5 ]; then adb shell input tap $(( ($2 + $4) / 2 )) $(( ($3 + $5) / 2 )); else echo "::error::no '$1' on screen"; exit 1; fi
}
tap_desc() {   # an icon by its description
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  set -- "$1" $(adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep "content-desc=\"$1\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  if [ $# -eq 5 ]; then adb shell input tap $(( ($2 + $4) / 2 )) $(( ($3 + $5) / 2 )); else echo "::error::no '$1' on screen"; exit 1; fi
}
# scrolls down until something with this text or description is on screen, then taps it
spot="540 1200"
TALL=$(adb shell wm size | tr -d '\r' | grep -o '[0-9]*$' | tail -1)
find_tap() {   # find_tap text [sheet]: a sheet covers the footer, and a swipe beside it would close it
  low= sheet=${2:-}
  for i in 1 2 3 4 5 6 7 8; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    set -- "$1" $(adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep -E "(text|content-desc)=\"$1\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
    if [ $# -eq 5 ]; then
      y=$(( ($3 + $5) / 2 ))
      # low on the screen the floating footer can lie over it: scroll a little first, and tap once it no longer moves
      if [ $y -lt $(( TALL * 78 / 100 )) ] || [ "$y" = "$low" ] || [ -n "$sheet" ]; then spot="$(( ($2 + $4) / 2 )) $y"; adb shell input tap $spot; return; fi
      low=$y
      adb shell input swipe 30 1400 30 900 600; sleep 1
      continue
    fi
    swipe_up
  done
  echo "::error::no '$1' found"; DIRTY=1
}
find_tap "Set 1 of [^\"]*, change";        shot train-wheel 2
adb shell input keyevent KEYCODE_BACK
find_tap "Set 1 of Back squat[^\"]*, change"; shot train-weight 2
adb shell input keyevent KEYCODE_BACK
launch --ei tab 9 --ei train_view 1 --ei train_page 2; sleep 2
find_tap "Version [0-9][^\"]*";           shot train-versions 2
find_tap "Harder version" sheet;          shot train-versions-next 2
adb shell input keyevent KEYCODE_BACK
launch --ei tab 9 --ei train_view 1 --ei train_page 2; sleep 2
find_tap "Change to another workout";     shot train-change 2
adb shell input keyevent KEYCODE_BACK
# the workout of today: single sets, the wheel and the timer
launch --ei tab 9 --ei train_view 1; sleep 2
if on_screen "Back"; then echo "::error::the footer of a workout still has Back"; exit 1; fi
tap_text "Exercises"; sleep 2
swipe_up; swipe_up;                       shot train-sets 1
launch --ei tab 9 --ei train_view 1 --ei train_page 2; sleep 2
find_tap "Timer for [^\"]*";              shot train-timer 2
find_tap "Start set [0-9]*" sheet; sleep 9; adb shell input tap $spot; shot train-timer-ask 1   # Stop is where Start was; a running clock cannot be searched
find_tap "Save set 1 and rest" sheet;     shot train-rest 2
adb shell input keyevent KEYCODE_BACK
launch --ei tab 9 --ei train_view 3;       shot train-goal
launch --ei tab 9; sleep 2
find_tap "[0-9]+ exercises?, one by one[^\"]*"; shot train-review 1
launch --ei tab 10; sleep 3; find_tap "Day before"; shot food-day-before 3
swipe_up;                                 shot food-day-review 1
launch --ei tab 10; sleep 3; find_tap "Why and how"; shot food-why 1
launch --ei tab 1; sleep 3; swipe_up;       shot sleep-nap 1
launch --ei tab 11;                         shot feedback 1
find_tap "Make the sleep page shorter"; sleep 1; shot feedback-open 1
find_tap "Delete"; sleep 1;                 shot feedback-delete 1
launch --ei tab 0; sleep 3; find_tap "Say what you ate[^\"]*"; shot today-tell 1
# the bar after logging, and its Undo
launch --ei tab 7; sleep 2
tap_text "Log a drink"; sleep 1
tap_text "Double espresso";               shot snack 1
tap_text Undo;                            shot snack-undo 0
on_screen "Taken back." || { echo "::error::Undo gave no message"; exit 1; }
# the message alone proves nothing: the drink must be gone from the page too
shot snack-undone 3
on_screen Caffeine || { echo "::error::the Caffeine page is gone after Undo"; exit 1; }
if on_screen "[^\"]*stands at 126 mg[^\"]*"; then echo "::error::the drink is still counted after Undo"; exit 1; fi
launch --ei tab 9 --ei train_view 1 --es day "$(date -d '2 days' +%F)"; shot train-planned
launch --ei tab 0; sleep 2
tap_text More;                            shot more 2
# a short pull leaves a sheet open, a long one closes it
adb shell input swipe 540 1500 540 1620 600; sleep 1
on_screen "Sync now" || { echo "::error::a short pull closed the sheet"; exit 1; }
adb shell input swipe 540 1300 540 2100 250; sleep 1
if on_screen "Sync now"; then echo "::error::pulling the sheet down did not close it"; exit 1; fi
# pulling the page down shows the sign (the demo has nothing to sync)
adb shell input swipe 540 700 540 1500 4000 & sleep 3; shot pull 0; wait $!; sleep 4
tap_desc "Log something";                  shot log-sheet 2
tap_text "Write a note";                  shot log-tell 3
adb shell input keyevent KEYCODE_BACK; sleep 1
if on_screen "Send"; then adb shell input keyevent KEYCODE_BACK; sleep 1; fi
tap_desc "Log something"; sleep 2
tap_text "Food or drink";                 shot log-food 3
adb shell input keyevent KEYCODE_BACK; sleep 1
if on_screen "Log food or drink"; then adb shell input keyevent KEYCODE_BACK; sleep 1; fi  # the first back only closed the keyboard
tap_desc "Log something"; sleep 2
tap_text "Blood pressure";                shot log-pressure 2
adb shell input keyevent KEYCODE_BACK; sleep 1
if on_screen "Measured now"; then adb shell input keyevent KEYCODE_BACK; sleep 1; fi
# the microphone of every page; the emulator hears nothing, so this shows the open note and what it says then
adb shell pm grant $PKG android.permission.RECORD_AUDIO
sleep 1; tap_desc "Speak";                shot speak 3
adb shell input keyevent KEYCODE_BACK; sleep 1
# the round plus logs anything, also from a page with its own button
launch --ei tab 9; sleep 2
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
set -- $(adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep 'content-desc="Log something"' | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
if [ $# -ne 4 ]; then echo "::error::no plus button on Train"; exit 1; fi
adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); shot log-anywhere 2
on_screen "Your weight" || { echo "::error::the plus button did not open the log list"; exit 1; }
adb shell input keyevent KEYCODE_BACK
launch --ei tab 9 --ei train_view 1 --es day "$(date -d 'yesterday' +%F)"; sleep 2
tap_text "Add exercise";                  shot train-add 2
adb shell input keyevent KEYCODE_BACK
# a swipe to the right goes a day back and to the left forward again; the calendar turns its month
launch --ei tab 0; sleep 2
adb shell input swipe 200 900 900 900 250; sleep 3
shot today-swiped 1
tap_text "Yesterday[^\"]*";                 shot day-picker 2
adb shell input keyevent KEYCODE_BACK; sleep 1
# back returns to the day before this one, forward to this one, and Today is one tap away
tap_desc "Back to the page before"; sleep 3
on_screen "Today .*" || { echo "::error::back did not return to today"; exit 1; }
tap_desc "Forward to the next page"; sleep 3
on_screen "Yesterday .*" || { echo "::error::forward did not return to yesterday"; exit 1; }
tap_text Today; sleep 3
on_screen "Today .*" || { echo "::error::Today did not lead to today"; exit 1; }
adb shell input swipe 200 900 900 900 250; sleep 3; adb shell input swipe 900 900 200 900 250; sleep 3
on_screen "Today .*" || { echo "::error::the swipe did not return to today"; exit 1; }
launch --ei tab 9; sleep 2; swipe_up
next=$(date -d "$(date +%Y-%m-15) 1 month" '+%B %Y')
adb shell input swipe 900 1400 200 1400 250; sleep 2
on_screen "$next" || { log "the month did not turn, swiping once more"; adb shell input swipe 900 1400 200 1400 250; sleep 2; }  # a slow emulator can lose a swipe
shot train-calendar-swiped 1; tap_text "$next"
adb shell input swipe 200 1400 900 1400 250; sleep 1
launch --ei tab 9; sleep 2; swipe_up
tap_text 1;                               shot train-day 2
adb shell input keyevent KEYCODE_BACK
launch --es settings top;                   shot settings
tap_text "Search settings"; adb shell input text calender; shot settings-search 2
on_screen "MORNING APPOINTMENTS" || { echo "::error::the settings search did not find the calendar card"; exit 1; }
launch --es settings stages;                shot settings-stage-detail
# a made up calendar: the appointment at 8:00 counts, the one at 7:00 is marked as free
Z=$(adb shell getprop persist.sys.timezone | tr -d '\r'); Z=${Z:-UTC}
D=$(TZ=$Z date -d "$(TZ=$Z date -d '4 hours ago' +%F) 1 day" +%F)
C=content://com.android.calendar
adb shell "content insert --uri '$C/calendars?caller_is_syncadapter=true&account_name=test&account_type=LOCAL' --bind account_name:s:test --bind account_type:s:LOCAL --bind name:s:test --bind calendar_displayName:s:test --bind ownerAccount:s:test --bind calendar_access_level:i:700 --bind visible:i:1 --bind sync_events:i:1"
CAL=$(adb shell "content query --uri $C/calendars --projection _id --where \"account_name='test'\"" | grep -o '_id=[0-9]*' | head -1 | cut -d= -f2)
event() {
  T=$(TZ=$Z date -d "$D $1" +%s)
  adb shell "content insert --uri $C/events --bind calendar_id:i:$CAL --bind title:s:$2 --bind dtstart:l:${T}000 --bind dtend:l:$((T + 1800))000 --bind eventTimezone:s:$Z --bind availability:i:$3"
}
event 07:00 Free 1; event 08:00 Dentist 0
adb shell pm grant $PKG android.permission.READ_CALENDAR
launch --es settings calendar; sleep 3
tap_text "Get up in time for my calendar"; shot settings-calendars 3
tap_text Save; sleep 2
launch --es settings calendar;            shot settings-calendar
launch --es settings car;                 shot settings-car
on_screen "8:00 am Dentist" || { echo "::error::the first appointment of the morning was not found"; exit 1; }
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null || true
launch --es settings bed;                   shot settings-bed
tap_text "Save reminder";                 shot settings-saved 1
tap_text "Show me the reminder now"; sleep 6
adb shell dumpsys notification --noredact | grep -q "Be in bed by" || { echo "::error::the bedtime reminder did not show"; exit 1; }
adb shell cmd statusbar expand-notifications; shot bed-reminder 2
adb shell cmd statusbar collapse; sleep 1
launch --es settings screen;                shot settings-screen-time
launch --es settings games;                 shot settings-games
# Find my ring (issue #74): in demo a made up signal fills the meter, a made up walk shows the
# mini map with the circle, and (finder_turn) a made up turn shows the arrow
launch --ez finder true;                    shot finder 4
swipe_up; swipe_up;                       shot finder-walk 2
launch --ez finder true --ez finder_turn true; sleep 3
swipe_up; swipe_up;                       shot finder-turn 2

adb logcat -d > "$OUT/logcat.txt"
if grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && grep -A3 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "$PKG"; then
  echo "::error::Healthbase crashed on the emulator"
  grep -A30 "FATAL EXCEPTION" "$OUT/logcat.txt"
  exit 1
fi
log "no crashes"
# a screen closed with its dialog still open (issue #29: the demo progress after turning the phone)
grep -E "has leaked window" "$OUT/logcat.txt" >> "$OUT/leaked.txt"
if grep -q "app\.openring\." "$OUT/leaked.txt"; then
  echo "::error::Healthbase left a dialog behind on a closed screen"
  grep "app\.openring\." "$OUT/leaked.txt" | head -20
  grep -A8 -E "has leaked window" "$OUT/logcat.txt" | head -40
  exit 1
fi
log "no leaked dialogs"
if [ "$DIRTY" = 1 ]; then
  echo "::error::some screenshots show a system dialog; not publishing them as README pictures"
  exit 1
fi
