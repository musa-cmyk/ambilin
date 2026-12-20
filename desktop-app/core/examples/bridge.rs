//! Test bridge (not part of the app): serves ui/ and answers `invoke("api")` over HTTP,
//! so the real screen can be driven by a browser on Linux.  cargo run --example bridge -- <tools> <ui> <port>
use ambilin_core::{App, Tools};
use serde_json::{json, Value};
use std::io::{BufRead, BufReader, Read, Write};
use std::net::TcpListener;
use std::path::PathBuf;

fn main() {
    let a: Vec<String> = std::env::args().collect();
    let (bin, ui, port) = (PathBuf::from(&a[1]), PathBuf::from(&a[2]), &a[3]);
    let data = std::env::temp_dir().join("ambilin-bridge");
    let tools = Tools {
        ytdlp: bin.join("yt-dlp"), ffmpeg: Some(bin.join("ffmpeg")), qjs: None,
        gallery_dl: data.join("bin/gallery-dl"), cookies_file: data.join("cookies.txt"), deno: data.join("bin/deno"), cache_dir: data.join("cache"),
    };
    let app = App::new(tools, &data, data.join("unduhan"), "1.0.18".into(), Some(ui.join("static/qr_dukung.png")));
    let l = TcpListener::bind(format!("127.0.0.1:{port}")).unwrap();
    for s in l.incoming().flatten() {
        let app = app.clone();
        let ui = ui.clone();
        std::thread::spawn(move || {
            let mut r = BufReader::new(s.try_clone().unwrap());
            let mut line = String::new();
            r.read_line(&mut line).unwrap();
            let path = line.split_whitespace().nth(1).unwrap_or("/").to_string();
            let mut len = 0;
            loop {
                let mut h = String::new();
                r.read_line(&mut h).unwrap();
                if h.trim().is_empty() { break; }
                if let Some(v) = h.to_lowercase().strip_prefix("content-length:") { len = v.trim().parse().unwrap_or(0); }
            }
            let mut body = vec![0; len];
            r.read_exact(&mut body).unwrap();
            let mut s = s;
            if line.starts_with("POST") {
                let req: Value = serde_json::from_slice(&body).unwrap_or(Value::Null);
                let res = match app.api(req["path"].as_str().unwrap_or(""), &req["body"]) { Ok(v) => json!({"ok": v}), Err(e) => json!({"err": e}) };
                let b = res.to_string();
                let _ = write!(s, "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\n\r\n{b}", b.len());
            } else {
                let f = ui.join(if path == "/" { "index.html" } else { path.trim_start_matches('/') });
                let data = std::fs::read(&f).unwrap_or_default();
                let ct = if path.ends_with(".png") { "image/png" } else if path.ends_with(".css") { "text/css" } else if path.ends_with(".js") { "text/javascript" } else { "text/html; charset=utf-8" };
                let _ = write!(s, "HTTP/1.1 200 OK\r\nContent-Type: {ct}\r\nContent-Length: {}\r\n\r\n", data.len());
                let _ = s.write_all(&data);
            }
        });
    }
}
