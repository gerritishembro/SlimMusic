//! Text helpers for search ranking and artist matching.

/// Normalises an artist name for taste/block matching:
/// lowercase, strips "feat." / "ft." / "featuring" / "&" / "," suffixes, keeps only
/// a-z, 0-9 and spaces, collapses whitespace and trims.
pub fn normalize_artist_key(artist: &str) -> String {
    let lowered = artist.to_lowercase();
    let suffix_tokens = ["feat.", "ft.", "featuring", "&", ","];
    let mut cut = lowered.len();
    for token in suffix_tokens {
        if let Some(pos) = lowered.find(token) {
            if pos < cut {
                cut = pos;
            }
        }
    }
    let head = &lowered[..cut];
    let mut out = String::with_capacity(head.len());
    let mut last_space = true;
    for ch in head.chars() {
        let keep = if ch.is_ascii_lowercase() || ch.is_ascii_digit() {
            true
        } else if ch == ' ' {
            false
        } else {
            false
        };
        if keep {
            out.push(ch);
            last_space = false;
        } else if !last_space {
            out.push(' ');
            last_space = true;
        }
    }
    while out.ends_with(' ') {
        out.pop();
    }
    out
}

/// Builds the merged search order used by `MusicRepository.search`:
/// 1. local songs whose title equals or starts with the query (case-insensitive)
/// 2. remote songs
/// 3. the remaining local songs
/// Duplicate ids are removed, keeping the first position.
/// Input order inside each group is preserved.
pub fn merge_search_order(
    local_ids: &[String],
    local_titles: &[String],
    remote_ids: &[String],
    query: &str,
) -> Vec<String> {
    let q = query.trim().to_lowercase();
    let mut exact_local: Vec<(usize, String)> = Vec::new();
    let mut other_local: Vec<(usize, String)> = Vec::new();
    for (i, id) in local_ids.iter().enumerate() {
        let title = local_titles.get(i).map(|s| s.as_str()).unwrap_or("");
        let lower = title.to_lowercase();
        let is_exact = !q.is_empty() && (lower == q || lower.starts_with(&q));
        if is_exact {
            exact_local.push((i, id.clone()));
        } else {
            other_local.push((i, id.clone()));
        }
    }
    let mut ordered: Vec<String> = Vec::with_capacity(local_ids.len() + remote_ids.len());
    for (_, id) in exact_local {
        if !ordered.contains(&id) {
            ordered.push(id);
        }
    }
    for id in remote_ids {
        if !ordered.contains(id) {
            ordered.push(id.clone());
        }
    }
    for (_, id) in other_local {
        if !ordered.contains(&id) {
            ordered.push(id);
        }
    }
    ordered
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalize_artist_key_matches_kotlin_rules() {
        assert_eq!(normalize_artist_key("The Weeknd"), "the weeknd");
        assert_eq!(normalize_artist_key("Daft Punk feat. Pharrell"), "daft punk");
        assert_eq!(normalize_artist_key("Calvin Harris ft. Rihanna"), "calvin harris");
        assert_eq!(normalize_artist_key("Chase & Status"), "chase");
        assert_eq!(normalize_artist_key("Tyler, The Creator"), "tyler");
        assert_eq!(normalize_artist_key("  A.B-C_D  "), "a b c d");
        assert_eq!(normalize_artist_key("Unknown Artist"), "unknown artist");
        assert_eq!(normalize_artist_key(""), "");
        assert_eq!(normalize_artist_key("MC 2Pac"), "mc 2pac");
    }

    #[test]
    fn merge_search_order_puts_exact_local_first_then_remote_then_other_local() {
        let local_ids = vec!["local_other".to_string(), "local_exact".to_string(), "local_prefix".to_string()];
        let local_titles = vec!["Some Other Song".to_string(), "Blinding Lights".to_string(), "Blinding Lights Remix".to_string()];
        let remote_ids = vec!["yt_1".to_string(), "yt_2".to_string()];
        let order = merge_search_order(&local_ids, &local_titles, &remote_ids, "blinding lights");
        assert_eq!(
            order,
            vec!["local_exact", "local_prefix", "yt_1", "yt_2", "local_other"]
        );
    }

    #[test]
    fn merge_search_order_deduplicates_ids() {
        let local_ids = vec!["a".to_string(), "b".to_string()];
        let local_titles = vec!["Query Song".to_string(), "Query Song 2".to_string()];
        let remote_ids = vec!["b".to_string(), "c".to_string(), "a".to_string()];
        let order = merge_search_order(&local_ids, &local_titles, &remote_ids, "query song");
        assert_eq!(order, vec!["a", "b", "c"]);
    }

    #[test]
    fn merge_search_order_handles_case_insensitivity_and_blank_query() {
        let local_ids = vec!["x".to_string()];
        let local_titles = vec!["Midnight City".to_string()];
        let remote = vec!["r".to_string()];
        assert_eq!(merge_search_order(&local_ids, &local_titles, &remote, "MIDNIGHT"), vec!["x", "r"]);
        assert_eq!(merge_search_order(&local_ids, &local_titles, &remote, "   "), vec!["r", "x"]);
    }

    #[test]
    fn merge_search_order_handles_missing_titles() {
        let local_ids = vec!["a".to_string(), "b".to_string()];
        let local_titles = vec!["Alpha".to_string()];
        let order = merge_search_order(&local_ids, &local_titles, &[], "alpha");
        assert_eq!(order, vec!["a", "b"]);
    }
}
