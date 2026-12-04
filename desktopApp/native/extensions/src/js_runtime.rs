use crate::error::ExtensionError;
use crate::http_client;
use crate::signed_session::{SignedSessionClient, SignedSessionConfig};
use base64::Engine;
use base64::engine::general_purpose::STANDARD;
use hmac::{Hmac, Mac};
use md5::Md5;
use rquickjs::{CaughtError, Context, Ctx, Function, Runtime};
use serde::{Deserialize, Serialize};
use sha1::Sha1;
use sha2::{Digest, Sha256};
use std::collections::BTreeMap;
use std::fs;
use std::path::{Component, Path, PathBuf};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

const JS_MEMORY_LIMIT_BYTES: usize = 64 * 1024 * 1024;
const JS_STACK_SIZE_BYTES: usize = 512 * 1024;
const JS_EXECUTION_TIMEOUT: Duration = Duration::from_secs(120);
const JS_RESOLVE_BUDGET: Duration = Duration::from_secs(60);
const STORAGE_FILE_NAME: &str = ".bitchord-storage.json";

const PRELUDE_JS: &str = r#"
globalThis.__bcExtension = null;
globalThis.gobackend = null;
globalThis.session = {
    signedFetch: function(method, path, body, headers) {
        if (typeof __bc_session_call !== 'function') {
            return { ok: false, error: 'signed session runtime is not available' };
        }
        var rawBody = body === undefined || body === null ? '' : (typeof body === 'string' ? body : JSON.stringify(body));
        return JSON.parse(__bc_session_call('signedFetch', JSON.stringify([String(method || 'GET'), String(path || '/'), rawBody, headers || {}])));
    },
    completeGrant: function(grant) {
        if (typeof __bc_session_call !== 'function') {
            return { success: false, error: 'signed session runtime is not available' };
        }
        return JSON.parse(__bc_session_call('completeGrant', JSON.stringify([String(grant || '')])));
    },
    status: function() {
        if (typeof __bc_session_call !== 'function') {
            return { authenticated: false };
        }
        return JSON.parse(__bc_session_call('status', '[]'));
    },
    clear: function() {
        if (typeof __bc_session_call !== 'function') {
            return { success: false };
        }
        return JSON.parse(__bc_session_call('clear', '[]'));
    }
};

globalThis.registerExtension = function(ext) {
    globalThis.__bcExtension = ext || {};
};

if (typeof globalThis.console === 'undefined') {
    globalThis.console = {
        log: function() { __bc_log('info', Array.prototype.slice.call(arguments).join(' ')); },
        info: function() { __bc_log('info', Array.prototype.slice.call(arguments).join(' ')); },
        warn: function() { __bc_log('warn', Array.prototype.slice.call(arguments).join(' ')); },
        error: function() { __bc_log('error', Array.prototype.slice.call(arguments).join(' ')); },
        debug: function() { __bc_log('debug', Array.prototype.slice.call(arguments).join(' ')); }
    };
}

globalThis.log = {
    info: function() { __bc_log('info', Array.prototype.slice.call(arguments).join(' ')); },
    warn: function() { __bc_log('warn', Array.prototype.slice.call(arguments).join(' ')); },
    error: function() { __bc_log('error', Array.prototype.slice.call(arguments).join(' ')); },
    debug: function() { __bc_log('debug', Array.prototype.slice.call(arguments).join(' ')); }
};

globalThis.storage = {
    get: function(key, fallback) {
        var val = __bc_storage_get(String(key || ''));
        return (val === null || val === undefined) ? fallback : val;
    },
    set: function(key, val) {
        var encoded = (val === undefined || val === null)
            ? ''
            : (typeof val === 'string' ? val : JSON.stringify(val));
        return __bc_storage_set(String(key || ''), encoded);
    },
    remove: function(key) { return __bc_storage_remove(String(key || '')); },
    clear: function() { return __bc_storage_clear(); }
};

globalThis.http = {
    get: function(url, headers) {
        return JSON.parse(__bc_http_request('GET', String(url || ''), '', JSON.stringify(headers || {})));
    },
    head: function(url, headers) {
        return JSON.parse(__bc_http_request('HEAD', String(url || ''), '', JSON.stringify(headers || {})));
    },
    post: function(url, body, headers) {
        var payload = body === undefined || body === null ? '' : (typeof body === 'string' ? body : JSON.stringify(body));
        return JSON.parse(__bc_http_request('POST', String(url || ''), payload, JSON.stringify(headers || {})));
    },
    put: function(url, body, headers) {
        var payload = body === undefined || body === null ? '' : (typeof body === 'string' ? body : JSON.stringify(body));
        return JSON.parse(__bc_http_request('PUT', String(url || ''), payload, JSON.stringify(headers || {})));
    },
    delete: function(url, headers) {
        return JSON.parse(__bc_http_request('DELETE', String(url || ''), '', JSON.stringify(headers || {})));
    },
    patch: function(url, body, headers) {
        var payload = body === undefined || body === null ? '' : (typeof body === 'string' ? body : JSON.stringify(body));
        return JSON.parse(__bc_http_request('PATCH', String(url || ''), payload, JSON.stringify(headers || {})));
    },
    clearCookies: function() { return true; },
    request: function(methodOrOptions, url, body, headers) {
        if (methodOrOptions && typeof methodOrOptions === 'object') {
            var opts = methodOrOptions;
            var payload = opts.body === undefined || opts.body === null ? '' : (typeof opts.body === 'string' ? opts.body : JSON.stringify(opts.body));
            return JSON.parse(__bc_http_request(String(opts.method || 'GET'), String(opts.url || ''), payload, JSON.stringify(opts.headers || {})));
        }
        var rawBody = body === undefined || body === null ? '' : (typeof body === 'string' ? body : JSON.stringify(body));
        return JSON.parse(__bc_http_request(String(methodOrOptions || 'GET'), String(url || ''), rawBody, JSON.stringify(headers || {})));
    }
};

globalThis.fetch = function(url, opts) {
    opts = opts || {};
    var method = String(opts.method || 'GET').toUpperCase();
    var body = opts.body === undefined || opts.body === null ? '' : (typeof opts.body === 'string' ? opts.body : JSON.stringify(opts.body));
    var resp = JSON.parse(__bc_http_request(method, String(url || ''), body, JSON.stringify(opts.headers || {})));
    var ok = !resp.error && resp.statusCode >= 200 && resp.statusCode < 300;
    return {
        ok: ok,
        status: resp.statusCode || 0,
        statusText: resp.error || '',
        headers: resp.headers || {},
        error: resp.error,
        text: function() { return String(resp.body || ''); },
        json: function() { return JSON.parse(String(resp.body || 'null')); }
    };
};

globalThis.file = {
    download: function(url, outputPath, options) {
        var headers = (options && options.headers) ? options.headers : {};
        return JSON.parse(__bc_file_download(String(url || ''), String(outputPath || ''), JSON.stringify(headers)));
    },
    downloadSegments: function(urls, outputPath, options) {
        options = options || {};
        var defaultHeaders = options.headers || {};
        var items = Array.isArray(urls) ? urls : [];
        var segments = [];
        for (var i = 0; i < items.length; i++) {
            var entry = items[i];
            if (entry && typeof entry === 'object') {
                segments.push({
                    url: String(entry.url || ''),
                    headers: entry.headers || defaultHeaders
                });
            } else {
                segments.push({
                    url: String(entry || ''),
                    headers: defaultHeaders
                });
            }
        }
        var maxParallel = Number(options.maxParallel || 4);
        var res = JSON.parse(__bc_file_download_segments(
            JSON.stringify(segments),
            String(outputPath || ''),
            isFinite(maxParallel) ? maxParallel : 4
        ));
        if (res && res.success && typeof options.onProgress === 'function') {
            try {
                var totalBytes = Number(res.bytes || 0);
                var count = Number(res.segments || segments.length || 0);
                options.onProgress(totalBytes, totalBytes, count, count);
            } catch (_) {}
        }
        return res;
    },
    delete: function(path) { return __bc_file_delete(String(path || '')); },
    exists: function(path) { return __bc_file_exists(String(path || '')); },
    readText: function(path) { return __bc_file_read_text(String(path || '')); },
    writeText: function(path, content) { return __bc_file_write_text(String(path || ''), String(content || '')); }
};

globalThis.utils = {
    sha256: function(v) { return __bc_utils_hash('sha256', String(v || '')); },
    sha1: function(v) { return __bc_utils_hash('sha1', String(v || '')); },
    md5: function(v) { return __bc_utils_hash('md5', String(v || '')); },
    hmacSha256: function(k, v) { return __bc_utils_hmac_sha256(String(k || ''), String(v || '')); },
    hmacSHA256: function(msg, k) { return __bc_utils_hmac_sha256(String(k || ''), String(msg || '')); },
    base64Encode: function(v) { return __bc_utils_b64_encode(String(v || '')); },
    base64Decode: function(v) { return __bc_utils_b64_decode(String(v || '')); },
    sleep: function(ms) { return __bc_utils_sleep(Number(ms || 0)); },
    appVersion: function() { return '1.0.0'; },
    appUserAgent: function() { return 'BitChord-Desktop/1.0'; },
    randomUserAgent: function() { return 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36'; },
    isDownloadCancelled: function() { return false; },
    isRequestCancelled: function() { return false; },
    getResolutionRemainingMs: function() { return __bc_utils_remaining_ms(); },
    parseJSON: function(v) { try { return JSON.parse(String(v)); } catch (_) { return undefined; } },
    stringifyJSON: function(v) { try { return JSON.stringify(v); } catch (_) { return ''; } }
};

globalThis.matching = {
    normalizeString: function(v) {
        return String(v || '').toLowerCase().replace(/[^\w\s]+/g, ' ').replace(/\s+/g, ' ').trim();
    },
    compareDuration: function(a, b, toleranceMs) {
        var tol = toleranceMs === undefined ? 3000 : Number(toleranceMs);
        var da = Number(a || 0);
        var db = Number(b || 0);
        if (da <= 0 || db <= 0) return true;
        return Math.abs(da - db) <= tol;
    },
    compareStrings: function(a, b) {
        var na = globalThis.matching.normalizeString(a);
        var nb = globalThis.matching.normalizeString(b);
        if (!na || !nb) return 0;
        if (na === nb) return 1.0;
        if (na.indexOf(nb) >= 0 || nb.indexOf(na) >= 0) return 0.85;
        return 0.0;
    }
};

if (typeof globalThis.btoa === 'undefined') {
    globalThis.btoa = function(v) { return __bc_utils_b64_encode(String(v || '')); };
}
if (typeof globalThis.atob === 'undefined') {
    globalThis.atob = function(v) { return __bc_utils_b64_decode(String(v || '')); };
}

if (typeof globalThis.URLSearchParams === 'undefined') {
    globalThis.URLSearchParams = function(init) {
        var entries = [];
        if (typeof init === 'string') {
            var q = init.replace(/^\?/, '');
            if (q) {
                var pairs = q.split('&');
                for (var i = 0; i < pairs.length; i++) {
                    if (!pairs[i]) continue;
                    var eq = pairs[i].indexOf('=');
                    var k = decodeURIComponent((eq >= 0 ? pairs[i].slice(0, eq) : pairs[i]).replace(/\+/g, ' '));
                    var v = eq >= 0 ? decodeURIComponent(pairs[i].slice(eq + 1).replace(/\+/g, ' ')) : '';
                    entries.push([k, v]);
                }
            }
        } else if (init && typeof init === 'object') {
            var keys = Object.keys(init);
            for (var j = 0; j < keys.length; j++) {
                entries.push([keys[j], String(init[keys[j]] === undefined ? '' : init[keys[j]])]);
            }
        }
        this.get = function(k) {
            k = String(k);
            for (var i = 0; i < entries.length; i++) { if (entries[i][0] === k) return entries[i][1]; }
            return null;
        };
        this.getAll = function(k) {
            k = String(k);
            var out = [];
            for (var i = 0; i < entries.length; i++) { if (entries[i][0] === k) out.push(entries[i][1]); }
            return out;
        };
        this.has = function(k) { return this.get(k) !== null; };
        this.set = function(k, v) {
            k = String(k); v = String(v);
            entries = entries.filter(function(p) { return p[0] !== k; });
            entries.push([k, v]);
        };
        this.append = function(k, v) { entries.push([String(k), String(v)]); };
        this.delete = function(k) {
            k = String(k);
            entries = entries.filter(function(p) { return p[0] !== k; });
        };
        this.toString = function() {
            return entries.map(function(p) {
                return encodeURIComponent(p[0]) + '=' + encodeURIComponent(p[1]);
            }).join('&');
        };
    };
}

if (typeof globalThis.URL === 'undefined') {
    globalThis.URL = function(raw, base) {
        var parsed = JSON.parse(__bc_url_parse(String(raw || ''), base ? String(base) : ''));
        if (parsed.error) throw new TypeError(parsed.error);
        this.href = parsed.href;
        this.protocol = parsed.protocol;
        this.host = parsed.host;
        this.hostname = parsed.hostname;
        this.port = parsed.port;
        this.pathname = parsed.pathname;
        this.search = parsed.search;
        this.hash = parsed.hash;
        this.origin = parsed.origin;
        this.searchParams = new globalThis.URLSearchParams(parsed.search || '');
        this.toString = function() { return this.href; };
        this.toJSON = function() { return this.href; };
    };
}

if (typeof globalThis.TextEncoder === 'undefined') {
    globalThis.TextEncoder = function() {
        this.encoding = 'utf-8';
        this.encode = function(str) {
            var s = unescape(encodeURIComponent(String(str || '')));
            var arr = new Uint8Array(s.length);
            for (var i = 0; i < s.length; i++) arr[i] = s.charCodeAt(i);
            return arr;
        };
    };
}

if (typeof globalThis.TextDecoder === 'undefined') {
    globalThis.TextDecoder = function(encoding) {
        this.encoding = encoding ? String(encoding) : 'utf-8';
        this.decode = function(arr) {
            if (!arr) return '';
            if (typeof arr === 'string') return arr;
            var s = '';
            for (var i = 0; i < arr.length; i++) s += String.fromCharCode(arr[i] & 0xff);
            try { return decodeURIComponent(escape(s)); } catch (_) { return s; }
        };
    };
}

if (typeof globalThis.setTimeout === 'undefined') {
    globalThis.setTimeout = function(fn) { if (typeof fn === 'function') fn(); return 0; };
    globalThis.clearTimeout = function() {};
}
"#;

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsTrackResult {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub artists: String,
    #[serde(default)]
    pub album_name: String,
    #[serde(default)]
    pub album_artist: String,
    #[serde(default)]
    pub duration_ms: u64,
    #[serde(default)]
    pub cover_url: String,
    #[serde(default)]
    pub isrc: String,
    #[serde(default)]
    pub item_type: String,
    #[serde(default)]
    pub quality_label: String,
    #[serde(default)]
    pub max_bit_depth: u32,
    #[serde(default)]
    pub max_sampling_rate: f64,
    #[serde(default)]
    pub hires: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsResolveRequest {
    #[serde(default)]
    pub isrc: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub artists: String,
    #[serde(default)]
    pub duration_ms: u64,
    #[serde(default)]
    pub album_name: String,
    #[serde(default)]
    pub album_artist: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct JsResolvedAudio {
    pub mode: String,
    pub track_id: String,
    #[serde(default)]
    pub stream_url: String,
    #[serde(default)]
    pub headers: BTreeMap<String, String>,
    #[serde(default)]
    pub file_path: String,
    #[serde(default)]
    pub verification_url: String,
    #[serde(default)]
    pub bit_depth: u32,
    #[serde(default)]
    pub sample_rate: u32,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub artist: String,
    #[serde(default)]
    pub album: String,
    #[serde(default)]
    pub duration_ms: u64,
    #[serde(default)]
    pub output_extension: String,
    #[serde(default)]
    pub audio_codec: String,
}

#[derive(Debug, Clone)]
struct CapturedDownload {
    url: String,
    headers: BTreeMap<String, String>,
}

pub fn load_manifest_and_code(ext_dir: &Path) -> Result<(serde_json::Value, String), ExtensionError> {
    let manifest_path = ext_dir.join("manifest.json");
    let code_path = ext_dir.join("index.js");
    if !manifest_path.is_file() {
        return Err(ExtensionError::InvalidManifest(format!(
            "missing manifest.json in {}",
            ext_dir.display()
        )));
    }
    if !code_path.is_file() {
        return Err(ExtensionError::InvalidArchive(format!(
            "missing index.js in {}",
            ext_dir.display()
        )));
    }
    let manifest: serde_json::Value = serde_json::from_slice(&fs::read(&manifest_path)?)
        .map_err(|err| ExtensionError::InvalidManifest(err.to_string()))?;
    let code = fs::read_to_string(&code_path)?;
    Ok((manifest, code))
}

fn build_allowed_hosts(manifest: &serde_json::Value, settings: &serde_json::Value) -> Vec<String> {
    let mut hosts = Vec::new();
    if let Some(list) = manifest
        .get("permissions")
        .and_then(|p| p.get("network"))
        .and_then(|n| n.as_array())
    {
        for item in list {
            if let Some(h) = item.as_str().map(str::trim).filter(|s| !s.is_empty()) {
                hosts.push(h.to_ascii_lowercase());
            }
        }
    }
    if let Some(custom) = settings.get("customEndpoint").and_then(|v| v.as_str())
        && let Ok(parsed) = url::Url::parse(custom.trim())
        && let Some(host) = parsed.host_str()
    {
        hosts.push(host.to_ascii_lowercase());
    }
    hosts
}

fn host_allowed(target_url: &str, allowed_hosts: &[String]) -> Result<(), String> {
    let parsed = http_client::validate_http_url(target_url).map_err(|e| e.to_string())?;
    let host = parsed
        .host_str()
        .ok_or_else(|| "URL missing host".to_string())?
        .to_ascii_lowercase();
    for rule in allowed_hosts {
        if rule == "*" {
            return Ok(());
        }
        if let Some(suffix) = rule.strip_prefix("*.") {
            if host == suffix || host.ends_with(&format!(".{suffix}")) {
                return Ok(());
            }
        } else if host == *rule {
            return Ok(());
        }
    }
    Err(format!(
        "network request to host '{host}' is not permitted by extension manifest"
    ))
}

fn confine_work_path(work_dir: &Path, raw_path: &str) -> Result<PathBuf, String> {
    fs::create_dir_all(work_dir).map_err(|e| e.to_string())?;
    let candidate = Path::new(raw_path.trim());
    let file_name = candidate
        .file_name()
        .and_then(|n| n.to_str())
        .filter(|n| !n.is_empty())
        .unwrap_or("audio.flac");
    for comp in candidate.components() {
        if matches!(comp, Component::ParentDir) {
            return Err("path traversal is not allowed".into());
        }
    }
    if candidate.is_absolute() && candidate.starts_with(work_dir) {
        return Ok(candidate.to_path_buf());
    }
    Ok(work_dir.join(file_name))
}

fn load_storage(path: &Path) -> BTreeMap<String, String> {
    fs::read(path)
        .ok()
        .and_then(|b| serde_json::from_slice(&b).ok())
        .unwrap_or_default()
}

fn save_storage(path: &Path, map: &BTreeMap<String, String>) -> Result<(), String> {
    let bytes = serde_json::to_vec_pretty(map).map_err(|e| e.to_string())?;
    fs::write(path, bytes).map_err(|e| e.to_string())
}

fn parse_headers_json(raw: &str) -> BTreeMap<String, String> {
    serde_json::from_str::<BTreeMap<String, serde_json::Value>>(raw)
        .unwrap_or_default()
        .into_iter()
        .filter_map(|(k, v)| match v {
            serde_json::Value::String(s) => Some((k, s)),
            serde_json::Value::Number(n) => Some((k, n.to_string())),
            serde_json::Value::Bool(b) => Some((k, b.to_string())),
            _ => None,
        })
        .collect()
}

fn merge_manifest_settings(
    manifest: &serde_json::Value,
    user_settings: &serde_json::Value,
) -> serde_json::Value {
    let mut map = user_settings
        .as_object()
        .cloned()
        .unwrap_or_default();
    if let Some(items) = manifest.get("settings").and_then(|v| v.as_array()) {
        for item in items {
            let Some(key) = item.get("key").and_then(|v| v.as_str()).map(str::trim).filter(|s| !s.is_empty()) else {
                continue;
            };
            let existing_non_empty = map
                .get(key)
                .map(|v| match v {
                    serde_json::Value::Null => false,
                    serde_json::Value::String(s) => !s.trim().is_empty(),
                    _ => true,
                })
                .unwrap_or(false);
            if !existing_non_empty
                && let Some(default_val) = item.get("default")
                && !default_val.is_null()
            {
                map.insert(key.to_string(), default_val.clone());
            }
        }
    }
    serde_json::Value::Object(map)
}

fn run_in_vm<T>(
    ext_dir: &Path,
    settings_json: &str,
    work_dir: &Path,
    prefer_stream: bool,
    f: impl for<'js> FnOnce(&Ctx<'js>, &Arc<Mutex<Option<CapturedDownload>>>, Option<&SignedSessionClient>, &Arc<Mutex<Vec<(String, String)>>>) -> Result<T, ExtensionError>,
) -> Result<T, ExtensionError> {
    let (manifest, code) = load_manifest_and_code(ext_dir)?;
    let user_settings: serde_json::Value = if settings_json.trim().is_empty() {
        serde_json::json!({})
    } else {
        serde_json::from_str(settings_json)
            .map_err(|err| ExtensionError::InvalidArgument(format!("invalid settings JSON: {err}")))?
    };
    let settings = merge_manifest_settings(&manifest, &user_settings);
    let logs: Arc<Mutex<Vec<(String, String)>>> = Arc::new(Mutex::new(Vec::new()));

    let callback_override = settings.get("__callbackUrl").and_then(|v| v.as_str());
    let session_client = match SignedSessionConfig::from_manifest(&manifest, callback_override) {
        Some(cfg) => Some(SignedSessionClient::new(ext_dir, cfg)?),
        None => None,
    };

    let allowed_hosts = Arc::new(build_allowed_hosts(&manifest, &settings));
    let storage_path = Arc::new(ext_dir.join(STORAGE_FILE_NAME));
    let storage_state = Arc::new(Mutex::new(load_storage(&storage_path)));
    let captured: Arc<Mutex<Option<CapturedDownload>>> = Arc::new(Mutex::new(None));
    let work_dir = work_dir.to_path_buf();

    let runtime = Runtime::new().map_err(|e| ExtensionError::Script(e.to_string()))?;
    runtime.set_memory_limit(JS_MEMORY_LIMIT_BYTES);
    runtime.set_max_stack_size(JS_STACK_SIZE_BYTES);
    let started = Instant::now();
    runtime.set_interrupt_handler(Some(Box::new(move || {
        started.elapsed() > JS_EXECUTION_TIMEOUT
    })));

    let context = Context::full(&runtime).map_err(|e| ExtensionError::Script(e.to_string()))?;
    context.with(|ctx| {
        let globals = ctx.globals();

        let http_hosts = Arc::clone(&allowed_hosts);
        globals
            .set(
                "__bc_http_request",
                Function::new(
                    ctx.clone(),
                    move |method: String, url: String, body: String, headers_json: String| {
                        if let Err(reason) = host_allowed(&url, &http_hosts) {
                            return serde_json::json!({"statusCode": 0, "body": "", "headers": {}, "error": reason}).to_string();
                        }
                        let headers = parse_headers_json(&headers_json);
                        let opt_body = if body.is_empty() { None } else { Some(body.as_str()) };
                        match http_client::execute_http(&method, &url, opt_body, &headers) {
                            Ok(resp) => serde_json::to_string(&resp)
                                .unwrap_or_else(|e| serde_json::json!({"statusCode": 0, "body": "", "headers": {}, "error": e.to_string()}).to_string()),
                            Err(err) => serde_json::json!({"statusCode": 0, "body": "", "headers": {}, "error": err.to_string()}).to_string(),
                        }
                    },
                )
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let s_get = Arc::clone(&storage_state);
        globals
            .set(
                "__bc_storage_get",
                Function::new(ctx.clone(), move |key: String| -> Option<String> {
                    s_get.lock().ok().and_then(|m| m.get(&key).cloned())
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let s_set = Arc::clone(&storage_state);
        let sp_set = Arc::clone(&storage_path);
        globals
            .set(
                "__bc_storage_set",
                Function::new(ctx.clone(), move |key: String, val: String| -> bool {
                    if let Ok(mut m) = s_set.lock() {
                        m.insert(key, val);
                        return save_storage(&sp_set, &m).is_ok();
                    }
                    false
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let s_rem = Arc::clone(&storage_state);
        let sp_rem = Arc::clone(&storage_path);
        globals
            .set(
                "__bc_storage_remove",
                Function::new(ctx.clone(), move |key: String| -> bool {
                    if let Ok(mut m) = s_rem.lock() {
                        m.remove(&key);
                        return save_storage(&sp_rem, &m).is_ok();
                    }
                    false
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let s_clr = Arc::clone(&storage_state);
        let sp_clr = Arc::clone(&storage_path);
        globals
            .set(
                "__bc_storage_clear",
                Function::new(ctx.clone(), move || -> bool {
                    if let Ok(mut m) = s_clr.lock() {
                        m.clear();
                        return save_storage(&sp_clr, &m).is_ok();
                    }
                    false
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let dl_hosts = Arc::clone(&allowed_hosts);
        let dl_work = work_dir.clone();
        let dl_cap = Arc::clone(&captured);
        globals
            .set(
                "__bc_file_download",
                Function::new(
                    ctx.clone(),
                    move |url: String, output_path: String, headers_json: String| {
                        if let Err(reason) = host_allowed(&url, &dl_hosts) {
                            return serde_json::json!({"success": false, "error": reason}).to_string();
                        }
                        let headers = parse_headers_json(&headers_json);
                        let target = match confine_work_path(&dl_work, &output_path) {
                            Ok(p) => p,
                            Err(err) => return serde_json::json!({"success": false, "error": err}).to_string(),
                        };
                        if prefer_stream {
                            if let Ok(mut guard) = dl_cap.lock() {
                                *guard = Some(CapturedDownload {
                                    url: url.clone(),
                                    headers,
                                });
                            }
                            return serde_json::json!({
                                "success": true,
                                "path": target.to_string_lossy()
                            })
                            .to_string();
                        }
                        match http_client::download_to_file(&url, &target, &headers) {
                            Ok(bytes) => serde_json::json!({
                                "success": true,
                                "path": target.to_string_lossy(),
                                "bytes": bytes
                            })
                            .to_string(),
                            Err(err) => serde_json::json!({
                                "success": false,
                                "error": err.to_string()
                            })
                            .to_string(),
                        }
                    },
                )
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let dl_seg_hosts = Arc::clone(&allowed_hosts);
        let dl_seg_work = work_dir.clone();
        globals
            .set(
                "__bc_file_download_segments",
                Function::new(
                    ctx.clone(),
                    move |segments_json: String, output_path: String, max_parallel: f64| {
                        #[derive(Deserialize)]
                        struct SegmentSpec {
                            url: String,
                            #[serde(default)]
                            headers: BTreeMap<String, String>,
                        }

                        let specs: Vec<SegmentSpec> = match serde_json::from_str(&segments_json) {
                            Ok(v) => v,
                            Err(err) => {
                                return serde_json::json!({"success": false, "error": format!("invalid segments JSON: {err}")}).to_string();
                            }
                        };
                        if specs.is_empty() {
                            return serde_json::json!({"success": false, "error": "segment list must not be empty"}).to_string();
                        }
                        let mut segments = Vec::with_capacity(specs.len());
                        for spec in specs {
                            if let Err(reason) = host_allowed(&spec.url, &dl_seg_hosts) {
                                return serde_json::json!({"success": false, "error": reason}).to_string();
                            }
                            segments.push((spec.url, spec.headers));
                        }
                        let target = match confine_work_path(&dl_seg_work, &output_path) {
                            Ok(p) => p,
                            Err(err) => return serde_json::json!({"success": false, "error": err}).to_string(),
                        };
                        let seg_count = segments.len();
                        let workers = if max_parallel.is_finite() && max_parallel >= 1.0 {
                            max_parallel.round() as usize
                        } else {
                            4
                        };
                        match http_client::download_segments_to_file(&segments, &target, workers) {
                            Ok(bytes) => serde_json::json!({
                                "success": true,
                                "path": target.to_string_lossy(),
                                "bytes": bytes,
                                "segments": seg_count
                            })
                            .to_string(),
                            Err(err) => serde_json::json!({
                                "success": false,
                                "error": err.to_string()
                            })
                            .to_string(),
                        }
                    },
                )
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let del_work = work_dir.clone();
        globals
            .set(
                "__bc_file_delete",
                Function::new(ctx.clone(), move |path: String| -> bool {
                    confine_work_path(&del_work, &path)
                        .ok()
                        .filter(|p| p.is_file())
                        .and_then(|p| fs::remove_file(p).ok())
                        .is_some()
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let ex_work = work_dir.clone();
        globals
            .set(
                "__bc_file_exists",
                Function::new(ctx.clone(), move |path: String| -> bool {
                    confine_work_path(&ex_work, &path)
                        .map(|p| p.exists())
                        .unwrap_or(false)
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let rd_work = work_dir.clone();
        globals
            .set(
                "__bc_file_read_text",
                Function::new(ctx.clone(), move |path: String| -> String {
                    confine_work_path(&rd_work, &path)
                        .ok()
                        .and_then(|p| fs::read_to_string(p).ok())
                        .unwrap_or_default()
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let wr_work = work_dir.clone();
        globals
            .set(
                "__bc_file_write_text",
                Function::new(ctx.clone(), move |path: String, content: String| -> bool {
                    confine_work_path(&wr_work, &path)
                        .and_then(|p| {
                            if let Some(parent) = p.parent() {
                                fs::create_dir_all(parent).map_err(|e| e.to_string())?;
                            }
                            fs::write(p, content).map_err(|e| e.to_string())
                        })
                        .is_ok()
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        globals
            .set(
                "__bc_utils_hash",
                Function::new(ctx.clone(), |algo: String, input: String| -> String {
                    match algo.as_str() {
                        "sha256" => hex::encode(Sha256::digest(input.as_bytes())),
                        "sha1" => hex::encode(Sha1::digest(input.as_bytes())),
                        "md5" => hex::encode(Md5::digest(input.as_bytes())),
                        _ => String::new(),
                    }
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        globals
            .set(
                "__bc_utils_hmac_sha256",
                Function::new(ctx.clone(), |key: String, data: String| -> String {
                    type HmacSha256 = Hmac<Sha256>;
                    let mut mac = match HmacSha256::new_from_slice(key.as_bytes()) {
                        Ok(m) => m,
                        Err(_) => return String::new(),
                    };
                    mac.update(data.as_bytes());
                    hex::encode(mac.finalize().into_bytes())
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        globals
            .set(
                "__bc_utils_b64_encode",
                Function::new(ctx.clone(), |input: String| -> String {
                    STANDARD.encode(input.as_bytes())
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        globals
            .set(
                "__bc_utils_b64_decode",
                Function::new(ctx.clone(), |input: String| -> String {
                    STANDARD
                        .decode(input.trim())
                        .ok()
                        .map(|bytes| String::from_utf8_lossy(&bytes).into_owned())
                        .unwrap_or_default()
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let started_for_budget = started;
        globals
            .set(
                "__bc_utils_remaining_ms",
                Function::new(ctx.clone(), move || -> i64 {
                    let rem = JS_RESOLVE_BUDGET.saturating_sub(started_for_budget.elapsed());
                    rem.as_millis().min(i64::MAX as u128) as i64
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        globals
            .set(
                "__bc_utils_sleep",
                Function::new(ctx.clone(), |ms: f64| -> bool {
                    let clamped = ms.clamp(0.0, 5_000.0) as u64;
                    if clamped > 0 {
                        std::thread::sleep(Duration::from_millis(clamped));
                    }
                    true
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let log_sink = Arc::clone(&logs);
        globals
            .set(
                "__bc_log",
                Function::new(ctx.clone(), move |level: String, msg: String| -> () {
                    let norm = level.trim().to_ascii_lowercase();
                    if let Ok(mut buf) = log_sink.lock() {
                        if buf.len() >= 30 {
                            buf.remove(0);
                        }
                        buf.push((norm, msg));
                    }
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        globals
            .set(
                "__bc_url_parse",
                Function::new(ctx.clone(), |raw: String, base: String| -> String {
                    let parsed = if base.trim().is_empty() {
                        url::Url::parse(&raw)
                    } else {
                        url::Url::parse(&base).and_then(|b| b.join(&raw))
                    };
                    match parsed {
                        Ok(u) => {
                            let mut params = BTreeMap::new();
                            for (k, v) in u.query_pairs() {
                                params.insert(k.into_owned(), v.into_owned());
                            }
                            let port = u.port().map(|p| p.to_string()).unwrap_or_default();
                            let origin = u.origin().ascii_serialization();
                            serde_json::json!({
                                "href": u.as_str(),
                                "protocol": format!("{}:", u.scheme()),
                                "host": u.host_str().map(|h| if port.is_empty() { h.to_string() } else { format!("{h}:{port}") }).unwrap_or_default(),
                                "hostname": u.host_str().unwrap_or(""),
                                "port": port,
                                "pathname": u.path(),
                                "search": u.query().map(|q| format!("?{q}")).unwrap_or_default(),
                                "hash": u.fragment().map(|f| format!("#{f}")).unwrap_or_default(),
                                "origin": origin,
                                "params": params
                            })
                            .to_string()
                        }
                        Err(err) => serde_json::json!({"error": err.to_string()}).to_string(),
                    }
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        if let Some(sc) = session_client.clone() {
            globals
                .set(
                    "__bc_session_call",
                    Function::new(ctx.clone(), move |method: String, args_json: String| -> String {
                        let args: Vec<serde_json::Value> =
                            serde_json::from_str(&args_json).unwrap_or_default();
                        let arg_str = |idx: usize| args.get(idx).and_then(|v| v.as_str()).unwrap_or("");
                        let out = match method.as_str() {
                            "status" => sc.status(),
                            "clear" => sc.clear().map(|()| serde_json::json!({"success": true})),
                            "completeGrant" => sc.complete_grant(arg_str(0)),
                            "signedFetch" => {
                                let hdrs: BTreeMap<String, String> = args
                                    .get(3)
                                    .cloned()
                                    .and_then(|v| serde_json::from_value(v).ok())
                                    .unwrap_or_default();
                                sc.signed_fetch(arg_str(0), arg_str(1), arg_str(2), &hdrs)
                            }
                            _ => Err(ExtensionError::InvalidArgument(format!(
                                "unknown signed session method: {method}"
                            ))),
                        };
                        match out {
                            Ok(val) => val.to_string(),
                            Err(err) => serde_json::json!({
                                "ok": false,
                                "success": false,
                                "error": err.to_string()
                            })
                            .to_string(),
                        }
                    })
                    .map_err(|e| ExtensionError::Script(e.to_string()))?,
                )
                .map_err(|e| ExtensionError::Script(e.to_string()))?;
        }

        ctx.eval::<(), _>(PRELUDE_JS)
            .map_err(|e| format_js_error(&ctx, "prelude error", e))?;
        ctx.eval::<(), _>(code.as_str())
            .map_err(|e| format_js_error(&ctx, "extension eval error", e))?;

        let init_script = format!(
            r#"
            if (!globalThis.__bcExtension || typeof globalThis.__bcExtension !== 'object') {{
                throw new Error('extension did not call registerExtension()');
            }}
            if (typeof globalThis.__bcExtension.initialize === 'function') {{
                globalThis.__bcExtension.initialize({});
            }}
            "#,
            serde_json::to_string(&settings).unwrap_or_else(|_| "{}".into())
        );
        ctx.eval::<(), _>(init_script.as_str())
            .map_err(|e| format_js_error(&ctx, "initialize error", e))?;

        f(&ctx, &captured, session_client.as_ref(), &logs)
    })
}

fn format_js_error(ctx: &Ctx<'_>, prefix: &str, err: rquickjs::Error) -> ExtensionError {
    let detail = match CaughtError::from_error(ctx, err) {
        CaughtError::Exception(exc) => {
            let msg = exc.message().unwrap_or_default();
            let stack = exc.stack().unwrap_or_default();
            match (msg.trim().is_empty(), stack.trim().is_empty()) {
                (false, false) => format!("{msg} | {}", stack.lines().next().unwrap_or("")),
                (false, true) => msg,
                _ => exc.to_string(),
            }
        }
        CaughtError::Value(val) => format!("{val:?}"),
        CaughtError::Error(other) => other.to_string(),
    };
    if prefix.is_empty() {
        ExtensionError::Script(detail)
    } else {
        ExtensionError::Script(format!("{prefix}: {detail}"))
    }
}

fn eval_json(ctx: &Ctx<'_>, script: &str) -> Result<serde_json::Value, ExtensionError> {
    let json_text: String = ctx
        .eval(script)
        .map_err(|e| format_js_error(ctx, "", e))?;
    serde_json::from_str(&json_text)
        .map_err(|e| ExtensionError::Script(format!("invalid JS JSON output: {e}")))
}

fn json_str_flexible(val: Option<&serde_json::Value>) -> String {
    match val {
        Some(serde_json::Value::String(s)) => s.trim().to_string(),
        Some(serde_json::Value::Number(n)) => n.to_string(),
        _ => String::new(),
    }
}

fn json_u64_flexible(val: Option<&serde_json::Value>) -> u64 {
    match val {
        Some(serde_json::Value::Number(n)) => {
            n.as_u64().or_else(|| n.as_f64().map(|f| f.max(0.0).round() as u64)).unwrap_or(0)
        }
        Some(serde_json::Value::String(s)) => {
            s.trim().parse::<f64>().ok().map(|f| f.max(0.0).round() as u64).unwrap_or(0)
        }
        _ => 0,
    }
}

fn json_f64_flexible(val: Option<&serde_json::Value>) -> f64 {
    match val {
        Some(serde_json::Value::Number(n)) => n.as_f64().unwrap_or(0.0),
        Some(serde_json::Value::String(s)) => s.trim().parse::<f64>().unwrap_or(0.0),
        _ => 0.0,
    }
}

fn json_artists_flexible(val: Option<&serde_json::Value>) -> String {
    match val {
        Some(serde_json::Value::String(s)) => s.trim().to_string(),
        Some(serde_json::Value::Array(arr)) => arr
            .iter()
            .filter_map(|item| match item {
                serde_json::Value::String(s) => Some(s.trim().to_string()),
                serde_json::Value::Object(obj) => obj.get("name").and_then(|v| v.as_str()).map(|s| s.trim().to_string()),
                _ => None,
            })
            .filter(|s| !s.is_empty())
            .collect::<Vec<_>>()
            .join(", "),
        _ => String::new(),
    }
}

fn parse_track_results(val: &serde_json::Value) -> Result<Vec<JsTrackResult>, ExtensionError> {
    let arr = val.as_array().ok_or_else(|| {
        ExtensionError::Script("extension search did not return an array".into())
    })?;
    let mut tracks = Vec::with_capacity(arr.len());
    for item in arr {
        let Some(obj) = item.as_object() else {
            continue;
        };
        let id = json_str_flexible(obj.get("id"));
        let name = json_str_flexible(obj.get("name"));
        if id.is_empty() || name.is_empty() {
            continue;
        }
        tracks.push(JsTrackResult {
            id,
            name,
            artists: json_artists_flexible(obj.get("artists")),
            album_name: json_str_flexible(obj.get("album_name")),
            album_artist: json_str_flexible(obj.get("album_artist")),
            duration_ms: json_u64_flexible(obj.get("duration_ms")),
            cover_url: json_str_flexible(obj.get("cover_url").or_else(|| obj.get("images"))),
            isrc: json_str_flexible(obj.get("isrc")),
            item_type: json_str_flexible(obj.get("item_type")),
            quality_label: json_str_flexible(obj.get("quality_label").or_else(|| obj.get("audio_quality"))),
            max_bit_depth: json_u64_flexible(obj.get("max_bit_depth")) as u32,
            max_sampling_rate: json_f64_flexible(obj.get("max_sampling_rate")),
            hires: obj.get("hires").and_then(|v| v.as_bool()).unwrap_or(false),
        });
    }
    Ok(tracks)
}

/// Execute `customSearch` or `searchTracks` on an installed extension.
pub fn search_tracks(
    ext_dir: &Path,
    settings_json: &str,
    query: &str,
    filter: &str,
    limit: usize,
) -> Result<Vec<JsTrackResult>, ExtensionError> {
    let work_dir = ext_dir.join(".work");
    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, logs| {
        let q_json = serde_json::to_string(query).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let f_json = serde_json::to_string(filter).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                var items = [];
                if (typeof ext.customSearch === 'function') {{
                    items = ext.customSearch({q_json}, {{ filter: {f_json} || 'track', limit: {limit} }}) || [];
                }} else if (typeof ext.searchTracks === 'function') {{
                    items = ext.searchTracks({q_json}, {limit}) || [];
                }} else {{
                    throw new Error('extension does not implement customSearch or searchTracks');
                }}
                return JSON.stringify(items);
            }})()
            "#
        );
        let val = eval_json(ctx, &script)?;
        let items = parse_track_results(&val)?;
        if items.is_empty()
            && let Ok(guard) = logs.lock()
            && let Some((_, err_msg)) = guard.iter().rev().find(|(lvl, _)| lvl == "error")
        {
            return Err(ExtensionError::Script(err_msg.clone()));
        }
        Ok(items)
    })
}

/// Resolve an extension track to either a direct stream URL or a local file path.
pub fn resolve_audio(
    ext_dir: &Path,
    settings_json: &str,
    work_dir: &Path,
    track_id: &str,
    quality: &str,
    request: &JsResolveRequest,
    prefer_stream: bool,
) -> Result<JsResolvedAudio, ExtensionError> {
    run_in_vm(ext_dir, settings_json, work_dir, prefer_stream, |ctx, captured, session_client, _logs| {
        let req_json =
            serde_json::to_string(request).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let tid_json =
            serde_json::to_string(track_id.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let qual_json =
            serde_json::to_string(quality.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let out_path_json = serde_json::to_string(
            work_dir.join("track.flac").to_string_lossy().as_ref(),
        )
        .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                var req = {req_json};
                var rawTrackId = {tid_json};
                var strippedTrackId = /^(qobuz|tidal|deezer|spotify|amazon|apple|beatport|soundcloud|jiosaavn|ytmusic):[^/]+$/i.test(rawTrackId)
                    ? rawTrackId.replace(/^[^:]+:/, '')
                    : rawTrackId;
                var trackId = strippedTrackId;
                var preparedContext = {{}};
                if (typeof ext.checkAvailability === 'function') {{
                    var avail = ext.checkAvailability(req.isrc || '', req.name || '', req.artists || '', {{
                        duration_ms: Number(req.duration_ms || 0),
                        quality: {qual_json},
                        allowFallback: true,
                        track: req,
                        qobuz_id: rawTrackId,
                        tidal_id: rawTrackId,
                        deezer_id: rawTrackId,
                        spotify_id: rawTrackId
                    }});
                    if (avail && avail.available && avail.track_id) {{
                        trackId = String(avail.track_id);
                        preparedContext = avail.prepared_context || {{}};
                    }} else if (!rawTrackId) {{
                        return JSON.stringify({{
                            success: false,
                            error_type: 'not_found',
                            error_message: (avail && avail.reason) ? avail.reason : 'Track unavailable on extension'
                        }});
                    }}
                }}
                if (typeof ext.download !== 'function') {{
                    throw new Error('extension does not implement download()');
                }}
                var res = ext.download(trackId, {qual_json}, {out_path_json}, function() {{}}, {{
                    preparedContext: preparedContext,
                    allowFallback: true
                }});
                res = res || {{}};
                res.__resolved_track_id = trackId;
                return JSON.stringify(res);
            }})()
            "#
        );

        let val = eval_json(ctx, &script)?;
        let success = val.get("success").and_then(|v| v.as_bool()).unwrap_or(false);
        if !success {
            let err_type = val
                .get("error_type")
                .and_then(|v| v.as_str())
                .unwrap_or("runtime_error");
            let err_msg = val
                .get("error_message")
                .and_then(|v| v.as_str())
                .unwrap_or("extension download failed");
            if err_type == "verification_required" {
                let auth_url = session_client
                    .and_then(|sc| sc.last_auth_url())
                    .unwrap_or_default();
                return Ok(JsResolvedAudio {
                    mode: "verification_required".into(),
                    track_id: val
                        .get("__resolved_track_id")
                        .and_then(|v| v.as_str())
                        .unwrap_or(track_id)
                        .to_string(),
                    stream_url: String::new(),
                    headers: BTreeMap::new(),
                    file_path: String::new(),
                    verification_url: auth_url,
                    bit_depth: 0,
                    sample_rate: 0,
                    title: String::new(),
                    artist: String::new(),
                    album: String::new(),
                    duration_ms: 0,
                    output_extension: String::new(),
                    audio_codec: String::new(),
                });
            }
            return Err(ExtensionError::Script(format!("{err_type}: {err_msg}")));
        }

        let resolved_id = val
            .get("__resolved_track_id")
            .and_then(|v| v.as_str())
            .unwrap_or(track_id)
            .to_string();
        let bit_depth = val.get("bit_depth").and_then(|v| v.as_u64()).unwrap_or(0) as u32;
        let sample_rate = val.get("sample_rate").and_then(|v| v.as_u64()).unwrap_or(0) as u32;
        let title = val.get("title").and_then(|v| v.as_str()).unwrap_or("").to_string();
        let artist = val.get("artist").and_then(|v| v.as_str()).unwrap_or("").to_string();
        let album = val.get("album").and_then(|v| v.as_str()).unwrap_or("").to_string();
        let duration_ms = val.get("duration_ms").and_then(|v| v.as_u64()).unwrap_or(0);
        let file_path = val.get("file_path").and_then(|v| v.as_str()).unwrap_or("").to_string();
        let raw_ext = val
            .get("actual_extension")
            .or_else(|| val.get("output_extension"))
            .and_then(|v| v.as_str())
            .map(|s| s.trim().trim_start_matches('.').to_ascii_lowercase())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                Path::new(&file_path)
                    .extension()
                    .and_then(|e| e.to_str())
                    .map(|s| s.to_ascii_lowercase())
            })
            .unwrap_or_default();
        let audio_codec = val
            .get("audio_codec")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .trim()
            .to_ascii_lowercase();

        let cap = captured.lock().ok().and_then(|g| g.clone());
        let file_exists = !file_path.is_empty() && Path::new(&file_path).is_file();

        if prefer_stream
            && let Some(cap) = cap
            && !file_exists
        {
            return Ok(JsResolvedAudio {
                mode: "stream_url".into(),
                track_id: resolved_id,
                stream_url: cap.url,
                headers: cap.headers,
                file_path: String::new(),
                verification_url: String::new(),
                bit_depth,
                sample_rate,
                title,
                artist,
                album,
                duration_ms,
                output_extension: raw_ext,
                audio_codec,
            });
        }

        if file_exists {
            return Ok(JsResolvedAudio {
                mode: "local_file".into(),
                track_id: resolved_id,
                stream_url: String::new(),
                headers: BTreeMap::new(),
                file_path,
                verification_url: String::new(),
                bit_depth,
                sample_rate,
                title,
                artist,
                album,
                duration_ms,
                output_extension: raw_ext,
                audio_codec,
            });
        }

        Err(ExtensionError::Script(
            "extension reported success without stream URL or output file".into(),
        ))
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use tempfile::TempDir;

    fn write_mock_extension(dir: &Path, manifest: &str, js: &str) {
        fs::write(dir.join("manifest.json"), manifest).unwrap();
        fs::write(dir.join("index.js"), js).unwrap();
    }

    #[test]
    fn runs_search_and_hybrid_stream_probe_in_rquickjs() {
        let tmp = TempDir::new().unwrap();
        let ext_dir = tmp.path().join("ext");
        let work_dir = tmp.path().join("work");
        fs::create_dir_all(&ext_dir).unwrap();

        write_mock_extension(
            &ext_dir,
            r#"{"name":"mock-src","version":"1.0.0","permissions":{"network":["cdn.example.com"]}}"#,
            r#"
            var cfg = { endpoint: "" };
            registerExtension({
                initialize: function(settings) {
                    cfg.endpoint = (settings && settings.customEndpoint) || "";
                    storage.set("init_ok", "1");
                    return true;
                },
                customSearch: function(q, opts) {
                    return [{
                        id: "mock:42",
                        name: "Track " + q,
                        artists: "Artist",
                        duration_ms: 180000,
                        isrc: "US1234567890",
                        item_type: "track"
                    }];
                },
                checkAvailability: function(isrc, name, artists) {
                    return { available: true, track_id: "42", prepared_context: { note: "ok" } };
                },
                download: function(trackId, quality, outPath) {
                    var u = "https://cdn.example.com/audio/" + trackId + ".flac?h=" + utils.md5(trackId);
                    var dl = file.download(u, outPath, { headers: { "X-Test": storage.get("init_ok") } });
                    return { success: dl.success, file_path: dl.path, bit_depth: 24, sample_rate: 96000, title: "Track" };
                }
            });
            "#,
        );

        let results = search_tracks(&ext_dir, "{}", "Hello", "track", 10).unwrap();
        assert_eq!(results.len(), 1);
        assert_eq!(results[0].id, "mock:42");
        assert_eq!(results[0].name, "Track Hello");

        let resolved = resolve_audio(
            &ext_dir,
            "{}",
            &work_dir,
            "",
            "HI_RES_LOSSLESS",
            &JsResolveRequest {
                isrc: "US1234567890".into(),
                name: "Track Hello".into(),
                artists: "Artist".into(),
                duration_ms: 180_000,
                ..Default::default()
            },
            true,
        )
        .unwrap();

        assert_eq!(resolved.mode, "stream_url");
        assert_eq!(resolved.track_id, "42");
        assert!(resolved.stream_url.starts_with("https://cdn.example.com/audio/42.flac?h="));
        assert_eq!(resolved.headers.get("X-Test").map(String::as_str), Some("1"));
        assert_eq!(resolved.bit_depth, 24);
        assert_eq!(resolved.sample_rate, 96_000);
    }

    #[test]
    fn enforces_network_allowlist_and_allows_custom_endpoint_host() {
        let tmp = TempDir::new().unwrap();
        let ext_dir = tmp.path().join("ext");
        let work_dir = tmp.path().join("work");
        fs::create_dir_all(&ext_dir).unwrap();

        write_mock_extension(
            &ext_dir,
            r#"{"name":"net-test","version":"1.0.0","permissions":{"network":["allowed.example.com"]}}"#,
            r#"
            registerExtension({
                download: function(trackId, quality, outPath) {
                    var resp = http.get("https://blocked.example.com/secret");
                    if (resp.error) {
                        return { success: false, error_type: "permission_denied", error_message: resp.error };
                    }
                    return { success: true, file_path: outPath };
                }
            });
            "#,
        );

        let err = resolve_audio(
            &ext_dir,
            "{}",
            &work_dir,
            "1",
            "LOSSLESS",
            &JsResolveRequest::default(),
            true,
        )
        .unwrap_err();
        assert!(err.to_string().contains("not permitted"));

        assert!(host_allowed("http://127.0.0.1:8000/download-url/1", &["127.0.0.1".into()]).is_ok());
    }

    #[test]
    fn merges_manifest_defaults_storage_objects_and_flexible_search_fields() {
        let tmp = TempDir::new().unwrap();
        let ext_dir = tmp.path().join("ext");
        fs::create_dir_all(&ext_dir).unwrap();

        write_mock_extension(
            &ext_dir,
            r#"{
                "name": "compat-test",
                "version": "1.0.0",
                "settings": [
                    { "key": "countryCode", "default": "US" },
                    { "key": "publicToken", "default": "tok123" }
                ]
            }"#,
            r#"
            var initSettings = {};
            registerExtension({
                initialize: function(settings) {
                    initSettings = settings || {};
                    storage.set("obj", { a: 1, b: "ok" });
                    return true;
                },
                customSearch: function(q) {
                    var params = new URLSearchParams("foo=1&bar=two");
                    var saved = JSON.parse(storage.get("obj"));
                    var mac = utils.hmacSHA256("msg", "secret");
                    if (!mac || params.get("bar") !== "two" || saved.a !== 1) {
                        log.error("polyfill check failed");
                        return [];
                    }
                    if (q === "trigger_error") {
                        log.error("[Test] upstream returned HTTP 503");
                        return [];
                    }
                    if (q === "trigger_verify_throw") {
                        throw new Error("VERIFY_REQUIRED");
                    }
                    return [{
                        id: 98765,
                        name: initSettings.countryCode + ":" + initSettings.publicToken,
                        artists: [{ name: "Billie Eilish" }, { name: "FINNEAS" }],
                        duration_ms: 210373.4,
                        audio_quality: "24bit/96kHz",
                        max_bit_depth: null,
                        item_type: "track"
                    }];
                }
            });
            "#,
        );

        let items = search_tracks(&ext_dir, "{}", "birds", "track", 10).unwrap();
        assert_eq!(items.len(), 1);
        assert_eq!(items[0].id, "98765");
        assert_eq!(items[0].name, "US:tok123");
        assert_eq!(items[0].artists, "Billie Eilish, FINNEAS");
        assert_eq!(items[0].duration_ms, 210373);
        assert_eq!(items[0].quality_label, "24bit/96kHz");

        let err = search_tracks(&ext_dir, "{}", "trigger_error", "track", 10).unwrap_err();
        assert!(err.to_string().contains("HTTP 503"));

        let verify_err = search_tracks(&ext_dir, "{}", "trigger_verify_throw", "track", 10).unwrap_err();
        assert!(verify_err.to_string().contains("VERIFY_REQUIRED"), "got: {verify_err}");
    }

    #[test]
    fn download_segments_concatenates_segments_and_sets_local_file() {
        use std::io::{Read, Write};
        use std::net::TcpListener;

        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();
        let server = std::thread::spawn(move || {
            for _ in 0..3 {
                let (mut stream, _) = listener.accept().unwrap();
                let mut buf = [0u8; 1024];
                let n = stream.read(&mut buf).unwrap();
                let req = String::from_utf8_lossy(&buf[..n]);
                let part = if req.contains("/seg/0") {
                    b"INIT-".as_slice()
                } else if req.contains("/seg/1") {
                    b"AAA-".as_slice()
                } else {
                    b"BBB".as_slice()
                };
                let head = format!(
                    "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                    part.len()
                );
                stream.write_all(head.as_bytes()).unwrap();
                stream.write_all(part).unwrap();
            }
        });

        let tmp = TempDir::new().unwrap();
        let ext_dir = tmp.path().join("ext");
        let work_dir = tmp.path().join("work");
        fs::create_dir_all(&ext_dir).unwrap();

        let js = format!(
            r#"
            registerExtension({{
                download: function(trackId, quality, outPath) {{
                    var m4aPath = outPath.replace(/\.flac$/, ".m4a");
                    var res = file.downloadSegments([
                        "http://{addr}/seg/0",
                        "http://{addr}/seg/1",
                        "http://{addr}/seg/2"
                    ], m4aPath, {{
                        headers: {{ "User-Agent": "TestAgent" }},
                        maxParallel: 2,
                        onProgress: function() {{}}
                    }});
                    return {{
                        success: res.success,
                        file_path: res.path,
                        audio_codec: "flac",
                        actual_extension: ".m4a",
                        bit_depth: 24,
                        sample_rate: 96000
                    }};
                }}
            }});
            "#
        );
        write_mock_extension(
            &ext_dir,
            &format!(
                r#"{{"name":"seg-test","version":"1.0.0","permissions":{{"network":["127.0.0.1"]}}}}"#
            ),
            &js,
        );

        let resolved = resolve_audio(
            &ext_dir,
            "{}",
            &work_dir,
            "99",
            "HI_RES_LOSSLESS",
            &JsResolveRequest::default(),
            true,
        )
        .unwrap();

        server.join().unwrap();
        assert_eq!(resolved.mode, "local_file");
        assert_eq!(resolved.output_extension, "m4a");
        assert_eq!(resolved.audio_codec, "flac");
        let content = fs::read_to_string(&resolved.file_path).unwrap();
        assert_eq!(content, "INIT-AAA-BBB");
    }

    #[test]
    fn resolve_audio_strips_provider_prefix_and_uses_check_availability() {
        let tmp = TempDir::new().unwrap();
        let ext_dir = tmp.path().join("ext");
        let work_dir = tmp.path().join("work");
        fs::create_dir_all(&ext_dir).unwrap();

        write_mock_extension(
            &ext_dir,
            r#"{"name":"prefix-test","version":"1.0.0","permissions":{"network":["cdn.example.com"]}}"#,
            r#"
            registerExtension({
                checkAvailability: function(isrc, name, artists, opts) {
                    var bare = String((opts && opts.qobuz_id) || "").replace(/^qobuz:/i, "");
                    return {
                        available: !!bare,
                        track_id: bare,
                        prepared_context: { verified: true, raw_id: bare }
                    };
                },
                download: function(trackId, quality, outPath, cb, opts) {
                    if (trackId !== "266725029" || !opts || !opts.preparedContext || !opts.preparedContext.verified) {
                        return { success: false, error_type: "invalid_id", error_message: "bad id: " + trackId };
                    }
                    var dl = file.download("https://cdn.example.com/audio/" + trackId + ".flac", outPath, {});
                    return { success: dl.success, file_path: dl.path, bit_depth: 16, sample_rate: 44100 };
                }
            });
            "#,
        );

        let resolved = resolve_audio(
            &ext_dir,
            "{}",
            &work_dir,
            "qobuz:266725029",
            "LOSSLESS",
            &JsResolveRequest {
                name: "BIRDS OF A FEATHER".into(),
                artists: "Billie Eilish".into(),
                duration_ms: 210373,
                ..Default::default()
            },
            true,
        )
        .unwrap();

        assert_eq!(resolved.mode, "stream_url");
        assert_eq!(resolved.track_id, "266725029");
        assert_eq!(resolved.stream_url, "https://cdn.example.com/audio/266725029.flac");
    }
}
