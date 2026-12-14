use crate::{http_client, js_runtime, metadata_tagger, package, registry, signed_session};
use serde::Serialize;
use std::ffi::{CStr, CString};
use std::os::raw::c_char;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::Path;

static VERSION_CSTR: &[u8] = b"0.1.0\0";

#[derive(Serialize)]
struct FfiResponse<T: Serialize> {
    ok: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    data: Option<T>,
    #[serde(skip_serializing_if = "Option::is_none")]
    error: Option<String>,
}

fn to_c_json<T: Serialize>(result: Result<T, String>) -> *mut c_char {
    let payload = match result {
        Ok(data) => serde_json::to_string(&FfiResponse {
            ok: true,
            data: Some(data),
            error: None,
        }),
        Err(err) => serde_json::to_string(&FfiResponse::<()> {
            ok: false,
            data: None,
            error: Some(err),
        }),
    }
    .unwrap_or_else(|_| r#"{"ok":false,"error":"serialization failed"}"#.to_string());

    let sanitized = payload.replace('\0', "");
    CString::new(sanitized)
        .expect("NUL bytes stripped")
        .into_raw()
}

fn read_c_str(ptr: *const c_char, field: &str) -> Result<String, String> {
    if ptr.is_null() {
        return Err(format!("{field} is null"));
    }
    // SAFETY: Caller passes a valid NUL-terminated UTF-8 string pointer for the call duration.
    let cstr = unsafe { CStr::from_ptr(ptr) };
    cstr.to_str()
        .map(|s| s.to_string())
        .map_err(|err| format!("{field} is not valid UTF-8: {err}"))
}

fn read_opt_c_str(ptr: *const c_char) -> Result<Option<String>, String> {
    if ptr.is_null() {
        return Ok(None);
    }
    read_c_str(ptr, "optional string").map(|s| {
        let trimmed = s.trim();
        if trimmed.is_empty() {
            None
        } else {
            Some(trimmed.to_string())
        }
    })
}

fn guarded<T: Serialize>(f: impl FnOnce() -> Result<T, String>) -> *mut c_char {
    match catch_unwind(AssertUnwindSafe(f)) {
        Ok(res) => to_c_json(res),
        Err(_) => to_c_json::<T>(Err("native panic inside bitchord_extensions".into())),
    }
}

/// Static NUL-terminated version string for diagnostics.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_version() -> *const c_char {
    VERSION_CSTR.as_ptr().cast()
}

/// Free a string previously returned by `bitchord_ext_*` FFI functions.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_free_string(ptr: *mut c_char) {
    if ptr.is_null() {
        return;
    }
    // SAFETY: Pointer must originate from `CString::into_raw` in this library.
    unsafe {
        let _ = CString::from_raw(ptr);
    }
}

/// Parse a `registry.json` payload without network I/O.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_parse_registry(json_ptr: *const c_char) -> *mut c_char {
    guarded(|| {
        let raw = read_c_str(json_ptr, "json")?;
        registry::parse_registry(&raw).map_err(|e| e.to_string())
    })
}

/// Fetch and parse a remote BYO `registry.json` URL.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_fetch_registry(url_ptr: *const c_char) -> *mut c_char {
    guarded(|| {
        let url = read_c_str(url_ptr, "url")?;
        let raw = http_client::fetch_text(&url).map_err(|e| e.to_string())?;
        registry::parse_registry(&raw).map_err(|e| e.to_string())
    })
}

/// Verify and install a local `.sflx` or `.spotiflac-ext` file into `install_root`.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_install_sflx_file(
    file_path_ptr: *const c_char,
    expected_sha256_ptr: *const c_char,
    install_root_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let file_path = read_c_str(file_path_ptr, "file_path")?;
        let expected_sha256 = read_opt_c_str(expected_sha256_ptr)?;
        let install_root = read_c_str(install_root_ptr, "install_root")?;
        package::install_from_file(
            Path::new(&file_path),
            expected_sha256.as_deref(),
            Path::new(&install_root),
        )
        .map_err(|e| e.to_string())
    })
}

/// Download, verify SHA-256, and install a remote `.sflx` / `.spotiflac-ext` package.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_install_sflx_url(
    url_ptr: *const c_char,
    expected_sha256_ptr: *const c_char,
    install_root_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let url = read_c_str(url_ptr, "url")?;
        let expected_sha256 = read_opt_c_str(expected_sha256_ptr)?;
        let install_root = read_c_str(install_root_ptr, "install_root")?;
        let bytes = http_client::fetch_package_bytes(&url).map_err(|e| e.to_string())?;
        package::install_from_bytes(&bytes, expected_sha256.as_deref(), Path::new(&install_root))
            .map_err(|e| e.to_string())
    })
}

/// List all valid installed extensions in `install_root`.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_list_installed(install_root_ptr: *const c_char) -> *mut c_char {
    guarded(|| {
        let install_root = read_c_str(install_root_ptr, "install_root")?;
        package::list_installed(Path::new(&install_root)).map_err(|e| e.to_string())
    })
}

/// Remove an installed extension by ID from `install_root`.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_uninstall(
    install_root_ptr: *const c_char,
    ext_id_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let install_root = read_c_str(install_root_ptr, "install_root")?;
        let ext_id = read_c_str(ext_id_ptr, "ext_id")?;
        package::uninstall(Path::new(&install_root), &ext_id).map_err(|e| e.to_string())
    })
}

/// Run `customSearch` or `searchTracks` on an installed JS extension via `rquickjs`.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_search(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    query_ptr: *const c_char,
    filter_ptr: *const c_char,
    limit: u32,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let query = read_c_str(query_ptr, "query")?;
        let filter = read_opt_c_str(filter_ptr)?.unwrap_or_else(|| "track".into());
        js_runtime::search_tracks(
            Path::new(&ext_dir),
            &settings_json,
            &query,
            &filter,
            limit.clamp(1, 50) as usize,
        )
        .map_err(|e| e.to_string())
    })
}

/// Search heterogeneous catalog results (tracks, albums, artists, playlists) on an installed extension.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_search_catalog(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    query_ptr: *const c_char,
    filter_ptr: *const c_char,
    limit: u32,
    offset: u32,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let query = read_c_str(query_ptr, "query")?;
        let filter = read_opt_c_str(filter_ptr)?.unwrap_or_else(|| "all".into());
        js_runtime::search_catalog(
            Path::new(&ext_dir),
            &settings_json,
            &query,
            &filter,
            limit.clamp(1, 50) as usize,
            offset as usize,
        )
        .map_err(|e| e.to_string())
    })
}

/// Fetch `getHomeFeed()` from an installed extension.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_home_feed(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        js_runtime::get_home_feed(Path::new(&ext_dir), &settings_json).map_err(|e| e.to_string())
    })
}

/// Fetch track detail via `getTrack(trackId)` from an installed extension.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_get_track(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    track_id_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let track_id = read_c_str(track_id_ptr, "track_id")?;
        js_runtime::get_track(Path::new(&ext_dir), &settings_json, &track_id)
            .map_err(|e| e.to_string())
    })
}

/// Fetch album detail via `getAlbum(albumId)` from an installed extension.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_get_album(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    album_id_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let album_id = read_c_str(album_id_ptr, "album_id")?;
        js_runtime::get_album(Path::new(&ext_dir), &settings_json, &album_id)
            .map_err(|e| e.to_string())
    })
}

/// Fetch artist detail via `getArtist(artistId)` from an installed extension.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_get_artist(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    artist_id_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let artist_id = read_c_str(artist_id_ptr, "artist_id")?;
        js_runtime::get_artist(Path::new(&ext_dir), &settings_json, &artist_id)
            .map_err(|e| e.to_string())
    })
}

/// Fetch playlist detail via `getPlaylist(playlistId)` from an installed extension.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_get_playlist(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    playlist_id_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let playlist_id = read_c_str(playlist_id_ptr, "playlist_id")?;
        js_runtime::get_playlist(Path::new(&ext_dir), &settings_json, &playlist_id)
            .map_err(|e| e.to_string())
    })
}

/// Handle a provider URL via `handleUrl(url)` / `handleURL(url)` on an installed extension.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_handle_url(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    url_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let url = read_c_str(url_ptr, "url")?;
        js_runtime::handle_url(Path::new(&ext_dir), &settings_json, &url).map_err(|e| e.to_string())
    })
}

/// Fetch lyrics via `fetchLyrics` / `getLyrics` on a `lyrics_provider` extension.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_fetch_lyrics(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    track_name_ptr: *const c_char,
    artist_name_ptr: *const c_char,
    album_name_ptr: *const c_char,
    duration_sec: u64,
    isrc_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let track_name = read_opt_c_str(track_name_ptr)?.unwrap_or_default();
        let artist_name = read_opt_c_str(artist_name_ptr)?.unwrap_or_default();
        let album_name = read_opt_c_str(album_name_ptr)?.unwrap_or_default();
        let isrc = read_opt_c_str(isrc_ptr)?.unwrap_or_default();
        js_runtime::fetch_lyrics(
            Path::new(&ext_dir),
            &settings_json,
            &track_name,
            &artist_name,
            &album_name,
            duration_sec,
            &isrc,
        )
        .map_err(|e| e.to_string())
    })
}

/// Check track availability on an installed extension via `checkAvailability`.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_check_availability(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    work_dir_ptr: *const c_char,
    track_id_ptr: *const c_char,
    quality_ptr: *const c_char,
    req_json_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let work_dir = read_c_str(work_dir_ptr, "work_dir")?;
        let track_id = read_opt_c_str(track_id_ptr)?.unwrap_or_default();
        let quality = read_opt_c_str(quality_ptr)?.unwrap_or_else(|| "LOSSLESS".into());
        let req_raw = read_opt_c_str(req_json_ptr)?.unwrap_or_else(|| "{}".into());
        let req: js_runtime::JsResolveRequest =
            serde_json::from_str(&req_raw).map_err(|e| format!("invalid request JSON: {e}"))?;
        js_runtime::check_availability(
            Path::new(&ext_dir),
            &settings_json,
            Path::new(&work_dir),
            &track_id,
            &quality,
            &req,
        )
        .map_err(|e| e.to_string())
    })
}

pub type NativeProgressCallback = extern "C" fn(u64, u64);

/// Resolve an extension track to either a direct stream URL or a downloaded local file.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_resolve_audio(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    work_dir_ptr: *const c_char,
    track_id_ptr: *const c_char,
    quality_ptr: *const c_char,
    req_json_ptr: *const c_char,
    prefer_stream: u8,
) -> *mut c_char {
    bitchord_ext_js_resolve_audio_with_progress(
        ext_dir_ptr,
        settings_json_ptr,
        work_dir_ptr,
        track_id_ptr,
        quality_ptr,
        req_json_ptr,
        prefer_stream,
        None,
    )
}

/// Resolve an extension track with an optional C progress callback `(done, total)`.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_resolve_audio_with_progress(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    work_dir_ptr: *const c_char,
    track_id_ptr: *const c_char,
    quality_ptr: *const c_char,
    req_json_ptr: *const c_char,
    prefer_stream: u8,
    progress_cb: Option<NativeProgressCallback>,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let work_dir = read_c_str(work_dir_ptr, "work_dir")?;
        let track_id = read_opt_c_str(track_id_ptr)?.unwrap_or_default();
        let quality = read_opt_c_str(quality_ptr)?.unwrap_or_else(|| "LOSSLESS".into());
        let req_raw = read_opt_c_str(req_json_ptr)?.unwrap_or_else(|| "{}".into());
        let req: js_runtime::JsResolveRequest =
            serde_json::from_str(&req_raw).map_err(|e| format!("invalid request JSON: {e}"))?;
        let progress: Option<js_runtime::ProgressFn> = progress_cb.map(|cb| {
            std::sync::Arc::new(move |done: u64, total: u64| {
                cb(done, total);
            }) as js_runtime::ProgressFn
        });
        js_runtime::resolve_audio_with_progress(
            Path::new(&ext_dir),
            &settings_json,
            Path::new(&work_dir),
            &track_id,
            &quality,
            &req,
            prefer_stream != 0,
            progress,
        )
        .map_err(|e| e.to_string())
    })
}

/// Inspect `signedSession` status for an installed extension.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_session_status(ext_dir_ptr: *const c_char) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let client = open_session_client(Path::new(&ext_dir), None)?;
        client.status().map_err(|e| e.to_string())
    })
}

/// Clear any stored `signedSession` credentials for an installed extension.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_session_clear(ext_dir_ptr: *const c_char) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let client = open_session_client(Path::new(&ext_dir), None)?;
        client.clear().map(|()| true).map_err(|e| e.to_string())
    })
}

/// Run `signedSession` bootstrap/preflight and return either authenticated=true or auth_url.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_session_preflight(
    ext_dir_ptr: *const c_char,
    callback_url_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let callback_url = read_opt_c_str(callback_url_ptr)?;
        let client = open_session_client(Path::new(&ext_dir), callback_url.as_deref())?;
        client.preflight().map_err(|e| e.to_string())
    })
}

/// Exchange a browser verification grant for a usable signed session.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_session_complete_grant(
    ext_dir_ptr: *const c_char,
    grant_ptr: *const c_char,
    callback_url_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let grant = read_c_str(grant_ptr, "grant")?;
        let callback_url = read_opt_c_str(callback_url_ptr)?;
        let client = open_session_client(Path::new(&ext_dir), callback_url.as_deref())?;
        client.complete_grant(&grant).map_err(|e| e.to_string())
    })
}

/// Run an extension settings action (`test_button`, `logout_button`, `clear_cache`, or JS handler).
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_js_run_action(
    ext_dir_ptr: *const c_char,
    settings_json_ptr: *const c_char,
    action_name_ptr: *const c_char,
    setting_key_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let action_name = read_opt_c_str(action_name_ptr)?.unwrap_or_default();
        let setting_key = read_opt_c_str(setting_key_ptr)?.unwrap_or_default();
        js_runtime::run_action(
            Path::new(&ext_dir),
            &settings_json,
            &action_name,
            &setting_key,
        )
        .map_err(|e| e.to_string())
    })
}

pub type NativeMediaConvertCallback = extern "C" fn(
    input_path: *const c_char,
    output_path: *const c_char,
    format: *const c_char,
    codec: *const c_char,
    bitrate_kbps: u32,
) -> i32;

/// Registers the JVM bundled FFmpeg converter callback used by `ffmpeg.convert(...)` inside QuickJS.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_register_media_converter(cb: Option<NativeMediaConvertCallback>) {
    match cb {
        Some(func) => {
            let hook: js_runtime::MediaConvertHook = std::sync::Arc::new(
                move |input: &Path, output: &Path, format: &str, codec: &str, bitrate_kbps: u32| {
                    let c_in = CString::new(input.to_string_lossy().as_ref())
                        .map_err(|e| format!("invalid input path: {e}"))?;
                    let c_out = CString::new(output.to_string_lossy().as_ref())
                        .map_err(|e| format!("invalid output path: {e}"))?;
                    let c_fmt = CString::new(format)
                        .map_err(|e| format!("invalid format string: {e}"))?;
                    let c_codec = CString::new(codec)
                        .map_err(|e| format!("invalid codec string: {e}"))?;
                    let rc = func(
                        c_in.as_ptr(),
                        c_out.as_ptr(),
                        c_fmt.as_ptr(),
                        c_codec.as_ptr(),
                        bitrate_kbps,
                    );
                    if rc == 0 {
                        Ok(())
                    } else {
                        Err(format!("ffmpeg conversion failed with status code {rc}"))
                    }
                },
            );
            js_runtime::register_media_converter(Some(hook));
        }
        None => js_runtime::register_media_converter(None),
    }
}

/// Write audio metadata tags and front cover art directly into a downloaded track file.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_write_audio_tags(
    file_path_ptr: *const c_char,
    payload_json_ptr: *const c_char,
) -> *mut c_char {
    guarded(|| {
        let file_path = read_c_str(file_path_ptr, "file_path")?;
        let raw_payload = read_opt_c_str(payload_json_ptr)?.unwrap_or_else(|| "{}".into());
        let payload: metadata_tagger::AudioTagPayload =
            serde_json::from_str(&raw_payload).map_err(|e| format!("invalid tag payload JSON: {e}"))?;
        metadata_tagger::write_audio_tags(Path::new(&file_path), &payload)
    })
}

/// Read rich metadata tags, audio container properties, and cover dimensions from an audio file.
#[unsafe(no_mangle)]
pub extern "C" fn bitchord_ext_read_audio_tags(file_path_ptr: *const c_char) -> *mut c_char {
    guarded(|| {
        let file_path = read_c_str(file_path_ptr, "file_path")?;
        metadata_tagger::read_audio_tags(Path::new(&file_path))
    })
}

fn open_session_client(
    ext_dir: &Path,
    callback_override: Option<&str>,
) -> Result<signed_session::SignedSessionClient, String> {
    let (manifest, _) = js_runtime::load_manifest_and_code(ext_dir).map_err(|e| e.to_string())?;
    let cfg = signed_session::SignedSessionConfig::from_manifest(&manifest, callback_override)
        .ok_or_else(|| "extension does not declare valid signedSession config".to_string())?;
    signed_session::SignedSessionClient::new(ext_dir, cfg).map_err(|e| e.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ffi_reports_version_and_handles_null_and_registry_json() {
        let ver = unsafe { CStr::from_ptr(bitchord_ext_version()) }.to_str().unwrap();
        assert_eq!(ver, "0.1.0");

        let null_res_ptr = bitchord_ext_parse_registry(std::ptr::null());
        let null_res = unsafe { CStr::from_ptr(null_res_ptr) }.to_str().unwrap().to_string();
        bitchord_ext_free_string(null_res_ptr);
        assert!(null_res.contains(r#""ok":false"#));

        let payload = CString::new(
            r#"{"version":1,"extensions":[{"id":"demo","download_url":"https://example.com/demo.sflx"}]}"#,
        )
        .unwrap();
        let ok_ptr = bitchord_ext_parse_registry(payload.as_ptr());
        let ok_res = unsafe { CStr::from_ptr(ok_ptr) }.to_str().unwrap().to_string();
        bitchord_ext_free_string(ok_ptr);
        assert!(ok_res.contains(r#""ok":true"#));
        assert!(ok_res.contains(r#""id":"demo""#));
    }
}
