use crate::crypto_transform::{self, PatternedTransformSpec};
use crate::error::ExtensionError;
use crate::http_client;
use crate::signed_session::{SignedSessionClient, SignedSessionConfig};
use base64::Engine;
use base64::engine::general_purpose::STANDARD;
use hmac::{Hmac, Mac};
use lofty::file::AudioFile;
use lofty::probe::Probe;
use md5::Md5;
use rquickjs::{CaughtError, Context, Ctx, Function, Runtime};
use serde::{Deserialize, Serialize};
use sha1::Sha1;
use sha2::{Digest, Sha256};
use std::collections::BTreeMap;
use std::fs;
use std::io::{Read, Seek, SeekFrom};
use std::path::{Component, Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::{Duration, Instant};

static JOB_SEQ: AtomicU64 = AtomicU64::new(1);

const JS_MEMORY_LIMIT_BYTES: usize = 64 * 1024 * 1024;
const JS_STACK_SIZE_BYTES: usize = 512 * 1024;
const STORAGE_FILE_NAME: &str = ".bitchord-storage.json";
const CREDENTIALS_FILE_NAME: &str = ".bitchord-credentials.json";

pub type MediaConvertHook =
    Arc<dyn Fn(&Path, &Path, &str, &str, u32) -> Result<(), String> + Send + Sync>;

fn media_converter_slot() -> &'static Mutex<Option<MediaConvertHook>> {
    static HOOK: OnceLock<Mutex<Option<MediaConvertHook>>> = OnceLock::new();
    HOOK.get_or_init(|| Mutex::new(None))
}

pub fn register_media_converter(hook: Option<MediaConvertHook>) {
    if let Ok(mut guard) = media_converter_slot().lock() {
        *guard = hook;
    }
}

fn invoke_media_converter(
    input: &Path,
    output: &Path,
    format: &str,
    codec: &str,
    bitrate_kbps: u32,
) -> Result<(), String> {
    let hook = media_converter_slot()
        .lock()
        .map_err(|_| "media converter lock poisoned".to_string())?
        .clone();
    match hook {
        Some(f) => f(input, output, format, codec, bitrate_kbps),
        None => Err("bundled media converter is not attached".into()),
    }
}

const PRELUDE_JS: &str = r#"
globalThis.__bcExtension = null;
globalThis.gobackend = {
    getAudioQuality: function(filePath) {
        return JSON.parse(__bc_gobackend_audio_quality(String(filePath || '')));
    },
    getLocalTime: function() {
        return {
            timezone: 'Local',
            offsetMinutes: new Date().getTimezoneOffset()
        };
    },
    checkISRCExists: function() { return false; },
    getLyricsLRC: function() { return null; }
};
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

function __bc_normalize_http(resp) {
    if (!resp || typeof resp !== 'object') {
        return { statusCode: 0, status: 0, ok: false, body: '', headers: {}, error: 'empty HTTP response' };
    }
    var code = Number(resp.statusCode !== undefined ? resp.statusCode : (resp.status || 0));
    resp.statusCode = code;
    if (resp.status === undefined) resp.status = code;
    if (resp.ok === undefined) resp.ok = !resp.error && code >= 200 && code < 300;
    resp.headers = resp.headers || {};
    if (Array.isArray(resp.set_cookies) && resp.set_cookies.length > 0) {
        resp.headers['set-cookie'] = resp.set_cookies.length === 1 ? resp.set_cookies[0] : resp.set_cookies;
    }
    return resp;
}

globalThis.http = {
    get: function(url, headers) {
        return __bc_normalize_http(JSON.parse(__bc_http_request('GET', String(url || ''), '', JSON.stringify(headers || {}))));
    },
    head: function(url, headers) {
        return __bc_normalize_http(JSON.parse(__bc_http_request('HEAD', String(url || ''), '', JSON.stringify(headers || {}))));
    },
    post: function(url, body, headers) {
        var payload = body === undefined || body === null ? '' : (typeof body === 'string' ? body : JSON.stringify(body));
        return __bc_normalize_http(JSON.parse(__bc_http_request('POST', String(url || ''), payload, JSON.stringify(headers || {}))));
    },
    put: function(url, body, headers) {
        var payload = body === undefined || body === null ? '' : (typeof body === 'string' ? body : JSON.stringify(body));
        return __bc_normalize_http(JSON.parse(__bc_http_request('PUT', String(url || ''), payload, JSON.stringify(headers || {}))));
    },
    delete: function(url, headers) {
        return __bc_normalize_http(JSON.parse(__bc_http_request('DELETE', String(url || ''), '', JSON.stringify(headers || {}))));
    },
    patch: function(url, body, headers) {
        var payload = body === undefined || body === null ? '' : (typeof body === 'string' ? body : JSON.stringify(body));
        return __bc_normalize_http(JSON.parse(__bc_http_request('PATCH', String(url || ''), payload, JSON.stringify(headers || {}))));
    },
    clearCookies: function() { return true; },
    request: function(methodOrOptions, url, body, headers) {
        if (methodOrOptions && typeof methodOrOptions === 'object') {
            var opts = methodOrOptions;
            var payload = opts.body === undefined || opts.body === null ? '' : (typeof opts.body === 'string' ? opts.body : JSON.stringify(opts.body));
            return __bc_normalize_http(JSON.parse(__bc_http_request(String(opts.method || 'GET'), String(opts.url || ''), payload, JSON.stringify(opts.headers || {}))));
        }
        var rawBody = body === undefined || body === null ? '' : (typeof body === 'string' ? body : JSON.stringify(body));
        return __bc_normalize_http(JSON.parse(__bc_http_request(String(methodOrOptions || 'GET'), String(url || ''), rawBody, JSON.stringify(headers || {}))));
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
    downloadTransfer: function(specOrUrl, outputPath, options) {
        if (specOrUrl && typeof specOrUrl === 'object') {
            var u = String(specOrUrl.url || specOrUrl.download_url || specOrUrl.downloadUrl || '');
            var out = String(specOrUrl.outputPath || specOrUrl.output_path || specOrUrl.path || outputPath || '');
            var hdrs = specOrUrl.headers || (options && options.headers) || {};
            return JSON.parse(__bc_file_download(u, out, JSON.stringify(hdrs)));
        }
        var headers = (options && options.headers) ? options.headers : {};
        return JSON.parse(__bc_file_download(String(specOrUrl || ''), String(outputPath || ''), JSON.stringify(headers)));
    },
    patternedTransform: function(inputPath, outputPath, options) {
        if (inputPath && typeof inputPath === 'object') {
            var spec = inputPath;
            return JSON.parse(__bc_file_patterned_transform(
                String(spec.inputPath || spec.input_path || spec.input || ''),
                String(spec.outputPath || spec.output_path || spec.output || ''),
                JSON.stringify(spec)
            ));
        }
        return JSON.parse(__bc_file_patterned_transform(
            String(inputPath || ''),
            String(outputPath || ''),
            JSON.stringify(options || {})
        ));
    },
    transformPatternedBlocks: function(inputPath, outputPath, options) {
        return globalThis.file.patternedTransform(inputPath, outputPath, options);
    },
    transformPattern: function(inputPath, outputPath, options) {
        return globalThis.file.patternedTransform(inputPath, outputPath, options);
    },
    transform: function(inputPath, outputPath, options) {
        return globalThis.file.patternedTransform(inputPath, outputPath, options);
    },
    readBytes: function(path, options) {
        return JSON.parse(__bc_file_read_bytes(String(path || ''), JSON.stringify(options || {})));
    },
    delete: function(path) { return __bc_file_delete(String(path || '')); },
    exists: function(path) { return __bc_file_exists(String(path || '')); },
    readText: function(path) { return __bc_file_read_text(String(path || '')); },
    writeText: function(path, content) { return __bc_file_write_text(String(path || ''), String(content || '')); }
};

globalThis.ffmpeg = {
    isAvailable: function() { return true; },
    convert: function(inputPath, outputPath, options) {
        if (inputPath && typeof inputPath === 'object') {
            var spec = inputPath;
            return JSON.parse(__bc_ffmpeg_convert(
                String(spec.inputPath || spec.input_path || spec.input || ''),
                String(spec.outputPath || spec.output_path || spec.output || ''),
                JSON.stringify(spec)
            ));
        }
        return JSON.parse(__bc_ffmpeg_convert(
            String(inputPath || ''),
            String(outputPath || ''),
            JSON.stringify(options || {})
        ));
    },
    remux: function(inputPath, outputPath, options) {
        return globalThis.ffmpeg.convert(inputPath, outputPath, options);
    }
};

globalThis.credentials = {
    get: function(key, fallback) {
        var res = JSON.parse(__bc_credentials_call('get', String(key || ''), ''));
        return res.found ? res.value : fallback;
    },
    set: function(key, val) {
        var encoded = (val === undefined || val === null)
            ? ''
            : (typeof val === 'string' ? val : JSON.stringify(val));
        return JSON.parse(__bc_credentials_call('set', String(key || ''), encoded)).ok === true;
    },
    remove: function(key) {
        return JSON.parse(__bc_credentials_call('remove', String(key || ''), '')).ok === true;
    },
    clear: function() {
        return JSON.parse(__bc_credentials_call('clear', '', '')).ok === true;
    },
    has: function(key) {
        return JSON.parse(__bc_credentials_call('has', String(key || ''), '')).found === true;
    },
    getAll: function() {
        return JSON.parse(__bc_credentials_call('getAll', '', '')).values || {};
    }
};

globalThis.runtimeCapabilities = [
    'preparedContext@1',
    'patternedFileTransform@1',
    'deferredPreview@1',
    'downloadTransfer@1',
    'ffmpegConvert@1',
    'crypto@1',
    'credentials@1',
    'dynamicSettings@1'
];

globalThis.utils = {
    sha256: function(v) { return __bc_utils_hash('sha256', String(v || '')); },
    sha1: function(v) { return __bc_utils_hash('sha1', String(v || '')); },
    md5: function(v) { return __bc_utils_hash('md5', String(v || '')); },
    hmacSha256: function(k, v) { return __bc_utils_hmac_sha256(String(k || ''), String(v || '')); },
    hmacSHA256: function(msg, k) { return __bc_utils_hmac_sha256(String(k || ''), String(msg || '')); },
    hmacSHA1: function(key, data) {
        var kIsArr = Array.isArray(key);
        var dIsArr = Array.isArray(data);
        var resJson = __bc_utils_hmac_sha1(
            JSON.stringify(kIsArr ? key : String(key === undefined || key === null ? '' : key)),
            JSON.stringify(dIsArr ? data : String(data === undefined || data === null ? '' : data))
        );
        var bytes = JSON.parse(resJson);
        if (kIsArr || dIsArr) return bytes;
        var hex = '';
        for (var i = 0; i < bytes.length; i++) {
            hex += (bytes[i] & 0xff).toString(16).padStart(2, '0');
        }
        return hex;
    },
    hmacSha1: function(key, data) { return globalThis.utils.hmacSHA1(key, data); },
    aesEncrypt: function(key, iv, data, opts) {
        opts = opts || {};
        return __bc_crypto_crypt(JSON.stringify({
            algorithm: String(opts.algorithm || 'aes-cbc'),
            encrypt: true,
            key: String(key || ''),
            iv: String(iv || ''),
            data: String(data || ''),
            keyEncoding: String(opts.keyEncoding || opts.inputEncoding || 'auto'),
            ivEncoding: String(opts.ivEncoding || opts.inputEncoding || 'auto'),
            dataEncoding: String(opts.dataEncoding || opts.inputEncoding || 'utf8'),
            outputEncoding: String(opts.outputEncoding || 'base64'),
            pkcs7: opts.padding !== false && opts.pkcs7 !== false
        }));
    },
    aesDecrypt: function(key, iv, data, opts) {
        opts = opts || {};
        return __bc_crypto_crypt(JSON.stringify({
            algorithm: String(opts.algorithm || 'aes-cbc'),
            encrypt: false,
            key: String(key || ''),
            iv: String(iv || ''),
            data: String(data || ''),
            keyEncoding: String(opts.keyEncoding || opts.inputEncoding || 'auto'),
            ivEncoding: String(opts.ivEncoding || opts.inputEncoding || 'auto'),
            dataEncoding: String(opts.dataEncoding || opts.inputEncoding || 'base64'),
            outputEncoding: String(opts.outputEncoding || 'utf8'),
            pkcs7: opts.padding !== false && opts.pkcs7 !== false
        }));
    },
    blowfishDecrypt: function(key, iv, data, opts) {
        opts = opts || {};
        return __bc_crypto_crypt(JSON.stringify({
            algorithm: String(opts.algorithm || 'blowfish-cbc'),
            encrypt: false,
            key: String(key || ''),
            iv: String(iv || ''),
            data: String(data || ''),
            keyEncoding: String(opts.keyEncoding || 'utf8'),
            ivEncoding: String(opts.ivEncoding || 'hex'),
            dataEncoding: String(opts.dataEncoding || 'hex'),
            outputEncoding: String(opts.outputEncoding || 'hex'),
            pkcs7: opts.padding === true || opts.pkcs7 === true
        }));
    },
    blowfishEncrypt: function(key, iv, data, opts) {
        opts = opts || {};
        return __bc_crypto_crypt(JSON.stringify({
            algorithm: String(opts.algorithm || 'blowfish-cbc'),
            encrypt: true,
            key: String(key || ''),
            iv: String(iv || ''),
            data: String(data || ''),
            keyEncoding: String(opts.keyEncoding || 'utf8'),
            ivEncoding: String(opts.ivEncoding || 'hex'),
            dataEncoding: String(opts.dataEncoding || 'hex'),
            outputEncoding: String(opts.outputEncoding || 'hex'),
            pkcs7: opts.padding === true || opts.pkcs7 === true
        }));
    },
    randomBytes: function(len, enc) {
        return __bc_utils_random_bytes(Number(len || 16), String(enc || 'hex'));
    },
    capabilities: function() { return globalThis.runtimeCapabilities.slice(); },
    hasCapability: function(name) {
        return globalThis.runtimeCapabilities.indexOf(String(name || '')) >= 0;
    },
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

globalThis.crypto = {
    md5: globalThis.utils.md5,
    sha1: globalThis.utils.sha1,
    sha256: globalThis.utils.sha256,
    hmacSha1: globalThis.utils.hmacSHA1,
    hmacSHA1: globalThis.utils.hmacSHA1,
    hmacSha256: globalThis.utils.hmacSha256,
    aesEncrypt: globalThis.utils.aesEncrypt,
    aesDecrypt: globalThis.utils.aesDecrypt,
    blowfishEncrypt: globalThis.utils.blowfishEncrypt,
    blowfishDecrypt: globalThis.utils.blowfishDecrypt,
    decryptBlowfishCBC: function(data, key, iv) {
        return globalThis.utils.blowfishDecrypt(key, iv || '0001020304050607', data, {
            keyEncoding: 'utf8',
            ivEncoding: 'hex',
            dataEncoding: 'hex',
            outputEncoding: 'hex',
            pkcs7: false
        });
    },
    randomBytes: globalThis.utils.randomBytes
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
    pub release_date: String,
    #[serde(default)]
    pub track_number: u32,
    #[serde(default)]
    pub total_tracks: u32,
    #[serde(default)]
    pub disc_number: u32,
    #[serde(default)]
    pub total_discs: u32,
    #[serde(default)]
    pub genre: String,
    #[serde(default)]
    pub composer: String,
    #[serde(default)]
    pub comment: String,
    #[serde(default)]
    pub album_type: String,
    #[serde(default)]
    pub label: String,
    #[serde(default)]
    pub copyright: String,
    #[serde(default)]
    pub upc: String,
    #[serde(default)]
    pub external_urls: String,
    #[serde(default)]
    pub provider_id: String,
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
    #[serde(default)]
    pub audio_modes: String,
    #[serde(default)]
    pub has_atmos: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsAvailabilityResult {
    pub available: bool,
    #[serde(default)]
    pub track_id: String,
    #[serde(default)]
    pub reason: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsCatalogItem {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub item_type: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub artists: String,
    #[serde(default)]
    pub owner: String,
    #[serde(default)]
    pub album_name: String,
    #[serde(default)]
    pub album_id: String,
    #[serde(default)]
    pub cover_url: String,
    #[serde(default)]
    pub featured_cover_url: String,
    #[serde(default)]
    pub release_date: String,
    #[serde(default)]
    pub total_tracks: u32,
    #[serde(default)]
    pub album_type: String,
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub external_urls: String,
    #[serde(default)]
    pub provider_id: String,
    #[serde(default)]
    pub duration_ms: u64,
    #[serde(default)]
    pub track: Option<JsTrackResult>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsHomeSection {
    #[serde(default)]
    pub uri: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub layout: String,
    #[serde(default)]
    pub items: Vec<JsCatalogItem>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsHomeFeed {
    #[serde(default)]
    pub success: bool,
    #[serde(default)]
    pub greeting: String,
    #[serde(default)]
    pub error: String,
    #[serde(default)]
    pub sections: Vec<JsHomeSection>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsAlbumDetail {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub artists: String,
    #[serde(default)]
    pub artist_id: String,
    #[serde(default)]
    pub cover_url: String,
    #[serde(default)]
    pub release_date: String,
    #[serde(default)]
    pub total_tracks: u32,
    #[serde(default)]
    pub album_type: String,
    #[serde(default)]
    pub label: String,
    #[serde(default)]
    pub copyright: String,
    #[serde(default)]
    pub genre: String,
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub external_urls: String,
    #[serde(default)]
    pub provider_id: String,
    #[serde(default)]
    pub tracks: Vec<JsTrackResult>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsArtistDetail {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub image_url: String,
    #[serde(default)]
    pub header_image: String,
    #[serde(default)]
    pub external_urls: String,
    #[serde(default)]
    pub provider_id: String,
    #[serde(default)]
    pub albums: Vec<JsCatalogItem>,
    #[serde(default)]
    pub albums_next: String,
    #[serde(default)]
    pub top_tracks: Vec<JsTrackResult>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsPlaylistDetail {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub owner: String,
    #[serde(default)]
    pub cover_url: String,
    #[serde(default)]
    pub total_tracks: u32,
    #[serde(default)]
    pub external_urls: String,
    #[serde(default)]
    pub provider_id: String,
    #[serde(default)]
    pub tracks: Vec<JsTrackResult>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsUrlHandleResult {
    #[serde(default)]
    pub success: bool,
    #[serde(default)]
    pub error: String,
    #[serde(default)]
    pub item_type: String,
    #[serde(default)]
    pub track: Option<JsTrackResult>,
    #[serde(default)]
    pub album: Option<JsAlbumDetail>,
    #[serde(default)]
    pub artist: Option<JsArtistDetail>,
    #[serde(default)]
    pub playlist: Option<JsPlaylistDetail>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsLyricsLine {
    #[serde(default)]
    pub start_time_ms: i64,
    #[serde(default)]
    pub end_time_ms: i64,
    #[serde(default)]
    pub words: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsLyricsResult {
    #[serde(default)]
    pub sync_type: String,
    #[serde(default)]
    pub instrumental: bool,
    #[serde(default)]
    pub plain_lyrics: String,
    #[serde(default)]
    pub provider: String,
    #[serde(default)]
    pub lines: Vec<JsLyricsLine>,
}

fn default_true() -> bool {
    true
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsResolveRequest {
    #[serde(default)]
    pub id: String,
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
    #[serde(default = "default_true")]
    pub allow_fallback: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsResolvedAudio {
    #[serde(default)]
    pub mode: String,
    #[serde(default)]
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
    #[serde(default)]
    pub album_artist: String,
    #[serde(default)]
    pub track_number: u32,
    #[serde(default)]
    pub total_tracks: u32,
    #[serde(default)]
    pub disc_number: u32,
    #[serde(default)]
    pub total_discs: u32,
    #[serde(default)]
    pub release_date: String,
    #[serde(default)]
    pub cover_url: String,
    #[serde(default)]
    pub genre: String,
    #[serde(default)]
    pub composer: String,
    #[serde(default)]
    pub comment: String,
    #[serde(default)]
    pub album_type: String,
    #[serde(default)]
    pub label: String,
    #[serde(default)]
    pub copyright: String,
    #[serde(default)]
    pub upc: String,
    #[serde(default)]
    pub external_urls: String,
    #[serde(default)]
    pub provider_id: String,
    #[serde(default)]
    pub isrc: String,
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
    if let Some(obj) = settings.as_object() {
        for value in obj.values() {
            if let Some(raw) = value.as_str().map(str::trim)
                && (raw.starts_with("http://") || raw.starts_with("https://"))
                && let Ok(parsed) = url::Url::parse(raw)
                && let Some(host) = parsed.host_str()
            {
                let h = host.to_ascii_lowercase();
                if !hosts.contains(&h) {
                    hosts.push(h);
                }
            }
        }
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

pub type ProgressFn = Arc<dyn Fn(u64, u64) + Send + Sync>;

fn run_in_vm<T>(
    ext_dir: &Path,
    settings_json: &str,
    work_dir: &Path,
    prefer_stream: bool,
    f: impl for<'js> FnOnce(&Ctx<'js>, &Arc<Mutex<Option<CapturedDownload>>>, Option<&SignedSessionClient>, &Arc<Mutex<Vec<(String, String)>>>) -> Result<T, ExtensionError>,
) -> Result<T, ExtensionError> {
    run_in_vm_with_progress(ext_dir, settings_json, work_dir, prefer_stream, None, f)
}

fn run_in_vm_with_progress<T>(
    ext_dir: &Path,
    settings_json: &str,
    work_dir: &Path,
    prefer_stream: bool,
    progress: Option<ProgressFn>,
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
    let creds_path = Arc::new(ext_dir.join(CREDENTIALS_FILE_NAME));
    let creds_state = Arc::new(Mutex::new(load_storage(&creds_path)));
    let captured: Arc<Mutex<Option<CapturedDownload>>> = Arc::new(Mutex::new(None));
    let captured_files: Arc<Mutex<BTreeMap<PathBuf, CapturedDownload>>> =
        Arc::new(Mutex::new(BTreeMap::new()));
    let work_dir = work_dir.to_path_buf();

    let resolve_secs = manifest
        .get("capabilities")
        .and_then(|c| c.get("networkTimeoutSeconds"))
        .and_then(|v| v.as_u64())
        .unwrap_or(90)
        .clamp(30, 180);
    let resolve_budget = Duration::from_secs(resolve_secs);
    let exec_timeout = resolve_budget.saturating_add(Duration::from_secs(30));

    let runtime = Runtime::new().map_err(|e| ExtensionError::Script(e.to_string()))?;
    runtime.set_memory_limit(JS_MEMORY_LIMIT_BYTES);
    runtime.set_max_stack_size(JS_STACK_SIZE_BYTES);
    let started = Instant::now();
    runtime.set_interrupt_handler(Some(Box::new(move || {
        started.elapsed() > exec_timeout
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
        let dl_cap_files = Arc::clone(&captured_files);
        let dl_progress = progress.clone();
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
                            let cap = CapturedDownload {
                                url: url.clone(),
                                headers,
                            };
                            if let Ok(mut guard) = dl_cap.lock() {
                                *guard = Some(cap.clone());
                            }
                            if let Ok(mut map) = dl_cap_files.lock() {
                                map.insert(target.clone(), cap);
                            }
                            return serde_json::json!({
                                "success": true,
                                "path": target.to_string_lossy()
                            })
                            .to_string();
                        }
                        let mut emit = |done: u64, total: u64| {
                            if let Some(ref cb) = dl_progress {
                                cb(done, total);
                            }
                        };
                        match http_client::download_to_file_with_progress(&url, &target, &headers, &mut emit) {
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

        let js_progress = progress.clone();
        globals
            .set(
                "__bc_progress",
                Function::new(ctx.clone(), move |value: f64| {
                    if !value.is_finite() || value <= 0.0 {
                        return;
                    }
                    if let Some(ref cb) = js_progress {
                        let scaled = if value <= 1.0 {
                            (value * 1000.0).round() as u64
                        } else {
                            (value.clamp(0.0, 100.0) * 10.0).round() as u64
                        };
                        if scaled > 0 {
                            cb(scaled.min(1000), 1000);
                        }
                    }
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let dl_seg_hosts = Arc::clone(&allowed_hosts);
        let dl_seg_work = work_dir.clone();
        let dl_seg_progress = progress.clone();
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
                        let emit = |done: u64, total: u64| {
                            if let Some(ref cb) = dl_seg_progress {
                                cb(done, total);
                            }
                        };
                        match http_client::download_segments_to_file_with_progress(
                            &segments, &target, workers, &emit,
                        ) {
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
        let del_cap = Arc::clone(&captured);
        let del_cap_files = Arc::clone(&captured_files);
        globals
            .set(
                "__bc_file_delete",
                Function::new(ctx.clone(), move |path: String| -> bool {
                    let Ok(confined) = confine_work_path(&del_work, &path) else {
                        return false;
                    };
                    let removed_cap = del_cap_files
                        .lock()
                        .ok()
                        .and_then(|mut m| m.remove(&confined))
                        .is_some();
                    if removed_cap && let Ok(mut guard) = del_cap.lock() {
                        *guard = None;
                    }
                    let removed_file = confined
                        .is_file()
                        .then(|| fs::remove_file(&confined).ok())
                        .flatten()
                        .is_some();
                    removed_file || removed_cap
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let ex_work = work_dir.clone();
        let ex_cap_files = Arc::clone(&captured_files);
        globals
            .set(
                "__bc_file_exists",
                Function::new(ctx.clone(), move |path: String| -> bool {
                    confine_work_path(&ex_work, &path)
                        .map(|p| {
                            p.exists()
                                || ex_cap_files
                                    .lock()
                                    .ok()
                                    .is_some_and(|m| m.contains_key(&p))
                        })
                        .unwrap_or(false)
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let rd_work = work_dir.clone();
        let rd_hosts = Arc::clone(&allowed_hosts);
        let rd_cap = Arc::clone(&captured);
        let rd_cap_files = Arc::clone(&captured_files);
        let rd_progress = progress.clone();
        globals
            .set(
                "__bc_file_read_text",
                Function::new(ctx.clone(), move |path: String| -> String {
                    let Ok(confined) = confine_work_path(&rd_work, &path) else {
                        return String::new();
                    };
                    if ensure_materialized_file(&confined, &rd_cap_files, &rd_hosts, &rd_cap, rd_progress.as_ref()).is_err() {
                        return String::new();
                    }
                    fs::read_to_string(confined).unwrap_or_default()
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

        let pt_work = work_dir.clone();
        let pt_hosts = Arc::clone(&allowed_hosts);
        let pt_cap = Arc::clone(&captured);
        let pt_cap_files = Arc::clone(&captured_files);
        let pt_progress = progress.clone();
        globals
            .set(
                "__bc_file_patterned_transform",
                Function::new(
                    ctx.clone(),
                    move |input_path: String, output_path: String, spec_json: String| -> String {
                        let res = (|| -> Result<(String, u64), String> {
                            let spec_val: serde_json::Value = serde_json::from_str(&spec_json)
                                .map_err(|e| format!("invalid transform options JSON: {e}"))?;
                            let in_confined = confine_work_path(&pt_work, &input_path)?;
                            let out_confined = confine_work_path(&pt_work, &output_path)?;
                            ensure_materialized_file(&in_confined, &pt_cap_files, &pt_hosts, &pt_cap, pt_progress.as_ref())?;
                            let key_enc = spec_val
                                .get("keyEncoding")
                                .or_else(|| spec_val.get("key_encoding"))
                                .and_then(|v| v.as_str())
                                .unwrap_or("utf8");
                            let iv_enc = spec_val
                                .get("ivEncoding")
                                .or_else(|| spec_val.get("iv_encoding"))
                                .and_then(|v| v.as_str())
                                .unwrap_or("hex");
                            let key_raw = spec_val
                                .get("key")
                                .and_then(|v| v.as_str())
                                .unwrap_or("");
                            let iv_raw = spec_val
                                .get("iv")
                                .and_then(|v| v.as_str())
                                .unwrap_or("");
                            let raw_algo = spec_val
                                .get("algorithm")
                                .or_else(|| spec_val.get("cipher"))
                                .and_then(|v| v.as_str())
                                .unwrap_or("blowfish-cbc")
                                .trim()
                                .to_ascii_lowercase();
                            let raw_mode = spec_val
                                .get("mode")
                                .and_then(|v| v.as_str())
                                .unwrap_or("")
                                .trim()
                                .to_ascii_lowercase();
                            let combined_algo = if !raw_mode.is_empty() && !raw_algo.contains('-') && !raw_algo.contains('_') {
                                format!("{raw_algo}-{raw_mode}")
                            } else {
                                raw_algo
                            };
                            let decrypt = match spec_val.get("operation").and_then(|v| v.as_str()) {
                                Some(op) => !op.trim().eq_ignore_ascii_case("encrypt"),
                                None => spec_val
                                    .get("decrypt")
                                    .and_then(|v| v.as_bool())
                                    .unwrap_or(true),
                            };
                            let spec = PatternedTransformSpec {
                                algorithm: combined_algo,
                                decrypt,
                                key: crypto_transform::decode_bytes(key_raw, key_enc)?,
                                iv: if iv_raw.is_empty() {
                                    Vec::new()
                                } else {
                                    crypto_transform::decode_bytes(iv_raw, iv_enc)?
                                },
                                chunk_size: spec_val
                                    .get("segmentSize")
                                    .or_else(|| spec_val.get("segment_size"))
                                    .or_else(|| spec_val.get("chunkSize"))
                                    .or_else(|| spec_val.get("chunk_size"))
                                    .or_else(|| spec_val.get("blockSize"))
                                    .and_then(|v| v.as_u64())
                                    .unwrap_or(2048) as usize,
                                interval: spec_val
                                    .get("transformEvery")
                                    .or_else(|| spec_val.get("transform_every"))
                                    .or_else(|| spec_val.get("interval"))
                                    .or_else(|| spec_val.get("stride"))
                                    .or_else(|| spec_val.get("every"))
                                    .and_then(|v| v.as_u64())
                                    .unwrap_or(3) as usize,
                                target_remainder: spec_val
                                    .get("transformOffset")
                                    .or_else(|| spec_val.get("transform_offset"))
                                    .or_else(|| spec_val.get("targetRemainder"))
                                    .or_else(|| spec_val.get("target_remainder"))
                                    .or_else(|| spec_val.get("remainder"))
                                    .and_then(|v| v.as_u64())
                                    .unwrap_or(0) as usize,
                                offset: spec_val
                                    .get("byteOffset")
                                    .or_else(|| spec_val.get("offset"))
                                    .and_then(|v| v.as_u64())
                                    .unwrap_or(0),
                                only_full_chunks: spec_val
                                    .get("onlyFullChunks")
                                    .or_else(|| spec_val.get("only_full_chunks"))
                                    .and_then(|v| v.as_bool())
                                    .unwrap_or(true),
                                reset_iv_per_chunk: spec_val
                                    .get("resetIvPerChunk")
                                    .or_else(|| spec_val.get("reset_iv_per_chunk"))
                                    .and_then(|v| v.as_bool())
                                    .unwrap_or(true),
                            };
                            let bytes = crypto_transform::patterned_file_transform(
                                &in_confined,
                                &out_confined,
                                &spec,
                            )?;
                            Ok((out_confined.to_string_lossy().into_owned(), bytes))
                        })();
                        match res {
                            Ok((path, bytes)) => serde_json::json!({
                                "success": true,
                                "path": path,
                                "bytes": bytes
                            })
                            .to_string(),
                            Err(err) => serde_json::json!({
                                "success": false,
                                "error": err
                            })
                            .to_string(),
                        }
                    },
                )
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let rb_work = work_dir.clone();
        let rb_hosts = Arc::clone(&allowed_hosts);
        let rb_cap = Arc::clone(&captured);
        let rb_cap_files = Arc::clone(&captured_files);
        let rb_progress = progress.clone();
        globals
            .set(
                "__bc_file_read_bytes",
                Function::new(ctx.clone(), move |path: String, opts_json: String| -> String {
                    let res = (|| -> Result<(String, usize), String> {
                        let opts: serde_json::Value =
                            serde_json::from_str(&opts_json).unwrap_or_default();
                        let confined = confine_work_path(&rb_work, &path)?;
                        let offset = opts.get("offset").and_then(|v| v.as_u64()).unwrap_or(0);
                        let length = opts
                            .get("length")
                            .and_then(|v| v.as_u64())
                            .unwrap_or(4096)
                            .min(1024 * 1024) as usize;
                        let encoding = opts
                            .get("encoding")
                            .and_then(|v| v.as_str())
                            .unwrap_or("hex");
                        if prefer_stream && !confined.is_file() && offset <= 128 && length <= 128 {
                            let peek_cap = rb_cap_files
                                .lock()
                                .ok()
                                .and_then(|map| map.get(&confined).cloned());
                            if let Some(cap) = peek_cap
                                && host_allowed(&cap.url, &rb_hosts).is_ok()
                                && let Ok(buf) =
                                    http_client::fetch_head_bytes(&cap.url, &cap.headers, offset, length)
                            {
                                let encoded = crypto_transform::encode_bytes(&buf, encoding)?;
                                return Ok((encoded, buf.len()));
                            }
                        }
                        ensure_materialized_file(&confined, &rb_cap_files, &rb_hosts, &rb_cap, rb_progress.as_ref())?;
                        let mut f = fs::File::open(&confined).map_err(|e| e.to_string())?;
                        f.seek(SeekFrom::Start(offset)).map_err(|e| e.to_string())?;
                        let mut buf = vec![0u8; length];
                        let n = f.read(&mut buf).map_err(|e| e.to_string())?;
                        buf.truncate(n);
                        let encoded = crypto_transform::encode_bytes(&buf, encoding)?;
                        Ok((encoded, n))
                    })();
                    match res {
                        Ok((data, bytes)) => serde_json::json!({
                            "success": true,
                            "data": data,
                            "bytes": bytes
                        })
                        .to_string(),
                        Err(err) => serde_json::json!({
                            "success": false,
                            "data": "",
                            "error": err
                        })
                        .to_string(),
                    }
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let gaq_work = work_dir.clone();
        let gaq_hosts = Arc::clone(&allowed_hosts);
        let gaq_cap = Arc::clone(&captured);
        let gaq_cap_files = Arc::clone(&captured_files);
        let gaq_progress = progress.clone();
        globals
            .set(
                "__bc_gobackend_audio_quality",
                Function::new(ctx.clone(), move |file_path: String| -> String {
                    let res = (|| -> Result<serde_json::Value, String> {
                        let confined = confine_work_path(&gaq_work, &file_path)?;
                        ensure_materialized_file(&confined, &gaq_cap_files, &gaq_hosts, &gaq_cap, gaq_progress.as_ref())?;
                        let tagged = Probe::open(&confined)
                            .map_err(|e| e.to_string())?
                            .read()
                            .map_err(|e| e.to_string())?;
                        let props = tagged.properties();
                        Ok(serde_json::json!({
                            "bit_depth": props.bit_depth().unwrap_or(0),
                            "sample_rate": props.sample_rate().unwrap_or(0),
                            "duration": props.duration().as_secs(),
                            "bitrate": props.audio_bitrate().unwrap_or(0),
                            "channels": props.channels().unwrap_or(0),
                        }))
                    })();
                    match res {
                        Ok(val) => val.to_string(),
                        Err(err) => serde_json::json!({ "error": err }).to_string(),
                    }
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let ff_work = work_dir.clone();
        let ff_hosts = Arc::clone(&allowed_hosts);
        let ff_cap = Arc::clone(&captured);
        let ff_cap_files = Arc::clone(&captured_files);
        let ff_progress = progress.clone();
        globals
            .set(
                "__bc_ffmpeg_convert",
                Function::new(
                    ctx.clone(),
                    move |input_path: String, output_path: String, opts_json: String| -> String {
                        let res = (|| -> Result<String, String> {
                            let opts: serde_json::Value =
                                serde_json::from_str(&opts_json).unwrap_or_default();
                            let in_confined = confine_work_path(&ff_work, &input_path)?;
                            let out_confined = confine_work_path(&ff_work, &output_path)?;
                            ensure_materialized_file(&in_confined, &ff_cap_files, &ff_hosts, &ff_cap, ff_progress.as_ref())?;
                            let format = opts
                                .get("format")
                                .or_else(|| opts.get("container"))
                                .and_then(|v| v.as_str())
                                .map(|s| s.trim().trim_start_matches('.').to_ascii_lowercase())
                                .filter(|s| !s.is_empty())
                                .or_else(|| {
                                    out_confined
                                        .extension()
                                        .and_then(|e| e.to_str())
                                        .map(|s| s.to_ascii_lowercase())
                                })
                                .unwrap_or_else(|| "flac".into());
                            let codec = opts
                                .get("codec")
                                .or_else(|| opts.get("audioCodec"))
                                .and_then(|v| v.as_str())
                                .map(|s| s.trim().to_ascii_lowercase())
                                .unwrap_or_default();
                            const ALLOWED_FORMATS: &[&str] = &[
                                "flac", "m4a", "aac", "mp3", "opus", "ogg", "wav", "alac", "mp4",
                                "ac3", "eac3", "webm",
                            ];
                            if !ALLOWED_FORMATS.contains(&format.as_str()) {
                                return Err(format!("unsupported ffmpeg container format: {format}"));
                            }
                            if !codec.is_empty() && !ALLOWED_FORMATS.contains(&codec.as_str()) {
                                return Err(format!("unsupported ffmpeg codec: {codec}"));
                            }
                            let bitrate = opts
                                .get("bitrate")
                                .or_else(|| opts.get("bitrateKbps"))
                                .and_then(|v| v.as_u64())
                                .unwrap_or(0) as u32;
                            invoke_media_converter(&in_confined, &out_confined, &format, &codec, bitrate)?;
                            Ok(out_confined.to_string_lossy().into_owned())
                        })();
                        match res {
                            Ok(path) => serde_json::json!({
                                "success": true,
                                "path": path
                            })
                            .to_string(),
                            Err(err) => serde_json::json!({
                                "success": false,
                                "error": err
                            })
                            .to_string(),
                        }
                    },
                )
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let c_get = Arc::clone(&creds_state);
        let c_path = Arc::clone(&creds_path);
        let c_settings = settings.clone();
        globals
            .set(
                "__bc_credentials_call",
                Function::new(
                    ctx.clone(),
                    move |method: String, key: String, val: String| -> String {
                        let Ok(mut map) = c_get.lock() else {
                            return serde_json::json!({"ok": false, "found": false}).to_string();
                        };
                        match method.as_str() {
                            "get" => {
                                if let Some(v) = map.get(&key) {
                                    serde_json::json!({"ok": true, "found": true, "value": v}).to_string()
                                } else if let Some(s) = c_settings.get(&key).and_then(|v| match v {
                                    serde_json::Value::String(s) => Some(s.clone()),
                                    serde_json::Value::Number(n) => Some(n.to_string()),
                                    serde_json::Value::Bool(b) => Some(b.to_string()),
                                    _ => None,
                                }) {
                                    serde_json::json!({"ok": true, "found": true, "value": s}).to_string()
                                } else {
                                    serde_json::json!({"ok": true, "found": false}).to_string()
                                }
                            }
                            "has" => {
                                let found = map.contains_key(&key) || c_settings.get(&key).is_some();
                                serde_json::json!({"ok": true, "found": found}).to_string()
                            }
                            "set" => {
                                map.insert(key, val);
                                let ok = save_storage(&c_path, &map).is_ok();
                                serde_json::json!({"ok": ok}).to_string()
                            }
                            "remove" => {
                                map.remove(&key);
                                let ok = save_storage(&c_path, &map).is_ok();
                                serde_json::json!({"ok": ok}).to_string()
                            }
                            "clear" => {
                                map.clear();
                                let ok = save_storage(&c_path, &map).is_ok();
                                serde_json::json!({"ok": ok}).to_string()
                            }
                            "getAll" => serde_json::json!({"ok": true, "values": &*map}).to_string(),
                            _ => serde_json::json!({"ok": false}).to_string(),
                        }
                    },
                )
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        globals
            .set(
                "__bc_crypto_crypt",
                Function::new(ctx.clone(), |req_json: String| -> String {
                    let res = (|| -> Result<String, String> {
                        let req: serde_json::Value = serde_json::from_str(&req_json)
                            .map_err(|e| format!("invalid crypto JSON: {e}"))?;
                        let algo = req
                            .get("algorithm")
                            .and_then(|v| v.as_str())
                            .unwrap_or("aes-cbc")
                            .to_ascii_lowercase();
                        let encrypt = req.get("encrypt").and_then(|v| v.as_bool()).unwrap_or(false);
                        let pkcs7 = req.get("pkcs7").and_then(|v| v.as_bool()).unwrap_or(true);
                        let key = crypto_transform::decode_bytes(
                            req.get("key").and_then(|v| v.as_str()).unwrap_or(""),
                            req.get("keyEncoding").and_then(|v| v.as_str()).unwrap_or("auto"),
                        )?;
                        let iv = crypto_transform::decode_bytes(
                            req.get("iv").and_then(|v| v.as_str()).unwrap_or(""),
                            req.get("ivEncoding").and_then(|v| v.as_str()).unwrap_or("auto"),
                        )?;
                        let data = crypto_transform::decode_bytes(
                            req.get("data").and_then(|v| v.as_str()).unwrap_or(""),
                            req.get("dataEncoding").and_then(|v| v.as_str()).unwrap_or("utf8"),
                        )?;
                        let out_enc = req
                            .get("outputEncoding")
                            .and_then(|v| v.as_str())
                            .unwrap_or("utf8");
                        let out_bytes = match algo.as_str() {
                            "aes-cbc" | "aes_cbc" | "aes-128-cbc" | "aes-256-cbc" => {
                                let mut iv16 = [0u8; 16];
                                let n = iv.len().min(16);
                                iv16[..n].copy_from_slice(&iv[..n]);
                                crypto_transform::aes_cbc_crypt(&key, &iv16, &data, encrypt, pkcs7)?
                            }
                            "aes-ctr" | "aes_ctr" | "aes-128-ctr" | "aes-256-ctr" => {
                                let mut iv16 = [0u8; 16];
                                let n = iv.len().min(16);
                                iv16[..n].copy_from_slice(&iv[..n]);
                                crypto_transform::aes_ctr_crypt(&key, &iv16, &data)?
                            }
                            "blowfish-cbc" | "blowfish_cbc" | "bf-cbc" => {
                                let mut iv8 = [0u8; 8];
                                let n = iv.len().min(8);
                                iv8[..n].copy_from_slice(&iv[..n]);
                                crypto_transform::blowfish_cbc_crypt(&key, &iv8, &data, encrypt, pkcs7)?
                            }
                            "blowfish-ecb" | "blowfish_ecb" | "bf-ecb" => {
                                crypto_transform::blowfish_ecb_crypt(&key, &data, encrypt, pkcs7)?
                            }
                            other => return Err(format!("unsupported cipher: {other}")),
                        };
                        crypto_transform::encode_bytes(&out_bytes, out_enc)
                    })();
                    res.unwrap_or_default()
                })
                .map_err(|e| ExtensionError::Script(e.to_string()))?,
            )
            .map_err(|e| ExtensionError::Script(e.to_string()))?;

        globals
            .set(
                "__bc_utils_random_bytes",
                Function::new(ctx.clone(), |len: f64, enc: String| -> String {
                    let count = len.clamp(1.0, 256.0) as usize;
                    let mut buf = vec![0u8; count];
                    if getrandom::getrandom(&mut buf).is_err() {
                        return String::new();
                    }
                    crypto_transform::encode_bytes(&buf, &enc).unwrap_or_default()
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
                "__bc_utils_hmac_sha1",
                Function::new(ctx.clone(), |key_json: String, data_json: String| -> String {
                    fn decode_hmac_input(raw: &str) -> Vec<u8> {
                        match serde_json::from_str::<serde_json::Value>(raw) {
                            Ok(serde_json::Value::Array(arr)) => arr
                                .into_iter()
                                .filter_map(|v| v.as_i64().map(|n| (n & 0xff) as u8))
                                .collect(),
                            Ok(serde_json::Value::String(s)) => s.into_bytes(),
                            _ => raw.as_bytes().to_vec(),
                        }
                    }
                    type HmacSha1 = Hmac<Sha1>;
                    let key_bytes = decode_hmac_input(&key_json);
                    let data_bytes = decode_hmac_input(&data_json);
                    let mut mac = match HmacSha1::new_from_slice(&key_bytes) {
                        Ok(m) => m,
                        Err(_) => return "[]".to_string(),
                    };
                    mac.update(&data_bytes);
                    let out: Vec<u8> = mac.finalize().into_bytes().to_vec();
                    serde_json::to_string(&out).unwrap_or_else(|_| "[]".to_string())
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
                    let rem = resolve_budget.saturating_sub(started_for_budget.elapsed());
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

fn ensure_materialized_file(
    path: &Path,
    captured_files: &Arc<Mutex<BTreeMap<PathBuf, CapturedDownload>>>,
    allowed_hosts: &[String],
    main_captured: &Arc<Mutex<Option<CapturedDownload>>>,
    progress: Option<&ProgressFn>,
) -> Result<(), String> {
    if path.is_file() {
        return Ok(());
    }
    let pending = captured_files
        .lock()
        .ok()
        .and_then(|mut map| map.remove(path));
    if let Some(cap) = pending {
        host_allowed(&cap.url, allowed_hosts)?;
        let mut emit = |done: u64, total: u64| {
            if let Some(cb) = progress {
                cb(done, total);
            }
        };
        http_client::download_to_file_with_progress(&cap.url, path, &cap.headers, &mut emit)
            .map_err(|e| e.to_string())?;
        if let Ok(mut guard) = main_captured.lock() {
            *guard = None;
        }
    }
    Ok(())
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

fn parse_track_obj(obj: &serde_json::Map<String, serde_json::Value>) -> Option<JsTrackResult> {
    let id = json_str_flexible(obj.get("id"));
    let name = json_str_flexible(obj.get("name").or_else(|| obj.get("title")));
    if id.is_empty() || name.is_empty() {
        return None;
    }
    Some(JsTrackResult {
        id,
        name,
        artists: json_artists_flexible(obj.get("artists").or_else(|| obj.get("artist"))),
        album_name: json_str_flexible(obj.get("album_name").or_else(|| obj.get("albumName"))),
        album_artist: json_str_flexible(obj.get("album_artist").or_else(|| obj.get("albumArtist"))),
        duration_ms: json_u64_flexible(obj.get("duration_ms").or_else(|| obj.get("durationMs"))),
        cover_url: json_str_flexible(
            obj.get("cover_url")
                .or_else(|| obj.get("coverUrl"))
                .or_else(|| obj.get("images")),
        ),
        release_date: json_str_flexible(
            obj.get("release_date")
                .or_else(|| obj.get("releaseDate"))
                .or_else(|| obj.get("year")),
        ),
        track_number: json_u64_flexible(
            obj.get("track_number").or_else(|| obj.get("trackNumber")),
        ) as u32,
        total_tracks: json_u64_flexible(
            obj.get("total_tracks").or_else(|| obj.get("totalTracks")),
        ) as u32,
        disc_number: json_u64_flexible(
            obj.get("disc_number")
                .or_else(|| obj.get("discNumber"))
                .or_else(|| obj.get("volumeNumber")),
        ) as u32,
        total_discs: json_u64_flexible(
            obj.get("total_discs").or_else(|| obj.get("totalDiscs")),
        ) as u32,
        genre: json_str_flexible(obj.get("genre")),
        composer: json_str_flexible(obj.get("composer").or_else(|| obj.get("composers"))),
        comment: json_str_flexible(obj.get("comment")),
        album_type: json_str_flexible(obj.get("album_type").or_else(|| obj.get("albumType"))),
        label: json_str_flexible(obj.get("label")),
        copyright: json_str_flexible(obj.get("copyright")),
        upc: json_str_flexible(obj.get("upc").or_else(|| obj.get("barcode"))),
        external_urls: json_str_flexible(
            obj.get("external_urls").or_else(|| obj.get("externalUrls")).or_else(|| obj.get("url")),
        ),
        provider_id: json_str_flexible(obj.get("provider_id").or_else(|| obj.get("providerId"))),
        isrc: json_str_flexible(obj.get("isrc")),
        item_type: json_str_flexible(obj.get("item_type").or_else(|| obj.get("type"))),
        quality_label: json_str_flexible(
            obj.get("quality_label").or_else(|| obj.get("audio_quality")),
        ),
        max_bit_depth: json_u64_flexible(obj.get("max_bit_depth")) as u32,
        max_sampling_rate: json_f64_flexible(obj.get("max_sampling_rate")),
        hires: obj.get("hires").and_then(|v| v.as_bool()).unwrap_or(false),
        audio_modes: match obj.get("audio_modes").or_else(|| obj.get("audioModes")) {
            Some(serde_json::Value::String(s)) => s.trim().to_string(),
            Some(serde_json::Value::Array(arr)) => arr
                .iter()
                .filter_map(|v| v.as_str().map(str::trim))
                .filter(|s| !s.is_empty())
                .collect::<Vec<_>>()
                .join(","),
            _ => String::new(),
        },
        has_atmos: obj
            .get("has_atmos")
            .or_else(|| obj.get("hasAtmos"))
            .and_then(|v| v.as_bool())
            .unwrap_or(false),
    })
}

fn parse_track_array(val: Option<&serde_json::Value>) -> Vec<JsTrackResult> {
    let Some(arr) = val.and_then(|v| v.as_array()) else {
        return Vec::new();
    };
    arr.iter()
        .filter_map(|v| v.as_object().and_then(parse_track_obj))
        .collect()
}

fn normalize_item_type(raw: &str, obj: &serde_json::Map<String, serde_json::Value>) -> String {
    let t = raw.trim().to_ascii_lowercase();
    match t.as_str() {
        "track" | "song" => "track".into(),
        "album" | "single" | "ep" | "compilation" => "album".into(),
        "artist" => "artist".into(),
        "playlist" => "playlist".into(),
        "" => {
            if obj.contains_key("album_type")
                || (obj.contains_key("total_tracks") && !obj.contains_key("duration_ms") && !obj.contains_key("owner"))
            {
                "album".into()
            } else if obj.contains_key("image_url") && !obj.contains_key("artists") {
                "artist".into()
            } else if obj.contains_key("owner") {
                "playlist".into()
            } else {
                "track".into()
            }
        }
        other => other.to_string(),
    }
}

fn parse_catalog_item_obj(obj: &serde_json::Map<String, serde_json::Value>) -> Option<JsCatalogItem> {
    let id = json_str_flexible(obj.get("id"));
    let name = json_str_flexible(obj.get("name").or_else(|| obj.get("title")));
    if id.is_empty() || name.is_empty() {
        return None;
    }
    let raw_type = json_str_flexible(obj.get("item_type").or_else(|| obj.get("type")));
    let item_type = normalize_item_type(&raw_type, obj);
    let track = if item_type == "track" {
        parse_track_obj(obj)
    } else {
        None
    };
    let owner = json_str_flexible(obj.get("owner").or_else(|| obj.get("curatorName")));
    let artists = {
        let a = json_artists_flexible(obj.get("artists").or_else(|| obj.get("artist")));
        if a.is_empty() { owner.clone() } else { a }
    };
    Some(JsCatalogItem {
        id,
        item_type,
        name,
        artists,
        owner,
        album_name: json_str_flexible(obj.get("album_name").or_else(|| obj.get("albumName"))),
        album_id: json_str_flexible(obj.get("album_id").or_else(|| obj.get("albumId"))),
        cover_url: json_str_flexible(
            obj.get("cover_url")
                .or_else(|| obj.get("coverUrl"))
                .or_else(|| obj.get("image_url"))
                .or_else(|| obj.get("cover"))
                .or_else(|| obj.get("images")),
        ),
        featured_cover_url: json_str_flexible(obj.get("featured_cover_url")),
        release_date: json_str_flexible(
            obj.get("release_date").or_else(|| obj.get("releaseDate")),
        ),
        total_tracks: json_u64_flexible(
            obj.get("total_tracks").or_else(|| obj.get("totalTracks")),
        ) as u32,
        album_type: json_str_flexible(obj.get("album_type").or_else(|| obj.get("albumType"))),
        description: json_str_flexible(obj.get("description")),
        external_urls: json_str_flexible(
            obj.get("external_urls").or_else(|| obj.get("url")),
        ),
        provider_id: json_str_flexible(obj.get("provider_id")),
        duration_ms: json_u64_flexible(obj.get("duration_ms").or_else(|| obj.get("durationMs"))),
        track,
    })
}

fn parse_track_results(val: &serde_json::Value) -> Result<Vec<JsTrackResult>, ExtensionError> {
    let arr = val.as_array().ok_or_else(|| {
        ExtensionError::Script("extension search did not return an array".into())
    })?;
    Ok(arr
        .iter()
        .filter_map(|v| v.as_object().and_then(parse_track_obj))
        .collect())
}

fn resolve_manifest_search_filter<'a>(declared: &'a [String], requested: &'a str) -> &'a str {
    let norm = requested.trim().to_ascii_lowercase();
    match norm.as_str() {
        "" | "all" => "all",
        "track" | "tracks" | "song" | "songs" => {
            if declared.iter().any(|f| f.eq_ignore_ascii_case("tracks")) {
                "tracks"
            } else if declared.iter().any(|f| f.eq_ignore_ascii_case("songs")) {
                "songs"
            } else {
                "track"
            }
        }
        "album" | "albums" => {
            if declared.iter().any(|f| f.eq_ignore_ascii_case("album")) {
                "album"
            } else {
                "albums"
            }
        }
        "artist" | "artists" => {
            if declared.iter().any(|f| f.eq_ignore_ascii_case("artist")) {
                "artist"
            } else {
                "artists"
            }
        }
        "playlist" | "playlists" => {
            if declared.iter().any(|f| f.eq_ignore_ascii_case("playlist")) {
                "playlist"
            } else {
                "playlists"
            }
        }
        _ => requested,
    }
}

/// Execute `customSearch` or `searchTracks` on an installed extension.
pub fn search_tracks(
    ext_dir: &Path,
    settings_json: &str,
    query: &str,
    filter: &str,
    limit: usize,
) -> Result<Vec<JsTrackResult>, ExtensionError> {
    let manifest_filter = {
        let (manifest, _) = load_manifest_and_code(ext_dir)?;
        let declared: Vec<String> = manifest
            .get("searchBehavior")
            .and_then(|sb| sb.get("filters"))
            .and_then(|arr| arr.as_array())
            .map(|arr| {
                arr.iter()
                    .filter_map(|item| item.get("id").and_then(|v| v.as_str()).map(str::to_string))
                    .collect()
            })
            .unwrap_or_default();
        if filter.eq_ignore_ascii_case("track")
            && !declared.iter().any(|f| f == "track")
            && declared.iter().any(|f| f == "tracks")
        {
            "tracks"
        } else {
            filter
        }
    };
    let work_dir = ext_dir.join(".work");
    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, logs| {
        let q_json = serde_json::to_string(query).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let f_json = serde_json::to_string(manifest_filter).map_err(|e| ExtensionError::Script(e.to_string()))?;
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

/// Verify track availability via `ext.checkAvailability` when implemented by the extension.
pub fn check_availability(
    ext_dir: &Path,
    settings_json: &str,
    work_dir: &Path,
    track_id: &str,
    quality: &str,
    request: &JsResolveRequest,
) -> Result<JsAvailabilityResult, ExtensionError> {
    run_in_vm(ext_dir, settings_json, work_dir, true, |ctx, _, _, _| {
        let req_json =
            serde_json::to_string(request).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let tid_json =
            serde_json::to_string(track_id.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let qual_json =
            serde_json::to_string(quality.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                if (typeof ext.checkAvailability !== 'function') {{
                    return JSON.stringify({{ available: true, track_id: {tid_json}, reason: '' }});
                }}
                var req = {req_json};
                var rawTrackId = {tid_json};
                var avail = ext.checkAvailability(req.isrc || '', req.name || '', req.artists || '', {{
                    duration_ms: Number(req.duration_ms || 0),
                    quality: {qual_json},
                    allowFallback: req.allow_fallback !== false,
                    track: req,
                    qobuz_id: rawTrackId,
                    tidal_id: rawTrackId,
                    deezer_id: rawTrackId,
                    spotify_id: rawTrackId
                }});
                if (!avail) {{
                    return JSON.stringify({{ available: false, track_id: '', reason: 'Track unavailable on extension' }});
                }}
                return JSON.stringify({{
                    available: !!avail.available,
                    track_id: String(avail.track_id || avail.trackId || rawTrackId || ''),
                    reason: String(avail.reason || '')
                }});
            }})()
            "#
        );
        let val = eval_json(ctx, &script)?;
        Ok(JsAvailabilityResult {
            available: val.get("available").and_then(|v| v.as_bool()).unwrap_or(false),
            track_id: json_str_flexible(val.get("track_id")),
            reason: json_str_flexible(val.get("reason")),
        })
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
    resolve_audio_with_progress(ext_dir, settings_json, work_dir, track_id, quality, request, prefer_stream, None)
}

/// Resolve an extension track with optional progress reporting `(done, total)`.
#[allow(clippy::too_many_arguments)]
pub fn resolve_audio_with_progress(
    ext_dir: &Path,
    settings_json: &str,
    work_dir: &Path,
    track_id: &str,
    quality: &str,
    request: &JsResolveRequest,
    prefer_stream: bool,
    progress: Option<ProgressFn>,
) -> Result<JsResolvedAudio, ExtensionError> {
    let job_seq = JOB_SEQ.fetch_add(1, Ordering::Relaxed);
    let job_stem = format!("track-{}-{job_seq}", std::process::id());
    let fallback_progress = progress.clone();
    run_in_vm_with_progress(ext_dir, settings_json, work_dir, prefer_stream, progress, |ctx, captured, session_client, _logs| {
        let req_json =
            serde_json::to_string(request).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let tid_json =
            serde_json::to_string(track_id.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let qual_json =
            serde_json::to_string(quality.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let out_path_json = serde_json::to_string(
            work_dir.join(format!("{job_stem}.flac")).to_string_lossy().as_ref(),
        )
        .map_err(|e| ExtensionError::Script(e.to_string()))?;

        let hosts_snapshot = {
            let (manifest, _) = load_manifest_and_code(ext_dir)?;
            let user_settings: serde_json::Value = if settings_json.trim().is_empty() {
                serde_json::json!({})
            } else {
                serde_json::from_str(settings_json).unwrap_or_default()
            };
            let merged = merge_manifest_settings(&manifest, &user_settings);
            build_allowed_hosts(&manifest, &merged)
        };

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
                        allowFallback: req.allow_fallback !== false,
                        track: req,
                        qobuz_id: rawTrackId,
                        tidal_id: rawTrackId,
                        deezer_id: rawTrackId,
                        spotify_id: rawTrackId
                    }});
                    if (avail && avail.available && (avail.track_id || avail.trackId || trackId)) {{
                        trackId = String(avail.track_id || avail.trackId || trackId);
                        preparedContext = avail.prepared_context || avail.preparedContext || avail.context || {{}};
                    }} else if (!rawTrackId) {{
                        return JSON.stringify({{
                            success: false,
                            error_type: 'not_found',
                            error_message: (avail && avail.reason) ? avail.reason : 'Track unavailable on extension'
                        }});
                    }}
                }}
                var dlOpts = {{
                    preparedContext: preparedContext,
                    prepared_context: preparedContext,
                    context: preparedContext,
                    allowFallback: req.allow_fallback !== false,
                    preferStream: {prefer_stream_js}
                }};
                var res = null;
                if (typeof ext.download === 'function') {{
                    res = ext.download(trackId, {qual_json}, {out_path_json}, function(p) {{ __bc_progress(Number(p) || 0); }}, dlOpts);
                }} else if (typeof ext.getDownloadUrl === 'function') {{
                    res = ext.getDownloadUrl(trackId, {qual_json}, dlOpts);
                }} else if ({prefer_stream_js} && typeof ext.getPreviewUrl === 'function') {{
                    res = ext.getPreviewUrl(trackId, {qual_json}, dlOpts);
                }} else {{
                    throw new Error('extension does not implement download()');
                }}
                res = res || {{}};
                if (typeof res === 'string') {{
                    res = {{ success: true, stream_url: res }};
                }}
                if (res.success === undefined && (res.download_url || res.downloadUrl || res.stream_url || res.streamUrl || res.preview_url || res.url || res.file_path)) {{
                    res.success = true;
                }}
                res.__resolved_track_id = trackId;
                return JSON.stringify(res);
            }})()
            "#,
            prefer_stream_js = if prefer_stream { "true" } else { "false" }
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
            let err_upper = err_msg.to_ascii_uppercase();
            if err_type == "verification_required"
                || err_upper.contains("VERIFY_REQUIRED")
                || err_upper.contains("VERIFICATION_REQUIRED")
                || err_upper.contains("SESSION_INVALID")
            {
                let auth_url = session_client
                    .and_then(|sc| {
                        let url = sc.last_auth_url();
                        let _ = sc.invalidate_session();
                        url
                    })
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
                    ..Default::default()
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
        let title = json_str_flexible(val.get("title"));
        let artist = json_str_flexible(val.get("artist"));
        let album = json_str_flexible(val.get("album"));
        let album_artist = json_str_flexible(val.get("album_artist"));
        let track_number = json_u64_flexible(val.get("track_number")) as u32;
        let total_tracks = json_u64_flexible(val.get("total_tracks")) as u32;
        let disc_number = json_u64_flexible(val.get("disc_number")) as u32;
        let total_discs = json_u64_flexible(val.get("total_discs")) as u32;
        let release_date = json_str_flexible(val.get("release_date"));
        let cover_url = json_str_flexible(val.get("cover_url"));
        let genre = json_str_flexible(val.get("genre"));
        let composer = json_str_flexible(val.get("composer"));
        let comment = json_str_flexible(val.get("comment"));
        let album_type = json_str_flexible(val.get("album_type"));
        let label = json_str_flexible(val.get("label"));
        let copyright = json_str_flexible(val.get("copyright"));
        let upc = json_str_flexible(val.get("upc"));
        let external_urls = json_str_flexible(val.get("external_urls").or_else(|| val.get("url")));
        let provider_id = json_str_flexible(val.get("provider_id"));
        let isrc = json_str_flexible(val.get("isrc"));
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

        let returned_url = json_str_flexible(
            val.get("stream_url")
                .or_else(|| val.get("streamUrl"))
                .or_else(|| val.get("download_url"))
                .or_else(|| val.get("downloadUrl"))
                .or_else(|| val.get("preview_url"))
                .or_else(|| val.get("previewUrl"))
                .or_else(|| val.get("url")),
        );
        let returned_headers: BTreeMap<String, String> = val
            .get("headers")
            .and_then(|v| serde_json::from_value(v.clone()).ok())
            .unwrap_or_default();

        let cap = captured.lock().ok().and_then(|g| g.clone()).or_else(|| {
            if !returned_url.is_empty() && host_allowed(&returned_url, &hosts_snapshot).is_ok() {
                Some(CapturedDownload {
                    url: returned_url.clone(),
                    headers: returned_headers.clone(),
                })
            } else {
                None
            }
        });
        let mut file_path = file_path;
        let mut file_exists = !file_path.is_empty() && Path::new(&file_path).is_file();

        if !prefer_stream && !file_exists && let Some(ref transfer) = cap {
            host_allowed(&transfer.url, &hosts_snapshot).map_err(ExtensionError::Network)?;
            let ext_suffix = if raw_ext.is_empty() { "flac" } else { raw_ext.as_str() };
            let dest = work_dir.join(format!("{job_stem}.{ext_suffix}"));
            let mut emit = |done: u64, total: u64| {
                if let Some(ref cb) = fallback_progress {
                    cb(done, total);
                }
            };
            http_client::download_to_file_with_progress(&transfer.url, &dest, &transfer.headers, &mut emit)?;
            file_path = dest.to_string_lossy().into_owned();
            file_exists = dest.is_file();
        }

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
                album_artist,
                track_number,
                total_tracks,
                disc_number,
                total_discs,
                release_date,
                cover_url,
                genre,
                composer,
                comment,
                album_type,
                label,
                copyright,
                upc,
                external_urls,
                provider_id,
                isrc,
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
                album_artist,
                track_number,
                total_tracks,
                disc_number,
                total_discs,
                release_date,
                cover_url,
                genre,
                composer,
                comment,
                album_type,
                label,
                copyright,
                upc,
                external_urls,
                provider_id,
                isrc,
            });
        }

        Err(ExtensionError::Script(
            "extension reported success without stream URL or output file".into(),
        ))
    })
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct JsActionResult {
    pub ok: bool,
    #[serde(default)]
    pub message: String,
    #[serde(default)]
    pub session_cleared: bool,
    #[serde(default)]
    pub cache_cleared: bool,
}

/// Execute `customSearch` returning heterogeneous catalog results (tracks, albums, artists, playlists).
pub fn search_catalog(
    ext_dir: &Path,
    settings_json: &str,
    query: &str,
    filter: &str,
    limit: usize,
    offset: usize,
) -> Result<Vec<JsCatalogItem>, ExtensionError> {
    let (manifest, _) = load_manifest_and_code(ext_dir)?;
    let declared: Vec<String> = manifest
        .get("searchBehavior")
        .and_then(|sb| sb.get("filters"))
        .and_then(|arr| arr.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|item| item.get("id").and_then(|v| v.as_str()).map(str::to_string))
                .collect()
        })
        .unwrap_or_default();
    let manifest_filter = resolve_manifest_search_filter(&declared, filter);
    let work_dir = ext_dir.join(".work");
    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, logs| {
        let q_json = serde_json::to_string(query).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let f_json = serde_json::to_string(manifest_filter).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                var items = [];
                if (typeof ext.customSearch === 'function') {{
                    items = ext.customSearch({q_json}, {{ filter: {f_json} || 'all', limit: {limit}, offset: {offset} }}) || [];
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
        let arr = val.as_array().ok_or_else(|| {
            ExtensionError::Script("extension search did not return an array".into())
        })?;
        let items: Vec<JsCatalogItem> = arr
            .iter()
            .filter_map(|v| v.as_object().and_then(parse_catalog_item_obj))
            .collect();
        if items.is_empty()
            && let Ok(guard) = logs.lock()
            && let Some((_, err_msg)) = guard.iter().rev().find(|(lvl, _)| lvl == "error")
        {
            return Err(ExtensionError::Script(err_msg.clone()));
        }
        Ok(items)
    })
}

fn parse_album_detail_value(val: &serde_json::Value, fallback_tracks: &[serde_json::Value]) -> Option<JsAlbumDetail> {
    let obj = val.as_object()?;
    let id = json_str_flexible(obj.get("id"));
    let name = json_str_flexible(obj.get("name").or_else(|| obj.get("title")));
    if name.is_empty() && id.is_empty() {
        return None;
    }
    let tracks = {
        let own = parse_track_array(obj.get("tracks"));
        if own.is_empty() && !fallback_tracks.is_empty() {
            fallback_tracks
                .iter()
                .filter_map(|v| v.as_object().and_then(parse_track_obj))
                .collect()
        } else {
            own
        }
    };
    Some(JsAlbumDetail {
        id,
        name,
        artists: json_artists_flexible(obj.get("artists").or_else(|| obj.get("artist"))),
        artist_id: json_str_flexible(obj.get("artist_id").or_else(|| obj.get("artistId"))),
        cover_url: json_str_flexible(
            obj.get("cover_url")
                .or_else(|| obj.get("coverUrl"))
                .or_else(|| obj.get("images")),
        ),
        release_date: json_str_flexible(obj.get("release_date").or_else(|| obj.get("releaseDate"))),
        total_tracks: json_u64_flexible(
            obj.get("total_tracks").or_else(|| obj.get("totalTracks")),
        ) as u32,
        album_type: json_str_flexible(obj.get("album_type").or_else(|| obj.get("albumType"))),
        label: json_str_flexible(obj.get("label")),
        copyright: json_str_flexible(obj.get("copyright")),
        genre: json_str_flexible(obj.get("genre")),
        description: json_str_flexible(obj.get("description")),
        external_urls: json_str_flexible(obj.get("external_urls").or_else(|| obj.get("album_url"))),
        provider_id: json_str_flexible(obj.get("provider_id")),
        tracks,
    })
}

fn parse_playlist_detail_value(val: &serde_json::Value, fallback_tracks: &[serde_json::Value]) -> Option<JsPlaylistDetail> {
    let obj = val.as_object()?;
    let id = json_str_flexible(obj.get("id"));
    let name = json_str_flexible(obj.get("name").or_else(|| obj.get("title")));
    if name.is_empty() && id.is_empty() {
        return None;
    }
    let tracks = {
        let own = parse_track_array(obj.get("tracks"));
        if own.is_empty() && !fallback_tracks.is_empty() {
            fallback_tracks
                .iter()
                .filter_map(|v| v.as_object().and_then(parse_track_obj))
                .collect()
        } else {
            own
        }
    };
    Some(JsPlaylistDetail {
        id,
        name,
        description: json_str_flexible(obj.get("description")),
        owner: json_str_flexible(obj.get("owner").or_else(|| obj.get("artists"))),
        cover_url: json_str_flexible(
            obj.get("cover_url")
                .or_else(|| obj.get("cover"))
                .or_else(|| obj.get("images")),
        ),
        total_tracks: json_u64_flexible(
            obj.get("total_tracks").or_else(|| obj.get("totalTracks")),
        ) as u32,
        external_urls: json_str_flexible(obj.get("external_urls")),
        provider_id: json_str_flexible(obj.get("provider_id")),
        tracks,
    })
}

fn parse_artist_detail_value(val: &serde_json::Value) -> Option<JsArtistDetail> {
    let obj = val.as_object()?;
    let id = json_str_flexible(obj.get("id"));
    let name = json_str_flexible(obj.get("name"));
    if id.is_empty() && name.is_empty() {
        return None;
    }
    let albums = obj
        .get("albums")
        .and_then(|v| v.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|v| {
                    let mut item = v.as_object().and_then(parse_catalog_item_obj)?;
                    if item.item_type.is_empty() || item.item_type == "track" {
                        item.item_type = "album".into();
                    }
                    Some(item)
                })
                .collect()
        })
        .unwrap_or_default();
    Some(JsArtistDetail {
        id,
        name,
        image_url: json_str_flexible(obj.get("image_url").or_else(|| obj.get("images"))),
        header_image: json_str_flexible(obj.get("header_image")),
        external_urls: json_str_flexible(obj.get("external_urls").or_else(|| obj.get("artist_url"))),
        provider_id: json_str_flexible(obj.get("provider_id")),
        albums,
        albums_next: json_str_flexible(obj.get("albums_next")),
        top_tracks: parse_track_array(obj.get("top_tracks").or_else(|| obj.get("topTracks"))),
    })
}

/// Fetch `getHomeFeed()` from an installed extension.
pub fn get_home_feed(ext_dir: &Path, settings_json: &str) -> Result<JsHomeFeed, ExtensionError> {
    let work_dir = ext_dir.join(".work");
    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, _| {
        let script = r#"
            (function() {
                var ext = globalThis.__bcExtension;
                if (typeof ext.getHomeFeed !== 'function') {
                    return JSON.stringify({ success: false, error: 'extension does not implement getHomeFeed', sections: [] });
                }
                var res = ext.getHomeFeed();
                if (!res || typeof res !== 'object') {
                    return JSON.stringify({ success: false, error: 'empty home feed', sections: [] });
                }
                return JSON.stringify(res);
            })()
        "#;
        let val = eval_json(ctx, script)?;
        let sections: Vec<JsHomeSection> = val
            .get("sections")
            .and_then(|v| v.as_array())
            .map(|arr| {
                arr.iter()
                    .filter_map(|sec| {
                        let sobj = sec.as_object()?;
                        let title = json_str_flexible(sobj.get("title"));
                        if title.is_empty() {
                            return None;
                        }
                        let items = sobj
                            .get("items")
                            .and_then(|v| v.as_array())
                            .map(|items_arr| {
                                items_arr
                                    .iter()
                                    .filter_map(|item| item.as_object().and_then(parse_catalog_item_obj))
                                    .collect::<Vec<_>>()
                            })
                            .unwrap_or_default();
                        if items.is_empty() {
                            return None;
                        }
                        Some(JsHomeSection {
                            uri: json_str_flexible(sobj.get("uri")),
                            title,
                            layout: json_str_flexible(sobj.get("layout")),
                            items,
                        })
                    })
                    .collect()
            })
            .unwrap_or_default();
        Ok(JsHomeFeed {
            success: val.get("success").and_then(|v| v.as_bool()).unwrap_or(!sections.is_empty()),
            greeting: json_str_flexible(val.get("greeting")),
            error: json_str_flexible(val.get("error")),
            sections,
        })
    })
}

/// Fetch full track metadata via `ext.getTrack(trackId)`.
pub fn get_track(
    ext_dir: &Path,
    settings_json: &str,
    track_id: &str,
) -> Result<JsTrackResult, ExtensionError> {
    let work_dir = ext_dir.join(".work");
    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, _| {
        let id_json = serde_json::to_string(track_id.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                if (typeof ext.getTrack !== 'function') {{
                    throw new Error('extension does not implement getTrack');
                }}
                var res = ext.getTrack({id_json});
                return JSON.stringify(res || null);
            }})()
            "#
        );
        let val = eval_json(ctx, &script)?;
        val.get("track")
            .and_then(|v| v.as_object())
            .or_else(|| val.as_object())
            .and_then(parse_track_obj)
            .ok_or_else(|| ExtensionError::Script("Track not found on extension".into()))
    })
}

/// Fetch album metadata and tracklist via `ext.getAlbum(albumId)`.
pub fn get_album(
    ext_dir: &Path,
    settings_json: &str,
    album_id: &str,
) -> Result<JsAlbumDetail, ExtensionError> {
    let work_dir = ext_dir.join(".work");
    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, _| {
        let id_json = serde_json::to_string(album_id.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                if (typeof ext.getAlbum !== 'function') {{
                    throw new Error('extension does not implement getAlbum');
                }}
                var res = ext.getAlbum({id_json});
                return JSON.stringify(res || null);
            }})()
            "#
        );
        let val = eval_json(ctx, &script)?;
        parse_album_detail_value(&val, &[])
            .ok_or_else(|| ExtensionError::Script("Album not found on extension".into()))
    })
}

/// Fetch artist page metadata, top tracks, and discography via `ext.getArtist(artistId)`.
pub fn get_artist(
    ext_dir: &Path,
    settings_json: &str,
    artist_id: &str,
) -> Result<JsArtistDetail, ExtensionError> {
    let work_dir = ext_dir.join(".work");
    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, _| {
        let id_json = serde_json::to_string(artist_id.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                if (typeof ext.getArtist !== 'function') {{
                    throw new Error('extension does not implement getArtist');
                }}
                var res = ext.getArtist({id_json});
                return JSON.stringify(res || null);
            }})()
            "#
        );
        let val = eval_json(ctx, &script)?;
        parse_artist_detail_value(&val)
            .ok_or_else(|| ExtensionError::Script("Artist not found on extension".into()))
    })
}

/// Fetch playlist metadata and tracks via `ext.getPlaylist(playlistId)`.
pub fn get_playlist(
    ext_dir: &Path,
    settings_json: &str,
    playlist_id: &str,
) -> Result<JsPlaylistDetail, ExtensionError> {
    let work_dir = ext_dir.join(".work");
    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, _| {
        let id_json = serde_json::to_string(playlist_id.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                if (typeof ext.getPlaylist !== 'function') {{
                    throw new Error('extension does not implement getPlaylist');
                }}
                var res = ext.getPlaylist({id_json});
                return JSON.stringify(res || null);
            }})()
            "#
        );
        let val = eval_json(ctx, &script)?;
        parse_playlist_detail_value(&val, &[])
            .ok_or_else(|| ExtensionError::Script("Playlist not found on extension".into()))
    })
}

/// Handle a provider URL via `ext.handleUrl(url)` / `ext.handleURL(url)`.
pub fn handle_url(
    ext_dir: &Path,
    settings_json: &str,
    url: &str,
) -> Result<JsUrlHandleResult, ExtensionError> {
    let work_dir = ext_dir.join(".work");
    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, _| {
        let url_json = serde_json::to_string(url.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                var fn = typeof ext.handleUrl === 'function' ? ext.handleUrl : (typeof ext.handleURL === 'function' ? ext.handleURL : null);
                if (!fn) {{
                    return JSON.stringify({{ success: false, error: 'extension does not implement handleUrl' }});
                }}
                var res = fn({url_json});
                return JSON.stringify(res || {{ success: false, error: 'empty URL response' }});
            }})()
            "#
        );
        let val = eval_json(ctx, &script)?;
        let item_type = json_str_flexible(val.get("type").or_else(|| val.get("item_type"))).to_ascii_lowercase();
        let top_tracks = val
            .get("tracks")
            .and_then(|v| v.as_array())
            .cloned()
            .unwrap_or_default();
        let track = val
            .get("track")
            .and_then(|v| v.as_object())
            .and_then(parse_track_obj);
        let album = val
            .get("album")
            .and_then(|v| parse_album_detail_value(v, &top_tracks))
            .or_else(|| {
                if item_type == "album" {
                    parse_album_detail_value(&val, &top_tracks)
                } else {
                    None
                }
            });
        let artist = val
            .get("artist")
            .and_then(parse_artist_detail_value)
            .or_else(|| {
                if item_type == "artist" {
                    parse_artist_detail_value(&val)
                } else {
                    None
                }
            });
        let playlist = val
            .get("playlist")
            .and_then(|v| parse_playlist_detail_value(v, &top_tracks))
            .or_else(|| {
                if item_type == "playlist" {
                    parse_playlist_detail_value(&val, &top_tracks)
                } else {
                    None
                }
            });
        let has_entity = track.is_some() || album.is_some() || artist.is_some() || playlist.is_some();
        let explicit_success = val.get("success").and_then(|v| v.as_bool());
        Ok(JsUrlHandleResult {
            success: explicit_success.unwrap_or(has_entity),
            error: json_str_flexible(val.get("error")),
            item_type,
            track,
            album,
            artist,
            playlist,
        })
    })
}

/// Fetch lyrics from a `lyrics_provider` extension via `ext.fetchLyrics` or `ext.getLyrics`.
pub fn fetch_lyrics(
    ext_dir: &Path,
    settings_json: &str,
    track_name: &str,
    artist_name: &str,
    album_name: &str,
    duration_sec: u64,
    isrc: &str,
) -> Result<Option<JsLyricsResult>, ExtensionError> {
    let work_dir = ext_dir.join(".work");
    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, _| {
        let track_json = serde_json::to_string(track_name.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let artist_json = serde_json::to_string(artist_name.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let album_json = serde_json::to_string(album_name.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let isrc_json = serde_json::to_string(isrc.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                var res = null;
                if (typeof ext.fetchLyrics === 'function') {{
                    res = ext.fetchLyrics({track_json}, {artist_json}, {album_json}, {duration_sec});
                }} else if (typeof ext.getLyrics === 'function') {{
                    if (ext.getLyrics.length <= 1) {{
                        res = ext.getLyrics({{
                            track_name: {track_json},
                            artist_name: {artist_json},
                            album_name: {album_json},
                            duration_sec: {duration_sec},
                            isrc: {isrc_json}
                        }});
                    }} else {{
                        res = ext.getLyrics({track_json}, {artist_json}, {album_json}, {duration_sec}, {isrc_json});
                    }}
                }} else {{
                    return JSON.stringify(null);
                }}
                return JSON.stringify(res || null);
            }})()
            "#
        );
        let val = eval_json(ctx, &script)?;
        if val.is_null() {
            return Ok(None);
        }
        let Some(obj) = val.as_object() else {
            return Ok(None);
        };
        let lines: Vec<JsLyricsLine> = obj
            .get("lines")
            .and_then(|v| v.as_array())
            .map(|arr| {
                arr.iter()
                    .filter_map(|item| {
                        let lo = item.as_object()?;
                        let start_ms = lo
                            .get("startTimeMs")
                            .or_else(|| lo.get("start_time_ms"))
                            .and_then(|v| v.as_i64().or_else(|| v.as_f64().map(|f| f.round() as i64)))
                            .unwrap_or(-1);
                        let end_ms = lo
                            .get("endTimeMs")
                            .or_else(|| lo.get("end_time_ms"))
                            .and_then(|v| v.as_i64().or_else(|| v.as_f64().map(|f| f.round() as i64)))
                            .unwrap_or(-1);
                        let words = json_str_flexible(lo.get("words").or_else(|| lo.get("text")));
                        if words.is_empty() && start_ms < 0 {
                            return None;
                        }
                        Some(JsLyricsLine {
                            start_time_ms: start_ms,
                            end_time_ms: end_ms,
                            words,
                        })
                    })
                    .collect()
            })
            .unwrap_or_default();
        let plain_lyrics = json_str_flexible(obj.get("plainLyrics").or_else(|| obj.get("plain_lyrics")));
        if lines.is_empty() && plain_lyrics.is_empty() {
            return Ok(None);
        }
        Ok(Some(JsLyricsResult {
            sync_type: json_str_flexible(obj.get("syncType").or_else(|| obj.get("sync_type"))),
            instrumental: obj.get("instrumental").and_then(|v| v.as_bool()).unwrap_or(false),
            plain_lyrics,
            provider: json_str_flexible(obj.get("provider")),
            lines,
        }))
    })
}

/// Execute a manifest setting action (`test_button`, `logout_button`, `clear_cache`, or custom JS handler).
pub fn run_action(
    ext_dir: &Path,
    settings_json: &str,
    action_name: &str,
    setting_key: &str,
) -> Result<JsActionResult, ExtensionError> {
    let action_norm = action_name.trim().to_ascii_lowercase();
    let key_norm = setting_key.trim().to_ascii_lowercase();
    let work_dir = ext_dir.join(".work");

    if action_norm == "clear_cache" || key_norm == "clear_cache" {
        let storage_file = ext_dir.join(STORAGE_FILE_NAME);
        if storage_file.is_file() {
            let _ = fs::remove_file(&storage_file);
        }
        if work_dir.is_dir() {
            let _ = fs::remove_dir_all(&work_dir);
        }
        let js_msg = run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, _| {
            let script = r#"
                (function() {
                    var ext = globalThis.__bcExtension;
                    if (ext && typeof ext.clearCache === 'function') {
                        var res = ext.clearCache();
                        return JSON.stringify(res || { success: true });
                    }
                    return JSON.stringify({ success: true });
                })()
            "#;
            eval_json(ctx, script)
        })
        .ok()
        .and_then(|v| v.get("message").and_then(|m| m.as_str()).map(str::to_string))
        .unwrap_or_else(|| "Extension cache cleared".into());
        return Ok(JsActionResult {
            ok: true,
            message: js_msg,
            session_cleared: false,
            cache_cleared: true,
        });
    }

    if action_norm == "logout_button" || action_norm == "logout" || key_norm == "logout" {
        let creds_file = ext_dir.join(CREDENTIALS_FILE_NAME);
        if creds_file.is_file() {
            let _ = fs::remove_file(&creds_file);
        }
        let (manifest, _) = load_manifest_and_code(ext_dir)?;
        if let Some(cfg) = SignedSessionConfig::from_manifest(&manifest, None)
            && let Ok(sc) = SignedSessionClient::new(ext_dir, cfg)
        {
            let _ = sc.clear();
        }
        let js_msg = run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, _| {
            let script = r#"
                (function() {
                    var ext = globalThis.__bcExtension;
                    if (ext && typeof ext.logout === 'function') {
                        var res = ext.logout();
                        return JSON.stringify(res || { success: true });
                    }
                    return JSON.stringify({ success: true });
                })()
            "#;
            eval_json(ctx, script)
        })
        .ok()
        .and_then(|v| v.get("message").and_then(|m| m.as_str()).map(str::to_string))
        .unwrap_or_else(|| "Signed out and cleared credentials".into());
        return Ok(JsActionResult {
            ok: true,
            message: js_msg,
            session_cleared: true,
            cache_cleared: false,
        });
    }

    run_in_vm(ext_dir, settings_json, &work_dir, true, |ctx, _, _, _| {
        let act_json = serde_json::to_string(action_name.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let key_json = serde_json::to_string(setting_key.trim()).map_err(|e| ExtensionError::Script(e.to_string()))?;
        let script = format!(
            r#"
            (function() {{
                var ext = globalThis.__bcExtension;
                var act = {act_json};
                var key = {key_json};
                var res = null;
                if (act && typeof ext[act] === 'function') {{
                    res = ext[act](key);
                }} else if (typeof ext.onSettingsAction === 'function') {{
                    res = ext.onSettingsAction(key || act, act);
                }} else if ((act === 'test_button' || act === 'test' || key.indexOf('test') >= 0) && typeof ext.testConnection === 'function') {{
                    res = ext.testConnection();
                }} else if ((act === 'test_button' || act === 'test' || key.indexOf('test') >= 0) && typeof ext.test === 'function') {{
                    res = ext.test();
                }} else {{
                    return JSON.stringify({{ ok: false, message: 'Action handler not found on extension: ' + (act || key) }});
                }}
                if (typeof res === 'boolean') {{
                    return JSON.stringify({{ ok: res, message: res ? 'Success' : 'Action failed' }});
                }}
                if (typeof res === 'string') {{
                    return JSON.stringify({{ ok: true, message: res }});
                }}
                res = res || {{}};
                var ok = (res.ok !== undefined) ? !!res.ok : (res.success !== undefined ? !!res.success : true);
                var msg = res.message || res.error || res.status || (ok ? 'Action completed' : 'Action failed');
                return JSON.stringify({{ ok: ok, message: String(msg) }});
            }})()
            "#
        );
        let val = eval_json(ctx, &script)?;
        Ok(JsActionResult {
            ok: val.get("ok").and_then(|v| v.as_bool()).unwrap_or(false),
            message: val
                .get("message")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string(),
            session_cleared: false,
            cache_cleared: false,
        })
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

    #[test]
    fn runtime_supports_crypto_patterned_transform_credentials_capabilities_and_actions() {
        let tmp = TempDir::new().unwrap();
        let ext_dir = tmp.path().join("ext");
        let work_dir = tmp.path().join("work");
        fs::create_dir_all(&ext_dir).unwrap();
        fs::create_dir_all(&work_dir).unwrap();

        let bf_key = b"0123456789abcdef";
        let bf_iv = hex::decode("0001020304050607").unwrap();
        let mut original = vec![0u8; 2048 * 3 + 128];
        for (i, b) in original.iter_mut().enumerate() {
            *b = ((i * 7) % 253) as u8;
        }
        let source_enc = work_dir.join("encrypted.bin");
        let source_plain = work_dir.join("raw_in.bin");
        fs::write(&source_plain, &original).unwrap();
        crypto_transform::patterned_file_transform(
            &source_plain,
            &source_enc,
            &PatternedTransformSpec {
                algorithm: "blowfish-cbc".into(),
                decrypt: false,
                key: bf_key.to_vec(),
                iv: bf_iv,
                chunk_size: 2048,
                interval: 3,
                target_remainder: 0,
                offset: 0,
                only_full_chunks: true,
                reset_iv_per_chunk: true,
            },
        )
        .unwrap();

        let hook_hits = Arc::new(std::sync::atomic::AtomicUsize::new(0));
        let hook_hits_bg = Arc::clone(&hook_hits);
        register_media_converter(Some(Arc::new(move |input, output, format, _codec, _bitrate| {
            hook_hits_bg.fetch_add(1, std::sync::atomic::Ordering::SeqCst);
            assert_eq!(format, "flac");
            fs::copy(input, output).map_err(|e| e.to_string())?;
            Ok(())
        })));

        write_mock_extension(
            &ext_dir,
            r#"{
                "name": "deezer-mock",
                "type": ["download_provider"],
                "version": "1.0.0",
                "capabilities": ["preparedContext@1", "patternedFileTransform@1"],
                "requiresNativeContainerConversion": true,
                "settings": [
                    { "key": "arlToken", "type": "secret", "default": "" },
                    { "key": "testBtn", "type": "test_button", "action": "testConnection" }
                ],
                "permissions": { "network": ["cdn.deezer.test"] }
            }"#,
            r#"
            var activeArl = '';
            registerExtension({
                initialize: function(settings) {
                    activeArl = (settings && settings.arlToken) || '';
                    if (activeArl) credentials.set('arl', activeArl);
                    return true;
                },
                testConnection: function() {
                    var enc = utils.aesEncrypt('1234567890abcdef', '000102030405060708090a0b0c0d0e0f', 'hello', {
                        keyEncoding: 'utf8', ivEncoding: 'hex', dataEncoding: 'utf8', outputEncoding: 'base64'
                    });
                    var dec = utils.aesDecrypt('1234567890abcdef', '000102030405060708090a0b0c0d0e0f', enc, {
                        keyEncoding: 'utf8', ivEncoding: 'hex', dataEncoding: 'base64', outputEncoding: 'utf8'
                    });
                    return {
                        ok: dec === 'hello' && credentials.get('arl') === 'my-secret-arl' && utils.hasCapability('patternedFileTransform@1'),
                        message: 'Connected (' + dec + ')'
                    };
                },
                checkAvailability: function() {
                    return { available: true, track_id: 'dz-99', preparedContext: { cipherKey: '0123456789abcdef' } };
                },
                download: function(trackId, quality, outPath, cb, opts) {
                    var decryptedPath = outPath + '.dec';
                    var tf = file.patternedTransform('encrypted.bin', decryptedPath, {
                        algorithm: 'blowfish-cbc',
                        key: opts.preparedContext.cipherKey,
                        iv: '0001020304050607',
                        chunkSize: 2048,
                        interval: 3,
                        decrypt: true
                    });
                    if (!tf.success) {
                        return { success: false, error_message: tf.error };
                    }
                    var conv = ffmpeg.convert(tf.path, outPath, { format: 'flac' });
                    return { success: conv.success, file_path: conv.path, output_extension: 'flac' };
                }
            });
            "#,
        );

        let action = run_action(&ext_dir, r#"{"arlToken":"my-secret-arl"}"#, "testConnection", "testBtn").unwrap();
        assert!(action.ok, "unexpected action msg: {}", action.message);
        assert!(action.message.contains("Connected (hello)"));

        let resolved = resolve_audio(
            &ext_dir,
            r#"{"arlToken":"my-secret-arl"}"#,
            &work_dir,
            "",
            "LOSSLESS",
            &JsResolveRequest {
                name: "Test".into(),
                artists: "Artist".into(),
                ..Default::default()
            },
            false,
        )
        .unwrap();
        register_media_converter(None);

        assert_eq!(resolved.mode, "local_file");
        assert_eq!(hook_hits.load(std::sync::atomic::Ordering::SeqCst), 1);
        assert_eq!(fs::read(&resolved.file_path).unwrap(), original);

        let cleared = run_action(&ext_dir, "{}", "clear_cache", "clear_cache").unwrap();
        assert!(cleared.ok && cleared.cache_cleared);
        let logged_out = run_action(&ext_dir, "{}", "logout_button", "logout").unwrap();
        assert!(logged_out.ok && logged_out.session_cleared);
    }

    #[test]
    fn supports_mornye_http_ok_transform_patterned_blocks_read_bytes_gobackend_and_tracks_filter() {
        use std::io::{Read as IoRead, Write as IoWrite};
        use std::net::TcpListener;

        let tmp = TempDir::new().unwrap();
        let ext_dir = tmp.path().join("ext");
        let work_dir = tmp.path().join("work");
        fs::create_dir_all(&ext_dir).unwrap();
        fs::create_dir_all(&work_dir).unwrap();

        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();
        let server = std::thread::spawn(move || {
            if let Ok((mut stream, _)) = listener.accept() {
                let mut buf = [0u8; 512];
                let _ = stream.read(&mut buf);
                let body = r#"{"ok_from_server":true,"id":"am-1"}"#;
                let resp = format!(
                    "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                    body.len(),
                    body
                );
                let _ = stream.write_all(resp.as_bytes());
                let _ = stream.flush();
            }
        });

        // Create minimal valid FLAC STREAMINFO + Deezer-encrypted copy.
        let mut flac_bytes = vec![
            0x66, 0x4C, 0x61, 0x43, // "fLaC"
            0x80, 0x00, 0x00, 0x22, // last metadata block, STREAMINFO (34 bytes)
        ];
        // Min/max block/frame + sample_rate=48000 (0x0BB80), channels=2, bps=24, total=48000 samples (1s)
        flac_bytes.extend_from_slice(&[
            0x10, 0x00, 0x10, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x0B, 0xB8, 0x03, 0x70, 0x00, 0x00, 0xBB, 0x80,
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        ]);
        flac_bytes.resize(2048 * 3 + 64, 0);
        let enc_file = work_dir.join("dz_enc.flac");
        let raw_file = work_dir.join("dz_raw.flac");
        fs::write(&raw_file, &flac_bytes).unwrap();
        let key_hex = "30313233343536373839616263646566";
        let iv_hex = "0001020304050607";
        crypto_transform::patterned_file_transform(
            &raw_file,
            &enc_file,
            &PatternedTransformSpec {
                algorithm: "blowfish-cbc".into(),
                decrypt: false,
                key: hex::decode(key_hex).unwrap(),
                iv: hex::decode(iv_hex).unwrap(),
                chunk_size: 2048,
                interval: 3,
                target_remainder: 0,
                offset: 0,
                only_full_chunks: true,
                reset_iv_per_chunk: true,
            },
        )
        .unwrap();

        let js = format!(
            r#"
            registerExtension({{
                customSearch: function(q, opts) {{
                    var resp = http.get("http://{addr}/search");
                    if (!resp.ok || resp.status !== 200 || opts.filter !== "tracks") {{
                        return [];
                    }}
                    return [{{ id: "am:1", name: q, artists: "Linkin Park", item_type: "track" }}];
                }},
                download: function(trackId, quality, outPath) {{
                    var decPath = "dz_dec.flac";
                    var tf = file.transformPatternedBlocks("dz_enc.flac", decPath, {{
                        operation: "decrypt",
                        algorithm: "blowfish",
                        mode: "cbc",
                        key: "{key_hex}",
                        keyEncoding: "hex",
                        iv: "{iv_hex}",
                        ivEncoding: "hex",
                        padding: "none",
                        segmentSize: 2048,
                        transformEvery: 3,
                        transformOffset: 0
                    }});
                    if (!tf.success) return {{ success: false, error_message: tf.error }};
                    var head = file.readBytes(decPath, {{ offset: 0, length: 4, encoding: "hex" }});
                    var qual = gobackend.getAudioQuality(decPath);
                    if (!head.success || head.data !== "664c6143" || qual.sample_rate !== 48000 || qual.bit_depth !== 24) {{
                        return {{ success: false, error_message: "probe mismatch: " + JSON.stringify(head) + " / " + JSON.stringify(qual) }};
                    }}
                    return {{ success: true, file_path: tf.path, bit_depth: qual.bit_depth, sample_rate: qual.sample_rate }};
                }}
            }});
            "#
        );

        write_mock_extension(
            &ext_dir,
            &format!(
                r#"{{
                    "name": "mornye-compat",
                    "version": "1.0.0",
                    "searchBehavior": {{ "enabled": true, "filters": [{{ "id": "tracks", "label": "Songs" }}] }},
                    "permissions": {{ "network": ["127.0.0.1"] }}
                }}"#
            ),
            &js,
        );

        let search = search_tracks(&ext_dir, "{}", "In the End", "track", 10).unwrap();
        assert_eq!(search.len(), 1);
        assert_eq!(search[0].id, "am:1");
        server.join().unwrap();

        let resolved = resolve_audio(
            &ext_dir,
            "{}",
            &work_dir,
            "1",
            "LOSSLESS",
            &JsResolveRequest::default(),
            false,
        )
        .unwrap();
        assert_eq!(resolved.mode, "local_file");
        assert_eq!(resolved.bit_depth, 24);
        assert_eq!(resolved.sample_rate, 48000);
    }

    #[test]
    fn lazy_materializes_captured_stream_when_extension_transforms_decrypted_file_in_prefer_stream_mode() {
        use std::io::{Read as IoRead, Write as IoWrite};
        use std::net::TcpListener;

        let tmp = TempDir::new().unwrap();
        let ext_dir = tmp.path().join("ext");
        let work_dir = tmp.path().join("work");
        fs::create_dir_all(&ext_dir).unwrap();
        fs::create_dir_all(&work_dir).unwrap();

        let key_hex = "30313233343536373839616263646566";
        let iv_hex = "0001020304050607";
        let mut raw_payload = vec![0u8; 2048 * 3 + 128];
        for (i, b) in raw_payload.iter_mut().enumerate() {
            *b = ((i * 11) % 251) as u8;
        }
        let plain_src = work_dir.join("plain_src.bin");
        let enc_src = work_dir.join("enc_src.bin");
        fs::write(&plain_src, &raw_payload).unwrap();
        crypto_transform::patterned_file_transform(
            &plain_src,
            &enc_src,
            &PatternedTransformSpec {
                algorithm: "blowfish-cbc".into(),
                decrypt: false,
                key: hex::decode(key_hex).unwrap(),
                iv: hex::decode(iv_hex).unwrap(),
                chunk_size: 2048,
                interval: 3,
                target_remainder: 0,
                offset: 0,
                only_full_chunks: true,
                reset_iv_per_chunk: true,
            },
        )
        .unwrap();
        let enc_bytes = fs::read(&enc_src).unwrap();

        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();
        let server = std::thread::spawn(move || {
            if let Ok((mut stream, _)) = listener.accept() {
                let mut buf = [0u8; 512];
                let _ = stream.read(&mut buf);
                let head = format!(
                    "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                    enc_bytes.len()
                );
                let _ = stream.write_all(head.as_bytes());
                let _ = stream.write_all(&enc_bytes);
                let _ = stream.flush();
            }
        });

        let js = format!(
            r#"
            registerExtension({{
                download: function(trackId, quality, outPath) {{
                    var encOut = outPath + ".enc";
                    var dl = file.download("http://{addr}/dz.bin", encOut, {{}});
                    if (!dl.success) return {{ success: false, error_message: dl.error }};
                    var tf = file.transformPatternedBlocks(dl.path, outPath, {{
                        operation: "decrypt",
                        algorithm: "blowfish",
                        mode: "cbc",
                        key: "{key_hex}",
                        keyEncoding: "hex",
                        iv: "{iv_hex}",
                        ivEncoding: "hex",
                        padding: "none",
                        segmentSize: 2048,
                        transformEvery: 3,
                        transformOffset: 0
                    }});
                    return {{ success: tf.success, file_path: tf.path }};
                }}
            }});
            "#
        );

        write_mock_extension(
            &ext_dir,
            &format!(
                r#"{{"name":"dz-lazy","version":"1.0.0","capabilities":{{"networkTimeoutSeconds":120}},"permissions":{{"network":["127.0.0.1"]}}}}"#
            ),
            &js,
        );

        let resolved = resolve_audio(
            &ext_dir,
            "{}",
            &work_dir,
            "1",
            "LOSSLESS",
            &JsResolveRequest::default(),
            true,
        )
        .unwrap();
        server.join().unwrap();

        assert_eq!(resolved.mode, "local_file");
        assert_eq!(fs::read(&resolved.file_path).unwrap(), raw_payload);
    }

    #[test]
    fn sequential_resolve_audio_uses_distinct_output_paths_and_check_availability_works() {
        use std::io::{Read as IoRead, Write as IoWrite};
        use std::net::TcpListener;

        let tmp = TempDir::new().unwrap();
        let ext_dir = tmp.path().join("ext");
        let work_dir = tmp.path().join("work");
        fs::create_dir_all(&ext_dir).unwrap();
        fs::create_dir_all(&work_dir).unwrap();

        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();
        let server = std::thread::spawn(move || {
            for body in [
                b"AUDIO-TRACK-ONE".as_slice(),
                b"AUDIO-TRACK-TWO".as_slice(),
                b"AUDIO-STREAM-THREE".as_slice(),
            ] {
                if let Ok((mut stream, _)) = listener.accept() {
                    let mut buf = [0u8; 512];
                    let _ = stream.read(&mut buf);
                    let head = format!(
                        "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                        body.len()
                    );
                    let _ = stream.write_all(head.as_bytes());
                    let _ = stream.write_all(body);
                    let _ = stream.flush();
                }
            }
        });

        let js = format!(
            r#"
            registerExtension({{
                checkAvailability: function(isrc, name, artists, opts) {{
                    if (opts && opts.track && opts.track.id === "bad-id") {{
                        return {{ available: false, reason: "Track removed from catalog" }};
                    }}
                    return {{ available: true, track_id: String((opts && opts.track && opts.track.id) || "1") }};
                }},
                download: function(trackId, quality, outPath) {{
                    var dl = file.download("http://{addr}/song/" + trackId, outPath.replace(/\.flac$/, ".m4a"), {{}});
                    var head = file.readBytes(dl.path, {{ offset: 0, length: 5, encoding: "utf8" }});
                    return {{ success: dl.success && head.success, file_path: dl.path }};
                }}
            }});
            "#
        );

        write_mock_extension(
            &ext_dir,
            r#"{"name":"isolated-paths","version":"1.0.0","permissions":{"network":["127.0.0.1"]}}"#,
            &js,
        );

        let bad_avail = check_availability(
            &ext_dir,
            "{}",
            &work_dir,
            "bad-id",
            "LOSSLESS",
            &JsResolveRequest { id: "bad-id".into(), ..Default::default() },
        )
        .unwrap();
        assert!(!bad_avail.available);
        assert!(bad_avail.reason.contains("removed"));

        let r1 = resolve_audio(
            &ext_dir,
            "{}",
            &work_dir,
            "1",
            "ALAC_LOSSLESS",
            &JsResolveRequest { id: "1".into(), ..Default::default() },
            false,
        )
        .unwrap();
        let r2 = resolve_audio(
            &ext_dir,
            "{}",
            &work_dir,
            "2",
            "DOLBY_ATMOS",
            &JsResolveRequest { id: "2".into(), ..Default::default() },
            false,
        )
        .unwrap();
        let r3 = resolve_audio(
            &ext_dir,
            "{}",
            &work_dir,
            "3",
            "AAC_256",
            &JsResolveRequest { id: "3".into(), ..Default::default() },
            true,
        )
        .unwrap();
        server.join().unwrap();

        assert_ne!(r1.file_path, r2.file_path);
        assert_eq!(fs::read(&r1.file_path).unwrap(), b"AUDIO-TRACK-ONE");
        assert_eq!(fs::read(&r2.file_path).unwrap(), b"AUDIO-TRACK-TWO");
        assert_eq!(r3.mode, "stream_url");
        assert!(r3.stream_url.ends_with("/song/3"));
    }

    #[test]
    fn catalog_home_album_artist_playlist_url_and_lyrics_methods_work() {
        let tmp = TempDir::new().unwrap();
        let ext_dir = tmp.path().join("ext");
        fs::create_dir_all(&ext_dir).unwrap();

        write_mock_extension(
            &ext_dir,
            r#"{
                "id": "catalog-mock",
                "displayName": "Catalog Mock",
                "version": "1.0.0",
                "type": ["metadata_provider", "lyrics_provider"],
                "urlHandler": { "enabled": true, "patterns": ["catalog.example.com"] },
                "searchBehavior": {
                    "enabled": true,
                    "filters": [{ "id": "tracks", "label": "Songs" }, { "id": "albums", "label": "Albums" }]
                }
            }"#,
            r#"
            registerExtension({
                customSearch: function(q, opts) {
                    return [
                        { id: "tr-1", item_type: "track", name: "Song One", artists: "Artist A", duration_ms: 190000, isrc: "US111" },
                        { id: "alb-1", item_type: "album", name: "Album One", artists: "Artist A", total_tracks: 10, album_type: "album", release_date: "2024-01-01" },
                        { id: "art-1", item_type: "artist", name: "Artist A", image_url: "https://cdn.example.com/a.jpg" },
                        { id: "pl-1", item_type: "playlist", name: "Playlist One", owner: "Curator" }
                    ];
                },
                getHomeFeed: function() {
                    return {
                        success: true,
                        sections: [{
                            uri: "new",
                            title: "New Releases",
                            layout: "shelf",
                            items: [{ id: "alb-1", type: "album", name: "Album One", artists: "Artist A", cover_url: "https://cdn.example.com/c.jpg" }]
                        }]
                    };
                },
                getAlbum: function(id) {
                    return {
                        id: id, name: "Album One", artists: "Artist A", total_tracks: 1,
                        tracks: [{ id: "tr-1", name: "Song One", artists: "Artist A", duration_ms: 190000, track_number: 1 }]
                    };
                },
                getArtist: function(id) {
                    return {
                        id: id, name: "Artist A", image_url: "https://cdn.example.com/a.jpg",
                        albums: [{ id: "alb-1", name: "Album One", release_date: "2024-01-01" }],
                        top_tracks: [{ id: "tr-1", name: "Song One", artists: "Artist A", duration_ms: 190000 }]
                    };
                },
                getPlaylist: function(id) {
                    return {
                        id: id, name: "Playlist One", owner: "Curator", total_tracks: 1,
                        tracks: [{ id: "tr-1", name: "Song One", artists: "Artist A", duration_ms: 190000 }]
                    };
                },
                handleURL: function(url) {
                    return {
                        success: true, type: "album",
                        album: { id: "alb-1", name: "Album One", artists: "Artist A" },
                        tracks: [{ id: "tr-1", name: "Song One", artists: "Artist A", duration_ms: 190000 }]
                    };
                },
                fetchLyrics: function(trackName, artistName) {
                    return {
                        syncType: "LINE_SYNCED",
                        plainLyrics: "Hello world",
                        provider: "Catalog Mock",
                        lines: [{ startTimeMs: 1200, endTimeMs: 3400, words: "<00:01.20>Hello <00:02.10>world<00:03.40>" }]
                    };
                }
            });
            "#,
        );

        let catalog = search_catalog(&ext_dir, "{}", "Song", "all", 20, 0).unwrap();
        assert_eq!(catalog.len(), 4);
        assert_eq!(catalog[0].item_type, "track");
        assert_eq!(catalog[1].item_type, "album");
        assert_eq!(catalog[2].item_type, "artist");
        assert_eq!(catalog[3].item_type, "playlist");

        let home = get_home_feed(&ext_dir, "{}").unwrap();
        assert!(home.success);
        assert_eq!(home.sections.len(), 1);
        assert_eq!(home.sections[0].items[0].item_type, "album");

        let album = get_album(&ext_dir, "{}", "alb-1").unwrap();
        assert_eq!(album.name, "Album One");
        assert_eq!(album.tracks.len(), 1);

        let artist = get_artist(&ext_dir, "{}", "art-1").unwrap();
        assert_eq!(artist.name, "Artist A");
        assert_eq!(artist.albums.len(), 1);
        assert_eq!(artist.top_tracks.len(), 1);

        let playlist = get_playlist(&ext_dir, "{}", "pl-1").unwrap();
        assert_eq!(playlist.owner, "Curator");
        assert_eq!(playlist.tracks.len(), 1);

        let handled = handle_url(&ext_dir, "{}", "https://catalog.example.com/album/alb-1").unwrap();
        assert!(handled.success);
        assert_eq!(handled.item_type, "album");
        assert_eq!(handled.album.unwrap().tracks.len(), 1);

        let lyrics = fetch_lyrics(&ext_dir, "{}", "Song One", "Artist A", "Album One", 190, "US111")
            .unwrap()
            .unwrap();
        assert_eq!(lyrics.lines.len(), 1);
        assert_eq!(lyrics.lines[0].start_time_ms, 1200);
        assert!(lyrics.lines[0].words.contains("<00:01.20>"));
    }

    #[test]
    fn utils_hmac_sha1_supports_byte_arrays_and_rfc2202_vectors() {
        let dir = tempfile::tempdir().unwrap();
        let ext_dir = dir.path().join("totp-mock");
        fs::create_dir_all(&ext_dir).unwrap();
        fs::write(
            ext_dir.join("manifest.json"),
            r#"{"name":"totp-mock","displayName":"TOTP Mock","version":"1.0.0","searchBehavior":{"enabled":true}}"#,
        )
        .unwrap();
        fs::write(
            ext_dir.join("index.js"),
            r#"
            registerExtension({
                customSearch: function(q) {
                    var keyBytes = [
                        0x0b,0x0b,0x0b,0x0b,0x0b,0x0b,0x0b,0x0b,0x0b,0x0b,
                        0x0b,0x0b,0x0b,0x0b,0x0b,0x0b,0x0b,0x0b,0x0b,0x0b
                    ];
                    var msgBytes = [0x48,0x69,0x20,0x54,0x68,0x65,0x72,0x65]; // "Hi There"
                    var mac = utils.hmacSHA1(keyBytes, msgBytes);
                    var hexMac = mac.map(function(b) {
                        return (b & 0xff).toString(16).padStart(2, '0');
                    }).join('');
                    var strMac = utils.hmacSHA1("key", "The quick brown fox jumps over the lazy dog");
                    return [{
                        id: hexMac,
                        name: strMac,
                        item_type: "track"
                    }];
                }
            });
            "#,
        )
        .unwrap();

        let res = search_catalog(&ext_dir, "{}", "q", "all", 10, 0).unwrap();
        assert_eq!(res.len(), 1);
        // RFC 2202 test case 1 HMAC-SHA-1 digest:
        assert_eq!(res[0].id, "b617318655057264e28bc0b6fb378c8ef146be00");
        assert_eq!(res[0].name, "de7c9b85b8b78aa6bc8a7a36f70a90701c9db4d9");
    }
}
