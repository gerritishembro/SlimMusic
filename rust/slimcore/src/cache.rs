//! Stream URL cache and fallback policy.
//!
//! Mirrors the behaviour of the Kotlin `EchoDataSourceFactory` cache so the app can run
//! it natively through JNI and fall back to the identical Kotlin implementation if the
//! native library is unavailable.

use std::collections::HashMap;

pub const URL_TTL_MS: i64 = 15 * 60 * 1000;
pub const EXPIRY_SAFETY_BUFFER_MS: i64 = 90 * 1000;
pub const FAILED_URL_TTL_MS: i64 = 2 * 60 * 1000;

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct CachedEntry {
    pub urls: Vec<String>,
    pub resolved_at_ms: i64,
    pub is_hls: bool,
    pub has_video: bool,
    pub highlight_start_ms: i64,
    pub companion_audio_url: Option<String>,
}

impl CachedEntry {
    pub fn primary_url(&self) -> Option<&String> {
        self.urls.first()
    }
}

/// Result of asking the cache how to resolve a playback request.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum ResolveDecision {
    /// Use this URL directly.
    Direct(String),
    /// The track needs the HLS pipeline.
    HlsRedirect(String),
    /// The track needs a merged video + companion audio pipeline.
    CompanionRedirect { video_url: String, audio_url: String },
    /// Cached companion audio URL for `ca=1` requests.
    CompanionAudioUrl(String),
    /// Nothing usable is cached; resolve a fresh URL.
    ResolveFresh,
}

/// Result of a playback failure: either move to the next cached fallback URL or give up.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct AdvanceOutcome {
    pub next_url: Option<String>,
    /// URLs whose registered request headers must be cleared.
    pub stale_urls: Vec<String>,
}

pub fn cache_key(video_id: &str, prefer_video: bool) -> String {
    if prefer_video {
        format!("{}_v", video_id)
    } else {
        video_id.to_string()
    }
}

/// Extracts the expiry timestamp (in milliseconds) from a URL's `expire=` query param or
/// `/expire/` path segment. Returns `None` when the URL has no expiry.
pub fn url_expiry_ms(url: &str) -> Option<i64> {
    let bytes = url.as_bytes();
    let mut i = 0usize;
    while i < bytes.len() {
        let starts_expire = if bytes[i..].starts_with(b"expire=") {
            i == 0 || bytes[i - 1] == b'?' || bytes[i - 1] == b'&'
        } else if bytes[i..].starts_with(b"/expire/") {
            true
        } else {
            false
        };
        if starts_expire {
            let start = if bytes[i] == b'/' { i + 8 } else { i + 7 };
            let mut end = start;
            while end < bytes.len() && bytes[end].is_ascii_digit() {
                end += 1;
            }
            let digits = end - start;
            if (9..=12).contains(&digits) {
                if let Ok(value) = url[start..end].parse::<i64>() {
                    return Some(value * 1000);
                }
            }
        }
        i += 1;
    }
    None
}

pub fn is_url_expired_or_near_expiry(url: &str, now_ms: i64, safety_buffer_ms: i64) -> bool {
    match url_expiry_ms(url) {
        Some(expire_ms) => now_ms + safety_buffer_ms >= expire_ms,
        None => false,
    }
}

#[derive(Default, Debug)]
pub struct StreamCache {
    entries: HashMap<String, CachedEntry>,
    failed: HashMap<String, Vec<(String, i64)>>,
}

impl StreamCache {
    pub fn new() -> Self {
        Self::default()
    }

    /// Stores an entry. Returns the previous primary URL when it differs from the new
    /// primary URL (the caller then drops the old disk cache for that track).
    pub fn put(&mut self, key: &str, entry: CachedEntry) -> Option<String> {
        let new_primary = entry.primary_url().cloned();
        let previous_primary = self.entries.get(key).and_then(|e| e.primary_url().cloned());
        self.entries.insert(key.to_string(), entry);
        match (previous_primary, new_primary) {
            (Some(prev), Some(new)) if prev != new => Some(prev),
            _ => None,
        }
    }

    /// Valid cached entry for playback, applying TTL and URL expiry checks.
    /// Like the Kotlin code, a non-video lookup may reuse the video entry.
    pub fn get_valid(
        &self,
        video_id: &str,
        prefer_video: bool,
        now_ms: i64,
        safety_buffer_ms: i64,
    ) -> Option<CachedEntry> {
        let entry = self
            .entries
            .get(&cache_key(video_id, prefer_video))
            .or_else(|| {
                if prefer_video {
                    self.entries.get(&cache_key(video_id, false))
                } else {
                    None
                }
            })?;
        if now_ms - entry.resolved_at_ms >= URL_TTL_MS {
            return None;
        }
        let primary = entry.primary_url()?;
        if is_url_expired_or_near_expiry(primary, now_ms, safety_buffer_ms) {
            return None;
        }
        Some(entry.clone())
    }

    pub fn get_valid_primary_url(
        &self,
        video_id: &str,
        prefer_video: bool,
        now_ms: i64,
        safety_buffer_ms: i64,
    ) -> Option<String> {
        self.get_valid(video_id, prefer_video, now_ms, safety_buffer_ms)
            .and_then(|e| e.primary_url().cloned())
    }

    pub fn failed_urls(&mut self, video_id: &str, now_ms: i64) -> Vec<String> {
        let Some(list) = self.failed.get_mut(video_id) else {
            return Vec::new();
        };
        list.retain(|(_, failed_at)| now_ms - *failed_at <= FAILED_URL_TTL_MS);
        let mut seen = Vec::new();
        for (url, _) in list.iter() {
            if !seen.contains(url) {
                seen.push(url.clone());
            }
        }
        seen
    }

    pub fn record_failed(&mut self, video_id: &str, url: &str, now_ms: i64) {
        if url.is_empty() {
            return;
        }
        let list = self.failed.entry(video_id.to_string()).or_default();
        list.retain(|(_, failed_at)| now_ms - *failed_at <= FAILED_URL_TTL_MS);
        if !list.iter().any(|(existing, _)| existing == url) {
            list.push((url.to_string(), now_ms));
        }
    }

    /// Decision used by the Media3 `ResolvingDataSource` before opening a stream.
    pub fn resolve(
        &self,
        video_id: &str,
        prefer_video: bool,
        allow_hls_redirect: bool,
        is_companion_audio: bool,
        now_ms: i64,
        safety_buffer_ms: i64,
    ) -> ResolveDecision {
        let cached = self.entries.get(&cache_key(video_id, prefer_video));
        if let Some(entry) = cached {
            let fresh = now_ms - entry.resolved_at_ms < URL_TTL_MS;
            if is_companion_audio && fresh {
                if let Some(companion) = &entry.companion_audio_url {
                    if !companion.is_empty()
                        && !is_url_expired_or_near_expiry(companion, now_ms, safety_buffer_ms)
                    {
                        return ResolveDecision::CompanionAudioUrl(companion.clone());
                    }
                }
            }
            if fresh && (!entry.is_hls || allow_hls_redirect) {
                if let Some(url) = entry.primary_url() {
                    if !is_url_expired_or_near_expiry(url, now_ms, safety_buffer_ms) {
                        if entry.is_hls && allow_hls_redirect {
                            return ResolveDecision::HlsRedirect(url.clone());
                        }
                        if let Some(companion) = &entry.companion_audio_url {
                            if allow_hls_redirect {
                                return ResolveDecision::CompanionRedirect {
                                    video_url: url.clone(),
                                    audio_url: companion.clone(),
                                };
                            }
                        }
                        return ResolveDecision::Direct(url.clone());
                    }
                }
            }
        }
        ResolveDecision::ResolveFresh
    }

    /// Called after a playback failure. Clears the track's disk cache (the caller does
    /// that), records the failed URL and either returns the next fallback URL or
    /// invalidates the entry.
    pub fn advance_fallback(
        &mut self,
        video_id: &str,
        prefer_video: bool,
        now_ms: i64,
        safety_buffer_ms: i64,
    ) -> AdvanceOutcome {
        let key = cache_key(video_id, prefer_video);
        let entry = self
            .entries
            .get(&key)
            .or_else(|| self.entries.get(&cache_key(video_id, false)))
            .cloned();
        if let Some(entry) = entry {
            let mut stale_urls = Vec::new();
            if let Some(failed_url) = entry.primary_url() {
                if !failed_url.is_empty() {
                    self.record_failed(video_id, failed_url, now_ms);
                    stale_urls.push(failed_url.clone());
                }
            }
            let remaining: Vec<String> = entry
                .urls
                .iter()
                .skip(1)
                .filter(|url| {
                    !url.is_empty() && !is_url_expired_or_near_expiry(url, now_ms, safety_buffer_ms)
                })
                .cloned()
                .collect();
            if !remaining.is_empty()
                && !entry.is_hls
                && entry.companion_audio_url.is_none()
                && now_ms - entry.resolved_at_ms < URL_TTL_MS
            {
                let next = remaining[0].clone();
                let mut updated = entry;
                updated.urls = remaining;
                self.entries.insert(key, updated);
                return AdvanceOutcome {
                    next_url: Some(next),
                    stale_urls,
                };
            }
        }
        let invalidated = self.invalidate(video_id, now_ms);
        AdvanceOutcome {
            next_url: None,
            stale_urls: invalidated,
        }
    }

    /// Removes cached entries for both variants and records the failed URLs.
    /// Returns the URLs whose headers should be cleared.
    pub fn invalidate(&mut self, video_id: &str, now_ms: i64) -> Vec<String> {
        let mut stale_urls = Vec::new();
        for key in [cache_key(video_id, false), cache_key(video_id, true)] {
            if let Some(entry) = self.entries.remove(&key) {
                if let Some(first) = entry.primary_url() {
                    if !first.is_empty() {
                        self.record_failed(video_id, first, now_ms);
                        stale_urls.push(first.clone());
                    }
                }
                if let Some(companion) = &entry.companion_audio_url {
                    if !companion.is_empty() {
                        self.record_failed(video_id, companion, now_ms);
                        stale_urls.push(companion.clone());
                    }
                }
            }
        }
        stale_urls
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn entry(urls: &[&str], resolved: i64) -> CachedEntry {
        CachedEntry {
            urls: urls.iter().map(|u| u.to_string()).collect(),
            resolved_at_ms: resolved,
            is_hls: false,
            has_video: false,
            highlight_start_ms: 0,
            companion_audio_url: None,
        }
    }

    #[test]
    fn cache_key_matches_video_variants() {
        assert_eq!(cache_key("abc", false), "abc");
        assert_eq!(cache_key("abc", true), "abc_v");
    }

    #[test]
    fn url_expiry_reads_query_and_path_formats() {
        assert_eq!(
            url_expiry_ms("https://rr1.googlevideo.com/videoplayback?itag=140&expire=1900000000&x=1"),
            Some(1_900_000_000_000)
        );
        assert_eq!(
            url_expiry_ms("https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/1900000000/c/IOS/index.m3u8"),
            Some(1_900_000_000_000)
        );
        assert_eq!(url_expiry_ms("https://cdn.example.com/audio.mp3?xexpire=123&id=1"), None);
        assert_eq!(url_expiry_ms("https://cdn.example.com/audio.mp3"), None);
        assert_eq!(url_expiry_ms("https://cdn.example.com/a?expire=12345"), None);
    }

    #[test]
    fn expiry_safety_buffer_marks_near_expiry_urls() {
        let url = "https://cdn.example.com/a.mp3?expire=1900000000";
        let expire_ms = 1_900_000_000_000;
        assert!(!is_url_expired_or_near_expiry(url, expire_ms - 91_000, EXPIRY_SAFETY_BUFFER_MS));
        assert!(is_url_expired_or_near_expiry(url, expire_ms - 90_000, EXPIRY_SAFETY_BUFFER_MS));
        assert!(is_url_expired_or_near_expiry(url, expire_ms + 1, EXPIRY_SAFETY_BUFFER_MS));
        assert!(!is_url_expired_or_near_expiry("https://cdn.example.com/a.mp3", i64::MAX / 2, 90_000));
    }

    #[test]
    fn put_returns_previous_primary_only_when_url_changes() {
        let mut cache = StreamCache::new();
        let now = 10_000;
        assert_eq!(cache.put("id", entry(&["https://a"], now)), None);
        assert_eq!(cache.put("id", entry(&["https://a"], now)), None);
        assert_eq!(
            cache.put("id", entry(&["https://b"], now)),
            Some("https://a".to_string())
        );
        assert_eq!(cache.put("other", entry(&["https://c", "https://d"], now)), None);
        assert_eq!(
            cache.put("other", entry(&["https://d", "https://c"], now)),
            Some("https://c".to_string())
        );
    }

    #[test]
    fn get_valid_applies_ttl_and_prefers_base_entry_fallback() {
        let mut cache = StreamCache::new();
        cache.put("id", entry(&["https://base"], 1_000));
        cache.put("id_v", entry(&["https://video"], 1_000));
        let now = 5_000;
        assert_eq!(
            cache.get_valid_primary_url("id", true, now, EXPIRY_SAFETY_BUFFER_MS),
            Some("https://video".to_string())
        );
        assert_eq!(
            cache.get_valid_primary_url("id", false, now, EXPIRY_SAFETY_BUFFER_MS),
            Some("https://base".to_string())
        );
        // preferVideo falls back to base entry when the video entry is gone.
        let mut cache2 = StreamCache::new();
        cache2.put("id", entry(&["https://base"], 1_000));
        assert_eq!(
            cache2.get_valid_primary_url("id", true, now, EXPIRY_SAFETY_BUFFER_MS),
            Some("https://base".to_string())
        );
        assert_eq!(
            cache2.get_valid_primary_url("id", false, 1_000 + URL_TTL_MS, EXPIRY_SAFETY_BUFFER_MS),
            None
        );
    }

    #[test]
    fn resolve_prefers_companion_audio_then_direct_then_redirects() {
        let mut cache = StreamCache::new();
        let now = 50_000;
        let mut e = entry(&["https://video", "https://backup"], now);
        e.companion_audio_url = Some("https://audio".to_string());
        cache.put("id", e);
        assert_eq!(
            cache.resolve("id", false, true, true, now, EXPIRY_SAFETY_BUFFER_MS),
            ResolveDecision::CompanionAudioUrl("https://audio".to_string())
        );
        assert_eq!(
            cache.resolve("id", false, true, false, now, EXPIRY_SAFETY_BUFFER_MS),
            ResolveDecision::CompanionRedirect {
                video_url: "https://video".to_string(),
                audio_url: "https://audio".to_string(),
            }
        );
        // Downloads pass allow_hls_redirect = false and get the direct URL.
        assert_eq!(
            cache.resolve("id", false, false, false, now, EXPIRY_SAFETY_BUFFER_MS),
            ResolveDecision::Direct("https://video".to_string())
        );
        // Companion requests with no cached companion fall through to direct for progressive.
        let mut plain = StreamCache::new();
        plain.put("plain", entry(&["https://only"], now));
        assert_eq!(
            plain.resolve("plain", false, true, true, now, EXPIRY_SAFETY_BUFFER_MS),
            ResolveDecision::Direct("https://only".to_string())
        );
    }

    #[test]
    fn resolve_throws_hls_redirect_only_when_allowed() {
        let mut cache = StreamCache::new();
        let now = 50_000;
        let mut e = entry(&["https://hls.m3u8"], now);
        e.is_hls = true;
        cache.put("id", e);
        assert_eq!(
            cache.resolve("id", false, true, false, now, EXPIRY_SAFETY_BUFFER_MS),
            ResolveDecision::HlsRedirect("https://hls.m3u8".to_string())
        );
        assert_eq!(
            cache.resolve("id", false, false, false, now, EXPIRY_SAFETY_BUFFER_MS),
            ResolveDecision::ResolveFresh
        );
    }

    #[test]
    fn failed_urls_are_tracked_and_pruned_after_ttl() {
        let mut cache = StreamCache::new();
        cache.record_failed("id", "https://bad", 1_000);
        cache.record_failed("id", "https://bad", 2_000);
        cache.record_failed("id", "https://bad2", 2_500);
        assert_eq!(
            cache.failed_urls("id", 3_000),
            vec!["https://bad".to_string(), "https://bad2".to_string()]
        );
        assert_eq!(
            cache.failed_urls("id", 1_000 + FAILED_URL_TTL_MS + 1_001),
            vec!["https://bad2".to_string()]
        );
        assert!(cache
            .failed_urls("id", 2_500 + FAILED_URL_TTL_MS + 1)
            .is_empty());
        assert!(cache.failed_urls("missing", 3_000).is_empty());
    }

    #[test]
    fn advance_fallback_moves_to_next_url_and_records_failure() {
        let mut cache = StreamCache::new();
        let now = 10_000;
        cache.put("id", entry(&["https://a", "https://b", "https://c"], now));
        let outcome = cache.advance_fallback("id", false, now + 5_000, EXPIRY_SAFETY_BUFFER_MS);
        assert_eq!(outcome.next_url, Some("https://b".to_string()));
        assert_eq!(outcome.stale_urls, vec!["https://a".to_string()]);
        assert_eq!(cache.failed_urls("id", now + 5_000), vec!["https://a".to_string()]);
        assert_eq!(
            cache.get_valid_primary_url("id", false, now + 5_001, EXPIRY_SAFETY_BUFFER_MS),
            Some("https://b".to_string())
        );
        let second = cache.advance_fallback("id", false, now + 6_000, EXPIRY_SAFETY_BUFFER_MS);
        assert_eq!(second.next_url, Some("https://c".to_string()));
        let third = cache.advance_fallback("id", false, now + 7_000, EXPIRY_SAFETY_BUFFER_MS);
        assert_eq!(third.next_url, None);
        assert_eq!(third.stale_urls, vec!["https://c".to_string()]);
        assert_eq!(cache.get_valid_primary_url("id", false, now + 7_000, EXPIRY_SAFETY_BUFFER_MS), None);
    }

    #[test]
    fn advance_fallback_skips_entries_for_hls_companion_or_expired() {
        // HLS entries never use progressive fallback URLs.
        let mut hls = StreamCache::new();
        let now = 10_000;
        let mut e = entry(&["https://hls1", "https://hls2"], now);
        e.is_hls = true;
        hls.put("id", e);
        let out = hls.advance_fallback("id", false, now + 1_000, EXPIRY_SAFETY_BUFFER_MS);
        assert_eq!(out.next_url, None);
        assert_eq!(out.stale_urls, vec!["https://hls1".to_string()]);

        // Companion audio entries skip fallbacks and clear both URLs.
        let mut comp = StreamCache::new();
        let mut e = entry(&["https://video", "https://backup"], now);
        e.companion_audio_url = Some("https://audio".to_string());
        comp.put("id", e);
        let out = comp.advance_fallback("id", false, now + 1_000, EXPIRY_SAFETY_BUFFER_MS);
        assert_eq!(out.next_url, None);
        assert!(out.stale_urls.contains(&"https://video".to_string()));
        assert!(out.stale_urls.contains(&"https://audio".to_string()));

        // Expired backup URLs are skipped.
        let mut exp = StreamCache::new();
        let now = 1_900_000_000_000 - 10 * 60 * 1000;
        let mut e = entry(&["https://primary", "https://old-backup"], now);
        e.urls = vec![
            "https://primary".to_string(),
            "https://old-backup?expire=1800000000".to_string(),
        ];
        exp.put("id", e);
        let out = exp.advance_fallback("id", false, now + 1_000, EXPIRY_SAFETY_BUFFER_MS);
        assert_eq!(out.next_url, None);
    }

    #[test]
    fn advance_fallback_uses_base_entry_when_video_variant_missing() {
        let mut cache = StreamCache::new();
        let now = 10_000;
        cache.put("id", entry(&["https://base1", "https://base2"], now));
        let out = cache.advance_fallback("id", true, now + 1_000, EXPIRY_SAFETY_BUFFER_MS);
        assert_eq!(out.next_url, Some("https://base2".to_string()));
    }

    #[test]
    fn invalidate_removes_both_variants_and_returns_stale_urls() {
        let mut cache = StreamCache::new();
        let now = 10_000;
        let mut base = entry(&["https://base"], now);
        base.companion_audio_url = Some("https://audio".to_string());
        cache.put("id", base);
        cache.put("id_v", entry(&["https://video"], now));
        let stale = cache.invalidate("id", now + 1_000);
        assert_eq!(
            stale,
            vec![
                "https://base".to_string(),
                "https://audio".to_string(),
                "https://video".to_string()
            ]
        );
        assert!(cache.get_valid("id", false, now + 1_000, EXPIRY_SAFETY_BUFFER_MS).is_none());
        assert!(cache.get_valid("id", true, now + 1_000, EXPIRY_SAFETY_BUFFER_MS).is_none());
    }
}
