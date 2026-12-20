//! Small JSON files in the app's data folder: settings, history, standard-feature state.
use serde_json::{json, Map, Value};
use std::path::{Path, PathBuf};
use std::sync::Mutex;

pub struct JsonFile {
    path: PathBuf,
    lock: Mutex<()>,
}

impl JsonFile {
    pub fn new(path: PathBuf) -> Self {
        Self { path, lock: Mutex::new(()) }
    }

    pub fn load(&self) -> Value {
        let _g = self.lock.lock().unwrap();
        std::fs::read_to_string(&self.path).ok().and_then(|s| serde_json::from_str(&s).ok()).unwrap_or(Value::Null)
    }

    pub fn save(&self, v: &Value) {
        let _g = self.lock.lock().unwrap();
        if let Some(dir) = self.path.parent() {
            let _ = std::fs::create_dir_all(dir);
        }
        let tmp = self.path.with_extension("tmp");
        if std::fs::write(&tmp, serde_json::to_vec_pretty(v).unwrap_or_default()).is_ok() {
            let _ = std::fs::rename(&tmp, &self.path);
        }
    }

    /// Object-shaped file: read-modify-write one or more keys.
    pub fn update(&self, f: impl FnOnce(&mut Map<String, Value>)) -> Value {
        let mut obj = match self.load() {
            Value::Object(m) => m,
            _ => Map::new(),
        };
        f(&mut obj);
        let v = Value::Object(obj);
        self.save(&v);
        v
    }

    pub fn path(&self) -> &Path {
        &self.path
    }
}

pub struct Store {
    pub settings: JsonFile,
    pub history: JsonFile,
    pub standar: JsonFile,
    pub default_download_dir: PathBuf,
}

impl Store {
    pub fn new(data_dir: &Path, default_download_dir: PathBuf) -> Self {
        Self {
            settings: JsonFile::new(data_dir.join("settings.json")),
            history: JsonFile::new(data_dir.join("riwayat.json")),
            standar: JsonFile::new(data_dir.join("standar.json")),
            default_download_dir,
        }
    }

    pub fn settings(&self) -> Value {
        let mut s = json!({
            "download_dir": self.default_download_dir.to_string_lossy(),
            "cookies_browser": "",
            "auto_clip": true,
        });
        if let Value::Object(saved) = self.settings.load() {
            for (k, v) in saved {
                s[k] = v;
            }
        }
        s
    }

    pub fn download_dir(&self) -> PathBuf {
        let s = self.settings();
        let d = s["download_dir"].as_str().unwrap_or("").trim().to_string();
        if d.is_empty() { self.default_download_dir.clone() } else { PathBuf::from(d) }
    }

    pub fn history_list(&self) -> Vec<Value> {
        self.history.load().as_array().cloned().unwrap_or_default()
    }

    pub fn add_history(&self, item: Value) {
        let mut items = self.history_list();
        items.insert(0, item);
        items.truncate(100);
        self.history.save(&Value::Array(items));
    }
}
