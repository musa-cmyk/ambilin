//! Local check of subtitles (file next to the video, and embedded). Not part of the app.
use ambilin_core::{app::wait_job, App, Tools};
use serde_json::json;
use std::path::PathBuf;
fn main() {
    let a: Vec<String> = std::env::args().collect();
    let (bin, url) = (PathBuf::from(&a[1]), a[2].clone());
    let data = std::env::temp_dir().join("ambilin-subs");
    let _ = std::fs::remove_dir_all(&data);
    let tools = Tools {
        ytdlp: bin.join("yt-dlp"), ffmpeg: Some(bin.join("ffmpeg")), qjs: None,
        gallery_dl: data.join("bin/gallery-dl"), cookies_file: data.join("cookies.txt"),
        deno: data.join("bin/deno"), cache_dir: data.join("cache"),
    };
    let app = App::new(tools, &data, data.join("unduhan"), "1.0.0".into(), None);
    let info = app.api("/api/info", &json!({"url": url})).unwrap();
    println!("info: {} sub_langs={}", info["title"], info["sub_langs"]);
    for mode in ["file", "embed"] {
        let id = app.api("/api/download", &json!({"url": url, "format": "mp4", "quality": "best", "subs": mode})).unwrap()["job_id"].as_str().unwrap().to_string();
        let s = wait_job(&app, &id, 120);
        println!("{mode}: {} {} subs_files={} {}", s["status"], s["filename"], s["subs_files"], s["error"]);
        if mode == "embed" {
            let o = std::process::Command::new(bin.join("ffmpeg")).args(["-hide_banner", "-i", s["file"].as_str().unwrap()]).output().unwrap();
            for l in String::from_utf8_lossy(&o.stderr).lines().filter(|l| l.contains("Stream")) { println!("   {}", l.trim()); }
        }
    }
    let mut names: Vec<String> = std::fs::read_dir(data.join("unduhan")).unwrap().map(|e| e.unwrap().file_name().to_string_lossy().to_string()).collect();
    names.sort();
    println!("folder: {names:?}");
}
