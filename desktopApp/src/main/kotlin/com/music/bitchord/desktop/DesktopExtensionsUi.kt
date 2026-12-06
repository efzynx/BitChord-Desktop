package com.music.bitchord.desktop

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.icons.BitChordIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI
import java.util.Locale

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

        val betaBadge = DesktopStrings["d_ext_beta_badge", "BETA"]
        val coreStatusFooter = if (DesktopExtensionBridge.available) {
            "${DesktopStrings["d_byo_extensions_footer", "Empty by default. Add your own compatible repository URL or install a local .sflx package powered by the native Rust runtime."]} (Rust core v${DesktopExtensionBridge.version().orEmpty()})"
        } else {
            "Native Rust library unavailable in this build"
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            DesktopSearchableGroup(
                search = search,
                header = "${DesktopStrings["d_installed_extensions", "Installed extensions"]} · ${betaBadge.uppercase(Locale.ROOT)}",
            ) {
                if (installed.isEmpty()) {
                    row(
                        DesktopStrings["d_no_extensions_installed", "No extensions installed yet"],
                        "extension",
                        "empty",
                    ) {
                        DesktopSettingsRow(
                            icon = Icons.Rounded.Extension,
                            title = DesktopStrings["d_no_extensions_installed", "No extensions installed yet"],
                            subtitle = DesktopStrings[
                                "d_no_extensions_installed_desc",
                                "Add a repository link below and open it to install extensions, or load a local .sflx file",
                            ],
                        )
                    }
                } else {
                    installed.forEach { ext ->
                        var enabled by remember(ext.id, refreshTick) {
                            mutableStateOf(persistence.extensionEnabled(ext.id))
                        }
                        row(ext.displayName, ext.id, "extension", "sflx", "rust") {
                            DesktopSettingsRow(
                                icon = Icons.Rounded.Extension,
                                title = ext.displayName,
                                badge = betaBadge,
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
                }
            }

            DesktopSearchableGroup(
                search = search,
                header = DesktopStrings["d_extension_sources_section", "Repositories & local files"],
                footer = statusMessage ?: coreStatusFooter,
            ) {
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
                        subtitle = DesktopStrings[
                            "d_add_extension_repo_desc",
                            "Add a registry.json feed URL to browse and install compatible provider packages",
                        ],
                        enabled = DesktopExtensionBridge.available,
                        onClick = { showAddRepo = true },
                    )
                }

                row(DesktopStrings["d_install_local_sflx", "Install .sflx package"], "sflx", "spotiflac-ext", "file") {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.FolderOpen,
                        title = DesktopStrings["d_install_local_sflx", "Install .sflx package"],
                        subtitle = DesktopStrings[
                            "d_install_local_sflx_desc",
                            "Load a local .sflx or .spotiflac-ext package file from your computer",
                        ],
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

            val creditTitle = DesktopStrings["d_extensions_mornye_credit_title", "Extension ecosystem by Mornye"]
            DesktopSearchableGroup(
                search = search,
                header = DesktopStrings["d_extensions_about_section", "About"],
            ) {
                row(creditTitle, "mornye", "zarzet", "credit", "donate", "ko-fi") {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Favorite,
                        title = creditTitle,
                        subtitle = DesktopStrings[
                            "d_extensions_mornye_credit_desc",
                            "Extension runtime and provider packages adapted from Mornye by zarzet. Support the Mornye maintainer on Ko-fi.",
                        ],
                        onClick = { DesktopExternalLinks.open("https://ko-fi.com/zarzet") },
                        trailing = {
                            DesktopGlassPillButton(
                                text = DesktopStrings["d_support_on_kofi", "Support on Ko-fi"],
                                onClick = { DesktopExternalLinks.open("https://ko-fi.com/zarzet") },
                            )
                        },
                    )
                }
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
                                    color = DesktopInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "v${entry.version} · ${entry.category.ifBlank { "extension" }}",
                                    color = DesktopSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (entry.description.isNotBlank()) {
                                    Text(
                                        entry.description,
                                        color = DesktopSecondary.copy(alpha = 0.8f),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DesktopByoExtensionConfigDialog(
    ext: DesktopInstalledExtension,
    persistence: DesktopPersistence,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val schema = ext.settingsSchema
    var settingsMap by remember(ext.id) {
        val saved = persistence.extensionSettingsMap(ext.id).toMutableMap()
        for (field in schema) {
            if (field.key !in saved && field.defaultValue.isNotBlank()) {
                saved[field.key] = field.defaultValue
            }
        }
        mutableStateOf<Map<String, String>>(saved)
    }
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
    var runningActionKey by remember(ext.id) { mutableStateOf<String?>(null) }
    var actionFeedback by remember(ext.id) { mutableStateOf<Pair<Boolean, String>?>(null) }
    var revealedSecrets by remember(ext.id) { mutableStateOf(setOf<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 520, popup = true) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = ext.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = DesktopInk,
                )
                Text(
                    text = DesktopStrings["d_ext_beta_badge", "BETA"].uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelSmall,
                    color = DesktopAccent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(DesktopInk.copy(alpha = 0.12f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (ext.description.isNotBlank()) {
                Text(ext.description, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
            }
            if (ext.capabilities.isNotEmpty()) {
                Text(
                    text = ext.capabilities.joinToString(" · "),
                    color = DesktopSecondary.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (schema.isEmpty()) {
                DesktopGlassTextField(
                    value = settingsMap["customEndpoint"].orEmpty(),
                    onValueChange = { v -> settingsMap = settingsMap + ("customEndpoint" to v) },
                    label = "Custom endpoint (optional)",
                    placeholder = "http://127.0.0.1:8000",
                )
                DesktopGlassTextField(
                    value = settingsMap["customEndpointApiKey"].orEmpty(),
                    onValueChange = { v -> settingsMap = settingsMap + ("customEndpointApiKey" to v) },
                    label = "API Key (optional)",
                    placeholder = "X-API-Key",
                    isPassword = true,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(schema, key = { it.key }) { field ->
                        val type = field.settingType.lowercase()
                        when {
                            type in setOf("boolean", "switch", "toggle") -> {
                                val checked = (settingsMap[field.key] ?: field.defaultValue)
                                    .equals("true", ignoreCase = true)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                        Text(
                                            text = field.label,
                                            color = DesktopInk,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        if (field.description.isNotBlank()) {
                                            Text(
                                                text = field.description,
                                                color = DesktopSecondary,
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = checked,
                                        onCheckedChange = { next ->
                                            settingsMap = settingsMap + (field.key to next.toString())
                                        },
                                        colors = desktopSwitchColors(),
                                    )
                                }
                            }
                            field.options.isNotEmpty() || type in setOf("select", "dropdown", "enum") -> {
                                val selectedVal = settingsMap[field.key] ?: field.defaultValue
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = field.label,
                                        color = DesktopInk,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    if (field.description.isNotBlank()) {
                                        Text(
                                            text = field.description,
                                            color = DesktopSecondary,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        field.options.forEach { opt ->
                                            DesktopGlassPillButton(
                                                text = opt.label.ifBlank { opt.value },
                                                accent = opt.value == selectedVal,
                                                onClick = { settingsMap = settingsMap + (field.key to opt.value) },
                                            )
                                        }
                                    }
                                }
                            }
                            type in setOf("test_button", "logout_button", "clear_cache", "button", "action") -> {
                                val isBusy = runningActionKey == field.key
                                val destructiveAction = type == "logout_button" || type == "clear_cache"
                                val unsupportedSupporterAction =
                                    ext.id.equals("apple-music", ignoreCase = true) &&
                                        (field.key == "supporter_sign_in" || field.action == "signInAsSupporter")
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                            Text(
                                                text = field.label,
                                                color = DesktopInk,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            if (field.description.isNotBlank()) {
                                                Text(
                                                    text = field.description,
                                                    color = DesktopSecondary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                            if (unsupportedSupporterAction) {
                                                Text(
                                                    text = DesktopStrings[
                                                        "d_apple_alac_supporter_warning",
                                                        "Warning: Apple Music ALAC Lossless is only for extension supporters and is not supported in BitChord Desktop.",
                                                    ],
                                                    color = DesktopAccent,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                        }
                                        DesktopGlassPillButton(
                                            text = when {
                                                unsupportedSupporterAction ->
                                                    DesktopStrings["d_not_supported_in_desktop", "Not supported in BitChord Desktop"]
                                                isBusy -> DesktopStrings["d_checking", "Checking…"]
                                                else -> field.label
                                            },
                                            accent = type == "test_button",
                                            destructive = destructiveAction,
                                            enabled = !unsupportedSupporterAction && runningActionKey == null && !verifying,
                                            onClick = {
                                                runningActionKey = field.key
                                                actionFeedback = null
                                                error = null
                                                val activeSettingsJson = DesktopExtensionBridge.buildSettingsJson(
                                                    customEndpoint = settingsMap["customEndpoint"].orEmpty(),
                                                    customEndpointApiKey = settingsMap["customEndpointApiKey"].orEmpty(),
                                                    extraSettings = settingsMap,
                                                )
                                                val actionName = field.action.ifBlank { type }
                                                scope.launch {
                                                    val res = withContext(Dispatchers.IO) {
                                                        DesktopExtensionBridge.runAction(
                                                            extDir = File(ext.installPath),
                                                            settingsJson = activeSettingsJson,
                                                            actionName = actionName,
                                                            settingKey = field.key,
                                                        )
                                                    }
                                                    runningActionKey = null
                                                    res.fold(
                                                        onSuccess = { out ->
                                                            actionFeedback = out.ok to out.message.ifBlank {
                                                                if (out.ok) "Done" else "Action failed"
                                                            }
                                                            if (out.sessionCleared && ext.hasSignedSession) {
                                                                sessionStatus = DesktopExtensionBridge
                                                                    .sessionStatus(File(ext.installPath)).getOrNull()
                                                            }
                                                        },
                                                        onFailure = { err ->
                                                            actionFeedback = false to (err.message ?: "Action failed")
                                                        },
                                                    )
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                            else -> {
                                val currentVal = settingsMap[field.key].orEmpty()
                                val isSecret = field.secret || type in setOf("secret", "password", "token")
                                val revealed = field.key in revealedSecrets
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        DesktopGlassTextField(
                                            value = currentVal,
                                            onValueChange = { v -> settingsMap = settingsMap + (field.key to v) },
                                            label = field.label,
                                            placeholder = field.placeholder.ifBlank { field.defaultValue },
                                            isPassword = isSecret && !revealed,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (isSecret) {
                                            DesktopGlassPillButton(
                                                text = if (revealed) DesktopStrings["d_hide", "Hide"] else DesktopStrings["d_show", "Show"],
                                                onClick = {
                                                    revealedSecrets = if (revealed) revealedSecrets - field.key else revealedSecrets + field.key
                                                },
                                            )
                                        }
                                    }
                                    if (field.description.isNotBlank()) {
                                        Text(
                                            text = field.description,
                                            color = DesktopSecondary,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            actionFeedback?.let { (ok, msg) ->
                Text(
                    text = msg,
                    color = if (ok) DesktopSecondary else DesktopAccent,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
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
            val activePopup by DesktopExtensionAuth.activePrompt.collectAsState()
            if (verifying && activePopup == null) {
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
                            persistence.saveExtensionSettingsMap(ext.id, settingsMap)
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
            val activePopup by DesktopExtensionAuth.activePrompt.collectAsState()
            verifyingExtId?.let { activeExtId ->
                if (activePopup == null) {
                    DesktopExtensionManualGrantRow(extId = activeExtId)
                }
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
                                val firstSupportedKey = option.formats.firstOrNull { it.supported }?.qualityKey
                                val formatWarnings = option.formats
                                    .mapNotNull { it.warningNote?.takeIf(String::isNotBlank) }
                                    .distinct()
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    option.formats.forEach { format ->
                                        DesktopGlassPillButton(
                                            text = if (format.detail.isNotBlank()) {
                                                "${format.label} · ${format.detail}"
                                            } else {
                                                format.label
                                            },
                                            accent = format.supported && format.qualityKey == firstSupportedKey,
                                            enabled = format.supported,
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
                                            accent = option.formats.none { it.supported },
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
                                formatWarnings.forEach { warning ->
                                    Text(
                                        text = warning,
                                        color = DesktopAccent,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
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
internal fun DesktopExtensionManualGrantRow(extId: String) {
    var manualInput by remember(extId) { mutableStateOf("") }
    var invalidHint by remember(extId) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Complete verification in your browser. If the browser does not return automatically, paste the mornye:// link or grant token below.",
            color = DesktopSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = "Callback URL or grant token",
            style = MaterialTheme.typography.labelMedium,
            color = DesktopSecondary,
            modifier = Modifier.padding(start = 4.dp),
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
                label = null,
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

@Composable
internal fun DesktopDownloadAllPickerDialog(
    songs: List<Song>,
    downloadQuality: String,
    onDismiss: () -> Unit,
    onSelect: (sourceId: String) -> Unit,
) {
    var refreshNonce by remember { mutableIntStateOf(0) }
    var providers by remember { mutableStateOf<List<DesktopDownloadProviderDescriptor>>(emptyList()) }
    var verifyingExtId by remember { mutableStateOf<String?>(null) }
    var verifyError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        DesktopExtensionAuth.completions.collect { refreshNonce++ }
    }

    LaunchedEffect(songs.size, refreshNonce) {
        providers = withContext(Dispatchers.IO) { DesktopSourceRegistry.downloadProvidersSnapshot() }
    }

    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 520, popup = true) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = DesktopStrings["d_download_all_choose_provider", "Choose provider for Download All"],
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = DesktopInk,
            )
            Text(
                text = DesktopStrings.format(
                    "d_download_all_choose_provider_desc",
                    songs.size,
                    fallback = "%1\$d track(s) · Auto-switch provider is off. Choose one provider for this batch or verify its session first.",
                ),
                color = DesktopSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = DesktopStrings.format(
                    "d_download_all_quality_note",
                    downloadQualityLabel(downloadQuality),
                    fallback = "Target quality: %1\$s",
                ),
                color = DesktopSecondary,
                style = MaterialTheme.typography.labelMedium,
            )
            verifyError?.let { msg ->
                Text(
                    text = msg,
                    color = DesktopAccent,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            val activePopup by DesktopExtensionAuth.activePrompt.collectAsState()
            verifyingExtId?.let { activeExtId ->
                if (activePopup == null) {
                    DesktopExtensionManualGrantRow(extId = activeExtId)
                }
            }
            if (providers.isEmpty()) {
                Text(
                    text = DesktopStrings["d_download_no_other_sources", "No matching platforms available for this track"],
                    color = DesktopSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(providers, key = { it.sourceId }) { provider ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = provider.name,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DesktopInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = provider.detail,
                                    color = if (provider.hasSignedSession && !provider.authenticated) DesktopAccent else DesktopSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val extId = provider.extId
                            val extDirPath = provider.extDirPath
                            if (provider.hasSignedSession && !provider.authenticated && extId != null && extDirPath != null) {
                                val isVerifying = verifyingExtId == extId
                                DesktopGlassPillButton(
                                    text = if (isVerifying) {
                                        DesktopStrings["d_checking", "Checking…"]
                                    } else {
                                        DesktopStrings["d_verify_session", "Verify session"]
                                    },
                                    accent = true,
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
                                                onSuccess = { refreshNonce++ },
                                                onFailure = { verifyError = it.message ?: "Verification failed" },
                                            )
                                        }
                                    },
                                )
                            } else {
                                DesktopGlassPillButton(
                                    text = DesktopStrings["download", "Download"],
                                    accent = provider == providers.firstOrNull(),
                                    onClick = { onSelect(provider.sourceId) },
                                )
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
internal fun DesktopExtensionVerificationDialog(
    prompt: DesktopExtensionAuth.VerificationPrompt,
) {
    DesktopDialogPanel(
        onDismiss = { DesktopExtensionAuth.cancelVerification(prompt.extId) },
        maxWidth = 480,
        popup = true,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = DesktopStrings.format(
                        "d_verify_ext_popup_title",
                        prompt.extName,
                        fallback = "Verify %1\$s",
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = DesktopInk,
                )
                Text(
                    text = DesktopStrings["d_ext_beta_badge", "BETA"].uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelSmall,
                    color = DesktopAccent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(DesktopInk.copy(alpha = 0.12f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Text(
                text = DesktopStrings[
                    "d_verify_ext_popup_desc",
                    "Browser verification opened automatically. If it did not return to BitChord on its own, copy the link or grant code from Mornye and paste it below.",
                ],
                color = DesktopSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            DesktopExtensionManualGrantRow(extId = prompt.extId)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                DesktopGlassPillButton(
                    text = DesktopStrings["d_open_browser_again", "Open browser"],
                    onClick = {
                        if (prompt.authUrl.isNotBlank()) {
                            DesktopExternalLinks.open(prompt.authUrl)
                        }
                    },
                )
                DesktopGlassPillButton(
                    text = DesktopStrings["cancel", "Cancel"],
                    onClick = { DesktopExtensionAuth.cancelVerification(prompt.extId) },
                )
            }
        }
    }
}

@Composable
internal fun DesktopSearchProviderDropdown(
    selectedProviderId: String,
    extensions: List<DesktopInstalledExtension>,
    onSelect: (String) -> Unit,
    onMenuOpenChange: (Boolean) -> Unit = {},
) {
    if (extensions.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val selectedExt = extensions.firstOrNull { it.id == selectedProviderId }
    val isCustomProvider = selectedExt != null
    val label = selectedExt?.displayName ?: "YouTube Music"
    val pillShape = RoundedCornerShape(9.dp)
    val ink = DesktopInk
    val isDark = DesktopIsDark
    val fillColor = if (isCustomProvider) {
        DesktopAccent.copy(alpha = 0.16f)
    } else {
        ink.copy(alpha = if (isDark) 0.08f else 0.06f)
    }
    val borderColor = if (isCustomProvider) {
        DesktopAccent.copy(alpha = 0.45f)
    } else {
        ink.copy(alpha = if (isDark) 0.14f else 0.12f)
    }
    val contentTint = if (isCustomProvider) DesktopAccent else ink.copy(alpha = 0.90f)

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(pillShape)
                .background(fillColor)
                .border(0.85.dp, borderColor, pillShape)
                .clickable {
                    expanded = true
                    onMenuOpenChange(true)
                }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                color = contentTint,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(16.dp),
            )
        }

        val menuShape = RoundedCornerShape(14.dp)
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
                onMenuOpenChange(false)
            },
            modifier = Modifier
                .clip(menuShape)
                .desktopBarGlass(menuShape),
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            shape = menuShape,
        ) {
            DropdownMenuItem(
                text = { Text("YouTube Music", color = DesktopInk) },
                trailingIcon = if (selectedExt == null) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = DesktopAccent) }
                } else {
                    null
                },
                onClick = {
                    expanded = false
                    onMenuOpenChange(false)
                    onSelect("youtube")
                },
            )
            extensions.forEach { ext ->
                DropdownMenuItem(
                    text = { Text(ext.displayName, color = DesktopInk) },
                    trailingIcon = if (selectedExt?.id == ext.id) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = DesktopAccent) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onMenuOpenChange(false)
                        onSelect(ext.id)
                    },
                )
            }
        }
    }
}
