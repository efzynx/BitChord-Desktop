package com.music.bitchord.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.PillSegmentedControl
import com.music.bitchord.ui.icons.BitChordIcons
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun LazyListScope.desktopSettingsSourcesSection(
    search: SettingsSearchFilter,
    state: DesktopSettingsUiState,
    onEditSource: (DesktopSourceConfig) -> Unit,
) {
    item(key = "cat_sources") {
        val header = DesktopStrings["sources_order_header", "Sources · tried in this order"]
        val userAddedIds = state.sourceConfigs.inSourceOrder()
            .filter(DesktopSourceConfig::isUserAdded)
            .map(DesktopSourceConfig::id)
        DesktopSearchableGroup(
            search = search,
            header = header,
            footer = DesktopStrings["d_sources_footer", "Lossless add-ons are tried in order above JioSaavn and YouTube Music when quality allows."],
        ) {
            state.sourceConfigs.inSourceOrder().forEach { config ->
                row(config.displayName, config.kind.detail, "source", "addon", "module", "opensubsonic", "subsonic", "navidrome") {
                    Box(Modifier.padding(horizontal = DesktopRowPaddingH)) {
                        DesktopSourceSettingsRow(
                            position = state.sourceConfigs.inSourceOrder().indexOf(config) + 1,
                            config = config,
                            status = state.sourceStatus[config.id],
                            skippedByQuality = config.enabled && !state.audioQuality.permits(config.kind),
                            onEdit = if (config.kind.needsServer) {
                                { onEditSource(config) }
                            } else null,
                            onToggle = if (config.kind == DesktopSourceKind.YOUTUBE) {
                                null
                            } else {
                                { state.onSourceEnabledChange(config, it) }
                            },
                            onMoveUp = if (userAddedIds.indexOf(config.id) > 0) {
                                { state.onMoveSource(config, -1) }
                            } else null,
                            onMoveDown = if (userAddedIds.indexOf(config.id) in 0 until userAddedIds.lastIndex) {
                                { state.onMoveSource(config, 1) }
                            } else null,
                        )
                    }
                }
            }
            row(DesktopStrings["d_add_source", "Add a source"], "addon", "module") {
                DesktopSettingsRow(
                    icon = BitChordIcons.Plus,
                    title = DesktopStrings["d_add_source", "Add a source"],
                    subtitle = DesktopSourceKind.ADDON.detail,
                    onClick = {
                        onEditSource(
                            DesktopSourceConfig(
                                id = UUID.randomUUID().toString(),
                                kind = DesktopSourceKind.ADDON,
                            ),
                        )
                    },
                )
            }
            val addSubsonicTitle = DesktopStrings["d_add_opensubsonic", "Add OpenSubsonic server"]
            row(addSubsonicTitle, "opensubsonic", "subsonic", "navidrome", "gonic", "airsonic") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Dns,
                    title = addSubsonicTitle,
                    subtitle = DesktopStrings[
                        "d_add_opensubsonic_subtitle",
                        "Navidrome, Gonic, Airsonic — full search, artist/album browse, Home shelves, and lossless streaming",
                    ],
                    onClick = {
                        onEditSource(
                            DesktopSourceConfig(
                                id = UUID.randomUUID().toString(),
                                kind = DesktopSourceKind.OPENSUBSONIC,
                            ),
                        )
                    },
                )
            }
            val streamPrimaryTitle = DesktopStrings["d_stream_primary_youtube", "YouTube Music primary stream"]
            row(streamPrimaryTitle, "stream", "youtube", "primary") {
                val persistence = remember { DesktopPersistence() }
                var primaryYouTube by remember { mutableStateOf(persistence.streamPrimaryYouTube()) }
                DesktopSettingsRow(
                    icon = Icons.Rounded.PlayCircle,
                    title = streamPrimaryTitle,
                    subtitle = DesktopStrings[
                        "d_stream_primary_youtube_subtitle",
                        "Stream directly from YouTube Music; choose installed platforms and formats when downloading",
                    ],
                    trailing = {
                        Switch(
                            checked = primaryYouTube,
                            onCheckedChange = { checked ->
                                primaryYouTube = checked
                                persistence.setStreamPrimaryYouTube(checked)
                            },
                            colors = desktopSwitchColors(),
                        )
                    },
                )
            }
        }
    }
    item(key = "cat_byo_extensions_entry") {
        val persistence = remember { DesktopPersistence() }
        val repoCount = remember(state.sourceConfigs) { persistence.extensionRepoUrls().size }
        val installedCount = remember(state.sourceConfigs) { DesktopExtensionSource.installedExtensions().size }
        val betaBadge = DesktopStrings["d_ext_beta_badge", "BETA"]
        val extTitle = DesktopStrings["d_extensions_title", "Extensions"]
        val extSubtitle = when {
            repoCount > 0 || installedCount > 0 -> DesktopStrings.format(
                "d_extensions_entry_summary",
                repoCount,
                installedCount,
                fallback = "%1\$d repositories · %2\$d installed",
            )
            else -> DesktopStrings[
                "d_extensions_entry_empty",
                "Add extension repositories or local .sflx packages",
            ]
        }
        DesktopSearchableGroup(
            search = search,
            header = extTitle,
        ) {
            row(extTitle, "extension", "mornye", "sflx", "repository", "registry", "qobuz", "tidal", "spotify", "apple music", "deezer") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Extension,
                    title = extTitle,
                    badge = betaBadge,
                    subtitle = extSubtitle,
                    onClick = { state.onNavigate(DesktopSettingsPage.EXTENSIONS) },
                )
            }
        }
    }
}

internal fun LazyListScope.desktopSettingsDownloadsSection(
    search: SettingsSearchFilter,
    state: DesktopSettingsUiState,
) {
    item(key = "cat_downloads") {
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["download_channel_name", "Downloads"],
            footer = DesktopStrings[
                "d_downloads_section_footer",
                "Downloads save to your BitChord music folder for offline playback. Auto-switch provider lets BitChord change sources or queue batch downloads without asking first.",
            ],
        ) {
            val dlTitle = DesktopStrings["download_quality", "Download quality"]
            row(dlTitle, "offline", "lossless", "download") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Download,
                    title = dlTitle,
                    subtitle = DesktopStrings[
                        "d_download_quality_desc",
                        "Auto tries Lossless first and steps down automatically. Other choices stay strict to that quality tier.",
                    ],
                    value = downloadQualityLabel(state.downloadQuality),
                    onClick = { state.onNavigate(DesktopSettingsPage.CHOICE_DOWNLOAD_QUALITY) },
                )
            }
            val autoSwitchTitle = DesktopStrings["d_download_auto_switch_title", "Auto-switch download provider"]
            row(autoSwitchTitle, "auto switch", "fallback", "provider", "source", "download") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.SwapHoriz,
                    title = autoSwitchTitle,
                    subtitle = DesktopStrings[
                        "d_download_auto_switch_desc",
                        "Automatically switch to other installed extensions or sources when a provider fails, is unavailable, or lacks a track. Turn off to pick one provider before Download All.",
                    ],
                    trailing = {
                        Switch(
                            checked = state.downloadAutoSwitch,
                            onCheckedChange = state.onDownloadAutoSwitchChange,
                            colors = desktopSwitchColors(),
                        )
                    },
                    onClick = { state.onDownloadAutoSwitchChange(!state.downloadAutoSwitch) },
                )
            }
            val includeLyricsTitle = DesktopStrings["d_download_include_lyrics_title", "Include lyrics in lossless downloads"]
            row(includeLyricsTitle, "lyrics", "lrc", "lossless", "flac", "alac", "embed", "download") {
                DesktopSettingsRow(
                    icon = BitChordIcons.LyricsQuote,
                    title = includeLyricsTitle,
                    subtitle = DesktopStrings[
                        "d_download_include_lyrics_desc",
                        "Fetch and embed synced lyrics when downloading lossless tracks (FLAC, ALAC, WAV)",
                    ],
                    trailing = {
                        Switch(
                            checked = state.downloadIncludeLyrics,
                            onCheckedChange = state.onDownloadIncludeLyricsChange,
                            colors = desktopSwitchColors(),
                        )
                    },
                    onClick = { state.onDownloadIncludeLyricsChange(!state.downloadIncludeLyrics) },
                )
            }
            val autoDlTitle = DesktopStrings["d_auto_download_liked_title", "Auto-download liked songs"]
            row(autoDlTitle, "liked", "offline") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Favorite,
                    title = autoDlTitle,
                    subtitle = DesktopStrings["d_auto_download_liked_desc", "Automatically download songs when added to your liked songs"],
                    trailing = {
                        Switch(
                            checked = state.autoDownloadLiked,
                            onCheckedChange = state.onAutoDownloadLikedChange,
                            colors = desktopSwitchColors(),
                        )
                    },
                    onClick = { state.onAutoDownloadLikedChange(!state.autoDownloadLiked) },
                )
            }
        }
    }
}

internal fun LazyListScope.desktopSettingsPlaybackSection(
    search: SettingsSearchFilter,
    state: DesktopSettingsUiState,
    bitPerfectMode: DesktopBitPerfectMode,
    bitPerfectStatus: DesktopBitPerfectStatus,
    bitPerfectReady: Boolean,
    bitPerfectSupported: Boolean,
    convertForLimitedDac: Boolean,
    bitPerfectVolumeMode: DesktopBitPerfectVolumeMode,
) {
    item(key = "cat_playback_output") {
        var dacOptionsOpen by remember { mutableStateOf(false) }
        var stabilityOpen by remember { mutableStateOf(false) }
        val bufferMs by DesktopAudioStability.bufferMs.collectAsState()
        val realtimePriority by DesktopAudioStability.realtimePriority.collectAsState()
        val wasapiMode by DesktopAudioStability.wasapiMode.collectAsState()
        val footer = if (bitPerfectReady) {
            DesktopStrings[
                "bit_perfect_bypassed_footer",
                "Bit-perfect output is ready, so the faded settings are bypassed and Dolby Atmos versions aren't requested. They work again when the DAC is disconnected or the mode is off.",
            ]
        } else {
            DesktopStrings.format("d_playing_at_summary", state.outputSummary, fallback = "Playing at %1\$s")
        }
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["playback", "Playback"],
            footer = footer,
        ) {
            val bpTitle = DesktopStrings["bit_perfect_output", "Bit-perfect output"]
            row(bpTitle, "bit perfect", "bit-perfect", "dac", "alsa", "wasapi", "exclusive", "usb") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = bpTitle,
                    subtitle = desktopBitPerfectSubtitle(bitPerfectMode, bitPerfectStatus, bitPerfectSupported),
                    value = desktopBitPerfectModeLabel(bitPerfectMode),
                    badge = if (bitPerfectStatus.active && bitPerfectStatus.exact) "EXACT" else null,
                    onClick = { state.onNavigate(DesktopSettingsPage.CHOICE_BIT_PERFECT) },
                )
            }
            if (bitPerfectMode.isEnabled && bitPerfectSupported) {
                val convTitle = DesktopStrings["convert_for_limited_dac", "Convert for lower-spec DACs"]
                val fixedVolTitle = DesktopStrings["bit_perfect_fixed_volume", "Fixed 100% volume (0 dB)"]
                row(
                    DesktopStrings["d_dac_options_title", "DAC & conversion options"],
                    convTitle, fixedVolTitle,
                    "convert", "resample", "dac", "volume", "fixed", "100%", "0 db", "hardware", "bitperfect",
                    divided = false,
                ) {
                    DesktopExpandableSubBranch(
                        title = DesktopStrings["d_dac_options_title", "DAC & conversion options"],
                        expanded = dacOptionsOpen || search.isSearching,
                        onToggleExpand = { dacOptionsOpen = !dacOptionsOpen },
                    ) {
                        DesktopSettingsSubRow(
                            title = convTitle,
                            subtitle = DesktopStrings[
                                "convert_for_limited_dac_subtitle",
                                "Converts tracks above your DAC's limit to its highest format. Tracks may take longer to start and won't be bit-perfect to the original.",
                            ],
                            checked = convertForLimitedDac,
                            onCheckedChange = DesktopBitPerfect::setConvertForLimitedDac,
                            insetStart = 0.dp,
                            endPadding = 0.dp,
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                        DesktopSettingsSubRow(
                            title = fixedVolTitle,
                            subtitle = DesktopStrings[
                                "bit_perfect_fixed_volume_subtitle",
                                "Keeps app and DAC mixer volume locked at 100% (0 dB) for external DACs with a physical knob. Turn off to use the in-app slider for laptop or buttonless DACs.",
                            ],
                            checked = bitPerfectVolumeMode == DesktopBitPerfectVolumeMode.FIXED_FULL,
                            onCheckedChange = { fixed ->
                                DesktopBitPerfect.setVolumeMode(
                                    if (fixed) DesktopBitPerfectVolumeMode.FIXED_FULL else DesktopBitPerfectVolumeMode.HARDWARE_DAC,
                                )
                            },
                            insetStart = 0.dp,
                            endPadding = 0.dp,
                        )
                    }
                }
            }
            val deviceTitle = DesktopStrings["pipeline_output_device", "Output device"]
            row(deviceTitle, "audio output", "speakers", "headphones", "alsa", "wasapi") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Headphones,
                    title = deviceTitle,
                    subtitle = DesktopAudioDevices.label(),
                    onClick = { state.onNavigate(DesktopSettingsPage.AUDIO_OUTPUT) },
                )
            }
            val precTitle = DesktopStrings["d_output_precision", "Output precision"]
            row(precTitle, "pcm", "float", "16-bit", "32-bit") {
                DesktopBypassedByBitPerfect(bitPerfectReady) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Tune,
                        title = precTitle,
                        value = if (state.outputPrecision.uppercase() == "FLOAT_32") "32-bit float" else "16-bit PCM",
                        onClick = { state.onNavigate(DesktopSettingsPage.CHOICE_OUTPUT_PRECISION) },
                    )
                }
            }
            val stabilityTitle = DesktopStrings["d_audio_stability_branch", "Audio buffer & stability"]
            val realtimeTitle = DesktopStrings["d_audio_realtime_priority", "High-priority audio thread"]
            val bufferTitle = DesktopStrings["d_audio_buffer_size", "Audio buffer size"]
            val wasapiTitle = DesktopStrings["d_wasapi_mode", "WASAPI transfer mode"]
            val stabilitySummary = buildString {
                append("$bufferMs ms")
                if (DesktopPlatform.isWindows) {
                    append(" · ")
                    append(
                        if (wasapiMode.isEventDriven) {
                            DesktopStrings["d_wasapi_mode_event", "Event-Driven"]
                        } else {
                            DesktopStrings["d_wasapi_mode_push", "Push (Stable)"]
                        },
                    )
                }
            }
            row(
                stabilityTitle,
                realtimeTitle,
                bufferTitle,
                wasapiTitle,
                "buffer", "latency", "crackling", "stutter", "mmcss", "pro audio", "wasapi", "push", "event", "priority", "alsa", "xrun",
                divided = false,
            ) {
                DesktopExpandableSubBranch(
                    title = stabilityTitle,
                    subtitle = DesktopStrings[
                        "d_audio_stability_branch_subtitle",
                        "Thread priority, buffer size, and driver transfer mode",
                    ],
                    value = stabilitySummary,
                    expanded = stabilityOpen || search.isSearching,
                    onToggleExpand = { stabilityOpen = !stabilityOpen },
                ) {
                    DesktopSettingsSubRow(
                        title = realtimeTitle,
                        subtitle = if (DesktopPlatform.isWindows) {
                            DesktopStrings[
                                "d_audio_realtime_priority_windows",
                                "Uses Windows MMCSS Pro Audio and high-resolution timing to prevent crackles",
                            ]
                        } else {
                            DesktopStrings[
                                "d_audio_realtime_priority_linux",
                                "Elevates the audio render thread priority to reduce xruns and stuttering",
                            ]
                        },
                        checked = realtimePriority,
                        onCheckedChange = DesktopAudioStability::setRealtimePriority,
                        insetStart = 0.dp,
                        endPadding = 0.dp,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                    var pendingBufferMs by remember(bufferMs) { mutableIntStateOf(bufferMs) }
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(bufferTitle, style = MaterialTheme.typography.bodyLarge, color = DesktopInk)
                                Text(
                                    text = DesktopStrings[
                                        "d_audio_buffer_size_subtitle",
                                        "Larger buffers (100–200 ms) resist CPU spikes and GC pauses; smaller buffers reduce seek delay",
                                    ],
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopSecondary,
                                )
                            }
                            Text(
                                text = "$pendingBufferMs ms",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DesktopAccent,
                            )
                        }
                        DesktopBareSlider(
                            value = pendingBufferMs.toFloat(),
                            onValueChange = { raw ->
                                pendingBufferMs = DesktopAudioStability.normalizeBufferMs(raw.roundToInt())
                            },
                            onValueChangeFinished = {
                                DesktopAudioStability.setBufferMs(pendingBufferMs)
                            },
                            valueRange = DesktopAudioStability.MIN_BUFFER_MS.toFloat()..DesktopAudioStability.MAX_BUFFER_MS.toFloat(),
                            steps = ((DesktopAudioStability.MAX_BUFFER_MS - DesktopAudioStability.MIN_BUFFER_MS) /
                                DesktopAudioStability.STEP_BUFFER_MS) - 1,
                        )
                    }
                    if (DesktopPlatform.isWindows) {
                        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column {
                                Text(wasapiTitle, style = MaterialTheme.typography.bodyLarge, color = DesktopInk)
                                Text(
                                    text = DesktopStrings[
                                        "d_wasapi_mode_subtitle",
                                        "Push is more resilient to JVM pauses; Event-Driven follows hardware DAC interrupts directly",
                                    ],
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopSecondary,
                                )
                            }
                            val modes = listOf(DesktopWasapiMode.PUSH, DesktopWasapiMode.EVENT)
                            val modeLabels = listOf(
                                DesktopStrings["d_wasapi_mode_push", "Push (Stable)"],
                                DesktopStrings["d_wasapi_mode_event", "Event-Driven"],
                            )
                            PillSegmentedControl(
                                options = modeLabels,
                                selectedIndex = modes.indexOf(wasapiMode).coerceAtLeast(0),
                                onSelect = { idx -> DesktopAudioStability.setWasapiMode(modes[idx]) },
                            )
                        }
                    }
                }
            }
        }
    }

    item(key = "cat_playback_dsp") {
        val eqOn by DesktopEqualizerSettings.enabled.collectAsState()
        val replayGainMode by DesktopReplayGain.mode.collectAsState()
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["d_effects_transitions", "Audio & transitions"],
        ) {
            if (!state.automix) {
                val cfTitle = DesktopStrings["crossfade", "Crossfade"]
                row(cfTitle, "fade", "gapless") {
                    DesktopBypassedByBitPerfect(bitPerfectReady) {
                        DesktopSettingsSliderRow(
                            icon = Icons.Rounded.GraphicEq,
                            title = cfTitle,
                            valueText = if (state.crossfadeSeconds == 0) DesktopStrings["d_off", "Off"] else "${state.crossfadeSeconds}s",
                            value = state.crossfadeSeconds.toFloat(),
                            onValueChange = { state.onCrossfadeSecondsChange(it.roundToInt()) },
                            valueRange = 0f..12f,
                            steps = 11,
                        )
                    }
                }
            }
            val amTitle = DesktopStrings["d_automix_title", "Automix"]
            row(amTitle, "crossfade", "smart fade", "mix", "automix") {
                DesktopBypassedByBitPerfect(bitPerfectReady) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Bolt,
                        title = amTitle,
                        subtitle = if (state.automix) {
                            DesktopStrings["d_automix_subtitle_on", "Calculates timing and blends transitions from the tracks"]
                        } else {
                            DesktopStrings["d_automix_subtitle_off", "Automatically calculates transition timing without a slider"]
                        },
                        trailing = {
                            Switch(
                                checked = state.automix,
                                onCheckedChange = state.onAutomixChange,
                                colors = desktopSwitchColors(),
                            )
                        },
                        onClick = { state.onAutomixChange(!state.automix) },
                    )
                    if (state.automix && state.automixPerformance != DesktopAutomixPerformanceMode.LITE) {
                        DesktopWarningCallout(
                            title = DesktopStrings["d_automix_ai_warning_title", "High resource usage notice"],
                            body = DesktopStrings[
                                "d_automix_ai_warning_body",
                                "Modes other than Lite (No AI) run AI beat analysis in the background and consume more CPU and RAM, which can cause performance drops, faster battery drain, and extra heat. Switch to Lite (No AI) on lower-spec laptops.",
                            ],
                            modifier = Modifier.padding(start = DesktopRowPaddingH, end = DesktopRowPaddingH, bottom = 12.dp),
                        )
                    }
                    if (state.automix) {
                        DesktopSettingsSubRow(
                            title = DesktopStrings["d_automix_art_transition", "Art transition"],
                            subtitle = DesktopStrings["d_automix_art_transition_desc", "Smoothly blends cover art between tracks during AutoMix"],
                            checked = state.autoMixArtTransition,
                            onCheckedChange = state.onAutoMixArtTransitionChange,
                            enabled = !bitPerfectReady,
                        )
                        DesktopSettingsSubRow(
                            title = DesktopStrings["d_automix_mini_art_transition", "Mini-player art transition"],
                            subtitle = DesktopStrings["d_automix_mini_art_transition_desc", "Shows artwork transitions in the mini-player during AutoMix"],
                            checked = state.autoMixMiniArtTransition,
                            onCheckedChange = state.onAutoMixMiniArtTransitionChange,
                            enabled = !bitPerfectReady,
                        )
                    }
                }
            }
            if (state.automix) {
                val phraseTitle = DesktopStrings["automix_phrase_length", "Automix phrase length"]
                row(phraseTitle, "bars", "8 bars", "16 bars") {
                    DesktopBypassedByBitPerfect(bitPerfectReady) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = DesktopRowPaddingH, vertical = 12.dp)) {
                            Text(phraseTitle, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                phraseBarsDetail(state.automixPhraseBars),
                                color = DesktopSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(10.dp))
                            val phraseOptions = listOf(0, 8, 16)
                            PillSegmentedControl(
                                options = phraseOptions.map(::phraseBarsLabel),
                                selectedIndex = phraseOptions.indexOf(state.automixPhraseBars).coerceAtLeast(0),
                                onSelect = { state.onAutomixPhraseBarsChange(phraseOptions[it]) },
                                enabled = !bitPerfectReady,
                            )
                        }
                    }
                }
            }
            val skipTitle = DesktopStrings["automix_on_skip", "Automix on skip"]
            row(skipTitle, "skip", "mix") {
                DesktopBypassedByBitPerfect(bitPerfectReady) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Bolt,
                        title = skipTitle,
                        subtitle = DesktopStrings["automix_on_skip_subtitle", "When you skip ahead, mix into the next song over ~15s instead of cutting"],
                        trailing = {
                            Switch(
                                checked = state.automixOnSkip,
                                onCheckedChange = state.onAutomixOnSkipChange,
                                colors = desktopSwitchColors(),
                            )
                        },
                        onClick = { state.onAutomixOnSkipChange(!state.automixOnSkip) },
                    )
                }
            }
            val perfTitle = DesktopStrings["automix_performance", "Automix performance"]
            row(perfTitle, "cpu", "analysis") {
                DesktopBypassedByBitPerfect(bitPerfectReady) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Bolt,
                        title = perfTitle,
                        subtitle = DesktopStrings["automix_performance_subtitle", "Sets how much CPU background analysis may use"],
                        value = state.automixPerformance.label(),
                        onClick = { state.onNavigate(DesktopSettingsPage.CHOICE_AUTOMIX_PERFORMANCE) },
                    )
                }
            }
            val silenceTitle = DesktopStrings["skip_silence", "Skip silence"]
            row(silenceTitle, "gaps", "silence") {
                DesktopBypassedByBitPerfect(bitPerfectReady) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = silenceTitle,
                        subtitle = DesktopStrings["d_shorten_long_gaps_rather_than_playing_them_out", "Shorten long gaps rather than playing them out"],
                        trailing = {
                            Switch(
                                checked = state.skipSilence,
                                onCheckedChange = state.onSkipSilenceChange,
                                colors = desktopSwitchColors(),
                            )
                        },
                        onClick = { state.onSkipSilenceChange(!state.skipSilence) },
                    )
                }
            }
            val alignTitle = DesktopStrings["d_smart_version_alignment", "Smart audio alignment"]
            row(alignTitle, "align", "sync", "version", "source", "offset") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Sync,
                    title = alignTitle,
                    subtitle = DesktopStrings[
                        "d_smart_version_alignment_subtitle",
                        "Align playback position when switching versions or sources",
                    ],
                    trailing = {
                        Switch(
                            checked = state.smartVersionAlignment,
                            onCheckedChange = state.onSmartVersionAlignmentChange,
                            colors = desktopSwitchColors(),
                        )
                    },
                    onClick = { state.onSmartVersionAlignmentChange(!state.smartVersionAlignment) },
                )
            }
            val spatialTitle = DesktopStrings["spatial_audio", "Spatial audio"]
            row(spatialTitle, "surround", "3d") {
                DesktopBypassedByBitPerfect(bitPerfectReady) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Speaker,
                        title = spatialTitle,
                        subtitle = DesktopStrings["spatial_audio_subtitle", "Widens stereo tracks for a more immersive feel"],
                        trailing = {
                            Switch(
                                checked = state.spatialAudio,
                                onCheckedChange = state.onSpatialAudioChange,
                                colors = desktopSwitchColors(),
                            )
                        },
                        onClick = { state.onSpatialAudioChange(!state.spatialAudio) },
                    )
                }
            }
            val eqTitle = DesktopStrings["equalizer", "Equalizer"]
            row(eqTitle, "eq", "bass", "treble", "balance") {
                DesktopBypassedByBitPerfect(bitPerfectReady) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Tune,
                        title = eqTitle,
                        subtitle = DesktopStrings["equalizer_subtitle", "Tone, seven bands and balance"],
                        value = if (eqOn) DesktopStrings["on", "On"] else DesktopStrings["d_off", "Off"],
                        onClick = { state.onNavigate(DesktopSettingsPage.EQUALIZER) },
                    )
                }
            }
            val rgTitle = DesktopStrings["d_replaygain", "ReplayGain normalization"]
            row(rgTitle, "replaygain", "loudness", "volume", "normalization", "local") {
                DesktopBypassedByBitPerfect(bitPerfectReady) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = rgTitle,
                        subtitle = DesktopStrings[
                            "d_replaygain_subtitle",
                            "Normalizes local file volume using embedded REPLAYGAIN tags (bypassed in Bit-Perfect mode)",
                        ],
                        value = replayGainModeLabel(replayGainMode),
                        onClick = { state.onNavigate(DesktopSettingsPage.CHOICE_REPLAY_GAIN) },
                    )
                }
            }
        }
    }

    item(key = "cat_playback_controls") {
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["d_playback_controls", "Playback controls"],
        ) {
            row(DesktopStrings["autoplay", "Autoplay"]) {
                DesktopSettingsRow(
                    icon = Icons.Rounded.PlayCircle,
                    title = DesktopStrings["autoplay", "Autoplay"],
                    subtitle = DesktopStrings["d_keep_the_music_going_with_similar_songs", "Keep the music going with similar songs"],
                    trailing = {
                        Switch(checked = state.autoplay, onCheckedChange = state.onAutoplayChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onAutoplayChange(!state.autoplay) },
                )
            }
            row(DesktopStrings["shuffle", "Shuffle"]) {
                DesktopSettingsRow(
                    icon = BitChordIcons.Shuffle,
                    title = DesktopStrings["shuffle", "Shuffle"],
                    subtitle = DesktopStrings["d_mix_the_order_of_the_current_queue", "Mix the order of the current queue"],
                    trailing = {
                        Switch(checked = state.shuffle, onCheckedChange = state.onShuffleChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onShuffleChange(!state.shuffle) },
                )
            }
            row(DesktopStrings["d_repeat", "Repeat"]) {
                DesktopSettingsRow(
                    icon = BitChordIcons.Repeat,
                    title = DesktopStrings["d_repeat", "Repeat"],
                    value = state.repeatMode.label(),
                    onClick = { state.onNavigate(DesktopSettingsPage.CHOICE_REPEAT_MODE) },
                )
            }
            val speedTitle = DesktopStrings["d_playback_speed", "Playback speed"]
            row(speedTitle, "speed", "tempo") {
                DesktopBypassedByBitPerfect(bitPerfectReady) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Tune,
                        title = speedTitle,
                        value = "${"%.2f".format(state.playbackSpeed)}×",
                        onClick = { state.onNavigate(DesktopSettingsPage.CHOICE_PLAYBACK_SPEED) },
                    )
                }
            }
            val sleepTitle = DesktopStrings["sleep_timer", "Sleep timer"]
            row(sleepTitle, "sleep", "timer") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Bedtime,
                    title = sleepTitle,
                    subtitle = when {
                        state.sleepRemainingMs != null -> DesktopStrings.format(
                            "pause_countdown",
                            formatTimeText(state.sleepRemainingMs),
                            fallback = "${formatTimeText(state.sleepRemainingMs)} until playback pauses",
                        )
                        state.sleepAfterTrack -> DesktopStrings["pause_after_song", "Pausing when this song ends"]
                        else -> DesktopStrings["pause_after_a_while", "Pause playback after a while"]
                    },
                    value = when {
                        state.sleepAfterTrack -> DesktopStrings["d_sleep_timer_end_of_track", "End of track"]
                        state.sleepTimerMinutes != null -> "${state.sleepTimerMinutes} min"
                        else -> DesktopStrings["d_sleep_timer_off", "Off"]
                    },
                    onClick = { state.onNavigate(DesktopSettingsPage.CHOICE_SLEEP_TIMER) },
                )
            }
            row(DesktopStrings["d_show_best_part_title", "Best Part button"]) {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Bolt,
                    title = DesktopStrings["d_show_best_part_title", "Best Part button"],
                    subtitle = DesktopStrings["d_show_best_part_desc", "A button on the artwork that skips to the part of the song people replay most"],
                    trailing = {
                        Switch(checked = state.showBestPart, onCheckedChange = state.onShowBestPartChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onShowBestPartChange(!state.showBestPart) },
                )
            }
            row(DesktopStrings["d_show_total_duration_title", "Show total duration"]) {
                DesktopSettingsRow(
                    icon = BitChordIcons.Clock,
                    title = DesktopStrings["d_show_total_duration_title", "Show total duration"],
                    subtitle = DesktopStrings["d_show_total_duration_desc", "Shows the song's full length instead of the time remaining"],
                    trailing = {
                        Switch(checked = state.showTotalDuration, onCheckedChange = state.onShowTotalDurationChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onShowTotalDurationChange(!state.showTotalDuration) },
                )
            }
        }
    }
}

internal fun LazyListScope.desktopSettingsChoiceSubPage(
    page: DesktopSettingsPage,
    state: DesktopSettingsUiState,
    bitPerfectMode: DesktopBitPerfectMode,
    bitPerfectSupported: Boolean,
    onPendingConfirmBitPerfect: (DesktopBitPerfectMode) -> Unit,
) {
    when (page) {
        DesktopSettingsPage.CHOICE_AUDIO_QUALITY -> item(key = "choice_aq") {
            DesktopChoiceGroup(
                options = DesktopAudioQuality.entries.reversed(),
                selected = state.audioQuality,
                label = { it.label },
                detail = { it.detail },
                footer = DesktopStrings[
                    "d_audio_quality_footer",
                    "Auto selects the highest available quality and steps down automatically if unavailable or unstable. Fixed tiers strictly require that quality without falling back.",
                ],
                onSelect = {
                    state.onAudioQualityChange(it)
                    state.onBack()
                },
            )
        }
        DesktopSettingsPage.CHOICE_DOWNLOAD_QUALITY -> item(key = "choice_dq") {
            val options = listOf("AUTO", "LOSSLESS", "HIGH", "STANDARD")
            DesktopChoiceGroup(
                options = options,
                selected = state.downloadQuality,
                label = { downloadQualityLabel(it) },
                detail = { downloadQualityDetail(it) },
                footer = DesktopStrings[
                    "d_download_quality_choice_footer",
                    "Auto downloads Lossless by default and falls back only when Lossless is unavailable anywhere. Fixed tiers prompt before downgrading quality.",
                ],
                onSelect = {
                    state.onDownloadQualityChange(it)
                    state.onBack()
                },
            )
        }
        DesktopSettingsPage.CHOICE_BIT_PERFECT -> item(key = "choice_bp") {
            DesktopChoiceGroup(
                options = DesktopBitPerfectMode.entries,
                selected = bitPerfectMode,
                label = { desktopBitPerfectModeTitle(it) },
                detail = { desktopBitPerfectModeDescription(it, bitPerfectSupported) },
                footer = DesktopStrings[
                    "bit_perfect_sheet_warning",
                    "Sends the track to the DAC unchanged. The equalizer, loudness normalization, crossfade, Automix, playback speed and BitChord's volume are bypassed.",
                ],
                enabled = { it == DesktopBitPerfectMode.OFF || bitPerfectSupported },
                onSelect = { picked ->
                    if (picked == DesktopBitPerfectMode.OFF) {
                        DesktopBitPerfect.setMode(DesktopBitPerfectMode.OFF)
                        state.onBack()
                    } else if (bitPerfectMode != picked) {
                        onPendingConfirmBitPerfect(picked)
                    } else {
                        state.onBack()
                    }
                },
            )
        }
        DesktopSettingsPage.CHOICE_REPLAY_GAIN -> item(key = "choice_rg") {
            val selected by DesktopReplayGain.mode.collectAsState()
            DesktopChoiceGroup(
                options = DesktopReplayGainMode.entries,
                selected = selected,
                label = { replayGainModeLabel(it) },
                detail = { replayGainModeDetail(it) },
                footer = DesktopStrings[
                    "d_replaygain_footer",
                    "Applies REPLAYGAIN_TRACK_GAIN, REPLAYGAIN_ALBUM_GAIN, or R128 tags on local audio with peak clipping protection.",
                ],
                onSelect = { picked ->
                    DesktopReplayGain.setMode(picked)
                    state.onBack()
                },
            )
        }
        DesktopSettingsPage.CHOICE_JVM_PROFILE -> item(key = "choice_jvm_profile") {
            val selected by DesktopJvmProfile.profile.collectAsState()
            DesktopChoiceGroup(
                options = DesktopJvmMemoryProfile.entries,
                selected = selected,
                label = { jvmProfileLabel(it) },
                detail = { jvmProfileDetail(it) },
                footer = DesktopStrings[
                    "d_jvm_profile_footer",
                    "Heap limits and garbage collector flags are saved for the launcher and take effect after restarting BitChord Desktop.",
                ],
                onSelect = { picked ->
                    DesktopJvmProfile.setProfile(picked)
                    state.onBack()
                },
            )
        }
        DesktopSettingsPage.CHOICE_AUTOMIX_PERFORMANCE -> item(key = "choice_am_perf") {
            val isLite = state.automixPerformance == DesktopAutomixPerformanceMode.LITE
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DesktopChoiceGroup(
                    options = DesktopAutomixPerformanceMode.entries,
                    selected = state.automixPerformance,
                    label = { it.label() },
                    detail = { it.detail() },
                    footer = if (isLite) {
                        DesktopStrings[
                            "d_automix_performance_lite_footer",
                            "Lite mode uses native DSP only for the lowest CPU, RAM, and battery usage on your computer.",
                        ]
                    } else {
                        DesktopStrings[
                            "d_automix_performance_footer",
                            "Higher AI modes analyse tracks faster, but consume more CPU, RAM, and battery on your computer.",
                        ]
                    },
                    onSelect = {
                        state.onAutomixPerformanceChange(it)
                        state.onBack()
                    },
                )
                if (!isLite) {
                    DesktopWarningCallout(
                        title = DesktopStrings["d_automix_ai_warning_title", "High resource usage notice"],
                        body = DesktopStrings[
                            "d_automix_ai_warning_body",
                            "Modes other than Lite (No AI) run AI beat analysis in the background and consume more CPU and RAM, which can cause performance drops, faster battery drain, and extra heat. Switch to Lite (No AI) on lower-spec laptops.",
                        ],
                    )
                }
            }
        }
        DesktopSettingsPage.CHOICE_OUTPUT_PRECISION -> item(key = "choice_prec") {
            val options = listOf("PCM_16", "FLOAT_32")
            DesktopChoiceGroup(
                options = options,
                selected = state.outputPrecision,
                label = { if (it == "FLOAT_32") "32-bit float" else "16-bit PCM" },
                detail = {
                    if (it == "FLOAT_32") "Best headroom for EQ, Spatial Audio and mixing" else "Standard 16-bit integer output"
                },
                footer = DesktopStrings.format("d_playing_at_summary", state.outputSummary, fallback = "Playing at %1\$s"),
                onSelect = {
                    state.onOutputPrecisionChange(it)
                    state.onBack()
                },
            )
        }
        DesktopSettingsPage.CHOICE_REPEAT_MODE -> item(key = "choice_repeat") {
            DesktopChoiceGroup(
                options = DesktopRepeatMode.entries,
                selected = state.repeatMode,
                label = { it.label() },
                footer = null,
                onSelect = {
                    state.onRepeatModeChange(it)
                    state.onBack()
                },
            )
        }
        DesktopSettingsPage.CHOICE_PLAYBACK_SPEED -> item(key = "choice_speed") {
            val speeds = listOf(0.50f, 0.75f, 1.00f, 1.25f, 1.50f, 1.75f, 2.00f)
            DesktopChoiceGroup(
                options = speeds,
                selected = speeds.minByOrNull { abs(it - state.playbackSpeed) } ?: 1.0f,
                label = {
                    if (it == 1.0f) DesktopStrings["d_normal_speed", "1.00× (Normal)"] else "${"%.2f".format(it)}×"
                },
                footer = null,
                onSelect = {
                    state.onPlaybackSpeedChange(it)
                    state.onBack()
                },
            )
        }
        DesktopSettingsPage.CHOICE_SLEEP_TIMER -> item(key = "choice_sleep") {
            val sleepOptions = listOf(0, 15, 30, 45, 60, -1)
            val selectedSleep = when {
                state.sleepAfterTrack -> -1
                state.sleepTimerMinutes != null -> state.sleepTimerMinutes
                else -> 0
            }
            DesktopChoiceGroup(
                options = sleepOptions,
                selected = selectedSleep,
                label = { option ->
                    when (option) {
                        0 -> DesktopStrings["d_sleep_timer_off", "Off"]
                        -1 -> DesktopStrings["d_sleep_timer_end_of_track", "End of track"]
                        else -> DesktopStrings.format("d_sleep_timer_minutes", option, fallback = "$option min")
                    }
                },
                footer = null,
                onSelect = { option ->
                    when (option) {
                        0 -> DesktopSleepTimer.cancel()
                        -1 -> DesktopSleepTimer.startAfterTrack()
                        else -> DesktopSleepTimer.start(option)
                    }
                    state.onBack()
                },
            )
        }
        else -> Unit
    }
}
