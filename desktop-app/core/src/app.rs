//! One entry point for the screen: `App::api(path, body)` answers the same routes the old
//! Flask server had, so the existing HTML/JS works with almost no changes and no localhost.
use crate::diag::Diag;
use crate::engine::{parse_time, Extras, Progress, Tools};
use crate::standar::Standar;
use crate::updater::Updater;
use crate::store::{JsonFile, Store};
use crate::util::{self, clean_error, detect_platform, error_detail};
use crate::config;
use serde_json::{json, Value};
use std::collections::HashMap;
use std::io::Write;
use std::path::{Path, PathBuf};
use std::process::Child;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Condvar, Mutex, OnceLock};

pub struct App {
    pub tools: Tools,
    pub store: Store,
    pub standar: Standar,
    pub updater: Arc<Updater>,
    /// Closes the window (set by the Tauri shell); called once the update installer is running.
    pub on_quit: OnceLock<Box<dyn Fn() + Send + Sync>>,
    pub diag: Diag,
    pub tmp_dir: PathBuf,
    pub version: String,
    /// QR image shipped with the app (shown and saved from the support screen).
    pub qr_file: Option<PathBuf>,
    jobs: Mutex<HashMap<String, Arc<Job>>>,
    /// Job ids in the order they were added (the queue shown on screen).
    order: Mutex<Vec<String>>,
    /// Downloads run one at a time, first come first served: (next ticket, ticket being served).
    turn: Mutex<(u64, u64)>,
    turn_cv: Condvar,
    ytdlp_version: Mutex<Option<String>>,
    counter: AtomicU64,
}

pub struct Job {
    id: String,
    state: Mutex<Value>,
    cancel: AtomicBool,
    child: Mutex<Option<Arc<Mutex<Child>>>>,
}

impl Progress for Job {
    fn update(&self, percent: Option<f64>, stage: &str, speed: Option<f64>, eta: Option<f64>, done: u64, total: u64) {
        if self.cancelled() {
            return;
        }
        let mut s = self.state.lock().unwrap();
        s["status"] = json!(if percent.is_some() || stage.starts_with("Mengunduh") { "downloading" } else { "processing" });
        s["progress"] = json!(percent);
        s["stage"] = json!(stage);
        s["speed"] = json!(speed);
        s["eta"] = json!(eta);
        s["downloaded"] = json!(done);
        s["total"] = json!(total);
    }
    fn cancelled(&self) -> bool {
        self.cancel.load(Ordering::SeqCst)
    }
    fn set_child(&self, child: Option<Arc<Mutex<Child>>>) {
        *self.child.lock().unwrap() = child;
    }
}

impl Job {
    fn set(&self, f: impl FnOnce(&mut Value)) {
        f(&mut self.state.lock().unwrap());
    }
}

fn arg<'a>(body: &'a Value, key: &str) -> &'a str {
    body[key].as_str().unwrap_or("").trim()
}

impl App {
    pub fn new(tools: Tools, data_dir: &Path, download_dir: PathBuf, version: String, qr_file: Option<PathBuf>) -> Arc<Self> {
        let _ = std::fs::create_dir_all(data_dir);
        let tmp_dir = data_dir.join("_tmp");
        let _ = std::fs::remove_dir_all(&tmp_dir);
        Arc::new(Self {
            tools,
            store: Store::new(data_dir, download_dir),
            standar: Standar::new(JsonFile::new(data_dir.join("standar.json")), version.clone()),
            updater: Arc::new(Updater::new(data_dir.join("update"))),
            on_quit: OnceLock::new(),
            diag: Diag::new(data_dir.join("diagnostik.log")),
            tmp_dir,
            version,
            qr_file: qr_file.filter(|p| p.exists()),
            jobs: Mutex::new(HashMap::new()),
            order: Mutex::new(Vec::new()),
            turn: Mutex::new((0, 0)),
            turn_cv: Condvar::new(),
            ytdlp_version: Mutex::new(None),
            counter: AtomicU64::new(0),
        })
    }

    /// Background work at start: news check (max. every 6 h) and yt-dlp self-update.
    pub fn start_background(self: &Arc<Self>, self_update: bool) {
        let me = self.clone();
        std::thread::spawn(move || me.standar.refresh(false));
        if self_update {
            let me = self.clone();
            std::thread::spawn(move || {
                match me.tools.self_update() {
                    Ok(_) => *me.ytdlp_version.lock().unwrap() = None,
                    Err(e) => me.diag.log("PEMBARUAN", &format!("yt-dlp gagal memperbarui diri: {}", e.chars().take(300).collect::<String>())),
                }
            });
        }
    }

    fn ytdlp_version(&self) -> String {
        let mut v = self.ytdlp_version.lock().unwrap();
        if v.is_none() {
            *v = Some(self.tools.ytdlp_version());
        }
        v.clone().unwrap()
    }

    fn extra(&self) -> Vec<(String, String)> {
        let s = self.store.settings();
        vec![
            ("yt-dlp".into(), self.ytdlp_version()),
            ("FFmpeg".into(), if self.tools.ffmpeg.is_some() { "ada" } else { "TIDAK ADA" }.into()),
            ("JS".into(), if self.tools.deno.exists() { "Deno (cepat)" } else if self.tools.qjs.is_some() { "QuickJS" } else { "-" }.into()),
            ("Cookies".into(), s["cookies_browser"].as_str().filter(|v| !v.is_empty()).unwrap_or(if self.tools.cookies_file.exists() { "cookies.txt" } else { "-" }).into()),
        ]
    }

    pub fn api(self: &Arc<Self>, path: &str, body: &Value) -> Result<Value, String> {
        let parts: Vec<&str> = path.trim_matches('/').split('/').collect();
        match parts.as_slice() {
            ["api", "status"] => Ok(json!({
                "ytdlp": self.ytdlp_version(), "ffmpeg": self.tools.ffmpeg.is_some(), "deno": self.tools.qjs.is_some(),
                "lan_url": null, "local": true, "cookies_file": self.tools.cookies_file.exists(), "app": true,
                "fast_youtube": self.tools.deno.exists(),
            })),
            ["api", "fast-youtube"] => {
                self.tools.ensure_deno().map_err(|e| {
                    self.diag.log("DENO", &e);
                    e
                })?;
                Ok(json!({"ok": true}))
            }
            ["api", "settings"] => {
                if body.is_object() {
                    self.store.settings.update(|m| {
                        let d = arg(body, "download_dir");
                        if !d.is_empty() {
                            m.insert("download_dir".into(), json!(d));
                        }
                        if let Some(a) = body["auto_clip"].as_bool() {
                            m.insert("auto_clip".into(), json!(a));
                        }
                        if let Some(t) = body["theme"].as_str().filter(|t| ["ikut", "terang", "gelap"].contains(t)) {
                            m.insert("theme".into(), json!(t));
                        }
                        if let Some(c) = body["cookies_browser"].as_str() {
                            if ["", "firefox", "edge", "chrome", "brave", "opera"].contains(&c) {
                                m.insert("cookies_browser".into(), json!(c));
                            }
                        }
                    });
                }
                Ok(self.store.settings())
            }
            ["api", "info"] => {
                let url = arg(body, "url");
                if !url.starts_with("http") {
                    return Err("Tempel link yang diawali http:// atau https://".into());
                }
                let cookies = self.store.settings()["cookies_browser"].as_str().unwrap_or("").to_string();
                self.tools.info(url, &cookies).map(|(mut s, note)| {
                    if !note.is_empty() {
                        // Browser login can't be read: stop trying it on every link.
                        self.store.settings.update(|m| {
                            m.insert("cookies_browser".into(), json!(""));
                        });
                        s["note"] = json!(note);
                    }
                    s
                }).map_err(|e| {
                    self.diag.log("CEK", &format!("{} · {url} → {}", detect_platform(url).1, e.trim()));
                    clean_error(&e)
                })
            }
            ["api", "download"] => self.start_download(body),
            ["api", "download-many"] => {
                let urls: Vec<String> = body["urls"].as_array().map(|a| a.iter().filter_map(|u| u.as_str().map(String::from)).collect()).unwrap_or_default();
                let mut seen = std::collections::HashSet::new();
                let mut ids = vec![];
                for u in urls.iter().map(|u| u.trim()).filter(|u| u.starts_with("http")) {
                    if !seen.insert(u.to_string()) {
                        continue;
                    }
                    let mut b = body.clone();
                    b["url"] = json!(u);
                    b["engine"] = json!("auto");
                    b["title"] = json!(u);
                    if let Ok(r) = self.start_download(&b) {
                        ids.push(r["job_id"].clone());
                    }
                }
                if ids.is_empty() {
                    return Err("Tidak ada link yang valid. Tulis satu link per baris.".into());
                }
                Ok(json!({"job_ids": ids}))
            }
            ["api", "jobs"] => {
                let order = self.order.lock().unwrap().clone();
                let jobs = self.jobs.lock().unwrap();
                let mut waiting = 0;
                let list: Vec<Value> = order
                    .iter()
                    .filter_map(|id| jobs.get(id))
                    .map(|j| {
                        let mut v = j.state.lock().unwrap().clone();
                        if let Some(o) = v.as_object_mut() {
                            o.remove("req");
                        }
                        if v["status"] == "queued" {
                            waiting += 1;
                            v["position"] = json!(waiting);
                        }
                        v
                    })
                    .collect();
                Ok(Value::Array(list))
            }
            ["api", "retry", id] => {
                let req = {
                    let jobs = self.jobs.lock().unwrap();
                    let j = jobs.get(*id).ok_or("Tugas tidak ditemukan")?;
                    let st = j.state.lock().unwrap();
                    if !["error", "cancelled"].contains(&st["status"].as_str().unwrap_or("")) {
                        return Err("Tugas ini masih berjalan.".into());
                    }
                    let mut req = st["req"].clone();
                    if body["without_extras"] == true {
                        req["subs"] = json!("");
                        req["start"] = json!("");
                        req["end"] = json!("");
                    }
                    req
                };
                let r = self.start_download(&req)?;
                self.order.lock().unwrap().retain(|o| o != id);
                Ok(r)
            }
            ["api", "jobs", "clear"] => {
                let jobs = self.jobs.lock().unwrap();
                self.order.lock().unwrap().retain(|id| {
                    jobs.get(id).map(|j| !["done", "error", "cancelled"].contains(&j.state.lock().unwrap()["status"].as_str().unwrap_or(""))).unwrap_or(false)
                });
                Ok(json!({"ok": true}))
            }
            ["api", "job", id] => {
                let jobs = self.jobs.lock().unwrap();
                jobs.get(*id).map(|j| j.state.lock().unwrap().clone()).ok_or_else(|| "Tugas tidak ditemukan".into())
            }
            ["api", "cancel", id] => {
                if let Some(j) = self.jobs.lock().unwrap().get(*id) {
                    j.cancel.store(true, Ordering::SeqCst);
                    j.set(|s| {
                        if s["status"] == "queued" {
                            s["status"] = json!("cancelled");
                            s["stage"] = json!("Dibatalkan");
                        } else {
                            s["stage"] = json!("Membatalkan...");
                        }
                    });
                    if let Some(c) = j.child.lock().unwrap().as_ref() {
                        let _ = c.lock().unwrap().kill();
                    }
                }
                Ok(json!({"ok": true}))
            }
            ["api", "open", id] => {
                let target = if *id == "folder" { None } else { self.file_of(id) };
                match target.filter(|p| p.exists()) {
                    Some(p) => util::reveal(&p),
                    None => {
                        let d = self.store.download_dir();
                        let _ = std::fs::create_dir_all(&d);
                        util::reveal(&d);
                    }
                }
                Ok(json!({"ok": true}))
            }
            ["api", "openfile", id] => {
                if let Some(p) = self.file_of(id).filter(|p| p.exists()) {
                    util::open_external(&p.to_string_lossy());
                }
                Ok(json!({"ok": true}))
            }
            ["api", "history"] => Ok(Value::Array(
                self.store
                    .history_list()
                    .into_iter()
                    .map(|mut h| {
                        let exists = h["file"].as_str().map(|f| Path::new(f).exists()).unwrap_or(false);
                        h["exists"] = json!(exists);
                        h
                    })
                    .collect(),
            )),
            ["api", "history", "clear"] => {
                self.store.history.save(&json!([]));
                Ok(json!({"ok": true}))
            }
            ["api", "open-url"] => {
                let u = arg(body, "url");
                if u.starts_with("https://") || u.starts_with("http://") {
                    util::open_external(u);
                }
                Ok(json!({"ok": true}))
            }
            // ------------------------------------------------ standard features
            ["standar", "state"] => Ok(self.standar.state_json(self.qr_file.is_some())),
            ["standar", "refresh"] => {
                self.standar.refresh(true);
                Ok(self.standar.state_json(self.qr_file.is_some()))
            }
            ["standar", "update"] => Ok(self.updater.state()),
            ["standar", "update", "start"] => {
                let up = self.standar.state_json(false)["update"].clone();
                self.updater.start(&up)?;
                Ok(self.updater.state())
            }
            ["standar", "update", "cancel"] => {
                self.updater.cancel();
                Ok(json!({"ok": true}))
            }
            ["standar", "update", "install"] => {
                let busy = self.jobs.lock().unwrap().values().any(|j| {
                    ["queued", "downloading", "processing"].contains(&j.state.lock().unwrap()["status"].as_str().unwrap_or(""))
                });
                if busy {
                    return Err("Masih ada unduhan yang berjalan. Tunggu selesai atau batalkan dulu, lalu tekan Pasang lagi.".into());
                }
                self.updater.install().map_err(|e| {
                    self.diag.log("UPDATE", &e);
                    e
                })?;
                if let Some(quit) = self.on_quit.get() {
                    quit();
                }
                Ok(json!({"ok": true}))
            }
            ["standar", "read"] => {
                self.standar.mark_all_read();
                Ok(json!({"ok": true}))
            }
            ["standar", "important", id] => {
                self.standar.important_seen(id);
                Ok(json!({"ok": true}))
            }
            ["standar", "nudge", choice] => {
                self.standar.nudge(choice);
                Ok(json!({"ok": true}))
            }
            ["standar", "report"] => Ok(self.report()),
            ["standar", "report", "clear"] => {
                self.diag.clear();
                Ok(self.report())
            }
            ["standar", "save-qr"] => {
                let src = self.qr_file.clone().ok_or("Gambar QR tidak tersedia")?;
                let dest = util::unique_path(&self.store.download_dir(), &format!("{} - dukung pengembang.png", config::APP_NAME));
                std::fs::copy(&src, &dest).map_err(|e| e.to_string())?;
                util::reveal(&dest);
                Ok(json!({"ok": true, "file": dest.to_string_lossy()}))
            }
            _ => Err(format!("Perintah tidak dikenal: {path}")),
        }
    }

    fn report(&self) -> Value {
        let extra = self.extra();
        json!({"text": self.diag.report(&self.version, &extra, 12_000), "issue_url": self.diag.issue_url(&self.version, &extra)})
    }

    fn file_of(&self, id: &str) -> Option<PathBuf> {
        if let Some(j) = self.jobs.lock().unwrap().get(id) {
            if let Some(f) = j.state.lock().unwrap()["file"].as_str() {
                return Some(PathBuf::from(f));
            }
        }
        self.store.history_list().into_iter().find(|h| h["id"] == id).and_then(|h| h["file"].as_str().map(PathBuf::from))
    }

    fn start_download(self: &Arc<Self>, body: &Value) -> Result<Value, String> {
        let url = arg(body, "url").to_string();
        if !url.starts_with("http") {
            return Err("Link tidak valid".into());
        }
        let fmt = match arg(body, "format") {
            "" => "mp4",
            f @ ("mp4" | "mp3" | "m4a" | "asli") => f,
            _ => return Err("Format tidak dikenal".into()),
        }
        .to_string();
        if (fmt == "mp3" || fmt == "m4a") && self.tools.ffmpeg.is_none() {
            return Err("FFmpeg tidak ditemukan, format ini butuh FFmpeg.".into());
        }
        let quality = body["quality"].as_str().unwrap_or("best").to_string();
        let mut engine = body["engine"].as_str().unwrap_or("yt-dlp").to_string();
        if detect_platform(&url).0 == "threads" {
            engine = "threads".into();
        }
        let title = body["title"].as_str().filter(|t| !t.is_empty()).unwrap_or("Unduhan").to_string();
        let pname = detect_platform(&url).1.to_string();
        let time = |k: &str| -> Result<Option<f64>, String> {
            let t = arg(body, k);
            if t.trim().is_empty() {
                return Ok(None);
            }
            parse_time(t).map(Some).ok_or_else(|| format!("Waktu \"{t}\" tidak dikenali. Tulis seperti 1:30 atau 01:02:03."))
        };
        let extras = Extras {
            start: time("start")?,
            end: time("end")?,
            subs: match arg(body, "subs") {
                s @ ("file" | "embed") => s.to_string(),
                _ => String::new(),
            },
            // Chosen items of a carousel, e.g. "1,3" (playlist videos come in as separate downloads).
            items: arg(body, "items").chars().filter(|c| c.is_ascii_digit() || *c == ',').collect(),
        };
        if let (Some(a), Some(b)) = (extras.start, extras.end) {
            if b <= a {
                return Err("Waktu selesai harus setelah waktu mulai.".into());
            }
        }
        let id = format!("{:x}{:x}", util::now() as u64, self.counter.fetch_add(1, Ordering::SeqCst));
        let job = Arc::new(Job {
            id: id.clone(),
            state: Mutex::new(json!({
                "id": id, "status": "queued", "stage": "Menunggu giliran...", "progress": 0, "title": title, "platform": pname,
                "format": fmt, "quality": quality, "url": url,
                "cut": extras.is_cut(), "subs": extras.subs,
                "req": body.clone(),
            })),
            cancel: AtomicBool::new(false),
            child: Mutex::new(None),
        });
        self.jobs.lock().unwrap().insert(id.clone(), job.clone());
        self.order.lock().unwrap().push(id.clone());
        let ticket = {
            let mut t = self.turn.lock().unwrap();
            t.0 += 1;
            t.0 - 1
        };
        let me = self.clone();
        std::thread::spawn(move || {
            // Wait for our turn: one download at a time keeps the connection and the disk fast.
            {
                let mut t = me.turn.lock().unwrap();
                while t.1 != ticket {
                    t = me.turn_cv.wait(t).unwrap();
                }
            }
            if !job.cancelled() {
                me.run_job(&job, &url, &fmt, &quality, &engine, &title, &pname, &extras);
            }
            let mut t = me.turn.lock().unwrap();
            t.1 += 1;
            me.turn_cv.notify_all();
        });
        Ok(json!({"job_id": id}))
    }

    #[allow(clippy::too_many_arguments)]
    fn run_job(&self, job: &Arc<Job>, url: &str, fmt: &str, quality: &str, engine: &str, title: &str, pname: &str, x: &Extras) {
        let work = self.tmp_dir.join(&job.id);
        let cookies = self.store.settings()["cookies_browser"].as_str().unwrap_or("").to_string();
        let mut engine = engine.to_string();
        let mut title = title.to_string();
        let mut fmt = fmt.to_string();
        // Links added in bulk are checked here, when their turn comes.
        if engine == "auto" {
            job.set(|s| s["stage"] = json!("Memeriksa link..."));
            match self.tools.info(url, &cookies) {
                Ok((info, _)) => {
                    engine = info["engine"].as_str().unwrap_or("yt-dlp").to_string();
                    title = info["title"].as_str().unwrap_or(&title).to_string();
                    if info["kind"] == "image" {
                        fmt = "asli".into();
                    }
                    let t = title.clone();
                    let f = fmt.clone();
                    job.set(|s| {
                        s["title"] = json!(t);
                        s["format"] = json!(f);
                    });
                }
                Err(e) => {
                    self.diag.log("CEK", &format!("{pname} · {url} → {}", e.trim()));
                    let msg = clean_error(&e);
                    let detail = error_detail(&e);
                    job.set(|s| {
                        s["status"] = json!("error");
                        s["stage"] = json!("Gagal");
                        s["error"] = json!(msg);
                        s["detail"] = json!(detail);
                    });
                    return;
                }
            }
        }
        let (fmt, title) = (fmt.as_str(), title.as_str());
        let mut attempt = self.tools.download(url, fmt, quality, &engine, &cookies, x, &work, job.as_ref());
        // Subtitles are often rate-limited by YouTube: still deliver the video, without them.
        if let Err(e) = &attempt {
            if !x.subs.is_empty() && !job.cancelled() && e.to_lowercase().contains("subtitle") {
                self.diag.log("SUBTITLE", &format!("{pname} · {url} → {}", error_detail(e)));
                let _ = std::fs::remove_dir_all(&work);
                job.set(|s| {
                    s["stage"] = json!("Subtitle gagal diambil, mengunduh video tanpa subtitle...");
                    s["subs"] = json!("");
                    s["note"] = json!("Subtitle tidak bisa diambil (dibatasi platform), video diunduh tanpa subtitle.");
                });
                let mut x2 = x.clone();
                x2.subs = String::new();
                attempt = self.tools.download(url, fmt, quality, &engine, &cookies, &x2, &work, job.as_ref());
            }
        }
        let result = attempt.and_then(|(files, t)| self.finish(job, files, t.as_deref().unwrap_or(title), pname, fmt));
        if let Err(e) = result {
            if job.cancelled() {
                job.set(|s| {
                    s["status"] = json!("cancelled");
                    s["stage"] = json!("Dibatalkan");
                });
            } else {
                self.diag.log("UNDUH", &format!("{pname} · {fmt} {quality} · {url} → {}", e.trim()));
                let msg = clean_error(&e);
                let detail = error_detail(&e);
                job.set(|s| {
                    s["status"] = json!("error");
                    s["stage"] = json!("Gagal");
                    s["error"] = json!(msg);
                    s["detail"] = json!(detail);
                });
            }
        }
        let _ = std::fs::remove_dir_all(&work);
    }

    fn finish(&self, job: &Arc<Job>, files: Vec<PathBuf>, title: &str, pname: &str, fmt: &str) -> Result<(), String> {
        let dest_dir = self.store.download_dir();
        let is_sub = |f: &PathBuf| {
            let e = f.extension().map(|e| e.to_string_lossy().to_lowercase()).unwrap_or_default();
            ["srt", "vtt", "ass"].contains(&e.as_str())
        };
        let (mut subs, media): (Vec<PathBuf>, Vec<PathBuf>) = files.iter().cloned().partition(|f| is_sub(f));
        let embedded = job.state.lock().unwrap()["subs"] == "embed";
        if embedded && media.len() == 1 {
            subs.clear(); // already inside the video
        }
        let files: Vec<PathBuf> = if embedded && media.len() == 1 { media.clone() } else { files };
        let final_path = if media.len() == 1 && !subs.is_empty() {
            // Video + subtitle files: keep them side by side with matching names (players load them automatically).
            let name = media[0].file_name().unwrap().to_string_lossy().to_string();
            let target = util::unique_path(&dest_dir, &name);
            move_file(&media[0], &target)?;
            let stem = target.file_stem().unwrap().to_string_lossy().to_string();
            let media_stem = media[0].file_stem().unwrap().to_string_lossy().to_string();
            for sub in &subs {
                let sname = sub.file_name().unwrap().to_string_lossy().to_string();
                let rest = sname.strip_prefix(&media_stem).unwrap_or(&sname).trim_start_matches('.').to_string();
                let _ = move_file(sub, &util::unique_path(&dest_dir, &format!("{stem}.{rest}")));
            }
            target
        } else if files.len() == 1 {
            let name = files[0].file_name().unwrap().to_string_lossy().to_string();
            let target = util::unique_path(&dest_dir, &name);
            move_file(&files[0], &target)?;
            target
        } else {
            job.set(|s| s["stage"] = json!("Membungkus berkas ke ZIP..."));
            let target = util::unique_path(&dest_dir, &format!("{}.zip", util::safe_name(title)));
            zip_files(&files, &target)?;
            target
        };
        let size = std::fs::metadata(&final_path).map(|m| m.len()).unwrap_or(0);
        let filename = final_path.file_name().unwrap().to_string_lossy().to_string();
        let file = final_path.to_string_lossy().to_string();
        job.set(|s| {
            s["status"] = json!("done");
            s["progress"] = json!(100);
            s["stage"] = json!("Selesai");
            s["file"] = json!(file);
            s["filename"] = json!(filename);
            s["size"] = json!(size);
            s["files"] = json!(files.len() - subs.len());
            s["subs_files"] = json!(subs.len());
        });
        self.store.add_history(json!({
            "id": job.id, "title": title, "platform": pname, "format": fmt, "file": file,
            "filename": filename, "size": size, "time": util::stamp(),
        }));
        self.standar.record_success();
        Ok(())
    }
}

/// rename, or copy + delete when the download folder is on another drive.
fn move_file(from: &Path, to: &Path) -> Result<(), String> {
    if std::fs::rename(from, to).is_ok() {
        return Ok(());
    }
    std::fs::copy(from, to).map_err(|e| format!("Gagal menyimpan berkas: {e}"))?;
    let _ = std::fs::remove_file(from);
    Ok(())
}

fn zip_files(files: &[PathBuf], target: &Path) -> Result<(), String> {
    let f = std::fs::File::create(target).map_err(|e| e.to_string())?;
    let mut z = zip::ZipWriter::new(f);
    let opts = zip::write::SimpleFileOptions::default().compression_method(zip::CompressionMethod::Stored).large_file(true);
    for p in files {
        let name = p.file_name().unwrap().to_string_lossy().to_string();
        z.start_file(name, opts).map_err(|e| e.to_string())?;
        let mut src = std::fs::File::open(p).map_err(|e| e.to_string())?;
        std::io::copy(&mut src, &mut z).map_err(|e| e.to_string())?;
    }
    z.finish().map_err(|e| e.to_string())?.flush().map_err(|e| e.to_string())
}

/// For tests: the job state of a running download.
pub fn wait_job(app: &Arc<App>, id: &str, secs: u64) -> Value {
    static _UNUSED: OnceLock<()> = OnceLock::new();
    for _ in 0..secs * 4 {
        let s = app.api(&format!("/api/job/{id}"), &Value::Null).unwrap();
        if ["done", "error", "cancelled"].contains(&s["status"].as_str().unwrap_or("")) {
            return s;
        }
        std::thread::sleep(std::time::Duration::from_millis(250));
    }
    app.api(&format!("/api/job/{id}"), &Value::Null).unwrap()
}
