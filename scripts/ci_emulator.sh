#!/usr/bin/env bash
set -uo pipefail
app=com.mohannadsatlink.videox.debug; mkdir -p ci-out
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put system screen_off_timeout 1800000; adb logcat -c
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
timeout 1500 adb shell am instrument -w $app.test/com.mohannadsatlink.videox.SelfTest | tee ci-out/selftest.txt
adb logcat -d -s VideoX:V SelfTest:V AndroidRuntime:E ffmpeg-kit:E > ci-out/logcat.txt
# النتائج تظهر كملاحظات في صفحة التشغيل نفسها
note() { python3 - "$1" "$2" "$3" <<'P'
import sys
text = open(sys.argv[3], encoding='utf-8', errors='replace').read().strip()[-60000:] or 'empty'
print(f'::{sys.argv[1]} title={sys.argv[2]}::' + text.replace('%', '%25').replace('\r', '').replace('\n', '%0A'))
P
}
python3 -m pip -q install pillow >/dev/null 2>&1
for n in home1 home2 settings1 settings2; do python3 - $n <<'P'
import sys,base64,io
from PIL import Image
i=Image.open(f'ci-out/{sys.argv[1]}.png').convert('RGB'); i.thumbnail((420,1000)); b=io.BytesIO(); i.save(b,'WEBP',quality=60)
open(f'ci-out/{sys.argv[1]}.b64','w').write(base64.b64encode(b.getvalue()).decode())
P
note notice "shot $n" ci-out/$n.b64; done
note notice "Self test" ci-out/selftest.txt
if ! grep -q "SELFTEST passed=.* failed=0" ci-out/selftest.txt; then
  grep -vE "SelfTest" ci-out/logcat.txt | tail -n 220 | cut -c1-240 > ci-out/errors.txt; note error "Logcat" ci-out/errors.txt; exit 1
fi
