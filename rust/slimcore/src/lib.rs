//! SlimMusic native core.
//!
//! Pure Rust logic for the app's data/network layer so it can be unit tested on the host
//! and called from Kotlin through JNI. Every function has a matching Kotlin fallback in
//! `com.example.echomusic.core.CoreFallback` for devices or tests without the library.

pub mod cache;
pub mod download;
pub mod jni_bridge;
pub mod text;

pub use cache::{CachedEntry, ResolveDecision, StreamCache};
pub use download::{compute_byte_ranges, recovery_delays_ms};
pub use text::{merge_search_order, normalize_artist_key};

pub const CORE_VERSION: &str = "slimcore-1.1.0";
