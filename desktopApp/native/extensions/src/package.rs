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

    let manifest: ExtensionManifest = serde_json::from_slice(manifest_bytes)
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

    Ok(InstalledExtension {
        id: ext_id.clone(),
        name: if manifest.name.trim().is_empty() {
            ext_id
        } else {
            manifest.name.trim().to_string()
        },
        display_name: manifest.resolved_display_name(),
        version: manifest.version.trim().to_string(),
        description: manifest.description.trim().to_string(),
        sha256: actual_sha256,
        install_path: final_dir.to_string_lossy().into_owned(),
        has_signed_session: manifest.signed_session.is_some(),
    })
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
        let raw_manifest = match fs::read(&manifest_path) {
            Ok(bytes) => bytes,
            Err(_) => continue,
        };
        let manifest: ExtensionManifest = match serde_json::from_slice(&raw_manifest) {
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

        out.push(InstalledExtension {
            id: ext_id.clone(),
            name: if manifest.name.trim().is_empty() {
                ext_id
            } else {
                manifest.name.trim().to_string()
            },
            display_name: manifest.resolved_display_name(),
            version: manifest.version.trim().to_string(),
            description: manifest.description.trim().to_string(),
            sha256: meta_sha,
            install_path: path.to_string_lossy().into_owned(),
            has_signed_session: manifest.signed_session.is_some(),
        });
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
}
