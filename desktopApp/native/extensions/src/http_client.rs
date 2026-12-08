use crate::error::ExtensionError;
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use std::fs;
use std::io::Read;
use std::path::Path;
use std::time::Duration;

const MAX_REGISTRY_BYTES: usize = 4 * 1024 * 1024;
const MAX_HTTP_RESPONSE_BYTES: usize = 16 * 1024 * 1024;
const MAX_PACKAGE_BYTES: usize = 32 * 1024 * 1024;
const MAX_DOWNLOAD_FILE_BYTES: usize = 512 * 1024 * 1024;

/// Generic HTTP response passed across the Rust extension runtime.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct HttpResponseData {
    #[serde(rename = "statusCode")]
    pub status_code: u16,
    #[serde(default)]
    pub status: u16,
    #[serde(default)]
    pub ok: bool,
    pub body: String,
    pub headers: BTreeMap<String, String>,
    #[serde(default)]
    pub set_cookies: Vec<String>,
}

pub fn validate_http_url(raw: &str) -> Result<url::Url, ExtensionError> {
    let trimmed = raw.trim();
    let parsed = url::Url::parse(trimmed)
        .map_err(|err| ExtensionError::InvalidArgument(format!("invalid URL '{trimmed}': {err}")))?;
    match parsed.scheme() {
        "http" | "https" => {}
        scheme => {
            return Err(ExtensionError::InvalidArgument(format!(
                "unsupported URL scheme '{scheme}'"
            )));
        }
    }
    if parsed.host_str().unwrap_or("").is_empty() {
        return Err(ExtensionError::InvalidArgument(format!(
            "URL missing host: {trimmed}"
        )));
    }
    Ok(parsed)
}

fn read_limited(mut reader: impl Read, limit: usize) -> Result<Vec<u8>, ExtensionError> {
    let mut buf = Vec::new();
    let mut chunk = [0u8; 8192];
    loop {
        let read = reader.read(&mut chunk)?;
        if read == 0 {
            break;
        }
        if buf.len() + read > limit {
            return Err(ExtensionError::Network(format!(
                "response exceeded {limit} byte limit"
            )));
        }
        buf.extend_from_slice(&chunk[..n_or_read(read)]);
    }
    Ok(buf)
}

#[inline]
fn n_or_read(n: usize) -> usize {
    n
}

/// Fetch UTF-8 text from an HTTP(S) URL with bounded timeout and body size.
pub fn fetch_text(url: &str) -> Result<String, ExtensionError> {
    let bytes = fetch_bytes_with_limit(url, MAX_REGISTRY_BYTES)?;
    String::from_utf8(bytes)
        .map_err(|err| ExtensionError::InvalidRegistry(format!("UTF-8 decode error: {err}")))
}

/// Fetch package bytes (`.sflx` / `.spotiflac-ext`) from an HTTP(S) URL.
pub fn fetch_package_bytes(url: &str) -> Result<Vec<u8>, ExtensionError> {
    fetch_bytes_with_limit(url, MAX_PACKAGE_BYTES)
}

/// Execute an HTTP request on behalf of an extension JS call.
pub fn execute_http(
    method: &str,
    url: &str,
    body: Option<&str>,
    headers: &BTreeMap<String, String>,
) -> Result<HttpResponseData, ExtensionError> {
    let parsed = validate_http_url(url)?;
    let normalized_method = method.trim().to_ascii_uppercase();
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(15))
        .timeout_read(Duration::from_secs(30))
        .build();

    let mut req = agent.request(&normalized_method, parsed.as_str());
    let mut has_ua = false;
    for (k, v) in headers {
        if k.eq_ignore_ascii_case("user-agent") {
            has_ua = true;
        }
        req = req.set(k, v);
    }
    if !has_ua {
        req = req.set("User-Agent", "BitChord-Desktop/1.0");
    }

    let response = match body {
        Some(payload) if !matches!(normalized_method.as_str(), "GET" | "HEAD") => {
            req.send_string(payload)
        }
        _ => req.call(),
    };

    let resp = match response {
        Ok(r) => r,
        Err(ureq::Error::Status(_, r)) => r,
        Err(ureq::Error::Transport(t)) => return Err(ExtensionError::Network(t.to_string())),
    };

    let status_code = resp.status();
    let mut resp_headers = BTreeMap::new();
    for name in resp.headers_names() {
        if let Some(val) = resp.header(&name) {
            resp_headers.insert(name, val.to_string());
        }
    }
    let set_cookies: Vec<String> = resp.all("set-cookie").into_iter().map(str::to_string).collect();
    let bytes = read_limited(resp.into_reader(), MAX_HTTP_RESPONSE_BYTES)?;
    let body_text = String::from_utf8_lossy(&bytes).into_owned();
    Ok(HttpResponseData {
        status_code,
        status: status_code,
        ok: (200..300).contains(&status_code),
        body: body_text,
        headers: resp_headers,
        set_cookies,
    })
}

/// Peek a small slice of bytes from `url` without downloading the full remote file.
pub fn fetch_head_bytes(
    url: &str,
    headers: &BTreeMap<String, String>,
    offset: u64,
    length: usize,
) -> Result<Vec<u8>, ExtensionError> {
    let parsed = validate_http_url(url)?;
    if length == 0 {
        return Ok(Vec::new());
    }
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(10))
        .timeout_read(Duration::from_secs(15))
        .build();

    let end = offset.saturating_add(length as u64).saturating_sub(1);
    let mut req = agent
        .get(parsed.as_str())
        .set("Range", &format!("bytes={offset}-{end}"));
    let mut has_ua = false;
    for (k, v) in headers {
        if k.eq_ignore_ascii_case("user-agent") {
            has_ua = true;
        }
        req = req.set(k, v);
    }
    if !has_ua {
        req = req.set("User-Agent", "BitChord-Desktop/1.0");
    }

    let resp = req
        .call()
        .map_err(|err| ExtensionError::Network(err.to_string()))?;
    let status = resp.status();
    if status == 206 {
        return read_limited(resp.into_reader().take(length as u64), length);
    }
    if status == 200 {
        // Server ignored Range header; read only up to offset + length and drop connection early.
        let need = (offset as usize).saturating_add(length);
        let mut reader = resp.into_reader().take(need as u64);
        let mut buf = Vec::with_capacity(need.min(8192));
        let mut chunk = [0u8; 4096];
        while buf.len() < need {
            let n = reader.read(&mut chunk)?;
            if n == 0 {
                break;
            }
            buf.extend_from_slice(&chunk[..n]);
        }
        let start = (offset as usize).min(buf.len());
        let stop = start.saturating_add(length).min(buf.len());
        return Ok(buf[start..stop].to_vec());
    }
    Err(ExtensionError::Network(format!("HTTP {status} reading header bytes")))
}

/// Download a file to disk with bounded size and custom headers.
pub fn download_to_file(
    url: &str,
    dest_path: &Path,
    headers: &BTreeMap<String, String>,
) -> Result<u64, ExtensionError> {
    download_to_file_with_progress(url, dest_path, headers, &mut |_, _| {})
}

/// Download a file to disk with bounded size, custom headers, and periodic progress callbacks
/// reporting `(downloaded_bytes, total_bytes_or_zero)`.
pub fn download_to_file_with_progress<F>(
    url: &str,
    dest_path: &Path,
    headers: &BTreeMap<String, String>,
    on_progress: &mut F,
) -> Result<u64, ExtensionError>
where
    F: FnMut(u64, u64),
{
    let parsed = validate_http_url(url)?;
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(15))
        .timeout_read(Duration::from_secs(60))
        .build();

    let mut req = agent.get(parsed.as_str());
    let mut has_ua = false;
    for (k, v) in headers {
        if k.eq_ignore_ascii_case("user-agent") {
            has_ua = true;
        }
        req = req.set(k, v);
    }
    if !has_ua {
        req = req.set("User-Agent", "BitChord-Desktop/1.0");
    }

    let resp = req
        .call()
        .map_err(|err| ExtensionError::Network(err.to_string()))?;

    let expected_total: u64 = resp
        .header("Content-Range")
        .and_then(|cr| cr.rsplit('/').next())
        .and_then(|s| s.trim().parse::<u64>().ok())
        .or_else(|| {
            resp.header("Content-Length")
                .and_then(|s| s.trim().parse::<u64>().ok())
        })
        .unwrap_or(0);

    if let Some(parent) = dest_path.parent() {
        fs::create_dir_all(parent)?;
    }

    let mut reader = resp.into_reader();
    let mut out = fs::File::create(dest_path)?;
    let mut total: u64 = 0;
    let mut last_reported: u64 = 0;
    let mut buf = [0u8; 16 * 1024];
    if expected_total > 0 {
        on_progress(0, expected_total);
    }
    loop {
        let n = reader.read(&mut buf)?;
        if n == 0 {
            break;
        }
        total += n as u64;
        if total > MAX_DOWNLOAD_FILE_BYTES as u64 {
            drop(out);
            let _ = fs::remove_file(dest_path);
            return Err(ExtensionError::Network(
                "downloaded file exceeded size limit".into(),
            ));
        }
        std::io::Write::write_all(&mut out, &buf[..n])?;
        if total.saturating_sub(last_reported) >= 64 * 1024 {
            last_reported = total;
            on_progress(total, expected_total);
        }
    }
    let final_total = if expected_total > 0 { expected_total.max(total) } else { total };
    if total > 0 {
        on_progress(total, final_total);
    }
    Ok(total)
}

/// Download a sequence of media segments in bounded parallel workers and assemble them into `dest_path`.
pub fn download_segments_to_file(
    segments: &[(String, BTreeMap<String, String>)],
    dest_path: &Path,
    max_parallel: usize,
) -> Result<u64, ExtensionError> {
    download_segments_to_file_with_progress(segments, dest_path, max_parallel, &|_, _| {})
}

/// Download media segments in parallel and emit `(completed_segments, total_segments)` progress.
pub fn download_segments_to_file_with_progress<F>(
    segments: &[(String, BTreeMap<String, String>)],
    dest_path: &Path,
    max_parallel: usize,
    on_progress: &F,
) -> Result<u64, ExtensionError>
where
    F: Fn(u64, u64) + Sync,
{
    use std::io::Write;
    use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};

    if segments.is_empty() {
        return Err(ExtensionError::InvalidArgument(
            "segment list must not be empty".into(),
        ));
    }
    for (url, _) in segments {
        validate_http_url(url)?;
    }

    if let Some(parent) = dest_path.parent() {
        fs::create_dir_all(parent)?;
    }
    let stage_dir = dest_path
        .parent()
        .unwrap_or_else(|| Path::new("."))
        .join(format!(
            ".{}.segs",
            dest_path
                .file_name()
                .and_then(|n| n.to_str())
                .unwrap_or("segments")
        ));
    if stage_dir.exists() {
        let _ = fs::remove_dir_all(&stage_dir);
    }
    fs::create_dir_all(&stage_dir)?;

    let worker_count = max_parallel.clamp(1, 4).min(segments.len());
    let total_segments = segments.len() as u64;
    let next_idx = AtomicUsize::new(0);
    let completed_segments = AtomicUsize::new(0);
    let stop = AtomicBool::new(false);
    let first_err: std::sync::Mutex<Option<String>> = std::sync::Mutex::new(None);
    on_progress(0, total_segments);

    let result = (|| -> Result<u64, ExtensionError> {
        std::thread::scope(|scope| {
            for _ in 0..worker_count {
                scope.spawn(|| {
                    loop {
                        if stop.load(Ordering::Acquire) {
                            break;
                        }
                        let idx = next_idx.fetch_add(1, Ordering::AcqRel);
                        if idx >= segments.len() {
                            break;
                        }
                        let (url, hdrs) = &segments[idx];
                        let seg_path = stage_dir.join(format!("{idx:06}.seg"));
                        let mut attempt_err: Option<String> = None;
                        for attempt in 0..2 {
                            match download_to_file(url, &seg_path, hdrs) {
                                Ok(_) => {
                                    attempt_err = None;
                                    break;
                                }
                                Err(err) => {
                                    attempt_err = Some(err.to_string());
                                    if attempt == 0 {
                                        std::thread::sleep(Duration::from_millis(350));
                                    }
                                }
                            }
                        }
                        if let Some(err) = attempt_err {
                            stop.store(true, Ordering::Release);
                            if let Ok(mut guard) = first_err.lock()
                                && guard.is_none()
                            {
                                *guard = Some(format!("segment {idx}: {err}"));
                            }
                            break;
                        }
                        let done = completed_segments.fetch_add(1, Ordering::AcqRel) + 1;
                        on_progress(done as u64, total_segments);
                    }
                });
            }
        });

        if let Some(err) = first_err.into_inner().ok().flatten() {
            return Err(ExtensionError::Network(err));
        }

        let part_path = dest_path.with_extension("part");
        let _ = fs::remove_file(&part_path);
        let mut out = std::io::BufWriter::new(fs::File::create(&part_path)?);
        let mut total: u64 = 0;
        let mut buf = [0u8; 32 * 1024];
        for idx in 0..segments.len() {
            let seg_path = stage_dir.join(format!("{idx:06}.seg"));
            let mut seg_file = fs::File::open(&seg_path)?;
            loop {
                let n = seg_file.read(&mut buf)?;
                if n == 0 {
                    break;
                }
                total += n as u64;
                if total > MAX_DOWNLOAD_FILE_BYTES as u64 {
                    drop(out);
                    let _ = fs::remove_file(&part_path);
                    return Err(ExtensionError::Network(
                        "assembled segmented file exceeded size limit".into(),
                    ));
                }
                out.write_all(&buf[..n])?;
            }
        }
        out.flush()?;
        drop(out);
        fs::rename(&part_path, dest_path)?;
        Ok(total)
    })();

    let _ = fs::remove_dir_all(&stage_dir);
    result
}

fn fetch_bytes_with_limit(url: &str, max_bytes: usize) -> Result<Vec<u8>, ExtensionError> {
    let valid_url = validate_http_url(url)?;
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(15))
        .timeout_read(Duration::from_secs(30))
        .build();

    let response = agent
        .get(valid_url.as_str())
        .set("User-Agent", "BitChord-Desktop/1.0")
        .call()
        .map_err(|err| ExtensionError::Network(err.to_string()))?;

    read_limited(response.into_reader(), max_bytes)
}
