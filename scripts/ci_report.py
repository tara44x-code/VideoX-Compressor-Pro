"""يعرض نتيجة الاختبار الذاتي كملاحظات في صفحة التشغيل على GitHub."""
import re


def note(level, title, text):
    print(f"::{level} title={title}::" + text.strip()[-3900:].replace("%", "%25").replace("\r", "").replace("\n", "%0A"))


report = open("ci-out/selftest.txt", encoding="utf-8", errors="replace").read()
note("notice", "Self test", report or "empty")
if "SELFTEST" not in report:
    note("error", "Stopped after", open("ci-out/progress.txt", encoding="utf-8", errors="replace").read() or "no progress")
if "failed=0" not in report:
    log = open("ci-out/logcat.txt", encoding="utf-8", errors="replace").read()
    note("error", "Logcat", "\n".join(line[:240] for line in log.splitlines() if not re.search(r"\tat |\bframe=", line)))

import base64, os, subprocess
names = [n for n in ["folder_picker", "folder_page", "folder_result", "folder_fail"] if os.path.exists(f"ci-out/shot_{n}.png")]
cmd = ["ffmpeg", "-v", "error", "-y"]
for n in names: cmd += ["-i", f"ci-out/shot_{n}.png"]
subprocess.run(cmd + ["-filter_complex", "".join(f"[{i}]scale=-2:820[s{i}];" for i in range(len(names))) + "".join(f"[s{i}]" for i in range(len(names))) + f"hstack={len(names)}", "-c:v", "libwebp", "-quality", "34", "ci-out/a.webp"])
t = base64.b64encode(open("ci-out/a.webp", "rb").read()).decode()
for k in range(0, (len(t) + 3999) // 4000): print(f"::{'warning' if k < 10 else 'error' if k < 20 else 'notice'} title=img audio {k}::{t[k*4000:k*4000+4000]}")
