"""
Ambilin — versi laptop
Unduh video, audio, dan gambar dari YouTube, TikTok, Instagram, Facebook,
Pinterest, dan Telegram (kanal publik). Mesin: yt-dlp + gallery-dl.
Jalankan lewat Jalankan.bat (Windows) atau: python app.py
"""
import json
import os
import re
import shutil
import socket
import subprocess
import sys
import threading
import time
import uuid
import webbrowser
import zipfile
from pathlib import Path

from flask import Flask, abort, jsonify, render_template, request, send_file

import yt_dlp
from yt_dlp.utils import DownloadCancelled

import standar

APP_NAME = "Ambilin"
PORT = int(os.environ.get("SD_PORT", "8765"))
BASE = Path(__file__).resolve().parent
TMP_DIR = BASE / "_tmp"
BIN_DIR = BASE / "bin"
COOKIES_FILE = BASE / "cookies.txt"
SETTINGS_FILE = BASE / "settings.json"
HISTORY_FILE = BASE / "riwayat.json"

# Program di folder Scripts venv (mis. deno untuk YouTube) ikut terbaca
os.environ["PATH"] = str(Path(sys.executable).parent) + os.pathsep + os.environ.get("PATH", "")

# Versi installer (EXE) membawa Python sendiri di folder "python".
EMBEDDED = (BASE / "python" / "python.exe").exists() and Path(sys.executable).resolve().parent == (BASE / "python").resolve()
if EMBEDDED:
    _deno = next((p.parent for p in (BASE / "python").rglob("deno.exe")), None)
    if _deno:
        os.environ["PATH"] = str(_deno) + os.pathsep + os.environ["PATH"]


def self_update():
    """Versi installer: perbarui mesin unduh di latar belakang (dipakai mulai pembukaan berikutnya)."""
    if not EMBEDDED or os.environ.get("AMBILIN_NO_SELF_UPDATE"):
        return

    def run():
        try:
            r = subprocess.run([sys.executable, "-m", "pip", "install", "-q", "-U", "--disable-pip-version-check",
                                "--no-warn-script-location", "yt-dlp[default]", "gallery-dl"],
                               capture_output=True, text=True, timeout=600, **no_window())
            if r.returncode != 0:
                standar.diag.log("PEMBARUAN", "Gagal memperbarui mesin unduh: " + (r.stderr or r.stdout)[-400:])
        except Exception as e:  # noqa: BLE001
            standar.diag.log("PEMBARUAN", f"Gagal memperbarui mesin unduh: {e}")

    threading.Thread(target=run, daemon=True).start()

PLATFORMS = [
    ("youtube", "YouTube", r"(youtube\.com|youtu\.be|youtube-nocookie\.com)"),
    ("tiktok", "TikTok", r"(tiktok\.com)"),
    ("instagram", "Instagram", r"(instagram\.com|instagr\.am)"),
    ("facebook", "Facebook", r"(facebook\.com|fb\.watch|fb\.com)"),
    ("x", "X", r"(^|[/.])(twitter|x)\.com/|//t\.co/"),
    ("pinterest", "Pinterest", r"(pinterest\.[a-z.]+|pin\.it)"),
    ("telegram", "Telegram", r"(t\.me|telegram\.me|telegram\.dog)"),
]

VIDEO_LADDER = [2160, 1440, 1080, 720, 480, 360, 240, 144]

app = Flask(__name__)
app.register_blueprint(standar.bp)
JOBS = {}
JOBS_LOCK = threading.Lock()
HISTORY_LOCK = threading.Lock()


# ---------------------------------------------------------------- utilitas
def detect_platform(url):
    for key, name, pattern in PLATFORMS:
        if re.search(pattern, url, re.I):
            return key, name
    return "lain", "Lainnya"


def default_download_dir():
    return str(Path.home() / "Downloads" / "Ambilin")


def load_settings():
    data = {"download_dir": default_download_dir(), "cookies_browser": ""}
    try:
        data.update(json.loads(SETTINGS_FILE.read_text(encoding="utf-8")))
    except Exception:
        pass
    return data


def save_settings(data):
    SETTINGS_FILE.write_text(json.dumps(data, indent=2, ensure_ascii=False), encoding="utf-8")


def load_history():
    try:
        return json.loads(HISTORY_FILE.read_text(encoding="utf-8"))
    except Exception:
        return []


def add_history(item):
    with HISTORY_LOCK:
        items = load_history()
        items.insert(0, item)
        HISTORY_FILE.write_text(json.dumps(items[:60], indent=2, ensure_ascii=False), encoding="utf-8")


def find_ffmpeg():
    exe = "ffmpeg.exe" if os.name == "nt" else "ffmpeg"
    local = BIN_DIR / exe
    if local.exists():
        return str(local)
    found = shutil.which("ffmpeg")
    if found:
        return found
    try:
        import imageio_ffmpeg

        src = imageio_ffmpeg.get_ffmpeg_exe()
        BIN_DIR.mkdir(exist_ok=True)
        shutil.copy2(src, local)
        return str(local)
    except Exception:
        return None


FFMPEG = find_ffmpeg()


def is_local_request():
    return request.remote_addr in ("127.0.0.1", "::1", "localhost")


def lan_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return None


def clean_error(err):
    msg = re.sub(r"\x1b\[[0-9;]*m", "", str(err))
    msg = msg.replace("ERROR: ", "").strip()
    low = msg.lower()
    if "login" in low or "cookies" in low or "rate-limit" in low or "private" in low:
        return ("Konten ini butuh login atau sedang dibatasi platform. "
                "Buka Pengaturan, pilih browser tempat Anda login (disarankan Firefox), "
                "atau taruh file cookies.txt di folder aplikasi.")
    if "unsupported url" in low:
        return "Link ini belum didukung. Pastikan link mengarah ke satu postingan/video."
    if "no video formats" in low:
        return "Tidak ada video di link ini (mungkin postingan foto)."
    if "unable to download" in low or "timed out" in low or "getaddrinfo" in low:
        return "Gagal terhubung. Periksa koneksi internet, lalu coba lagi."
    return msg[:400]


def base_opts():
    s = load_settings()
    opts = {
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "socket_timeout": 30,
        "retries": 5,
        "fragment_retries": 5,
        "windowsfilenames": True,
        "concurrent_fragment_downloads": 4,
    }
    if FFMPEG:
        opts["ffmpeg_location"] = FFMPEG
    if COOKIES_FILE.exists():
        opts["cookiefile"] = str(COOKIES_FILE)
    elif s.get("cookies_browser"):
        opts["cookiesfrombrowser"] = (s["cookies_browser"],)
    return opts


def gallery_cmd(extra):
    cmd = [sys.executable, "-m", "gallery_dl"]
    s = load_settings()
    if COOKIES_FILE.exists():
        cmd += ["--cookies", str(COOKIES_FILE)]
    elif s.get("cookies_browser"):
        cmd += ["--cookies-from-browser", s["cookies_browser"]]
    return cmd + extra


def no_window():
    return {"creationflags": 0x08000000} if os.name == "nt" else {}


def gallery_urls(url):
    """Daftar URL berkas langsung menurut gallery-dl (untuk foto/carousel)."""
    try:
        out = subprocess.run(gallery_cmd(["-g", url]), capture_output=True, text=True,
                             timeout=90, **no_window())
    except Exception:
        return []
    return [ln.strip().lstrip("| ") for ln in out.stdout.splitlines()
            if ln.strip().startswith(("http", "| http"))]


def summarize(info, url):
    platform, pname = detect_platform(url)
    entries = []
    if info.get("_type") in ("playlist", "multi_video"):
        entries = [e for e in (info.get("entries") or []) if e]
    items = entries or [info]

    heights, has_video, has_audio = set(), False, False
    for it in items:
        for f in it.get("formats") or [it]:
            v, a = f.get("vcodec"), f.get("acodec")
            h = f.get("height")
            if h and v != "none":
                heights.add(int(h))
                has_video = True
            elif v not in (None, "none"):
                has_video = True
            if a not in (None, "none"):
                has_audio = True
            if v is None and a is None and f.get("ext") in ("mp4", "webm", "mov", "mkv"):
                has_video = has_audio = True
            if v is None and a is None and f.get("ext") in ("mp3", "m4a", "ogg", "opus", "wav"):
                has_audio = True
        if it.get("_type") == "url":  # entri playlist yang belum diurai
            has_video = has_audio = True

    if has_video and not heights:
        heights = set(VIDEO_LADDER[2:])
    first = items[0] if items else info
    thumb = info.get("thumbnail") or first.get("thumbnail")
    if not thumb and first.get("thumbnails"):
        thumb = first["thumbnails"][-1].get("url")
    return {
        "platform": platform,
        "platform_name": pname,
        "title": info.get("title") or first.get("title") or "Tanpa judul",
        "uploader": info.get("uploader") or first.get("uploader") or info.get("channel") or "",
        "duration": info.get("duration") or first.get("duration"),
        "thumbnail": thumb,
        "heights": sorted(heights, reverse=True),
        "has_video": has_video,
        "has_audio": has_audio or has_video,
        "count": len(entries) if entries else 1,
        "kind": "video" if has_video else ("audio" if has_audio else "image"),
        "engine": "yt-dlp",
    }


# ---------------------------------------------------------------- unduhan
def format_options(fmt, quality):
    """Ubah pilihan format/kualitas pengguna menjadi opsi yt-dlp."""
    o, pp = {}, []
    q = str(quality or "best")
    if fmt in ("mp4", "webm"):
        res = "res" if q == "best" else f"res:{int(q)}"
        if fmt == "mp4":
            o["format"] = "bv*+ba/b"
            o["format_sort"] = [res, "vcodec:h264", "acodec:aac", "ext:mp4:m4a"]
            o["merge_output_format"] = "mp4"
            if FFMPEG:
                pp.append({"key": "FFmpegVideoRemuxer", "preferedformat": "mp4"})
        else:
            o["format"] = "bv*+ba/b"
            o["format_sort"] = [res, "ext:webm:webm"]
            o["merge_output_format"] = "webm/mkv"
            if FFMPEG:
                pp.append({"key": "FFmpegVideoConvertor", "preferedformat": "webm"})
    elif fmt in ("mp3", "m4a"):
        o["format"] = "ba/b" if fmt == "mp3" else "ba[ext=m4a]/ba/b"
        kbps = q if q.isdigit() else "192"
        if FFMPEG:
            pp.append({"key": "FFmpegExtractAudio", "preferredcodec": fmt,
                       "preferredquality": kbps if fmt == "mp3" else "0"})
    else:  # asli
        o["format"] = "bv*+ba/b"
        o["format_sort"] = ["res", "br"]
    if pp:
        o["postprocessors"] = pp
    return o


def set_job(job_id, **kw):
    with JOBS_LOCK:
        JOBS[job_id].update(kw)


def unique_path(folder, name):
    folder.mkdir(parents=True, exist_ok=True)
    target = folder / name
    stem, suf, n = target.stem, target.suffix, 2
    while target.exists():
        target = folder / f"{stem} ({n}){suf}"
        n += 1
    return target


def finish_job(job_id, workdir, title, platform_name, fmt):
    files = [p for p in workdir.rglob("*") if p.is_file()
             and not p.name.endswith((".part", ".ytdl", ".temp", ".json"))]
    if not files:
        raise RuntimeError("Tidak ada berkas yang berhasil diunduh.")
    dest_dir = Path(load_settings().get("download_dir") or default_download_dir())
    if len(files) == 1:
        final = unique_path(dest_dir, files[0].name)
        shutil.move(str(files[0]), final)
    else:
        safe = re.sub(r'[\\/:*?"<>|]+', "_", title)[:80].strip() or "unduhan"
        final = unique_path(dest_dir, f"{safe}.zip")
        set_job(job_id, stage="Membungkus berkas ke ZIP...")
        with zipfile.ZipFile(final, "w", zipfile.ZIP_STORED) as z:
            for f in sorted(files):
                z.write(f, f.name)
    shutil.rmtree(workdir, ignore_errors=True)
    size = final.stat().st_size
    set_job(job_id, status="done", progress=100, stage="Selesai", file=str(final),
            filename=final.name, size=size, files=len(files))
    add_history({"id": job_id, "title": title, "platform": platform_name, "format": fmt,
                 "file": str(final), "filename": final.name, "size": size,
                 "time": time.strftime("%Y-%m-%d %H:%M")})
    standar.core.record_success()


def run_ytdlp(job_id, url, fmt, quality, title, platform_name):
    workdir = TMP_DIR / job_id
    workdir.mkdir(parents=True, exist_ok=True)
    state = {"part": 0}

    def hook(d):
        if JOBS[job_id].get("cancel"):
            raise DownloadCancelled("Dibatalkan")
        if d["status"] == "downloading":
            total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
            done = d.get("downloaded_bytes") or 0
            pct = (done / total * 100) if total else None
            label = "Mengunduh"
            idx = (d.get("info_dict") or {}).get("playlist_index")
            if idx:
                label += f" item {idx}"
            elif state["part"]:
                label += f" bagian {state['part'] + 1}"
            set_job(job_id, status="downloading", progress=pct, stage=label + "...",
                    speed=d.get("speed"), eta=d.get("eta"), downloaded=done, total=total)
        elif d["status"] == "finished":
            state["part"] += 1

    def pp_hook(d):
        if d["status"] == "started":
            names = {"FFmpegMerger": "Menggabungkan video + audio...",
                     "FFmpegExtractAudio": "Mengonversi audio...",
                     "FFmpegVideoConvertor": "Mengonversi video (bisa agak lama)...",
                     "FFmpegVideoRemuxer": "Merapikan berkas..."}
            set_job(job_id, status="processing", progress=None,
                    stage=names.get(d.get("postprocessor"), "Memproses berkas..."))

    opts = base_opts()
    opts.update(format_options(fmt, quality))
    opts.update({
        "outtmpl": str(workdir / "%(title).80B%(playlist_index& - {}|)s.%(ext)s"),
        "progress_hooks": [hook],
        "postprocessor_hooks": [pp_hook],
        "noplaylist": detect_platform(url)[0] == "youtube",
        "playlistend": 100,
    })
    with yt_dlp.YoutubeDL(opts) as ydl:
        ydl.download([url])
    finish_job(job_id, workdir, title, platform_name, fmt)


def run_gallery(job_id, url, title, platform_name):
    workdir = TMP_DIR / job_id
    workdir.mkdir(parents=True, exist_ok=True)
    set_job(job_id, status="downloading", progress=None, stage="Mengunduh gambar...")
    proc = subprocess.Popen(gallery_cmd(["-D", str(workdir), url]), stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True, **no_window())
    count, log = 0, []
    for line in proc.stdout:
        log.append(line.strip())
        if JOBS[job_id].get("cancel"):
            proc.kill()
            raise DownloadCancelled("Dibatalkan")
        if line.strip() and not line.startswith("["):
            count += 1
            set_job(job_id, stage=f"Mengunduh gambar... ({count} berkas)")
    proc.wait()
    if proc.returncode not in (0, None) and not any(workdir.iterdir()):
        raise RuntimeError(" ".join(log[-3:]) or "gallery-dl gagal")
    finish_job(job_id, workdir, title, platform_name, "asli")


def worker(job_id, url, fmt, quality, engine, title, platform_name):
    try:
        if engine == "gallery-dl":
            run_gallery(job_id, url, title, platform_name)
        else:
            run_ytdlp(job_id, url, fmt, quality, title, platform_name)
    except DownloadCancelled:
        set_job(job_id, status="cancelled", stage="Dibatalkan")
        shutil.rmtree(TMP_DIR / job_id, ignore_errors=True)
    except Exception as e:  # noqa: BLE001
        standar.diag.log("UNDUH", f"{detect_platform(url)[1]} · {fmt} {quality} · {url} → {e}")
        set_job(job_id, status="error", stage="Gagal", error=clean_error(e))
        shutil.rmtree(TMP_DIR / job_id, ignore_errors=True)


# ---------------------------------------------------------------- rute
@app.get("/")
def index():
    return render_template("index.html", app_name=APP_NAME)


@app.get("/api/status")
def status():
    ip = lan_ip()
    return jsonify({
        "ytdlp": yt_dlp.version.__version__,
        "ffmpeg": bool(FFMPEG),
        "deno": bool(shutil.which("deno")),
        "lan_url": f"http://{ip}:{PORT}" if ip else None,
        "local": is_local_request(),
        "cookies_file": COOKIES_FILE.exists(),
    })


@app.route("/api/settings", methods=["GET", "POST"])
def settings():
    if request.method == "POST":
        if not is_local_request():
            return jsonify({"error": "Pengaturan hanya bisa diubah dari laptop ini."}), 403
        data = load_settings()
        body = request.get_json(force=True) or {}
        if body.get("download_dir"):
            data["download_dir"] = body["download_dir"].strip()
        if "cookies_browser" in body:
            if body["cookies_browser"] not in ("", "firefox", "edge", "chrome", "brave", "opera"):
                return jsonify({"error": "Browser tidak dikenal"}), 400
            data["cookies_browser"] = body["cookies_browser"]
        save_settings(data)
    return jsonify(load_settings())


@app.post("/api/info")
def info():
    url = ((request.get_json(force=True) or {}).get("url") or "").strip()
    if not re.match(r"^https?://", url):
        return jsonify({"error": "Tempel link yang diawali http:// atau https://"}), 400
    opts = base_opts()
    opts.update({"skip_download": True, "extract_flat": "in_playlist",
                 "noplaylist": detect_platform(url)[0] == "youtube"})
    ytdlp_err = None
    try:
        with yt_dlp.YoutubeDL(opts) as ydl:
            data = ydl.extract_info(url, download=False)
        result = summarize(data, url)
        if result["has_video"] or result["has_audio"]:
            return jsonify(result)
    except Exception as e:  # noqa: BLE001
        ytdlp_err = e
        standar.diag.log("CEK", f"{detect_platform(url)[1]} · {url} → {e}")

    # Cadangan untuk postingan foto / carousel / pin gambar
    urls = gallery_urls(url)
    # gallery-dl memantulkan link apa pun sebagai "link langsung"; itu bukan foto kecuali memang berakhiran gambar.
    def _bare(u):
        return u.split("?")[0].split("#")[0].rstrip("/")
    if urls and len(urls) == 1 and _bare(urls[0]) == _bare(url) \
            and not re.search(r"\.(jpe?g|png|webp|gif|heic)$", _bare(url), re.I):
        urls = []
    if urls:
        platform, pname = detect_platform(url)
        return jsonify({
            "platform": platform, "platform_name": pname,
            "title": f"Postingan {pname}", "uploader": "", "duration": None,
            "thumbnail": urls[0] if re.search(r"\.(jpe?g|png|webp)", urls[0], re.I) else None,
            "heights": [], "has_video": False, "has_audio": False,
            "count": len(urls), "kind": "image", "engine": "gallery-dl",
        })
    return jsonify({"error": clean_error(ytdlp_err or "Tidak ada media yang bisa diunduh.")}), 422


@app.post("/api/download")
def download():
    body = request.get_json(force=True) or {}
    url = (body.get("url") or "").strip()
    if not re.match(r"^https?://", url):
        return jsonify({"error": "Link tidak valid"}), 400
    fmt = body.get("format", "mp4")
    if fmt not in ("mp4", "webm", "mp3", "m4a", "asli"):
        return jsonify({"error": "Format tidak dikenal"}), 400
    if fmt in ("webm", "mp3", "m4a") and not FFMPEG:
        return jsonify({"error": "FFmpeg tidak ditemukan, format ini butuh FFmpeg."}), 400
    job_id = uuid.uuid4().hex[:12]
    title = body.get("title") or "Unduhan"
    pname = detect_platform(url)[1]
    with JOBS_LOCK:
        JOBS[job_id] = {"id": job_id, "status": "queued", "stage": "Menyiapkan...",
                        "progress": 0, "title": title, "platform": pname}
    threading.Thread(target=worker, daemon=True,
                     args=(job_id, url, fmt, body.get("quality", "best"),
                           body.get("engine", "yt-dlp"), title, pname)).start()
    return jsonify({"job_id": job_id})


@app.get("/api/job/<job_id>")
def job(job_id):
    j = JOBS.get(job_id)
    if not j:
        abort(404)
    return jsonify({k: v for k, v in j.items() if k != "cancel"})


@app.post("/api/cancel/<job_id>")
def cancel(job_id):
    if job_id in JOBS:
        set_job(job_id, cancel=True)
    return jsonify({"ok": True})


def history_path(job_id):
    j = JOBS.get(job_id)
    if j and j.get("file"):
        return Path(j["file"])
    for h in load_history():
        if h.get("id") == job_id:
            return Path(h["file"])
    return None


@app.get("/api/file/<job_id>")
def file(job_id):
    p = history_path(job_id)
    if not p or not p.exists():
        abort(404)
    return send_file(p, as_attachment=True, download_name=p.name)


@app.post("/api/open/<job_id>")
def open_folder(job_id):
    if not is_local_request():
        return jsonify({"error": "Hanya bisa dari laptop ini"}), 403
    p = history_path(job_id) if job_id != "folder" else None
    target = p if p and p.exists() else Path(load_settings()["download_dir"])
    target.parent.mkdir(parents=True, exist_ok=True) if target.suffix else target.mkdir(parents=True, exist_ok=True)
    if os.name == "nt":
        if target.is_file():
            subprocess.Popen(["explorer", "/select,", str(target)])
        else:
            os.startfile(str(target))  # noqa: S606
    elif sys.platform == "darwin":
        subprocess.Popen(["open", "-R" if target.is_file() else "", str(target)])
    else:
        subprocess.Popen(["xdg-open", str(target.parent if target.is_file() else target)])
    return jsonify({"ok": True})


@app.get("/api/history")
def history():
    items = load_history()
    for it in items:
        it["exists"] = Path(it.get("file", "")).exists()
    return jsonify(items)


@app.post("/api/history/clear")
def history_clear():
    if not is_local_request():
        return jsonify({"error": "Hanya bisa dari laptop ini"}), 403
    HISTORY_FILE.unlink(missing_ok=True)
    return jsonify({"ok": True})


def utf8_console():
    """Jendela konsol Windows lama memakai kode halaman non-UTF-8: tanda seperti "·" jadi "�"."""
    try:
        if os.name == "nt":
            import ctypes
            ctypes.windll.kernel32.SetConsoleOutputCP(65001)
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass


if __name__ == "__main__":
    utf8_console()
    shutil.rmtree(TMP_DIR, ignore_errors=True)
    standar.init()
    self_update()
    standar.diag.set_extra(lambda: {"yt-dlp": yt_dlp.version.__version__, "FFmpeg": "ada" if FFMPEG else "TIDAK ADA",
                                    "Cookies": load_settings().get("cookies_browser") or ("cookies.txt" if COOKIES_FILE.exists() else "-")})
    ip = lan_ip()
    print("=" * 56)
    print(f"  {APP_NAME} siap dipakai · {standar.config.ATTRIBUTION}")
    print(f"  Di laptop ini : http://localhost:{PORT}")
    if ip:
        print(f"  Dari HP (Wi-Fi sama): http://{ip}:{PORT}")
    print(f"  yt-dlp {yt_dlp.version.__version__} | FFmpeg: {'ada' if FFMPEG else 'TIDAK ADA'}")
    print("  Tutup jendela ini untuk menghentikan aplikasi.")
    print("=" * 56)
    if not os.environ.get("SD_NO_BROWSER"):
        threading.Timer(1.2, lambda: webbrowser.open(f"http://localhost:{PORT}")).start()
    app.run(host="0.0.0.0", port=PORT, threaded=True, debug=False)
