//! Local problem log for bug reports. Stays on the computer: nothing is sent unless the user
//! copies it or opens a GitHub issue themselves. Links are stored without their ?query part.
use crate::{config, util};
use std::io::Write;
use std::path::PathBuf;
use std::sync::Mutex;

const MAX_BYTES: u64 = 120_000;

pub struct Diag {
    file: PathBuf,
    lock: Mutex<()>,
}

impl Diag {
    pub fn new(file: PathBuf) -> Self {
        Self { file, lock: Mutex::new(()) }
    }

    pub fn log(&self, tag: &str, message: &str) {
        let _g = self.lock.lock().unwrap();
        let line = format!("[{}] {tag}: {}\n", util::stamp_secs(), util::clean_links(message));
        if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(&self.file) {
            let _ = f.write_all(line.as_bytes());
        }
        if std::fs::metadata(&self.file).map(|m| m.len() > MAX_BYTES).unwrap_or(false) {
            if let Ok(text) = std::fs::read_to_string(&self.file) {
                let mut start = text.len().saturating_sub(MAX_BYTES as usize / 2);
                while !text.is_char_boundary(start) {
                    start += 1;
                }
                let keep = &text[start..];
                let keep = keep.split_once('\n').map(|x| x.1).unwrap_or(keep);
                let _ = std::fs::write(&self.file, keep);
            }
        }
    }

    pub fn clear(&self) {
        let _ = std::fs::remove_file(&self.file);
    }

    pub fn report(&self, version: &str, extra: &[(String, String)], max_log: usize) -> String {
        let mut out = vec![
            format!("Aplikasi : {} v{version} (laptop)", config::APP_NAME),
            format!("Sistem   : {} {}", std::env::consts::OS, std::env::consts::ARCH),
        ];
        for (k, v) in extra {
            out.push(format!("{k:<9}: {v}"));
        }
        out.push(String::new());
        let log = std::fs::read_to_string(&self.file).unwrap_or_default();
        if log.trim().is_empty() {
            out.push("(Belum ada catatan masalah.)".into());
        } else {
            out.push("Catatan masalah terbaru:".into());
            if log.len() > max_log {
                let mut start = log.len() - max_log;
                while !log.is_char_boundary(start) {
                    start += 1;
                }
                let tail = &log[start..];
                out.push(format!("…\n{}", tail.split_once('\n').map(|x| x.1).unwrap_or(tail)));
            } else {
                out.push(log);
            }
        }
        out.join("\n").trim_end().to_string()
    }

    pub fn issue_url(&self, version: &str, extra: &[(String, String)]) -> String {
        let body = format!(
            "Ceritakan singkat apa yang terjadi dan link yang dicoba (boleh disamarkan):\n\n\n---\n```\n{}\n```",
            self.report(version, extra, 5_000)
        );
        let mut u = url::Url::parse(&format!("{}/issues/new", config::REPO_URL)).unwrap();
        u.query_pairs_mut()
            .append_pair("title", &format!("Laporan masalah {} (laptop)", config::APP_NAME))
            .append_pair("body", &body);
        u.to_string()
    }
}
