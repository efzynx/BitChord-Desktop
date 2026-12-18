package com.music.bitchord.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WavingHand
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.PillSegmentedControl
import com.music.bitchord.ui.icons.BitChordIcons
import kotlin.math.roundToInt

internal fun LazyListScope.desktopSettingsAppearanceSection(
    search: SettingsSearchFilter,
    state: DesktopSettingsUiState,
    searching: Boolean,
) {
    item(key = "cat_appearance_ui") {
        val themeMode by DesktopAppearanceSettings.themeMode.collectAsState()
        val seasonalMode by DesktopAppearanceSettings.seasonalThemeMode.collectAsState()
        val snowfallIntensity by DesktopAppearanceSettings.snowfallIntensity.collectAsState()
        val seasonalVisualEffects by DesktopAppearanceSettings.seasonalVisualEffects.collectAsState()
        val frostIntensity by DesktopAppearanceSettings.seasonalFrostIntensity.collectAsState()
        val frostSpread by DesktopAppearanceSettings.seasonalFrostSpread.collectAsState()
        val winterOrnaments by DesktopAppearanceSettings.seasonalWinterOrnaments.collectAsState()
        val christmasOrnaments by DesktopAppearanceSettings.seasonalChristmasOrnaments.collectAsState()
        val christmasGlow by DesktopAppearanceSettings.seasonalChristmasGlow.collectAsState()
        val resolvedSeasonal = remember(seasonalMode) {
            DesktopAppearanceSettings.resolveSeasonalTheme(seasonalMode)
        }
        val reduceAnim by DesktopAppearanceSettings.reduceAnimation.collectAsState()
        val smoothTransitions by DesktopAppearanceSettings.smoothTransitions.collectAsState()
        val reduceBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
        val disableBlend by DesktopAppearanceSettings.disableBlendEffects.collectAsState()
        val liquidGlass by DesktopAppearanceSettings.liquidGlass.collectAsState()
        val glassClickAnimations by DesktopAppearanceSettings.glassClickAnimations.collectAsState()
        val glassPerformance by DesktopAppearanceSettings.glassPerformance.collectAsState()
        val rainbowScale by DesktopAppearanceSettings.liquidGlassRainbowScale.collectAsState()
        val outlineReflectionScale by DesktopAppearanceSettings.liquidGlassOutlineReflectionScale.collectAsState()
        val ambient by DesktopAppearanceSettings.ambientBackdrop.collectAsState()
        val liquidGlassSupported = DesktopPlatform.supportsLiquidGlass
        val hideVolume by DesktopAppearanceSettings.hideVolumeBar.collectAsState()
        var themeOpen by remember { mutableStateOf(false) }
        var seasonalOpen by remember { mutableStateOf(false) }
        var seasonalAdvancedOpen by remember { mutableStateOf(false) }
        var glassCustomizeOpen by remember { mutableStateOf(false) }
        var glassAdvancedOpen by remember { mutableStateOf(false) }
        var ambientCustomizeOpen by remember { mutableStateOf(false) }
        var windowMaterialOpen by remember { mutableStateOf(false) }
        var mainStyleOpen by remember { mutableStateOf(false) }
        var turntableSizesOpen by remember { mutableStateOf(false) }
        var miniStyleOpen by remember { mutableStateOf(false) }
        val themeTitle = DesktopStrings["theme", "Theme"]
        val themeOptions = listOf(
            DesktopStrings["system", "System"],
            DesktopStrings["light", "Light"],
            DesktopStrings["dark", "Dark"],
        )
        val themeLabel = themeOptions[DesktopThemeMode.entries.indexOf(themeMode).coerceAtLeast(0)]
        val seasonalModeOptions = listOf(
            DesktopStrings["d_seasonal_mode_auto", "Auto"],
            DesktopStrings["d_seasonal_mode_winter", "Winter"],
            DesktopStrings["d_seasonal_mode_christmas", "Christmas"],
            DesktopStrings["d_seasonal_mode_off", "Off"],
        )
        val seasonalModeLabel = when (seasonalMode) {
            DesktopSeasonalThemeMode.AUTO -> {
                if (resolvedSeasonal == ResolvedSeasonalTheme.WINTER) {
                    DesktopStrings["d_seasonal_auto_active_winter", "Auto (Winter active)"]
                } else {
                    DesktopStrings["d_seasonal_auto_inactive", "Auto (Off until Dec)"]
                }
            }
            DesktopSeasonalThemeMode.WINTER -> DesktopStrings["d_seasonal_mode_winter", "Winter"]
            DesktopSeasonalThemeMode.CHRISTMAS -> DesktopStrings["d_seasonal_mode_christmas", "Christmas"]
            DesktopSeasonalThemeMode.OFF -> DesktopStrings["d_seasonal_mode_off", "Off"]
        }
        val snowOptions = listOf(
            DesktopStrings["d_snow_off", "Off"],
            DesktopStrings["d_snow_light", "Light"],
            DesktopStrings["d_snow_medium", "Medium"],
            DesktopStrings["d_snow_heavy", "Heavy"],
        )
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["appearance", "Appearance"],
        ) {
            row(themeTitle, "theme", "dark mode", "light mode", "system") {
                DesktopExpandableSettingsBranch(
                    icon = Icons.Rounded.Brightness4,
                    title = themeTitle,
                    subtitle = DesktopStrings[
                        "d_theme_subtitle",
                        "Switch between Light, Dark, or follow your system appearance.",
                    ],
                    value = themeLabel,
                    expanded = themeOpen || searching,
                    onToggleExpand = { themeOpen = !themeOpen },
                ) {
                    PillSegmentedControl(
                        options = themeOptions,
                        selectedIndex = DesktopThemeMode.entries.indexOf(themeMode).coerceAtLeast(0),
                        onSelect = { index ->
                            DesktopAppearanceSettings.setThemeMode(DesktopThemeMode.entries[index])
                        },
                    )
                }
            }
            val seasonalTitle = DesktopStrings["d_seasonal_theme_title", "Winter & Christmas edition"]
            row(
                seasonalTitle,
                "winter", "christmas", "natal", "snow", "holiday", "seasonal", "musiman", "salju",
                "frost", "beku", "spread", "area", "ornaments", "ornamen", "glow", "lights", "advanced",
            ) {
                DesktopExpandableSettingsBranch(
                    icon = Icons.Rounded.AcUnit,
                    title = seasonalTitle,
                    subtitle = DesktopStrings[
                        "d_seasonal_theme_subtitle",
                        "Auto enables Winter Frost from December through February and turns off outside winter, or choose Winter, Christmas, or Off manually.",
                    ],
                    value = seasonalModeLabel,
                    expanded = seasonalOpen || searching,
                    onToggleExpand = { seasonalOpen = !seasonalOpen },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PillSegmentedControl(
                            options = seasonalModeOptions,
                            selectedIndex = DesktopSeasonalThemeMode.entries.indexOf(seasonalMode).coerceAtLeast(0),
                            onSelect = { index ->
                                DesktopAppearanceSettings.setSeasonalThemeMode(DesktopSeasonalThemeMode.entries[index])
                            },
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = DesktopStrings["d_snowfall_intensity_title", "Snowfall effect"],
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = DesktopSecondary,
                            )
                            PillSegmentedControl(
                                options = snowOptions,
                                selectedIndex = DesktopSnowfallIntensity.entries.indexOf(snowfallIntensity).coerceAtLeast(0),
                                onSelect = { index ->
                                    DesktopAppearanceSettings.setSnowfallIntensity(DesktopSnowfallIntensity.entries[index])
                                },
                            )
                        }
                        DesktopSettingsRow(
                            icon = Icons.Rounded.AcUnit,
                            title = DesktopStrings["d_seasonal_effects_title", "Holiday glow & frost accents"],
                            subtitle = DesktopStrings[
                                "d_seasonal_effects_subtitle",
                                "Adds subtle winter aurora or warm Christmas glow, frost rim highlights, and seasonal badges.",
                            ],
                            trailing = {
                                Switch(
                                    checked = seasonalVisualEffects,
                                    onCheckedChange = DesktopAppearanceSettings::setSeasonalVisualEffects,
                                    colors = desktopSwitchColors(),
                                )
                            },
                            onClick = { DesktopAppearanceSettings.setSeasonalVisualEffects(!seasonalVisualEffects) },
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                        val isDefaultSeasonalAdvanced =
                            kotlin.math.abs(frostIntensity - DesktopAppearanceSettings.DEFAULT_SEASONAL_FROST_INTENSITY) < 0.01f &&
                                kotlin.math.abs(frostSpread - DesktopAppearanceSettings.DEFAULT_SEASONAL_FROST_SPREAD) < 0.01f &&
                                kotlin.math.abs(winterOrnaments - DesktopAppearanceSettings.DEFAULT_SEASONAL_ORNAMENTS) < 0.01f &&
                                kotlin.math.abs(christmasOrnaments - DesktopAppearanceSettings.DEFAULT_SEASONAL_ORNAMENTS) < 0.01f &&
                                kotlin.math.abs(christmasGlow - DesktopAppearanceSettings.DEFAULT_SEASONAL_CHRISTMAS_GLOW) < 0.01f
                        val seasonalAdvancedSummary = when (resolvedSeasonal) {
                            ResolvedSeasonalTheme.CHRISTMAS -> DesktopStrings.format(
                                "d_seasonal_advanced_summary_christmas",
                                (christmasOrnaments * 100f).roundToInt(),
                                (christmasGlow * 100f).roundToInt(),
                                fallback = "Ornaments %1\$d%% · Glow %2\$d%%",
                            )
                            else -> DesktopStrings.format(
                                "d_seasonal_advanced_summary_winter",
                                (frostIntensity * 100f).roundToInt(),
                                (frostSpread * 100f).roundToInt(),
                                (winterOrnaments * 100f).roundToInt(),
                                fallback = "Frost %1\$d%% · Area %2\$d%% · Ornaments %3\$d%%",
                            )
                        }
                        DesktopExpandableSubBranch(
                            title = DesktopStrings["d_seasonal_advanced_title", "Advanced settings"],
                            subtitle = seasonalAdvancedSummary,
                            expanded = seasonalAdvancedOpen || searching,
                            onToggleExpand = { seasonalAdvancedOpen = !seasonalAdvancedOpen },
                            insetStart = 0.dp,
                        ) {
                            Text(
                                text = DesktopStrings["d_seasonal_mode_winter", "Winter"],
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = DesktopAccent,
                            )
                            DesktopPercentScaleSlider(
                                title = DesktopStrings["d_seasonal_frost_intensity_title", "Frost intensity"],
                                subtitle = DesktopStrings[
                                    "d_seasonal_frost_intensity_hint",
                                    "Adjusts how dense and bright the frosted ice layer appears on glass and window borders.",
                                ],
                                value = frostIntensity,
                                min = DesktopAppearanceSettings.MIN_SEASONAL_FROST_INTENSITY,
                                max = DesktopAppearanceSettings.MAX_SEASONAL_FROST_INTENSITY,
                                onValueChange = DesktopAppearanceSettings::setSeasonalFrostIntensity,
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                            DesktopPercentScaleSlider(
                                title = DesktopStrings["d_seasonal_frost_spread_title", "Frost area width"],
                                subtitle = DesktopStrings[
                                    "d_seasonal_frost_spread_hint",
                                    "Controls how far inward the creeping ice reaches from corners and edges.",
                                ],
                                value = frostSpread,
                                min = DesktopAppearanceSettings.MIN_SEASONAL_FROST_SPREAD,
                                max = DesktopAppearanceSettings.MAX_SEASONAL_FROST_SPREAD,
                                onValueChange = DesktopAppearanceSettings::setSeasonalFrostSpread,
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                            DesktopPercentScaleSlider(
                                title = DesktopStrings["d_seasonal_winter_ornaments_title", "Winter crystal ornaments"],
                                subtitle = DesktopStrings[
                                    "d_seasonal_winter_ornaments_hint",
                                    "Adjusts the number of hanging ice crystal stars and corner filigree ornaments (0% hides them).",
                                ],
                                value = winterOrnaments,
                                min = DesktopAppearanceSettings.MIN_SEASONAL_ORNAMENTS,
                                max = DesktopAppearanceSettings.MAX_SEASONAL_ORNAMENTS,
                                onValueChange = DesktopAppearanceSettings::setSeasonalWinterOrnaments,
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                            Text(
                                text = DesktopStrings["d_seasonal_mode_christmas", "Christmas"],
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = DesktopAccent,
                            )
                            DesktopPercentScaleSlider(
                                title = DesktopStrings["d_seasonal_christmas_ornaments_title", "Christmas ornaments & lights"],
                                subtitle = DesktopStrings[
                                    "d_seasonal_christmas_ornaments_hint",
                                    "Controls how many fairy lights, hanging baubles, tree ornaments, and sidebar holly berries appear.",
                                ],
                                value = christmasOrnaments,
                                min = DesktopAppearanceSettings.MIN_SEASONAL_ORNAMENTS,
                                max = DesktopAppearanceSettings.MAX_SEASONAL_ORNAMENTS,
                                onValueChange = DesktopAppearanceSettings::setSeasonalChristmasOrnaments,
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                            DesktopPercentScaleSlider(
                                title = DesktopStrings["d_seasonal_christmas_glow_title", "Festive warmth & glow"],
                                subtitle = DesktopStrings[
                                    "d_seasonal_christmas_glow_hint",
                                    "Adjusts the ambient candlelight aura, fairy-light bloom, and golden glass rim shimmer.",
                                ],
                                value = christmasGlow,
                                min = DesktopAppearanceSettings.MIN_SEASONAL_CHRISTMAS_GLOW,
                                max = DesktopAppearanceSettings.MAX_SEASONAL_CHRISTMAS_GLOW,
                                onValueChange = DesktopAppearanceSettings::setSeasonalChristmasGlow,
                            )
                            if (!isDefaultSeasonalAdvanced) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    DesktopGlassPillButton(
                                        text = DesktopStrings["reset_to_default", "Reset to default"],
                                        onClick = DesktopAppearanceSettings::resetSeasonalAdvanced,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            row(DesktopStrings["reduce_animation", "Reduce animation"], "animation", "motion", "performance") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Tune,
                    title = DesktopStrings["reduce_animation", "Reduce animation"],
                    subtitle = DesktopStrings[
                        "d_reduce_animation_hint",
                        "Freezes player gradient drift and hover scale animations. Turning this on automatically turns off High performance mode.",
                    ],
                    trailing = {
                        Switch(checked = reduceAnim, onCheckedChange = DesktopAppearanceSettings::setReduceAnimation, colors = desktopSwitchColors())
                    },
                    onClick = { DesktopAppearanceSettings.setReduceAnimation(!reduceAnim) },
                )
            }
            row(DesktopStrings["d_smooth_transitions", "Smooth page & tab transitions"], "animation", "tab", "page", "slide", "transition", "downloads", "local") {
                Column(Modifier.fillMaxWidth()) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Tune,
                        title = DesktopStrings["d_smooth_transitions", "Smooth page & tab transitions"],
                        subtitle = DesktopStrings[
                            "d_smooth_transitions_hint",
                            "Animates smooth crossfades when switching pages and directional slides between Local Music or Downloads tabs. Off swaps instantly to save GPU.",
                        ],
                        trailing = {
                            Switch(checked = smoothTransitions, onCheckedChange = DesktopAppearanceSettings::setSmoothTransitions, colors = desktopSwitchColors())
                        },
                        onClick = { DesktopAppearanceSettings.setSmoothTransitions(!smoothTransitions) },
                    )
                    if (smoothTransitions && reduceAnim) {
                        DesktopSettingsEffectNote(
                            text = DesktopStrings[
                                "d_smooth_transitions_blocked_by_reduce_anim",
                                "Paused while Reduce animation is on. Turn off Reduce animation to play smooth page and tab transitions.",
                            ],
                            isWarning = true,
                            actionLabel = DesktopStrings["d_turn_off", "Turn off"],
                            onAction = { DesktopAppearanceSettings.setReduceAnimation(false) },
                        )
                    }
                }
            }
            row(DesktopStrings["reduce_dynamic_blur", "Reduce dynamic blur"], "glass", "blur", "solid", "performance") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Computer,
                    title = DesktopStrings["reduce_dynamic_blur", "Reduce dynamic blur"],
                    subtitle = DesktopStrings[
                        "d_reduce_dynamic_blur_hint",
                        "Replaces Liquid Glass and frosted blur with solid dark fills to save GPU. While active, Liquid Glass is paused and High performance mode turns off.",
                    ],
                    trailing = {
                        Switch(checked = reduceBlur, onCheckedChange = DesktopAppearanceSettings::setReduceDynamicBlur, colors = desktopSwitchColors())
                    },
                    onClick = { DesktopAppearanceSettings.setReduceDynamicBlur(!reduceBlur) },
                )
            }
            row(DesktopStrings["d_disable_blend_effects", "Disable blend effects"], "blend", "tint", "white", "player", "menu", "ambient") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Computer,
                    title = DesktopStrings["d_disable_blend_effects", "Disable blend effects"],
                    subtitle = DesktopStrings[
                        "d_disable_blend_effects_hint",
                        "Draws player icons, text, and dark menus in plain white without artwork tinting. Turning this on also turns off Ambient artwork glow and glass color vibrancy.",
                    ],
                    trailing = {
                        Switch(checked = disableBlend, onCheckedChange = DesktopAppearanceSettings::setDisableBlendEffects, colors = desktopSwitchColors())
                    },
                    onClick = { DesktopAppearanceSettings.setDisableBlendEffects(!disableBlend) },
                )
            }
            val glassLevel by DesktopAppearanceSettings.liquidGlassLevel.collectAsState()
            val levelLabels = listOf(
                DesktopStrings["low", "Low"],
                DesktopStrings["medium", "Medium"],
                DesktopStrings["high", "High"],
                DesktopStrings["d_liquid_glass_level_impressive", "Impressive"],
            )
            val glassLevelLabel = levelLabels[DesktopLiquidGlassLevel.entries.indexOf(glassLevel).coerceAtLeast(0)]
            row(
                DesktopStrings["d_liquid_glass", "Liquid Glass"],
                "liquid glass", "apple", "iphone", "refraction", "blur",
                "level", "low", "medium", "high", "impressive", "performance",
                "click", "press", "ripple", "advanced", "rainbow", "distortion",
                "chromatic", "dispersion", "outline", "reflection", "specular", "fresnel", "scale",
            ) {
                Column(Modifier.fillMaxWidth()) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Computer,
                        title = DesktopStrings["d_liquid_glass", "Liquid Glass"],
                        subtitle = DesktopStrings[
                            if (liquidGlassSupported) "d_liquid_glass_subtitle" else "d_liquid_glass_unavailable",
                            if (liquidGlassSupported) {
                                "Apple-style refracting glass on floating bars and panels. Requires Windows 10+ or Linux; uses more GPU."
                            } else {
                                "Requires Windows 10 or newer, or Linux"
                            },
                        ],
                        enabled = liquidGlassSupported,
                        trailing = {
                            Switch(
                                checked = liquidGlass && liquidGlassSupported,
                                onCheckedChange = DesktopAppearanceSettings::setLiquidGlass,
                                enabled = liquidGlassSupported,
                                colors = desktopSwitchColors(),
                            )
                        },
                        onClick = {
                            if (liquidGlassSupported) DesktopAppearanceSettings.setLiquidGlass(!liquidGlass)
                        },
                    )
                    if (liquidGlass && liquidGlassSupported) {
                        when {
                            reduceBlur -> DesktopSettingsEffectNote(
                                text = DesktopStrings[
                                    "d_liquid_glass_blocked_by_blur",
                                    "Paused while Reduce dynamic blur is on. Turn off Reduce dynamic blur so Liquid Glass renders.",
                                ],
                                isWarning = true,
                                actionLabel = DesktopStrings["d_turn_off", "Turn off"],
                                onAction = { DesktopAppearanceSettings.setReduceDynamicBlur(false) },
                            )
                            disableBlend -> DesktopSettingsEffectNote(
                                text = DesktopStrings[
                                    "d_liquid_glass_plain_blend_note",
                                    "Disable blend effects is on: glass runs in neutral monochrome without artwork vibrancy. Turn off Disable blend effects for full color.",
                                ],
                                isWarning = false,
                                actionLabel = DesktopStrings["d_turn_off", "Turn off"],
                                onAction = { DesktopAppearanceSettings.setDisableBlendEffects(false) },
                            )
                            !ambient -> DesktopSettingsEffectNote(
                                text = DesktopStrings[
                                    "d_liquid_glass_pair_ambient_note",
                                    "Tip: Turn on Ambient artwork glow below so album colors glow behind the glass; enable Better performance for glass if frame rate feels heavy.",
                                ],
                            )
                        }
                        DesktopExpandableSubBranch(
                            title = DesktopStrings["d_customize_liquid_glass", "Customize Liquid Glass"],
                            subtitle = when (glassLevel) {
                                DesktopLiquidGlassLevel.LOW -> DesktopStrings[
                                    "d_liquid_glass_level_low_desc",
                                    "Soft frosted blur without lens refraction; lowest GPU use",
                                ]
                                DesktopLiquidGlassLevel.MEDIUM -> DesktopStrings[
                                    "d_liquid_glass_level_medium_desc",
                                    "Balanced edge refraction and subtle specular catchlight",
                                ]
                                DesktopLiquidGlassLevel.HIGH -> DesktopStrings[
                                    "d_liquid_glass_level_high_desc",
                                    "Apple-style curved refraction, vivid color boost, and crisp bevels",
                                ]
                                DesktopLiquidGlassLevel.IMPRESSIVE -> DesktopStrings[
                                    "d_liquid_glass_level_impressive_desc",
                                    "High-res crystal lens refraction, 7-band chromatic dispersion, Fresnel gloss, and dual specular rims",
                                ]
                            },
                            value = glassLevelLabel,
                            expanded = glassCustomizeOpen || searching,
                            onToggleExpand = { glassCustomizeOpen = !glassCustomizeOpen },
                        ) {
                            Text(
                                text = DesktopStrings["d_liquid_glass_level", "Liquid Glass level"],
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = DesktopInk,
                            )
                            PillSegmentedControl(
                                options = levelLabels,
                                selectedIndex = DesktopLiquidGlassLevel.entries.indexOf(glassLevel).coerceAtLeast(0),
                                onSelect = { index ->
                                    DesktopAppearanceSettings.setLiquidGlassLevel(DesktopLiquidGlassLevel.entries[index])
                                },
                            )
                            if (glassLevel != DesktopLiquidGlassLevel.LOW) {
                                HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                                DesktopSettingsSubRow(
                                    title = DesktopStrings["d_glass_performance", "Better performance for glass"],
                                    subtitle = DesktopStrings[
                                        "d_glass_performance_hint",
                                        "When on, switches from curved lens refraction to lighter frosted blur to lower GPU load; when off, full Skia refraction is active.",
                                    ],
                                    checked = glassPerformance,
                                    onCheckedChange = DesktopAppearanceSettings::setGlassPerformance,
                                    insetStart = 0.dp,
                                    endPadding = 0.dp,
                                )
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                            DesktopSettingsSubRow(
                                title = DesktopStrings["d_glass_click_animations", "Liquid Glass click animations"],
                                subtitle = DesktopStrings[
                                    "d_glass_click_animations_hint",
                                    "Adds subtle press bounce and catchlight ripples when clicking Search, sidebar buttons, and tab selectors. Disabled automatically when Liquid Glass or Reduce animation is active.",
                                ],
                                checked = glassClickAnimations,
                                onCheckedChange = DesktopAppearanceSettings::setGlassClickAnimations,
                                insetStart = 0.dp,
                                endPadding = 0.dp,
                            )
                            if (glassClickAnimations && reduceAnim && !reduceBlur) {
                                DesktopSettingsEffectNote(
                                    text = DesktopStrings[
                                        "d_glass_click_animations_blocked_by_anim",
                                        "Paused while Reduce animation is on. Turn off Reduce animation to play interactive glass click animations.",
                                    ],
                                    isWarning = true,
                                    actionLabel = DesktopStrings["d_turn_off", "Turn off"],
                                    onAction = { DesktopAppearanceSettings.setReduceAnimation(false) },
                                    insetStart = 0.dp,
                                    insetEnd = 0.dp,
                                    bottomPad = 2.dp,
                                )
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                            val isDefaultAdvanced =
                                rainbowScale == DesktopAppearanceSettings.DEFAULT_LIQUID_GLASS_RAINBOW_SCALE &&
                                    outlineReflectionScale == DesktopAppearanceSettings.DEFAULT_LIQUID_GLASS_OUTLINE_REFLECTION_SCALE
                            DesktopExpandableSubBranch(
                                title = DesktopStrings["d_liquid_glass_advanced", "Advanced settings"],
                                subtitle = DesktopStrings.format(
                                    "d_liquid_glass_advanced_summary",
                                    rainbowScale,
                                    outlineReflectionScale,
                                    fallback = "Rainbow distortion %1\$d/10 · Outline reflection %2\$d/10",
                                ),
                                expanded = glassAdvancedOpen || searching,
                                onToggleExpand = { glassAdvancedOpen = !glassAdvancedOpen },
                                insetStart = 0.dp,
                            ) {
                                DesktopLiquidGlassScaleSlider(
                                    title = DesktopStrings["d_liquid_glass_rainbow", "Rainbow distortion"],
                                    subtitle = DesktopStrings[
                                        "d_liquid_glass_rainbow_hint",
                                        "Adjusts 7-band chromatic edge dispersion inside refracted glass corners (1–10).",
                                    ],
                                    value = rainbowScale,
                                    onValueChange = DesktopAppearanceSettings::setLiquidGlassRainbowScale,
                                )
                                if (!glassLevel.useRefraction || glassPerformance) {
                                    DesktopSettingsEffectNote(
                                        text = DesktopStrings[
                                            "d_liquid_glass_rainbow_needs_refraction",
                                            "Rainbow distortion requires Medium, High, or Impressive level with Better performance for glass off.",
                                        ],
                                        isWarning = false,
                                        insetStart = 0.dp,
                                        insetEnd = 0.dp,
                                        bottomPad = 2.dp,
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                                DesktopLiquidGlassScaleSlider(
                                    title = DesktopStrings["d_liquid_glass_outline_reflection", "Outline light reflection"],
                                    subtitle = DesktopStrings[
                                        "d_liquid_glass_outline_reflection_hint",
                                        "Adjusts directional specular catchlight, bevel sheen, and Fresnel rim intensity (1–10).",
                                    ],
                                    value = outlineReflectionScale,
                                    onValueChange = DesktopAppearanceSettings::setLiquidGlassOutlineReflectionScale,
                                )
                                if (!isDefaultAdvanced) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                    ) {
                                        DesktopGlassPillButton(
                                            text = DesktopStrings["reset_to_default", "Reset to default"],
                                            onClick = DesktopAppearanceSettings::resetLiquidGlassAdvanced,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            row(DesktopStrings["d_ambient_backdrop", "Ambient artwork glow"], "ambient", "backdrop", "glow", "artwork", "mesh", "flat", "dominant", "color", "intensity", "brightness") {
                val ambientStyle by DesktopAppearanceSettings.ambientBackdropStyle.collectAsState()
                val windowGlow by DesktopAppearanceSettings.ambientWindowGlowIntensity.collectAsState()
                val meshLabel = DesktopStrings["d_ambient_style_mesh", "Cover mesh"]
                val flatLabel = DesktopStrings["d_ambient_style_flat", "Flat color"]
                val ambientStyleLabel = if (ambientStyle == DesktopAmbientBackdropStyle.FLAT_DOMINANT) flatLabel else meshLabel
                val ambientBranchValue = "$ambientStyleLabel · ${(windowGlow * 100f).roundToInt()}%"
                Column(Modifier.fillMaxWidth()) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Computer,
                        title = DesktopStrings["d_ambient_backdrop", "Ambient artwork glow"],
                        subtitle = DesktopStrings[
                            "d_ambient_backdrop_hint",
                            "Diffuses colors from the playing song's cover art under the window glass. When off, the window uses a plain dark background.",
                        ],
                        trailing = {
                            Switch(checked = ambient, onCheckedChange = DesktopAppearanceSettings::setAmbientBackdrop, colors = desktopSwitchColors())
                        },
                        onClick = { DesktopAppearanceSettings.setAmbientBackdrop(!ambient) },
                    )
                    if (ambient) {
                        when {
                            disableBlend -> DesktopSettingsEffectNote(
                                text = DesktopStrings[
                                    "d_ambient_blocked_by_blend",
                                    "Paused while Disable blend effects is on. Turn off Disable blend effects so ambient artwork colors can appear.",
                                ],
                                isWarning = true,
                                actionLabel = DesktopStrings["d_turn_off", "Turn off"],
                                onAction = { DesktopAppearanceSettings.setDisableBlendEffects(false) },
                            )
                            reduceBlur -> DesktopSettingsEffectNote(
                                text = DesktopStrings[
                                    "d_ambient_with_solid_blur",
                                    "Reduce dynamic blur is on: ambient colors glow behind pages, while bars and menus stay solid instead of frosted.",
                                ],
                                isWarning = false,
                                actionLabel = DesktopStrings["d_turn_off", "Turn off"],
                                onAction = { DesktopAppearanceSettings.setReduceDynamicBlur(false) },
                            )
                            !liquidGlass && liquidGlassSupported -> DesktopSettingsEffectNote(
                                text = DesktopStrings[
                                    "d_ambient_needs_glass_tip",
                                    "Active on the window background. Turn on Liquid Glass above (with Reduce dynamic blur off) so panels refract this glow.",
                                ],
                                isWarning = false,
                                actionLabel = DesktopStrings["d_turn_on", "Turn on"],
                                onAction = { DesktopAppearanceSettings.setLiquidGlass(true) },
                            )
                        }
                        DesktopExpandableSubBranch(
                            title = DesktopStrings["d_ambient_style_label", "Glow style"],
                            subtitle = if (ambientStyle == DesktopAmbientBackdropStyle.FLAT_DOMINANT) {
                                DesktopStrings[
                                    "d_ambient_style_flat_hint",
                                    "Uses one flat color extracted from the current cover's dominant tone.",
                                ]
                            } else {
                                DesktopStrings[
                                    "d_ambient_style_mesh_hint",
                                    "Blends a soft multi-color mesh sampled directly from the cover artwork.",
                                ]
                            },
                            value = ambientBranchValue,
                            expanded = ambientCustomizeOpen || searching,
                            onToggleExpand = { ambientCustomizeOpen = !ambientCustomizeOpen },
                        ) {
                            val styles = listOf(
                                DesktopAmbientBackdropStyle.MESH,
                                DesktopAmbientBackdropStyle.FLAT_DOMINANT,
                            )
                            PillSegmentedControl(
                                options = listOf(meshLabel, flatLabel),
                                selectedIndex = styles.indexOf(ambientStyle).coerceAtLeast(0),
                                onSelect = { idx -> DesktopAppearanceSettings.setAmbientBackdropStyle(styles[idx]) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .background(DesktopInk.copy(alpha = 0.06f)),
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                            DesktopPercentScaleSlider(
                                title = DesktopStrings["d_ambient_window_glow_intensity", "Menu glow intensity"],
                                subtitle = DesktopStrings["d_ambient_window_glow_intensity_hint", "Controls how strongly album artwork glow appears behind Home, Library, and other pages"],
                                value = windowGlow,
                                min = DesktopAppearanceSettings.MIN_GLOW_INTENSITY,
                                max = DesktopAppearanceSettings.MAX_GLOW_INTENSITY,
                                onValueChange = DesktopAppearanceSettings::setAmbientWindowGlowIntensity,
                            )
                        }
                    }
                }
            }
            if (DesktopPlatform.drawsOwnWindowFrame) {
                val titleBar by DesktopTitleBarSetting.enabled.collectAsState()
                row(DesktopStrings["d_title_bar", "Title bar"], "window", "chrome") {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Computer,
                        title = DesktopStrings["d_title_bar", "Title bar"],
                        subtitle = DesktopStrings["d_a_slim_bar_above_the_toolbar", "A slim bar above the toolbar with the window's own buttons. Off, the window has no title bar at all."],
                        trailing = {
                            Switch(checked = titleBar, onCheckedChange = DesktopTitleBarSetting::set, colors = desktopSwitchColors())
                        },
                        onClick = { DesktopTitleBarSetting.set(!titleBar) },
                    )
                }
            }
            if (DesktopWindowBackdrop.available) {
                val backdropChoice by DesktopWindowBackdrop.selected.collectAsState()
                val backdropActive by DesktopWindowBackdrop.active.collectAsState()
                val appBg by DesktopWindowBackdrop.appBackground.collectAsState()
                row(DesktopStrings["d_window_material", "Window material"], "mica", "acrylic", "app background") {
                    DesktopExpandableSettingsBranch(
                        icon = Icons.Rounded.Computer,
                        title = DesktopStrings["d_window_material", "Window material"],
                        subtitle = when {
                            backdropChoice != DesktopBackdrop.OFF && backdropActive == DesktopBackdrop.OFF ->
                                if (DesktopPlatform.isMac) "Native vibrancy could not be attached" else "Needs Windows 11 version 22H2 or later"
                            backdropChoice == DesktopBackdrop.MICA ->
                                if (DesktopPlatform.isMac) "A subtle blur of your desktop wallpaper" else "A soft tint taken from your wallpaper"
                            backdropChoice == DesktopBackdrop.ACRYLIC -> "A frosted blur of whatever is behind the window"
                            else -> DesktopStrings["d_window_material_subtitle", "Sets the material for the sidebar and top bar"]
                        },
                        value = backdropChoice.label,
                        expanded = windowMaterialOpen || searching,
                        onToggleExpand = { windowMaterialOpen = !windowMaterialOpen },
                    ) {
                        PillSegmentedControl(
                            options = DesktopBackdrop.entries.map { it.label },
                            selectedIndex = DesktopBackdrop.entries.indexOf(backdropChoice).coerceAtLeast(0),
                            onSelect = { DesktopWindowBackdrop.set(DesktopBackdrop.entries[it]) },
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                        DesktopSettingsSubRow(
                            title = DesktopStrings["d_app_background", "App background"],
                            subtitle = DesktopStrings["d_app_background_subtitle", "Use the window material instead of a solid gray background"],
                            checked = appBg,
                            onCheckedChange = DesktopWindowBackdrop::setAppBackground,
                            insetStart = 0.dp,
                            endPadding = 0.dp,
                        )
                    }
                }
            }
            row(DesktopStrings["hide_volume_bar", "Hide volume bar"], "volume", "slider") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Tune,
                    title = DesktopStrings["hide_volume_bar", "Hide volume bar"],
                    subtitle = DesktopStrings["hide_volume_bar_subtitle", "Removes the volume slider from the main player"],
                    trailing = {
                        Switch(checked = hideVolume, onCheckedChange = DesktopAppearanceSettings::setHideVolumeBar, colors = desktopSwitchColors())
                    },
                    onClick = { DesktopAppearanceSettings.setHideVolumeBar(!hideVolume) },
                )
            }
            val mainPlayerStyle by DesktopAppearanceSettings.mainPlayerStyle.collectAsState()
            val mainPlayerGlow by DesktopAppearanceSettings.mainPlayerGlowIntensity.collectAsState()
            val discScale by DesktopAppearanceSettings.turntableDiscScale.collectAsState()
            val artistScale by DesktopAppearanceSettings.turntableArtistScale.collectAsState()
            val deckScale by DesktopAppearanceSettings.turntableDeckScale.collectAsState()
            val mainStyleValue = when (mainPlayerStyle) {
                DesktopMainPlayerStyle.DEFAULT -> DesktopStrings["d_main_player_style_default", "Default"]
                DesktopMainPlayerStyle.TURNTABLE -> DesktopStrings["d_main_player_style_turntable", "Turntable"]
            }
            row(
                DesktopStrings["d_main_player_style", "Main Player style"],
                "main player", "now playing", "turntable", "style",
                "size", "artist", "font", "scale", "queue",
                "glow", "intensity", "brightness",
            ) {
                DesktopExpandableSettingsBranch(
                    icon = Icons.Rounded.Album,
                    title = DesktopStrings["d_main_player_style", "Main Player style"],
                    subtitle = DesktopStrings["d_main_player_style_subtitle", "Choose the layout of the full-screen Now Playing view"],
                    value = "$mainStyleValue · ${(mainPlayerGlow * 100f).roundToInt()}%",
                    expanded = mainStyleOpen || searching,
                    onToggleExpand = { mainStyleOpen = !mainStyleOpen },
                ) {
                    MainPlayerStyleCards(
                        selected = mainPlayerStyle,
                        onSelect = DesktopAppearanceSettings::setMainPlayerStyle,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                    DesktopPercentScaleSlider(
                        title = DesktopStrings["d_main_player_glow_intensity", "Main Player glow intensity"],
                        subtitle = DesktopStrings["d_main_player_glow_intensity_hint", "Controls how strongly album artwork glow appears inside the full-screen Now Playing backdrop"],
                        value = mainPlayerGlow,
                        min = DesktopAppearanceSettings.MIN_GLOW_INTENSITY,
                        max = DesktopAppearanceSettings.MAX_GLOW_INTENSITY,
                        onValueChange = DesktopAppearanceSettings::setMainPlayerGlowIntensity,
                    )
                    if (mainPlayerStyle == DesktopMainPlayerStyle.TURNTABLE || searching) {
                        val isDefaultScales =
                            kotlin.math.abs(discScale - DesktopAppearanceSettings.DEFAULT_TURNTABLE_DISC_SCALE) < 0.01f &&
                                kotlin.math.abs(artistScale - DesktopAppearanceSettings.DEFAULT_TURNTABLE_ARTIST_SCALE) < 0.01f &&
                                kotlin.math.abs(deckScale - DesktopAppearanceSettings.DEFAULT_TURNTABLE_DECK_SCALE) < 0.01f
                        val scaleSummary = "${(discScale * 100f).roundToInt()}% · ${(artistScale * 100f).roundToInt()}% · ${(deckScale * 100f).roundToInt()}%"
                        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                        DesktopExpandableSubBranch(
                            title = DesktopStrings["d_turntable_layout_sizes", "Turntable layout sizes"],
                            value = scaleSummary,
                            expanded = turntableSizesOpen || searching,
                            onToggleExpand = { turntableSizesOpen = !turntableSizesOpen },
                            insetStart = 0.dp,
                        ) {
                            DesktopPercentScaleSlider(
                                title = DesktopStrings["d_turntable_disc_size", "Turntable size"],
                                subtitle = DesktopStrings["d_turntable_disc_size_hint", "Scales the vinyl platter, progress arc, and tonearm"],
                                value = discScale,
                                min = DesktopAppearanceSettings.MIN_TURNTABLE_DISC_SCALE,
                                max = DesktopAppearanceSettings.MAX_TURNTABLE_DISC_SCALE,
                                onValueChange = DesktopAppearanceSettings::setTurntableDiscScale,
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                            DesktopPercentScaleSlider(
                                title = DesktopStrings["d_turntable_artist_size", "Artist title size"],
                                subtitle = DesktopStrings["d_turntable_artist_size_hint", "Scales the hero artist headline in the Turntable deck"],
                                value = artistScale,
                                min = DesktopAppearanceSettings.MIN_TURNTABLE_ARTIST_SCALE,
                                max = DesktopAppearanceSettings.MAX_TURNTABLE_ARTIST_SCALE,
                                onValueChange = DesktopAppearanceSettings::setTurntableArtistScale,
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                            DesktopPercentScaleSlider(
                                title = DesktopStrings["d_turntable_deck_size", "Deck & queue scale"],
                                subtitle = DesktopStrings["d_turntable_deck_size_hint", "Scales track metadata, tabs, and queue rows"],
                                value = deckScale,
                                min = DesktopAppearanceSettings.MIN_TURNTABLE_DECK_SCALE,
                                max = DesktopAppearanceSettings.MAX_TURNTABLE_DECK_SCALE,
                                onValueChange = DesktopAppearanceSettings::setTurntableDeckScale,
                            )
                            if (!isDefaultScales) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    DesktopGlassPillButton(
                                        text = DesktopStrings["reset_to_default", "Reset to default"],
                                        onClick = DesktopAppearanceSettings::resetTurntableLayoutScales,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val miniPlayerStyle by DesktopAppearanceSettings.miniPlayerStyle.collectAsState()
            val miniStyleValue = when (miniPlayerStyle) {
                DesktopMiniPlayerStyle.DEFAULT -> DesktopStrings["d_mini_player_style_default", "Default"]
                DesktopMiniPlayerStyle.STYLE_1 -> DesktopStrings["d_mini_player_style_1", "Style 1"]
            }
            row(DesktopStrings["d_mini_player_style", "Mini Player style"], "mini player", "compact", "style") {
                DesktopExpandableSettingsBranch(
                    icon = Icons.Rounded.Tune,
                    title = DesktopStrings["d_mini_player_style", "Mini Player style"],
                    subtitle = DesktopStrings["d_mini_player_style_subtitle", "Choose the layout of the floating Mini Player window"],
                    value = miniStyleValue,
                    expanded = miniStyleOpen || searching,
                    onToggleExpand = { miniStyleOpen = !miniStyleOpen },
                ) {
                    MiniPlayerStyleCards(
                        selected = miniPlayerStyle,
                        onSelect = DesktopAppearanceSettings::setMiniPlayerStyle,
                    )
                }
            }
        }
    }

    item(key = "cat_appearance_artwork") {
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["d_player_artwork", "Player & artwork"],
        ) {
            row(DesktopStrings["full_screen_cover_art", "Full-screen cover art"]) {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Album,
                    title = DesktopStrings["full_screen_cover_art", "Full-screen cover art"],
                    subtitle = DesktopStrings["full_screen_cover_art_subtitle", "Runs the cover to the edges of the player instead of a square sleeve"],
                    trailing = {
                        Switch(checked = state.fullBleedArtwork, onCheckedChange = state.onFullBleedArtworkChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onFullBleedArtworkChange(!state.fullBleedArtwork) },
                )
            }
            row(DesktopStrings["legacy_mesh_gradient", "Legacy mesh gradient"]) {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Album,
                    title = DesktopStrings["legacy_mesh_gradient", "Legacy mesh gradient"],
                    subtitle = DesktopStrings["d_use_the_older_blob_backdrop_behind_the_player", "Use the older blob backdrop behind the player"],
                    trailing = {
                        Switch(checked = state.legacyMeshGradient, onCheckedChange = state.onLegacyMeshGradientChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onLegacyMeshGradientChange(!state.legacyMeshGradient) },
                )
            }
            row(DesktopStrings["d_animated_canvas", "Animated canvas"], "spotify", "canvas") {
                DesktopSettingsRow(
                    icon = BitChordIcons.Play,
                    title = DesktopStrings["d_animated_canvas", "Animated canvas"],
                    subtitle = DesktopStrings["d_show_motion_artwork_when_it_is_available", "Show motion artwork when it is available"],
                    trailing = {
                        Switch(checked = state.animatedCanvas, onCheckedChange = state.onAnimatedCanvasChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onAnimatedCanvasChange(!state.animatedCanvas) },
                )
            }
            row(DesktopStrings["d_animated_artist_banner", "Animated artist banner"]) {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Person,
                    title = DesktopStrings["d_animated_artist_banner", "Animated artist banner"],
                    subtitle = DesktopStrings["d_animated_artist_banner_desc", "Show motion video and animated artwork in artist headers when available"],
                    trailing = {
                        Switch(checked = state.animatedArtistBanner, onCheckedChange = state.onAnimatedArtistBannerChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onAnimatedArtistBannerChange(!state.animatedArtistBanner) },
                )
            }
            if (state.animatedCanvas) {
                row(DesktopStrings["spotify_canvas_setup", "Spotify Canvas setup"], "spotify", "cookie", divided = false) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Extension,
                        title = DesktopStrings["spotify_canvas_setup", "Spotify Canvas setup"],
                        subtitle = if (state.spotifyCanvasReady) {
                            DesktopStrings["d_connected", "Connected"]
                        } else {
                            "To use Spotify Canvas, provide your Spotify sp_dc cookie."
                        },
                        onClick = { state.onNavigate(DesktopSettingsPage.SPOTIFY_CANVAS) },
                    )
                }
            }
        }
    }
}

internal fun LazyListScope.desktopSettingsPerformanceSection(
    search: SettingsSearchFilter,
    state: DesktopSettingsUiState,
    onConfirmEnableHighPerformance: () -> Unit,
) {
    item(key = "cat_performance") {
        val highPerformanceMode by DesktopAppearanceSettings.highPerformanceMode.collectAsState()
        val selectedRefreshRate by DesktopAppearanceSettings.performanceRefreshRate.collectAsState()
        val supportedRefreshRates = remember { DesktopDisplayPerformance.supportedRefreshRates() }
        val jvmProfile by DesktopJvmProfile.profile.collectAsState()
        val restartRequired by DesktopJvmProfile.restartRequired.collectAsState()
        var telemetryTick by remember { mutableStateOf(0) }
        var hpRefreshOpen by remember { mutableStateOf(false) }
        val telemetry = remember(telemetryTick) { DesktopJvmProfile.runtimeTelemetry() }
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["performance", "Performance"],
        ) {
            val hpTitle = DesktopStrings["high_performance_mode", "High performance mode"]
            row(hpTitle, "performance", "refresh rate", "hz", "fps", "smooth", "blur", "animation") {
                Column(Modifier.fillMaxWidth()) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Bolt,
                        title = hpTitle,
                        subtitle = if (highPerformanceMode) {
                            DesktopStrings.format(
                                "d_high_performance_active_hint",
                                selectedRefreshRate,
                                fallback = "Targeting %1\$d Hz with full animations and dynamic blur active. Turning on Reduce animation or Reduce dynamic blur will disable this mode.",
                            )
                        } else {
                            DesktopStrings[
                                "d_high_performance_hint",
                                "Enables full animations, dynamic blur, and your display's higher refresh rate. Turning this on automatically disables Reduce animation and Reduce dynamic blur.",
                            ]
                        },
                        trailing = {
                            Switch(
                                checked = highPerformanceMode,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        onConfirmEnableHighPerformance()
                                    } else {
                                        DesktopAppearanceSettings.setHighPerformanceMode(false)
                                    }
                                },
                                colors = desktopSwitchColors(),
                            )
                        },
                        onClick = {
                            if (highPerformanceMode) {
                                DesktopAppearanceSettings.setHighPerformanceMode(false)
                            } else {
                                onConfirmEnableHighPerformance()
                            }
                        },
                    )
                    DesktopSettingsEffectNote(
                        text = DesktopStrings[
                            "d_performance_effects_summary",
                            "If frame rate feels heavy on integrated GPUs, lower Liquid Glass level to Medium/Low or turn on Better performance for glass in Appearance.",
                        ],
                    )
                }
            }
            if (highPerformanceMode) {
                val refreshTitle = DesktopStrings["refresh_rate", "Refresh rate"]
                row(refreshTitle, "hz", "fps", "frame rate", divided = false) {
                    DesktopExpandableSubBranch(
                        title = refreshTitle,
                        value = "$selectedRefreshRate Hz",
                        expanded = hpRefreshOpen || search.isSearching,
                        onToggleExpand = { hpRefreshOpen = !hpRefreshOpen },
                    ) {
                        PillSegmentedControl(
                            options = supportedRefreshRates.map { "$it Hz" },
                            selectedIndex = supportedRefreshRates.indexOf(selectedRefreshRate).coerceAtLeast(0),
                            onSelect = { index ->
                                DesktopAppearanceSettings.setPerformanceRefreshRate(supportedRefreshRates[index])
                            },
                        )
                    }
                }
            }
            val jvmTitle = DesktopStrings["d_jvm_profile", "Memory & GC profile"]
            row(jvmTitle, "memory", "heap", "gc", "ram", "g1gc", "zgc", "xmx") {
                Column(Modifier.fillMaxWidth()) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Storage,
                        title = jvmTitle,
                        subtitle = DesktopStrings.format(
                            "d_jvm_telemetry_subtitle",
                            telemetry.usedMb,
                            telemetry.maxMb,
                            telemetry.activeGc,
                            fallback = "Active: %1\$d / %2\$d MB heap · %3\$s",
                        ),
                        value = jvmProfileLabel(jvmProfile),
                        onClick = { state.onNavigate(DesktopSettingsPage.CHOICE_JVM_PROFILE) },
                    )
                    if (restartRequired) {
                        DesktopSettingsEffectNote(
                            text = DesktopStrings[
                                "d_jvm_restart_required",
                                "Restart BitChord Desktop to apply the new heap and garbage collector settings.",
                            ],
                            isWarning = true,
                        )
                    }
                }
            }
            val trimTitle = DesktopStrings["d_trim_memory", "Free unused memory"]
            row(trimTitle, "gc", "ram", "trim", "cache", "heap") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.DeleteSweep,
                    title = trimTitle,
                    subtitle = DesktopStrings[
                        "d_trim_memory_subtitle",
                        "Trims cached artwork and runs garbage collection immediately",
                    ],
                    onClick = {
                        DesktopJvmProfile.trimMemoryNow()
                        telemetryTick++
                    },
                )
            }
        }
    }
}

internal fun LazyListScope.desktopSettingsLyricsSection(
    search: SettingsSearchFilter,
    state: DesktopSettingsUiState,
) {
    item(key = "cat_lyrics") {
        var syncedOptionsOpen by remember { mutableStateOf(false) }
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["open_lyrics", "Lyrics"],
        ) {
            row(DesktopStrings["synced_lyrics", "Synced lyrics"]) {
                DesktopSettingsRow(
                    icon = BitChordIcons.LyricsQuote,
                    title = DesktopStrings["synced_lyrics", "Synced lyrics"],
                    subtitle = DesktopStrings["synced_lyrics_subtitle", "Lights up the words on the player as they're sung"],
                    trailing = {
                        Switch(checked = state.syncedLyrics, onCheckedChange = state.onSyncedLyricsChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onSyncedLyricsChange(!state.syncedLyrics) },
                )
            }
            if (state.syncedLyrics) {
                val hideLyricsPreview by DesktopAppearanceSettings.hideLyricsPreview.collectAsState()
                val autoHideVideoLyrics by DesktopAppearanceSettings.autoHideLyricsInVideo.collectAsState()
                row(
                    DesktopStrings["d_synced_lyrics_options", "Synced lyrics options"],
                    DesktopStrings["d_blur_unfocused_lyrics", "Blur unfocused lyrics"],
                    DesktopStrings["d_hide_player_lyrics", "Hide lyrics preview in player"],
                    DesktopStrings["d_auto_hide_video_lyrics", "Auto-hide lyrics in video mode"],
                    "blur", "preview", "video",
                    divided = false,
                ) {
                    DesktopExpandableSubBranch(
                        title = DesktopStrings["d_synced_lyrics_options", "Synced lyrics options"],
                        expanded = syncedOptionsOpen || search.isSearching,
                        onToggleExpand = { syncedOptionsOpen = !syncedOptionsOpen },
                    ) {
                        DesktopSettingsSubRow(
                            title = DesktopStrings["d_blur_unfocused_lyrics", "Blur unfocused lyrics"],
                            subtitle = DesktopStrings["d_keeps_the_spotlight_on_the_current_line", "Keeps the spotlight on the current line"],
                            checked = state.lyricsBlur,
                            onCheckedChange = state.onLyricsBlurChange,
                            insetStart = 0.dp,
                            endPadding = 0.dp,
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                        DesktopSettingsSubRow(
                            title = DesktopStrings["d_hide_player_lyrics", "Hide lyrics preview in player"],
                            subtitle = DesktopStrings["d_hide_player_lyrics_subtitle", "Hides the synced lyric line above the scrubber in the main player"],
                            checked = hideLyricsPreview,
                            onCheckedChange = DesktopAppearanceSettings::setHideLyricsPreview,
                            insetStart = 0.dp,
                            endPadding = 0.dp,
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = DesktopCardEdge)
                        DesktopSettingsSubRow(
                            title = DesktopStrings["d_auto_hide_video_lyrics", "Auto-hide lyrics in video mode"],
                            subtitle = DesktopStrings["d_auto_hide_video_lyrics_subtitle", "Hides the lyric strip above the scrubber while watching a music video; you can still re-enable it from the menu"],
                            checked = autoHideVideoLyrics,
                            onCheckedChange = DesktopAppearanceSettings::setAutoHideLyricsInVideo,
                            insetStart = 0.dp,
                            endPadding = 0.dp,
                        )
                    }
                }
                row(DesktopStrings["lyrics_sources", "Lyrics sources"]) {
                    DesktopSettingsRow(
                        icon = BitChordIcons.LyricsQuote,
                        title = DesktopStrings["lyrics_sources", "Lyrics sources"],
                        subtitle = state.enabledLyricsSources.joinToString(", ").ifEmpty { "None. Lyrics will not be fetched." },
                        onClick = { state.onNavigate(DesktopSettingsPage.LYRICS_SOURCES) },
                    )
                }
                val translationLang by DesktopTranslationSetting.language.collectAsState()
                row(DesktopStrings["translation_language", "Translation language"]) {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Language,
                        title = DesktopStrings["translation_language", "Translation language"],
                        subtitle = DesktopTranslationSetting.describe(translationLang),
                        onClick = { state.onNavigate(DesktopSettingsPage.TRANSLATION_LANGUAGE) },
                    )
                }
            }
        }
    }
}

internal fun LazyListScope.desktopSettingsLocalMusicSection(
    search: SettingsSearchFilter,
    state: DesktopSettingsUiState,
) {
    item(key = "cat_local_music") {
        var folderLabel by remember { mutableStateOf(DesktopLocalMusic.folderLabel()) }
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["local_music", "Local Music"],
        ) {
            row(DesktopStrings["d_local_music_folder", "Local music folder"], folderLabel) {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Folder,
                    title = DesktopStrings["d_local_music_folder", "Local music folder"],
                    subtitle = folderLabel,
                    onClick = {
                        state.onChooseLocalMusicFolder { folderLabel = DesktopLocalMusic.folderLabel() }
                    },
                )
            }
            if (DesktopLocalMusic.folder() != null) {
                row(DesktopStrings["use_all_audio_folders", "Use all audio folders"]) {
                    DesktopSettingsRow(
                        icon = BitChordIcons.Library,
                        title = DesktopStrings["use_all_audio_folders", "Use all audio folders"],
                        subtitle = DesktopStrings["use_all_audio_folders_subtitle", "Remove the folder limit and scan music across the device"],
                        onClick = {
                            DesktopLocalMusic.setFolder(null)
                            folderLabel = DesktopLocalMusic.folderLabel()
                            state.onLocalMusicFolderChanged()
                        },
                    )
                }
            }
            row(DesktopStrings["filter_non_music_audio", "Filter non-music audio"], "wav", "short clips") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Tune,
                    title = DesktopStrings["filter_non_music_audio", "Filter non-music audio"],
                    subtitle = DesktopStrings["filter_non_music_audio_subtitle", "Hides clips under 30 seconds, WAV files, voice notes, recordings and system sounds"],
                    trailing = {
                        Switch(checked = state.filterNonMusicAudio, onCheckedChange = state.onFilterNonMusicAudioChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onFilterNonMusicAudioChange(!state.filterNonMusicAudio) },
                )
            }
        }
    }
}

internal fun LazyListScope.desktopSettingsStorageSection(search: SettingsSearchFilter) {
    item(key = "cat_storage") {
        var limitMb by remember { mutableStateOf(DesktopMediaCache.limitMb()) }
        var cleared by remember { mutableStateOf<String?>(null) }
        var imagesCleared by remember { mutableStateOf(false) }
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["storage", "Storage"],
        ) {
            row(DesktopStrings["song_cache_limit", "Song cache limit"], "cache", "storage") {
                DesktopSettingsSliderRow(
                    icon = Icons.Rounded.Storage,
                    title = DesktopStrings["song_cache_limit", "Song cache limit"],
                    subtitle = if (limitMb > DesktopMediaCache.WARNING_MB) {
                        "Keeps up to ${formatCacheSize(limitMb)} on disk. This can take significant free space."
                    } else {
                        "Keeps downloaded audio on disk for instant seeking and replays"
                    },
                    valueText = formatCacheSize(limitMb),
                    value = limitMb.toFloat(),
                    onValueChange = { limitMb = it.roundToInt() },
                    onValueChangeFinished = { DesktopMediaCache.setLimitMb(limitMb) },
                    valueRange = DesktopMediaCache.MIN_LIMIT_MB.toFloat()..DesktopMediaCache.MAX_LIMIT_MB.toFloat(),
                    steps = 18,
                )
            }
            row(DesktopStrings["d_clear_song_cache", "Clear song cache"], "cache") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.DeleteSweep,
                    title = DesktopStrings["d_clear_song_cache", "Clear song cache"],
                    subtitle = cleared ?: "Frees space used by downloaded audio",
                    onClick = {
                        DesktopMediaCache.clear()
                        cleared = DesktopStrings["d_song_cache_cleared", "Song cache cleared"]
                    },
                )
            }
            row(DesktopStrings["d_clear_image_cache", "Clear image cache"], "artwork", "cache") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.DeleteSweep,
                    title = DesktopStrings["d_clear_image_cache", "Clear image cache"],
                    subtitle = if (imagesCleared) {
                        DesktopStrings["d_image_cache_cleared", "Image cache cleared"]
                    } else {
                        "Frees space used by album artwork"
                    },
                    onClick = {
                        DesktopArtworkCache.clear()
                        imagesCleared = true
                    },
                )
            }
        }
    }
}

internal fun LazyListScope.desktopSettingsBackupSearchSection(
    search: SettingsSearchFilter,
    state: DesktopSettingsUiState,
) {
    item(key = "search_backup_restore") {
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["d_backup_restore", "Backup and Restore"],
        ) {
            val replayTitle = DesktopStrings["replay", "Replay"]
            row(replayTitle, "stats", "history", "wrapped", "genres", "backup", "restore") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.BarChart,
                    title = replayTitle,
                    subtitle = DesktopStrings["replay_subtitle", "Your top songs, artists, albums and genres"],
                    onClick = { state.onNavigate(DesktopSettingsPage.BACKUP_AND_RESTORE) },
                )
            }
            val driveTitle = DesktopStrings["d_drive_backup_title", "Google Drive backup"]
            row(driveTitle, "backup", "restore", "google", "drive", "cloud", "byo", "oauth", "replay") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Cloud,
                    title = driveTitle,
                    subtitle = DesktopStrings["d_drive_backup_row_subtitle", "Manual and automatic backups saved in your Google Drive app folder"],
                    onClick = { state.onNavigate(DesktopSettingsPage.GOOGLE_DRIVE_BACKUP) },
                )
            }
            val exportTitle = DesktopStrings["d_export_backup", "Export backup to file"]
            row(exportTitle, "backup", "json", "import", "restore") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Backup,
                    title = exportTitle,
                    subtitle = DesktopStrings["d_backup_restore_subtitle", "Save and restore your library, playlists, listening history, and settings"],
                    onClick = { state.onNavigate(DesktopSettingsPage.BACKUP_AND_RESTORE) },
                )
            }
        }
    }
}

internal fun LazyListScope.desktopSettingsMiscSection(
    search: SettingsSearchFilter,
    state: DesktopSettingsUiState,
) {
    item(key = "cat_misc_general") {
        DesktopSearchableGroup(
            search = search,
            header = DesktopStrings["miscellaneous", "Miscellaneous"],
        ) {
            row(DesktopStrings["d_dont_repeat_songs_in_current_session", "Don’t repeat songs in current session"]) {
                DesktopSettingsRow(
                    icon = BitChordIcons.Repeat,
                    title = DesktopStrings["d_dont_repeat_songs_in_current_session", "Don’t repeat songs in current session"],
                    subtitle = DesktopStrings["d_autoplay_wont_suggest_a_song_already_played_or_suggested", "AutoPlay won’t suggest a song already played or suggested this session"],
                    trailing = {
                        Switch(checked = state.dontRepeatSuggestions, onCheckedChange = state.onDontRepeatSuggestionsChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onDontRepeatSuggestionsChange(!state.dontRepeatSuggestions) },
                )
            }
            row(DesktopStrings["show_nerd_stats", "Show stats for nerds"], "stats", "codec", "bitrate") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Info,
                    title = DesktopStrings["show_nerd_stats", "Show stats for nerds"],
                    subtitle = DesktopStrings["show_nerd_stats_subtitle", "Codec, bitrate and sample rate on the player"],
                    trailing = {
                        Switch(checked = state.showNerdStats, onCheckedChange = state.onShowNerdStatsChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onShowNerdStatsChange(!state.showNerdStats) },
                )
            }
            val showWelcome by DesktopAppearanceSettings.showWelcomeMessage.collectAsState()
            row(
                DesktopStrings["d_show_welcome_message", "Show welcome message on startup"],
                DesktopStrings["d_show_welcome_message_subtitle", "Display a dismissible greeting when opening BitChord Desktop"],
                "welcome",
                "startup",
            ) {
                DesktopSettingsRow(
                    icon = Icons.Rounded.WavingHand,
                    title = DesktopStrings["d_show_welcome_message", "Show welcome message on startup"],
                    subtitle = DesktopStrings["d_show_welcome_message_subtitle", "Display a dismissible greeting when opening BitChord Desktop"],
                    trailing = {
                        Switch(
                            checked = showWelcome,
                            onCheckedChange = DesktopAppearanceSettings::setShowWelcomeMessage,
                            colors = desktopSwitchColors(),
                        )
                    },
                    onClick = { DesktopAppearanceSettings.setShowWelcomeMessage(!showWelcome) },
                )
            }
            val autoMusicVideo by DesktopAppearanceSettings.autoMusicVideo.collectAsState()
            val mainPlayerStyle by DesktopAppearanceSettings.mainPlayerStyle.collectAsState()
            val turntableActive = mainPlayerStyle == DesktopMainPlayerStyle.TURNTABLE
            val autoVideoSubtitle = if (turntableActive) {
                "${DesktopStrings["d_auto_music_video_subtitle", "Automatically play video when a track has a music video instead of keeping audio mode"]} · ${DesktopStrings["d_turntable_no_video", "Turntable mode cannot switch to video"]}"
            } else {
                DesktopStrings["d_auto_music_video_subtitle", "Automatically play video when a track has a music video instead of keeping audio mode"]
            }
            row(
                DesktopStrings["d_auto_music_video", "Auto-switch to music video"],
                autoVideoSubtitle,
                "video",
                "music video",
            ) {
                DesktopSettingsRow(
                    icon = Icons.Rounded.OndemandVideo,
                    title = DesktopStrings["d_auto_music_video", "Auto-switch to music video"],
                    subtitle = autoVideoSubtitle,
                    enabled = !turntableActive || autoMusicVideo,
                    trailing = {
                        Switch(
                            checked = autoMusicVideo && !turntableActive,
                            enabled = !turntableActive || autoMusicVideo,
                            onCheckedChange = { enabled ->
                                if (turntableActive && enabled) {
                                    DesktopPlayerHost.showMessage(
                                        DesktopStrings["d_turntable_no_video", "Turntable mode cannot switch to video"],
                                    )
                                } else {
                                    DesktopAppearanceSettings.setAutoMusicVideo(enabled)
                                }
                            },
                            colors = desktopSwitchColors(),
                        )
                    },
                    onClick = {
                        if (turntableActive && !autoMusicVideo) {
                            DesktopPlayerHost.showMessage(
                                DesktopStrings["d_turntable_no_video", "Turntable mode cannot switch to video"],
                            )
                        } else {
                            DesktopAppearanceSettings.setAutoMusicVideo(!autoMusicVideo)
                        }
                    },
                )
            }
            val swipeBackGesture by DesktopAppearanceSettings.swipeBackGesture.collectAsState()
            row(
                DesktopStrings["d_swipe_back_gesture", "Two-finger swipe back gesture"],
                DesktopStrings["d_swipe_back_gesture_subtitle", "Go back using the mouse back button or left-to-right two-finger swipe"],
                "gesture",
                "swipe",
            ) {
                DesktopSettingsRow(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    title = DesktopStrings["d_swipe_back_gesture", "Two-finger swipe back gesture"],
                    subtitle = DesktopStrings["d_swipe_back_gesture_subtitle", "Go back using the mouse back button or left-to-right two-finger swipe"],
                    trailing = {
                        Switch(
                            checked = swipeBackGesture,
                            onCheckedChange = DesktopAppearanceSettings::setSwipeBackGesture,
                            colors = desktopSwitchColors(),
                        )
                    },
                    onClick = { DesktopAppearanceSettings.setSwipeBackGesture(!swipeBackGesture) },
                )
            }
            row(DesktopStrings["d_tray_icon", "Tray icon"], "tray", "background") {
                DesktopSettingsRow(
                    icon = Icons.Rounded.Computer,
                    title = DesktopStrings["d_tray_icon", "Tray icon"],
                    subtitle = DesktopStrings["d_show_bitchord_in_the_system_tray_with_playback_controls", "Show BitChord in the system tray, with playback controls"],
                    trailing = {
                        Switch(checked = state.trayIconEnabled, onCheckedChange = state.onTrayIconChange, colors = desktopSwitchColors())
                    },
                    onClick = { state.onTrayIconChange(!state.trayIconEnabled) },
                )
            }
            if (state.trayIconEnabled) {
                row(DesktopStrings["d_keep_playing_when_closed", "Keep playing when closed"], "tray", "close", divided = false) {
                    DesktopSettingsSubRow(
                        title = DesktopStrings["d_keep_playing_when_closed", "Keep playing when closed"],
                        subtitle = DesktopStrings["d_closing_the_window_leaves_bitchord_in_the_tray_instead_o", "Closing the window leaves BitChord in the tray instead of quitting"],
                        checked = state.closeToTray,
                        onCheckedChange = state.onCloseToTrayChange,
                    )
                }
            }
        }
    }
}

internal fun LazyListScope.desktopSettingsLanguageSection(
    page: DesktopSettingsPage,
    searching: Boolean,
    search: SettingsSearchFilter,
    state: DesktopSettingsUiState,
) {
    if (page == DesktopSettingsPage.LANGUAGE) {
        item(key = "cat_language") {
            val chosen by DesktopStrings.language.collectAsState()
            DesktopChoiceGroup(
                options = DesktopStrings.available,
                selected = DesktopStrings.available.firstOrNull { it.tag == chosen } ?: DesktopStrings.available.first(),
                label = { it.label },
                detail = { if (it.tag.isBlank()) DesktopStrings["d_follow_os_language", "Follow operating system language"] else it.tag },
                footer = DesktopStrings["d_language_footer", "Applies immediately across menus, player labels and notifications."],
                onSelect = { DesktopStrings.setLanguage(it.tag) },
            )
        }
    } else if (searching) {
        item(key = "search_language") {
            DesktopSearchableGroup(search, header = DesktopStrings["language", "Language"]) {
                row(DesktopStrings["app_language", "App language"], DesktopStrings.languageLabel(), "locale") {
                    DesktopSettingsRow(
                        icon = Icons.Rounded.Language,
                        title = DesktopStrings["app_language", "App language"],
                        value = DesktopStrings.languageLabel(),
                        onClick = { state.onNavigate(DesktopSettingsPage.LANGUAGE) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MainPlayerStyleCards(
    selected: DesktopMainPlayerStyle,
    onSelect: (DesktopMainPlayerStyle) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DesktopMainPlayerStyle.entries.forEach { option ->
            val isSelected = option == selected
            val title = when (option) {
                DesktopMainPlayerStyle.DEFAULT -> DesktopStrings["d_main_player_style_default", "Default"]
                DesktopMainPlayerStyle.TURNTABLE -> DesktopStrings["d_main_player_style_turntable", "Turntable"]
            }
            val description = when (option) {
                DesktopMainPlayerStyle.DEFAULT -> DesktopStrings["d_main_player_style_default_desc", "Apple Music layout"]
                DesktopMainPlayerStyle.TURNTABLE -> DesktopStrings["d_main_player_style_turntable_desc", "Vinyl platter & queue deck"]
            }
            StyleSelectorPreviewCard(
                title = title,
                description = description,
                selected = isSelected,
                onClick = { onSelect(option) },
                modifier = Modifier.weight(1f),
            ) { primary, subtle ->
                when (option) {
                    DesktopMainPlayerStyle.DEFAULT -> drawMainPlayerDefaultWireframe(primary, subtle)
                    DesktopMainPlayerStyle.TURNTABLE -> drawMainPlayerTurntableWireframe(primary, subtle)
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerStyleCards(
    selected: DesktopMiniPlayerStyle,
    onSelect: (DesktopMiniPlayerStyle) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DesktopMiniPlayerStyle.entries.forEach { option ->
            val isSelected = option == selected
            val title = when (option) {
                DesktopMiniPlayerStyle.DEFAULT -> DesktopStrings["d_mini_player_style_default", "Default"]
                DesktopMiniPlayerStyle.STYLE_1 -> DesktopStrings["d_mini_player_style_1", "Style 1"]
            }
            val description = when (option) {
                DesktopMiniPlayerStyle.DEFAULT -> DesktopStrings["d_mini_player_style_default_desc", "Classic compact card"]
                DesktopMiniPlayerStyle.STYLE_1 -> DesktopStrings["d_mini_player_style_1_desc", "Capsule & quick drawer"]
            }
            StyleSelectorPreviewCard(
                title = title,
                description = description,
                selected = isSelected,
                onClick = { onSelect(option) },
                modifier = Modifier.weight(1f),
            ) { primary, subtle ->
                when (option) {
                    DesktopMiniPlayerStyle.DEFAULT -> drawDefaultStyleWireframe(
                        primary = primary,
                        subtle = subtle,
                    )

                    DesktopMiniPlayerStyle.STYLE_1 -> drawCapsuleStyleWireframe(
                        primary = primary,
                        subtle = subtle,
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleSelectorPreviewCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    drawWireframe: androidx.compose.ui.graphics.drawscope.DrawScope.(primary: Color, subtle: Color) -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val inkColor = MaterialTheme.colorScheme.onSurface
    val borderColor = if (selected) DesktopAccent else inkColor.copy(alpha = 0.14f)
    val containerColor = if (selected) DesktopAccent.copy(alpha = 0.08f) else inkColor.copy(alpha = 0.03f)
    val lineColor = if (selected) DesktopAccent else inkColor.copy(alpha = 0.56f)
    val subtleColor = inkColor.copy(alpha = if (selected) 0.34f else 0.22f)

    Column(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .border(width = if (selected) 1.5.dp else 1.dp, color = borderColor, shape = shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(inkColor.copy(alpha = 0.04f))
                .border(0.75.dp, inkColor.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawWireframe(lineColor, subtleColor)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = description,
                    color = DesktopSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = DesktopAccent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private fun DrawScope.drawDefaultStyleWireframe(primary: Color, subtle: Color) {
    val cardW = minOf(size.width, size.height * 2.35f)
    val cardH = size.height
    val left = (size.width - cardW) / 2f
    val top = 0f
    val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
    val thinStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)

    drawRoundRect(
        color = primary,
        topLeft = Offset(left, top),
        size = Size(cardW, cardH),
        cornerRadius = CornerRadius(6.dp.toPx()),
        style = stroke,
    )

    // Top-left square art outline
    val artSize = cardH * 0.36f
    val padX = cardW * 0.08f
    val padY = cardH * 0.14f
    drawRoundRect(
        color = primary,
        topLeft = Offset(left + padX, top + padY),
        size = Size(artSize, artSize),
        cornerRadius = CornerRadius(3.dp.toPx()),
        style = thinStroke,
    )

    // Title + artist lines beside art
    val metaX = left + padX + artSize + cardW * 0.06f
    drawLine(
        color = primary,
        start = Offset(metaX, top + padY + artSize * 0.28f),
        end = Offset(metaX + cardW * 0.36f, top + padY + artSize * 0.28f),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
    )
    drawLine(
        color = subtle,
        start = Offset(metaX, top + padY + artSize * 0.68f),
        end = Offset(metaX + cardW * 0.24f, top + padY + artSize * 0.68f),
        strokeWidth = 1.5.dp.toPx(),
        cap = StrokeCap.Round,
    )

    // Top-right window controls dots
    for (i in 0 until 3) {
        drawCircle(
            color = subtle,
            radius = 1.5.dp.toPx(),
            center = Offset(left + cardW - padX - i * 5.dp.toPx(), top + padY + 2.dp.toPx()),
        )
    }

    // Scrubber line
    val sliderY = top + cardH * 0.64f
    drawLine(
        color = subtle,
        start = Offset(left + padX, sliderY),
        end = Offset(left + cardW - padX, sliderY),
        strokeWidth = 1.2.dp.toPx(),
        cap = StrokeCap.Round,
    )
    drawLine(
        color = primary,
        start = Offset(left + padX, sliderY),
        end = Offset(left + cardW * 0.45f, sliderY),
        strokeWidth = 1.6.dp.toPx(),
        cap = StrokeCap.Round,
    )

    // Bottom transport buttons centered
    val centerX = left + cardW * 0.5f
    val btnY = top + cardH * 0.82f
    drawCircle(color = primary, radius = 4.2.dp.toPx(), center = Offset(centerX, btnY), style = thinStroke)
    drawCircle(color = subtle, radius = 1.6.dp.toPx(), center = Offset(centerX - 11.dp.toPx(), btnY))
    drawCircle(color = subtle, radius = 1.6.dp.toPx(), center = Offset(centerX + 11.dp.toPx(), btnY))
    drawCircle(color = subtle, radius = 1.2.dp.toPx(), center = Offset(centerX - 19.dp.toPx(), btnY))
    drawCircle(color = subtle, radius = 1.2.dp.toPx(), center = Offset(centerX + 19.dp.toPx(), btnY))
}

private fun DrawScope.drawCapsuleStyleWireframe(primary: Color, subtle: Color) {
    val totalW = minOf(size.width, size.height * 2.55f)
    val cardH = size.height
    val startX = (size.width - totalW) / 2f
    val drawerW = totalW * 0.13f
    val cardLeft = startX + drawerW * 0.72f
    val cardW = totalW - (cardLeft - startX)
    val pillRadius = cardH / 2f
    val leftRadius = 7.dp.toPx()
    val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
    val thinStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)

    // Slide-out drawer outline tucked behind left edge
    val drawerH = cardH * 0.84f
    val drawerTop = (cardH - drawerH) / 2f
    drawRoundRect(
        color = subtle,
        topLeft = Offset(startX, drawerTop),
        size = Size(drawerW + 4.dp.toPx(), drawerH),
        cornerRadius = CornerRadius(5.dp.toPx()),
        style = thinStroke,
    )
    for (i in 0 until 4) {
        drawCircle(
            color = subtle,
            radius = 1.1.dp.toPx(),
            center = Offset(startX + drawerW * 0.36f, drawerTop + drawerH * (0.22f + i * 0.19f)),
        )
    }

    // Asymmetric capsule card outline (rounded left + semicircular pill right)
    val capsulePath = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(cardLeft, 0f, cardLeft + cardW, cardH),
                topLeft = CornerRadius(leftRadius, leftRadius),
                bottomLeft = CornerRadius(leftRadius, leftRadius),
                topRight = CornerRadius(pillRadius, pillRadius),
                bottomRight = CornerRadius(pillRadius, pillRadius),
            ),
        )
    }
    drawPath(path = capsulePath, color = primary, style = stroke)

    // Circular cover art outline inside the right pill end
    val artDiameter = cardH * 0.80f
    val artRadius = artDiameter / 2f
    val artCenter = Offset(cardLeft + cardW - artRadius - cardH * 0.10f, cardH / 2f)
    drawCircle(color = primary, radius = artRadius, center = artCenter, style = thinStroke)

    // Left 3-dot drawer trigger
    val dotX = cardLeft + cardW * 0.075f
    for (i in 0 until 3) {
        drawCircle(
            color = primary,
            radius = 0.9.dp.toPx(),
            center = Offset(dotX, cardH * 0.16f + i * 2.4.dp.toPx()),
        )
    }

    // Text + scrubber + transport column on the left side of the circular cover art
    val contentLeft = cardLeft + cardW * 0.14f
    val contentRight = artCenter.x - artRadius - cardW * 0.06f
    val contentW = (contentRight - contentLeft).coerceAtLeast(16f)

    // Metadata lines
    drawLine(
        color = primary,
        start = Offset(contentLeft, cardH * 0.31f),
        end = Offset(contentLeft + contentW * 0.78f, cardH * 0.31f),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
    )
    drawLine(
        color = subtle,
        start = Offset(contentLeft, cardH * 0.45f),
        end = Offset(contentLeft + contentW * 0.54f, cardH * 0.45f),
        strokeWidth = 1.4.dp.toPx(),
        cap = StrokeCap.Round,
    )

    // Scrubber line
    drawLine(
        color = subtle,
        start = Offset(contentLeft, cardH * 0.62f),
        end = Offset(contentLeft + contentW, cardH * 0.62f),
        strokeWidth = 1.2.dp.toPx(),
        cap = StrokeCap.Round,
    )
    drawLine(
        color = primary,
        start = Offset(contentLeft, cardH * 0.62f),
        end = Offset(contentLeft + contentW * 0.48f, cardH * 0.62f),
        strokeWidth = 1.6.dp.toPx(),
        cap = StrokeCap.Round,
    )

    // Play circle + adjacent controls
    val ctrlCenterX = contentLeft + contentW * 0.5f
    val ctrlY = cardH * 0.81f
    drawCircle(color = primary, radius = 4.2.dp.toPx(), center = Offset(ctrlCenterX, ctrlY), style = thinStroke)
    drawCircle(color = subtle, radius = 1.5.dp.toPx(), center = Offset(ctrlCenterX - 9.dp.toPx(), ctrlY))
    drawCircle(color = subtle, radius = 1.5.dp.toPx(), center = Offset(ctrlCenterX + 9.dp.toPx(), ctrlY))
}

private fun DrawScope.drawMainPlayerDefaultWireframe(primary: Color, subtle: Color) {
    val frameW = minOf(size.width, size.height * 2.1f)
    val frameH = size.height
    val left = (size.width - frameW) / 2f
    val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
    val thinStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)

    drawRoundRect(
        color = primary,
        topLeft = Offset(left, 0f),
        size = Size(frameW, frameH),
        cornerRadius = CornerRadius(6.dp.toPx()),
        style = stroke,
    )
    // Left centered album sleeve
    val artSize = frameH * 0.54f
    val artLeft = left + frameW * 0.14f
    val artTop = (frameH - artSize) / 2f
    drawRoundRect(
        color = primary,
        topLeft = Offset(artLeft, artTop),
        size = Size(artSize, artSize),
        cornerRadius = CornerRadius(4.dp.toPx()),
        style = thinStroke,
    )
    // Right controls / lyrics stack
    val rx = artLeft + artSize + frameW * 0.10f
    val rw = left + frameW * 0.88f - rx
    drawLine(primary, Offset(rx, frameH * 0.28f), Offset(rx + rw * 0.72f, frameH * 0.28f), 2.dp.toPx(), StrokeCap.Round)
    drawLine(subtle, Offset(rx, frameH * 0.44f), Offset(rx + rw * 0.52f, frameH * 0.44f), 1.4.dp.toPx(), StrokeCap.Round)
    drawLine(primary, Offset(rx, frameH * 0.62f), Offset(rx + rw, frameH * 0.62f), 1.3.dp.toPx(), StrokeCap.Round)
    val cx = rx + rw * 0.5f
    drawCircle(primary, 3.6.dp.toPx(), Offset(cx, frameH * 0.80f), style = thinStroke)
    drawCircle(subtle, 1.4.dp.toPx(), Offset(cx - 8.dp.toPx(), frameH * 0.80f))
    drawCircle(subtle, 1.4.dp.toPx(), Offset(cx + 8.dp.toPx(), frameH * 0.80f))
}

private fun DrawScope.drawMainPlayerTurntableWireframe(primary: Color, subtle: Color) {
    val frameW = minOf(size.width, size.height * 2.1f)
    val frameH = size.height
    val left = (size.width - frameW) / 2f
    val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
    val thinStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)

    drawRoundRect(
        color = primary,
        topLeft = Offset(left, 0f),
        size = Size(frameW, frameH),
        cornerRadius = CornerRadius(6.dp.toPx()),
        style = stroke,
    )

    val barY = frameH * 0.78f
    drawLine(subtle, Offset(left + 2.dp.toPx(), barY), Offset(left + frameW - 2.dp.toPx(), barY), 0.9.dp.toPx())

    // Left cropped spinning disc & label inside stage
    val discCenter = Offset(left + frameW * 0.16f, barY * 0.52f)
    val discR = barY * 0.42f
    drawArc(
        color = primary,
        startAngle = -85f,
        sweepAngle = 170f,
        useCenter = false,
        topLeft = Offset(discCenter.x - discR, discCenter.y - discR),
        size = Size(discR * 2f, discR * 2f),
        style = thinStroke,
    )
    drawArc(
        color = subtle,
        startAngle = -55f,
        sweepAngle = 110f,
        useCenter = false,
        topLeft = Offset(discCenter.x - discR * 1.24f, discCenter.y - discR * 1.24f),
        size = Size(discR * 2.48f, discR * 2.48f),
        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
    )
    drawCircle(color = primary, radius = discR * 0.36f, center = discCenter, style = thinStroke)

    // Right artist headline + queue lines
    val rx = left + frameW * 0.44f
    val rw = left + frameW * 0.90f - rx
    drawLine(primary, Offset(rx, frameH * 0.24f), Offset(rx + rw * 0.85f, frameH * 0.24f), 2.5.dp.toPx(), StrokeCap.Round)
    drawLine(subtle, Offset(rx, frameH * 0.38f), Offset(rx + rw * 0.56f, frameH * 0.38f), 1.3.dp.toPx(), StrokeCap.Round)
    drawLine(subtle, Offset(rx, frameH * 0.53f), Offset(rx + rw * 0.92f, frameH * 0.53f), 1.3.dp.toPx(), StrokeCap.Round)
    drawLine(primary, Offset(rx, frameH * 0.65f), Offset(rx + rw * 0.92f, frameH * 0.65f), 1.6.dp.toPx(), StrokeCap.Round)

    // Bottom bar transport dot centered
    val cx = left + frameW * 0.50f
    val cy = frameH * 0.89f
    drawCircle(primary, 3.dp.toPx(), Offset(cx, cy), style = thinStroke)
    drawCircle(subtle, 1.3.dp.toPx(), Offset(cx - 7.dp.toPx(), cy))
    drawCircle(subtle, 1.3.dp.toPx(), Offset(cx + 7.dp.toPx(), cy))
}
