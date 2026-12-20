//! Local check of the queue, cuts and bulk add (not part of the app).
//! cargo run --example queue -- <tools-dir> <base-url>
use ambilin_core::{app::wait_job, App, Tools};
use serde_json::{json, Value};
use std::path::PathBuf;

fn main() {
    let a: Vec<String> = std::env::args().collect();
    let (bin, base) = (PathBuf::from(&a[1]), &a[2]);
    let data = std::env::temp_dir().join("ambilin-queue");
    let _ = std::fs::remove_dir_all(&data);
    let tools = Tools {
        ytdlp: bin.join("yt-dlp"), ffmpeg: Some(bin.join("ffmpeg")), qjs: None,
        gallery_dl: data.join("bin/gallery-dl"), cookies_file: data.join("cookies.txt"),
        deno: data.join("bin/deno"), cache_dir: data.join("cache"),
    };
    let app = App::new(tools, &data, data.join("unduhan"), "1.0.0".into(), None);
    let dl = |b: Value| app.api("/api/download", &b).unwrap()["job_id"].as_str().unwrap().to_string();

    // 1. Queue: three at once, only one runs at a time
    let ids: Vec<String> = ["besar.mp4", "klip.mp4", "klip.webm"]
        .iter()
        .map(|f| dl(json!({"url": format!("{base}/{f}"), "format": "mp4", "quality": "best", "title": f})))
        .collect();
    let mut max_running = 0;
    let mut saw_position = false;
    for _ in 0..400 {
        let list = app.api("/api/jobs", &Value::Null).unwrap();
        let arr = list.as_array().unwrap();
        let running = arr.iter().filter(|j| ["downloading", "processing"].contains(&j["status"].as_str().unwrap())).count();
        max_running = max_running.max(running);
        saw_position |= arr.iter().any(|j| j["position"] == 2);
        if arr.iter().all(|j| j["status"] == "done" || j["status"] == "error") { break; }
        std::thread::sleep(std::time::Duration::from_millis(50));
    }
    let list = app.api("/api/jobs", &Value::Null).unwrap();
    for j in list.as_array().unwrap() { println!("queue: {} {} {}", j["title"], j["status"], j["error"]); }
    println!("max running at once: {max_running}; saw 'position 2': {saw_position}");

    // 2. Cut 0:10-0:20 of a 40 s video
    let id = dl(json!({"url": format!("{base}/besar.mp4"), "format": "mp4", "quality": "best", "start": "0:10", "end": "0:20"}));
    let s = wait_job(&app, &id, 120);
    let out = std::process::Command::new(bin.join("ffmpeg")).args(["-hide_banner", "-i", s["file"].as_str().unwrap_or("")]).output().unwrap();
    let info = String::from_utf8_lossy(&out.stderr);
    println!("cut: {} {} → {}", s["status"], s["filename"], info.lines().find(|l| l.contains("Duration")).unwrap_or("?").trim());
    let bad = app.api("/api/download", &json!({"url": format!("{base}/klip.mp4"), "start": "0:20", "end": "0:10"}));
    println!("bad cut → {:?}", bad.err());

    // 3. Cancel while queued
    let a1 = dl(json!({"url": format!("{base}/besar.mp4"), "format": "mp3", "quality": "128"}));
    let a2 = dl(json!({"url": format!("{base}/klip.mp4"), "format": "mp3", "quality": "128"}));
    app.api(&format!("/api/cancel/{a2}"), &Value::Null).unwrap();
    println!("cancel queued → {}", app.api(&format!("/api/job/{a2}"), &Value::Null).unwrap()["status"]);
    println!("first still → {}", wait_job(&app, &a1, 120)["status"]);

    // 4. Bulk add (auto engine), with a duplicate and junk
    let r = app.api("/api/download-many", &json!({"urls": [format!("{base}/klip.mp4"), "bukan link", format!("{base}/klip.mp4"), format!("{base}/klip.webm"), format!("{base}/hilang.mp4")], "format": "m4a", "quality": "best"})).unwrap();
    let ids: Vec<String> = r["job_ids"].as_array().unwrap().iter().map(|v| v.as_str().unwrap().to_string()).collect();
    println!("bulk added: {}", ids.len());
    for id in &ids { let s = wait_job(&app, id, 120); println!("  bulk: {} {} {}", s["status"], s["filename"], s["error"]); }
    app.api("/api/jobs/clear", &Value::Null).unwrap();
    println!("after clear: {}", app.api("/api/jobs", &Value::Null).unwrap().as_array().unwrap().len());
}
