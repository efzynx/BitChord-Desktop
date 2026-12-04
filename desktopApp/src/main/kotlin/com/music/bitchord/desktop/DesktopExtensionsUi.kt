package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.icons.BitChordIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI

internal fun LazyListScope.desktopSettingsByoExtensionsSection(search: SettingsSearchFilter) {
    item(key = "cat_byo_extensions") {
        val persistence = remember { DesktopPersistence() }
        var refreshTick by remember { mutableIntStateOf(0) }
        val repoUrls = remember(refreshTick) { persistence.extensionRepoUrls() }
        val installed = remember(refreshTick) { DesktopExtensionSource.installedExtensions() }
        var showAddRepo by remember { mutableStateOf(false) }
        var browseRepoUrl by remember { mutableStateOf<String?>(null) }
        var editingExt by remember { mutableStateOf<DesktopInstalledExtension?>(null) }
        var statusMessage by remember { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()

        LaunchedEffect(Unit) {
            DesktopExtensionAuth.completions.collect { refreshTick++ }
        }

        val header = DesktopStrings["d_byo_extensions", "BYO Extensions"]
        val footer = DesktopStrings[
            "d_byo_extensions_footer",
            "Empty by default. Add your own compatible repository URL or install a local .sflx package powered by the native Rust runtime.",
        ]

        DesktopSearchableGroup(
            search = search,
            header = header,
            footer = if (DesktopExtensionBridge.available) {
                "$footer (Rust core v${DesktopExtensionBridge.version().orEmpty()})"
            } else {
                "$footer (Native Rust library unavailable in this build)"
            },
        ) {
            installed.forEach { ext ->
                var enabled by remember(ext.id, refreshTick) {
                    mutableStateOf(persistence.extensionEnabled(ext.id))
                }
                row(ext.displayName, ext.id, "extension", "sflx", "rust") {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Extension,
                        title = ext.displayName,
                        subtitle = buildString {
                            append("v").append(ext.version.ifBlank { "0.0.0" })
                            if (ext.hasSignedSession) {
                                val authed = DesktopExtensionBridge.sessionStatus(File(ext.installPath))
                                    .getOrNull()?.authenticated == true
                                append(if (authed) " · Verified" else " · Verification required")
                            }
                        },
                        onClick = { editingExt = ext },
                        trailing = {
                            Switch(
                                checked = enabled,
                                onCheckedChange = { checked ->
                                    enabled = checked
                                    persistence.setExtensionEnabled(ext.id, checked)
                                    refreshTick++
                                },
                                colors = desktopSwitchColors(),
                            )
                        },
                    )
                }
            }

            repoUrls.forEach { repoUrl ->
                val host = runCatching { URI.create(repoUrl).host }.getOrNull().orEmpty().ifBlank { repoUrl }
                row(host, repoUrl, "repository", "registry") {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Link,
                        title = host,
                        subtitle = repoUrl,
                        onClick = { browseRepoUrl = repoUrl },
                    )
                }
            }

            row(DesktopStrings["d_add_extension_repo", "Add extension repository"], "registry", "extension", "url") {
                DesktopSettingsRow(
                    icon = BitChordIcons.Plus,
                    title = DesktopStrings["d_add_extension_repo", "Add extension repository"],
                    subtitle = statusMessage ?: "registry.json",
                    enabled = DesktopExtensionBridge.available,
                    onClick = { showAddRepo = true },
                )
            }

            row(DesktopStrings["d_install_local_sflx", "Install .sflx package"], "sflx", "spotiflac-ext", "file") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.FolderOpen,
                    title = DesktopStrings["d_install_local_sflx", "Install .sflx package"],
                    subtitle = ".sflx / .spotiflac-ext",
                    enabled = DesktopExtensionBridge.available,
                    onClick = {
                        scope.launch {
                            val picked = withContext(Dispatchers.IO) {
                                val dialog = FileDialog(null as Frame?, "Select .sflx package", FileDialog.LOAD)
                                dialog.setFilenameFilter { _, name ->
                                    val lower = name.lowercase()
                                    lower.endsWith(".sflx") || lower.endsWith(".spotiflac-ext") || lower.endsWith(".zip")
                                }
                                dialog.isVisible = true
                                val dir = dialog.directory
                                val file = dialog.file
                                if (dir != null && file != null) File(dir, file) else null
                            } ?: return@launch
                            val res = withContext(Dispatchers.IO) {
                                DesktopExtensionBridge.installPackageFile(picked)
                            }
                            res.fold(
                                onSuccess = {
                                    statusMessage = "Installed ${it.displayName} v${it.version}"
                                    refreshTick++
                                },
                                onFailure = { statusMessage = it.message ?: "Install failed" },
                            )
                        }
                    },
                )
            }
        }

        if (showAddRepo) {
            DesktopByoAddRepoDialog(
                onDismiss = { showAddRepo = false },
                onAdded = { url ->
                    persistence.addExtensionRepoUrl(url)
                    showAddRepo = false
                    browseRepoUrl = url
                    refreshTick++
                },
            )
        }

        browseRepoUrl?.let { url ->
            DesktopByoRegistryDialog(
                repoUrl = url,
                installedIds = installed.mapTo(mutableSetOf()) { it.id },
                onDismiss = { browseRepoUrl = null },
                onChanged = { refreshTick++ },
                onRemoveRepo = {
                    persistence.removeExtensionRepoUrl(url)
                    browseRepoUrl = null
                    refreshTick++
                },
            )
        }

        editingExt?.let { ext ->
            DesktopByoExtensionConfigDialog(
                ext = ext,
                persistence = persistence,
                onDismiss = { editingExt = null },
                onChanged = {
                    editingExt = null
                    refreshTick++
                },
            )
        }
    }
}

@Composable
private fun DesktopByoAddRepoDialog(
    onDismiss: () -> Unit,
    onAdded: (String) -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 480, popup = true) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = DesktopStrings["d_add_extension_repo", "Add extension repository"],
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = DesktopInk,
            )
            DesktopGlassTextField(
                value = url,
                onValueChange = {
                    url = it
                    error = null
                },
                label = "Registry JSON URL",
                placeholder = "https://example.com/registry.json",
            )
            error?.let {
                Text(it, color = DesktopAccent, style = MaterialTheme.typography.bodySmall)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopGlassPillButton(
                        text = DesktopStrings["cancel", "Cancel"],
                        onClick = onDismiss,
                    )
                    DesktopGlassPillButton(
                        text = if (checking) DesktopStrings["d_checking", "Checking…"] else DesktopStrings["save", "Save"],
                        accent = true,
                        enabled = url.isNotBlank() && !checking,
                        onClick = {
                            checking = true
                            error = null
                            val trimmed = url.trim()
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    DesktopExtensionBridge.fetchRegistry(trimmed)
                                }
                                checking = false
                                res.fold(
                                    onSuccess = { onAdded(trimmed) },
                                    onFailure = { error = it.message ?: "Failed to fetch registry" },
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopByoRegistryDialog(
    repoUrl: String,
    installedIds: Set<String>,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
    onRemoveRepo: () -> Unit,
) {
    var loading by remember(repoUrl) { mutableStateOf(true) }
    var registry by remember(repoUrl) { mutableStateOf<DesktopExtensionRegistry?>(null) }
    var status by remember(repoUrl) { mutableStateOf<String?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    androidx.compose.runtime.LaunchedEffect(repoUrl) {
        loading = true
        val res = withContext(Dispatchers.IO) { DesktopExtensionBridge.fetchRegistry(repoUrl) }
        loading = false
        res.fold(
            onSuccess = { registry = it },
            onFailure = { status = it.message ?: "Failed to load repository" },
        )
    }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 560, popup = true) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = runCatching { URI.create(repoUrl).host }.getOrNull().orEmpty().ifBlank { repoUrl },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = DesktopInk,
            )
            status?.let {
                Text(it, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
            }
            if (loading) {
                Text(DesktopStrings["d_checking", "Checking…"], color = DesktopSecondary)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(registry?.extensions.orEmpty(), key = { it.id }) { entry ->
                        val isInstalled = entry.id in installedIds
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    entry.displayName.ifBlank { entry.id },
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "v${entry.version} · ${entry.category.ifBlank { "extension" }}",
                                    color = DesktopSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            DesktopGlassPillButton(
                                text = when {
                                    busyId == entry.id -> "..."
                                    isInstalled -> DesktopStrings["remove", "Remove"]
                                    else -> "Install"
                                },
                                destructive = isInstalled,
                                accent = !isInstalled,
                                enabled = busyId == null,
                                onClick = {
                                    busyId = entry.id
                                    status = null
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            if (isInstalled) {
                                                DesktopExtensionBridge.uninstall(entry.id).map { Unit }
                                            } else {
                                                DesktopExtensionBridge.installPackageUrl(
                                                    entry.downloadUrl,
                                                    entry.sha256.ifBlank { null },
                                                ).map { Unit }
                                            }
                                        }
                                        busyId = null
                                        result.fold(
                                            onSuccess = {
                                                status = if (isInstalled) "Removed ${entry.id}" else "Installed ${entry.id}"
                                                onChanged()
                                            },
                                            onFailure = { status = it.message ?: "Operation failed" },
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                DesktopGlassPillButton(
                    text = DesktopStrings["remove", "Remove"],
                    destructive = true,
                    onClick = onRemoveRepo,
                )
                DesktopGlassPillButton(
                    text = DesktopStrings["close", "Close"],
                    onClick = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun DesktopByoExtensionConfigDialog(
    ext: DesktopInstalledExtension,
    persistence: DesktopPersistence,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    var customEndpoint by remember(ext.id) { mutableStateOf(persistence.extensionCustomEndpoint(ext.id)) }
    var apiKey by remember(ext.id) { mutableStateOf(persistence.extensionCustomEndpointApiKey(ext.id)) }
    var sessionStatus by remember(ext.id) {
        mutableStateOf(
            if (ext.hasSignedSession) {
                DesktopExtensionBridge.sessionStatus(File(ext.installPath)).getOrNull()
            } else {
                null
            },
        )
    }
    var verifying by remember(ext.id) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 480, popup = true) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = ext.displayName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = DesktopInk,
            )
            if (ext.description.isNotBlank()) {
                Text(ext.description, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
            }
            DesktopGlassTextField(
                value = customEndpoint,
                onValueChange = { customEndpoint = it },
                label = "Custom endpoint (optional)",
                placeholder = "http://127.0.0.1:8000",
            )
            DesktopGlassTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = "API Key (optional)",
                placeholder = "X-API-Key",
            )
            if (ext.hasSignedSession) {
                val authed = sessionStatus?.authenticated == true
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (authed) {
                            "Signed session active"
                        } else {
                            "Signed session requires verification"
                        },
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (authed) {
                            DesktopGlassPillButton(
                                text = DesktopStrings["d_clear_session", "Clear session"],
                                enabled = !verifying,
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            DesktopExtensionBridge.sessionClear(File(ext.installPath))
                                        }
                                        sessionStatus = DesktopExtensionBridge
                                            .sessionStatus(File(ext.installPath)).getOrNull()
                                    }
                                },
                            )
                        }
                        DesktopGlassPillButton(
                            text = if (verifying) {
                                DesktopStrings["d_checking", "Checking…"]
                            } else {
                                DesktopStrings["d_verify_session", "Verify session"]
                            },
                            accent = !authed,
                            enabled = !verifying,
                            onClick = {
                                verifying = true
                                error = null
                                scope.launch {
                                    val res = DesktopExtensionAuth.verifyInBrowser(
                                        extId = ext.id,
                                        extDir = File(ext.installPath),
                                    )
                                    verifying = false
                                    sessionStatus = DesktopExtensionBridge
                                        .sessionStatus(File(ext.installPath)).getOrNull()
                                    res.onFailure { error = it.message ?: "Verification failed" }
                                    if (res.isSuccess) onChanged()
                                }
                            },
                        )
                    }
                }
            }
            error?.let {
                Text(it, color = DesktopAccent, style = MaterialTheme.typography.bodySmall)
            }
            if (verifying) {
                DesktopExtensionManualGrantRow(extId = ext.id)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                DesktopGlassPillButton(
                    text = DesktopStrings["remove", "Remove"],
                    destructive = true,
                    onClick = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { DesktopExtensionBridge.uninstall(ext.id) }
                            res.fold(
                                onSuccess = { onChanged() },
                                onFailure = { error = it.message ?: "Uninstall failed" },
                            )
                        }
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopGlassPillButton(text = DesktopStrings["cancel", "Cancel"], onClick = onDismiss)
                    DesktopGlassPillButton(
                        text = DesktopStrings["save", "Save"],
                        accent = true,
                        onClick = {
                            persistence.saveExtensionSettings(ext.id, customEndpoint, apiKey)
                            onChanged()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopDownloadPickerDialog(
    song: Song,
    onDismiss: () -> Unit,
    onSelect: (sourceId: String, matchedSong: Song, qualityKey: String) -> Unit,
) {
    var probeNonce by remember(song.videoId) { mutableIntStateOf(0) }
    var scanning by remember(song.videoId) { mutableStateOf(true) }
    var options by remember(song.videoId) { mutableStateOf<List<DesktopDownloadPlatformOption>>(emptyList()) }
    var verifyingExtId by remember { mutableStateOf<String?>(null) }
    var verifyError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        DesktopExtensionAuth.completions.collect { probeNonce++ }
    }

    LaunchedEffect(song.videoId, probeNonce) {
        scanning = true
        options = withContext(Dispatchers.IO) { DesktopMusicSources.probeDownloadOptions(song) }
        scanning = false
    }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 540, popup = true) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = DesktopStrings["d_download_choose_source", "Choose platform and format"],
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = DesktopInk,
            )
            Text(
                text = listOfNotNull(
                    song.title.takeIf(String::isNotBlank),
                    song.artist.takeIf(String::isNotBlank),
                ).joinToString(" — "),
                color = DesktopSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            verifyError?.let { msg ->
                Text(
                    text = msg,
                    color = DesktopAccent,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            verifyingExtId?.let { activeExtId ->
                DesktopExtensionManualGrantRow(extId = activeExtId)
            }
            when {
                scanning -> {
                    Text(
                        text = DesktopStrings["d_download_scanning_sources", "Checking available platforms…"],
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                options.isEmpty() -> {
                    Text(
                        text = DesktopStrings["d_download_no_other_sources", "No matching platforms available for this track"],
                        color = DesktopSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(options, key = { it.sourceId }) { option ->
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = option.platformName,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DesktopInk,
                                )
                                if (option.detail.isNotBlank()) {
                                    Text(
                                        text = option.detail,
                                        color = if (option.errorMessage != null) DesktopAccent else DesktopSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    option.formats.forEachIndexed { idx, format ->
                                        DesktopGlassPillButton(
                                            text = "${format.label} · ${format.detail}",
                                            accent = idx == 0,
                                            onClick = { onSelect(option.sourceId, option.matchedSong, format.qualityKey) },
                                        )
                                    }
                                    val extId = option.extId
                                    val extDirPath = option.extDirPath
                                    if (option.needsVerification && extId != null && extDirPath != null) {
                                        val isVerifying = verifyingExtId == extId
                                        DesktopGlassPillButton(
                                            text = if (isVerifying) {
                                                DesktopStrings["d_checking", "Checking…"]
                                            } else {
                                                DesktopStrings["d_verify_session", "Verify session"]
                                            },
                                            accent = option.formats.isEmpty(),
                                            enabled = verifyingExtId == null,
                                            onClick = {
                                                verifyingExtId = extId
                                                verifyError = null
                                                scope.launch {
                                                    val res = withContext(Dispatchers.IO) {
                                                        DesktopExtensionAuth.verifyInBrowser(extId, File(extDirPath))
                                                    }
                                                    verifyingExtId = null
                                                    res.fold(
                                                        onSuccess = { probeNonce++ },
                                                        onFailure = { verifyError = it.message ?: "Verification failed" },
                                                    )
                                                }
                                            },
                                        )
                                    } else if (option.formats.isEmpty() && option.errorMessage != null) {
                                        DesktopGlassPillButton(
                                            text = DesktopStrings["refresh", "Refresh"],
                                            enabled = verifyingExtId == null,
                                            onClick = { probeNonce++ },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                DesktopGlassPillButton(
                    text = DesktopStrings["cancel", "Cancel"],
                    onClick = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun DesktopExtensionManualGrantRow(extId: String) {
    var manualInput by remember(extId) { mutableStateOf("") }
    var invalidHint by remember(extId) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Complete verification in your browser. If the browser does not return automatically, paste the mornye:// link or grant token below.",
            color = DesktopSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DesktopGlassTextField(
                value = manualInput,
                onValueChange = {
                    manualInput = it
                    invalidHint = false
                },
                label = "Callback URL or grant token",
                placeholder = "mornye://session-grant?grant=...",
                modifier = Modifier.weight(1f),
            )
            DesktopGlassPillButton(
                text = DesktopStrings["save", "Save"],
                accent = true,
                enabled = manualInput.isNotBlank(),
                onClick = {
                    if (!DesktopExtensionAuth.submitManualGrant(manualInput, extId)) {
                        invalidHint = true
                    }
                },
            )
        }
        if (invalidHint) {
            Text(
                text = "Invalid callback link or grant token",
                color = DesktopAccent,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
