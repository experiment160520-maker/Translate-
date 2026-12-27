#!/usr/bin/env bash
# Runs on a virtual phone: engine tests first, then a real screen-translation session.
set -uxo pipefail
APP=app.kotobalens
OUT=emulator-results
mkdir -p $OUT
adb logcat -G 16M
adb logcat -c
# The slow virtual phone's home screen sometimes stops responding; its error box would cover the app.
adb shell settings put global hide_error_dialogs 1

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

# Copy the model in two steps and make sure that every byte arrived.
adb push "$MODEL" /data/local/tmp/translator.gguf
adb shell chmod 644 /data/local/tmp/translator.gguf
adb shell "run-as $APP mkdir -p files/models"
adb shell "run-as $APP cp /data/local/tmp/translator.gguf files/models/translator.gguf"
adb shell rm /data/local/tmp/translator.gguf
adb shell "run-as $APP ls -l files/models"
SIZE=$(adb shell "run-as $APP stat -c %s files/models/translator.gguf" | tr -d '\r')
[ "$SIZE" = "$(stat -c %s "$MODEL")" ] || { echo "MODEL COPY IS INCOMPLETE"; exit 1; }

adb push "$FAST_MODEL" /data/local/tmp/fast.gguf
adb shell chmod 644 /data/local/tmp/fast.gguf
adb shell "run-as $APP cp /data/local/tmp/fast.gguf files/models/fast.gguf"
adb shell rm /data/local/tmp/fast.gguf
SIZE=$(adb shell "run-as $APP stat -c %s files/models/fast.gguf" | tr -d '\r')
[ "$SIZE" = "$(stat -c %s "$FAST_MODEL")" ] || { echo "FAST MODEL COPY IS INCOMPLETE"; exit 1; }

adb shell am instrument -w $APP.test/androidx.test.runner.AndroidJUnitRunner | tee $OUT/tests.txt
adb exec-out "run-as $APP cat files/book-test.jpg" > $OUT/book.png

# Grant what a person would grant by tapping through Android's screens.
adb shell appops set $APP SYSTEM_ALERT_WINDOW allow
adb shell appops set $APP PROJECT_MEDIA allow
adb shell pm grant $APP android.permission.POST_NOTIFICATIONS

# Finds the middle of the on-screen element with this text.
centre() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  adb shell cat /sdcard/ui.xml | python3 -c '
import re, sys
xml = sys.stdin.read()
m = re.search(r"text=\"" + re.escape(sys.argv[1]) + r"\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", xml)
if m:
    a, b, c, d = map(int, m.groups())
    print((a + c) // 2, (b + d) // 2)
' "$1"
}
shot() { adb exec-out screencap -p > $OUT/$1.png; }

adb shell am start -W -n $APP/.MainActivity
sleep 8
shot home
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
adb shell input tap $(centre "Start screen translation")
sleep 5

# The bubble starts at the right edge, one third of the way down.
read W H <<< "$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | tr x ' ')"
D=$(adb shell wm density | grep -o '[0-9]*' | tail -1)
BX=$((W - 38 * D / 160))
BY=$((H / 3 + 26 * D / 160))

for PAGE in game manga; do
  adb shell am start -W -n $APP.test/$APP.PageActivity --activity-clear-task --es page $PAGE.png
  sleep 4
  adb shell input tap $BX $BY
  sleep 90
  shot $PAGE
done
# Hold the bubble to see the menu.
adb shell input swipe $BX $BY $BX $BY 900
sleep 2
shot menu

adb shell dumpsys activity services $APP | grep -E "ServiceRecord|isForeground" || true
adb logcat -d | grep -E "KOTOBATEST|FATAL EXCEPTION| E AndroidRuntime| F DEBUG|UnsatisfiedLink" | tail -150 > $OUT/log.txt
cat $OUT/log.txt
grep -q "^OK (" $OUT/tests.txt || { echo "ENGINE TESTS FAILED"; exit 1; }
! grep -q "FATAL EXCEPTION" $OUT/log.txt || { echo "THE APP CRASHED"; exit 1; }
