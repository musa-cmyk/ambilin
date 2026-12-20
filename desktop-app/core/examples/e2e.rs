//! Local end-to-end check: real yt-dlp + FFmpeg against a test server (not part of the app).
//! cargo run --example e2e -- <tools-dir> <base-url>
use ambilin_core::{app::wait_job, App, Tools};
use serde_json::json;
use std::path::PathBuf;

fn main() {
    let a: Vec<String> = std::env::args().collect();
    let bin = PathBuf::from(&a[1]);
    let base = &a[2];
    let data = std::env::temp_dir().join("ambilin-e2e");
    let _ = std::fs::remove_dir_all(&data);
    let tools = Tools {
        ytdlp: bin.join("yt-dlp"),
        ffmpeg: Some(bin.join("ffmpeg")),
        qjs: None,
        gallery_dl: data.join("bin/gallery-dl"),
        cookies_file: data.join("cookies.txt"), deno: data.join("bin/deno"), cache_dir: data.join("cache"),
    };
    let app = App::new(tools, &data, data.join("unduhan"), "1.0.0".into(), None);
    let url = format!("{base}/klip.mp4");
    let info = app.api("/api/info", &json!({"url": url})).unwrap();
    println!("info: kind={} title={} heights={}", info["kind"], info["title"], info["heights"]);
    for (fmt, q) in [("mp4", "720"), ("mp3", "320"), ("m4a", "best"), ("asli", "best")] {
        let id = app.api("/api/download", &json!({"url": url, "format": fmt, "quality": q, "title": "klip"})).unwrap()["job_id"]
            .as_str().unwrap().to_string();
        let s = wait_job(&app, &id, 60);
        println!("{fmt:>5} {q:>4} -> {} {} {} {}", s["status"], s["filename"], s["size"], s["error"]);
    }
    // cancel a bigger download half-way
    let id = app.api("/api/download", &json!({"url": format!("{base}/besar.mp4"), "format": "mp3", "quality": "192"})).unwrap()["job_id"]
        .as_str().unwrap().to_string();
    std::thread::sleep(std::time::Duration::from_millis(700));
    app.api(&format!("/api/cancel/{id}"), &json!(null)).unwrap();
    println!("cancel -> {}", wait_job(&app, &id, 30)["status"]);
    // a failing link goes to the problem log, without its ?token
    let e = app.api("/api/info", &json!({"url": format!("{base}/hilang.mp4?token=RAHASIA")})).unwrap_err();
    println!("error -> {e}");
    let rep = app.api("/standar/report", &json!(null)).unwrap();
    println!("report has token: {}", rep["text"].as_str().unwrap().contains("RAHASIA"));
    println!("history: {}", app.api("/api/history", &json!(null)).unwrap().as_array().unwrap().len());
    println!("nudge counter: {}", app.standar.state.load()["jumlah_sukses"]);
}
