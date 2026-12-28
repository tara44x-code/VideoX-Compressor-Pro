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
subprocess.run(["ffmpeg","-v","error","-y","-i","ci-out/shot_audio.png","-vf","scale=440:-2","-c:v","libwebp","-quality","50","ci-out/a.webp"])
t = base64.b64encode(open("ci-out/a.webp","rb").read()).decode()
for j in range(0, len(t), 4000): print(f"::warning title=img audio {j//4000}::{t[j:j+4000]}")
