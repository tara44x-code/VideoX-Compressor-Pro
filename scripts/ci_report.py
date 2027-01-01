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
