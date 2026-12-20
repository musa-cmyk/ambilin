"""Notifikasi & update: dua permintaan GET saja (meta/info.json dan rilis GitHub terbaru), tanpa pelacakan.
Gagal mengambil data = diam, pakai cache terakhir."""
import json
import re
import threading
import time
import urllib.request
from pathlib import Path

from . import config

BASE = Path(__file__).resolve().parent.parent
STATE_FILE = BASE / "standar.json"
VERSION_FILE = BASE / "VERSION"
_lock = threading.Lock()
_checking = False


# ------------------------------------------------------------------ penyimpanan lokal
def _load():
    try:
        return json.loads(STATE_FILE.read_text(encoding="utf-8"))
    except Exception:
        return {}


def _save(data):
    with _lock:
        STATE_FILE.write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")


def update_state(**kw):
    data = _load()
    data.update(kw)
    _save(data)
    return data


def installed_version():
    try:
        return VERSION_FILE.read_text(encoding="utf-8").strip() or "0.0.0"
    except Exception:
        return "0.0.0"


# ------------------------------------------------------------------ semver
def parse_version(text):
    t = (text or "").strip()
    m = re.match(r"^build-(\d+)$", t, re.I)
    if m:
        return [1, 0, int(m.group(1))]
    core = re.sub(r"^[vV]", "", t).split("-")[0].split("+")[0]
    try:
        parts = [int(p) for p in core.split(".")]
    except ValueError:
        return None
    if not parts or len(parts) > 4:
        return None
    return parts + [0] * (3 - min(len(parts), 3))


def compare(a, b):
    x, y = parse_version(a), parse_version(b)
    if x is None or y is None:
        return 0
    n = max(len(x), len(y))
    x += [0] * (n - len(x))
    y += [0] * (n - len(y))
    return (x > y) - (x < y)


def display(text):
    p = parse_version(text)
    return ".".join(map(str, p)) if p else (text or "")


# ------------------------------------------------------------------ mengambil data
def _get(url, headers=None):
    try:
        req = urllib.request.Request(url, headers={"User-Agent": f"{config.APP_NAME}/{installed_version()}", **(headers or {})})
        with urllib.request.urlopen(req, timeout=config.TIMEOUT) as r:
            return json.loads(r.read().decode("utf-8"))
    except Exception:
        return None


def refresh(force=False):
    """Ambil data baru bila sudah lewat 6 jam (atau dipaksa). Tidak pernah melempar error."""
    global _checking
    data = _load()
    now = time.time()
    if _checking or (not force and now - data.get("cek_terakhir", 0) < config.CHECK_INTERVAL):
        return
    _checking = True
    try:
        info = _get(config.INFO_URL)
        rel = _get(config.RELEASES_API, {"Accept": "application/vnd.github+json"})
        data = _load()
        if isinstance(info, dict):
            data["cache_info"] = info
        if isinstance(rel, dict):
            data["cache_rilis"] = rel
        data["cek_terakhir"] = now
        _save(data)
    finally:
        _checking = False


def refresh_async(force=False):
    threading.Thread(target=refresh, args=(force,), daemon=True).start()


# ------------------------------------------------------------------ menyusun tampilan
def _announcements(info, version):
    out = []
    for a in (info or {}).get("announcements") or []:
        if not isinstance(a, dict) or not a.get("id") or not a.get("title"):
            continue
        lo, hi = (a.get("minVersion") or "").strip(), (a.get("maxVersion") or "").strip()
        if lo and compare(version, lo) < 0:
            continue
        if hi and compare(version, hi) > 0:
            continue
        url = a.get("url") or ""
        out.append({
            "id": str(a["id"]), "type": (a.get("type") or "info").lower(), "title": a["title"],
            "body": a.get("body") or "", "url": url if url.startswith("http") else "",
            "date": a.get("date") or "", "pinned": bool(a.get("pinned")),
        })
    out.sort(key=lambda a: a["date"], reverse=True)
    out.sort(key=lambda a: a["pinned"], reverse=True)
    return out


def _release(rel, version):
    if not isinstance(rel, dict) or not rel.get("tag_name"):
        return None
    ver = display(rel["tag_name"])
    if compare(ver, version) <= 0:
        return None
    page = rel.get("html_url") or config.RELEASES_URL
    assets = [a for a in rel.get("assets") or [] if isinstance(a, dict)]
    pick = None
    for hint in config.WINDOWS_ASSET_HINTS:
        pick = next((a for a in assets if hint in (a.get("name") or "").lower()), None)
        if pick:
            break
    return {
        "version": ver, "notes": re.sub(r"[*`#]+", "", rel.get("body") or "").strip(),
        "download": (pick or {}).get("browser_download_url") or page,
        "page": page, "date": (rel.get("published_at") or "")[:10],
    }


def donation(data=None):
    d = ((data or _load()).get("cache_info") or {}).get("donation") or {}
    return {
        "saweria": d.get("saweria") or config.DEFAULT_SAWERIA,
        "trakteer": d.get("trakteer") or "",
        "github": d.get("github") or "",
        "message": d.get("message") or config.DEFAULT_DONATION_MESSAGE,
        "note": config.DONATION_NOTE,
    }


# ------------------------------------------------------------------ ajakan dukungan
def record_success():
    """Panggil setiap kali fitur inti berhasil dipakai (di sini: satu unduhan selesai)."""
    data = _load()
    update_state(jumlah_sukses=int(data.get("jumlah_sukses", 0)) + 1)


def should_nudge(data=None):
    """Muncul sekali setelah NUDGE_AFTER kali berhasil. "Nanti saja" = tanya lagi 30 hari kemudian.
    Tidak ada fitur yang dikunci di balik dukungan."""
    data = data or _load()
    if int(data.get("jumlah_sukses", 0)) < config.NUDGE_AFTER:
        return False
    choice = data.get("ajakan", "")
    if choice in ("dukung", "jangan"):
        return False
    if choice == "nanti":
        return time.time() >= data.get("ajakan_lagi", 0)
    return True


def nudge(choice):
    if choice == "nanti":
        update_state(ajakan="nanti", ajakan_lagi=time.time() + config.NUDGE_LATER_DAYS * 86400)
    elif choice in ("dukung", "jangan"):
        update_state(ajakan=choice)


def state():
    data = _load()
    version = installed_version()
    items = _announcements(data.get("cache_info"), version)
    update = _release(data.get("cache_rilis"), version)
    read = set(data.get("dibaca") or [])
    shown = set(data.get("penting_tampil") or [])
    update_id = f"update-{update['version']}" if update else None
    unread = sum(1 for a in items if a["id"] not in read) + (1 if update_id and update_id not in read else 0)
    important = next((a for a in items if a["type"] == "penting" and a["id"] not in shown), None)
    for a in items:
        a["unread"] = a["id"] not in read
    if update:
        update["unread"] = update_id not in read
        update["id"] = update_id
    return {
        "version": version, "announcements": items, "update": update, "unread": unread,
        "important": important, "checking": _checking, "last_checked": data.get("cek_terakhir", 0),
        "donation": donation(data),
        "nudge": should_nudge(data),
        "nudge_after": config.NUDGE_AFTER,
        "qr": (BASE / "static" / "qr_dukung.png").exists(),
    }


def mark_all_read():
    s = state()
    ids = set(_load().get("dibaca") or []) | {a["id"] for a in s["announcements"]}
    if s["update"]:
        ids.add(s["update"]["id"])
    update_state(dibaca=sorted(ids))


def important_seen(ann_id):
    data = _load()
    shown = set(data.get("penting_tampil") or []) | {ann_id}
    read = set(data.get("dibaca") or []) | {ann_id}
    update_state(penting_tampil=sorted(shown), dibaca=sorted(read))
