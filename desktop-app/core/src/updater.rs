//! "Perbarui sekarang": downloads the new installer, checks it against the SHA-256 GitHub publishes,
//! then runs it. The installer replaces the program files only; settings, history and results stay.
use crate::{config, util};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;

pub struct Updater {
    dir: PathBuf,
    state: Mutex<Value>,
    cancel: AtomicBool,
    busy: AtomicBool,
}

fn idle() -> Value {
    json!({"status": "idle"})
}

/// Only installers from this project's own releases are ever run.
fn trusted(url: &str) -> bool {
    url.starts_with(&format!("{}/releases/download/", config::REPO_URL)) && url.to_lowercase().ends_with(".exe")
}

fn sha256(path: &Path) -> std::io::Result<String> {
    let mut f = std::fs::File::open(path)?;
    let mut h = Sha256::new();
    std::io::copy(&mut f, &mut h)?;
    Ok(h.finalize().iter().map(|b| format!("{b:02x}")).collect())
}

impl Updater {
    pub fn new(dir: PathBuf) -> Self {
        let _ = std::fs::remove_dir_all(&dir); // an installer from an earlier update is no longer needed
        Self { dir, state: Mutex::new(idle()), cancel: AtomicBool::new(false), busy: AtomicBool::new(false) }
    }

    pub fn state(&self) -> Value {
        self.state.lock().unwrap().clone()
    }

    fn set(&self, v: Value) {
        *self.state.lock().unwrap() = v;
    }

    pub fn cancel(&self) {
        self.cancel.store(true, Ordering::SeqCst);
    }

    /// Starts the download in the background. `release` is the "update" object of the bell.
    pub fn start(self: &Arc<Self>, release: &Value) -> Result<(), String> {
        let url = release["download"].as_str().unwrap_or("").to_string();
        let sha = release["sha256"].as_str().unwrap_or("").to_string();
        if !trusted(&url) || sha.len() != 64 {
            return Err("Pembaruan ini belum bisa dipasang otomatis. Pakai tombol Halaman rilis.".into());
        }
        if self.busy.swap(true, Ordering::SeqCst) {
            return Ok(());
        }
        self.cancel.store(false, Ordering::SeqCst);
        let version = release["version"].as_str().unwrap_or("").to_string();
        let size = release["size"].as_u64().unwrap_or(0);
        self.set(json!({"status": "downloading", "version": version, "percent": 0}));
        let me = self.clone();
        std::thread::spawn(move || {
            let file = me.dir.join(url.rsplit('/').next().unwrap_or("Ambilin-Setup.exe"));
            let r = me.fetch(&url, &sha, size, &version, &file);
            me.set(match r {
                Ok(()) => json!({"status": "ready", "version": version, "file": file.to_string_lossy()}),
                Err(e) => {
                    let _ = std::fs::remove_file(&file);
                    if me.cancel.load(Ordering::SeqCst) { idle() } else { json!({"status": "error", "message": e}) }
                }
            });
            me.busy.store(false, Ordering::SeqCst);
        });
        Ok(())
    }

    fn fetch(&self, url: &str, sha: &str, size: u64, version: &str, file: &Path) -> Result<(), String> {
        let broken = |_| "Unduhan pembaruan terputus. Periksa internet, lalu coba lagi.".to_string();
        std::fs::create_dir_all(&self.dir).map_err(|e| e.to_string())?;
        let resp = ureq::AgentBuilder::new()
            .timeout_connect(Duration::from_secs(20))
            .timeout_read(Duration::from_secs(60))
            .try_proxy_from_env(true)
            .build()
            .get(url)
            .call()
            .map_err(|_| "Berkas pembaruan tidak bisa diunduh. Periksa internet, lalu coba lagi.".to_string())?;
        let total = resp.header("Content-Length").and_then(|v| v.parse().ok()).filter(|n| *n > 0).unwrap_or(size);
        let mut src = resp.into_reader();
        let mut out = std::fs::File::create(file).map_err(|e| e.to_string())?;
        let mut buf = vec![0u8; 128 * 1024];
        let mut done = 0u64;
        loop {
            if self.cancel.load(Ordering::SeqCst) {
                return Err("Dibatalkan".into());
            }
            let n = src.read(&mut buf).map_err(broken)?;
            if n == 0 {
                break;
            }
            out.write_all(&buf[..n]).map_err(|e| e.to_string())?;
            done += n as u64;
            let percent = if total > 0 { (done * 100 / total).min(100) } else { 0 };
            self.set(json!({"status": "downloading", "version": version, "percent": percent}));
        }
        drop(out);
        if sha256(file).map_err(|e| e.to_string())? != sha.to_lowercase() {
            return Err("Berkas pembaruan rusak saat diunduh, jadi tidak dipasang. Coba lagi.".into());
        }
        Ok(())
    }

    /// Runs the installer: progress window only, then it opens the new Ambilin by itself.
    pub fn install(&self) -> Result<(), String> {
        let s = self.state();
        let file = s["file"].as_str().filter(|_| s["status"] == "ready").ok_or("Pembaruan belum selesai diunduh.")?;
        util::hidden(Path::new(file))
            .args(["/P", "/R", "/UPDATE"])
            .spawn()
            .map(|_| ())
            .map_err(|e| format!("Installer tidak bisa dibuka: {e}"))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn only_own_installers_with_checksum() {
        let ok = format!("{}/releases/download/v1.0.9/Ambilin-Laptop-Setup-9.exe", config::REPO_URL);
        assert!(trusted(&ok));
        assert!(!trusted("https://github.com/orang-lain/ambilin/releases/download/v1/Setup.exe"));
        assert!(!trusted(&ok.replace(".exe", ".zip")));
        let u = Arc::new(Updater::new(std::env::temp_dir().join("ambilin-upd-test")));
        assert!(u.start(&json!({"download": ok, "version": "1.0.9"})).is_err()); // no checksum
        assert!(u.install().is_err());
        assert_eq!(u.state()["status"], "idle");
    }
}
