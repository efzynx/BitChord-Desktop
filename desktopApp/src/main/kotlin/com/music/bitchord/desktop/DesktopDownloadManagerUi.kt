package com.music.bitchord.desktop

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What the download queue is doing, and recovery controls for verification/quality prompts.
 */
@Composable
internal fun DesktopDownloadManagerDialog(onDismiss: () -> Unit) {
    val active by DesktopDownloadQueue.active.collectAsState()
    val items = remember(active) { active.values.sortedBy(DesktopDownloadItem::sequence) }
    val failed = items.count { it.state is DesktopDownloadState.Failed }
    val pausedVerify = items.mapNotNull {
        (it.state as? DesktopDownloadState.PausedVerification)?.let { st -> it to st }
    }
    val awaitingQuality = items.mapNotNull {
        (it.state as? DesktopDownloadState.AwaitingQualityConfirmation)?.let { st -> it to st }
    }
    val busy = items.any {
        it.state is DesktopDownloadState.Queued || it.state is DesktopDownloadState.Running
    }

    var verifyingExtId by remember { mutableStateOf<String?>(null) }
    var verifyError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun launchVerification(extId: String, extName: String, authUrl: String) {
        if (verifyingExtId != null) return
        val ext = DesktopExtensionSource.installedExtension(extId)
        if (ext == null) {
            verifyError = "$extName is not installed"
            return
        }
        verifyingExtId = extId
        verifyError = null
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                DesktopExtensionAuth.verifyInBrowser(
                    extId = extId,
                    extDir = File(ext.installPath),
                    explicitAuthUrl = authUrl.takeIf(String::isNotBlank),
                )
            }
            verifyingExtId = null
            res.onFailure { err ->
                verifyError = err.message ?: "Verification failed"
            }
        }
    }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 560) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(DesktopStrings["downloads", "Downloads"], style = MaterialTheme.typography.titleLarge, color = DesktopInk)
                Text(
                    summary(items.size, failed, busy, pausedVerify.size, awaitingQuality.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (failed > 0 && !busy && pausedVerify.isEmpty()) DesktopDestructive else DesktopSecondary,
                )
            }
            if (busy || pausedVerify.isNotEmpty() || awaitingQuality.isNotEmpty()) {
                TextButton(onClick = DesktopDownloadQueue::cancelAll) {
                    Text(DesktopStrings["cancel_all", "Cancel all"], color = DesktopSecondary)
                }
            } else if (items.isNotEmpty()) {
                TextButton(onClick = DesktopDownloadQueue::clearFinished) {
                    Text(DesktopStrings["clear", "Clear"], color = DesktopSecondary)
                }
            }
        }

        pausedVerify.firstOrNull()?.let { (_, firstPaused) ->
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = DesktopStrings.format(
                        "d_download_session_expired_title",
                        firstPaused.extName,
                        pausedVerify.size,
                        fallback = "%1\$s verification needed (%2\$d waiting)",
                    ),
                    color = DesktopAccent,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = DesktopStrings[
                        "d_download_session_expired_desc",
                        "Your session expired during download. Verify to resume automatically, or switch to another provider.",
                    ],
                    color = DesktopSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopGlassPillButton(
                        text = if (verifyingExtId == firstPaused.extId) {
                            DesktopStrings["d_checking", "Checking…"]
                        } else {
                            DesktopStrings["d_verify_session", "Verify session"]
                        },
                        accent = true,
                        enabled = verifyingExtId == null,
                        onClick = { launchVerification(firstPaused.extId, firstPaused.extName, firstPaused.authUrl) },
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_switch_provider", "Switch provider"],
                        enabled = verifyingExtId == null,
                        onClick = { DesktopDownloadQueue.switchAllPausedForExtension(firstPaused.extId) },
                    )
                }
                verifyError?.let { msg ->
                    Text(msg, color = DesktopAccent, style = MaterialTheme.typography.bodySmall)
                }
                verifyingExtId?.let { activeExtId ->
                    DesktopExtensionManualGrantRow(extId = activeExtId)
                }
            }
        }

        if (awaitingQuality.isNotEmpty()) {
            val firstQuality = awaitingQuality.first().second.requestedQuality
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = DesktopStrings.format(
                        "d_download_quality_confirm_desc",
                        fallback = "Auto-switch is turned off. Continue downloading with another available quality or provider, or stop.",
                    ),
                    color = DesktopSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopGlassPillButton(
                        text = DesktopStrings.format(
                            "d_continue_other_quality_all",
                            firstQuality,
                            awaitingQuality.size,
                            fallback = "Continue anyway (%2\$d)",
                        ),
                        accent = true,
                        onClick = DesktopDownloadQueue::confirmAllQualitySwitches,
                    )
                }
            }
        }

        if (items.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                Text(DesktopStrings["nothing_downloading", "Nothing downloading."], color = DesktopSecondary)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val topPausedExtId = pausedVerify.firstOrNull()?.second?.extId
                val pausedCountForTop = pausedVerify.count { it.second.extId.equals(topPausedExtId, ignoreCase = true) }
                val hasTopQualityBanner = awaitingQuality.isNotEmpty()
                items(items, key = { it.song.videoId }) { item ->
                    DownloadRow(
                        item = item,
                        topPausedExtId = topPausedExtId,
                        pausedCountForTop = pausedCountForTop,
                        hasTopQualityBanner = hasTopQualityBanner,
                        verifyingExtId = verifyingExtId,
                        onVerify = ::launchVerification,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text(DesktopStrings["done", "Done"], color = DesktopInk) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopDownloadActionBanner(
    active: Map<String, DesktopDownloadItem>,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = remember(active) { active.values.sortedBy(DesktopDownloadItem::sequence) }
    val paused = remember(items) {
        items.mapNotNull { item ->
            (item.state as? DesktopDownloadState.PausedVerification)?.let { item to it }
        }
    }
    val awaiting = remember(items) {
        items.mapNotNull { item ->
            (item.state as? DesktopDownloadState.AwaitingQualityConfirmation)?.let { item to it }
        }
    }
    if (paused.isEmpty() && awaiting.isEmpty()) return

    var verifyingExtId by remember { mutableStateOf<String?>(null) }
    var bannerError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Surface(
        modifier = modifier.widthIn(max = 560.dp).fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = LocalDesktopPalette.current.surfaceRaised.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, DesktopAccent.copy(alpha = 0.45f)),
        shadowElevation = 12.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (paused.isNotEmpty()) {
                val first = paused.first().second
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = DesktopAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = DesktopStrings.format(
                            "d_download_session_expired_title",
                            first.extName,
                            paused.size,
                            fallback = "%1\$s verification needed (%2\$d waiting)",
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopInk,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = DesktopStrings[
                        "d_download_session_expired_desc",
                        "Your session expired during download. Verify to resume automatically, or switch to another provider.",
                    ],
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                )
                bannerError?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = DesktopAccent)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DesktopGlassPillButton(
                        text = if (verifyingExtId == first.extId) {
                            DesktopStrings["d_checking", "Checking…"]
                        } else {
                            DesktopStrings["d_verify_session", "Verify session"]
                        },
                        accent = true,
                        enabled = verifyingExtId == null,
                        onClick = {
                            val ext = DesktopExtensionSource.installedExtension(first.extId)
                            if (ext == null) {
                                bannerError = "${first.extName} is not installed"
                                return@DesktopGlassPillButton
                            }
                            verifyingExtId = first.extId
                            bannerError = null
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    DesktopExtensionAuth.verifyInBrowser(
                                        extId = first.extId,
                                        extDir = File(ext.installPath),
                                        explicitAuthUrl = first.authUrl.takeIf(String::isNotBlank),
                                    )
                                }
                                verifyingExtId = null
                                res.onFailure { bannerError = it.message ?: "Verification failed" }
                            }
                        },
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_switch_provider", "Switch provider"],
                        enabled = verifyingExtId == null,
                        onClick = { DesktopDownloadQueue.switchAllPausedForExtension(first.extId) },
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["downloads", "Downloads"],
                        onClick = onOpenQueue,
                    )
                }
                verifyingExtId?.let { activeExtId ->
                    DesktopExtensionManualGrantRow(extId = activeExtId)
                }
            } else if (awaiting.isNotEmpty()) {
                val (firstItem, firstState) = awaiting.first()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = DesktopAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = DesktopStrings.format(
                            "d_download_quality_confirm_title",
                            firstState.requestedQuality,
                            firstItem.song.title,
                            fallback = "%1\$s unavailable for %2\$s",
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = DesktopStrings[
                        "d_download_quality_confirm_desc",
                        "Auto-switch is turned off. Continue downloading with another available quality or provider, or stop.",
                    ],
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_continue_other_quality", "Continue anyway"],
                        accent = true,
                        onClick = {
                            if (awaiting.size > 1) {
                                DesktopDownloadQueue.confirmAllQualitySwitches()
                            } else {
                                DesktopDownloadQueue.confirmQualitySwitch(firstItem.song.videoId)
                            }
                        },
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_stop_download", "Stop"],
                        onClick = { DesktopDownloadQueue.cancel(firstItem.song.videoId) },
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["downloads", "Downloads"],
                        onClick = onOpenQueue,
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DesktopDownloadItem,
    topPausedExtId: String?,
    pausedCountForTop: Int,
    hasTopQualityBanner: Boolean,
    verifyingExtId: String?,
    onVerify: (extId: String, extName: String, authUrl: String) -> Unit,
) {
    val ink = DesktopInk
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DesktopArtwork(
            item.song.thumbnailUrl,
            Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)),
            px = 120,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.song.title,
                style = MaterialTheme.typography.bodyMedium,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when (val state = item.state) {
                is DesktopDownloadState.Queued -> Text(
                    DesktopStrings["queued", "Queued"],
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                )
                is DesktopDownloadState.Running -> Column {
                    val downloadingLabel = DesktopStrings["downloading", "Downloading"]
                    Text(
                        when {
                            state.fraction > 0f -> "$downloadingLabel · ${(state.fraction * 100).toInt()}%"
                            state.downloadedBytes > 0L -> "$downloadingLabel · ${formatDownloadBytes(state.downloadedBytes)}"
                            else -> downloadingLabel
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    if (state.fraction > 0f) {
                        LinearProgressIndicator(
                            progress = { state.fraction },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = DesktopAccent,
                            trackColor = ink.copy(alpha = 0.15f),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = DesktopAccent,
                            trackColor = ink.copy(alpha = 0.15f),
                        )
                    }
                }
                is DesktopDownloadState.PausedVerification -> Text(
                    "${state.extName} · ${DesktopStrings["d_verify_session_pending", "Waiting for verification"]}",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                is DesktopDownloadState.AwaitingQualityConfirmation -> Text(
                    state.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                is DesktopDownloadState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = DesktopAccent,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        state.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopAccent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        when (val state = item.state) {
            is DesktopDownloadState.PausedVerification -> {
                val handledByTopBanner = topPausedExtId != null &&
                    state.extId.equals(topPausedExtId, ignoreCase = true)
                if (!handledByTopBanner) {
                    TextButton(
                        onClick = { onVerify(state.extId, state.extName, state.authUrl) },
                        enabled = verifyingExtId == null,
                    ) {
                        Text(DesktopStrings["d_verify_session", "Verify session"], color = DesktopAccent)
                    }
                    TextButton(onClick = { DesktopDownloadQueue.switchProvider(item.song.videoId) }) {
                        Text(DesktopStrings["d_switch_provider", "Switch provider"], color = DesktopSecondary)
                    }
                } else if (pausedCountForTop > 1) {
                    IconButton(onClick = { DesktopDownloadQueue.switchProvider(item.song.videoId) }) {
                        Icon(
                            Icons.Rounded.SwapHoriz,
                            DesktopStrings["d_switch_provider", "Switch provider"],
                            tint = DesktopSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            is DesktopDownloadState.AwaitingQualityConfirmation -> {
                if (!hasTopQualityBanner) {
                    TextButton(onClick = { DesktopDownloadQueue.confirmQualitySwitch(item.song.videoId) }) {
                        Text(DesktopStrings["d_continue_other_quality", "Continue anyway"], color = DesktopAccent)
                    }
                }
            }
            is DesktopDownloadState.Failed -> {
                IconButton(onClick = { DesktopDownloadQueue.switchProvider(item.song.videoId) }) {
                    Icon(
                        Icons.Rounded.SwapHoriz,
                        DesktopStrings["d_switch_provider", "Switch provider"],
                        tint = DesktopSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = { DesktopDownloadQueue.retry(item.song.videoId) }) {
                    Icon(Icons.Rounded.Refresh, DesktopStrings["retry", "Retry"], tint = DesktopSecondary, modifier = Modifier.size(18.dp))
                }
            }
            else -> Unit
        }
        IconButton(onClick = { DesktopDownloadQueue.cancel(item.song.videoId) }) {
            Icon(Icons.Rounded.Close, DesktopStrings["cancel", "Cancel"], tint = DesktopSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

internal fun formatDownloadBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

internal fun downloadQueueButtonLabel(active: Map<String, DesktopDownloadItem>): String {
    val queueWord = DesktopStrings["queue", "Queue"]
    if (active.isEmpty()) return queueWord
    val runningWithProgress = active.values.mapNotNull { item ->
        (item.state as? DesktopDownloadState.Running)?.fraction?.takeIf { it > 0f }
    }
    val failedOnly = active.values.all { it.state is DesktopDownloadState.Failed }
    return when {
        runningWithProgress.isNotEmpty() -> {
            val avgPct = ((runningWithProgress.sum() / runningWithProgress.size) * 100f).toInt().coerceIn(1, 99)
            "$queueWord · ${active.size} · $avgPct%"
        }
        failedOnly -> "$queueWord · ${active.size}"
        else -> "$queueWord · ${active.size}"
    }
}

internal fun summary(
    total: Int,
    failed: Int,
    busy: Boolean,
    pausedVerify: Int = 0,
    awaitingQuality: Int = 0,
): String = when {
    total == 0 -> "Nothing downloading"
    pausedVerify > 0 -> "$pausedVerify waiting for verification"
    awaitingQuality > 0 -> "$awaitingQuality waiting for quality decision"
    failed > 0 && !busy -> if (failed == 1) "1 download failed" else "$failed downloads failed"
    total == 1 -> "1 track"
    else -> "$total tracks"
}
