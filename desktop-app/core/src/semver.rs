//! "v1.2.3", "1.2", and the old "build-7" (= 1.0.7) are all understood.
use std::cmp::Ordering;

pub fn parse(text: &str) -> Option<Vec<u64>> {
    let t = text.trim();
    if t.is_empty() {
        return None;
    }
    if let Some(n) = t.strip_prefix("build-").or_else(|| t.strip_prefix("BUILD-")) {
        return n.parse().ok().map(|n| vec![1, 0, n]);
    }
    let core = t.trim_start_matches(['v', 'V']).split(['-', '+']).next()?;
    let mut parts: Vec<u64> = core.split('.').map(|p| p.parse().ok()).collect::<Option<_>>()?;
    if parts.is_empty() || parts.len() > 4 {
        return None;
    }
    while parts.len() < 3 {
        parts.push(0);
    }
    Some(parts)
}

/// Unparseable versions compare as equal.
pub fn compare(a: &str, b: &str) -> Ordering {
    match (parse(a), parse(b)) {
        (Some(mut x), Some(mut y)) => {
            let n = x.len().max(y.len());
            x.resize(n, 0);
            y.resize(n, 0);
            x.cmp(&y)
        }
        _ => Ordering::Equal,
    }
}

pub fn display(text: &str) -> String {
    parse(text).map(|p| p.iter().map(|n| n.to_string()).collect::<Vec<_>>().join(".")).unwrap_or_else(|| text.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn versions() {
        assert_eq!(compare("v1.0.10", "1.0.9"), Ordering::Greater);
        assert_eq!(compare("build-7", "v1.0.7"), Ordering::Equal);
        assert_eq!(compare("1.0", "1.0.0"), Ordering::Equal);
        assert_eq!(display("v1.0.18"), "1.0.18");
    }
}
