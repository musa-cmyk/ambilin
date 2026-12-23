//! Ambilin for Windows: a Tauri window around the Rust engine (`ambilin-core`).
//! The screen calls the single `api` command; there is no local web server.
use ambilin_core::{App, Tools};
use serde_json::{json, Value};
use std::path::{Path, PathBuf};
use std::sync::Arc;
use tauri::Manager;

#[tauri::command]
async fn api(state: tauri::State<'_, Arc<App>>, path: String, body: Option<Value>) -> Result<Value, String> {
    let app = state.inner().clone();
    // Link checks and downloads run tools that take seconds: keep them off the UI thread.
    tauri::async_runtime::spawn_blocking(move || app.api(&path, &body.unwrap_or(Value::Null)))
        .await
        .map_err(|e| e.to_string())?
}

fn tools(bin: &Path, data: &Path) -> Tools {
    let opt = |name: &str| Some(bin.join(name)).filter(|p| p.exists());
    Tools {
        ytdlp: bin.join(if cfg!(windows) { "yt-dlp.exe" } else { "yt-dlp" }),
        ffmpeg: opt(if cfg!(windows) { "ffmpeg.exe" } else { "ffmpeg" }),
        qjs: opt(if cfg!(windows) { "qjs.exe" } else { "qjs" }),
        gallery_dl: data.join("bin").join(if cfg!(windows) { "gallery-dl.exe" } else { "gallery-dl" }),
        cookies_file: data.join("cookies.txt"),
        deno: data.join("bin").join(if cfg!(windows) { "deno.exe" } else { "deno" }),
        cache_dir: data.join("cache"),
    }
}

/// `Ambilin.exe --self-test <hasil.json>`: checks the installed app without opening a window
/// (used by the build machine after installing the setup).
fn self_test(out: &Path) -> i32 {
    let exe_dir = std::env::current_exe().ok().and_then(|p| p.parent().map(PathBuf::from)).unwrap_or_default();
    let bin = exe_dir.join("bin");
    let data = std::env::temp_dir().join("ambilin-self-test");
    let t = tools(&bin, &data);
    let core = App::new(t.clone(), &data, data.join("unduhan"), env!("CARGO_PKG_VERSION").into(), Some(exe_dir.join("qr_dukung.png")));
    let run = |exe: &Path, arg: &str| -> String {
        std::process::Command::new(exe)
            .arg(arg)
            .output()
            .map(|o| String::from_utf8_lossy(&o.stdout).lines().next().unwrap_or("").to_string())
            .unwrap_or_else(|e| format!("GAGAL: {e}"))
    };
    let status = core.api("/api/status", &Value::Null).unwrap_or(Value::Null);
    let state = core.api("/standar/state", &Value::Null).unwrap_or(Value::Null);
    let result = json!({
        "ytdlp": run(&t.ytdlp, "--version"),
        "ffmpeg": t.ffmpeg.as_ref().map(|f| run(f, "-version")),
        "qjs": t.qjs.is_some(),
        "status": status,
        "attribution": state["config"]["attribution"],
        "qr": state["qr"],
    });
    let ok = result["ytdlp"].as_str().map(|v| !v.is_empty() && !v.starts_with("GAGAL")).unwrap_or(false)
        && result["ffmpeg"].as_str().map(|v| v.starts_with("ffmpeg version")).unwrap_or(false)
        && result["qjs"] == true
        && result["qr"] == true;
    let _ = std::fs::write(out, serde_json::to_vec_pretty(&result).unwrap_or_default());
    if ok { 0 } else { 1 }
}

/// `Ambilin.exe --test-update`: acts as version 1.0.1 and updates to the latest release through the same
/// code as the bell (used by the build machine).
fn test_update() -> i32 {
    let data = std::env::temp_dir().join("ambilin-test-update");
    let core = App::new(tools(Path::new("bin"), &data), &data, data.join("unduhan"), "1.0.1".into(), None);
    let step = |p: &str| core.api(p, &Value::Null);
    if step("/standar/refresh").is_err() || step("/standar/update/start").is_err() {
        return 2;
    }
    for _ in 0..600 {
        std::thread::sleep(std::time::Duration::from_millis(500));
        match step("/standar/update").unwrap_or_default()["status"].as_str() {
            Some("downloading") => continue,
            Some("ready") => return if step("/standar/update/install").is_ok() { 0 } else { 4 },
            _ => return 3,
        }
    }
    5
}

pub fn run() {
    let args: Vec<String> = std::env::args().collect();
    if args.get(1).map(String::as_str) == Some("--self-test") {
        let out = args.get(2).map(PathBuf::from).unwrap_or_else(|| PathBuf::from("ambilin-self-test.json"));
        std::process::exit(self_test(&out));
    }

    if args.get(1).map(String::as_str) == Some("--test-update") {
        std::process::exit(test_update());
    }

    tauri::Builder::default()
        .plugin(tauri_plugin_notification::init())
        .plugin(tauri_plugin_clipboard_manager::init())
        .setup(|app| {
            let res = app.path().resource_dir()?;
            let data = app.path().app_data_dir()?;
            let downloads = app.path().download_dir().unwrap_or_else(|_| data.clone()).join("Ambilin");
            let version = app.package_info().version.to_string();
            let core = App::new(tools(&res.join("bin"), &data), &data, downloads, version, Some(res.join("qr_dukung.png")));
            core.start_background(true);
            let handle = app.handle().clone();
            // Give the screen a moment to get its answer before the window closes.
            let _ = core.on_quit.set(Box::new(move || {
                let h = handle.clone();
                std::thread::spawn(move || {
                    std::thread::sleep(std::time::Duration::from_millis(600));
                    h.exit(0);
                });
            }));
            app.manage(core);
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![api])
        .run(tauri::generate_context!())
        .expect("Ambilin gagal dijalankan");
}
