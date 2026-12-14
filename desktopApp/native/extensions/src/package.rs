use crate::error::ExtensionError;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::HashSet;
use std::fs;
use std::io::{Cursor, Read};
use std::path::{Component, Path, PathBuf};
use zip::ZipArchive;

const MAX_EXTRACTED_BYTES: u64 = 32 * 1024 * 1024;
const MAX_ARCHIVE_FILES: usize = 256;
const META_FILE_NAME: &str = ".bitchord-meta.json";

/// Subset of `manifest.json` fields validated by the package installer.
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct ExtensionManifest {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub name: String,
    #[serde(default, rename = "displayName")]
    pub display_name: String,
    #[serde(default)]
    pub version: String,
    #[serde(default)]
    pub description: String,
    #[serde(default, rename = "type")]
    pub kind: serde_json::Value,
    #[serde(default, rename = "minAppVersion")]
    pub min_app_version: String,
    #[serde(default, rename = "signedSession")]
    pub signed_session: Option<serde_json::Value>,
    #[serde(default)]
    pub permissions: Option<serde_json::Value>,
    #[serde(default, rename = "requiresNativeContainerConversion")]
    pub requires_native_container_conversion: bool,
}

impl ExtensionManifest {
    /// Canonical identifier used for storage and lookup.
    pub fn resolved_id(&self) -> String {
        let candidate = if !self.id.trim().is_empty() {
            self.id.trim()
        } else {
            self.name.trim()
        };
        candidate.to_string()
    }

    /// Human-friendly display title.
    pub fn resolved_display_name(&self) -> String {
        if !self.display_name.trim().is_empty() {
            self.display_name.trim().to_string()
        } else if !self.name.trim().is_empty() {
            self.name.trim().to_string()
        } else {
            self.resolved_id()
        }
    }
}

/// Option entry declared by a `select` setting in `manifest.json`.
#[derive(Debug, Clone, Serialize, Deserialize, Default, PartialEq, Eq)]
pub struct ManifestSettingOption {
    #[serde(default)]
    pub value: String,
    #[serde(default)]
    pub label: String,
    #[serde(default)]
    pub description: String,
}

/// Dynamic setting field parsed from `manifest.json -> settings`.
#[derive(Debug, Clone, Serialize, Deserialize, Default, PartialEq, Eq)]
pub struct ManifestSettingField {
    #[serde(default)]
    pub key: String,
    #[serde(default)]
    pub label: String,
    #[serde(default)]
    pub setting_type: String,
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub default_value: String,
    #[serde(default)]
    pub placeholder: String,
    #[serde(default)]
    pub options: Vec<ManifestSettingOption>,
    #[serde(default)]
    pub action: String,
    #[serde(default)]
    pub required: bool,
    #[serde(default)]
    pub secret: bool,
}

/// Downloadable quality option parsed from `manifest.json -> qualityOptions`.
#[derive(Debug, Clone, Serialize, Deserialize, Default, PartialEq, Eq)]
pub struct ManifestQualityOption {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub label: String,
    #[serde(default)]
    pub description: String,
}

fn default_true() -> bool {
    true
}

/// Metadata recorded next to an installed extension directory.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InstalledExtension {
    pub id: String,
    pub name: String,
    pub display_name: String,
    pub version: String,
    pub description: String,
    pub sha256: String,
    pub install_path: String,
    pub has_signed_session: bool,
    #[serde(default)]
    pub ext_types: Vec<String>,
    #[serde(default)]
    pub capabilities: Vec<String>,
    #[serde(default)]
    pub settings_schema: Vec<ManifestSettingField>,
    #[serde(default)]
    pub quality_options: Vec<ManifestQualityOption>,
    #[serde(default)]
    pub requires_native_container_conversion: bool,
    #[serde(default)]
    pub url_handler_patterns: Vec<String>,
    #[serde(default = "default_true")]
    pub search_enabled: bool,
    #[serde(default)]
    pub search_filters: Vec<String>,
}

fn json_text(val: Option<&serde_json::Value>) -> String {
    match val {
        Some(serde_json::Value::String(s)) => s.trim().to_string(),
        Some(serde_json::Value::Number(n)) => n.to_string(),
        Some(serde_json::Value::Bool(b)) => b.to_string(),
        _ => String::new(),
    }
}

fn parse_ext_types(raw: &serde_json::Value) -> Vec<String> {
    let mut out = Vec::new();
    match raw.get("type") {
        Some(serde_json::Value::String(s)) => {
            for part in s.split(',') {
                let p = part.trim().to_ascii_lowercase();
                if !p.is_empty() && !out.contains(&p) {
                    out.push(p);
                }
            }
        }
        Some(serde_json::Value::Array(arr)) => {
            for item in arr {
                let p = json_text(Some(item)).to_ascii_lowercase();
                if !p.is_empty() && !out.contains(&p) {
                    out.push(p);
                }
            }
        }
        _ => {}
    }
    out
}

fn parse_capabilities(raw: &serde_json::Value) -> Vec<String> {
    let mut out = Vec::new();
    if let Some(arr) = raw.get("capabilities").and_then(|v| v.as_array()) {
        for item in arr {
            let cap = json_text(Some(item));
            if !cap.is_empty() && !out.contains(&cap) {
                out.push(cap);
            }
        }
    }
    if let Some(obj) = raw.get("capabilities").and_then(|v| v.as_object()) {
        for (k, v) in obj {
            if v.as_bool() == Some(true) && !out.contains(k) {
                out.push(k.clone());
            }
        }
    }
    out
}

fn parse_settings_schema(raw: &serde_json::Value) -> Vec<ManifestSettingField> {
    let Some(arr) = raw.get("settings").and_then(|v| v.as_array()) else {
        return Vec::new();
    };
    let mut out = Vec::new();
    for item in arr {
        let Some(obj) = item.as_object() else {
            continue;
        };
        let key = json_text(obj.get("key").or_else(|| obj.get("id")));
        if key.is_empty() {
            continue;
        }
        let raw_type = json_text(obj.get("type").or_else(|| obj.get("kind"))).to_ascii_lowercase();
        let setting_type = if raw_type.is_empty() { "string".into() } else { raw_type };
        let secret = obj.get("secret").and_then(|v| v.as_bool()).unwrap_or(false)
            || matches!(setting_type.as_str(), "secret" | "password" | "token");
        let label = json_text(
            obj.get("label")
                .or_else(|| obj.get("title"))
                .or_else(|| obj.get("name")),
        );
        let description = json_text(
            obj.get("description")
                .or_else(|| obj.get("subtitle"))
                .or_else(|| obj.get("help")),
        );
        let default_value = json_text(obj.get("default").or_else(|| obj.get("defaultValue")));
        let placeholder = json_text(obj.get("placeholder"));
        let action = json_text(obj.get("action").or_else(|| obj.get("handler")));
        let required = obj.get("required").and_then(|v| v.as_bool()).unwrap_or(false);

        let mut options = Vec::new();
        if let Some(opts) = obj
            .get("options")
            .or_else(|| obj.get("choices"))
            .and_then(|v| v.as_array())
        {
            for opt in opts {
                match opt {
                    serde_json::Value::String(s) => {
                        let v = s.trim().to_string();
                        if !v.is_empty() {
                            options.push(ManifestSettingOption {
                                value: v.clone(),
                                label: v,
                                description: String::new(),
                            });
                        }
                    }
                    serde_json::Value::Object(m) => {
                        let val = json_text(
                            m.get("value")
                                .or_else(|| m.get("id"))
                                .or_else(|| m.get("key")),
                        );
                        let lbl = json_text(
                            m.get("label")
                                .or_else(|| m.get("title"))
                                .or_else(|| m.get("name")),
                        );
                        let desc = json_text(m.get("description").or_else(|| m.get("detail")));
                        let resolved_val = if !val.is_empty() { val } else { lbl.clone() };
                        if !resolved_val.is_empty() {
                            options.push(ManifestSettingOption {
                                value: resolved_val.clone(),
                                label: if lbl.is_empty() { resolved_val } else { lbl },
                                description: desc,
                            });
                        }
                    }
                    _ => {}
                }
            }
        }

        out.push(ManifestSettingField {
            key: key.clone(),
            label: if label.is_empty() { key } else { label },
            setting_type,
            description,
            default_value,
            placeholder,
            options,
            action,
            required,
            secret,
        });
    }
    out
}

fn parse_quality_options(raw: &serde_json::Value) -> Vec<ManifestQualityOption> {
    let Some(arr) = raw
        .get("qualityOptions")
        .or_else(|| raw.get("qualities"))
        .or_else(|| raw.get("formats"))
        .and_then(|v| v.as_array())
    else {
        return Vec::new();
    };
    let mut out = Vec::new();
    for item in arr {
        match item {
            serde_json::Value::String(s) => {
                let id = s.trim().to_string();
                if !id.is_empty() {
                    out.push(ManifestQualityOption {
                        id: id.clone(),
                        label: id,
                        description: String::new(),
                    });
                }
            }
            serde_json::Value::Object(obj) => {
                let id = json_text(
                    obj.get("id")
                        .or_else(|| obj.get("key"))
                        .or_else(|| obj.get("value"))
                        .or_else(|| obj.get("quality")),
                );
                let label = json_text(
                    obj.get("label")
                        .or_else(|| obj.get("name"))
                        .or_else(|| obj.get("title")),
                );
                let desc = json_text(
                    obj.get("description")
                        .or_else(|| obj.get("detail"))
                        .or_else(|| obj.get("subtitle")),
                );
                let resolved_id = if !id.is_empty() { id } else { label.clone() };
                if !resolved_id.is_empty() {
                    out.push(ManifestQualityOption {
                        id: resolved_id.clone(),
                        label: if label.is_empty() { resolved_id } else { label },
                        description: desc,
                    });
                }
            }
            _ => {}
        }
    }
    out
}

fn parse_url_handler_patterns(raw: &serde_json::Value) -> Vec<String> {
    let Some(handler) = raw.get("urlHandler").and_then(|v| v.as_object()) else {
        return Vec::new();
    };
    if handler.get("enabled").and_then(|v| v.as_bool()) == Some(false) {
        return Vec::new();
    }
    handler
        .get("patterns")
        .and_then(|v| v.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|v| v.as_str().map(|s| s.trim().to_ascii_lowercase()))
                .filter(|s| !s.is_empty())
                .collect()
        })
        .unwrap_or_default()
}

fn parse_search_behavior(raw: &serde_json::Value) -> (bool, Vec<String>) {
    let Some(sb) = raw.get("searchBehavior").and_then(|v| v.as_object()) else {
        return (true, Vec::new());
    };
    let enabled = sb.get("enabled").and_then(|v| v.as_bool()).unwrap_or(true);
    let filters = sb
        .get("filters")
        .and_then(|v| v.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|item| item.get("id").and_then(|v| v.as_str()).map(|s| s.trim().to_string()))
                .filter(|s| !s.is_empty())
                .collect()
        })
        .unwrap_or_default();
    (enabled, filters)
}

fn build_installed_extension(
    ext_id: String,
    manifest: &ExtensionManifest,
    raw_manifest: &serde_json::Value,
    sha256: String,
    install_dir: &Path,
) -> InstalledExtension {
    let capabilities = parse_capabilities(raw_manifest);
    let (search_enabled, search_filters) = parse_search_behavior(raw_manifest);
    let requires_conversion = manifest.requires_native_container_conversion
        || capabilities
            .iter()
            .any(|c| c.eq_ignore_ascii_case("requiresNativeContainerConversion"));
    InstalledExtension {
        id: ext_id.clone(),
        name: if manifest.name.trim().is_empty() {
            ext_id
        } else {
            manifest.name.trim().to_string()
        },
        display_name: manifest.resolved_display_name(),
        version: manifest.version.trim().to_string(),
        description: manifest.description.trim().to_string(),
        sha256,
        install_path: install_dir.to_string_lossy().into_owned(),
        has_signed_session: manifest.signed_session.is_some(),
        ext_types: parse_ext_types(raw_manifest),
        capabilities,
        settings_schema: parse_settings_schema(raw_manifest),
        quality_options: parse_quality_options(raw_manifest),
        requires_native_container_conversion: requires_conversion,
        url_handler_patterns: parse_url_handler_patterns(raw_manifest),
        search_enabled,
        search_filters,
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct StoredMeta {
    sha256: String,
}

fn validate_extension_id(id: &str) -> Result<String, ExtensionError> {
    let trimmed = id.trim();
    if trimmed.is_empty() {
        return Err(ExtensionError::InvalidManifest(
            "manifest must specify non-empty 'name' or 'id'".into(),
        ));
    }
    if trimmed.starts_with('.')
        || !trimmed
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '-' | '_' | '.'))
    {
        return Err(ExtensionError::InvalidManifest(format!(
            "extension id contains disallowed characters: {trimmed}"
        )));
    }
    Ok(trimmed.to_string())
}

fn sanitize_archive_relative_path(raw: &str) -> Result<PathBuf, ExtensionError> {
    if raw.contains('\\') || raw.contains('\0') {
        return Err(ExtensionError::InvalidArchive(format!(
            "disallowed path separator in archive entry: {raw}"
        )));
    }
    let path = Path::new(raw);
    let mut out = PathBuf::new();
    for component in path.components() {
        match component {
            Component::Normal(part) => out.push(part),
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => {
                return Err(ExtensionError::InvalidArchive(format!(
                    "unsafe archive entry path: {raw}"
                )));
            }
        }
    }
    Ok(out)
}

fn sha256_hex(bytes: &[u8]) -> String {
    let digest = Sha256::digest(bytes);
    hex::encode(digest)
}

fn verify_sha256(actual: &str, expected: Option<&str>) -> Result<(), ExtensionError> {
    let Some(expected) = expected.map(str::trim).filter(|s| !s.is_empty()) else {
        return Ok(());
    };
    let expected_lower = expected.to_ascii_lowercase();
    if actual != expected_lower {
        return Err(ExtensionError::ChecksumMismatch {
            expected: expected_lower,
            actual: actual.to_string(),
        });
    }
    Ok(())
}

/// Install a `.sflx` or `.spotiflac-ext` ZIP package from memory into `install_root`.
pub fn install_from_bytes(
    bytes: &[u8],
    expected_sha256: Option<&str>,
    install_root: &Path,
) -> Result<InstalledExtension, ExtensionError> {
    let actual_sha256 = sha256_hex(bytes);
    verify_sha256(&actual_sha256, expected_sha256)?;

    let cursor = Cursor::new(bytes);
    let mut archive =
        ZipArchive::new(cursor).map_err(|err| ExtensionError::InvalidArchive(err.to_string()))?;

    if archive.len() > MAX_ARCHIVE_FILES {
        return Err(ExtensionError::InvalidArchive(format!(
            "archive contains too many entries ({})",
            archive.len()
        )));
    }

    let mut raw_entries: Vec<(PathBuf, Vec<u8>)> = Vec::new();
    let mut total_bytes: u64 = 0;

    for idx in 0..archive.len() {
        let mut entry = archive
            .by_index(idx)
            .map_err(|err| ExtensionError::InvalidArchive(err.to_string()))?;

        if entry.is_dir() {
            continue;
        }
        let rel = sanitize_archive_relative_path(entry.name())?;
        if rel.as_os_str().is_empty() {
            continue;
        }

        let declared = entry.size();
        if total_bytes.saturating_add(declared) > MAX_EXTRACTED_BYTES {
            return Err(ExtensionError::InvalidArchive(
                "extracted archive exceeds size limit".into(),
            ));
        }

        let mut buf = Vec::with_capacity(declared.min(1024 * 1024) as usize);
        let mut chunk = [0u8; 8192];
        loop {
            let n = entry.read(&mut chunk)?;
            if n == 0 {
                break;
            }
            total_bytes = total_bytes.saturating_add(n as u64);
            if total_bytes > MAX_EXTRACTED_BYTES {
                return Err(ExtensionError::InvalidArchive(
                    "extracted archive exceeds size limit".into(),
                ));
            }
            buf.extend_from_slice(&chunk[..n]);
        }
        raw_entries.push((rel, buf));
    }

    // Support both flat archives (`manifest.json`) and single-folder wrapped archives (`ext/manifest.json`).
    let strip_prefix: Option<PathBuf> = if raw_entries
        .iter()
        .any(|(p, _)| p == Path::new("manifest.json"))
    {
        None
    } else {
        let top_dirs: HashSet<PathBuf> = raw_entries
            .iter()
            .filter_map(|(p, _)| p.components().next().map(|c| PathBuf::from(c.as_os_str())))
            .collect();
        if top_dirs.len() == 1 {
            top_dirs.into_iter().next()
        } else {
            None
        }
    };

    let entries: Vec<(PathBuf, Vec<u8>)> = raw_entries
        .into_iter()
        .filter_map(|(p, data)| {
            let normalized = match &strip_prefix {
                Some(prefix) => p.strip_prefix(prefix).ok()?.to_path_buf(),
                None => p,
            };
            if normalized.as_os_str().is_empty() {
                None
            } else {
                Some((normalized, data))
            }
        })
        .collect();

    let manifest_bytes = entries
        .iter()
        .find(|(p, _)| p == Path::new("manifest.json"))
        .map(|(_, data)| data.as_slice())
        .ok_or_else(|| ExtensionError::InvalidArchive("missing manifest.json".into()))?;

    if !entries.iter().any(|(p, _)| p == Path::new("index.js")) {
        return Err(ExtensionError::InvalidArchive("missing index.js".into()));
    }

    let raw_manifest: serde_json::Value = serde_json::from_slice(manifest_bytes)
        .map_err(|err| ExtensionError::InvalidManifest(err.to_string()))?;
    let manifest: ExtensionManifest = serde_json::from_value(raw_manifest.clone())
        .map_err(|err| ExtensionError::InvalidManifest(err.to_string()))?;

    let ext_id = validate_extension_id(&manifest.resolved_id())?;
    fs::create_dir_all(install_root)?;

    let staging_dir = install_root.join(format!(".staging-{ext_id}"));
    if staging_dir.exists() {
        fs::remove_dir_all(&staging_dir)?;
    }
    fs::create_dir_all(&staging_dir)?;

    for (rel, data) in &entries {
        if rel == Path::new(META_FILE_NAME) {
            continue;
        }
        let target = staging_dir.join(rel);
        if let Some(parent) = target.parent() {
            fs::create_dir_all(parent)?;
        }
        fs::write(&target, data)?;
    }

    let meta = StoredMeta {
        sha256: actual_sha256.clone(),
    };
    fs::write(
        staging_dir.join(META_FILE_NAME),
        serde_json::to_vec_pretty(&meta)
            .map_err(|err| ExtensionError::InvalidManifest(err.to_string()))?,
    )?;

    let final_dir = install_root.join(&ext_id);
    if final_dir.exists() {
        fs::remove_dir_all(&final_dir)?;
    }
    fs::rename(&staging_dir, &final_dir)?;

    Ok(build_installed_extension(
        ext_id,
        &manifest,
        &raw_manifest,
        actual_sha256,
        &final_dir,
    ))
}

/// Install a `.sflx` or `.spotiflac-ext` package from disk.
pub fn install_from_file(
    package_path: &Path,
    expected_sha256: Option<&str>,
    install_root: &Path,
) -> Result<InstalledExtension, ExtensionError> {
    let bytes = fs::read(package_path)?;
    install_from_bytes(&bytes, expected_sha256, install_root)
}

/// List all valid installed extensions under `install_root`.
pub fn list_installed(install_root: &Path) -> Result<Vec<InstalledExtension>, ExtensionError> {
    if !install_root.exists() {
        return Ok(Vec::new());
    }
    let mut out = Vec::new();
    for entry in fs::read_dir(install_root)? {
        let entry = entry?;
        let path = entry.path();
        if !path.is_dir() {
            continue;
        }
        let dir_name = entry.file_name();
        if dir_name.to_string_lossy().starts_with('.') {
            continue;
        }
        let manifest_path = path.join("manifest.json");
        let entry_js = path.join("index.js");
        if !manifest_path.is_file() || !entry_js.is_file() {
            continue;
        }
        let raw_bytes = match fs::read(&manifest_path) {
            Ok(bytes) => bytes,
            Err(_) => continue,
        };
        let raw_manifest: serde_json::Value = match serde_json::from_slice(&raw_bytes) {
            Ok(m) => m,
            Err(_) => continue,
        };
        let manifest: ExtensionManifest = match serde_json::from_value(raw_manifest.clone()) {
            Ok(m) => m,
            Err(_) => continue,
        };
        let Ok(ext_id) = validate_extension_id(&manifest.resolved_id()) else {
            continue;
        };
        let meta_sha = fs::read(path.join(META_FILE_NAME))
            .ok()
            .and_then(|bytes| serde_json::from_slice::<StoredMeta>(&bytes).ok())
            .map(|m| m.sha256)
            .unwrap_or_default();

        out.push(build_installed_extension(
            ext_id,
            &manifest,
            &raw_manifest,
            meta_sha,
            &path,
        ));
    }
    out.sort_by(|a, b| a.id.cmp(&b.id));
    Ok(out)
}

/// Remove an installed extension by ID from `install_root`.
pub fn uninstall(install_root: &Path, ext_id: &str) -> Result<bool, ExtensionError> {
    let valid_id = validate_extension_id(ext_id)?;
    let target = install_root.join(&valid_id);
    if !target.exists() {
        return Ok(false);
    }
    fs::remove_dir_all(&target)?;
    Ok(true)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use tempfile::TempDir;
    use zip::write::SimpleFileOptions;
    use zip::ZipWriter;

    fn build_zip(files: &[(&str, &[u8])]) -> Vec<u8> {
        let mut cursor = Cursor::new(Vec::new());
        {
            let mut writer = ZipWriter::new(&mut cursor);
            let opts = SimpleFileOptions::default();
            for (name, data) in files {
                writer.start_file(*name, opts).unwrap();
                writer.write_all(data).unwrap();
            }
            writer.finish().unwrap();
        }
        cursor.into_inner()
    }

    #[test]
    fn installs_lists_and_uninstalls_valid_package() {
        let tmp = TempDir::new().unwrap();
        let pkg = build_zip(&[
            (
                "manifest.json",
                br#"{"name":"sample-src","displayName":"Sample Source","version":"1.2.0","description":"Demo"}"#,
            ),
            ("index.js", b"registerExtension({});"),
        ]);
        let digest = sha256_hex(&pkg);

        let installed = install_from_bytes(&pkg, Some(&digest), tmp.path()).unwrap();
        assert_eq!(installed.id, "sample-src");
        assert_eq!(installed.display_name, "Sample Source");
        assert_eq!(installed.sha256, digest);
        assert!(!installed.has_signed_session);

        let list = list_installed(tmp.path()).unwrap();
        assert_eq!(list.len(), 1);
        assert_eq!(list[0].id, "sample-src");

        assert!(uninstall(tmp.path(), "sample-src").unwrap());
        assert!(!uninstall(tmp.path(), "sample-src").unwrap());
        assert!(list_installed(tmp.path()).unwrap().is_empty());
    }

    #[test]
    fn rejects_checksum_mismatch_and_zip_slip() {
        let tmp = TempDir::new().unwrap();
        let pkg = build_zip(&[
            ("manifest.json", br#"{"name":"bad-hash","version":"1.0"}"#),
            ("index.js", b"registerExtension({});"),
        ]);

        let err = install_from_bytes(&pkg, Some("0000"), tmp.path()).unwrap_err();
        assert!(matches!(err, ExtensionError::ChecksumMismatch { .. }));

        let slip = build_zip(&[
            ("../escape.txt", b"nope"),
            ("manifest.json", br#"{"name":"slip","version":"1.0"}"#),
            ("index.js", b""),
        ]);
        let err = install_from_bytes(&slip, None, tmp.path()).unwrap_err();
        assert!(matches!(err, ExtensionError::InvalidArchive(_)));
    }

    #[test]
    fn parses_rich_manifest_settings_quality_options_and_capabilities() {
        let tmp = TempDir::new().unwrap();
        let pkg = build_zip(&[
            (
                "manifest.json",
                br#"{
                    "id": "jellyfin-ext",
                    "displayName": "Jellyfin",
                    "version": "2.1.0",
                    "type": ["download_provider", "metadata_provider"],
                    "capabilities": ["preparedContext@1", "requiresNativeContainerConversion"],
                    "qualityOptions": [
                        { "id": "ORIGINAL", "label": "Original", "description": "Direct play" },
                        { "id": "OPUS_128", "label": "Opus 128", "description": "Transcoded 128 kbps" }
                    ],
                    "settings": [
                        { "key": "serverUrl", "label": "Server URL", "type": "string", "required": true },
                        { "key": "apiKey", "label": "API Key", "type": "secret" },
                        { "key": "mode", "label": "Audio Mode", "type": "select", "default": "direct", "options": ["direct", { "value": "transcode", "label": "Transcode" }] },
                        { "key": "testBtn", "label": "Test Connection", "type": "test_button", "action": "testConnection" }
                    ]
                }"#,
            ),
            ("index.js", b"registerExtension({});"),
        ]);

        let installed = install_from_bytes(&pkg, None, tmp.path()).unwrap();
        assert_eq!(installed.ext_types, vec!["download_provider", "metadata_provider"]);
        assert!(installed.requires_native_container_conversion);
        assert_eq!(installed.quality_options.len(), 2);
        assert_eq!(installed.quality_options[0].id, "ORIGINAL");
        assert_eq!(installed.settings_schema.len(), 4);
        assert_eq!(installed.settings_schema[1].secret, true);
        assert_eq!(installed.settings_schema[2].options.len(), 2);
        assert_eq!(installed.settings_schema[3].setting_type, "test_button");
        assert_eq!(installed.settings_schema[3].action, "testConnection");
    }
}
