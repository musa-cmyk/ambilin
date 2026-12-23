//! Notifications & update, support prompt: only two GET requests (meta/info.json and the latest
//! GitHub release), no tracking. Failures are silent and the last good copy is used.
use crate::store::JsonFile;
use crate::{config, semver, util};
use serde_json::{json, Value};
use std::cmp::Ordering;
use std::sync::atomic::{AtomicBool, Ordering as AtomicOrdering};
use std::time::Duration;

pub struct Standar {
    pub state: JsonFile,
    pub version: String,
    checking: AtomicBool,
}

fn agent() -> ureq::Agent {
    ureq::AgentBuilder::new()
        .timeout(Duration::from_secs(config::TIMEOUT_SECS))
        .try_proxy_from_env(true)
        .build()
}

fn get_json(url: &str, version: &str) -> Option<Value> {
    agent()
        .get(url)
        .set("User-Agent", &format!("{}/{version}", config::APP_NAME))
        .set("Accept", "application/vnd.github+json")
        .call()
        .ok()?
        .into_json::<Value>()
        .ok()
}

impl Standar {
    pub fn new(state: JsonFile, version: String) -> Self {
        Self { state, version, checking: AtomicBool::new(false) }
    }

    /// Fetch new data when 6 hours have passed (or when forced). Never fails.
    pub fn refresh(&self, force: bool) {
        let data = self.state.load();
        let now = util::now();
        let last = data["cek_terakhir"].as_f64().unwrap_or(0.0);
        if !force && now - last < config::CHECK_INTERVAL_SECS {
            return;
        }
        if self.checking.swap(true, AtomicOrdering::SeqCst) {
            return;
        }
        let info = get_json(config::INFO_URL, &self.version);
        let rel = get_json(config::RELEASES_API, &self.version);
        self.state.update(|m| {
            if let Some(i) = info.filter(|v| v.is_object()) {
                m.insert("cache_info".into(), i);
            }
            if let Some(r) = rel.filter(|v| v.is_object()) {
                m.insert("cache_rilis".into(), r);
            }
            m.insert("cek_terakhir".into(), json!(now));
        });
        self.checking.store(false, AtomicOrdering::SeqCst);
    }

    fn announcements(&self, info: &Value) -> Vec<Value> {
        let mut out: Vec<Value> = info["announcements"]
            .as_array()
            .cloned()
            .unwrap_or_default()
            .into_iter()
            .filter_map(|a| {
                let id = a["id"].as_str()?.to_string();
                let title = a["title"].as_str()?.to_string();
                let lo = a["minVersion"].as_str().unwrap_or("").trim().to_string();
                let hi = a["maxVersion"].as_str().unwrap_or("").trim().to_string();
                if !lo.is_empty() && semver::compare(&self.version, &lo) == Ordering::Less {
                    return None;
                }
                if !hi.is_empty() && semver::compare(&self.version, &hi) == Ordering::Greater {
                    return None;
                }
                let url = a["url"].as_str().unwrap_or("");
                Some(json!({
                    "id": id, "title": title,
                    "type": a["type"].as_str().unwrap_or("info").to_lowercase(),
                    "body": a["body"].as_str().unwrap_or(""),
                    "url": if url.starts_with("http") { url } else { "" },
                    "date": a["date"].as_str().unwrap_or(""),
                    "pinned": a["pinned"].as_bool().unwrap_or(false),
                }))
            })
            .collect();
        out.sort_by(|a, b| b["date"].as_str().cmp(&a["date"].as_str()));
        out.sort_by(|a, b| b["pinned"].as_bool().cmp(&a["pinned"].as_bool()));
        out
    }

    fn release(&self, rel: &Value) -> Option<Value> {
        let tag = rel["tag_name"].as_str()?;
        let ver = semver::display(tag);
        if semver::compare(&ver, &self.version) != Ordering::Greater {
            return None;
        }
        let page = rel["html_url"].as_str().unwrap_or(config::RELEASES_URL);
        let assets = rel["assets"].as_array().cloned().unwrap_or_default();
        let pick = config::WINDOWS_ASSET_HINTS.iter().find_map(|hint| {
            assets.iter().find(|a| a["name"].as_str().unwrap_or("").to_lowercase().contains(hint))
        });
        let notes: String = regex::Regex::new(r"[*`#]+").unwrap().replace_all(rel["body"].as_str().unwrap_or(""), "").trim().to_string();
        Some(json!({
            "version": ver, "notes": notes,
            "download": pick.and_then(|a| a["browser_download_url"].as_str()).unwrap_or(page),
            "page": page,
            "size": pick.and_then(|a| a["size"].as_u64()).unwrap_or(0),
            "sha256": pick.and_then(|a| a["digest"].as_str()).and_then(|d| d.strip_prefix("sha256:")).unwrap_or(""),
            "date": rel["published_at"].as_str().unwrap_or("").chars().take(10).collect::<String>(),
        }))
    }

    pub fn donation(&self, data: &Value) -> Value {
        let d = &data["cache_info"]["donation"];
        let pick = |k: &str, dflt: &str| d[k].as_str().filter(|s| !s.is_empty()).unwrap_or(dflt).to_string();
        json!({
            "saweria": pick("saweria", config::DEFAULT_SAWERIA),
            "trakteer": pick("trakteer", ""),
            "github": pick("github", ""),
            "message": pick("message", config::DEFAULT_DONATION_MESSAGE),
            "note": config::DONATION_NOTE,
        })
    }

    fn should_nudge(&self, data: &Value) -> bool {
        if data["jumlah_sukses"].as_u64().unwrap_or(0) < config::NUDGE_AFTER {
            return false;
        }
        match data["ajakan"].as_str().unwrap_or("") {
            "dukung" | "jangan" => false,
            "nanti" => util::now() >= data["ajakan_lagi"].as_f64().unwrap_or(0.0),
            _ => true,
        }
    }

    pub fn state_json(&self, qr: bool) -> Value {
        let data = self.state.load();
        let mut items = self.announcements(&data["cache_info"]);
        let mut update = self.release(&data["cache_rilis"]);
        let read: Vec<String> =
            data["dibaca"].as_array().map(|a| a.iter().filter_map(|v| v.as_str().map(String::from)).collect()).unwrap_or_default();
        let shown: Vec<String> = data["penting_tampil"]
            .as_array()
            .map(|a| a.iter().filter_map(|v| v.as_str().map(String::from)).collect())
            .unwrap_or_default();
        let mut unread = 0;
        for a in items.iter_mut() {
            let u = !read.contains(&a["id"].as_str().unwrap_or("").to_string());
            if u {
                unread += 1;
            }
            a["unread"] = json!(u);
        }
        if let Some(u) = update.as_mut() {
            let id = format!("update-{}", u["version"].as_str().unwrap_or(""));
            let is_unread = !read.contains(&id);
            if is_unread {
                unread += 1;
            }
            u["id"] = json!(id);
            u["unread"] = json!(is_unread);
        }
        let important = items
            .iter()
            .find(|a| a["type"] == "penting" && !shown.contains(&a["id"].as_str().unwrap_or("").to_string()))
            .cloned();
        json!({
            "version": self.version,
            "announcements": items,
            "update": update,
            "unread": unread,
            "important": important,
            "checking": self.checking.load(AtomicOrdering::SeqCst),
            "last_checked": data["cek_terakhir"].as_f64().unwrap_or(0.0),
            "donation": self.donation(&data),
            "nudge": self.should_nudge(&data),
            "nudge_after": config::NUDGE_AFTER,
            "qr": qr,
            "config": {
                "app_name": config::APP_NAME, "attribution": config::ATTRIBUTION, "byline": config::BYLINE,
                "repo_url": config::REPO_URL, "license_url": config::LICENSE_URL, "notice_url": config::NOTICE_URL,
                "usage_note": config::USAGE_NOTE,
            },
        })
    }

    pub fn mark_all_read(&self) {
        let s = self.state_json(false);
        let mut ids: Vec<Value> = s["announcements"].as_array().unwrap().iter().map(|a| a["id"].clone()).collect();
        if !s["update"].is_null() {
            ids.push(s["update"]["id"].clone());
        }
        self.state.update(|m| {
            let mut all: Vec<Value> = m.get("dibaca").and_then(|v| v.as_array().cloned()).unwrap_or_default();
            for i in ids {
                if !all.contains(&i) {
                    all.push(i);
                }
            }
            m.insert("dibaca".into(), Value::Array(all));
        });
    }

    pub fn important_seen(&self, id: &str) {
        self.state.update(|m| {
            for key in ["penting_tampil", "dibaca"] {
                let mut list: Vec<Value> = m.get(key).and_then(|v| v.as_array().cloned()).unwrap_or_default();
                if !list.contains(&json!(id)) {
                    list.push(json!(id));
                }
                m.insert(key.into(), Value::Array(list));
            }
        });
    }

    /// Call after each successful use of the core feature (here: a finished download).
    pub fn record_success(&self) {
        self.state.update(|m| {
            let n = m.get("jumlah_sukses").and_then(|v| v.as_u64()).unwrap_or(0) + 1;
            m.insert("jumlah_sukses".into(), json!(n));
        });
    }

    pub fn nudge(&self, choice: &str) {
        self.state.update(|m| match choice {
            "nanti" => {
                m.insert("ajakan".into(), json!("nanti"));
                m.insert("ajakan_lagi".into(), json!(util::now() + config::NUDGE_LATER_DAYS * 86_400.0));
            }
            "dukung" | "jangan" => {
                m.insert("ajakan".into(), json!(choice));
            }
            _ => {}
        });
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn filters_and_nudge() {
        let dir = std::env::temp_dir().join(format!("ambilin-test-{}", std::process::id()));
        let _ = std::fs::create_dir_all(&dir);
        let st = Standar::new(JsonFile::new(dir.join("s.json")), "1.0.5".into());
        st.state.save(&json!({
            "cek_terakhir": 1e12,
            "cache_info": {"announcements": [
                {"id": "a", "title": "Lama", "maxVersion": "1.0.3", "date": "2026-01-02"},
                {"id": "b", "title": "Penting", "type": "penting", "date": "2026-01-03"},
                {"id": "c", "title": "Pin", "pinned": true, "date": "2026-01-01"}
            ]},
            "cache_rilis": {"tag_name": "v1.0.18", "assets": [
                {"name": "Ambilin-Laptop-Portabel-18.zip", "browser_download_url": "z"},
                {"name": "Ambilin-Laptop-Setup-18.exe", "browser_download_url": "e", "digest": "sha256:abc", "size": 5}
            ]}
        }));
        let s = st.state_json(false);
        let titles: Vec<&str> = s["announcements"].as_array().unwrap().iter().map(|a| a["title"].as_str().unwrap()).collect();
        assert_eq!(titles, vec!["Pin", "Penting"]);
        assert_eq!(s["update"]["download"], "e");
        assert_eq!(s["update"]["sha256"], "abc");
        assert_eq!(s["unread"], 3);
        assert_eq!(s["important"]["id"], "b");
        st.important_seen("b");
        st.mark_all_read();
        assert_eq!(st.state_json(false)["unread"], 0);
        for _ in 0..10 {
            st.record_success();
        }
        assert_eq!(st.state_json(false)["nudge"], true);
        st.nudge("nanti");
        assert_eq!(st.state_json(false)["nudge"], false);
        let _ = std::fs::remove_dir_all(&dir);
    }
}
