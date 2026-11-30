package com.music.bitchord.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Halaman pengaturan khusus BitChord Desktop untuk memantau status pembaruan,
 * informasi sistem, dan metode instalasi aplikasi.
 */
@Composable
internal fun DesktopUpdatesPage(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var updateChannel by remember { mutableStateOf(DesktopUpdateSettings.channel()) }
    var pendingPrereleaseConfirm by remember { mutableStateOf(false) }
    var autoDownload by remember { mutableStateOf(DesktopUpdateSettings.autoDownload()) }
    var updateStatus by remember {
        mutableStateOf<DesktopUpdateChecker.UpdateCheckStatus>(DesktopUpdateChecker.UpdateCheckStatus.Idle)
    }
    val autoUpdateState by DesktopAutoUpdater.state.collectAsState()

    fun triggerCheck(channel: DesktopUpdateChannel = updateChannel) {
        scope.launch {
            updateStatus = DesktopUpdateChecker.UpdateCheckStatus.Checking
            val result = DesktopUpdateChecker.checkManual(channel)
            updateStatus = result
            if (result is DesktopUpdateChecker.UpdateCheckStatus.UpdateAvailable &&
                autoDownload &&
                DesktopAutoUpdater.isSelfUpdateSupported &&
                DesktopAutoUpdater.state.value is DesktopAutoUpdateState.Idle
            ) {
                DesktopAutoUpdater.startBackgroundDownload(result.update, channel = channel)
            }
        }
    }

    fun applyChannelSwitch(newChannel: DesktopUpdateChannel) {
        DesktopAutoUpdater.resetForChannelSwitch()
        updateChannel = newChannel
        DesktopUpdateSettings.setChannel(newChannel)
        triggerCheck(newChannel)
    }

    // Run check on first open
    LaunchedEffect(Unit) {
        triggerCheck()
    }

    DesktopSettingsPageFrame {
        DesktopSettingsSubPageHeader(
            title = DesktopStrings["d_updates_system_info", "Updates & System Info"],
            subtitle = "BitChord Desktop · efzynx/BitChord-Desktop",
            onBack = onDismiss,
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Section 1: Update Channel & Auto-Download Selector
            item {
                UpdateChannelCard(
                    channel = updateChannel,
                    onChannelChange = { newChannel ->
                        if (newChannel == updateChannel) return@UpdateChannelCard
                        if (updateChannel == DesktopUpdateChannel.STABLE && newChannel == DesktopUpdateChannel.PRERELEASE) {
                            pendingPrereleaseConfirm = true
                        } else {
                            applyChannelSwitch(newChannel)
                        }
                    },
                    autoDownload = autoDownload,
                    onAutoDownloadChange = { enabled ->
                        autoDownload = enabled
                        DesktopUpdateSettings.setAutoDownload(enabled)
                        val avail = updateStatus as? DesktopUpdateChecker.UpdateCheckStatus.UpdateAvailable
                        if (enabled && avail != null && DesktopAutoUpdater.isSelfUpdateSupported) {
                            DesktopAutoUpdater.startBackgroundDownload(avail.update, channel = updateChannel)
                        }
                    },
                )
            }

            // Section 2: Update Checker & In-App Auto-Updater
            item {
                UpdateStatusCard(
                    status = updateStatus,
                    autoUpdateState = autoUpdateState,
                    onCheckAgain = { triggerCheck(updateChannel) },
                    onStartDownload = { DesktopAutoUpdater.startBackgroundDownload(it, channel = updateChannel) },
                    onCancelDownload = { DesktopAutoUpdater.cancelDownload() },
                    onApplyRestart = { scope.launch { DesktopAutoUpdater.applyAndRestart(channel = updateChannel) } },
                )
            }

            // Section 3: System Information
            item {
                SystemInfoCard()
            }

            // Section 4: Installation & Uninstallation Guide
            item {
                InstallationInfoCard()
            }
        }
    }

    if (pendingPrereleaseConfirm) {
        DesktopDialogPanel(
            onDismiss = { pendingPrereleaseConfirm = false },
            maxWidth = 440,
            popup = true,
        ) {
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Text(
                    text = DesktopStrings["d_prerelease_confirm_title", "Switch to Beta / Pre-release?"],
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopInk,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = DesktopStrings[
                        "d_prerelease_confirm_message",
                        "Pre-release builds contain early features that may be unstable or contain bugs. You will only receive pre-release update notifications until you switch back to Stable.",
                    ],
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopSecondary,
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    DesktopGlassPillButton(
                        text = DesktopStrings["cancel", "Cancel"],
                        onClick = { pendingPrereleaseConfirm = false },
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_switch_to_prerelease", "Switch to Pre-release"],
                        accent = true,
                        onClick = {
                            pendingPrereleaseConfirm = false
                            applyChannelSwitch(DesktopUpdateChannel.PRERELEASE)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateChannelCard(
    channel: DesktopUpdateChannel,
    onChannelChange: (DesktopUpdateChannel) -> Unit,
    autoDownload: Boolean,
    onAutoDownloadChange: (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.fillMaxWidth().desktopSettingsCardSurface(shape)) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(DesktopInk.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = DesktopInk,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = DesktopStrings["d_update_channel", "Update Channel"],
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopInk,
                    )
                    Text(
                        text = DesktopStrings["d_update_channel_desc", "Choose which updates you would like to receive"],
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DesktopUpdateChannel.values().forEach { opt ->
                    val isSelected = opt == channel
                    val tileShape = RoundedCornerShape(12.dp)
                    val interaction = remember(opt) { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .desktopGlassPress(tileShape, interactionSource = interaction, pressScale = 0.97f)
                            .clip(tileShape)
                            .background(
                                if (isSelected) DesktopAccent.copy(alpha = 0.14f) else DesktopInk.copy(alpha = 0.04f),
                            )
                            .border(
                                BorderStroke(
                                    if (isSelected) 1.dp else 0.75.dp,
                                    if (isSelected) DesktopAccent.copy(alpha = 0.72f) else DesktopCardEdge,
                                ),
                                tileShape,
                            )
                            .desktopHoverFill(corner = 12.dp)
                            .clickable(interactionSource = interaction, indication = null) { onChannelChange(opt) },
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isSelected) DesktopAccent else DesktopSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = opt.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = DesktopInk,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = opt.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 11.sp,
                                    color = DesktopSecondary,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 14.dp)) {
                    Text(
                        text = DesktopStrings["d_auto_download_updates", "Auto-download updates"],
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = DesktopInk,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = DesktopStrings[
                            "d_auto_download_updates_desc",
                            "Download and verify updates in the background on supported packages",
                        ],
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        color = DesktopSecondary,
                    )
                }
                Switch(
                    checked = autoDownload,
                    onCheckedChange = onAutoDownloadChange,
                    colors = desktopSwitchColors(),
                )
            }
        }
    }
}

@Composable
private fun UpdateStatusCard(
    status: DesktopUpdateChecker.UpdateCheckStatus,
    autoUpdateState: DesktopAutoUpdateState,
    onCheckAgain: () -> Unit,
    onStartDownload: (DesktopUpdateChecker.UpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onApplyRestart: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.fillMaxWidth().desktopSettingsCardSurface(shape)) {
        Column(Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(DesktopAccent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = DesktopAccent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = DesktopStrings["d_update_status", "Update Status"],
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = DesktopInk,
                        )
                        Text(
                            text = DesktopStrings.format("d_installed_version", DesktopSystemInfo.appVersion, "Installed Version: v%s"),
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary,
                        )
                    }
                }

                if (status !is DesktopUpdateChecker.UpdateCheckStatus.Checking) {
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_check_updates", "Check"],
                        onClick = onCheckAgain,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            when (status) {
                is DesktopUpdateChecker.UpdateCheckStatus.Idle,
                is DesktopUpdateChecker.UpdateCheckStatus.Checking,
                -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = DesktopAccent,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = DesktopStrings["d_checking_github", "Checking for latest releases on efzynx/BitChord-Desktop…"],
                            style = MaterialTheme.typography.bodyMedium,
                            color = DesktopSecondary,
                        )
                    }
                }

                is DesktopUpdateChecker.UpdateCheckStatus.UpToDate -> {
                    val channelLabel = if (status.channel == DesktopUpdateChannel.PRERELEASE) {
                        DesktopStrings["d_channel_badge_prerelease", "Pre-release"]
                    } else {
                        DesktopStrings["d_channel_badge_stable", "Stable"]
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF4CAF50),
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = DesktopStrings["d_up_to_date_title", "BitChord Desktop is up to date."],
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = DesktopInk,
                            )
                            Text(
                                text = DesktopStrings.format(
                                    "d_up_to_date_channel_subtitle",
                                    channelLabel,
                                    fallback = "No new releases available in the %s channel at this time.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopSecondary,
                            )
                        }
                    }
                }

                is DesktopUpdateChecker.UpdateCheckStatus.UpdateAvailable -> {
                    val update = status.update
                    val badgeColor = if (update.isPrerelease) Color(0xFFF59E0B) else DesktopAccent
                    val badgeLabel = if (update.isPrerelease) {
                        DesktopStrings["d_channel_badge_prerelease", "Pre-release"]
                    } else {
                        DesktopStrings["d_channel_badge_stable", "Stable"]
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DesktopAccent.copy(alpha = 0.08f))
                            .border(0.75.dp, DesktopAccent.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                            .padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = DesktopAccent,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = DesktopStrings.format("d_new_version_available", update.version, fallback = "New Version Available: v%s"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = DesktopAccent,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(badgeColor.copy(alpha = 0.16f))
                                    .border(0.5.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = badgeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = badgeColor,
                                )
                            }
                        }

                        if (!update.notes.isNullOrBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = DesktopStrings["d_release_notes", "Release Notes:"],
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = DesktopInk,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = update.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopSecondary,
                                maxLines = 6,
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        DesktopSystemInfo.installType.upgradeHint?.let { hint ->
                            val upgradeCmd = DesktopSystemInfo.installType.upgradeCommand
                            var copiedCommand by remember(upgradeCmd) { mutableStateOf(false) }
                            LaunchedEffect(copiedCommand) {
                                if (copiedCommand) {
                                    delay(2_000L)
                                    copiedCommand = false
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(DesktopInk.copy(alpha = 0.05f))
                                    .border(0.5.dp, DesktopCardEdge, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopInk.copy(alpha = 0.90f),
                                )
                                if (upgradeCmd != null) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(DesktopInk.copy(alpha = 0.06f))
                                            .border(0.5.dp, DesktopCardEdge, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = upgradeCmd,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = DesktopInk,
                                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                                        )
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    if (copiedCommand) DesktopAccent.copy(alpha = 0.16f) else DesktopInk.copy(alpha = 0.08f),
                                                )
                                                .clickable {
                                                    DesktopExternalLinks.copy(upgradeCmd)
                                                    copiedCommand = true
                                                }
                                                .padding(horizontal = 9.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (copiedCommand) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                                contentDescription = null,
                                                tint = if (copiedCommand) DesktopAccent else DesktopInk.copy(alpha = 0.85f),
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = if (copiedCommand) {
                                                    DesktopStrings["d_command_copied", "Copied"]
                                                } else {
                                                    DesktopStrings["d_copy_command", "Copy command"]
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = if (copiedCommand) DesktopAccent else DesktopInk,
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }

                        if (DesktopAutoUpdater.isSelfUpdateSupported) {
                            SelfUpdateControls(
                                update = update,
                                autoUpdateState = autoUpdateState,
                                onStartDownload = { onStartDownload(update) },
                                onCancelDownload = onCancelDownload,
                                onApplyRestart = onApplyRestart,
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (!update.downloadUrl.isNullOrBlank()) {
                                    DesktopGlassPillButton(
                                        text = DesktopStrings["d_download_installer", "Download Installer"],
                                        accent = true,
                                        onClick = { DesktopExternalLinks.open(update.downloadUrl) },
                                    )
                                }

                                DesktopGlassPillButton(
                                    text = DesktopStrings["d_open_github_release", "Open GitHub Release"],
                                    onClick = { DesktopExternalLinks.open(update.releaseUrl) },
                                )
                            }
                        }
                    }
                }

                is DesktopUpdateChecker.UpdateCheckStatus.Error -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = DesktopDestructive,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = status.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = DesktopDestructive,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelfUpdateControls(
    update: DesktopUpdateChecker.UpdateInfo,
    autoUpdateState: DesktopAutoUpdateState,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onApplyRestart: () -> Unit,
) {
    when {
        autoUpdateState is DesktopAutoUpdateState.Downloading && autoUpdateState.version == update.version -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val total = autoUpdateState.totalBytes
                val downloaded = autoUpdateState.bytesDownloaded
                val progressText = if (total != null && total > 0L) {
                    DesktopStrings.format(
                        "d_downloading_progress",
                        formatMegabytes(downloaded),
                        formatMegabytes(total),
                        fallback = "Downloading %1\$s / %2\$s",
                    )
                } else {
                    DesktopStrings["d_downloading_update", "Downloading update…"]
                }
                Text(
                    text = progressText,
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopInk,
                )
                if (total != null && total > 0L) {
                    val fraction = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = DesktopAccent,
                        trackColor = DesktopInk.copy(alpha = 0.12f),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = DesktopAccent,
                        trackColor = DesktopInk.copy(alpha = 0.12f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_cancel_download", "Cancel"],
                        onClick = onCancelDownload,
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_open_github_release", "Open GitHub Release"],
                        onClick = { DesktopExternalLinks.open(update.releaseUrl) },
                    )
                }
            }
        }

        autoUpdateState is DesktopAutoUpdateState.Verifying && autoUpdateState.version == update.version -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = DesktopAccent,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = DesktopStrings["d_verifying_checksum", "Verifying SHA-256 checksum…"],
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopInk,
                )
            }
        }

        autoUpdateState is DesktopAutoUpdateState.Applying -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = DesktopAccent,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = DesktopStrings["d_applying_update", "Applying update and restarting…"],
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopInk,
                )
            }
        }

        autoUpdateState is DesktopAutoUpdateState.ReadyToApply && autoUpdateState.version == update.version -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF4CAF50),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = DesktopStrings.format(
                            "d_checksum_verified",
                            "${autoUpdateState.sha256Hex.take(12)}…",
                            fallback = "SHA-256 verified (%s)",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopInk.copy(alpha = 0.90f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_apply_restart", "Apply Update & Restart"],
                        accent = true,
                        onClick = onApplyRestart,
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_open_github_release", "Open GitHub Release"],
                        onClick = { DesktopExternalLinks.open(update.releaseUrl) },
                    )
                }
            }
        }

        else -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (autoUpdateState is DesktopAutoUpdateState.Error && autoUpdateState.version == update.version) {
                    Text(
                        text = autoUpdateState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopDestructive,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_download_verify_update", "Download & Verify Update"],
                        accent = true,
                        onClick = onStartDownload,
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_open_github_release", "Open GitHub Release"],
                        onClick = { DesktopExternalLinks.open(update.releaseUrl) },
                    )
                }
            }
        }
    }
}

private fun formatMegabytes(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}

@Composable
private fun SystemInfoCard() {
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.fillMaxWidth().desktopSettingsCardSurface(shape)) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(DesktopInk.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Computer,
                        contentDescription = null,
                        tint = DesktopInk,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = DesktopStrings["d_system_info", "System & Runtime Information"],
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopInk,
                    )
                    Text(
                        text = DesktopStrings["d_current_environment", "Current device environment"],
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            InfoRow(label = DesktopStrings["d_os", "Operating System"], value = DesktopSystemInfo.prettyOsName)
            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
            InfoRow(label = DesktopStrings["d_cpu_arch", "CPU Architecture"], value = DesktopSystemInfo.osArch)
            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
            InfoRow(label = DesktopStrings["d_java_runtime", "Java Runtime"], value = "${DesktopSystemInfo.javaVersion} (${DesktopSystemInfo.javaVendor})")
            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
            InfoRow(label = DesktopStrings["d_desktop_version", "BitChord Desktop Version"], value = "v${DesktopSystemInfo.appVersion}")
            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
            InfoRow(label = DesktopStrings["d_base_sync_version", "BitChord Base Sync"], value = "v${DesktopSystemInfo.BASE_UPSTREAM_VERSION} (${DesktopStrings["d_base_sync_detail", "Core & Feature Base"]})")
            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
            InfoRow(
                label = DesktopStrings["d_source_repo", "Source Repository"],
                value = "efzynx/BitChord-Desktop",
                isLink = true,
                onClick = { DesktopExternalLinks.open(DesktopSystemInfo.repoUrl) },
            )
        }
    }
}

@Composable
private fun InstallationInfoCard() {
    val installType = DesktopSystemInfo.installType
    val shape = RoundedCornerShape(14.dp)

    Box(Modifier.fillMaxWidth().desktopSettingsCardSurface(shape)) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(DesktopInk.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = DesktopInk,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        text = DesktopStrings["d_install_method", "Detected Installation Method"],
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopInk,
                    )
                    Text(
                        text = installType.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopAccent,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = installType.formatDescription,
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopInk.copy(alpha = 0.92f),
            )

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(DesktopInk.copy(alpha = 0.045f))
                    .border(0.5.dp, DesktopCardEdge, RoundedCornerShape(10.dp))
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = DesktopDestructive,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = DesktopStrings["d_uninstall_guide", "Uninstall Guide:"],
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopDestructive,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = installType.uninstallHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                )
            }
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    isLink: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = DesktopSecondary,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (isLink && onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (isLink) DesktopAccent else DesktopInk,
            )
            if (isLink) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = DesktopAccent,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}
