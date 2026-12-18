package com.music.bitchord.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bitchord.desktopapp.generated.resources.Res
import bitchord.desktopapp.generated.resources.logo
import java.time.LocalTime
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

/**
 * Resolves a localized time-of-day welcome heading with optional listener first name.
 */
internal fun resolveWelcomeGreeting(hourOfDay: Int, listenerName: String?): String {
    val firstName = listenerName?.trim()?.substringBefore(' ')?.takeIf(String::isNotBlank)
    return when (hourOfDay) {
        in 5..11 -> if (firstName != null) {
            DesktopStrings.format("d_welcome_morning_named", firstName, fallback = "Good morning, %s")
        } else {
            DesktopStrings["d_welcome_morning", "Good morning"]
        }
        in 12..16 -> if (firstName != null) {
            DesktopStrings.format("d_welcome_afternoon_named", firstName, fallback = "Good afternoon, %s")
        } else {
            DesktopStrings["d_welcome_afternoon", "Good afternoon"]
        }
        in 17..20 -> if (firstName != null) {
            DesktopStrings.format("d_welcome_evening_named", firstName, fallback = "Good evening, %s")
        } else {
            DesktopStrings["d_welcome_evening", "Good evening"]
        }
        else -> if (firstName != null) {
            DesktopStrings.format("d_welcome_night_named", firstName, fallback = "Welcome back, %s")
        } else {
            DesktopStrings["d_welcome_night", "Welcome back"]
        }
    }
}

/**
 * Liquid frosted glass update notification dialog for ready-to-apply updates and
 * available releases.
 */
@Composable
internal fun DesktopUpdateNotificationModal(
    readyUpdate: DesktopAutoUpdateState.ReadyToApply?,
    availableUpdate: DesktopUpdateChecker.UpdateInfo?,
    onApplyAndRestart: () -> Unit,
    onStartSelfDownload: (DesktopUpdateChecker.UpdateInfo) -> Unit,
    onOpenExternalDownload: (DesktopUpdateChecker.UpdateInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    if (readyUpdate == null && availableUpdate == null) return

    val isPrerelease = readyUpdate?.isPrerelease ?: availableUpdate?.isPrerelease ?: false
    val version = readyUpdate?.version ?: availableUpdate?.version.orEmpty()
    val notes = readyUpdate?.notes ?: availableUpdate?.notes
    val badgeColor = if (isPrerelease) Color(0xFFF59E0B) else DesktopAccent
    val channelLabel = if (isPrerelease) {
        DesktopStrings["d_channel_badge_prerelease", "Pre-release"]
    } else {
        DesktopStrings["d_channel_badge_stable", "Stable"]
    }

    DesktopDialogPanel(
        onDismiss = onDismiss,
        maxWidth = 468,
        popup = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(DesktopAccent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (readyUpdate != null) Icons.Rounded.SystemUpdate else Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        tint = DesktopAccent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (readyUpdate != null) {
                                DesktopStrings["d_update_ready_title", "Update ready to apply"]
                            } else {
                                DesktopStrings["d_update_available", "Update available"]
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = DesktopInk,
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(badgeColor.copy(alpha = 0.16f))
                                .border(0.5.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = channelLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeColor,
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (readyUpdate != null) {
                            "BitChord Desktop v$version"
                        } else {
                            "v${DesktopUpdateChecker.currentVersion}  ->  v$version"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = DesktopAccent,
                    )
                }
            }

            if (readyUpdate != null) {
                Text(
                    text = DesktopStrings.format(
                        "d_update_ready_desc",
                        readyUpdate.version,
                        fallback = "BitChord v%1\$s has been downloaded and verified. Restart to apply now.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopInk.copy(alpha = 0.90f),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF4CAF50).copy(alpha = 0.12f))
                        .border(0.5.dp, Color(0xFF4CAF50).copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF4CAF50),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = DesktopStrings.format(
                            "d_checksum_verified",
                            "${readyUpdate.sha256Hex.take(12)}…",
                            fallback = "SHA-256 verified (%s)",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = DesktopInk,
                    )
                }
            } else if (availableUpdate != null) {
                DesktopSystemInfo.installType.upgradeHint?.let { hint ->
                    DesktopUpgradeHintBox(
                        hint = hint,
                        upgradeCommand = DesktopSystemInfo.installType.upgradeCommand,
                    )
                }
            }

            if (!notes.isNullOrBlank()) {
                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(DesktopInk.copy(alpha = 0.045f))
                        .border(0.5.dp, DesktopCardEdge, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = DesktopStrings["d_release_notes", "Release Notes:"],
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = DesktopInk,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = notes.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 17.sp,
                        color = DesktopSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 150.dp)
                            .verticalScroll(scrollState),
                    )
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                DesktopGlassPillButton(
                    text = DesktopStrings["d_later", "Later"],
                    onClick = onDismiss,
                )
                when {
                    readyUpdate != null -> {
                        DesktopGlassPillButton(
                            text = DesktopStrings["d_apply_restart", "Apply Update & Restart"],
                            accent = true,
                            onClick = onApplyAndRestart,
                        )
                    }
                    availableUpdate != null && DesktopAutoUpdater.isSelfUpdateSupported -> {
                        DesktopGlassPillButton(
                            text = DesktopStrings["d_download_verify_update", "Download & Verify Update"],
                            accent = true,
                            onClick = { onStartSelfDownload(availableUpdate) },
                        )
                    }
                    availableUpdate != null -> {
                        DesktopGlassPillButton(
                            text = DesktopStrings["d_download", "Download"],
                            accent = true,
                            onClick = { onOpenExternalDownload(availableUpdate) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Shared package-manager upgrade hint box with a copy-to-clipboard command pill.
 */
@Composable
internal fun DesktopUpgradeHintBox(
    hint: String,
    upgradeCommand: String?,
) {
    var copiedCommand by remember(upgradeCommand) { mutableStateOf(false) }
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
        if (upgradeCommand != null) {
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
                    text = upgradeCommand,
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
                            DesktopExternalLinks.copy(upgradeCommand)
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
}

/**
 * Dismissible welcome greeting dialog displayed when opening BitChord Desktop.
 * Users can turn it off permanently via "Don't show again" or in Settings -> Interface.
 */
@Composable
internal fun DesktopWelcomeModal(
    listenerName: String?,
    onDismiss: () -> Unit,
    onDisableForever: () -> Unit,
) {
    val hour = remember { LocalTime.now().hour }
    val greeting = remember(hour, listenerName) { resolveWelcomeGreeting(hour, listenerName) }
    val seasonalTheme = LocalDesktopSeasonalTheme.current
    val seasonalVisualEffects by DesktopAppearanceSettings.seasonalVisualEffects.collectAsState()

    DesktopDialogPanel(
        onDismiss = onDismiss,
        maxWidth = 440,
        popup = true,
    ) {
        if (seasonalVisualEffects && seasonalTheme != ResolvedSeasonalTheme.NONE) {
            DesktopSeasonalAccentLine(theme = seasonalTheme)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(DesktopInk.copy(alpha = 0.06f))
                        .border(0.5.dp, DesktopCardEdge, RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(Res.drawable.logo),
                        contentDescription = null,
                        modifier = Modifier.size(34.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = DesktopInk,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = DesktopStrings.format(
                                "d_welcome_version_subtitle",
                                DesktopSystemInfo.appVersion,
                                fallback = "BitChord Desktop v%s",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = DesktopAccent,
                        )
                        if (seasonalVisualEffects && seasonalTheme != ResolvedSeasonalTheme.NONE) {
                            DesktopSeasonalBadge(theme = seasonalTheme)
                        }
                    }
                }
            }

            Text(
                text = DesktopStrings[
                    "d_welcome_body",
                    "Your desktop music player is ready. Browse your library, switch to the Compact Mini Player anytime from the overflow menu (Ctrl+Shift+M), or tailor playback and memory preferences in Settings.",
                ],
                style = MaterialTheme.typography.bodyMedium,
                lineHeight = 20.sp,
                color = DesktopSecondary,
            )

            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                DesktopGlassPillButton(
                    text = DesktopStrings["d_dont_show_again", "Don’t show again"],
                    onClick = onDisableForever,
                )
                DesktopGlassPillButton(
                    text = DesktopStrings["d_start_listening", "Start Listening"],
                    accent = true,
                    onClick = onDismiss,
                )
            }
        }
    }
}
