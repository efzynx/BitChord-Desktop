use thiserror::Error;

/// Errors returned by the BitChord BYO extension core.
#[derive(Debug, Error)]
pub enum ExtensionError {
    #[error("invalid argument: {0}")]
    InvalidArgument(String),

    #[error("invalid registry JSON: {0}")]
    InvalidRegistry(String),

    #[error("invalid manifest JSON: {0}")]
    InvalidManifest(String),

    #[error("HTTP request failed: {0}")]
    Network(String),

    #[error("SHA-256 mismatch: expected {expected}, got {actual}")]
    ChecksumMismatch { expected: String, actual: String },

    #[error("invalid extension archive: {0}")]
    InvalidArchive(String),

    #[error("permission denied: {0}")]
    PermissionDenied(String),

    #[error("JS runtime error: {0}")]
    Script(String),

    #[error("filesystem error: {0}")]
    Io(#[from] std::io::Error),
}
