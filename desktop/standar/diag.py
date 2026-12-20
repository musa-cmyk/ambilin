"""Catatan masalah lokal untuk laporan bug. Tetap di komputer pengguna; tidak ada yang dikirim
kecuali pengguna sendiri menyalin atau membuka Issue GitHub. Link disimpan tanpa bagian ?query."""
import platform
import re
import threading
import time
import traceback
import urllib.parse
from pathlib import Path

from . import config, core

LOG_FILE = Path(__file__).resolve().parent.parent / "diagnostik.log"
MAX_BYTES = 120_000
_lock = threading.Lock()
_extra = lambda: {}  # noqa: E731


def set_extra(fn):
    global _extra
    _extra = fn


def clean_links(text):
    return re.sub(r"(https?://[^\s?#\"']+)[?#][^\s\"']*", r"\1", str(text))


def log(tag, message, exc=None):
    try:
        line = f"[{time.strftime('%Y-%m-%d %H:%M:%S')}] {tag}: {clean_links(message)}"
        if exc is not None:
            tb = traceback.format_exception(type(exc), exc, exc.__traceback__)[-6:]
            line += "\n    " + "    ".join(clean_links(t) for t in tb).rstrip()
        with _lock:
            with LOG_FILE.open("a", encoding="utf-8") as f:
                f.write(line + "\n")
            if LOG_FILE.stat().st_size > MAX_BYTES:
                keep = LOG_FILE.read_text(encoding="utf-8")[-MAX_BYTES // 2:]
                LOG_FILE.write_text(keep.split("\n", 1)[-1], encoding="utf-8")
    except Exception:
        pass


def clear():
    try:
        LOG_FILE.unlink(missing_ok=True)
    except Exception:
        pass


def report(max_log=12_000):
    lines = [
        f"Aplikasi : {config.APP_NAME} v{core.installed_version()} (laptop)",
        f"Sistem   : {platform.system()} {platform.release()} · Python {platform.python_version()}",
    ]
    try:
        for k, v in (_extra() or {}).items():
            lines.append(f"{k:<9}: {v}")
    except Exception:
        pass
    lines.append("")
    try:
        log_text = LOG_FILE.read_text(encoding="utf-8")
    except Exception:
        log_text = ""
    if not log_text.strip():
        lines.append("(Belum ada catatan masalah.)")
    else:
        lines.append("Catatan masalah terbaru:")
        lines.append(("…\n" + log_text[-max_log:].split("\n", 1)[-1]) if len(log_text) > max_log else log_text)
    return "\n".join(lines).rstrip()


def issue_url():
    body = ("Ceritakan singkat apa yang terjadi dan link yang dicoba (boleh disamarkan):\n\n\n---\n```\n"
            + report(5_000) + "\n```")
    q = urllib.parse.urlencode({"title": f"Laporan masalah {config.APP_NAME} (laptop)", "body": body})
    return f"{config.REPO_URL}/issues/new?{q}"
