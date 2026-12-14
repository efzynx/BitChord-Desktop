use crate::error::ExtensionError;
use serde::{Deserialize, Serialize};

/// Parsed representation of a BYO extension repository `registry.json`.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct RegistryDocument {
    #[serde(default)]
    pub version: u32,
    #[serde(default)]
    pub updated_at: String,
    #[serde(default)]
    pub extensions: Vec<RegistryEntry>,
}

/// One installable extension entry listed inside a BYO `registry.json`.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct RegistryEntry {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub display_name: String,
    #[serde(default)]
    pub version: String,
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub download_url: String,
    #[serde(default)]
    pub sha256: String,
    #[serde(default)]
    pub category: String,
    #[serde(default)]
    pub tags: Vec<String>,
    #[serde(default)]
    pub icon_url: String,
    #[serde(default)]
    pub runtime: String,
    #[serde(default)]
    pub min_app_version: String,
    #[serde(default)]
    pub updated_at: String,
}

/// Parse and normalize a Mornye/SpotiFLAC-compatible `registry.json` document.
pub fn parse_registry(raw_json: &str) -> Result<RegistryDocument, ExtensionError> {
    let value: serde_json::Value = serde_json::from_str(raw_json)
        .map_err(|err| ExtensionError::InvalidRegistry(err.to_string()))?;

    let obj = value
        .as_object()
        .ok_or_else(|| ExtensionError::InvalidRegistry("root JSON must be an object".into()))?;

    let ext_value = obj
        .get("extensions")
        .ok_or_else(|| ExtensionError::InvalidRegistry("missing 'extensions' array".into()))?;

    if !ext_value.is_array() {
        return Err(ExtensionError::InvalidRegistry(
            "'extensions' field must be an array".into(),
        ));
    }

    let mut doc: RegistryDocument = serde_json::from_value(value)
        .map_err(|err| ExtensionError::InvalidRegistry(err.to_string()))?;

    doc.extensions.retain_mut(|entry| {
        if entry.id.trim().is_empty() {
            entry.id = entry.name.trim().to_string();
        } else {
            entry.id = entry.id.trim().to_string();
        }
        if entry.name.trim().is_empty() {
            entry.name = entry.id.clone();
        } else {
            entry.name = entry.name.trim().to_string();
        }
        if entry.display_name.trim().is_empty() {
            entry.display_name = entry.name.clone();
        } else {
            entry.display_name = entry.display_name.trim().to_string();
        }
        entry.download_url = entry.download_url.trim().to_string();
        entry.sha256 = entry.sha256.trim().to_ascii_lowercase();
        entry.version = entry.version.trim().to_string();
        entry.runtime = entry.runtime.trim().to_ascii_lowercase();
        !entry.id.is_empty() && !entry.download_url.is_empty()
    });

    if doc.extensions.is_empty() {
        return Err(ExtensionError::InvalidRegistry(
            "registry contains no valid extension entries".into(),
        ));
    }

    Ok(doc)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_valid_registry_and_normalizes_fields() {
        let json = r#"{
            "version": 1,
            "updated_at": "2026-12-01T00:00:00Z",
            "extensions": [
                {
                    "id": "demo-ext",
                    "name": "demo-ext",
                    "display_name": "Demo Ext",
                    "version": "1.0.0",
                    "download_url": "https://example.com/demo-ext.sflx",
                    "sha256": "ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789",
                    "category": "download",
                    "tags": ["lossless"]
                },
                {
                    "id": "",
                    "download_url": ""
                }
            ]
        }"#;

        let doc = parse_registry(json).expect("valid registry should parse");
        assert_eq!(doc.version, 1);
        assert_eq!(doc.extensions.len(), 1);
        let entry = &doc.extensions[0];
        assert_eq!(entry.id, "demo-ext");
        assert_eq!(
            entry.sha256,
            "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
        );
    }

    #[test]
    fn rejects_missing_or_empty_extensions() {
        assert!(parse_registry(r#"{"version":1}"#).is_err());
        assert!(parse_registry(r#"{"version":1,"extensions":[]}"#).is_err());
        assert!(parse_registry(r#"[{"id":"x"}]"#).is_err());
    }
}
