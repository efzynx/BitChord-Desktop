//! Audio container metadata & cover art writer powered by `lofty`.

use lofty::config::WriteOptions;
use lofty::file::{AudioFile, FileType, TaggedFileExt};
use lofty::picture::{MimeType, Picture, PictureType};
use lofty::probe::Probe;
use lofty::tag::{Accessor, ItemKey, Tag};
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::Path;

#[derive(Debug, Clone, Deserialize, Default)]
pub struct AudioTagPayload {
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub artist: String,
    #[serde(default)]
    pub album: String,
    #[serde(default)]
    pub album_artist: String,
    #[serde(default)]
    pub track_number: u32,
    #[serde(default)]
    pub disc_number: u32,
    #[serde(default)]
    pub release_date: String,
    #[serde(default)]
    pub isrc: String,
    #[serde(default)]
    pub cover_path: String,
}

#[derive(Debug, Clone, Serialize)]
pub struct AudioTagWriteResult {
    pub written: bool,
    pub tag_type: String,
    pub cover_embedded: bool,
    pub reason: String,
}

pub fn write_audio_tags(
    file_path: &Path,
    payload: &AudioTagPayload,
) -> Result<AudioTagWriteResult, String> {
    if !file_path.is_file() {
        return Err(format!("audio file does not exist: {}", file_path.display()));
    }

    let probe = Probe::open(file_path)
        .map_err(|e| format!("failed to open audio file for tagging: {e}"))?
        .guess_file_type()
        .map_err(|e| format!("failed to detect audio container: {e}"))?;

    let Some(file_type) = probe.file_type() else {
        return Ok(AudioTagWriteResult {
            written: false,
            tag_type: String::new(),
            cover_embedded: false,
            reason: "unrecognized audio container".into(),
        });
    };

    if !is_tag_writable(file_type) {
        return Ok(AudioTagWriteResult {
            written: false,
            tag_type: format!("{file_type:?}"),
            cover_embedded: false,
            reason: format!("container {:?} does not support tag writing", file_type),
        });
    }

    let mut tagged_file = probe
        .read()
        .map_err(|e| format!("failed to parse audio file tags: {e}"))?;

    let primary_type = tagged_file.primary_tag_type();
    if tagged_file.primary_tag().is_none() {
        tagged_file.insert_tag(Tag::new(primary_type));
    }

    let tag = tagged_file
        .primary_tag_mut()
        .ok_or_else(|| "no writable tag container available".to_string())?;

    let mut touched = false;

    if let Some(title) = clean_text(&payload.title) {
        tag.set_title(title);
        touched = true;
    }
    if let Some(artist) = clean_text(&payload.artist) {
        tag.set_artist(artist);
        touched = true;
    }
    if let Some(album) = clean_text(&payload.album) {
        tag.set_album(album);
        touched = true;
    }
    if let Some(album_artist) = clean_text(&payload.album_artist) {
        tag.insert_text(ItemKey::AlbumArtist, album_artist);
        touched = true;
    }
    if payload.track_number > 0 {
        tag.set_track(payload.track_number);
        touched = true;
    }
    if payload.disc_number > 0 {
        tag.set_disk(payload.disc_number);
        touched = true;
    }
    if let Some(date) = clean_text(&payload.release_date) {
        if let Some(year) = parse_leading_year(&date) {
            tag.insert_text(ItemKey::Year, year.to_string());
        }
        if date.len() > 4 {
            tag.insert_text(ItemKey::RecordingDate, date);
        }
        touched = true;
    }
    if let Some(isrc) = clean_text(&payload.isrc) {
        tag.insert_text(ItemKey::Isrc, isrc);
        touched = true;
    }

    let mut cover_embedded = false;
    if let Some(cover_path_str) = clean_text(&payload.cover_path) {
        let cover_file = Path::new(&cover_path_str);
        if cover_file.is_file() {
            let bytes = fs::read(cover_file)
                .map_err(|e| format!("failed to read cover art {}: {e}", cover_file.display()))?;
            if !bytes.is_empty() {
                if let Some(mime) = detect_image_mime(&bytes) {
                    tag.remove_picture_type(PictureType::CoverFront);
                    let picture = Picture::unchecked(bytes)
                        .pic_type(PictureType::CoverFront)
                        .mime_type(mime)
                        .build();
                    tag.push_picture(picture);
                    cover_embedded = true;
                    touched = true;
                }
            }
        }
    }

    if !touched {
        return Ok(AudioTagWriteResult {
            written: false,
            tag_type: format!("{primary_type:?}"),
            cover_embedded: false,
            reason: "no metadata fields supplied".into(),
        });
    }

    tagged_file
        .save_to_path(file_path, WriteOptions::default())
        .map_err(|e| format!("failed to save audio tags: {e}"))?;

    Ok(AudioTagWriteResult {
        written: true,
        tag_type: format!("{primary_type:?}"),
        cover_embedded,
        reason: String::new(),
    })
}

fn is_tag_writable(file_type: FileType) -> bool {
    matches!(
        file_type,
        FileType::Flac
            | FileType::Mp4
            | FileType::Mpeg
            | FileType::Opus
            | FileType::Vorbis
            | FileType::Wav
            | FileType::Aiff
            | FileType::Aac
            | FileType::WavPack
            | FileType::Ape
            | FileType::Speex
    )
}

fn clean_text(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        None
    } else {
        Some(trimmed.to_string())
    }
}

fn parse_leading_year(raw: &str) -> Option<u32> {
    let digits: String = raw.trim().chars().take_while(|c| c.is_ascii_digit()).collect();
    if digits.len() >= 4 {
        digits[..4].parse::<u32>().ok().filter(|&y| (1000..=2999).contains(&y))
    } else {
        None
    }
}

fn detect_image_mime(bytes: &[u8]) -> Option<MimeType> {
    if bytes.len() >= 3 && bytes[0] == 0xFF && bytes[1] == 0xD8 && bytes[2] == 0xFF {
        return Some(MimeType::Jpeg);
    }
    if bytes.len() >= 8 && &bytes[..8] == b"\x89PNG\r\n\x1a\n" {
        return Some(MimeType::Png);
    }
    if bytes.len() >= 6 && (&bytes[..6] == b"GIF87a" || &bytes[..6] == b"GIF89a") {
        return Some(MimeType::Gif);
    }
    if bytes.len() >= 12 && &bytes[..4] == b"RIFF" && &bytes[8..12] == b"WEBP" {
        return Some(MimeType::Unknown("image/webp".into()));
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;
    use lofty::file::TaggedFileExt;
    use lofty::tag::Accessor;
    use tempfile::TempDir;

    /// Minimal valid FLAC file: `fLaC` marker + last metadata block (STREAMINFO, 34 bytes).
    fn minimal_flac_bytes() -> Vec<u8> {
        let mut out = Vec::with_capacity(42);
        out.extend_from_slice(b"fLaC");
        out.push(0x80); // last-metadata-block = 1, block type = 0 (STREAMINFO)
        out.extend_from_slice(&[0x00, 0x00, 34]); // length = 34
        // min block size (4096), max block size (4096)
        out.extend_from_slice(&4096u16.to_be_bytes());
        out.extend_from_slice(&4096u16.to_be_bytes());
        out.extend_from_slice(&[0u8; 6]); // min/max frame size
        // 20-bit sample rate = 44100 (0x0AC44), 3-bit channels-1 = 1, 5-bit bps-1 = 15, 36-bit samples = 0
        out.extend_from_slice(&[0x0A, 0xC4, 0x42, 0xF0, 0x00, 0x00, 0x00, 0x00]);
        out.extend_from_slice(&[0u8; 16]); // MD5
        out
    }

    /// Minimal valid 2-frame MPEG1 Layer3 MP3 file (834 bytes @ 128kbps 44.1kHz).
    fn minimal_mp3_bytes() -> Vec<u8> {
        let mut out = vec![0u8; 834];
        for offset in [0usize, 417] {
            out[offset] = 0xFF;
            out[offset + 1] = 0xFB;
            out[offset + 2] = 0x90;
            out[offset + 3] = 0x00;
        }
        out
    }

    /// Minimal valid uncompressed PCM WAV header + 4 silent bytes.
    fn minimal_wav_bytes() -> Vec<u8> {
        let mut out = Vec::with_capacity(48);
        out.extend_from_slice(b"RIFF");
        out.extend_from_slice(&40u32.to_le_bytes());
        out.extend_from_slice(b"WAVE");
        out.extend_from_slice(b"fmt ");
        out.extend_from_slice(&16u32.to_le_bytes());
        out.extend_from_slice(&1u16.to_le_bytes()); // PCM
        out.extend_from_slice(&2u16.to_le_bytes()); // stereo
        out.extend_from_slice(&44100u32.to_le_bytes());
        out.extend_from_slice(&176400u32.to_le_bytes());
        out.extend_from_slice(&4u16.to_le_bytes());
        out.extend_from_slice(&16u16.to_le_bytes());
        out.extend_from_slice(b"data");
        out.extend_from_slice(&4u32.to_le_bytes());
        out.extend_from_slice(&[0u8; 4]);
        out
    }

    fn minimal_png_bytes() -> Vec<u8> {
        vec![
            0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4,
            0x89, 0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E,
            0x44, 0xAE, 0x42, 0x60, 0x82,
        ]
    }

    #[test]
    fn writes_and_reads_back_flac_tags_and_cover() {
        let dir = TempDir::new().unwrap();
        let audio = dir.path().join("track.flac");
        let cover = dir.path().join("cover.png");
        fs::write(&audio, minimal_flac_bytes()).unwrap();
        fs::write(&cover, minimal_png_bytes()).unwrap();

        let payload = AudioTagPayload {
            title: "BIRDS OF A FEATHER".into(),
            artist: "Billie Eilish".into(),
            album: "HIT ME HARD AND SOFT".into(),
            album_artist: "Billie Eilish".into(),
            track_number: 4,
            disc_number: 1,
            release_date: "2024-05-17".into(),
            isrc: "USUM72401994".into(),
            cover_path: cover.to_string_lossy().into_owned(),
        };

        let result = write_audio_tags(&audio, &payload).unwrap();
        assert!(result.written);
        assert!(result.cover_embedded);

        let tagged = lofty::read_from_path(&audio).unwrap();
        let tag = tagged.primary_tag().unwrap();
        assert_eq!(tag.title().as_deref(), Some("BIRDS OF A FEATHER"));
        assert_eq!(tag.artist().as_deref(), Some("Billie Eilish"));
        assert_eq!(tag.album().as_deref(), Some("HIT ME HARD AND SOFT"));
        assert_eq!(tag.get_string(ItemKey::AlbumArtist), Some("Billie Eilish"));
        assert_eq!(tag.track(), Some(4));
        assert_eq!(tag.disk(), Some(1));
        assert_eq!(tag.get_string(ItemKey::Year), Some("2024"));
        assert_eq!(tag.get_string(ItemKey::RecordingDate), Some("2024-05-17"));
        assert_eq!(tag.get_string(ItemKey::Isrc), Some("USUM72401994"));
        let pic = tag.get_picture_type(PictureType::CoverFront).unwrap();
        assert_eq!(pic.mime_type(), Some(&MimeType::Png));
        assert!(!pic.data().is_empty());
    }

    #[test]
    fn writes_id3v2_tags_and_cover_to_mp3() {
        let dir = TempDir::new().unwrap();
        let audio = dir.path().join("track.mp3");
        let cover = dir.path().join("cover.jpg");
        fs::write(&audio, minimal_mp3_bytes()).unwrap();
        fs::write(&cover, [0xFFu8, 0xD8, 0xFF, 0xE0, 0x00, 0x10]).unwrap();

        let payload = AudioTagPayload {
            title: "All I Know".into(),
            artist: "The Weeknd, Future".into(),
            album: "Starboy".into(),
            album_artist: "The Weeknd".into(),
            track_number: 14,
            disc_number: 1,
            release_date: "2016-11-25".into(),
            isrc: "".into(),
            cover_path: cover.to_string_lossy().into_owned(),
        };

        let result = write_audio_tags(&audio, &payload).unwrap();
        assert!(result.written);
        assert!(result.cover_embedded);

        let tagged = lofty::read_from_path(&audio).unwrap();
        let tag = tagged.primary_tag().unwrap();
        assert_eq!(tag.title().as_deref(), Some("All I Know"));
        assert_eq!(tag.artist().as_deref(), Some("The Weeknd, Future"));
        assert_eq!(tag.album().as_deref(), Some("Starboy"));
        assert_eq!(tag.track(), Some(14));
        assert!(tag.get_picture_type(PictureType::CoverFront).is_some());
    }

    #[test]
    fn writes_wav_tags_without_failing() {
        let dir = TempDir::new().unwrap();
        let audio = dir.path().join("track.wav");
        fs::write(&audio, minimal_wav_bytes()).unwrap();

        let payload = AudioTagPayload {
            title: "Komang".into(),
            artist: "Raim Laode".into(),
            album: "Komang".into(),
            ..Default::default()
        };

        let result = write_audio_tags(&audio, &payload).unwrap();
        assert!(result.written);

        let tagged = lofty::read_from_path(&audio).unwrap();
        let tag = tagged.primary_tag().unwrap();
        assert_eq!(tag.title().as_deref(), Some("Komang"));
        assert_eq!(tag.artist().as_deref(), Some("Raim Laode"));
        assert_eq!(tag.album().as_deref(), Some("Komang"));
    }
}
