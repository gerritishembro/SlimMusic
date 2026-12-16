//! Parallel download byte-range planning and playback recovery retry planning.

/// Splits `[start_offset, total_bytes - 1]` evenly into at most `line_count` contiguous
/// inclusive byte ranges. Mirrors `FastDownloadManager.computeByteRanges`.
pub fn compute_byte_ranges(start_offset: i64, total_bytes: i64, line_count: i32) -> Vec<(i64, i64)> {
    let safe_start = start_offset.max(0);
    if total_bytes <= 0 || safe_start >= total_bytes {
        return Vec::new();
    }
    let remaining = total_bytes - safe_start;
    let max_segments = remaining.min(64) as i32;
    let segments = line_count.clamp(1, max_segments.max(1));
    let chunk_size = remaining / segments as i64;
    let remainder = remaining % segments as i64;
    let mut result = Vec::with_capacity(segments as usize);
    let mut cursor = safe_start;
    for i in 0..segments as i64 {
        let extra = if i < remainder { 1 } else { 0 };
        let seg_len = chunk_size + extra;
        if seg_len <= 0 {
            continue;
        }
        let seg_end = (cursor + seg_len - 1).min(total_bytes - 1);
        result.push((cursor, seg_end));
        cursor = seg_end + 1;
    }
    result
}

/// Delay schedule used when a stream fails mid-song: first attempt is immediate, then
/// 500 ms and 1000 ms before the next attempt.
pub fn recovery_delays_ms() -> Vec<i64> {
    (0..3).map(|attempt| if attempt == 0 { 0 } else { 500 * attempt }).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn byte_ranges_cover_file_without_gaps_or_overlaps() {
        let total = 10_000_003i64;
        let ranges = compute_byte_ranges(0, total, 8);
        assert_eq!(ranges.len(), 8);
        assert_eq!(ranges.first().unwrap().0, 0);
        assert_eq!(ranges.last().unwrap().1, total - 1);
        for pair in ranges.windows(2) {
            assert_eq!(pair[0].1 + 1, pair[1].0);
        }
        let summed: i64 = ranges.iter().map(|(a, b)| b - a + 1).sum();
        assert_eq!(summed, total);
    }

    #[test]
    fn byte_ranges_reuse_cached_prefix() {
        let prefix = 262_144i64;
        let total = 8_000_000i64;
        let ranges = compute_byte_ranges(prefix, total, 8);
        assert_eq!(ranges.len(), 8);
        assert_eq!(ranges.first().unwrap().0, prefix);
        assert_eq!(ranges.last().unwrap().1, total - 1);
        for pair in ranges.windows(2) {
            assert_eq!(pair[0].1 + 1, pair[1].0);
        }
        let summed: i64 = ranges.iter().map(|(a, b)| b - a + 1).sum();
        assert_eq!(summed, total - prefix);
    }

    #[test]
    fn byte_ranges_handle_small_and_boundary_sizes() {
        assert!(compute_byte_ranges(512, 512, 8).is_empty());
        assert!(compute_byte_ranges(0, 0, 8).is_empty());
        assert!(compute_byte_ranges(-100, 0, 8).is_empty());
        let tiny = compute_byte_ranges(0, 3, 8);
        assert_eq!(tiny, vec![(0, 0), (1, 1), (2, 2)]);
        assert_eq!(compute_byte_ranges(0, 10, 0), vec![(0, 9)]);
        assert_eq!(compute_byte_ranges(5, 10, 1), vec![(5, 9)]);
    }

    #[test]
    fn byte_ranges_never_create_more_than_64_segments() {
        let ranges = compute_byte_ranges(0, 10_000, 200);
        assert_eq!(ranges.len(), 64);
        let summed: i64 = ranges.iter().map(|(a, b)| b - a + 1).sum();
        assert_eq!(summed, 10_000);
    }

    #[test]
    fn recovery_delays_are_zero_then_linear_backoff() {
        assert_eq!(recovery_delays_ms(), vec![0, 500, 1000]);
    }
}
