package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.sharedui.resources.Res as SharedRes
import com.music.bitchord.sharedui.resources.ic_dolby_atmos
import com.music.bitchord.ui.icons.BitChordIcons
import org.jetbrains.compose.resources.painterResource

internal data class DesktopSettingsUiState(
    val query: String,
    val onQueryChange: (String) -> Unit,
    val listState: LazyListState,
    val accountAvatar: String?,
    val accountSubtitle: String,
    val autoplay: Boolean,
    val onAutoplayChange: (Boolean) -> Unit,
    val automix: Boolean,
    val onAutomixChange: (Boolean) -> Unit,
    val automixOnSkip: Boolean,
    val onAutomixOnSkipChange: (Boolean) -> Unit,
    val automixPerformance: DesktopAutomixPerformanceMode,
    val onAutomixPerformanceChange: (DesktopAutomixPerformanceMode) -> Unit,
    val automixPhraseBars: Int,
    val onAutomixPhraseBarsChange: (Int) -> Unit,
    val autoMixArtTransition: Boolean,
    val onAutoMixArtTransitionChange: (Boolean) -> Unit,
    val autoMixMiniArtTransition: Boolean,
    val onAutoMixMiniArtTransitionChange: (Boolean) -> Unit,
    val showBestPart: Boolean,
    val onShowBestPartChange: (Boolean) -> Unit,
    val showTotalDuration: Boolean,
    val onShowTotalDurationChange: (Boolean) -> Unit,
    val shuffle: Boolean,
    val onShuffleChange: (Boolean) -> Unit,
    val repeatMode: DesktopRepeatMode,
    val onRepeatModeChange: (DesktopRepeatMode) -> Unit,
    val playbackSpeed: Float,
    val onPlaybackSpeedChange: (Float) -> Unit,
    val crossfadeSeconds: Int,
    val onCrossfadeSecondsChange: (Int) -> Unit,
    val animatedCanvas: Boolean,
    val onAnimatedCanvasChange: (Boolean) -> Unit,
    val animatedArtistBanner: Boolean,
    val onAnimatedArtistBannerChange: (Boolean) -> Unit,
    val spotifyCanvasReady: Boolean,
    val dontRepeatSuggestions: Boolean,
    val onDontRepeatSuggestionsChange: (Boolean) -> Unit,
    val filterNonMusicAudio: Boolean,
    val onFilterNonMusicAudioChange: (Boolean) -> Unit,
    val onChooseLocalMusicFolder: (onChosen: () -> Unit) -> Unit,
    val onLocalMusicFolderChanged: () -> Unit,
    val syncedLyrics: Boolean,
    val onSyncedLyricsChange: (Boolean) -> Unit,
    val lyricsBlur: Boolean,
    val onLyricsBlurChange: (Boolean) -> Unit,
    val enabledLyricsSources: List<String>,
    val showNerdStats: Boolean,
    val onShowNerdStatsChange: (Boolean) -> Unit,
    val fullBleedArtwork: Boolean,
    val onFullBleedArtworkChange: (Boolean) -> Unit,
    val legacyMeshGradient: Boolean,
    val onLegacyMeshGradientChange: (Boolean) -> Unit,
    val trayIconEnabled: Boolean,
    val onTrayIconChange: (Boolean) -> Unit,
    val closeToTray: Boolean,
    val onCloseToTrayChange: (Boolean) -> Unit,
    val spatialAudio: Boolean,
    val onSpatialAudioChange: (Boolean) -> Unit,
    val dolbyAtmos: Boolean,
    val onDolbyAtmosChange: (Boolean) -> Unit,
    val skipSilence: Boolean,
    val onSkipSilenceChange: (Boolean) -> Unit,
    val smartVersionAlignment: Boolean,
    val onSmartVersionAlignmentChange: (Boolean) -> Unit,
    val outputPrecision: String,
    val onOutputPrecisionChange: (String) -> Unit,
    val outputSummary: String,
    val downloadQuality: String,
    val onDownloadQualityChange: (String) -> Unit,
    val downloadAutoSwitch: Boolean,
    val onDownloadAutoSwitchChange: (Boolean) -> Unit,
    val autoDownloadLiked: Boolean,
    val onAutoDownloadLikedChange: (Boolean) -> Unit,
    val audioQuality: DesktopAudioQuality,
    val onAudioQualityChange: (DesktopAudioQuality) -> Unit,
    val sleepTimerMinutes: Int?,
    val sleepAfterTrack: Boolean,
    val sleepRemainingMs: Long?,
    val sourceConfigs: List<DesktopSourceConfig>,
    val sourceStatus: Map<String, String>,
    val onSourceEnabledChange: (DesktopSourceConfig, Boolean) -> Unit,
    val onSaveSource: (DesktopSourceConfig) -> Unit,
    val onRemoveSource: (DesktopSourceConfig) -> Unit,
    val onMoveSource: (DesktopSourceConfig, Int) -> Unit,
    val onTestSource: (DesktopSourceConfig) -> Unit,
    val onNavigate: (DesktopSettingsPage) -> Unit,
    val onBack: () -> Unit,
)

private enum class SettingsHubCategory(
    val page: DesktopSettingsPage,
    val icon: ImageVector,
    val key: String,
    val fallbackTitle: String,
) {
    DOWNLOADS(DesktopSettingsPage.DOWNLOADS, BitChordIcons.Download, "download_channel_name", "Downloads"),
    PLAYBACK(DesktopSettingsPage.PLAYBACK, Icons.Rounded.PlayCircle, "playback", "Playback"),
    APPEARANCE(DesktopSettingsPage.APPEARANCE, Icons.Rounded.Computer, "appearance", "Appearance"),
    PERFORMANCE(DesktopSettingsPage.PERFORMANCE, Icons.Rounded.Bolt, "performance", "Performance"),
    LYRICS(DesktopSettingsPage.LYRICS, BitChordIcons.LyricsQuote, "open_lyrics", "Lyrics"),
    LOCAL_MUSIC(DesktopSettingsPage.LOCAL_MUSIC, BitChordIcons.Library, "local_music", "Local Music"),
    STORAGE(DesktopSettingsPage.STORAGE, Icons.Rounded.Storage, "storage", "Storage"),
    BACKUP_AND_RESTORE(DesktopSettingsPage.BACKUP_AND_RESTORE, Icons.Rounded.Backup, "d_backup_restore", "Backup and Restore"),
    MISCELLANEOUS(DesktopSettingsPage.MISCELLANEOUS, Icons.Rounded.Tune, "miscellaneous", "Miscellaneous"),
    LANGUAGE(DesktopSettingsPage.LANGUAGE, Icons.Rounded.Language, "language", "Language"),
}

internal class SettingsSearchFilter(
    query: String,
    val inPage: Boolean = false,
    val pageTitle: String? = null,
) {
    private val needle = query.trim()
    val isSearching: Boolean get() = needle.isNotEmpty()
    var anyMatch = false
        private set

    fun matches(vararg keywords: String?): Boolean {
        val hit = needle.isEmpty() || keywords.any { it?.contains(needle, ignoreCase = true) == true }
        if (hit) anyMatch = true
        return hit
    }
}

internal class SettingsCardScope(
    private val search: SettingsSearchFilter,
    private val header: String?,
) {
    class Entry(val divided: Boolean, val content: @Composable () -> Unit)

    val entries = mutableListOf<Entry>()

    fun row(
        vararg keywords: String?,
        divided: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        if (search.matches(header, *keywords)) entries += Entry(divided, content)
    }
}

@Composable
internal inline fun DesktopSearchableGroup(
    search: SettingsSearchFilter,
    header: String? = null,
    footer: String? = null,
    topSpacing: Dp = 20.dp,
    content: @Composable SettingsCardScope.() -> Unit,
) {
    val scope = SettingsCardScope(search, header)
    scope.content()
    if (scope.entries.isEmpty()) return
    val suppressHeader = header != null &&
        search.inPage &&
        search.pageTitle != null &&
        header.equals(search.pageTitle, ignoreCase = true)
    DesktopGroupedCard(
        header = header.takeUnless { suppressHeader },
        footer = footer,
        topSpacing = if (suppressHeader) 4.dp else topSpacing,
    ) {
        scope.entries.forEachIndexed { index, entry ->
            when {
                index > 0 && entry.divided -> DesktopGroupedDivider()
                index == 0 && !entry.divided -> Spacer(Modifier.height(10.dp))
            }
            CompositionLocalProvider(LocalDesktopSubRowStandalone provides entry.divided) {
                entry.content()
            }
        }
    }
}

/** Handles `MAIN`, category pages, and choice sub-pages using mobile 1.10.0 grouped layout. */
@Composable
internal fun DesktopSettingsRouter(
    page: DesktopSettingsPage,
    state: DesktopSettingsUiState,
) {
    val bitPerfectMode by DesktopBitPerfect.mode.collectAsState()
    val bitPerfectStatus by DesktopBitPerfect.status.collectAsState()
    val bitPerfectReady by DesktopBitPerfect.ready.collectAsState()
    val convertForLimitedDac by DesktopBitPerfect.convertForLimitedDac.collectAsState()
    val bitPerfectVolumeMode by DesktopBitPerfect.volumeMode.collectAsState()
    val party by DesktopListenTogether.state.collectAsState()
    val changes by DesktopAudioDevices.changes.collectAsState()
    val bitPerfectSupported = remember(changes) { DesktopBitPerfect.isSupportedOnHost() }

    var editingSource by remember { mutableStateOf<DesktopSourceConfig?>(null) }
    var pendingConfirmBitPerfect by remember { mutableStateOf<DesktopBitPerfectMode?>(null) }
    var pendingConfirmPerformance by remember { mutableStateOf(false) }

    val sourceProbeKey = state.sourceConfigs
        .filter { it.enabled && it.kind.needsServer && it.isComplete }
        .joinToString { "${it.id}@${it.baseUrl.hashCode()}" }
    LaunchedEffect(sourceProbeKey) {
        state.sourceConfigs
            .filter { it.enabled && it.kind.needsServer && it.isComplete }
            .forEach(state.onTestSource)
    }

    val isMain = page == DesktopSettingsPage.MAIN
    val pageTitle = settingsPageTitle(page)
    val search = SettingsSearchFilter(
        query = if (isMain) state.query else "",
        inPage = !isMain,
        pageTitle = if (isMain) null else pageTitle,
    )
    val searching = isMain && state.query.isNotBlank()
    fun showCategory(target: DesktopSettingsPage) = page == target || searching

    val mainListState = state.listState
    val subListState = rememberLazyListState()
    LaunchedEffect(page) {
        if (!isMain) subListState.scrollToItem(0)
    }

    DesktopSettingsPageFrame {
        Column(Modifier.fillMaxSize()) {
            DesktopSettingsTopHeader(
                title = settingsPageTitle(page),
                badge = if (page == DesktopSettingsPage.SOURCES) DesktopStrings["d_ext_beta_badge", "BETA"] else null,
                isMain = isMain,
                query = state.query,
                onQueryChange = state.onQueryChange,
                onBack = state.onBack,
            )

            val activeSettingsListState = if (isMain) mainListState else subListState
            DesktopScrollableListBox(
                state = activeSettingsListState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 32.dp),
            ) {
            LazyColumn(
                state = activeSettingsListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 32.dp),
            ) {
                if (isMain) {
                    item(key = "main_account") {
                        DesktopSearchableGroup(search, topSpacing = 4.dp) {
                            val accountTitle = DesktopStrings["account_integrations", "Account & integrations"]
                            row(accountTitle, "scrobbling", "last.fm", "listenbrainz", "spotify", "discord", "rich presence", "rpc", "status", "activity", "token") {
                                DesktopSettingsRow(
                                    icon = Icons.Rounded.Person,
                                    iconContent = state.accountAvatar?.let { avatarUrl ->
                                        {
                                            DesktopArtwork(
                                                url = avatarUrl,
                                                modifier = Modifier.size(DesktopIconSize).clip(CircleShape),
                                                px = 64,
                                            )
                                        }
                                    },
                                    title = accountTitle,
                                    subtitle = state.accountSubtitle,
                                    onClick = { state.onNavigate(DesktopSettingsPage.INTEGRATIONS) },
                                )
                            }
                            val listenTitle = DesktopStrings["listen_together", "Listen together"]
                            row(listenTitle, "jam", "party", "sync", "tunnel", "cloudflare") {
                                DesktopSettingsRow(
                                    icon = Icons.Rounded.Groups,
                                    title = listenTitle,
                                    subtitle = party.code?.let {
                                        DesktopStrings.format("listen_together_in_party", it, fallback = "In party · %1\$s")
                                    } ?: DesktopStrings["listen_together_create_subtitle", "Start a party and share the code."],
                                    badge = party.members.takeIf { party.inParty && it.size > 1 }?.size?.toString(),
                                    onClick = { state.onNavigate(DesktopSettingsPage.LISTEN_TOGETHER) },
                                )
                            }
                        }
                    }

                    item(key = "main_quality") {
                        val activeSourcesSummary = remember(state.sourceConfigs, state.audioQuality) {
                            val active = state.sourceConfigs.inSourceOrder()
                                .filter { it.enabled && state.audioQuality.permits(it.kind) }
                                .map { it.displayName }
                            val installedExts = if (state.audioQuality.permits(DesktopSourceKind.CUSTOM_MODULE)) {
                                DesktopExtensionSource.enabledExtensions()
                                    .map { it.displayName }
                            } else {
                                emptyList()
                            }
                            val combined = active + installedExts
                            if (combined.isEmpty()) DesktopStrings["source_none", "None"]
                            else combined.joinToString(" · ")
                        }
                        DesktopSearchableGroup(
                            search = search,
                            header = DesktopStrings["audio_quality", "Audio quality"],
                        ) {
                            val sourceTitle = DesktopStrings["d_sources_and_extensions", "Sources and extensions"]
                            row(sourceTitle, "sources", "extensions", "addon", "module", "sflx", "jiosaavn", "lossless") {
                                DesktopSettingsRow(
                                    icon = Icons.Rounded.Extension,
                                    title = sourceTitle,
                                    badge = DesktopStrings["d_ext_beta_badge", "BETA"],
                                    subtitle = activeSourcesSummary,
                                    onClick = { state.onNavigate(DesktopSettingsPage.SOURCES) },
                                )
                            }
                            val qualityTitle = DesktopStrings["audio_quality", "Audio quality"]
                            row(qualityTitle, "auto", "bitrate", "lossless", "high", "medium", "low") {
                                DesktopSettingsRow(
                                    icon = Icons.Rounded.HighQuality,
                                    title = qualityTitle,
                                    subtitle = state.audioQuality.detail,
                                    value = state.audioQuality.label,
                                    onClick = { state.onNavigate(DesktopSettingsPage.CHOICE_AUDIO_QUALITY) },
                                )
                            }
                            val atmosTitle = DesktopStrings["dolby_atmos", "Dolby Atmos"]
                            row(atmosTitle, "atmos", "surround", "eac3") {
                                DesktopBypassedByBitPerfect(bitPerfectReady) {
                                    DesktopSettingsRow(
                                        iconPainter = painterResource(SharedRes.drawable.ic_dolby_atmos),
                                        title = atmosTitle,
                                        subtitle = if (DesktopCodecs.supportsDolbyAtmos) {
                                            DesktopStrings["d_dolby_atmos_subtitle", "Prefer immersive mix and decode E-AC-3 with FFmpeg"]
                                        } else {
                                            DesktopStrings["dolby_atmos_unavailable", "This device can't play Atmos, so these songs play in their usual version"]
                                        },
                                        enabled = DesktopCodecs.supportsDolbyAtmos,
                                        trailing = {
                                            Switch(
                                                checked = state.dolbyAtmos && DesktopCodecs.supportsDolbyAtmos,
                                                onCheckedChange = state.onDolbyAtmosChange,
                                                enabled = DesktopCodecs.supportsDolbyAtmos,
                                                colors = desktopSwitchColors(),
                                            )
                                        },
                                        onClick = {
                                            if (DesktopCodecs.supportsDolbyAtmos) state.onDolbyAtmosChange(!state.dolbyAtmos)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (!searching) {
                        item(key = "main_categories") {
                            DesktopGroupedCard {
                                SettingsHubCategory.entries.forEachIndexed { index, cat ->
                                    if (index > 0) DesktopGroupedDivider()
                                    DesktopSettingsRow(
                                        icon = cat.icon,
                                        title = DesktopStrings[cat.key, cat.fallbackTitle],
                                        value = when (cat) {
                                            SettingsHubCategory.PLAYBACK ->
                                                if (bitPerfectReady && bitPerfectStatus.active) "Bit-Perfect" else null
                                            SettingsHubCategory.PERFORMANCE ->
                                                if (DesktopAppearanceSettings.highPerformanceMode.collectAsState().value) {
                                                    "${DesktopAppearanceSettings.performanceRefreshRate.collectAsState().value} Hz"
                                                } else null
                                            SettingsHubCategory.BACKUP_AND_RESTORE -> {
                                                val drive by DesktopDriveBackup.settings.collectAsState()
                                                if (drive.connected) drive.accountEmail else null
                                            }
                                            SettingsHubCategory.LANGUAGE -> DesktopStrings.languageLabel()
                                            else -> null
                                        },
                                        onClick = { state.onNavigate(cat.page) },
                                    )
                                }
                            }
                        }
                    }
                }

                if (showCategory(DesktopSettingsPage.SOURCES)) {
                    desktopSettingsSourcesSection(search, state) { editingSource = it }
                }
                if (showCategory(DesktopSettingsPage.DOWNLOADS)) {
                    desktopSettingsDownloadsSection(search, state)
                }
                if (showCategory(DesktopSettingsPage.PLAYBACK)) {
                    desktopSettingsPlaybackSection(
                        search = search,
                        state = state,
                        bitPerfectMode = bitPerfectMode,
                        bitPerfectStatus = bitPerfectStatus,
                        bitPerfectReady = bitPerfectReady,
                        bitPerfectSupported = bitPerfectSupported,
                        convertForLimitedDac = convertForLimitedDac,
                        bitPerfectVolumeMode = bitPerfectVolumeMode,
                    )
                }
                if (showCategory(DesktopSettingsPage.APPEARANCE)) {
                    desktopSettingsAppearanceSection(search, state, searching)
                }
                if (showCategory(DesktopSettingsPage.PERFORMANCE)) {
                    desktopSettingsPerformanceSection(search, state) { pendingConfirmPerformance = true }
                }
                if (showCategory(DesktopSettingsPage.LYRICS)) {
                    desktopSettingsLyricsSection(search, state)
                }
                if (showCategory(DesktopSettingsPage.LOCAL_MUSIC)) {
                    desktopSettingsLocalMusicSection(search, state)
                }
                if (showCategory(DesktopSettingsPage.STORAGE)) {
                    desktopSettingsStorageSection(search)
                }
                if (searching) {
                    desktopSettingsBackupSearchSection(search, state)
                }
                if (showCategory(DesktopSettingsPage.MISCELLANEOUS)) {
                    desktopSettingsMiscSection(search, state)
                }
                desktopSettingsLanguageSection(page, searching, search, state)
                desktopSettingsChoiceSubPage(
                    page = page,
                    state = state,
                    bitPerfectMode = bitPerfectMode,
                    bitPerfectSupported = bitPerfectSupported,
                    onPendingConfirmBitPerfect = { pendingConfirmBitPerfect = it },
                )

                if (isMain) {
                    item(key = "main_about") {
                        DesktopSearchableGroup(
                            search = search,
                            header = DesktopStrings["d_about", "About & Updates"],
                        ) {
                            val updTitle = DesktopStrings["d_updates_system_info", "Updates & System Info"]
                            val autoUpdateState by DesktopAutoUpdater.state.collectAsState()
                            val updSubtitle = when (val st = autoUpdateState) {
                                is DesktopAutoUpdateState.ReadyToApply -> DesktopStrings.format(
                                    "d_update_ready_desc",
                                    st.version,
                                    fallback = "BitChord v%1\$s has been downloaded and verified. Restart to apply now.",
                                )
                                is DesktopAutoUpdateState.Downloading -> DesktopStrings["d_downloading_update", "Downloading update…"]
                                else -> DesktopStrings.format(
                                    "d_settings_version_summary",
                                    DesktopSystemInfo.appVersion,
                                    DesktopSystemInfo.installType.label,
                                    fallback = "Version %1\$s (%2\$s) · Check updates & install method",
                                )
                            }
                            row(updTitle, "version", "updates", "system info", "install") {
                                DesktopSettingsRow(
                                    icon = Icons.Rounded.SystemUpdate,
                                    title = updTitle,
                                    subtitle = updSubtitle,
                                    onClick = { state.onNavigate(DesktopSettingsPage.UPDATES) },
                                )
                            }
                            val maintainerTitle = DesktopStrings["d_maintainer_credit_title", "BitChord Desktop by efzynx"]
                            row(maintainerTitle, "efzynx", "efzyn", "maintainer", "author", "credit", "donate", "ko-fi", "support", "kushagra") {
                                DesktopSettingsRow(
                                    icon = Icons.Rounded.Favorite,
                                    title = maintainerTitle,
                                    subtitle = DesktopStrings[
                                        "d_maintainer_credit_desc",
                                        "Community desktop port by efzynx, based on BitChord by Kushagra Singh. Support development on Ko-fi.",
                                    ],
                                    onClick = { DesktopExternalLinks.open("https://ko-fi.com/efzynx") },
                                    trailing = {
                                        DesktopGlassPillButton(
                                            text = DesktopStrings["d_support_on_kofi", "Support on Ko-fi"],
                                            accent = true,
                                            onClick = { DesktopExternalLinks.open("https://ko-fi.com/efzynx") },
                                        )
                                    },
                                )
                            }
                        }
                    }

                    if (searching && !search.anyMatch) {
                        item(key = "search_empty") {
                            Text(
                                text = DesktopStrings.format(
                                    "settings_search_empty",
                                    state.query.trim(),
                                    fallback = "No settings match “%1\$s”",
                                ),
                                color = DesktopSecondary,
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
                            )
                        }
                    } else if (!searching) {
                        item(key = "main_footer") {
                            DesktopSettingsFooter(
                                onLicenses = { state.onNavigate(DesktopSettingsPage.LICENSES) },
                                onUpdates = { state.onNavigate(DesktopSettingsPage.UPDATES) },
                            )
                        }
                    }
                }
            }
            }
        }
    }

    pendingConfirmBitPerfect?.let { picked ->
        DesktopDialogPanel(
            onDismiss = { pendingConfirmBitPerfect = null },
            maxWidth = 440,
            popup = true,
        ) {
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Text(
                    text = DesktopStrings["bit_perfect_confirm_title", "Turn on bit-perfect output?"],
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopInk,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = DesktopStrings[
                        "bit_perfect_confirm_message",
                        "The DAC gets the music at full scale, and BitChord's volume bar is bypassed while active. Lower your amplifier, speakers, or headphones before playing.",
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
                        onClick = { pendingConfirmBitPerfect = null },
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["d_turn_on", "Turn on"],
                        accent = true,
                        onClick = {
                            DesktopBitPerfect.setMode(picked)
                            pendingConfirmBitPerfect = null
                            state.onBack()
                        },
                    )
                }
            }
        }
    }

    if (pendingConfirmPerformance) {
        DesktopDialogPanel(
            onDismiss = { pendingConfirmPerformance = false },
            maxWidth = 440,
            popup = true,
        ) {
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Text(
                    text = DesktopStrings["d_enable_high_performance_title", "Enable high performance mode?"],
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopInk,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = DesktopStrings[
                        "d_enable_high_performance_confirmation",
                        "High performance mode enables full animations, dynamic blur, and higher frame pacing. This uses more CPU and GPU power on laptops.",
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
                        text = DesktopStrings["not_yet", "Not yet"],
                        onClick = { pendingConfirmPerformance = false },
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["enable", "Enable"],
                        accent = true,
                        onClick = {
                            DesktopAppearanceSettings.setHighPerformanceMode(true)
                            pendingConfirmPerformance = false
                        },
                    )
                }
            }
        }
    }

    editingSource?.let { config ->
        if (config.kind == DesktopSourceKind.OPENSUBSONIC) {
            DesktopOpenSubsonicEditorDialog(
                config = config,
                configuredSources = state.sourceConfigs,
                isNew = state.sourceConfigs.none { it.id == config.id },
                status = state.sourceStatus[config.id],
                onDismiss = { editingSource = null },
                onSave = {
                    state.onSaveSource(it)
                    editingSource = null
                },
                onRemove = {
                    state.onRemoveSource(config)
                    editingSource = null
                },
                onTest = state.onTestSource,
            )
        } else {
            DesktopSourceEditorDialog(
                config = config,
                configuredSources = state.sourceConfigs,
                isNew = state.sourceConfigs.none { it.id == config.id },
                status = state.sourceStatus[config.id],
                onDismiss = { editingSource = null },
                onSave = {
                    state.onSaveSource(it)
                    editingSource = null
                },
                onRemove = {
                    state.onRemoveSource(config)
                    editingSource = null
                },
                onTest = state.onTestSource,
            )
        }
    }
}
