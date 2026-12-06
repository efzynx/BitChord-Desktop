package com.music.bitchord.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.Song
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopSongDetailDialog(
    song: Song,
    activeFormat: DesktopStreamFormat? = null,
    activeSourceId: String? = null,
    activeLyricsSource: String? = null,
    activeLyricsText: String? = null,
    onPlay: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onInspectSpectrum: ((Song) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var detail by remember(song.videoId, song.localPath) {
        mutableStateOf(
            DesktopSongDetail(
                song = song,
                title = song.title,
                artist = song.artist,
                album = song.albumName,
                coverUrl = song.thumbnailUrl,
                localFilePath = song.localPath,
                trackNumber = song.trackNumber,
                durationText = song.durationText,
                audioQualityLabel = song.sourceQuality,
                isOffline = song.localUri != null && song.localPath != null,
            ),
        )
    }
    var loading by remember(song.videoId, song.localPath) { mutableStateOf(true) }

    LaunchedEffect(song.videoId, song.localPath) {
        loading = true
        detail = DesktopSongDetailRepository.load(
            song = song,
            activeFormat = activeFormat,
            activeSourceId = activeSourceId,
            activeLyricsSource = activeLyricsSource,
            activeLyricsText = activeLyricsText,
        )
        loading = false
    }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 560, popup = true) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 660.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header card: artwork, title, artist, album, spec line, and quick actions
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    DesktopArtwork(
                        url = detail.coverUrl,
                        modifier = Modifier.size(124.dp).clip(RoundedCornerShape(16.dp)),
                        px = 512,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = detail.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = DesktopInk,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (detail.artist.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = detail.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = DesktopSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    detail.album?.let { albumName ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = albumName,
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val summaryLine = listOfNotNull(
                        detail.audioQualityLabel,
                        detail.durationText,
                        detail.serviceLabel,
                    ).joinToString(" · ")
                    if (summaryLine.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = summaryLine,
                            style = MaterialTheme.typography.labelMedium,
                            color = DesktopSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DesktopGlassPillButton(
                            text = DesktopStrings["play", "Play"],
                            icon = Icons.Rounded.PlayArrow,
                            accent = true,
                            onClick = {
                                onPlay(detail.song)
                                onDismiss()
                            },
                        )
                        DesktopGlassPillButton(
                            text = DesktopStrings["add_to_playlist", "Add to playlist"],
                            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            onClick = { onAddToPlaylist(detail.song) },
                        )
                        if (detail.localFilePath != null && onInspectSpectrum != null) {
                            DesktopGlassPillButton(
                                text = DesktopStrings["d_spectrum_menu_inspect", "Inspect audio spectrum"],
                                icon = Icons.Rounded.GraphicEq,
                                onClick = {
                                    onInspectSpectrum(detail.song)
                                    onDismiss()
                                },
                            )
                        }
                    }
                    if (loading) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 1.8.dp,
                                color = DesktopAccent,
                            )
                            Text(
                                text = DesktopStrings["d_meta_loading", "Loading full metadata…"],
                                style = MaterialTheme.typography.labelSmall,
                                color = DesktopSecondary,
                            )
                        }
                    }
                }

                // 1. Metadata section
                val metadataRows = buildList<DetailRowData> {
                    add(DetailRowData(DesktopStrings["d_meta_title", "Song title"], detail.title))
                    if (detail.artist.isNotBlank()) {
                        add(DetailRowData(DesktopStrings["d_meta_artist", "Artist"], detail.artist))
                    }
                    detail.album?.let { add(DetailRowData(DesktopStrings["d_meta_album", "Album"], it)) }
                    detail.albumArtist?.takeIf { !it.equals(detail.artist, ignoreCase = true) }?.let {
                        add(DetailRowData(DesktopStrings["d_meta_album_artist", "Album artist"], it))
                    }
                    detail.trackNumber?.let {
                        add(DetailRowData(DesktopStrings["d_meta_track_number", "Track number"], it.toString()))
                    }
                    detail.totalTracks?.let {
                        add(DetailRowData(DesktopStrings["d_meta_total_tracks", "Total tracks"], it.toString()))
                    }
                    detail.discNumber?.takeIf { it > 1 || (detail.totalDiscs ?: 0) > 1 }?.let {
                        add(DetailRowData(DesktopStrings["d_meta_disc_number", "Disc number"], it.toString()))
                    }
                    detail.totalDiscs?.takeIf { it > 1 }?.let {
                        add(DetailRowData(DesktopStrings["d_meta_total_discs", "Total discs"], it.toString()))
                    }
                    detail.releaseDate?.let {
                        add(DetailRowData(DesktopStrings["d_meta_release_date", "Release date"], it))
                    }
                    detail.genre?.let {
                        add(DetailRowData(DesktopStrings["d_meta_genre", "Genre"], it))
                    }
                    detail.composer?.let {
                        add(DetailRowData(DesktopStrings["d_meta_composer", "Composer"], it))
                    }
                    detail.credits.forEach { credit ->
                        add(DetailRowData(credit.role, credit.text))
                    }
                    detail.views?.let {
                        add(DetailRowData(DesktopStrings["d_meta_views", "Views"], it))
                    }
                    detail.likes?.let {
                        add(DetailRowData(DesktopStrings["d_meta_likes", "Likes"], it))
                    }
                    detail.commentsCount?.let {
                        add(DetailRowData(DesktopStrings["d_meta_comments_count", "Comments"], it))
                    }
                    detail.comment?.let {
                        add(DetailRowData(DesktopStrings["d_meta_comment", "Comment"], it, copyable = true))
                    }
                }
                if (metadataRows.isNotEmpty()) {
                    DetailSectionCard(
                        title = DesktopStrings["d_metadata_section", "Metadata"],
                        rows = metadataRows,
                    )
                }

                // 2. Release & Identifiers section (with optional EAN-13/UPC-A visual barcode)
                val releaseRows = buildList<DetailRowData> {
                    detail.releaseType?.let { type ->
                        val pretty = type.replaceFirstChar { it.uppercase(Locale.ROOT) }
                        add(DetailRowData(DesktopStrings["d_meta_release_type", "Release type"], pretty))
                    }
                    detail.label?.let {
                        add(DetailRowData(DesktopStrings["d_meta_label", "Label"], it))
                    }
                    detail.copyright?.let {
                        add(DetailRowData(DesktopStrings["d_meta_copyright", "Copyright"], it))
                    }
                    detail.isrc?.let {
                        add(DetailRowData("ISRC", it, copyable = true, monospace = true))
                    }
                    detail.providerTrackId?.let {
                        add(
                            DetailRowData(
                                detail.providerIdLabel ?: DesktopStrings["d_track_id", "Track ID"],
                                it,
                                copyable = true,
                                monospace = true,
                            ),
                        )
                    }
                    detail.externalUrl?.takeIf { it != detail.comment }?.let { url ->
                        add(
                            DetailRowData(
                                DesktopStrings["d_meta_external_url", "Link"],
                                url,
                                copyable = true,
                                openUrl = url,
                            ),
                        )
                    }
                }
                if (releaseRows.isNotEmpty() || detail.upc != null) {
                    DetailSectionCard(
                        title = DesktopStrings["d_release_section", "Release"],
                        rows = releaseRows,
                    ) {
                        detail.upc?.let { upcCode ->
                            if (releaseRows.isNotEmpty()) DesktopGroupedDivider()
                            DetailBarcodeBlock(upc = upcCode)
                        }
                    }
                }

                // 3. Audio section
                val audioRows = buildList<DetailRowData> {
                    detail.durationText?.let {
                        add(DetailRowData(DesktopStrings["d_meta_duration", "Duration"], it))
                    }
                    detail.audioQualityLabel?.let {
                        add(DetailRowData(DesktopStrings["d_meta_audio_quality", "Audio quality"], it))
                    }
                    detail.sampleRateHz?.takeIf { it > 0 }?.let { hz ->
                        add(DetailRowData(DesktopStrings["d_meta_sample_rate", "Sample rate"], "$hz Hz"))
                    }
                    detail.bitDepth?.takeIf { it > 0 }?.let { bits ->
                        add(DetailRowData(DesktopStrings["d_meta_bit_depth", "Bit depth"], "$bits-bit"))
                    }
                    detail.channels?.takeIf { it > 0 }?.let { ch ->
                        add(DetailRowData(DesktopStrings["d_meta_channels", "Channels"], if (ch == 2) "2 (Stereo)" else ch.toString()))
                    }
                }
                if (audioRows.isNotEmpty()) {
                    DetailSectionCard(
                        title = DesktopStrings["d_audio_section", "Audio"],
                        rows = audioRows,
                    )
                }

                // 4. File Info section
                val hasFileBadges = detail.container != null || detail.fileSizeBytes != null ||
                    detail.bitrateKbps != null || detail.audioQualityLabel != null
                val fileInfoRows = buildList<DetailRowData> {
                    if (detail.coverWidth != null && detail.coverHeight != null) {
                        add(
                            DetailRowData(
                                DesktopStrings["d_meta_cover_resolution", "Cover resolution"],
                                "${detail.coverWidth} × ${detail.coverHeight} px",
                            ),
                        )
                    }
                    detail.serviceLabel?.let {
                        add(DetailRowData(DesktopStrings["d_meta_service", "Service"], it))
                    }
                    detail.downloadedOrModifiedAtMs?.let { ts ->
                        val formatted = runCatching {
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                .format(Date(ts))
                        }.getOrNull()
                        if (!formatted.isNullOrBlank()) {
                            add(DetailRowData(DesktopStrings["d_meta_downloaded_at", "Downloaded / modified"], formatted))
                        }
                    }
                }
                if (hasFileBadges || fileInfoRows.isNotEmpty() || detail.localFilePath != null) {
                    DetailSectionCard(
                        title = DesktopStrings["d_file_info_section", "File info"],
                        rows = fileInfoRows,
                        headerExtra = if (hasFileBadges) {
                            {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = if (fileInfoRows.isNotEmpty() || detail.localFilePath != null) 8.dp else 0.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    detail.container?.let { DetailSpecChip(it, accent = true) }
                                    detail.fileSizeBytes?.let { DetailSpecChip(formatByteSize(it)) }
                                    detail.audioQualityLabel?.let { DetailSpecChip(it) }
                                    detail.bitrateKbps?.let { DetailSpecChip("${it}kbps") }
                                }
                            }
                        } else {
                            null
                        },
                    ) {
                        detail.localFilePath?.let { filePath ->
                            if (fileInfoRows.isNotEmpty()) DesktopGroupedDivider()
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = DesktopStrings["d_meta_file_path", "File path"],
                                    style = MaterialTheme.typography.labelMedium,
                                    color = DesktopSecondary,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = filePath,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = DesktopInk,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DetailCopyButton(value = filePath)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    DesktopGlassPillButton(
                                        text = DesktopStrings["d_meta_open_folder", "Open folder"],
                                        icon = Icons.Rounded.FolderOpen,
                                        onClick = { openContainingFolder(filePath) },
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Lyrics section
                detail.lyricsText?.let { text ->
                    DetailSectionCard(
                        title = DesktopStrings["lyrics", "Lyrics"],
                        titleTrailing = { DetailCopyButton(value = text) },
                        rows = emptyList(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            detail.lyricsSource?.let { src ->
                                Text(
                                    text = DesktopStrings.format("d_meta_lyrics_source", src, fallback = "Source: %1\$s"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = DesktopSecondary,
                                )
                            }
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                color = DesktopInk.copy(alpha = 0.92f),
                            )
                        }
                    }
                }
            }

            DesktopCardRule()
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                DesktopGlassPillButton(
                    text = DesktopStrings["done", "Done"],
                    accent = true,
                    onClick = onDismiss,
                )
            }
        }
    }
}

private data class DetailRowData(
    val label: String,
    val value: String,
    val copyable: Boolean = false,
    val monospace: Boolean = false,
    val openUrl: String? = null,
)

@Composable
private fun DetailSectionCard(
    title: String,
    rows: List<DetailRowData>,
    titleTrailing: (@Composable () -> Unit)? = null,
    headerExtra: (@Composable () -> Unit)? = null,
    extraContent: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .desktopCardInset(RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = DesktopInk,
            )
            titleTrailing?.invoke()
        }
        Spacer(Modifier.height(8.dp))
        headerExtra?.invoke()
        rows.forEachIndexed { index, row ->
            if (index > 0) DesktopGroupedDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = row.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                    modifier = Modifier.weight(0.40f),
                )
                Row(
                    modifier = Modifier.weight(0.60f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = row.value,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = if (row.monospace) FontFamily.Monospace else FontFamily.Default,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = DesktopInk,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                    if (row.copyable) {
                        Spacer(Modifier.width(6.dp))
                        DetailCopyButton(value = row.value)
                    }
                    row.openUrl?.let { link ->
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = DesktopSecondary,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { DesktopExternalLinks.open(link) }
                                .padding(4.dp),
                        )
                    }
                }
            }
        }
        extraContent?.invoke()
    }
}

@Composable
private fun DetailSpecChip(label: String, accent: Boolean = false) {
    val bg = if (accent) DesktopAccent.copy(alpha = 0.22f) else DesktopInk.copy(alpha = if (DesktopIsDark) 0.10f else 0.08f)
    val border = if (accent) DesktopAccent.copy(alpha = 0.45f) else DesktopInk.copy(alpha = 0.14f)
    val ink = if (accent) DesktopAccent else DesktopInk
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = ink,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(0.75.dp, border, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun DetailBarcodeBlock(upc: String) {
    val modules = remember(upc) { DesktopSongDetailRepository.encodeEan13Modules(upc) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = null,
                    tint = DesktopSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = DesktopStrings["d_meta_upc", "UPC / Barcode"],
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = if (upc.trim().length == 13) "EAN-13" else if (upc.trim().length == 12) "UPC-A" else upc,
                    style = MaterialTheme.typography.labelSmall,
                    color = DesktopSecondary,
                )
                DetailCopyButton(value = upc)
            }
        }
        if (modules != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    val moduleWidth = size.width / modules.size.toFloat()
                    modules.forEachIndexed { idx, isBar ->
                        if (isBar) {
                            val isGuard = idx < 3 || idx in 45..49 || idx >= 92
                            drawRect(
                                color = Color.Black,
                                topLeft = Offset(idx * moduleWidth, 0f),
                                size = Size(moduleWidth + 0.35f, if (isGuard) size.height else size.height * 0.90f),
                            )
                        }
                    }
                }
                Text(
                    text = upc.trim(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp,
                    ),
                    color = Color.Black,
                )
            }
        } else {
            Text(
                text = upc,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = DesktopInk,
            )
        }
    }
}

@Composable
private fun DetailCopyButton(value: String) {
    Icon(
        imageVector = Icons.Rounded.ContentCopy,
        contentDescription = DesktopStrings["d_copied", "Copied"],
        tint = DesktopSecondary,
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .clickable {
                DesktopExternalLinks.copy(value).onSuccess {
                    DesktopPlayerHost.messages.value = DesktopStrings["d_copied", "Copied"]
                }
            }
            .padding(4.dp),
    )
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    return when {
        bytes >= 1_073_741_824L -> String.format(Locale.ROOT, "%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format(Locale.ROOT, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1_024L -> String.format(Locale.ROOT, "%.0f KB", bytes / 1_024.0)
        else -> "$bytes B"
    }
}

private fun openContainingFolder(filePath: String) {
    runCatching {
        val parent = File(filePath).parentFile ?: return
        if (java.awt.Desktop.isDesktopSupported()) {
            val desktop = java.awt.Desktop.getDesktop()
            if (desktop.isSupported(java.awt.Desktop.Action.OPEN)) {
                desktop.open(parent)
                return
            }
        }
        if (DesktopPlatform.isLinux) {
            ProcessBuilder("xdg-open", parent.absolutePath).start()
        }
    }
}
