"""يعرض نتيجة الاختبار الذاتي كملاحظات في صفحة التشغيل على GitHub."""
import re


def note(level, title, text):
    print(f"::{level} title={title}::" + text.strip()[-3900:].replace("%", "%25").replace("\r", "").replace("\n", "%0A"))


report = open("ci-out/selftest.txt", encoding="utf-8", errors="replace").read()
note("notice", "Self test", report or "empty")
if "failed=0" not in report:
    log = open("ci-out/logcat.txt", encoding="utf-8", errors="replace").read()
    note("error", "Logcat", "\n".join(line[:240] for line in log.splitlines() if not re.search(r"\tat |\bframe=", line)))

import base64, subprocess
names = ["home", "preview", "result", "files", "library", "pro"]
cmd = ["ffmpeg", "-v", "error", "-y"]
for n in names: cmd += ["-i", f"ci-out/shot_{n}.png"]
subprocess.run(cmd + ["-filter_complex", "".join(f"[{i}]scale=360:800[s{i}];" for i in range(6)) + "[s0][s1][s2]hstack=3[a];[s3][s4][s5]hstack=3[b];[a][b]vstack", "-c:v", "libwebp", "-quality", "42", "ci-out/a.webp"])
try:
    t = base64.b64encode(open("ci-out/a.webp", "rb").read()).decode()
    for j in range(0, len(t), 4000):
        k = j // 4000; print(f"::{'warning' if k < 10 else 'error' if k < 20 else 'notice'} title=img audio {k}::{t[j:j+4000]}")
except Exception as e: print("::error title=noimg::" + str(e))
