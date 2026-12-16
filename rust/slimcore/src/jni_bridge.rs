//! JNI exports for `com.example.echomusic.core.RustCore`.
//!
//! All functions are `@JvmStatic` in the Kotlin object, so they receive `(JNIEnv, JClass)`.

use crate::cache::{CachedEntry, ResolveDecision, StreamCache};
use crate::download::{compute_byte_ranges, recovery_delays_ms};
use crate::text::{merge_search_order, normalize_artist_key};
use crate::CORE_VERSION;
use jni::objects::{JClass, JObject, JObjectArray, JString};
use jni::sys::{jboolean, jint, jlong, jobjectArray, jstring};
use jni::JNIEnv;
use std::sync::Mutex;

const FIELD_SEP: char = '\u{1f}';

fn read_string(env: &mut JNIEnv, s: &JString) -> String {
    if s.as_raw().is_null() {
        return String::new();
    }
    env.get_string(s)
        .map(|js| js.into())
        .unwrap_or_default()
}

fn opt_string(env: &mut JNIEnv, s: &JString) -> Option<String> {
    if s.as_raw().is_null() {
        return None;
    }
    let value = read_string(env, s);
    if value.is_empty() {
        None
    } else {
        Some(value)
    }
}

fn new_string<'a>(env: &mut JNIEnv<'a>, value: &str) -> JObject<'a> {
    match env.new_string(value) {
        Ok(s) => JObject::from(s),
        Err(_) => unsafe { JObject::from_raw(std::ptr::null_mut()) },
    }
}

fn new_string_array<'a>(env: &mut JNIEnv<'a>, items: &[String]) -> jobjectArray {
    let string_class = match env.find_class("java/lang/String") {
        Ok(c) => c,
        Err(_) => return std::ptr::null_mut(),
    };
    let null = JObject::from(unsafe { JObject::from_raw(std::ptr::null_mut()) });
    let arr = match env.new_object_array(items.len() as i32, &string_class, &null) {
        Ok(a) => a,
        Err(_) => return std::ptr::null_mut(),
    };
    for (i, item) in items.iter().enumerate() {
        if let Ok(obj) = env.new_string(item) {
            let _ = env.set_object_array_element(&arr, i as i32, &obj);
        }
    }
    arr.into_raw()
}

fn read_string_array(env: &mut JNIEnv, arr: &JObjectArray) -> Vec<String> {
    if arr.as_raw().is_null() {
        return Vec::new();
    }
    let len = env.get_array_length(arr).unwrap_or(0);
    let mut out = Vec::with_capacity(len as usize);
    for i in 0..len {
        if let Ok(obj) = env.get_object_array_element(arr, i) {
            let jstr = JString::from(obj);
            out.push(read_string(env, &jstr));
        }
    }
    out
}

fn handle_ptr(handle: jlong) -> *mut Mutex<StreamCache> {
    handle as *mut Mutex<StreamCache>
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_nativeVersion<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jstring {
    new_string(&mut env, CORE_VERSION).into_raw() as jstring
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_normalizeArtistKey<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    artist: JString<'local>,
) -> jstring {
    let input = read_string(&mut env, &artist);
    let result = normalize_artist_key(&input);
    new_string(&mut env, &result).into_raw() as jstring
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_urlExpiryMs<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    url: JString<'local>,
) -> jlong {
    let input = read_string(&mut env, &url);
    crate::cache::url_expiry_ms(&input).unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_computeByteRanges<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
    start_offset: jlong,
    total_bytes: jlong,
    line_count: jint,
) -> jlong_array {
    let ranges = compute_byte_ranges(start_offset, total_bytes, line_count);
    let mut flat: Vec<jlong> = Vec::with_capacity(ranges.len() * 2);
    for (start, end) in ranges {
        flat.push(start);
        flat.push(end);
    }
    new_long_array(&env, &flat)
}

use jni::sys::jlongArray as jlong_array;

fn new_long_array(env: &JNIEnv, values: &[jlong]) -> jlong_array {
    match env.new_long_array(values.len() as i32) {
        Ok(arr) => {
            let _ = env.set_long_array_region(&arr, 0, values);
            arr.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_recoveryDelaysMs<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jlong_array {
    let delays = recovery_delays_ms();
    new_long_array(&env, &delays)
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_mergeSearchOrder<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    local_ids: JObjectArray<'local>,
    local_titles: JObjectArray<'local>,
    remote_ids: JObjectArray<'local>,
    query: JString<'local>,
) -> jobjectArray {
    let local_ids = read_string_array(&mut env, &local_ids);
    let local_titles = read_string_array(&mut env, &local_titles);
    let remote_ids = read_string_array(&mut env, &remote_ids);
    let query = read_string(&mut env, &query);
    let ordered = merge_search_order(&local_ids, &local_titles, &remote_ids, &query);
    new_string_array(&mut env, &ordered)
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_streamCacheCreate<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jlong {
    let boxed = Box::new(Mutex::new(StreamCache::new()));
    Box::into_raw(boxed) as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_streamCacheDestroy<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle_ptr(handle)));
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_streamCachePut<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    key: JString<'local>,
    urls: JObjectArray<'local>,
    resolved_at_ms: jlong,
    is_hls: jboolean,
    has_video: jboolean,
    highlight_start_ms: jlong,
    companion_audio_url: JString<'local>,
) -> jstring {
    if handle == 0 {
        return unsafe { std::ptr::null_mut() };
    }
    let key = read_string(&mut env, &key);
    let urls = read_string_array(&mut env, &urls);
    let companion = opt_string(&mut env, &companion_audio_url);
    let entry = CachedEntry {
        urls,
        resolved_at_ms,
        is_hls: is_hls != 0,
        has_video: has_video != 0,
        highlight_start_ms,
        companion_audio_url: companion,
    };
    let cache = unsafe { &mut *handle_ptr(handle) };
    let guard = cache.lock();
    let previous = match guard {
        Ok(mut cache) => cache.put(&key, entry),
        Err(_) => None,
    };
    let result = previous.unwrap_or_default();
    new_string(&mut env, &result).into_raw() as jstring
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_streamCacheGetEntry<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    video_id: JString<'local>,
    prefer_video: jboolean,
    now_ms: jlong,
    safety_buffer_ms: jlong,
) -> jobjectArray {
    if handle == 0 {
        return unsafe { std::ptr::null_mut() };
    }
    let video_id = read_string(&mut env, &video_id);
    let cache = unsafe { &*handle_ptr(handle) };
    let entry = match cache.lock() {
        Ok(guard) => guard.get_valid(&video_id, prefer_video != 0, now_ms, safety_buffer_ms),
        Err(_) => None,
    };
    let Some(entry) = entry else {
        return unsafe { std::ptr::null_mut() };
    };
    let meta = format!(
        "{}|{}|{}|{}",
        entry.resolved_at_ms,
        if entry.is_hls { 1 } else { 0 },
        if entry.has_video { 1 } else { 0 },
        entry.highlight_start_ms
    );
    let mut fields = vec![meta, entry.companion_audio_url.unwrap_or_default()];
    fields.extend(entry.urls);
    new_string_array(&mut env, &fields)
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_streamCacheResolve<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    video_id: JString<'local>,
    prefer_video: jboolean,
    allow_hls_redirect: jboolean,
    is_companion_audio: jboolean,
    now_ms: jlong,
    safety_buffer_ms: jlong,
) -> jstring {
    if handle == 0 {
        return new_string(&mut env, "R").into_raw() as jstring;
    }
    let video_id = read_string(&mut env, &video_id);
    let cache = unsafe { &*handle_ptr(handle) };
    let decision = match cache.lock() {
        Ok(guard) => guard.resolve(
            &video_id,
            prefer_video != 0,
            allow_hls_redirect != 0,
            is_companion_audio != 0,
            now_ms,
            safety_buffer_ms,
        ),
        Err(_) => ResolveDecision::ResolveFresh,
    };
    let encoded = match decision {
        ResolveDecision::Direct(url) => format!("D{}", FIELD_SEP.to_string() + &url),
        ResolveDecision::HlsRedirect(url) => format!("H{}", FIELD_SEP.to_string() + &url),
        ResolveDecision::CompanionRedirect { video_url, audio_url } => format!(
            "C{}{}{}",
            FIELD_SEP,
            video_url,
            FIELD_SEP.to_string() + &audio_url
        ),
        ResolveDecision::CompanionAudioUrl(url) => format!("U{}", FIELD_SEP.to_string() + &url),
        ResolveDecision::ResolveFresh => "R".to_string(),
    };
    new_string(&mut env, &encoded).into_raw() as jstring
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_streamCacheFailedUrls<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    video_id: JString<'local>,
    now_ms: jlong,
) -> jobjectArray {
    if handle == 0 {
        return unsafe { std::ptr::null_mut() };
    }
    let video_id = read_string(&mut env, &video_id);
    let cache = unsafe { &*handle_ptr(handle) };
    let urls = match cache.lock() {
        Ok(mut guard) => guard.failed_urls(&video_id, now_ms),
        Err(_) => Vec::new(),
    };
    new_string_array(&mut env, &urls)
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_streamCacheRecordFailed<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    video_id: JString<'local>,
    url: JString<'local>,
    now_ms: jlong,
) {
    if handle == 0 {
        return;
    }
    let video_id = read_string(&mut env, &video_id);
    let url = read_string(&mut env, &url);
    let cache = unsafe { &*handle_ptr(handle) };
    if let Ok(mut guard) = cache.lock() {
        guard.record_failed(&video_id, &url, now_ms);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_streamCacheAdvanceFallback<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    video_id: JString<'local>,
    prefer_video: jboolean,
    now_ms: jlong,
    safety_buffer_ms: jlong,
) -> jobjectArray {
    if handle == 0 {
        return new_string_array(&mut env, &[]);
    }
    let video_id = read_string(&mut env, &video_id);
    let cache = unsafe { &*handle_ptr(handle) };
    let outcome = match cache.lock() {
        Ok(mut guard) => {
            guard.advance_fallback(&video_id, prefer_video != 0, now_ms, safety_buffer_ms)
        }
        Err(_) => crate::cache::AdvanceOutcome {
            next_url: None,
            stale_urls: Vec::new(),
        },
    };
    let mut fields = vec![outcome.next_url.unwrap_or_default()];
    fields.extend(outcome.stale_urls);
    new_string_array(&mut env, &fields)
}

#[no_mangle]
pub extern "system" fn Java_com_example_echomusic_core_RustCore_streamCacheInvalidate<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    handle: jlong,
    video_id: JString<'local>,
    now_ms: jlong,
) -> jobjectArray {
    if handle == 0 {
        return new_string_array(&mut env, &[]);
    }
    let video_id = read_string(&mut env, &video_id);
    let cache = unsafe { &*handle_ptr(handle) };
    let stale = match cache.lock() {
        Ok(mut guard) => guard.invalidate(&video_id, now_ms),
        Err(_) => Vec::new(),
    };
    new_string_array(&mut env, &stale)
}
