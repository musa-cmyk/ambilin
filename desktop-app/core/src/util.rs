use regex::Regex;
use std::path::{Path, PathBuf};
use std::process::Command;
use std::sync::OnceLock;
use std::time::{SystemTime, UNIX_EPOCH};

pub fn now() -> f64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs_f64()).unwrap_or(0.0)
}

/// Local time, e.g. "2026-12-20 16:05".
pub fn stamp() -> String {
    chrono::Local::now().format("%Y-%m-%d %H:%M").to_string()
}

pub fn stamp_secs() -> String {
    chrono::Local::now().format("%Y-%m-%d %H:%M:%S").to_string()
}

macro_rules! re {
    ($name:ident, $pat:expr) => {
        pub fn $name() -> &'static ::regex::Regex {
            static R: ::std::sync::OnceLock<::regex::Regex> = ::std::sync::OnceLock::new();
            R.get_or_init(|| ::regex::Regex::new($pat).unwrap())
        }
    };
}
pub(crate) use re;

re!(link_re, r#"https?://[^\s"'<>]+"#);
re!(query_re, r#"(https?://[^\s?#"']+)[?#][^\s"']*"#);

/// All links in a piece of text, in order, without duplicates.
pub fn links(text: &str) -> Vec<String> {
    let mut out: Vec<String> = Vec::new();
    for m in link_re().find_iter(text) {
        let l = m.as_str().trim_end_matches(['.', ',', ')', ']']).to_string();
        if !out.contains(&l) {
            out.push(l);
        }
    }
    out
}

/// Removes the query part of links (tracking codes, tokens).
pub fn clean_links(text: &str) -> String {
    query_re().replace_all(text, "$1").into_owned()
}

/// Platform key and display name.
pub fn detect_platform(url: &str) -> (&'static str, &'static str) {
    static PLATFORMS: OnceLock<Vec<(&'static str, &'static str, Regex)>> = OnceLock::new();
    let list = PLATFORMS.get_or_init(|| {
        [
            ("youtube", "YouTube", r"(?i)(youtube\.com|youtu\.be|youtube-nocookie\.com)"),
            ("tiktok", "TikTok", r"(?i)tiktok\.com"),
            ("instagram", "Instagram", r"(?i)(instagram\.com|instagr\.am)"),
            ("facebook", "Facebook", r"(?i)(facebook\.com|fb\.watch|fb\.com)"),
            ("x", "X", r"(?i)((^|[/.])(twitter|x)\.com/|//t\.co/)"),
            ("threads", "Threads", r"(?i)threads\.(net|com)/"),
            ("pinterest", "Pinterest", r"(?i)(pinterest\.[a-z.]+|pin\.it)"),
            ("telegram", "Telegram", r"(?i)(t\.me|telegram\.me|telegram\.dog)/"),
        ]
        .into_iter()
        .map(|(k, n, p)| (k, n, Regex::new(p).unwrap()))
        .collect()
    });
    list.iter().find(|(_, _, r)| r.is_match(url)).map(|(k, n, _)| (*k, *n)).unwrap_or(("lain", "Lainnya"))
}

/// File-name-safe title, max 80 chars.
pub fn safe_name(title: &str) -> String {
    static R: OnceLock<Regex> = OnceLock::new();
    let r = R.get_or_init(|| Regex::new(r#"[\\/:*?"<>|%\r\n\t]+"#).unwrap());
    let s = r.replace_all(title, " ");
    let s: String = s.split_whitespace().collect::<Vec<_>>().join(" ");
    let s: String = s.chars().take(80).collect();
    let s = s.trim().trim_end_matches('.').to_string();
    if s.is_empty() { "unduhan".into() } else { s }
}

/// "name.ext" → first free "name (2).ext", … inside folder.
pub fn unique_path(folder: &Path, name: &str) -> PathBuf {
    let _ = std::fs::create_dir_all(folder);
    let mut target = folder.join(name);
    let (stem, ext) = match name.rfind('.') {
        Some(i) if i > 0 => (&name[..i], &name[i..]),
        _ => (name, ""),
    };
    let mut n = 2;
    while target.exists() {
        target = folder.join(format!("{stem} ({n}){ext}"));
        n += 1;
    }
    target
}

/// A command whose console window stays hidden on Windows.
pub fn hidden(program: &Path) -> Command {
    #[allow(unused_mut)]
    let mut c = Command::new(program);
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        c.creation_flags(0x0800_0000); // CREATE_NO_WINDOW
    }
    c.env("PYTHONIOENCODING", "utf-8");
    c
}

/// Opens a link in the default browser, or a folder/file in Explorer.
pub fn open_external(target: &str) {
    #[cfg(windows)]
    {
        let _ = hidden(Path::new("explorer")).arg(target).spawn();
    }
    #[cfg(not(windows))]
    {
        let _ = Command::new("xdg-open").arg(target).spawn();
    }
}

/// Shows a file selected in Explorer (or opens its folder elsewhere).
pub fn reveal(path: &Path) {
    #[cfg(windows)]
    {
        if path.is_file() {
            // explorer needs /select,"C:\path with spaces.mp4" exactly; Rust's own quoting breaks it.
            use std::os::windows::process::CommandExt;
            let _ = Command::new("explorer").raw_arg(format!("/select,\"{}\"", path.display())).spawn();
        } else {
            let _ = Command::new("explorer").arg(path).spawn();
        }
    }
    #[cfg(not(windows))]
    {
        let dir = if path.is_file() { path.parent().unwrap_or(path) } else { path };
        let _ = Command::new("xdg-open").arg(dir).spawn();
    }
}

/// Friendlier messages for common yt-dlp errors.
/// The technical line behind an error (shown under "Detail" so problems can be reported precisely).
pub fn error_detail(raw: &str) -> String {
    let ansi = Regex::new(r"\x1b\[[0-9;]*m").unwrap();
    let msg = ansi.replace_all(raw, "");
    let line = msg
        .lines()
        .rev()
        .find(|l| l.contains("ERROR"))
        .or_else(|| msg.lines().rev().find(|l| !l.trim().is_empty()))
        .unwrap_or("")
        .replace("ERROR: ", "");
    // never show secrets that may appear in URLs
    let q = Regex::new(r"(?i)([?&](token|sig|signature|key|access_token)=)[^&\s]+").unwrap();
    q.replace_all(line.trim(), "${1}…").chars().take(300).collect()
}

pub fn clean_error(raw: &str) -> String {
    let ansi = Regex::new(r"\x1b\[[0-9;]*m").unwrap();
    let msg = ansi.replace_all(raw, "");
    let msg = msg
        .lines()
        .rev()
        .find(|l| l.contains("ERROR"))
        .unwrap_or_else(|| msg.lines().last().unwrap_or(""))
        .replace("ERROR: ", "")
        .trim()
        .to_string();
    let low = msg.to_lowercase();
    if low.contains("cookie database") || low.contains("dpapi") || low.contains("failed to decrypt") || low.contains("app-bound") {
        return "Login dari browser tidak bisa dibaca. Chrome dan Edge mengunci data loginnya. Buka Pengaturan, \
                pilih Firefox, atau pilih \"Tidak dipakai\" (YouTube, TikTok, Pinterest, dan Telegram tidak butuh login)."
            .into();
    }
    if ["login", "cookies", "rate-limit", "private", "authenticat"].iter().any(|k| low.contains(k)) {
        return "Konten ini butuh login atau sedang dibatasi platform. Buka Pengaturan, pilih browser tempat Anda login \
                (disarankan Firefox), atau coba lagi nanti."
            .into();
    }
    if low.contains("unsupported url") {
        return "Link ini belum didukung. Pastikan link mengarah ke satu postingan/video.".into();
    }
    if low.contains("no video") {
        return "Tidak ada video di link ini (mungkin postingan foto).".into();
    }
    if low.contains("404") || low.contains("not found") {
        return "Link tidak ditemukan (mungkin sudah dihapus atau salah ketik).".into();
    }
    if low.contains("subtitle") {
        return "Subtitle tidak bisa diambil (sering dibatasi YouTube, terutama terjemahan otomatis). Coba lagi tanpa subtitle.".into();
    }
    if low.contains("429") || low.contains("too many requests") {
        return "Platform sedang membatasi karena terlalu banyak permintaan. Tunggu beberapa menit, lalu klik Coba lagi.".into();
    }
    if low.contains("403") || low.contains("forbidden") {
        return "Platform menolak unduhan (403). Klik Coba lagi; kalau tetap gagal, buka Pengaturan → Percepat YouTube atau tunggu mesin diperbarui.".into();
    }
    if low.contains("ffmpeg") || low.contains("postprocessing") || low.contains("conversion failed") {
        return "Gagal mengolah berkas (potong/gabung/konversi). Klik Coba lagi, atau coba tanpa potongan/subtitle.".into();
    }
    if ["getaddrinfo", "timed out", "name resolution", "connection refused", "connection reset", "network is unreachable", "no route to host", "failed to resolve"]
        .iter()
        .any(|k| low.contains(k))
    {
        return "Gagal terhubung. Periksa koneksi internet, lalu klik Coba lagi.".into();
    }
    if low.contains("unable to download") {
        return "Unduhan terputus atau ditolak platform. Klik Coba lagi; detail teknis ada di bawah.".into();
    }
    if msg.is_empty() {
        return "Terjadi kesalahan yang tidak diketahui.".into();
    }
    msg.chars().take(400).collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn platforms() {
        assert_eq!(detect_platform("https://x.com/a/status/1").0, "x");
        assert_eq!(detect_platform("https://box.com/a").0, "lain");
        assert_eq!(detect_platform("https://www.threads.com/share/ABC").0, "threads");
        assert_eq!(detect_platform("https://t.me/kanal/5").0, "telegram");
        assert_eq!(detect_platform("https://youtu.be/x").0, "youtube");
    }
    #[test]
    fn helpers() {
        assert_eq!(clean_links("a https://x.com/s/1?t=9&u=2 b"), "a https://x.com/s/1 b");
        assert_eq!(links("lihat https://a.com/1, dan https://b.com/2."), vec!["https://a.com/1", "https://b.com/2"]);
        assert_eq!(safe_name("a/b: c?  100%"), "a b c 100");
        assert_eq!(stamp().len(), 16);
        assert!(clean_error("ERROR: [Instagram] x: login required").contains("login"));
        assert!(clean_error("ERROR: Unable to download video subtitles for 'en': HTTP Error 429: Too Many Requests").contains("Subtitle"));
        assert!(clean_error("ERROR: unable to download video data: HTTP Error 403: Forbidden").contains("403"));
        assert!(clean_error("ERROR: [youtube] x: Unable to download API page: <urlopen error [Errno 11001] getaddrinfo failed>").contains("koneksi"));
        assert!(error_detail("x\nERROR: fail https://a.b/v?sig=SECRET&x=1").contains("sig=…"));
    }
}
