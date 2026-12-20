//! Threads isn't supported by yt-dlp: public posts are read from the post's /embed page, with the
//! post page's embedded JSON as fallback. Share links (threads.com/share/KODE, /t/KODE) are
//! followed to the real post first. Same logic as Threads.kt in the Android app.
use crate::util::re;
use std::collections::BTreeSet;
use std::time::Duration;

pub const UA: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
pub const REFERER: &str = "https://www.threads.com/";

pub struct Post {
    pub user: String,
    pub text: String,
    pub videos: Vec<String>,
    pub images: Vec<String>,
}

impl Post {
    pub fn title(&self) -> String {
        let t = if self.text.trim().is_empty() { format!("Threads @{}", self.user) } else { self.text.clone() };
        t.lines().next().unwrap_or("").chars().take(80).collect()
    }
}

re!(post_url, r"(?i)threads\.(?:net|com)/@([^/?#]+)/post/([A-Za-z0-9_-]+)");
re!(share_url, r"(?i)threads\.(?:net|com)/(?:share|t)/([A-Za-z0-9_-]+)");
re!(video_tag, r#"(?i)<video[^>]*?\ssrc="([^"]+)""#);
re!(source_tag, r#"(?i)<source[^>]*?\ssrc="([^"]+)""#);
re!(poster_attr, r#"(?i)\sposter="([^"]+)""#);
re!(img_tag, r#"(?i)<img[^>]*?\ssrc="([^"]+)""#);
re!(body_text, r#"(?is)<span[^>]*BodyTextContainer[^>]*>(.*?)</span>"#);
re!(json_video, r#""video_versions":\[\{[^\]]*?"url":"([^"]+)""#);
re!(json_image, r#""image_versions2":\{"candidates":\[\{[^\]]*?"url":"([^"]+)""#);
re!(og_video, r#"(?i)<meta[^>]+property="og:video(?::secure_url)?"[^>]+content="([^"]+)""#);
re!(og_image, r#"(?i)<meta[^>]+property="og:image"[^>]+content="([^"]+)""#);
re!(og_desc, r#"(?i)<meta[^>]+property="og:description"[^>]+content="([^"]*)""#);
re!(og_url, r#"(?i)<meta[^>]+property="og:url"[^>]+content="([^"]+)""#);
re!(canonical, r#"(?i)<link[^>]+rel="canonical"[^>]+href="([^"]+)""#);
re!(tags, r"<[^>]+>");
re!(br, r"(?i)<br\s*/?>");

fn agent() -> ureq::Agent {
    ureq::AgentBuilder::new().timeout(Duration::from_secs(30)).try_proxy_from_env(true).build()
}

pub fn get(url: &str) -> Result<(String, String), String> {
    let r = agent()
        .get(url)
        .set("User-Agent", UA)
        .set("Referer", REFERER)
        .set("Accept-Language", "id-ID,id;q=0.9,en;q=0.8")
        .call()
        .map_err(|e| format!("Gagal membuka Threads: {e}"))?;
    let final_url = r.get_url().to_string();
    Ok((final_url, r.into_string().map_err(|e| e.to_string())?))
}

fn unescape(s: &str) -> String {
    s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
}

fn unescape_json(s: &str) -> String {
    s.replace("\\/", "/").replace("\\u0026", "&").replace("\\u003d", "=")
}

fn is_post_media(src: &str) -> bool {
    (src.contains("cdninstagram") || src.contains("fbcdn")) && !src.contains("t51.2885-19") && !src.contains("s150x150")
}

fn read_page(html: &str, videos: &mut Vec<String>, images: &mut Vec<String>) -> String {
    if let Some(c) = json_video().captures(html) {
        videos.push(unescape_json(&c[1]));
    }
    if videos.is_empty() {
        if let Some(c) = og_video().captures(html) {
            videos.push(unescape(&c[1]));
        }
    }
    if videos.is_empty() {
        if let Some(c) = json_image().captures(html) {
            images.push(unescape_json(&c[1]));
        }
        if images.is_empty() {
            if let Some(c) = og_image().captures(html) {
                images.push(unescape(&c[1]));
            }
        }
    }
    og_desc().captures(html).map(|c| unescape(&c[1])).unwrap_or_default()
}

/// Share link → (post address if found, page html).
fn resolve_share(url: &str) -> Result<(Option<String>, String), String> {
    let (final_url, html) = get(url).map_err(|_| "Gagal membuka link Threads. Periksa koneksi lalu coba lagi.".to_string())?;
    if post_url().is_match(&final_url) {
        return Ok((Some(final_url), html));
    }
    let declared = canonical().captures(&html).or_else(|| og_url().captures(&html)).map(|c| unescape(&c[1]));
    let post = declared
        .filter(|d| post_url().is_match(d))
        .or_else(|| post_url().find(&unescape_json(&html)).map(|m| format!("https://www.{}", m.as_str())));
    Ok((post, html))
}

pub fn fetch(url: &str) -> Result<Post, String> {
    let not_public = "Postingan Threads ini tidak bisa dibaca. Pastikan postingannya publik, lalu coba lagi.";
    let mut post_link = url.to_string();
    if !post_url().is_match(url) {
        if !share_url().is_match(url) {
            return Err("Ini bukan link postingan Threads. Buka postingannya, tekan ikon kirim → Salin tautan.".into());
        }
        let (resolved, html) = resolve_share(url)?;
        match resolved {
            Some(p) => post_link = p,
            None => {
                let (mut v, mut i) = (Vec::new(), Vec::new());
                let text = read_page(&html, &mut v, &mut i);
                if v.is_empty() && i.is_empty() {
                    return Err(not_public.into());
                }
                return Ok(Post { user: "threads".into(), text: text.trim().into(), videos: v, images: i });
            }
        }
    }
    let caps = post_url().captures(&post_link).ok_or(not_public)?;
    let (user, code) = (caps[1].to_string(), caps[2].to_string());
    let mut videos: Vec<String> = Vec::new();
    let mut images: Vec<String> = Vec::new();
    let mut text = String::new();

    if let Ok((_, html)) = get(&format!("https://www.threads.com/@{user}/post/{code}/embed")) {
        let posters: BTreeSet<String> = poster_attr().captures_iter(&html).map(|c| unescape(&c[1])).collect();
        for c in video_tag().captures_iter(&html).chain(source_tag().captures_iter(&html)) {
            let v = unescape(&c[1]);
            if !videos.contains(&v) {
                videos.push(v);
            }
        }
        for c in img_tag().captures_iter(&html) {
            let src = unescape(&c[1]);
            if is_post_media(&src) && !posters.contains(&src) && !images.contains(&src) {
                images.push(src);
            }
        }
        if let Some(c) = body_text().captures(&html) {
            text = unescape(&tags().replace_all(&br().replace_all(&c[1], "\n"), "")).trim().to_string();
        }
    }
    if videos.is_empty() && images.is_empty() {
        let (_, html) = get(&format!("https://www.threads.com/@{user}/post/{code}"))
            .map_err(|_| "Gagal membuka postingan Threads. Periksa koneksi, atau pastikan postingannya publik.".to_string())?;
        let desc = read_page(&html, &mut videos, &mut images);
        if text.is_empty() {
            text = desc;
        }
    }
    if videos.is_empty() && images.is_empty() {
        return Err("Tidak ada video atau foto di postingan Threads ini, atau postingannya tidak publik.".into());
    }
    Ok(Post { user, text: text.trim().into(), videos, images })
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn parsing() {
        assert!(share_url().is_match("https://www.threads.com/share/DTYq7T2UB"));
        assert!(post_url().is_match("https://www.threads.com/@guru.sd/post/DTYq7T2UB?xmt=1"));
        let html = r#"{"url":"https:\/\/www.threads.com\/@guru.sd\/post\/DTYq7T2UB"} "video_versions":[{"type":101,"url":"https:\/\/scontent.cdninstagram.com\/v.mp4?a=1\u0026b=2"}]"#;
        let found = post_url().find(&unescape_json(html)).unwrap().as_str().to_string();
        assert_eq!(found, "threads.com/@guru.sd/post/DTYq7T2UB");
        let (mut v, mut i) = (vec![], vec![]);
        read_page(html, &mut v, &mut i);
        assert_eq!(v, vec!["https://scontent.cdninstagram.com/v.mp4?a=1&b=2"]);
    }
}
