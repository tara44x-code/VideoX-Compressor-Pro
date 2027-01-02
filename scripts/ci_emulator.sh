#!/usr/bin/env bash
set -uo pipefail
app=com.mohannadsatlink.videox.debug; mkdir -p ci-out
# أي أمر يعلّق يُقطع، حتى يظهر السبب بدل انتظار ساعة
adb() { timeout 120 adb "$@"; }
adb install -r -g app/build/outputs/apk/preview/app-preview.apk
adb install -r -g app/build/outputs/apk/androidTest/preview/app-preview-androidTest.apk
adb shell settings put system screen_off_timeout 1800000; adb logcat -c
for f in land port; do adb push app/src/androidTest/assets/$f.mp4 /sdcard/Movies/ >/dev/null; done
adb shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null 2>&1
shot() { adb exec-out screencap -p > "ci-out/$1.png"; }
tap() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb exec-out cat /sdcard/ui.xml > ci-out/ui.xml
  python3 - "$1" <<'P' | xargs -r adb shell input tap
import re,sys
m=re.search(r'text="[^"]*'+re.escape(sys.argv[1])+r'[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',open('ci-out/ui.xml',encoding='utf-8').read())
if m: a,b,c,d=map(int,m.groups()); print((a+c)//2,(b+d)//2)
P
}
adb shell am start -W -n $app/com.mohannadsatlink.videox.MainActivity; sleep 5; shot home1; sleep 1; shot home2
adb shell input swipe 500 1500 500 200 300; sleep 2; tap "الإعدادات ومعلومات"; sleep 3; shot settings1; adb shell input swipe 500 1500 500 200 300; sleep 2; shot settings2
timeout 1400 adb logcat -v time -s SelfTest:V > ci-out/progress.txt &
timeout 1200 adb shell am instrument -w $app.test/com.mohannadsatlink.videox.SelfTest | tee ci-out/selftest.txt
for n in home preview result files library pro trim split gif images settings home_1080 home_1504 home_720 portrait trim_new trim_options folder_picker folder_page folder_result folder_save folder_fail trim_result trim_fail cutter cutter_zoom cutter_fail audio hdr; do adb pull /sdcard/Android/data/$app/files/shot_$n.png ci-out/ >/dev/null 2>&1; done
adb logcat -d -s VideoX:V SelfTest:V AndroidRuntime:E ffmpeg-kit:E > ci-out/logcat.txt
python3 scripts/ci_report.py
grep -q "SELFTEST passed=.* failed=0" ci-out/selftest.txt
