use crate::{http_client, js_runtime, package, registry, signed_session};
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
    guarded(|| {
        let ext_dir = read_c_str(ext_dir_ptr, "ext_dir")?;
        let settings_json = read_opt_c_str(settings_json_ptr)?.unwrap_or_else(|| "{}".into());
        let work_dir = read_c_str(work_dir_ptr, "work_dir")?;
        let track_id = read_opt_c_str(track_id_ptr)?.unwrap_or_default();
        let quality = read_opt_c_str(quality_ptr)?.unwrap_or_else(|| "LOSSLESS".into());
        let req_raw = read_opt_c_str(req_json_ptr)?.unwrap_or_else(|| "{}".into());
        let req: js_runtime::JsResolveRequest =
            serde_json::from_str(&req_raw).map_err(|e| format!("invalid request JSON: {e}"))?;
        js_runtime::resolve_audio(
            Path::new(&ext_dir),
            &settings_json,
            Path::new(&work_dir),
            &track_id,
            &quality,
            &req,
            prefer_stream != 0,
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
