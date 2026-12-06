//! Audio container metadata & cover art writer powered by `lofty`.

use lofty::config::WriteOptions;
use lofty::file::{AudioFile, FileType, TaggedFileExt};
use lofty::picture::{MimeType, Picture, PictureType};
use lofty::probe::Probe;
use lofty::tag::{Accessor, ItemKey, Tag};
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::Path;
use std::time::UNIX_EPOCH;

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
    pub total_tracks: u32,
    #[serde(default)]
    pub disc_number: u32,
    #[serde(default)]
    pub total_discs: u32,
    #[serde(default)]
    pub release_date: String,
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
    pub isrc: String,
    #[serde(default)]
    pub upc: String,
    #[serde(default)]
    pub external_url: String,
    #[serde(default)]
    pub provider_id: String,
    #[serde(default)]
    pub lyrics: String,
    #[serde(default)]
    pub cover_path: String,
}

#[derive(Debug, Clone, Serialize, Default)]
pub struct AudioTagReadResult {
    pub title: String,
    pub artist: String,
    pub album: String,
    pub album_artist: String,
    pub track_number: u32,
    pub total_tracks: u32,
    pub disc_number: u32,
    pub total_discs: u32,
    pub release_date: String,
    pub genre: String,
    pub composer: String,
    pub comment: String,
    pub album_type: String,
    pub label: String,
    pub copyright: String,
    pub isrc: String,
    pub upc: String,
    pub external_url: String,
    pub provider_id: String,
    pub lyrics: String,
    pub file_type: String,
    pub tag_type: String,
    pub file_size_bytes: u64,
    pub modified_ms: u64,
    pub duration_ms: u64,
    pub bitrate_kbps: u32,
    pub sample_rate_hz: u32,
    pub bit_depth: u32,
    pub channels: u32,
    pub has_cover: bool,
    pub cover_mime: String,
    pub cover_width: u32,
    pub cover_height: u32,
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
    if payload.total_tracks > 0 {
        tag.set_track_total(payload.total_tracks);
        touched = true;
    }
    if payload.disc_number > 0 {
        tag.set_disk(payload.disc_number);
        touched = true;
    }
    if payload.total_discs > 0 {
        tag.set_disk_total(payload.total_discs);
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
    if let Some(genre) = clean_text(&payload.genre) {
        tag.set_genre(genre);
        touched = true;
    }
    if let Some(composer) = clean_text(&payload.composer) {
        tag.insert_text(ItemKey::Composer, composer);
        touched = true;
    }
    if let Some(comment) = clean_text(&payload.comment) {
        tag.set_comment(comment);
        touched = true;
    }
    if let Some(album_type) = clean_text(&payload.album_type) {
        tag.insert_text(ItemKey::MusicBrainzReleaseType, album_type);
        touched = true;
    }
    if let Some(label) = clean_text(&payload.label) {
        tag.insert_text(ItemKey::Label, label.clone());
        tag.insert_text(ItemKey::Publisher, label);
        touched = true;
    }
    if let Some(copyright) = clean_text(&payload.copyright) {
        tag.insert_text(ItemKey::CopyrightMessage, copyright);
        touched = true;
    }
    if let Some(isrc) = clean_text(&payload.isrc) {
        tag.insert_text(ItemKey::Isrc, isrc);
        touched = true;
    }
    if let Some(upc) = clean_text(&payload.upc) {
        tag.insert_text(ItemKey::Barcode, upc);
        touched = true;
    }
    if let Some(ext_url) = clean_text(&payload.external_url) {
        if !tag.insert_text(ItemKey::AudioFileUrl, ext_url.clone()) {
            tag.insert_text(ItemKey::Description, ext_url);
        }
        touched = true;
    }
    if let Some(provider) = clean_text(&payload.provider_id) {
        if !tag.insert_text(ItemKey::AudioSourceUrl, provider.clone()) {
            tag.insert_text(ItemKey::EncodedBy, provider);
        }
        touched = true;
    }
    if let Some(lyrics) = clean_text(&payload.lyrics) {
        if !tag.insert_text(ItemKey::Lyrics, lyrics.clone()) {
            tag.insert_text(ItemKey::UnsyncLyrics, lyrics);
        }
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

/// Read rich metadata tags, audio stream properties, and cover art dimensions from a local audio file.
pub fn read_audio_tags(file_path: &Path) -> Result<AudioTagReadResult, String> {
    if !file_path.is_file() {
        return Err(format!("audio file does not exist: {}", file_path.display()));
    }
    let meta = fs::metadata(file_path)
        .map_err(|e| format!("failed to inspect file {}: {e}", file_path.display()))?;
    let file_size_bytes = meta.len();
    let modified_ms = meta
        .modified()
        .ok()
        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0);

    let probe = Probe::open(file_path)
        .map_err(|e| format!("failed to open audio file {}: {e}", file_path.display()))?
        .guess_file_type()
        .map_err(|e| format!("failed to detect audio container: {e}"))?;

    let file_type = probe
        .file_type()
        .map(|t| format!("{t:?}").to_ascii_uppercase())
        .unwrap_or_default();

    let tagged_file = probe
        .read()
        .map_err(|e| format!("failed to read audio tags: {e}"))?;

    let props = tagged_file.properties();
    let duration_ms = props.duration().as_millis() as u64;
    let bitrate_kbps = props.audio_bitrate().or_else(|| props.overall_bitrate()).unwrap_or(0);
    let sample_rate_hz = props.sample_rate().unwrap_or(0);
    let bit_depth = props.bit_depth().map(u32::from).unwrap_or(0);
    let channels = props.channels().map(u32::from).unwrap_or(0);

    let mut out = AudioTagReadResult {
        file_type,
        file_size_bytes,
        modified_ms,
        duration_ms,
        bitrate_kbps,
        sample_rate_hz,
        bit_depth,
        channels,
        ..Default::default()
    };

    let tag_opt = tagged_file.primary_tag().or_else(|| tagged_file.first_tag());
    if let Some(tag) = tag_opt {
        out.tag_type = format!("{:?}", tag.tag_type());
        out.title = tag.title().map(|s| s.to_string()).unwrap_or_default();
        out.artist = tag.artist().map(|s| s.to_string()).unwrap_or_default();
        out.album = tag.album().map(|s| s.to_string()).unwrap_or_default();
        out.album_artist = tag.get_string(ItemKey::AlbumArtist).unwrap_or_default().to_string();
        out.track_number = tag.track().unwrap_or(0);
        out.total_tracks = tag.track_total().unwrap_or(0);
        out.disc_number = tag.disk().unwrap_or(0);
        out.total_discs = tag.disk_total().unwrap_or(0);
        out.release_date = first_tag_text(tag, &[ItemKey::RecordingDate, ItemKey::OriginalReleaseDate, ItemKey::Year]);
        out.genre = tag.genre().map(|s| s.to_string()).unwrap_or_default();
        out.composer = tag.get_string(ItemKey::Composer).unwrap_or_default().to_string();
        out.comment = tag.comment().map(|s| s.to_string()).unwrap_or_default();
        out.album_type = first_tag_text(tag, &[ItemKey::MusicBrainzReleaseType]);
        out.label = first_tag_text(tag, &[ItemKey::Label, ItemKey::Publisher]);
        out.copyright = tag.get_string(ItemKey::CopyrightMessage).unwrap_or_default().to_string();
        out.isrc = tag.get_string(ItemKey::Isrc).unwrap_or_default().to_string();
        out.upc = first_tag_text(tag, &[ItemKey::Barcode, ItemKey::CatalogNumber]);
        out.external_url = first_tag_text(tag, &[ItemKey::AudioFileUrl, ItemKey::Description]);
        out.provider_id = first_tag_text(tag, &[ItemKey::AudioSourceUrl, ItemKey::EncodedBy]);
        out.lyrics = first_tag_text(tag, &[ItemKey::Lyrics, ItemKey::UnsyncLyrics]);

        if let Some(pic) = tag.get_picture_type(PictureType::CoverFront).or_else(|| tag.pictures().first()) {
            out.has_cover = true;
            out.cover_mime = pic.mime_type().map(|m| m.as_str().to_string()).unwrap_or_default();
            if let Some((w, h)) = parse_image_dimensions(pic.data()) {
                out.cover_width = w;
                out.cover_height = h;
            }
        }
    }

    Ok(out)
}

fn first_tag_text(tag: &Tag, keys: &[ItemKey]) -> String {
    for key in keys {
        if let Some(val) = tag.get_string(key.clone()) {
            let trimmed = val.trim();
            if !trimmed.is_empty() {
                return trimmed.to_string();
            }
        }
    }
    String::new()
}

fn parse_image_dimensions(bytes: &[u8]) -> Option<(u32, u32)> {
    // PNG IHDR
    if bytes.len() >= 24 && &bytes[..8] == b"\x89PNG\r\n\x1a\n" {
        let w = u32::from_be_bytes([bytes[16], bytes[17], bytes[18], bytes[19]]);
        let h = u32::from_be_bytes([bytes[20], bytes[21], bytes[22], bytes[23]]);
        if w > 0 && h > 0 {
            return Some((w, h));
        }
    }
    // GIF87a / GIF89a
    if bytes.len() >= 10 && (&bytes[..6] == b"GIF87a" || &bytes[..6] == b"GIF89a") {
        let w = u16::from_le_bytes([bytes[6], bytes[7]]) as u32;
        let h = u16::from_le_bytes([bytes[8], bytes[9]]) as u32;
        if w > 0 && h > 0 {
            return Some((w, h));
        }
    }
    // JPEG SOF0..SOF3, SOF5..SOF7, SOF9..SOF11, SOF13..SOF15
    if bytes.len() >= 4 && bytes[0] == 0xFF && bytes[1] == 0xD8 {
        let mut i = 2usize;
        while i + 4 < bytes.len() {
            if bytes[i] != 0xFF {
                i += 1;
                continue;
            }
            while i < bytes.len() && bytes[i] == 0xFF {
                i += 1;
            }
            if i >= bytes.len() {
                break;
            }
            let marker = bytes[i];
            i += 1;
            if marker == 0xD8 || marker == 0xD9 || marker == 0x00 || (0xD0..=0xD7).contains(&marker) {
                continue;
            }
            if i + 2 > bytes.len() {
                break;
            }
            let seg_len = u16::from_be_bytes([bytes[i], bytes[i + 1]]) as usize;
            if seg_len < 2 || i + seg_len > bytes.len() {
                break;
            }
            let is_sof = matches!(
                marker,
                0xC0 | 0xC1 | 0xC2 | 0xC3 | 0xC5 | 0xC6 | 0xC7 | 0xC9 | 0xCA | 0xCB | 0xCD | 0xCE | 0xCF
            );
            if is_sof && seg_len >= 7 {
                let h = u16::from_be_bytes([bytes[i + 3], bytes[i + 4]]) as u32;
                let w = u16::from_be_bytes([bytes[i + 5], bytes[i + 6]]) as u32;
                if w > 0 && h > 0 {
                    return Some((w, h));
                }
                break;
            }
            i += seg_len;
        }
    }
    // WebP VP8X / VP8L / VP8
    if bytes.len() >= 30 && &bytes[..4] == b"RIFF" && &bytes[8..12] == b"WEBP" {
        if &bytes[12..16] == b"VP8X" && bytes.len() >= 30 {
            let w = 1 + (u32::from(bytes[24]) | (u32::from(bytes[25]) << 8) | (u32::from(bytes[26]) << 16));
            let h = 1 + (u32::from(bytes[27]) | (u32::from(bytes[28]) << 8) | (u32::from(bytes[29]) << 16));
            return Some((w, h));
        }
        if &bytes[12..16] == b"VP8L" && bytes.len() >= 25 {
            let b = u32::from_le_bytes([bytes[21], bytes[22], bytes[23], bytes[24]]);
            let w = 1 + (b & 0x3FFF);
            let h = 1 + ((b >> 14) & 0x3FFF);
            return Some((w, h));
        }
    }
    None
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
            total_tracks: 10,
            total_discs: 1,
            genre: "Pop".into(),
            composer: "Billie Eilish O'Connell, Finneas O'Connell".into(),
            comment: "https://open.qobuz.com/album/demo".into(),
            album_type: "album".into(),
            label: "Darkroom / Interscope Records".into(),
            copyright: "2024 Darkroom/Interscope Records".into(),
            isrc: "USUM72401994".into(),
            upc: "00602465223682".into(),
            external_url: "https://open.qobuz.com/track/123".into(),
            provider_id: "qobuz-web".into(),
            lyrics: "Birds of a feather".into(),
            cover_path: cover.to_string_lossy().into_owned(),
        };

        let result = write_audio_tags(&audio, &payload).unwrap();
        assert!(result.written);
        assert!(result.cover_embedded);

        let read_back = read_audio_tags(&audio).unwrap();
        assert_eq!(read_back.title, "BIRDS OF A FEATHER");
        assert_eq!(read_back.artist, "Billie Eilish");
        assert_eq!(read_back.album, "HIT ME HARD AND SOFT");
        assert_eq!(read_back.album_artist, "Billie Eilish");
        assert_eq!(read_back.track_number, 4);
        assert_eq!(read_back.total_tracks, 10);
        assert_eq!(read_back.disc_number, 1);
        assert_eq!(read_back.total_discs, 1);
        assert_eq!(read_back.release_date, "2024-05-17");
        assert_eq!(read_back.genre, "Pop");
        assert_eq!(read_back.composer, "Billie Eilish O'Connell, Finneas O'Connell");
        assert_eq!(read_back.comment, "https://open.qobuz.com/album/demo");
        assert_eq!(read_back.album_type, "album");
        assert_eq!(read_back.label, "Darkroom / Interscope Records");
        assert_eq!(read_back.copyright, "2024 Darkroom/Interscope Records");
        assert_eq!(read_back.isrc, "USUM72401994");
        assert_eq!(read_back.upc, "00602465223682");
        assert_eq!(read_back.external_url, "https://open.qobuz.com/track/123");
        assert_eq!(read_back.provider_id, "qobuz-web");
        assert_eq!(read_back.lyrics, "Birds of a feather");
        assert_eq!(read_back.file_type, "FLAC");
        assert!(read_back.has_cover);
        assert_eq!(read_back.cover_width, 1);
        assert_eq!(read_back.cover_height, 1);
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
            cover_path: cover.to_string_lossy().into_owned(),
            ..Default::default()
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
