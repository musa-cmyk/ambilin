//! Runs the download tools: yt-dlp (video/audio), gallery-dl (photos, fetched on first use)
//! and the Threads reader. Everything blocks; call from a worker thread.
use crate::threads;
use crate::util::{self, detect_platform, hidden};
use serde_json::{json, Value};
use std::collections::BTreeSet;
use std::io::{BufRead, BufReader, Read};
use std::path::{Path, PathBuf};
use std::process::{Child, Stdio};
use std::sync::{Arc, Mutex};
use std::time::Duration;

pub const GALLERY_DL_URL: &str = "https://github.com/mikf/gallery-dl/releases/latest/download/gallery-dl.exe";
/// Deno makes YouTube link checks fast; downloaded only when the user turns on "Percepat YouTube".
pub const DENO_URL: &str = "https://github.com/denoland/deno/releases/latest/download/deno-x86_64-pc-windows-msvc.zip";
/// Platforms where logging in matters. Other platforms never get browser cookies
/// (YouTube can even refuse requests that carry them).
const LOGIN_PLATFORMS: [&str; 3] = ["instagram", "facebook", "x"];

/// The browser's cookie store could not be read (Chrome/Edge lock and encrypt it).
pub fn cookie_trouble(err: &str) -> bool {
    let l = err.to_lowercase();
    l.contains("cookie database") || l.contains("cookies database") || l.contains("could not copy") || l.contains("dpapi")
        || l.contains("failed to decrypt") || l.contains("cookies from browser") || l.contains("app-bound")
}
pub const COOKIE_NOTE: &str = "Login browser tidak bisa dibaca (Chrome/Edge mengunci datanya), jadi link dibuka tanpa login.";
const VIDEO_LADDER: [u64; 8] = [2160, 1440, 1080, 720, 480, 360, 240, 144];

#[derive(Clone)]
pub struct Tools {
    pub ytdlp: PathBuf,
    pub ffmpeg: Option<PathBuf>,
    pub qjs: Option<PathBuf>,
    /// Where gallery-dl lives (or will be downloaded to on first use).
    pub gallery_dl: PathBuf,
    pub cookies_file: PathBuf,
    /// Optional fast JavaScript runtime for YouTube (downloaded on request).
    pub deno: PathBuf,
    /// yt-dlp's cache (keeps solved YouTube players so later checks are quicker).
    pub cache_dir: PathBuf,
}

/// Optional extras for one download.
#[derive(Clone, Default, Debug)]
pub struct Extras {
    /// Only this part of the video, in seconds (end None = to the end).
    pub start: Option<f64>,
    pub end: Option<f64>,
    /// Subtitles (Indonesian/English when available): "" none, "file" as .srt next to the video, "embed" inside it.
    pub subs: String,
    /// Only these items of a post with several, e.g. "1,3" ("" = all).
    pub items: String,
}

impl Extras {
    pub fn is_cut(&self) -> bool {
        self.start.is_some() || self.end.is_some()
    }
}

/// "1:30", "01:02:03", "90" or "1.30" → seconds.
pub fn parse_time(t: &str) -> Option<f64> {
    let t = t.trim().replace('.', ":");
    if t.is_empty() {
        return None;
    }
    let mut total = 0.0;
    for part in t.split(':') {
        let v: f64 = part.trim().parse().ok()?;
        if v < 0.0 {
            return None;
        }
        total = total * 60.0 + v;
    }
    Some(total)
}

/// What the UI needs while a download runs.
pub trait Progress: Send + Sync {
    fn update(&self, percent: Option<f64>, stage: &str, speed: Option<f64>, eta: Option<f64>, done: u64, total: u64);
    fn cancelled(&self) -> bool;
    fn set_child(&self, child: Option<Arc<Mutex<Child>>>);
}

impl Tools {
    fn common(&self, url: &str, cookies_browser: &str) -> Vec<String> {
        let mut a: Vec<String> = ["--no-warnings", "--no-colors", "--encoding", "utf-8", "--socket-timeout", "30", "--retries", "5"]
            .iter()
            .map(|s| s.to_string())
            .collect();
        if let Some(f) = &self.ffmpeg {
            a.extend(["--ffmpeg-location".into(), f.to_string_lossy().into()]);
        }
        a.extend(["--cache-dir".into(), self.cache_dir.to_string_lossy().into()]);
        // yt-dlp uses the fastest one available: Deno (ours or installed) > Node (if installed) > QuickJS.
        if self.deno.exists() {
            a.extend(["--js-runtimes".into(), format!("deno:{}", self.deno.to_string_lossy())]);
        }
        a.extend(["--js-runtimes".into(), "node".into()]);
        if let Some(q) = &self.qjs {
            a.extend(["--js-runtimes".into(), format!("quickjs:{}", q.to_string_lossy())]);
        }
        let platform = detect_platform(url).0;
        // Threads videos are fetched with an empty url: no login needed there either.
        if LOGIN_PLATFORMS.contains(&platform) {
            if self.cookies_file.exists() {
                a.extend(["--cookies".into(), self.cookies_file.to_string_lossy().into()]);
            } else if !cookies_browser.is_empty() {
                a.extend(["--cookies-from-browser".into(), cookies_browser.into()]);
            }
        }
        if platform == "youtube" {
            a.push("--no-playlist".into());
        }
        a
    }

    pub fn ytdlp_version(&self) -> String {
        hidden(&self.ytdlp)
            .arg("--version")
            .output()
            .ok()
            .map(|o| String::from_utf8_lossy(&o.stdout).trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "?".into())
    }

    /// yt-dlp.exe updates itself (official builds). Returns its message.
    pub fn self_update(&self) -> Result<String, String> {
        let o = hidden(&self.ytdlp).arg("-U").output().map_err(|e| e.to_string())?;
        let text = String::from_utf8_lossy(&o.stdout).to_string() + &String::from_utf8_lossy(&o.stderr);
        if o.status.success() { Ok(text.trim().to_string()) } else { Err(text.trim().to_string()) }
    }

    // ------------------------------------------------------------------ cek link
    /// Checks a link. If the browser's cookies cannot be read, tries again without them
    /// and says so in the second value.
    pub fn info(&self, url: &str, cookies_browser: &str) -> Result<(Value, String), String> {
        match self.info_once(url, cookies_browser) {
            Err(e) if !cookies_browser.is_empty() && cookie_trouble(&e) => {
                self.info_once(url, "").map(|(v, _)| (v, COOKIE_NOTE.into()))
            }
            r => r,
        }
    }

    fn info_once(&self, url: &str, cookies_browser: &str) -> Result<(Value, String), String> {
        let (pkey, pname) = detect_platform(url);
        if pkey == "threads" {
            let p = threads::fetch(url)?;
            return Ok((threads_summary(url, &p), String::new()));
        }
        let mut args = self.common(url, cookies_browser);
        args.extend(["--dump-single-json", "--flat-playlist", "--skip-download", "--", url].map(String::from));
        let out = hidden(&self.ytdlp).args(&args).output().map_err(|e| format!("yt-dlp tidak bisa dijalankan: {e}"))?;
        let stdout = String::from_utf8_lossy(&out.stdout);
        let stderr = String::from_utf8_lossy(&out.stderr).to_string();
        if let Some(i) = stdout.find('{') {
            if let Ok(info) = serde_json::from_str::<Value>(&stdout[i..]) {
                let s = summarize(&info, url);
                if s["has_video"] == true || s["has_audio"] == true {
                    return Ok((s, String::new()));
                }
            }
        }
        // Photo posts: gallery-dl lists the image links.
        if let Ok(urls) = self.gallery_urls(url, cookies_browser) {
            let echo = urls.len() == 1 && bare(&urls[0]) == bare(url) && !looks_like_image(url);
            if !urls.is_empty() && !echo {
                return Ok((
                    json!({
                        "platform": pkey, "platform_name": pname, "title": format!("Postingan {pname}"),
                        "uploader": "", "duration": null,
                        "thumbnail": urls.iter().find(|u| looks_like_image(u)),
                        "heights": [], "has_video": false, "has_audio": false,
                        "count": urls.len(), "kind": "image", "engine": "gallery-dl",
                    }),
                    String::new(),
                ));
            }
        }
        Err(if stderr.trim().is_empty() { "Tidak ada media yang bisa diunduh dari link ini.".into() } else { stderr })
    }

    // ------------------------------------------------------------------ gallery-dl
    /// Downloads gallery-dl.exe on first use (photos only). Not shipped in the installer.
    pub fn ensure_gallery_dl(&self) -> Result<PathBuf, String> {
        if self.gallery_dl.exists() {
            return Ok(self.gallery_dl.clone());
        }
        if !cfg!(windows) {
            return Ok(PathBuf::from("gallery-dl")); // from PATH when testing on Linux
        }
        if let Some(d) = self.gallery_dl.parent() {
            let _ = std::fs::create_dir_all(d);
        }
        let resp = ureq::AgentBuilder::new()
            .timeout(Duration::from_secs(120))
            .try_proxy_from_env(true)
            .build()
            .get(GALLERY_DL_URL)
            .call()
            .map_err(|e| format!("Gagal mengunduh komponen foto: {e}"))?;
        let mut bytes = Vec::new();
        resp.into_reader().take(80 * 1024 * 1024).read_to_end(&mut bytes).map_err(|e| e.to_string())?;
        let tmp = self.gallery_dl.with_extension("part");
        std::fs::write(&tmp, &bytes).map_err(|e| e.to_string())?;
        std::fs::rename(&tmp, &self.gallery_dl).map_err(|e| e.to_string())?;
        Ok(self.gallery_dl.clone())
    }

    /// "Percepat YouTube": downloads Deno once (~40 MB) into the app's data folder.
    pub fn ensure_deno(&self) -> Result<PathBuf, String> {
        if self.deno.exists() {
            return Ok(self.deno.clone());
        }
        if !cfg!(windows) {
            return Err("Hanya untuk Windows.".into());
        }
        if let Some(d) = self.deno.parent() {
            let _ = std::fs::create_dir_all(d);
        }
        let resp = ureq::AgentBuilder::new()
            .timeout(Duration::from_secs(600))
            .try_proxy_from_env(true)
            .build()
            .get(DENO_URL)
            .call()
            .map_err(|e| format!("Gagal mengunduh mesin YouTube: {e}"))?;
        let mut bytes = Vec::new();
        resp.into_reader().take(200 * 1024 * 1024).read_to_end(&mut bytes).map_err(|e| e.to_string())?;
        let mut zip = zip::ZipArchive::new(std::io::Cursor::new(bytes)).map_err(|e| format!("Berkas mesin rusak: {e}"))?;
        let mut entry = zip.by_name("deno.exe").map_err(|e| format!("Berkas mesin rusak: {e}"))?;
        let tmp = self.deno.with_extension("part");
        {
            let mut f = std::fs::File::create(&tmp).map_err(|e| e.to_string())?;
            std::io::copy(&mut entry, &mut f).map_err(|e| e.to_string())?;
        }
        std::fs::rename(&tmp, &self.deno).map_err(|e| e.to_string())?;
        Ok(self.deno.clone())
    }

    fn gallery_args(&self, cookies_browser: &str) -> Vec<String> {
        if self.cookies_file.exists() {
            vec!["--cookies".into(), self.cookies_file.to_string_lossy().into()]
        } else if !cookies_browser.is_empty() {
            vec!["--cookies-from-browser".into(), cookies_browser.into()]
        } else {
            vec![]
        }
    }

    fn gallery_urls(&self, url: &str, cookies_browser: &str) -> Result<Vec<String>, String> {
        let exe = self.ensure_gallery_dl()?;
        let out = hidden(&exe).args(self.gallery_args(cookies_browser)).args(["-g", url]).output().map_err(|e| e.to_string())?;
        Ok(String::from_utf8_lossy(&out.stdout)
            .lines()
            .map(|l| l.trim().trim_start_matches("| ").to_string())
            .filter(|l| l.starts_with("http"))
            .collect())
    }

    // ------------------------------------------------------------------ unduh
    /// Runs the download into `work` and returns the finished files.
    #[allow(clippy::too_many_arguments)]
    #[allow(clippy::too_many_arguments)]
    pub fn download(
        &self, url: &str, fmt: &str, quality: &str, engine: &str, cookies_browser: &str, x: &Extras, work: &Path, p: &dyn Progress,
    ) -> Result<(Vec<PathBuf>, Option<String>), String> {
        match self.download_once(url, fmt, quality, engine, cookies_browser, x, work, p) {
            Err(e) if !cookies_browser.is_empty() && cookie_trouble(&e) && !p.cancelled() => {
                p.update(None, "Login browser tidak terbaca, mencoba tanpa login...", None, None, 0, 0);
                self.download_once(url, fmt, quality, engine, "", x, work, p)
            }
            r => r,
        }
    }

    #[allow(clippy::too_many_arguments)]
    fn download_once(
        &self, url: &str, fmt: &str, quality: &str, engine: &str, cookies_browser: &str, x: &Extras, work: &Path, p: &dyn Progress,
    ) -> Result<(Vec<PathBuf>, Option<String>), String> {
        std::fs::create_dir_all(work).map_err(|e| e.to_string())?;
        let mut title = None;
        match engine {
            "gallery-dl" => {
                p.update(None, "Menyiapkan komponen foto...", None, None, 0, 0);
                let exe = self.ensure_gallery_dl()?;
                let mut args = self.gallery_args(cookies_browser);
                args.extend(["-D".into(), work.to_string_lossy().into(), url.into()]);
                p.update(None, "Mengunduh foto...", None, None, 0, 0);
                self.run(&exe, &args, p, |_l| None)?;
            }
            "threads" => {
                p.update(None, "Membaca postingan Threads...", None, None, 0, 0);
                let post = threads::fetch(url)?;
                title = Some(post.title());
                let base = util::safe_name(&post.title());
                if !post.videos.is_empty() {
                    let mut args = self.common("", cookies_browser);
                    args.extend(format_args(fmt, "best"));
                    let tmpl = if post.videos.len() > 1 { format!("{base} %(autonumber)s.%(ext)s") } else { format!("{base}.%(ext)s") };
                    args.extend(output_args(work, &tmpl));
                    args.extend(["--add-header".into(), format!("User-Agent:{}", threads::UA)]);
                    args.extend(["--add-header".into(), format!("Referer:{}", threads::REFERER)]);
                    args.push("--".into());
                    args.extend(post.videos.iter().cloned());
                    self.run(&self.ytdlp, &args, p, parse_progress)?;
                }
                if !post.images.is_empty() && (post.videos.is_empty() || fmt == "mp4" || fmt == "asli") {
                    if fmt == "mp3" || fmt == "m4a" {
                        return Err("Postingan ini hanya berisi foto, pilih format Asli.".into());
                    }
                    download_images(&post.images, work, &base, p)?;
                }
            }
            _ => {
                let mut args = self.common(url, cookies_browser);
                args.extend(format_args(fmt, quality));
                args.extend(extra_args(fmt, x));
                args.extend(output_args(work, "%(title).80B%(playlist_index& - {}|)s.%(ext)s"));
                if x.items.is_empty() {
                    args.extend(["--playlist-end".into(), "100".into()]);
                } else {
                    args.extend(["--playlist-items".into(), x.items.clone()]);
                }
                args.extend(["--".into(), url.into()]);
                self.run(&self.ytdlp, &args, p, parse_progress)?;
            }
        }
        if p.cancelled() {
            return Err("Dibatalkan".into());
        }
        let mut files: Vec<PathBuf> = std::fs::read_dir(work)
            .map_err(|e| e.to_string())?
            .filter_map(|e| e.ok().map(|e| e.path()))
            .filter(|f| f.is_file())
            .filter(|f| {
                let n = f.to_string_lossy();
                !(n.ends_with(".part") || n.ends_with(".ytdl") || n.ends_with(".json") || n.ends_with(".temp"))
            })
            .collect();
        // gallery-dl puts files in sub-folders
        if files.is_empty() {
            files = walk(work);
        }
        files.sort();
        if files.is_empty() {
            return Err("Tidak ada berkas yang berhasil diunduh.".into());
        }
        Ok((files, title))
    }

    /// Runs a tool, feeding each output line to `parse` for progress; keeps the child for cancelling.
    fn run(
        &self, exe: &Path, args: &[String], p: &dyn Progress,
        parse: fn(&str) -> Option<(Option<f64>, String, Option<f64>, Option<f64>, u64, u64)>,
    ) -> Result<(), String> {
        let child = hidden(exe)
            .args(args)
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .spawn()
            .map_err(|e| format!("{} tidak bisa dijalankan: {e}", exe.display()))?;
        let child = Arc::new(Mutex::new(child));
        p.set_child(Some(child.clone()));
        let (stdout, stderr) = {
            let mut c = child.lock().unwrap();
            (c.stdout.take(), c.stderr.take())
        };
        let err_thread = std::thread::spawn(move || {
            let mut s = String::new();
            if let Some(mut e) = stderr {
                let _ = e.read_to_string(&mut s);
            }
            s
        });
        let mut part = 0;
        if let Some(out) = stdout {
            for line in BufReader::new(out).lines().map_while(Result::ok) {
                if line.starts_with("[download] Destination") {
                    part += 1;
                }
                if let Some((pct, mut stage, speed, eta, done, total)) = parse(&line) {
                    if stage == "Mengunduh..." && part > 1 {
                        stage = format!("Mengunduh bagian {part}...");
                    }
                    p.update(pct, &stage, speed, eta, done, total);
                }
            }
        }
        let status = child.lock().unwrap().wait().map_err(|e| e.to_string())?;
        p.set_child(None);
        let err = err_thread.join().unwrap_or_default();
        if p.cancelled() {
            return Err("Dibatalkan".into());
        }
        if !status.success() {
            return Err(if err.trim().is_empty() { format!("Proses berhenti (kode {:?})", status.code()) } else { err });
        }
        Ok(())
    }
}

fn walk(dir: &Path) -> Vec<PathBuf> {
    let mut out = Vec::new();
    if let Ok(rd) = std::fs::read_dir(dir) {
        for e in rd.flatten() {
            let p = e.path();
            if p.is_dir() {
                out.extend(walk(&p));
            } else if !p.to_string_lossy().ends_with(".part") {
                out.push(p);
            }
        }
    }
    out
}

fn bare(u: &str) -> &str {
    u.split(['?', '#']).next().unwrap_or(u).trim_end_matches('/')
}

fn looks_like_image(u: &str) -> bool {
    let b = bare(u).to_lowercase();
    [".jpg", ".jpeg", ".png", ".webp", ".gif", ".heic"].iter().any(|e| b.ends_with(e))
}

fn output_args(work: &Path, template: &str) -> Vec<String> {
    vec![
        "-o".into(),
        work.join(template).to_string_lossy().into(),
        "--windows-filenames".into(),
        "--newline".into(),
        "--progress-template".into(),
        "download:AMBPROG %(progress.downloaded_bytes)s %(progress.total_bytes)s %(progress.total_bytes_estimate)s %(progress.speed)s %(progress.eta)s".into(),
    ]
}

/// Format and quality choices → yt-dlp options (same choices as the Android app).
/// yt-dlp options for a cut and for subtitles.
pub fn extra_args(fmt: &str, x: &Extras) -> Vec<String> {
    let mut a = vec![];
    if x.is_cut() {
        let start = x.start.unwrap_or(0.0);
        let end = x.end.map(|e| format!("{e}")).unwrap_or_else(|| "inf".into());
        a.extend(["--download-sections".into(), format!("*{start}-{end}")]);
    }
    let video = fmt == "mp4" || fmt == "asli";
    if video && (x.subs == "file" || x.subs == "embed") {
        a.extend(
            ["--write-subs", "--write-auto-subs", "--sub-langs", "id,en", "--convert-subs", "srt"].map(String::from),
        );
        if x.subs == "embed" {
            a.push("--embed-subs".into());
        }
    }
    a
}

pub fn format_args(fmt: &str, quality: &str) -> Vec<String> {
    let res = if quality == "best" || quality.parse::<u64>().is_err() { "res".to_string() } else { format!("res:{quality}") };
    let v: Vec<&str> = match fmt {
        "mp3" => vec!["-f", "ba/b", "-x", "--audio-format", "mp3"],
        "m4a" => vec!["-f", "ba[ext=m4a]/ba/b", "-x", "--audio-format", "m4a", "--audio-quality", "0"],
        "asli" => vec!["-f", "bv*+ba/b", "-S", "res,br"],
        _ => vec!["-f", "bv*+ba/b", "--merge-output-format", "mp4", "--remux-video", "mp4"],
    };
    let mut out: Vec<String> = v.into_iter().map(String::from).collect();
    match fmt {
        "mp3" => out.extend(["--audio-quality".into(), format!("{}K", quality.parse::<u64>().unwrap_or(192))]),
        "m4a" | "asli" => {}
        _ => out.extend(["-S".into(), format!("{res},vcodec:h264,acodec:aac,ext:mp4:m4a")]),
    }
    out
}

fn num(s: Option<&str>) -> Option<f64> {
    s.and_then(|v| v.parse::<f64>().ok())
}

/// One output line of yt-dlp → progress (percent, stage, speed, eta, done, total).
pub fn parse_progress(line: &str) -> Option<(Option<f64>, String, Option<f64>, Option<f64>, u64, u64)> {
    if let Some(rest) = line.strip_prefix("AMBPROG ") {
        let f: Vec<&str> = rest.split_whitespace().collect();
        let done = num(f.first().copied()).unwrap_or(0.0);
        let total = num(f.get(1).copied()).or_else(|| num(f.get(2).copied())).unwrap_or(0.0);
        let pct = if total > 0.0 { Some((done / total * 100.0).min(100.0)) } else { None };
        return Some((pct, "Mengunduh...".into(), num(f.get(3).copied()), num(f.get(4).copied()), done as u64, total as u64));
    }
    let stage = if line.starts_with("[Merger]") {
        "Menggabungkan video + audio..."
    } else if line.starts_with("[ExtractAudio]") {
        "Mengonversi audio..."
    } else if line.starts_with("[VideoRemuxer]") {
        "Merapikan berkas..."
    } else if line.starts_with("[FixupM3u8]") || line.starts_with("[Fixup") {
        "Merapikan berkas..."
    } else {
        return None;
    };
    Some((None, stage.into(), None, None, 0, 0))
}

fn download_images(urls: &[String], work: &Path, base: &str, p: &dyn Progress) -> Result<(), String> {
    let agent = ureq::AgentBuilder::new().timeout(Duration::from_secs(60)).try_proxy_from_env(true).build();
    for (i, src) in urls.iter().enumerate() {
        if p.cancelled() {
            return Err("Dibatalkan".into());
        }
        p.update(Some(i as f64 * 100.0 / urls.len() as f64), &format!("Mengunduh foto {} dari {}...", i + 1, urls.len()), None, None, 0, 0);
        let lower = bare(src).to_lowercase();
        let ext = ["jpg", "jpeg", "png", "webp", "heic"].iter().find(|e| lower.ends_with(*e)).copied().unwrap_or("jpg");
        let name = if urls.len() == 1 { format!("{base}.{ext}") } else { format!("{base} {:02}.{ext}", i + 1) };
        let resp = agent
            .get(src)
            .set("User-Agent", threads::UA)
            .set("Referer", threads::REFERER)
            .call()
            .map_err(|e| format!("Gagal mengunduh foto: {e}"))?;
        let mut bytes = Vec::new();
        resp.into_reader().take(200 * 1024 * 1024).read_to_end(&mut bytes).map_err(|e| e.to_string())?;
        std::fs::write(work.join(name), bytes).map_err(|e| e.to_string())?;
    }
    Ok(())
}

fn threads_summary(url: &str, p: &threads::Post) -> Value {
    json!({
        "platform": "threads", "platform_name": "Threads", "title": p.title(), "uploader": format!("@{}", p.user),
        "duration": null, "thumbnail": p.images.first(), "heights": [],
        "has_video": !p.videos.is_empty(), "has_audio": !p.videos.is_empty(),
        "count": p.videos.len() + p.images.len(),
        "kind": if p.videos.is_empty() { "image" } else { "video" },
        "engine": "threads", "url": url,
    })
}

/// yt-dlp's JSON → what the screen shows (same rules as the Python and Android versions).
pub fn summarize(info: &Value, url: &str) -> Value {
    let (platform, pname) = detect_platform(url);
    let entries: Vec<&Value> = if matches!(info["_type"].as_str(), Some("playlist") | Some("multi_video")) {
        info["entries"].as_array().map(|a| a.iter().filter(|e| !e.is_null()).collect()).unwrap_or_default()
    } else {
        vec![]
    };
    let items: Vec<&Value> = if entries.is_empty() { vec![info] } else { entries.clone() };
    let mut heights: BTreeSet<u64> = BTreeSet::new();
    let (mut has_video, mut has_audio) = (false, false);
    for it in &items {
        if it["_type"] == "url" {
            has_video = true;
            has_audio = true;
        }
        let single = vec![(*it).clone()];
        let formats = it["formats"].as_array().unwrap_or(&single);
        for f in formats {
            let v = f["vcodec"].as_str();
            let a = f["acodec"].as_str();
            let h = f["height"].as_u64().unwrap_or(0);
            if h > 0 && v != Some("none") {
                heights.insert(h);
                has_video = true;
            } else if v.is_some() && v != Some("none") {
                has_video = true;
            }
            if a.is_some() && a != Some("none") {
                has_audio = true;
            }
            let ext = f["ext"].as_str().unwrap_or("");
            if v.is_none() && a.is_none() {
                if ["mp4", "webm", "mov", "mkv"].contains(&ext) {
                    has_video = true;
                    has_audio = true;
                } else if ["mp3", "m4a", "ogg", "opus", "wav"].contains(&ext) {
                    has_audio = true;
                }
            }
        }
    }
    if has_video && heights.is_empty() {
        heights.extend(&VIDEO_LADDER[2..]);
    }
    let first = items[0];
    let s = |k: &str| info[k].as_str().filter(|v| !v.is_empty()).or_else(|| first[k].as_str()).unwrap_or("").to_string();
    let mut thumb = s("thumbnail");
    if thumb.is_empty() {
        if let Some(t) = first["thumbnails"].as_array().and_then(|a| a.last()) {
            thumb = t["url"].as_str().unwrap_or("").to_string();
        }
    }
    let title = s("title");
    let uploader = if s("uploader").is_empty() { s("channel") } else { s("uploader") };
    let duration = info["duration"].as_f64().or_else(|| first["duration"].as_f64());
    json!({
        "platform": platform, "platform_name": pname,
        "title": if title.is_empty() { "Tanpa judul".to_string() } else { title },
        "uploader": uploader, "duration": duration,
        "thumbnail": if thumb.is_empty() { Value::Null } else { json!(thumb) },
        "heights": heights.into_iter().rev().collect::<Vec<_>>(),
        "has_video": has_video, "has_audio": has_audio || has_video,
        "count": if entries.is_empty() { 1 } else { entries.len() },
        "kind": if has_video { "video" } else if has_audio { "audio" } else { "image" },
        "engine": "yt-dlp",
        "sizes": if entries.is_empty() { estimate_sizes(info, duration) } else { json!({}) },
        "sub_langs": sub_langs(info),
        "entries": if entries.len() > 1 { entry_list(&entries) } else { json!([]) },
    })
}

/// Items of a playlist/carousel for the picker. `url` is set when an item can be downloaded on its own.
fn entry_list(entries: &[&Value]) -> Value {
    entries
        .iter()
        .enumerate()
        .map(|(i, e)| {
            let own = e["url"].as_str().filter(|u| e["_type"] == "url" && u.starts_with("http"));
            json!({
                "index": i + 1,
                "title": e["title"].as_str().filter(|t| !t.is_empty()).map(String::from).unwrap_or_else(|| format!("Item {}", i + 1)),
                "duration": e["duration"].as_f64(),
                "url": own,
            })
        })
        .collect()
}

/// Which of Indonesian/English subtitles exist ("auto" = automatic captions).
fn sub_langs(info: &Value) -> Value {
    let has = |key: &str, lang: &str| {
        info[key].as_object().map(|m| m.keys().any(|k| k == lang || k.starts_with(&format!("{lang}-")))).unwrap_or(false)
    };
    let mut out = vec![];
    for (lang, name) in [("id", "Indonesia"), ("en", "Inggris")] {
        if has("subtitles", lang) {
            out.push(json!({"lang": lang, "name": name, "auto": false}));
        } else if has("automatic_captions", lang) {
            out.push(json!({"lang": lang, "name": name, "auto": true}));
        }
    }
    Value::Array(out)
}

fn size_of(f: &Value, duration: Option<f64>) -> u64 {
    if let Some(b) = f["filesize"].as_u64().filter(|b| *b > 0) {
        return b;
    }
    if let Some(b) = f["filesize_approx"].as_u64().filter(|b| *b > 0) {
        return b;
    }
    match (f["tbr"].as_f64(), duration) {
        (Some(tbr), Some(d)) if tbr > 0.0 && d > 0.0 => (tbr * 125.0 * d) as u64,
        _ => 0,
    }
}

/// Rough size in bytes per choice ("best", "1080", ..., "m4a", "asli", "mp3_320"...),
/// mirroring the format picks of [`format_args`]. Missing key = unknown.
pub fn estimate_sizes(info: &Value, duration: Option<f64>) -> Value {
    let empty = vec![];
    let list = info["formats"].as_array().unwrap_or(&empty);
    let codec = |f: &Value, k: &str| f[k].as_str().unwrap_or("none").to_string();
    let audio: Vec<&Value> = list.iter().filter(|f| codec(f, "vcodec") == "none" && codec(f, "acodec") != "none").collect();
    let m4a: Vec<&Value> = audio.iter().copied().filter(|f| f["ext"] == "m4a").collect();
    let pool = if m4a.is_empty() { &audio } else { &m4a };
    let best_audio = pool.iter().map(|f| size_of(f, duration)).max().unwrap_or(0);
    let best_any_audio = audio.iter().map(|f| size_of(f, duration)).max().unwrap_or(0);

    let mut by_h: std::collections::BTreeMap<u64, Vec<&Value>> = Default::default();
    for f in list.iter().filter(|f| codec(f, "vcodec") != "none" && f["height"].as_u64().unwrap_or(0) > 0) {
        by_h.entry(f["height"].as_u64().unwrap()).or_default().push(f);
    }
    let mut out = serde_json::Map::new();
    let mut top_any = 0u64; // "asli": best quality regardless of codec
    for (h, group) in &by_h {
        let h264: Vec<&&Value> = group.iter().filter(|f| codec(f, "vcodec").starts_with("avc")).collect();
        let pick = h264.iter().max_by_key(|f| size_of(f, duration)).map(|f| **f)
            .or_else(|| group.iter().max_by_key(|f| size_of(f, duration)).copied());
        if let Some(pick) = pick {
            let mut size = size_of(pick, duration);
            if size > 0 {
                if codec(pick, "acodec") == "none" {
                    size += best_audio;
                }
                out.insert(h.to_string(), json!(size));
            }
        }
        if let Some(big) = group.iter().max_by_key(|f| size_of(f, duration)) {
            let mut size = size_of(big, duration);
            if size > 0 && codec(big, "acodec") == "none" {
                size += best_any_audio;
            }
            if size > 0 {
                top_any = size;
            }
        }
    }
    if let Some(top) = by_h.keys().max() {
        if let Some(v) = out.get(&top.to_string()).cloned() {
            out.insert("best".into(), v);
        }
    }
    // Quality "720" takes the best format at or below 720p.
    let desc: Vec<u64> = by_h.keys().rev().copied().collect();
    for h in VIDEO_LADDER {
        if !out.contains_key(&h.to_string()) {
            if let Some(below) = desc.iter().find(|x| **x <= h) {
                if let Some(v) = out.get(&below.to_string()).cloned() {
                    out.insert(h.to_string(), v);
                }
            }
        }
    }
    if top_any > 0 {
        out.insert("asli".into(), json!(top_any));
    } else if let Some(b) = Some(size_of(info, duration)).filter(|b| *b > 0) {
        out.insert("asli".into(), json!(b));
    }
    if best_audio > 0 {
        out.insert("m4a".into(), json!(best_audio));
    }
    if let Some(d) = duration.filter(|d| *d > 0.0) {
        for k in [320u64, 192, 128] {
            out.insert(format!("mp3_{k}"), json!((d * k as f64 * 125.0) as u64));
        }
    }
    Value::Object(out)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn extras() {
        assert_eq!(parse_time("1:30"), Some(90.0));
        assert_eq!(parse_time("01:02:03"), Some(3723.0));
        assert_eq!(parse_time("2.15"), Some(135.0));
        assert_eq!(parse_time("abc"), None);
        let x = Extras { start: Some(90.0), end: None, subs: "embed".into(), items: String::new() };
        let a = extra_args("mp4", &x);
        assert_eq!(a[0..2], ["--download-sections".to_string(), "*90-inf".to_string()]);
        assert!(a.contains(&"--embed-subs".to_string()));
        assert!(!extra_args("mp3", &x).contains(&"--write-subs".to_string()));
        let info = json!({"subtitles": {"en-US": []}, "automatic_captions": {"id": [], "en": []}});
        let l = sub_langs(&info);
        assert_eq!(l[0]["lang"], "id");
        assert_eq!(l[0]["auto"], true);
        assert_eq!(l[1]["auto"], false);
    }
    #[test]
    fn playlist_entries() {
        let info = json!({"_type": "playlist", "title": "Daftar", "entries": [
            {"_type": "url", "url": "https://www.youtube.com/watch?v=a", "title": "Satu", "duration": 60.0},
            null,
            {"_type": "url", "url": "https://www.youtube.com/watch?v=b", "title": ""}
        ]});
        let s = summarize(&info, "https://www.youtube.com/playlist?list=x");
        assert_eq!(s["count"], 2);
        assert_eq!(s["entries"][0]["title"], "Satu");
        assert_eq!(s["entries"][1]["title"], "Item 2");
        assert_eq!(s["entries"][1]["url"], "https://www.youtube.com/watch?v=b");
        assert_eq!(summarize(&json!({"title": "x", "ext": "mp4"}), "https://a.b/x")["entries"], json!([]));
    }
    #[test]
    fn sizes() {
        let info = json!({"duration": 100.0, "formats": [
            {"format_id":"140","ext":"m4a","vcodec":"none","acodec":"mp4a","filesize":1_000_000},
            {"format_id":"251","ext":"webm","vcodec":"none","acodec":"opus","filesize":1_200_000},
            {"format_id":"136","ext":"mp4","vcodec":"avc1.4d401f","acodec":"none","height":720,"filesize":10_000_000},
            {"format_id":"247","ext":"webm","vcodec":"vp9","acodec":"none","height":720,"filesize":8_000_000},
            {"format_id":"137","ext":"mp4","vcodec":"avc1.640028","acodec":"none","height":1080,"tbr":2000.0},
            {"format_id":"18","ext":"mp4","vcodec":"avc1","acodec":"mp4a","height":360,"filesize_approx":3_000_000}
        ]});
        let s = estimate_sizes(&info, Some(100.0));
        assert_eq!(s["720"], 11_000_000);
        assert_eq!(s["1080"], 2000 * 125 * 100 + 1_000_000);
        assert_eq!(s["best"], s["1080"]);
        assert_eq!(s["480"], 3_000_000);
        assert_eq!(s["360"], 3_000_000);
        assert_eq!(s["m4a"], 1_000_000);
        assert_eq!(s["mp3_128"], 1_600_000);
        assert!(s["144"].is_null());
    }
    #[test]
    fn progress_lines() {
        let p = parse_progress("AMBPROG 500 1000 NA 250.5 2").unwrap();
        assert_eq!(p.0, Some(50.0));
        assert_eq!(p.4, 500);
        let p = parse_progress("AMBPROG 300 NA 600 NA NA").unwrap();
        assert_eq!(p.0, Some(50.0));
        assert_eq!(parse_progress("[Merger] Merging formats into x.mp4").unwrap().1, "Menggabungkan video + audio...");
        assert!(parse_progress("[youtube] abc: Downloading webpage").is_none());
    }
    #[test]
    fn summary() {
        let info = json!({"title": "T", "duration": 6.0, "formats": [
            {"vcodec": "avc1", "acodec": "none", "height": 720}, {"vcodec": "none", "acodec": "mp4a", "ext": "m4a"}]});
        let s = summarize(&info, "https://youtu.be/x");
        assert_eq!(s["heights"], json!([720]));
        assert_eq!(s["kind"], "video");
        assert_eq!(s["platform"], "youtube");
    }
}

#[cfg(test)]
mod tests_cookies {
    use super::*;
    fn t() -> Tools {
        Tools {
            ytdlp: "y".into(), ffmpeg: None, qjs: Some("q.exe".into()), gallery_dl: "g".into(),
            cookies_file: "/tidak/ada/cookies.txt".into(), deno: "/tidak/ada/deno.exe".into(), cache_dir: "c".into(),
        }
    }
    #[test]
    fn cookies_only_for_login_platforms() {
        let yt = t().common("https://www.youtube.com/watch?v=2jq_H8UIxRo", "chrome");
        assert!(!yt.iter().any(|a| a == "--cookies-from-browser"));
        assert!(yt.iter().any(|a| a == "--no-playlist"));
        let ig = t().common("https://www.instagram.com/reel/abc/", "chrome");
        assert!(ig.iter().any(|a| a == "--cookies-from-browser"));
    }
    #[test]
    fn runtimes_in_order() {
        let a = t().common("https://youtu.be/x", "");
        let rt: Vec<&String> = a.iter().enumerate().filter(|(i, _)| *i > 0 && a[i - 1] == "--js-runtimes").map(|(_, v)| v).collect();
        assert_eq!(rt, vec!["node", "quickjs:q.exe"]);
        assert!(a.iter().any(|x| x == "--cache-dir"));
    }
    #[test]
    fn recognizes_cookie_errors() {
        assert!(cookie_trouble("ERROR: Could not copy Chrome cookie database. See https://github.com/yt-dlp/yt-dlp/issues/7271 for more info"));
        assert!(cookie_trouble("Failed to decrypt with DPAPI"));
        assert!(!cookie_trouble("ERROR: [youtube] x: Video unavailable"));
        let m = util::clean_error("ERROR: Could not copy Chrome cookie database. See https://github.com/yt-dlp/yt-dlp/issues/7271 for more info");
        assert!(m.contains("Firefox"), "{m}");
    }
}
