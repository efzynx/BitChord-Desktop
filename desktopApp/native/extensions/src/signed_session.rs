use crate::error::ExtensionError;
use crate::http_client;
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use hmac::{Hmac, Mac};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::{BTreeMap, HashMap};
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use zeroize::Zeroize;

const SESSIONS_DIR_NAME: &str = ".bitchord-sessions";
const AUTH_URL_CACHE_TTL_MS: i128 = 120_000;
const DEFAULT_RATELIMIT_COOLDOWN_MS: i128 = 15_000;

#[derive(Debug, Clone, Default)]
struct BootstrapCacheEntry {
    cooldown_until_ms: Option<i128>,
    last_auth_url: Option<String>,
    last_auth_url_ms: i128,
}

fn scope_locks() -> &'static Mutex<HashMap<PathBuf, Arc<Mutex<()>>>> {
    static LOCKS: OnceLock<Mutex<HashMap<PathBuf, Arc<Mutex<()>>>>> = OnceLock::new();
    LOCKS.get_or_init(|| Mutex::new(HashMap::new()))
}

fn scope_lock_for(path: &Path) -> Arc<Mutex<()>> {
    let mut map = scope_locks()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    map.entry(path.to_path_buf())
        .or_insert_with(|| Arc::new(Mutex::new(())))
        .clone()
}

fn bootstrap_cache() -> &'static Mutex<HashMap<PathBuf, BootstrapCacheEntry>> {
    static CACHE: OnceLock<Mutex<HashMap<PathBuf, BootstrapCacheEntry>>> = OnceLock::new();
    CACHE.get_or_init(|| Mutex::new(HashMap::new()))
}

/// Endpoints declared under `manifest.signedSession.endpoints`.
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct SignedSessionEndpoints {
    #[serde(default)]
    pub bootstrap: String,
    #[serde(default)]
    pub challenge: String,
    #[serde(default)]
    pub exchange: String,
    #[serde(default)]
    pub refresh: String,
}

/// Configuration block parsed from `manifest.signedSession`.
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct SignedSessionConfig {
    #[serde(default)]
    pub namespace: String,
    #[serde(default, rename = "baseUrl")]
    pub base_url: String,
    #[serde(default, rename = "appVersion")]
    pub app_version: String,
    #[serde(default)]
    pub platform: String,
    #[serde(default, rename = "callbackUrl")]
    pub callback_url: String,
    #[serde(default, rename = "schemeLabel")]
    pub scheme_label: String,
    #[serde(default, rename = "headerPrefix")]
    pub header_prefix: String,
    #[serde(default, rename = "timeWindowSeconds")]
    pub time_window_seconds: i64,
    #[serde(default)]
    pub endpoints: SignedSessionEndpoints,
}

impl SignedSessionConfig {
    pub fn from_manifest(manifest: &serde_json::Value, callback_override: Option<&str>) -> Option<Self> {
        let raw = manifest.get("signedSession")?.clone();
        let mut cfg: Self = serde_json::from_value(raw).ok()?;
        if cfg.namespace.trim().is_empty() || cfg.base_url.trim().is_empty() {
            return None;
        }
        if cfg.app_version.trim().is_empty() {
            cfg.app_version = "ext-1.0".into();
        }
        if cfg.platform.trim().is_empty() {
            cfg.platform = "extension".into();
        }
        if let Some(cb) = callback_override.map(str::trim).filter(|s| !s.is_empty()) {
            cfg.callback_url = cb.to_string();
        } else if cfg.callback_url.trim().is_empty() {
            cfg.callback_url = "http://127.0.0.1/callback".into();
        }
        if cfg.scheme_label.trim().is_empty() {
            cfg.scheme_label = "SPOTIFLAC-HMAC-V1".into();
        }
        if cfg.header_prefix.trim().is_empty() {
            cfg.header_prefix = "X-Sig-".into();
        }
        if cfg.time_window_seconds <= 0 {
            cfg.time_window_seconds = 300;
        }
        if cfg.endpoints.bootstrap.trim().is_empty() {
            cfg.endpoints.bootstrap = "/bootstrap".into();
        }
        if cfg.endpoints.challenge.trim().is_empty() {
            cfg.endpoints.challenge = "/challenge".into();
        }
        if cfg.endpoints.exchange.trim().is_empty() {
            cfg.endpoints.exchange = "/session/exchange".into();
        }
        Some(cfg)
    }

    fn scope_filename(&self) -> Result<String, ExtensionError> {
        let ns: String = self
            .namespace
            .trim()
            .to_ascii_lowercase()
            .chars()
            .filter(|ch| ch.is_ascii_lowercase() || ch.is_ascii_digit() || ".-_".contains(*ch))
            .collect();
        let ns = ns.trim_matches(['.', '-', '_']);
        if ns.is_empty() {
            return Err(ExtensionError::InvalidManifest(
                "signedSession.namespace is empty".into(),
            ));
        }
        let scope = [
            ns,
            &self.base_url.trim().to_ascii_lowercase(),
            &self.app_version.trim().to_ascii_lowercase(),
            &self.platform.trim().to_ascii_lowercase(),
        ]
        .join("\n");
        let digest = hex::encode(Sha256::digest(scope.as_bytes()));
        Ok(format!("{ns}-{}.json", &digest[..16]))
    }

    fn endpoint_url(&self, endpoint: &str) -> Result<url::Url, ExtensionError> {
        let base = format!("{}/", self.base_url.trim_end_matches('/'));
        let parsed_base = http_client::validate_http_url(&base)?;
        let ep = endpoint.trim();
        if ep.is_empty() {
            return Err(ExtensionError::InvalidManifest("signedSession endpoint is empty".into()));
        }
        if ep.starts_with("https://") || ep.starts_with("http://") {
            return http_client::validate_http_url(ep);
        }
        parsed_base
            .join(ep.trim_start_matches('/'))
            .map_err(|e| ExtensionError::InvalidArgument(format!("invalid signedSession endpoint '{ep}': {e}")))
    }
}

#[derive(Clone, Default, Serialize, Deserialize)]
struct SessionRecord {
    #[serde(default)]
    install_id: String,
    #[serde(default)]
    session_id: String,
    #[serde(default)]
    session_secret: String,
    #[serde(default)]
    expires_at: String,
    #[serde(default)]
    namespace: String,
    #[serde(default)]
    base_url: String,
    #[serde(default)]
    app_version: String,
    #[serde(default)]
    platform: String,
}

impl Drop for SessionRecord {
    fn drop(&mut self) {
        self.session_secret.zeroize();
    }
}

impl SessionRecord {
    fn clear_session(&mut self) {
        self.session_id.clear();
        self.session_secret.zeroize();
        self.expires_at.clear();
    }

    fn usable(&self, now_ms: i128) -> bool {
        if self.session_id.trim().is_empty() || self.session_secret.trim().is_empty() {
            return false;
        }
        match parse_rfc3339_ms(&self.expires_at) {
            Some(exp_ms) => now_ms < exp_ms,
            None => true,
        }
    }

    fn refresh_due(&self, cfg: &SignedSessionConfig, now_ms: i128) -> bool {
        if cfg.endpoints.refresh.trim().is_empty() || !self.usable(now_ms) {
            return false;
        }
        parse_rfc3339_ms(&self.expires_at)
            .is_some_and(|exp_ms| now_ms < exp_ms && exp_ms - now_ms <= 3_600_000)
    }
}

#[derive(Default, Deserialize)]
#[serde(default)]
struct ErrorContract {
    error: String,
    code: String,
    origin: String,
    action: String,
    retryable: bool,
    retry_mode: String,
    retry_after_seconds: i64,
}

impl ErrorContract {
    fn parse(raw: &str) -> Self {
        let mut parsed: Self = serde_json::from_str(raw).unwrap_or_default();
        parsed.error = parsed.error.trim().to_string();
        parsed.code = parsed.code.trim().to_ascii_uppercase();
        parsed.origin = parsed.origin.trim().to_ascii_lowercase();
        parsed.action = parsed.action.trim().to_ascii_lowercase();
        parsed.retry_mode = parsed.retry_mode.trim().to_ascii_lowercase();
        parsed.retry_after_seconds = parsed.retry_after_seconds.max(0);
        parsed
    }

    fn gateway_action(&self, status: u16) -> &str {
        match (
            status,
            self.origin.as_str(),
            self.code.as_str(),
            self.action.as_str(),
        ) {
            (401, "gateway", "SESSION_INVALID", "bootstrap_session") => "bootstrap_session",
            (428, "gateway", "VERIFY_REQUIRED", "verify") => "verify",
            (401, _, _, _) => "bootstrap_session",
            (428, _, _, _) => "verify",
            _ => match self.code.as_str() {
                "SESSION_INVALID" | "SESSION_EXPIRED" | "INVALID_SESSION" | "UNAUTHORIZED" => {
                    "bootstrap_session"
                }
                "VERIFY_REQUIRED" | "VERIFICATION_REQUIRED" => "verify",
                _ => "",
            },
        }
    }

    fn provider_retry(&self, status: u16) -> bool {
        status == 503
            && self.origin == "provider"
            && self.code == "PROVIDER_UNAVAILABLE"
            && self.retryable
            && self.retry_mode == "same_operation"
    }
}

/// Stateful client for a single extension's `signedSession` scope.
#[derive(Clone)]
pub struct SignedSessionClient {
    config: SignedSessionConfig,
    record_path: PathBuf,
    lock: Arc<Mutex<()>>,
    last_auth_url: Arc<Mutex<Option<String>>>,
}

impl SignedSessionClient {
    pub fn new(ext_dir: &Path, config: SignedSessionConfig) -> Result<Self, ExtensionError> {
        let sessions_dir = ext_dir.join(SESSIONS_DIR_NAME);
        fs::create_dir_all(&sessions_dir)?;
        let record_path = sessions_dir.join(config.scope_filename()?);
        let lock = scope_lock_for(&record_path);
        Ok(Self {
            config,
            record_path,
            lock,
            last_auth_url: Arc::new(Mutex::new(None)),
        })
    }

    pub fn last_auth_url(&self) -> Option<String> {
        if let Some(url) = self.last_auth_url.lock().ok().and_then(|g| g.clone())
            && !url.is_empty()
        {
            return Some(url);
        }
        let now_ms = now_unix_ms();
        bootstrap_cache()
            .lock()
            .ok()
            .and_then(|cache| cache.get(&self.record_path).cloned())
            .and_then(|entry| {
                entry.last_auth_url.filter(|url| {
                    !url.is_empty() && now_ms.saturating_sub(entry.last_auth_url_ms) <= AUTH_URL_CACHE_TTL_MS
                })
            })
    }

    fn set_last_auth_url(&self, url: Option<String>) {
        if let Ok(mut g) = self.last_auth_url.lock() {
            *g = url.clone();
        }
        if let Ok(mut cache) = bootstrap_cache().lock() {
            let entry = cache.entry(self.record_path.clone()).or_default();
            match url.filter(|u| !u.is_empty()) {
                Some(u) => {
                    entry.last_auth_url = Some(u);
                    entry.last_auth_url_ms = now_unix_ms();
                }
                None => {
                    entry.last_auth_url = None;
                    entry.last_auth_url_ms = 0;
                }
            }
        }
    }

    fn set_bootstrap_cooldown(&self, wait_ms: i128) {
        if let Ok(mut cache) = bootstrap_cache().lock() {
            let entry = cache.entry(self.record_path.clone()).or_default();
            entry.cooldown_until_ms = Some(now_unix_ms().saturating_add(wait_ms));
        }
    }

    fn clear_bootstrap_cooldown(&self) {
        if let Ok(mut cache) = bootstrap_cache().lock()
            && let Some(entry) = cache.get_mut(&self.record_path)
        {
            entry.cooldown_until_ms = None;
        }
    }

    fn active_bootstrap_cooldown_secs(&self, now_ms: i128) -> Option<i64> {
        bootstrap_cache()
            .lock()
            .ok()
            .and_then(|cache| cache.get(&self.record_path).and_then(|e| e.cooldown_until_ms))
            .filter(|until| *until > now_ms)
            .map(|until| (((until - now_ms) + 999) / 1000).max(1) as i64)
    }

    fn load_record(&self) -> Result<SessionRecord, ExtensionError> {
        let mut rec: SessionRecord = if self.record_path.is_file() {
            let bytes = fs::read(&self.record_path)?;
            serde_json::from_slice(&bytes).unwrap_or_default()
        } else {
            SessionRecord::default()
        };

        let mut changed = false;
        if rec.install_id.trim().is_empty() {
            rec.install_id = random_hex(16)?;
            changed = true;
        }
        let ns = self.config.namespace.trim().to_ascii_lowercase();
        if rec.namespace != ns
            || rec.base_url != self.config.base_url.trim()
            || rec.app_version != self.config.app_version.trim()
            || rec.platform != self.config.platform.trim()
        {
            if !rec.namespace.is_empty()
                || !rec.base_url.is_empty()
                || !rec.app_version.is_empty()
                || !rec.platform.is_empty()
            {
                rec.clear_session();
            }
            rec.namespace = ns;
            rec.base_url = self.config.base_url.trim().to_string();
            rec.app_version = self.config.app_version.trim().to_string();
            rec.platform = self.config.platform.trim().to_string();
            changed = true;
        }
        if changed {
            self.save_record(&rec)?;
        }
        Ok(rec)
    }

    fn save_record(&self, rec: &SessionRecord) -> Result<(), ExtensionError> {
        let bytes = serde_json::to_vec_pretty(rec)
            .map_err(|e| ExtensionError::InvalidManifest(e.to_string()))?;
        fs::write(&self.record_path, bytes)?;
        Ok(())
    }

    pub fn status(&self) -> Result<serde_json::Value, ExtensionError> {
        let _guard = self.lock.lock().map_err(|_| ExtensionError::Script("session lock poisoned".into()))?;
        let rec = self.load_record()?;
        let now_ms = now_unix_ms();
        let authenticated = rec.usable(now_ms);
        Ok(serde_json::json!({
            "authenticated": authenticated,
            "session_id": if authenticated { rec.session_id.clone() } else { String::new() },
            "expires_at": if authenticated { rec.expires_at.clone() } else { String::new() },
        }))
    }

    pub fn clear(&self) -> Result<(), ExtensionError> {
        let _guard = self.lock.lock().map_err(|_| ExtensionError::Script("session lock poisoned".into()))?;
        let mut rec = self.load_record()?;
        rec.clear_session();
        self.save_record(&rec)?;
        self.set_last_auth_url(None);
        Ok(())
    }

    /// Invalidates stale session tokens while keeping cached challenge URL and cooldown intact.
    pub fn invalidate_session(&self) -> Result<(), ExtensionError> {
        let _guard = self.lock.lock().map_err(|_| ExtensionError::Script("session lock poisoned".into()))?;
        let mut rec = self.load_record()?;
        rec.clear_session();
        self.save_record(&rec)?;
        Ok(())
    }

    /// Ensure a valid session exists, or return a `VERIFY_REQUIRED` challenge URL.
    pub fn preflight(&self) -> Result<serde_json::Value, ExtensionError> {
        let _guard = self.lock.lock().map_err(|_| ExtensionError::Script("session lock poisoned".into()))?;
        let rec = self.load_record()?;
        let now_ms = now_unix_ms();
        if rec.usable(now_ms) {
            return Ok(serde_json::json!({
                "needsVerification": false,
                "authenticated": true,
                "auth_url": ""
            }));
        }
        match self.bootstrap_locked(&rec)? {
            Some(auth_url) => {
                self.set_last_auth_url(Some(auth_url.clone()));
                Ok(serde_json::json!({
                    "needsVerification": true,
                    "authenticated": false,
                    "auth_url": auth_url
                }))
            }
            None => Ok(serde_json::json!({
                "needsVerification": false,
                "authenticated": true,
                "auth_url": ""
            })),
        }
    }

    /// Exchange a browser verification grant for a usable `session_id` + `session_secret`.
    pub fn complete_grant(&self, grant: &str) -> Result<serde_json::Value, ExtensionError> {
        let trimmed = grant.trim();
        if trimmed.is_empty() {
            return Err(ExtensionError::InvalidArgument("grant must not be empty".into()));
        }
        let _guard = self.lock.lock().map_err(|_| ExtensionError::Script("session lock poisoned".into()))?;
        let mut rec = self.load_record()?;
        let url = self.config.endpoint_url(&self.config.endpoints.exchange)?;
        let payload = serde_json::json!({
            "grant": trimmed,
            "install_id": rec.install_id,
            "app_version": self.config.app_version,
            "platform": self.config.platform,
        })
        .to_string();

        let headers = BTreeMap::from([("Content-Type".into(), "application/json".into())]);
        let resp = http_client::execute_http("POST", url.as_str(), Some(&payload), &headers)?;
        if !(200..300).contains(&resp.status_code) {
            return Err(ExtensionError::Network(format!(
                "session exchange failed: HTTP {} {}",
                resp.status_code, resp.body
            )));
        }
        let parsed: serde_json::Value = serde_json::from_str(&resp.body)
            .map_err(|e| ExtensionError::InvalidManifest(format!("invalid exchange JSON: {e}")))?;

        let session_id = json_str_ci(&parsed, "session_id");
        let session_secret = json_str_ci(&parsed, "session_secret");
        let expires_at = json_str_ci(&parsed, "expires_at");
        if session_id.is_empty() || session_secret.is_empty() {
            return Err(ExtensionError::InvalidManifest(
                "session exchange response missing session_id or session_secret".into(),
            ));
        }

        rec.session_id = session_id;
        rec.session_secret = session_secret;
        rec.expires_at = expires_at.clone();
        self.save_record(&rec)?;
        self.set_last_auth_url(None);
        self.clear_bootstrap_cooldown();
        Ok(serde_json::json!({
            "success": true,
            "expires_at": expires_at
        }))
    }

    pub fn signed_fetch(
        &self,
        method: &str,
        path: &str,
        body: &str,
        extra_headers: &BTreeMap<String, String>,
    ) -> Result<serde_json::Value, ExtensionError> {
        let method_upper = method.trim().to_ascii_uppercase();
        let mut rec = {
            let _guard = self.lock.lock().map_err(|_| ExtensionError::Script("session lock poisoned".into()))?;
            let mut rec = self.load_record()?;
            let now_ms = now_unix_ms();
            if !rec.usable(now_ms) {
                rec.clear_session();
                self.save_record(&rec)?;
                match self.bootstrap_locked(&rec) {
                    Ok(Some(auth_url)) => return Ok(self.verification_required(auth_url)),
                    Ok(None) => rec = self.load_record()?,
                    Err(_) => return Ok(self.verification_required(String::new())),
                }
            }
            if rec.refresh_due(&self.config, now_ms) {
                if let Err(_) = self.refresh_locked(&mut rec) {
                    if !rec.usable(now_unix_ms()) {
                        if let Ok(Some(auth_url)) = self.bootstrap_locked(&rec) {
                            return Ok(self.verification_required(auth_url));
                        }
                        rec = self.load_record()?;
                    }
                }
            }
            rec
        };

        let mut provider_retries = 0;
        let mut session_retries = 0;
        let mut retry_sleep_used = 0u64;
        loop {
            let resp = self.send_signed(&rec, &method_upper, path, body, extra_headers)?;
            let contract = ErrorContract::parse(&resp.body);
            let retry_after = extract_retry_after_seconds(&resp.headers, contract.retry_after_seconds);
            if contract.provider_retry(resp.status_code) && provider_retries < 2 {
                let delay_secs = retry_after.clamp(1, 30) as u64;
                if delay_secs <= 12 && retry_sleep_used + delay_secs <= 15 {
                    provider_retries += 1;
                    retry_sleep_used += delay_secs;
                    std::thread::sleep(Duration::from_secs(delay_secs));
                    continue;
                }
                return Ok(response_to_js_value(resp, &contract, retry_after));
            }
            let action = contract.gateway_action(resp.status_code);
            if action.is_empty() {
                return Ok(response_to_js_value(resp, &contract, retry_after));
            }
            let _guard = self.lock.lock().map_err(|_| ExtensionError::Script("session lock poisoned".into()))?;
            let mut latest = self.load_record()?;
            if action == "bootstrap_session" || action == "verify" {
                latest.clear_session();
                self.save_record(&latest)?;
            }
            if session_retries >= 1 {
                let fallback_url = self.last_auth_url().unwrap_or_default();
                return Ok(self.verification_required(fallback_url));
            }
            session_retries += 1;
            match self.bootstrap_locked(&latest) {
                Ok(Some(auth_url)) => return Ok(self.verification_required(auth_url)),
                Ok(None) => rec = self.load_record()?,
                Err(_) => return Ok(self.verification_required(self.last_auth_url().unwrap_or_default())),
            }
        }
    }

    fn verification_required(&self, auth_url: String) -> serde_json::Value {
        if !auth_url.is_empty() {
            self.set_last_auth_url(Some(auth_url.clone()));
        }
        serde_json::json!({
            "ok": false,
            "statusCode": 428,
            "status": 428,
            "needsVerification": true,
            "error": "VERIFY_REQUIRED",
            "auth_url": auth_url,
            "open_auth_url": auth_url
        })
    }

    /// Returns `Ok(None)` when bootstrap issued a usable session immediately, or `Ok(Some(auth_url))`.
    fn bootstrap_locked(&self, rec: &SessionRecord) -> Result<Option<String>, ExtensionError> {
        let now_ms = now_unix_ms();
        if let Some(wait_secs) = self.active_bootstrap_cooldown_secs(now_ms) {
            if let Some(cached_url) = self.last_auth_url() {
                return Ok(Some(cached_url));
            }
            return Err(ExtensionError::Network(format!(
                "Verification gateway is rate-limited (HTTP 429). Wait {wait_secs}s and try again."
            )));
        }

        let mut url = self.config.endpoint_url(&self.config.endpoints.bootstrap)?;
        url.query_pairs_mut()
            .append_pair("app_version", &self.config.app_version)
            .append_pair("install_id", &rec.install_id);

        let resp = http_client::execute_http("GET", url.as_str(), None, &BTreeMap::new())?;
        if resp.status_code == 429 {
            let contract = ErrorContract::parse(&resp.body);
            let retry_after = extract_retry_after_seconds(&resp.headers, contract.retry_after_seconds);
            let wait_ms = if retry_after > 0 {
                (retry_after.clamp(3, 60) as i128) * 1000
            } else {
                DEFAULT_RATELIMIT_COOLDOWN_MS
            };
            self.set_bootstrap_cooldown(wait_ms);
            if let Some(cached_url) = self.last_auth_url() {
                return Ok(Some(cached_url));
            }
            let wait_secs = ((wait_ms + 999) / 1000).max(1);
            return Err(ExtensionError::Network(format!(
                "Verification gateway is rate-limited (HTTP 429). Wait {wait_secs}s and try again."
            )));
        }
        if !(200..300).contains(&resp.status_code) {
            return Err(ExtensionError::Network(format!(
                "bootstrap returned HTTP {}",
                resp.status_code
            )));
        }
        let parsed: serde_json::Value = serde_json::from_str(&resp.body)
            .map_err(|e| ExtensionError::InvalidManifest(format!("invalid bootstrap JSON: {e}")))?;

        let session_id = json_str_ci(&parsed, "session_id");
        let session_secret = json_str_ci(&parsed, "session_secret");
        let expires_at = json_str_ci(&parsed, "expires_at");
        if !session_id.is_empty() && !session_secret.is_empty() && !expires_at.is_empty() {
            let mut next = rec.clone();
            next.session_id = session_id;
            next.session_secret = session_secret;
            next.expires_at = expires_at;
            self.save_record(&next)?;
            self.set_last_auth_url(None);
            return Ok(None);
        }

        let state = random_hex(16)?;
        let mut auth_url = json_str_ci(&parsed, "auth_url");
        if auth_url.is_empty() {
            auth_url = json_str_ci(&parsed, "challenge_url");
        }
        if !auth_url.is_empty() {
            let mut parsed_auth = http_client::validate_http_url(&auth_url)?;
            let has_state = parsed_auth.query_pairs().any(|(k, _)| k == "state");
            if !has_state {
                parsed_auth.query_pairs_mut().append_pair("state", &state);
            }
            let final_url = parsed_auth.to_string();
            self.set_last_auth_url(Some(final_url.clone()));
            return Ok(Some(final_url));
        }

        let challenge_id = json_str_ci(&parsed, "challenge_id");
        if !challenge_id.is_empty() {
            let mut cb = url::Url::parse(self.config.callback_url.trim()).map_err(|err| {
                ExtensionError::InvalidArgument(format!(
                    "invalid signedSession callbackUrl '{}': {err}",
                    self.config.callback_url
                ))
            })?;
            cb.query_pairs_mut()
                .append_pair("cb_version", "v2grant")
                .append_pair("state", &state);
            let mut ch = self.config.endpoint_url(&self.config.endpoints.challenge)?;
            ch.query_pairs_mut()
                .append_pair("id", &challenge_id)
                .append_pair("cb", cb.as_str());
            let final_url = ch.to_string();
            self.set_last_auth_url(Some(final_url.clone()));
            return Ok(Some(final_url));
        }

        Err(ExtensionError::InvalidManifest(
            "bootstrap returned neither session nor challenge".into(),
        ))
    }

    fn refresh_locked(&self, rec: &mut SessionRecord) -> Result<(), ExtensionError> {
        let payload = serde_json::json!({ "install_id": rec.install_id }).to_string();
        let resp = self.send_signed(
            rec,
            "POST",
            &self.config.endpoints.refresh,
            &payload,
            &BTreeMap::new(),
        )?;
        if !(200..300).contains(&resp.status_code) {
            if resp.status_code == 401 || resp.status_code == 428 {
                rec.clear_session();
                let _ = self.save_record(rec);
            }
            return Err(ExtensionError::Network(format!(
                "session refresh failed: HTTP {}",
                resp.status_code
            )));
        }
        let parsed: serde_json::Value = serde_json::from_str(&resp.body)
            .map_err(|e| ExtensionError::InvalidManifest(e.to_string()))?;
        let sid = json_str_ci(&parsed, "session_id");
        let sec = json_str_ci(&parsed, "session_secret");
        let exp = json_str_ci(&parsed, "expires_at");
        if !sid.is_empty() {
            rec.session_id = sid;
        }
        if !sec.is_empty() {
            rec.session_secret = sec;
        }
        if !exp.is_empty() {
            rec.expires_at = exp;
        }
        self.save_record(rec)
    }

    fn send_signed(
        &self,
        rec: &SessionRecord,
        method: &str,
        path: &str,
        body: &str,
        extra_headers: &BTreeMap<String, String>,
    ) -> Result<http_client::HttpResponseData, ExtensionError> {
        let url = self.config.endpoint_url(path)?;
        let nonce = random_hex(16)?;
        let now_ms = now_unix_ms();
        let mut headers = signed_headers(
            &self.config,
            rec,
            method,
            url.path(),
            body.as_bytes(),
            now_ms,
            &nonce,
        )?;
        for (k, v) in extra_headers {
            headers.insert(k.clone(), v.clone());
        }
        if !headers.keys().any(|k| k.eq_ignore_ascii_case("accept")) {
            headers.insert("Accept".into(), "application/json".into());
        }
        if !headers.keys().any(|k| k.eq_ignore_ascii_case("user-agent")) {
            headers.insert("User-Agent".into(), format!("Mornye/{}", self.config.app_version));
        }
        if !body.is_empty() && !headers.keys().any(|k| k.eq_ignore_ascii_case("content-type")) {
            headers.insert("Content-Type".into(), "application/json".into());
        }
        let opt_body = if body.is_empty() { None } else { Some(body) };
        http_client::execute_http(method, url.as_str(), opt_body, &headers)
    }
}

fn signed_headers(
    config: &SignedSessionConfig,
    record: &SessionRecord,
    method: &str,
    escaped_path: &str,
    body: &[u8],
    now_ms: i128,
    nonce: &str,
) -> Result<BTreeMap<String, String>, ExtensionError> {
    if config.time_window_seconds <= 0 {
        return Err(ExtensionError::InvalidManifest(
            "invalid signed session timeWindowSeconds".into(),
        ));
    }
    let timestamp = format_rfc3339_ms(now_ms);
    let body_hash = hex::encode(Sha256::digest(body));
    let unix_secs = (now_ms / 1000) as i64;
    let window = unix_secs / config.time_window_seconds;
    let rolling = hmac_b64url(
        record.session_secret.as_bytes(),
        format!("{window}:{}", record.session_id).as_bytes(),
    );
    let signing = [
        config.scheme_label.as_str(),
        method,
        escaped_path,
        "",
        body_hash.as_str(),
        timestamp.as_str(),
        nonce,
        record.session_id.as_str(),
        config.app_version.as_str(),
        config.platform.as_str(),
    ]
    .join("\n");
    let signature = hmac_b64url(rolling.as_bytes(), signing.as_bytes());
    Ok([
        ("Session", record.session_id.clone()),
        ("Timestamp", timestamp),
        ("Nonce", nonce.to_string()),
        ("Body-SHA256", body_hash),
        ("Signature", signature),
        ("App-Version", config.app_version.clone()),
        ("Platform", config.platform.clone()),
    ]
    .into_iter()
    .map(|(k, v)| (format!("{}{k}", config.header_prefix), v))
    .collect())
}

fn hmac_b64url(key: &[u8], msg: &[u8]) -> String {
    type HmacSha256 = Hmac<Sha256>;
    let mut mac = HmacSha256::new_from_slice(key).expect("HMAC accepts any key length");
    mac.update(msg);
    URL_SAFE_NO_PAD.encode(mac.finalize().into_bytes())
}

fn extract_retry_after_seconds(headers: &BTreeMap<String, String>, contract_secs: i64) -> i64 {
    for (k, v) in headers {
        if k.eq_ignore_ascii_case("retry-after")
            && let Ok(parsed) = v.trim().parse::<i64>()
            && parsed >= 0
        {
            return parsed;
        }
    }
    contract_secs.max(0)
}

fn response_to_js_value(
    resp: http_client::HttpResponseData,
    contract: &ErrorContract,
    retry_after_seconds: i64,
) -> serde_json::Value {
    let ok = (200..300).contains(&resp.status_code);
    let mut result = serde_json::json!({
        "statusCode": resp.status_code,
        "status": resp.status_code,
        "ok": ok,
        "body": resp.body,
        "headers": resp.headers,
        "retryAfterSeconds": retry_after_seconds,
    });
    if !contract.code.is_empty() || !contract.origin.is_empty() || !contract.action.is_empty() {
        result["error"] = serde_json::json!(contract.error);
        result["code"] = serde_json::json!(contract.code);
        result["origin"] = serde_json::json!(contract.origin);
        result["action"] = serde_json::json!(contract.action);
        result["retryable"] = serde_json::json!(contract.retryable);
        result["retryMode"] = serde_json::json!(contract.retry_mode);
    }
    result
}

fn json_str_ci(value: &serde_json::Value, key: &str) -> String {
    let Some(obj) = value.as_object() else {
        return String::new();
    };
    for (k, v) in obj {
        if k.eq_ignore_ascii_case(key)
            && let Some(s) = v.as_str()
        {
            return s.trim().to_string();
        }
    }
    String::new()
}

fn random_hex(num_bytes: usize) -> Result<String, ExtensionError> {
    let mut buf = vec![0u8; num_bytes];
    getrandom::getrandom(&mut buf)
        .map_err(|e| ExtensionError::Script(format!("random failure: {e}")))?;
    Ok(hex::encode(buf))
}

fn now_unix_ms() -> i128 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i128)
        .unwrap_or(0)
}

fn format_rfc3339_ms(unix_ms: i128) -> String {
    let total_secs = unix_ms.div_euclid(1000) as i64;
    let millis = unix_ms.rem_euclid(1000) as i64;
    let days = total_secs.div_euclid(86_400);
    let secs_of_day = total_secs.rem_euclid(86_400);
    let hour = secs_of_day / 3600;
    let minute = (secs_of_day % 3600) / 60;
    let second = secs_of_day % 60;
    let (year, month, day) = civil_from_days(days);
    format!("{year:04}-{month:02}-{day:02}T{hour:02}:{minute:02}:{second:02}.{millis:03}Z")
}

fn parse_rfc3339_ms(raw: &str) -> Option<i128> {
    let trimmed = raw.trim();
    let (date_str, rest) = trimmed.split_once(['T', 't'])?;
    let mut d = date_str.split('-');
    let year: i64 = d.next()?.parse().ok()?;
    let month: u32 = d.next()?.parse().ok()?;
    let day: u32 = d.next()?.parse().ok()?;
    if d.next().is_some() || !(1..=12).contains(&month) || !(1..=31).contains(&day) {
        return None;
    }
    let zone_idx = rest.find(['Z', 'z', '+', '-'])?;
    let (clock, zone) = rest.split_at(zone_idx);
    let offset_secs: i64 = if zone.eq_ignore_ascii_case("Z") {
        0
    } else {
        let (sign, hm) = zone.split_at(1);
        let (oh, om) = hm.split_once(':')?;
        let secs = oh.parse::<i64>().ok()? * 3600 + om.parse::<i64>().ok()? * 60;
        if sign == "-" { -secs } else { secs }
    };
    let mut c = clock.split(':');
    let hour: i64 = c.next()?.parse().ok()?;
    let minute: i64 = c.next()?.parse().ok()?;
    let sec_str = c.next()?;
    let (sec_whole, frac) = sec_str.split_once(['.', ',']).unwrap_or((sec_str, ""));
    let second: i64 = sec_whole.parse().ok()?;
    let ms: i64 = if frac.is_empty() {
        0
    } else {
        let padded = format!("{frac:0<3}");
        padded[..3].parse().ok()?
    };
    let days = days_from_civil(year, month as i64, day as i64);
    let unix_secs = days * 86_400 + hour * 3600 + minute * 60 + second - offset_secs;
    Some(i128::from(unix_secs) * 1000 + i128::from(ms))
}

fn civil_from_days(z: i64) -> (i64, u32, u32) {
    let z = z + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = z - era * 146_097;
    let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146_096) / 365;
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = mp + if mp < 10 { 3 } else { -9 };
    let year = y + if m <= 2 { 1 } else { 0 };
    (year, m as u32, d as u32)
}

fn days_from_civil(y: i64, m: i64, d: i64) -> i64 {
    let y = y - if m <= 2 { 1 } else { 0 };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = y - era * 400;
    let doy = (153 * (m + if m > 2 { -3 } else { 9 }) + 2) / 5 + d - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + doe - 719_468
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::{Read, Write};
    use std::net::TcpListener;
    use tempfile::TempDir;

    #[test]
    fn rfc3339_roundtrips_and_hmac_headers_match_prefix() {
        let ts = format_rfc3339_ms(1_796_352_000_123);
        assert_eq!(ts, "2026-12-04T02:40:00.123Z");
        assert_eq!(parse_rfc3339_ms(&ts), Some(1_796_352_000_123));

        let cfg = SignedSessionConfig {
            namespace: "zarz-v2".into(),
            base_url: "https://api.example.com/v2".into(),
            app_version: "qobuz-web@1.2.21".into(),
            platform: "extension".into(),
            scheme_label: "ZARZ-HMAC-V1".into(),
            header_prefix: "X-Zarz-".into(),
            time_window_seconds: 300,
            ..Default::default()
        };
        let rec = SessionRecord {
            install_id: "inst-1".into(),
            session_id: "sess-1".into(),
            session_secret: "super-secret".into(),
            expires_at: "2099-01-01T00:00:00Z".into(),
            namespace: String::new(),
            base_url: String::new(),
            app_version: String::new(),
            platform: String::new(),
        };
        let headers = signed_headers(&cfg, &rec, "POST", "/v2/dl/qbz", b"{}", 1_796_352_000_123, "abc").unwrap();
        assert_eq!(headers.get("X-Zarz-Session").map(String::as_str), Some("sess-1"));
        assert_eq!(headers.get("X-Zarz-App-Version").map(String::as_str), Some("qobuz-web@1.2.21"));
        assert!(headers.contains_key("X-Zarz-Signature"));
    }

    #[test]
    fn full_challenge_exchange_and_signed_fetch_flow_succeeds() {
        let tmp = TempDir::new().unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();

        let server = std::thread::spawn(move || {
            for idx in 0..3 {
                let (mut stream, _) = listener.accept().unwrap();
                let mut raw = Vec::new();
                let mut chunk = [0u8; 1024];
                loop {
                    let n = stream.read(&mut chunk).unwrap();
                    if n == 0 {
                        break;
                    }
                    raw.extend_from_slice(&chunk[..n]);
                    if let Some(pos) = raw.windows(4).position(|w| w == b"\r\n\r\n") {
                        let head = String::from_utf8_lossy(&raw[..pos]);
                        let cl = head
                            .lines()
                            .find_map(|l| {
                                let (k, v) = l.split_once(':')?;
                                k.eq_ignore_ascii_case("content-length")
                                    .then(|| v.trim().parse::<usize>().ok())?
                            })
                            .unwrap_or(0);
                        if raw.len() >= pos + 4 + cl {
                            break;
                        }
                    }
                }
                let req = String::from_utf8_lossy(&raw);
                let body = match idx {
                    0 => {
                        assert!(req.starts_with("GET /bootstrap?"));
                        r#"{"challenge_id":"ch-1"}"#
                    }
                    1 => {
                        assert!(req.starts_with("POST /session/exchange"));
                        assert!(req.contains("grant-xyz"));
                        r#"{"session_id":"sid-99","session_secret":"sec-99","expires_at":"2099-01-01T00:00:00Z"}"#
                    }
                    _ => {
                        assert!(req.starts_with("POST /dl/qbz"));
                        let lower = req.to_ascii_lowercase();
                        assert!(lower.contains("x-zarz-session: sid-99"));
                        assert!(lower.contains("x-zarz-signature:"));
                        assert!(lower.contains("user-agent: mornye/test@1.0"));
                        assert!(lower.contains("accept: application/json"));
                        r#"{"download_url":"https://cdn.example.com/full.flac"}"#
                    }
                };
                let resp = format!(
                    "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                    body.len(),
                    body
                );
                stream.write_all(resp.as_bytes()).unwrap();
            }
        });

        let manifest = serde_json::json!({
            "signedSession": {
                "namespace": "zarz-v2",
                "baseUrl": format!("http://{addr}"),
                "appVersion": "test@1.0",
                "schemeLabel": "ZARZ-HMAC-V1",
                "headerPrefix": "X-Zarz-"
            }
        });
        let cfg = SignedSessionConfig::from_manifest(&manifest, Some("mornye://session-grant")).unwrap();
        let client = SignedSessionClient::new(tmp.path(), cfg).unwrap();

        // First fetch without session triggers challenge URL containing callback + challenge_id.
        let first = client.signed_fetch("POST", "/dl/qbz", "{}", &BTreeMap::new()).unwrap();
        assert_eq!(first["needsVerification"], true);
        let auth_url = first["auth_url"].as_str().unwrap();
        assert!(auth_url.contains("id=ch-1"));
        assert!(auth_url.contains("mornye%3A%2F%2Fsession-grant"));

        // Exchange grant for session credentials.
        let exchanged = client.complete_grant("grant-xyz").unwrap();
        assert_eq!(exchanged["success"], true);

        // Next signedFetch uses the new session and succeeds.
        let ok = client.signed_fetch("POST", "/dl/qbz", r#"{"id":"1"}"#, &BTreeMap::new()).unwrap();
        assert_eq!(ok["ok"], true);
        assert!(ok["body"].as_str().unwrap().contains("full.flac"));

        server.join().unwrap();
    }

    #[test]
    fn provider_unavailable_with_long_retry_after_returns_immediately() {
        let tmp = TempDir::new().unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();

        let server = std::thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let mut raw = Vec::new();
            let mut chunk = [0u8; 1024];
            loop {
                let n = stream.read(&mut chunk).unwrap();
                if n == 0 {
                    break;
                }
                raw.extend_from_slice(&chunk[..n]);
                if let Some(pos) = raw.windows(4).position(|w| w == b"\r\n\r\n") {
                    let head = String::from_utf8_lossy(&raw[..pos]);
                    let cl = head
                        .lines()
                        .find_map(|l| {
                            let (k, v) = l.split_once(':')?;
                            k.eq_ignore_ascii_case("content-length")
                                .then(|| v.trim().parse::<usize>().ok())?
                        })
                        .unwrap_or(0);
                    if raw.len() >= pos + 4 + cl {
                        break;
                    }
                }
            }
            let body = r#"{"error":"Server busy, retry shortly","code":"PROVIDER_UNAVAILABLE","origin":"provider","retryable":true,"retry_mode":"same_operation","retry_after_seconds":25}"#;
            let resp = format!(
                "HTTP/1.1 503 Service Unavailable\r\nContent-Type: application/json\r\nRetry-After: 25\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                body.len(),
                body
            );
            stream.write_all(resp.as_bytes()).unwrap();
            let _ = stream.flush();
            let _ = stream.shutdown(std::net::Shutdown::Write);
        });

        let manifest = serde_json::json!({
            "signedSession": {
                "namespace": "zarz-v2",
                "baseUrl": format!("http://{addr}"),
                "appVersion": "test@1.0",
                "schemeLabel": "ZARZ-HMAC-V1",
                "headerPrefix": "X-Zarz-"
            }
        });
        let cfg = SignedSessionConfig::from_manifest(&manifest, Some("mornye://session-grant")).unwrap();
        let client = SignedSessionClient::new(tmp.path(), cfg).unwrap();
        let rec = SessionRecord {
            install_id: "inst-1".into(),
            session_id: "sid-1".into(),
            session_secret: "sec-1".into(),
            expires_at: "2099-01-01T00:00:00Z".into(),
            namespace: "zarz-v2".into(),
            base_url: format!("http://{addr}"),
            app_version: "test@1.0".into(),
            platform: "extension".into(),
        };
        client.save_record(&rec).unwrap();

        let started = std::time::Instant::now();
        let res = client.signed_fetch("POST", "/dl/qbz", "{}", &BTreeMap::new()).unwrap();
        assert!(started.elapsed() < Duration::from_secs(2), "should not sleep 25s");
        assert_eq!(res["statusCode"], 503);
        assert_eq!(res["retryAfterSeconds"], 25);
        assert_eq!(res["code"], "PROVIDER_UNAVAILABLE");

        server.join().unwrap();
    }

    #[test]
    fn bootstrap_http_429_triggers_cooldown_without_repeating_requests() {
        let tmp = TempDir::new().unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();

        let hits = Arc::new(std::sync::atomic::AtomicUsize::new(0));
        let hits_bg = Arc::clone(&hits);
        let server = std::thread::spawn(move || {
            if let Ok((mut stream, _)) = listener.accept() {
                hits_bg.fetch_add(1, std::sync::atomic::Ordering::SeqCst);
                let mut buf = [0u8; 512];
                let _ = stream.read(&mut buf);
                let resp = "HTTP/1.1 429 Too Many Requests\r\nRetry-After: 20\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                let _ = stream.write_all(resp.as_bytes());
                let _ = stream.flush();
            }
        });

        let manifest = serde_json::json!({
            "signedSession": {
                "namespace": "zarz-v2",
                "baseUrl": format!("http://{addr}"),
                "appVersion": "test@1.0",
                "schemeLabel": "ZARZ-HMAC-V1",
                "headerPrefix": "X-Zarz-",
                "endpoints": {
                    "bootstrap": "/bootstrap",
                    "challenge": "/challenge"
                }
            }
        });
        let cfg = SignedSessionConfig::from_manifest(&manifest, Some("mornye://session-grant")).unwrap();
        let client = SignedSessionClient::new(tmp.path(), cfg.clone()).unwrap();

        let first = client.preflight().unwrap_err().to_string();
        assert!(first.contains("429"), "unexpected error: {first}");

        // A new client pointing to the same scope directory must respect the cooldown without dialing again.
        let second_client = SignedSessionClient::new(tmp.path(), cfg).unwrap();
        let second = second_client.preflight().unwrap_err().to_string();
        assert!(second.contains("429"), "unexpected error: {second}");
        assert_eq!(hits.load(std::sync::atomic::Ordering::SeqCst), 1);

        server.join().unwrap();
    }

    #[test]
    fn preflight_reuses_cached_auth_url_when_rate_limited() {
        let tmp = TempDir::new().unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();

        let hits = Arc::new(std::sync::atomic::AtomicUsize::new(0));
        let hits_bg = Arc::clone(&hits);
        let server = std::thread::spawn(move || {
            for idx in 0..2 {
                if let Ok((mut stream, _)) = listener.accept() {
                    hits_bg.fetch_add(1, std::sync::atomic::Ordering::SeqCst);
                    let mut buf = [0u8; 512];
                    let _ = stream.read(&mut buf);
                    let resp = if idx == 0 {
                        let body = r#"{"challenge_id":"ch-abc"}"#;
                        format!(
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                            body.len(),
                            body
                        )
                    } else {
                        "HTTP/1.1 429 Too Many Requests\r\nRetry-After: 20\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".into()
                    };
                    let _ = stream.write_all(resp.as_bytes());
                    let _ = stream.flush();
                }
            }
        });

        let manifest = serde_json::json!({
            "signedSession": {
                "namespace": "zarz-v2",
                "baseUrl": format!("http://{addr}"),
                "appVersion": "test@1.0",
                "schemeLabel": "ZARZ-HMAC-V1",
                "headerPrefix": "X-Zarz-",
                "endpoints": {
                    "bootstrap": "/bootstrap",
                    "challenge": "/challenge"
                }
            }
        });
        let cfg = SignedSessionConfig::from_manifest(&manifest, Some("mornye://session-grant")).unwrap();
        let client = SignedSessionClient::new(tmp.path(), cfg.clone()).unwrap();

        let first = client.preflight().unwrap();
        assert_eq!(first["needsVerification"], true);
        let first_url = first["auth_url"].as_str().unwrap().to_string();
        assert!(first_url.contains("ch-abc"));

        let second_client = SignedSessionClient::new(tmp.path(), cfg.clone()).unwrap();
        let second = second_client.preflight().unwrap();
        assert_eq!(second["auth_url"].as_str().unwrap(), first_url);

        // Even after hitting HTTP 429 on that second bootstrap attempt, a third attempt uses the cached URL without dialing again.
        let third_client = SignedSessionClient::new(tmp.path(), cfg).unwrap();
        let third = third_client.preflight().unwrap();
        assert_eq!(third["auth_url"].as_str().unwrap(), first_url);
        assert_eq!(hits.load(std::sync::atomic::Ordering::SeqCst), 2);

        server.join().unwrap();
    }
}
