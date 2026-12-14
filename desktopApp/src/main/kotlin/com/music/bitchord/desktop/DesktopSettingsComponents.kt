package com.music.bitchord.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.icons.BitChordIcons
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal val DesktopGroupShape = RoundedCornerShape(14.dp)
internal val DesktopRowPaddingH = 16.dp
internal val DesktopIconSize = 22.dp
internal val DesktopIconGap = 14.dp
internal val DesktopDividerInset = DesktopRowPaddingH + DesktopIconSize + DesktopIconGap

internal val LocalDesktopSubRowStandalone = staticCompositionLocalOf { false }

@Composable
internal fun DesktopSettingsTopHeader(
    title: String,
    badge: String? = null,
    isMain: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            if (!isMain) {
                DesktopToolbarButton(onClick = onBack, size = 36.dp) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        DesktopStrings["back", "Back"],
                        tint = DesktopInk,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!badge.isNullOrBlank()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = badge.uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelSmall,
                    color = DesktopAccent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(DesktopInk.copy(alpha = 0.12f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }
        if (isMain) {
            DesktopSearchField(
                query = query,
                onQueryChange = onQueryChange,
                onSearch = {},
                placeholder = DesktopStrings["settings_search_hint", "Search settings"],
                modifier = Modifier.padding(start = 24.dp).width(280.dp),
            )
        }
    }
}

@Composable
internal fun DesktopGroupedCard(
    header: String? = null,
    footer: String? = null,
    topSpacing: Dp = 20.dp,
    content: @Composable () -> Unit,
) {
    if (header != null) {
        Text(
            text = header.uppercase(Locale.ROOT),
            color = DesktopSecondary,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 6.dp, top = topSpacing, bottom = 8.dp),
        )
    } else if (topSpacing > 0.dp) {
        Spacer(Modifier.height(topSpacing))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .desktopSettingsCardSurface(DesktopGroupShape),
    ) {
        content()
    }
    if (footer != null) {
        Text(
            text = footer,
            color = DesktopSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp),
        )
    }
}

@Composable
internal fun DesktopGroupedDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = DesktopDividerInset),
        thickness = 0.5.dp,
        color = DesktopCardEdge,
    )
}

@Composable
internal fun DesktopSettingsRow(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    badge: String? = null,
    enabled: Boolean = true,
    iconPainter: Painter? = null,
    iconContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .desktopRowClickable(enabled = onClick != null && enabled) { onClick?.invoke() }
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 52.dp)
            .padding(horizontal = DesktopRowPaddingH, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            iconContent != null -> iconContent()
            iconPainter != null -> Icon(iconPainter, null, tint = DesktopInk, modifier = Modifier.size(DesktopIconSize))
            icon != null -> Icon(icon, null, tint = DesktopInk, modifier = Modifier.size(DesktopIconSize))
        }
        Spacer(Modifier.width(DesktopIconGap))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = DesktopInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = badge.uppercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelSmall,
                        color = DesktopAccent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(DesktopInk.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        if (trailing != null) {
            trailing()
        } else if (value != null || onClick != null) {
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopSecondary,
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                BitChordIcons.ChevronRight,
                null,
                tint = DesktopSecondary.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * A top-level settings row that stays collapsed by default and reveals nested controls
 * underneath when clicked (or automatically while searching).
 */
@Composable
internal fun DesktopExpandableSettingsBranch(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    badge: String? = null,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    enabled: Boolean = true,
    insetStart: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "expandBranchChevron",
    )
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .desktopRowClickable(enabled = enabled) { onToggleExpand() }
                .alpha(if (enabled) 1f else 0.45f)
                .heightIn(min = 52.dp)
                .padding(start = DesktopRowPaddingH + insetStart, end = DesktopRowPaddingH, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = DesktopInk, modifier = Modifier.size(DesktopIconSize))
                Spacer(Modifier.width(DesktopIconGap))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = DesktopInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (badge != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = badge.uppercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelSmall,
                            color = DesktopAccent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(DesktopInk.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            if (!value.isNullOrBlank()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = DesktopSecondary.copy(alpha = 0.78f),
                modifier = Modifier.size(20.dp).rotate(chevronAngle),
            )
        }
        AnimatedVisibility(
            visible = expanded && enabled,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = DesktopDividerInset, end = DesktopRowPaddingH, bottom = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DesktopInk.copy(alpha = if (DesktopIsDark) 0.045f else 0.04f))
                    .border(0.5.dp, DesktopCardEdge, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

/**
 * Compact indented sub-branch tucked underneath an enabled toggle setting (such as Liquid Glass
 * or Ambient artwork glow). Collapsed by default so nested options stay out of the way until clicked.
 */
@Composable
internal fun DesktopExpandableSubBranch(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    insetStart: Dp = DesktopDividerInset,
    content: @Composable ColumnScope.() -> Unit,
) {
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "expandSubBranchChevron",
    )
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .desktopRowClickable { onToggleExpand() }
                .padding(start = insetStart, end = DesktopRowPaddingH, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = DesktopInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            if (!value.isNullOrBlank()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = DesktopSecondary,
                modifier = Modifier.size(20.dp).rotate(chevronAngle),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = insetStart, end = DesktopRowPaddingH, bottom = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DesktopInk.copy(alpha = if (DesktopIsDark) 0.045f else 0.04f))
                    .border(0.5.dp, DesktopCardEdge, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun DesktopSettingsEffectNote(
    text: String,
    isWarning: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    insetStart: Dp = DesktopDividerInset,
    insetEnd: Dp = DesktopRowPaddingH,
    bottomPad: Dp = 12.dp,
) {
    val palette = LocalDesktopPalette.current
    val noteShape = RoundedCornerShape(10.dp)
    val bgColor = if (isWarning) {
        Color(0xFFFFB74D).copy(alpha = if (palette.isDark) 0.10f else 0.18f)
    } else {
        palette.ink.copy(alpha = 0.05f)
    }
    val borderColor = if (isWarning) {
        Color(0xFFFFB74D).copy(alpha = if (palette.isDark) 0.28f else 0.42f)
    } else {
        DesktopCardEdge
    }
    val iconTint = if (isWarning) palette.warningIcon else DesktopSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = insetStart, end = insetEnd, bottom = bottomPad)
            .clip(noteShape)
            .background(bgColor)
            .border(0.5.dp, borderColor, noteShape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (isWarning) palette.warningText else DesktopSecondary,
            modifier = Modifier.weight(1f),
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.width(10.dp))
            TextButton(
                onClick = onAction,
                modifier = Modifier.heightIn(min = 28.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopAccent,
                )
            }
        }
    }
}

@Composable
internal fun DesktopLiquidGlassScaleSlider(
    title: String,
    subtitle: String,
    value: Int,
    onValueChange: (Int) -> Unit,
) {
    val clamped = value.coerceIn(
        DesktopAppearanceSettings.MIN_LIQUID_GLASS_SCALE,
        DesktopAppearanceSettings.MAX_LIQUID_GLASS_SCALE,
    )
    DesktopLabeledScaleSlider(
        title = title,
        subtitle = subtitle,
        badgeText = "$clamped / 10",
        value = clamped.toFloat(),
        valueRange = DesktopAppearanceSettings.MIN_LIQUID_GLASS_SCALE.toFloat()..
            DesktopAppearanceSettings.MAX_LIQUID_GLASS_SCALE.toFloat(),
        steps = 8,
        minLabel = "1",
        midLabel = "5",
        maxLabel = "10",
        onValueChange = { raw -> onValueChange(raw.roundToInt()) },
    )
}

@Composable
internal fun DesktopPercentScaleSlider(
    title: String,
    subtitle: String,
    value: Float,
    min: Float,
    max: Float,
    onValueChange: (Float) -> Unit,
) {
    val clamped = value.coerceIn(min, max)
    val pct = (clamped * 100f).roundToInt()
    val minPct = (min * 100f).roundToInt()
    val maxPct = (max * 100f).roundToInt()
    val midPct = ((minPct + maxPct) / 2f).roundToInt()
    val steps = (((maxPct - minPct) / 5) - 1).coerceAtLeast(0)
    DesktopLabeledScaleSlider(
        title = title,
        subtitle = subtitle,
        badgeText = "$pct%",
        value = clamped,
        valueRange = min..max,
        steps = steps,
        minLabel = "$minPct%",
        midLabel = "$midPct%",
        maxLabel = "$maxPct%",
        onValueChange = { raw ->
            val stepped = ((raw * 100f).roundToInt() / 5) * 5 / 100f
            onValueChange(stepped.coerceIn(min, max))
        },
    )
}

@Composable
private fun DesktopLabeledScaleSlider(
    title: String,
    subtitle: String,
    badgeText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    minLabel: String,
    midLabel: String,
    maxLabel: String,
    onValueChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = DesktopInk,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(DesktopInk.copy(alpha = 0.10f))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopInk,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        DesktopBareSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.fillMaxWidth().height(28.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(minLabel, style = MaterialTheme.typography.labelSmall, color = DesktopSecondary)
            Text(midLabel, style = MaterialTheme.typography.labelSmall, color = DesktopSecondary)
            Text(maxLabel, style = MaterialTheme.typography.labelSmall, color = DesktopSecondary)
        }
    }
}

@Composable
internal fun DesktopSettingsSubRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    insetStart: Dp = DesktopDividerInset,
    endPadding: Dp = DesktopRowPaddingH,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .desktopRowClickable(enabled = enabled) { onCheckedChange(!checked) }
            .alpha(if (enabled) 1f else 0.45f)
            .padding(
                start = insetStart,
                end = endPadding,
                top = if (insetStart == 0.dp) 4.dp else if (LocalDesktopSubRowStandalone.current) 10.dp else 2.dp,
                bottom = if (insetStart == 0.dp) 4.dp else 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = DesktopInk)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary, maxLines = 4)
            }
        }
        Spacer(Modifier.width(14.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled, colors = desktopSwitchColors())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DesktopSettingsSliderRow(
    icon: ImageVector,
    title: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    subtitle: String? = null,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Column(Modifier.padding(start = DesktopRowPaddingH, end = DesktopRowPaddingH, top = 12.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = DesktopInk, modifier = Modifier.size(DesktopIconSize))
            Spacer(Modifier.width(DesktopIconGap))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = DesktopInk)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(valueText, style = MaterialTheme.typography.bodyMedium, color = DesktopSecondary)
        }
        DesktopBareSlider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.fillMaxWidth().padding(start = DesktopIconSize + DesktopIconGap),
        )
    }
}

@Composable
internal fun <T> DesktopChoiceGroup(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    footer: String?,
    detail: (@Composable (T) -> String)? = null,
    enabled: (T) -> Boolean = { true },
    onSelect: (T) -> Unit,
) {
    DesktopGroupedCard(footer = footer, topSpacing = 4.dp) {
        options.forEachIndexed { index, option ->
            if (index > 0) DesktopGroupedDivider()
            val available = enabled(option)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .desktopRowClickable(enabled = available) { onSelect(option) }
                    .alpha(if (available) 1f else 0.45f)
                    .heightIn(min = 52.dp)
                    .padding(horizontal = DesktopRowPaddingH, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(label(option), style = MaterialTheme.typography.bodyLarge, color = DesktopInk)
                    detail?.let { desc ->
                        Text(desc(option), style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
                    }
                }
                if (option == selected) {
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        BitChordIcons.Check,
                        DesktopStrings["selected", "Selected"],
                        tint = DesktopAccent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun DesktopBypassedByBitPerfect(bypassed: Boolean, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (bypassed) 0.38f else 1f, label = "bpBypass")
    Column(
        Modifier
            .alpha(alpha)
            .then(
                if (bypassed) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
                            var sideways: Boolean? = null
                            var travel = Offset.Zero
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { change ->
                                    when {
                                        change.changedToUpIgnoreConsumed() -> change.consume()
                                        change.positionChanged() -> {
                                            travel += change.positionChange()
                                            if (sideways == null && travel.getDistance() > viewConfiguration.touchSlop / 2) {
                                                sideways = abs(travel.x) > abs(travel.y)
                                            }
                                            if (sideways == true) change.consume()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        content()
    }
}

@Composable
internal fun DesktopSettingsFooter(onLicenses: () -> Unit, onUpdates: () -> Unit) {
    val version = DesktopSystemInfo.appVersion
    val linkStyles = TextLinkStyles(
        style = SpanStyle(color = DesktopAccent, textDecoration = TextDecoration.Underline),
    )
    Text(
        text = buildAnnotatedString {
            append("BitChord Desktop v$version  ")
            withLink(LinkAnnotation.Url("https://github.com/efzynx/BitChord-Desktop", linkStyles)) {
                append("GitHub")
            }
            append("  ")
            withLink(LinkAnnotation.Url("https://ko-fi.com/efzynx", linkStyles)) {
                append("Ko-fi")
            }
            append("  ")
            withLink(LinkAnnotation.Clickable("updates", linkStyles) { onUpdates() }) {
                append(DesktopStrings["d_updates", "Updates"])
            }
            append("  ")
            withLink(LinkAnnotation.Clickable("licenses", linkStyles) { onLicenses() }) {
                append(DesktopStrings["d_licenses", "Licenses"])
            }
            append("\nDesktop port by ")
            withLink(LinkAnnotation.Url("https://github.com/efzynx", linkStyles)) {
                append("efzynx")
            }
            append(" · Based on BitChord by ")
            withLink(LinkAnnotation.Url("https://github.com/kushagrasinghx/BitChord", linkStyles)) {
                append("Kushagra Singh")
            }
        },
        style = MaterialTheme.typography.labelSmall,
        color = DesktopSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
    )
}

@Composable
internal fun DesktopSourceSettingsRow(
    position: Int,
    config: DesktopSourceConfig,
    status: String?,
    skippedByQuality: Boolean = false,
    onEdit: (() -> Unit)?,
    onToggle: ((Boolean) -> Unit)?,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
) {
    val enabledAlpha = if (config.enabled) 1f else 0.45f
    Row(
        Modifier
            .fillMaxWidth()
            .desktopRowClickable(enabled = onEdit != null) { onEdit?.invoke() }
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$position", color = DesktopSecondary, modifier = Modifier.width(20.dp).alpha(enabledAlpha))
        Icon(
            when (config.kind) {
                DesktopSourceKind.OPENSUBSONIC -> Icons.Rounded.Dns
                DesktopSourceKind.ADDON, DesktopSourceKind.CUSTOM_MODULE, DesktopSourceKind.MODULE -> Icons.Rounded.Extension
                DesktopSourceKind.JIOSAAVN -> Icons.Rounded.GraphicEq
                DesktopSourceKind.YOUTUBE -> Icons.Rounded.PlayCircle
            },
            contentDescription = null,
            tint = DesktopAccent,
            modifier = Modifier.size(21.dp).alpha(enabledAlpha),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).alpha(enabledAlpha)) {
            Text(config.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    skippedByQuality -> "Skipped at this audio quality"
                    status != null -> status
                    !config.isComplete -> "Setup required"
                    config.kind.needsServer -> "Checking…"
                    else -> config.kind.detail
                } + if (!config.allowDownloads) " · " + DesktopStrings["source_downloads_off", "Streaming only"] else "",
                color = if (skippedByQuality) DesktopAccent else DesktopSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (onMoveUp != null) {
            IconButton(onClick = onMoveUp, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.KeyboardArrowUp, "Move source earlier")
            }
        }
        if (onMoveDown != null) {
            IconButton(onClick = onMoveDown, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Move source later")
            }
        }
        if (onToggle == null) {
            Text(DesktopStrings["always_on", "Always on"], color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
        } else {
            Switch(checked = config.enabled, onCheckedChange = onToggle, colors = desktopSwitchColors())
        }
    }
}

@Composable
internal fun DesktopSourceEditorDialog(
    config: DesktopSourceConfig,
    configuredSources: List<DesktopSourceConfig>,
    isNew: Boolean,
    status: String?,
    onDismiss: () -> Unit,
    onSave: (DesktopSourceConfig) -> Unit,
    onRemove: () -> Unit,
    onTest: (DesktopSourceConfig) -> Unit,
) {
    var label by remember(config.id) { mutableStateOf(config.label) }
    var baseUrl by remember(config.id) { mutableStateOf(config.baseUrl) }
    var checking by remember(config.id) { mutableStateOf(false) }
    var message by remember(config.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val candidate = config.copy(label = label.trim(), baseUrl = baseUrl.trim())

    fun identify(thenSave: Boolean) {
        if (candidate.baseUrl.isBlank() || checking) return
        checking = true
        message = null
        scope.launch {
            val outcome = DesktopSourceFormats.identify(candidate.baseUrl)
            checking = false
            outcome.fold(
                onSuccess = { detected ->
                    when (detected) {
                        is DesktopDetectedFormat.Addon -> {
                            val named = candidate.copy(
                                kind = DesktopSourceKind.ADDON,
                                baseUrl = detected.baseUrl,
                                label = candidate.label.ifBlank { detected.manifest.displayName },
                                allowDownloads = detected.manifest.downloadsAllowed,
                            )
                            val duplicate = configuredSources.duplicateOf(named.baseUrl, exceptId = named.id)
                            if (duplicate != null) {
                                message = "Already added as ${duplicate.displayName}"
                            } else {
                                message = "Addon · ${detected.manifest.displayName}"
                                if (thenSave) onSave(named)
                            }
                        }
                        is DesktopDetectedFormat.ModuleIndex -> {
                            val asIndex = candidate.copy(
                                kind = DesktopSourceKind.CUSTOM_MODULE,
                                baseUrl = detected.url.ifBlank { candidate.baseUrl },
                            )
                            message = "Module index · ${detected.moduleCount} modules"
                            if (thenSave) onSave(asIndex)
                        }
                        is DesktopDetectedFormat.ExtensionRegistry -> {
                            val repoUrl = detected.url.ifBlank { candidate.baseUrl }
                            val added = if (thenSave) DesktopPersistence().addExtensionRepoUrl(repoUrl) else false
                            message = "Extension registry · ${detected.registry.extensions.size} extensions"
                            if (thenSave) {
                                if (added) onDismiss() else message = "Extension registry already saved"
                            }
                        }
                        is DesktopDetectedFormat.Unsupported -> message = detected.reason
                    }
                },
                onFailure = { message = it.message ?: "Nothing answered at that address" },
            )
        }
    }

    DesktopDialogPanel(
        onDismiss = onDismiss,
        maxWidth = 480,
        popup = true,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (isNew) DesktopStrings["d_add_source", "Add a source"] else config.displayName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = DesktopInk,
            )
            DesktopGlassTextField(
                value = baseUrl,
                onValueChange = {
                    baseUrl = it
                    message = null
                },
                label = DesktopStrings["d_addon_url", "Addon URL"],
                placeholder = "https://example.com/addon",
            )
            Text(
                DesktopStrings[
                    "d_an_addon_server",
                    "An addon server — BitChord asks it over plain HTTP and runs no code from it. A compatible module index also works and is stored as one.",
                ],
                color = DesktopSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            DesktopGlassTextField(
                value = label,
                onValueChange = { label = it },
                label = DesktopStrings["d_name_optional", "Name (optional)"],
                placeholder = DesktopStrings["d_my_music_source", "My music source"],
                onSubmit = { identify(thenSave = true) },
            )
            (message ?: status)?.let {
                Text(it, color = DesktopSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isNew) {
                        DesktopGlassPillButton(
                            text = DesktopStrings["remove", "Remove"],
                            destructive = true,
                            onClick = onRemove,
                        )
                    }
                    DesktopGlassPillButton(
                        text = DesktopStrings["cancel", "Cancel"],
                        onClick = onDismiss,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopGlassPillButton(
                        text = if (checking) DesktopStrings["d_checking", "Checking…"] else DesktopStrings["test", "Test"],
                        enabled = candidate.baseUrl.isNotBlank() && !checking,
                        onClick = {
                            onTest(candidate)
                            identify(thenSave = false)
                        },
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["save", "Save"],
                        accent = true,
                        enabled = candidate.baseUrl.isNotBlank() && !checking,
                        onClick = { identify(thenSave = true) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun DesktopOpenSubsonicEditorDialog(
    config: DesktopSourceConfig,
    configuredSources: List<DesktopSourceConfig>,
    isNew: Boolean,
    status: String?,
    onDismiss: () -> Unit,
    onSave: (DesktopSourceConfig) -> Unit,
    onRemove: () -> Unit,
    onTest: (DesktopSourceConfig) -> Unit,
) {
    var baseUrl by remember(config.id) { mutableStateOf(config.baseUrl) }
    var username by remember(config.id) { mutableStateOf(config.username) }
    var password by remember(config.id) { mutableStateOf(config.password) }
    var label by remember(config.id) { mutableStateOf(config.label) }
    var useLegacyAuth by remember(config.id) { mutableStateOf(config.useLegacyAuth) }
    var showPassword by remember(config.id) { mutableStateOf(false) }
    var checking by remember(config.id) { mutableStateOf(false) }
    var message by remember(config.id) { mutableStateOf<String?>(null) }
    var isError by remember(config.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun currentCandidate(): DesktopSourceConfig = config.copy(
        kind = DesktopSourceKind.OPENSUBSONIC,
        baseUrl = DesktopOpenSubsonic.normalizeBaseUrl(baseUrl),
        username = username.trim(),
        password = password,
        label = label.trim(),
        useLegacyAuth = useLegacyAuth,
    )

    fun testAndOptionallySave(thenSave: Boolean) {
        val candidate = currentCandidate()
        if (candidate.baseUrl.isBlank() || (candidate.username.isBlank() && candidate.password.isBlank()) || checking) {
            return
        }
        val duplicate = configuredSources.duplicateOf(
            url = candidate.baseUrl,
            exceptId = candidate.id,
            kind = DesktopSourceKind.OPENSUBSONIC,
            username = candidate.username,
        )
        if (thenSave && duplicate != null) {
            isError = true
            message = "Already added as ${duplicate.displayName}"
            return
        }
        checking = true
        isError = false
        message = null
        scope.launch {
            val outcome = DesktopOpenSubsonic.health(candidate)
            checking = false
            outcome.fold(
                onSuccess = { info ->
                    isError = false
                    message = info.summary
                    if (thenSave) {
                        val finalLabel = candidate.label.ifBlank { info.serverName }
                        onSave(
                            candidate.copy(
                                label = finalLabel,
                                allowDownloads = info.downloadAllowed,
                            ),
                        )
                    } else {
                        onTest(candidate.copy(allowDownloads = info.downloadAllowed))
                    }
                },
                onFailure = { failure ->
                    isError = true
                    message = DesktopAddonClient.redactUrlsInText(
                        failure.message ?: "Could not reach OpenSubsonic server",
                    )
                },
            )
        }
    }

    val canSubmit = baseUrl.isNotBlank() && (username.isNotBlank() || password.isNotBlank()) && !checking

    DesktopDialogPanel(
        onDismiss = onDismiss,
        maxWidth = 480,
        popup = true,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (isNew) {
                    DesktopStrings["d_add_opensubsonic", "Add OpenSubsonic server"]
                } else {
                    config.displayName
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = DesktopInk,
            )
            Text(
                text = DesktopStrings[
                    "d_opensubsonic_desc",
                    "Connect Navidrome, Gonic, Airsonic, or any OpenSubsonic server to search and browse artists, albums, playlists, Home shelves, and stream.",
                ],
                color = DesktopSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            DesktopGlassTextField(
                value = baseUrl,
                onValueChange = {
                    baseUrl = it
                    message = null
                    isError = false
                },
                label = DesktopStrings["d_opensubsonic_url", "Server URL"],
                placeholder = "https://music.example.com",
            )
            DesktopGlassTextField(
                value = username,
                onValueChange = {
                    username = it
                    message = null
                    isError = false
                },
                label = DesktopStrings["d_opensubsonic_username", "Username (optional if using API key)"],
                placeholder = "username",
            )
            Box(Modifier.fillMaxWidth()) {
                DesktopGlassTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        message = null
                        isError = false
                    },
                    label = DesktopStrings["d_opensubsonic_password", "Password or API key"],
                    placeholder = "••••••••",
                    isPassword = !showPassword,
                    onSubmit = { testAndOptionallySave(thenSave = true) },
                )
                IconButton(
                    onClick = { showPassword = !showPassword },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 5.dp).size(32.dp),
                ) {
                    Icon(
                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = DesktopSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            DesktopGlassTextField(
                value = label,
                onValueChange = { label = it },
                label = DesktopStrings["d_name_optional", "Name (optional)"],
                placeholder = "Navidrome",
                onSubmit = { testAndOptionallySave(thenSave = true) },
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = DesktopStrings["d_opensubsonic_legacy_auth", "Legacy password auth"],
                        style = MaterialTheme.typography.bodyMedium,
                        color = DesktopInk,
                    )
                    Text(
                        text = DesktopStrings[
                            "d_opensubsonic_legacy_auth_subtitle",
                            "Use enc:password instead of salted MD5 token for older servers",
                        ],
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                    )
                }
                Switch(
                    checked = useLegacyAuth,
                    onCheckedChange = { useLegacyAuth = it },
                    colors = desktopSwitchColors(),
                )
            }
            (message ?: status)?.let { feedback ->
                Text(
                    text = feedback,
                    color = if (isError) DesktopAccent else DesktopSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isNew) {
                        DesktopGlassPillButton(
                            text = DesktopStrings["remove", "Remove"],
                            destructive = true,
                            enabled = !checking,
                            onClick = onRemove,
                        )
                    }
                    DesktopGlassPillButton(
                        text = DesktopStrings["cancel", "Cancel"],
                        onClick = onDismiss,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopGlassPillButton(
                        text = if (checking) DesktopStrings["d_checking", "Checking…"] else DesktopStrings["test", "Test"],
                        enabled = canSubmit,
                        onClick = { testAndOptionallySave(thenSave = false) },
                    )
                    DesktopGlassPillButton(
                        text = DesktopStrings["save", "Save"],
                        accent = true,
                        enabled = canSubmit,
                        onClick = { testAndOptionallySave(thenSave = true) },
                    )
                }
            }
        }
    }
}

internal fun settingsPageTitle(page: DesktopSettingsPage): String = when (page) {
    DesktopSettingsPage.MAIN -> DesktopStrings["settings", "Settings"]
    DesktopSettingsPage.SOURCES -> DesktopStrings["d_sources_and_extensions", "Sources and extensions"]
    DesktopSettingsPage.EXTENSIONS -> DesktopStrings["d_extensions_title", "Extensions"]
    DesktopSettingsPage.EXTENSION_REPO -> DesktopStrings["d_extensions_repo_title", "Extension repository"]
    DesktopSettingsPage.DOWNLOADS -> DesktopStrings["download_channel_name", "Downloads"]
    DesktopSettingsPage.PLAYBACK -> DesktopStrings["playback", "Playback"]
    DesktopSettingsPage.APPEARANCE -> DesktopStrings["appearance", "Appearance"]
    DesktopSettingsPage.PERFORMANCE -> DesktopStrings["performance", "Performance"]
    DesktopSettingsPage.LYRICS -> DesktopStrings["open_lyrics", "Lyrics"]
    DesktopSettingsPage.LOCAL_MUSIC -> DesktopStrings["local_music", "Local Music"]
    DesktopSettingsPage.STORAGE -> DesktopStrings["storage", "Storage"]
    DesktopSettingsPage.BACKUP_AND_RESTORE -> DesktopStrings["d_backup_restore", "Backup and Restore"]
    DesktopSettingsPage.GOOGLE_DRIVE_BACKUP -> DesktopStrings["d_drive_backup_title", "Google Drive backup"]
    DesktopSettingsPage.MISCELLANEOUS -> DesktopStrings["miscellaneous", "Miscellaneous"]
    DesktopSettingsPage.LANGUAGE -> DesktopStrings["language", "Language"]
    DesktopSettingsPage.CHOICE_AUDIO_QUALITY -> DesktopStrings["audio_quality", "Audio quality"]
    DesktopSettingsPage.CHOICE_DOWNLOAD_QUALITY -> DesktopStrings["download_quality", "Download quality"]
    DesktopSettingsPage.CHOICE_BIT_PERFECT -> DesktopStrings["bit_perfect_output", "Bit-perfect output"]
    DesktopSettingsPage.CHOICE_REPLAY_GAIN -> DesktopStrings["d_replaygain", "ReplayGain normalization"]
    DesktopSettingsPage.CHOICE_JVM_PROFILE -> DesktopStrings["d_jvm_profile", "Memory & GC profile"]
    DesktopSettingsPage.CHOICE_AUTOMIX_PERFORMANCE -> DesktopStrings["automix_performance", "Automix performance"]
    DesktopSettingsPage.CHOICE_OUTPUT_PRECISION -> DesktopStrings["d_output_precision", "Output precision"]
    DesktopSettingsPage.CHOICE_REPEAT_MODE -> DesktopStrings["d_repeat", "Repeat"]
    DesktopSettingsPage.CHOICE_PLAYBACK_SPEED -> DesktopStrings["d_playback_speed", "Playback speed"]
    DesktopSettingsPage.CHOICE_SLEEP_TIMER -> DesktopStrings["sleep_timer", "Sleep timer"]
    DesktopSettingsPage.DISCORD -> DesktopStrings["discord", "Discord"]
    DesktopSettingsPage.INTEGRATIONS -> DesktopStrings["account_integrations", "Account & integrations"]
    else -> DesktopStrings["settings", "Settings"]
}

internal fun desktopBitPerfectModeLabel(mode: DesktopBitPerfectMode): String = when (mode) {
    DesktopBitPerfectMode.OFF -> DesktopStrings["d_off", "Off"]
    DesktopBitPerfectMode.EXCLUSIVE -> DesktopStrings["bit_perfect_mode_desktop", "Exclusive"]
}

internal fun desktopBitPerfectModeTitle(mode: DesktopBitPerfectMode): String = when (mode) {
    DesktopBitPerfectMode.OFF -> DesktopStrings["d_off", "Off"]
    DesktopBitPerfectMode.EXCLUSIVE -> when {
        DesktopPlatform.isLinux -> DesktopStrings["bit_perfect_mode_linux", "ALSA Direct (Exclusive)"]
        DesktopPlatform.isWindows -> DesktopStrings["bit_perfect_mode_windows", "WASAPI Exclusive"]
        else -> DesktopStrings["bit_perfect_mode_desktop", "Exclusive DAC Output"]
    }
}

internal fun desktopBitPerfectModeDescription(mode: DesktopBitPerfectMode, supported: Boolean): String = when {
    mode == DesktopBitPerfectMode.EXCLUSIVE && !supported -> DesktopStrings[
        "bit_perfect_desktop_unavailable",
        "Requires ALSA hardware output on Linux or WASAPI endpoints on Windows.",
    ]
    mode == DesktopBitPerfectMode.OFF -> DesktopStrings[
        "bit_perfect_mode_off_desktop_subtitle",
        "Audio goes through your desktop mixer and BitChord's effects.",
    ]
    DesktopPlatform.isLinux -> DesktopStrings[
        "bit_perfect_mode_linux_subtitle",
        "Requests hardware ownership from PipeWire/PulseAudio over D-Bus and sends untouched PCM directly to ALSA hw:card,dev.",
    ]
    DesktopPlatform.isWindows -> DesktopStrings[
        "bit_perfect_mode_windows_subtitle",
        "Opens your Windows audio endpoint in exclusive WASAPI mode at each track's native sample rate and bit depth.",
    ]
    else -> DesktopStrings[
        "bit_perfect_mode_off_desktop_subtitle",
        "Requires Linux ALSA or Windows WASAPI hardware output.",
    ]
}

internal fun desktopBitPerfectSubtitle(
    mode: DesktopBitPerfectMode,
    status: DesktopBitPerfectStatus,
    supported: Boolean,
): String = when {
    mode == DesktopBitPerfectMode.OFF || !supported -> desktopBitPerfectModeDescription(mode, supported)
    status.active && status.dacLimited -> DesktopStrings.format(
        "bit_perfect_status_dac_limited",
        status.deviceName.orEmpty(),
        "%.1f".format(status.sampleRateHz / 1000.0),
        status.outputBits,
        fallback = "%1\$s · %2\$s kHz · %3\$d-bit · DAC max, converted from this track's format",
    )
    status.active && !status.exact -> DesktopStrings.format(
        "bit_perfect_status_inexact",
        status.deviceName.orEmpty(),
        fallback = "%1\$s · not exact: this source isn't lossless PCM",
    )
    status.active -> DesktopStrings.format(
        "bit_perfect_status_active",
        status.deviceName.orEmpty(),
        "%.1f".format(status.sampleRateHz / 1000.0),
        status.outputBits,
        fallback = "%1\$s · %2\$s kHz · %3\$d-bit",
    )
    status.fallbackReason != null -> DesktopStrings.format(
        "bit_perfect_status_unavailable",
        status.fallbackReason,
        fallback = "Not available for this track (%1\$s)",
    )
    else -> DesktopStrings[
        "bit_perfect_status_waiting",
        "Waiting for a lossless track on a supported output",
    ]
}

internal fun downloadQualityLabel(value: String): String = when (value.uppercase()) {
    "AUTO" -> DesktopStrings["d_quality_auto", "Auto"]
    "LOSSLESS" -> DesktopStrings["quality_lossless", "Lossless"]
    "HIGH" -> DesktopStrings["quality_high", "High"]
    else -> DesktopStrings["quality_standard", "Standard"]
}

internal fun downloadQualityDetail(value: String): String = when (value.uppercase()) {
    "AUTO" -> DesktopStrings["d_quality_auto_detail", "Lossless by default; steps down automatically if unavailable"]
    "LOSSLESS" -> "FLAC / ALAC lossless · ~30 MB per track"
    "HIGH" -> "320 kbps AAC / Opus · ~7 MB per track"
    else -> "128–160 kbps · smallest download"
}

@Composable
internal fun DesktopWarningCallout(
    title: String?,
    body: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val amberTint = if (DesktopIsDark) Color(0xFFFFB74D) else Color(0xFFD97706)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(amberTint.copy(alpha = if (DesktopIsDark) 0.11f else 0.10f))
            .border(1.dp, amberTint.copy(alpha = 0.35f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = amberTint,
            modifier = Modifier.padding(top = 1.dp).size(18.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = DesktopInk,
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = DesktopSecondary,
            )
        }
    }
}

internal fun DesktopAutomixPerformanceMode.label(): String = when (this) {
    DesktopAutomixPerformanceMode.LITE -> DesktopStrings["d_automix_mode_lite", "Lite (No AI)"]
    DesktopAutomixPerformanceMode.EFFICIENT -> DesktopStrings["automix_mode_efficient", "Efficient"]
    DesktopAutomixPerformanceMode.BALANCED -> DesktopStrings["automix_mode_balanced", "Balanced"]
    DesktopAutomixPerformanceMode.PERFORMANCE -> DesktopStrings["automix_mode_performance", "Performance"]
}

internal fun DesktopAutomixPerformanceMode.detail(): String = when (this) {
    DesktopAutomixPerformanceMode.LITE ->
        DesktopStrings["d_automix_mode_lite_subtitle", "C++ DSP only · skips AI beat model · lowest CPU & RAM"]
    DesktopAutomixPerformanceMode.EFFICIENT ->
        DesktopStrings["d_automix_mode_efficient_subtitle", "1 AI thread (intro & outro) · lowest CPU and heat"]
    DesktopAutomixPerformanceMode.BALANCED ->
        DesktopStrings["d_automix_mode_balanced_subtitle", "Up to 2 AI threads (intro & outro) · recommended balance"]
    DesktopAutomixPerformanceMode.PERFORMANCE ->
        DesktopStrings["d_automix_mode_performance_subtitle", "Up to 4 AI threads (intro & outro) · fastest analysis"]
}

internal fun phraseBarsLabel(bars: Int): String = when (bars) {
    8 -> DesktopStrings["automix_phrase_8", "8 bars"]
    16 -> DesktopStrings["automix_phrase_16", "16 bars"]
    else -> DesktopStrings["automix_phrase_auto", "Auto"]
}

internal fun phraseBarsDetail(bars: Int): String = when (bars) {
    8 -> DesktopStrings["automix_phrase_8_detail", "Mixes over exactly 8 bars, both edges on the beat grid"]
    16 -> DesktopStrings["automix_phrase_16_detail", "Mixes over exactly 16 bars, both edges on the beat grid"]
    else -> DesktopStrings["automix_phrase_auto_detail", "Chooses each transition's length from the two tracks"]
}

internal fun replayGainModeLabel(mode: DesktopReplayGainMode): String = when (mode) {
    DesktopReplayGainMode.OFF -> DesktopStrings["d_off", "Off"]
    DesktopReplayGainMode.TRACK -> DesktopStrings["d_replaygain_track", "Track"]
    DesktopReplayGainMode.ALBUM -> DesktopStrings["d_replaygain_album", "Album"]
}

internal fun replayGainModeDetail(mode: DesktopReplayGainMode): String = when (mode) {
    DesktopReplayGainMode.OFF -> DesktopStrings[
        "d_replaygain_off_desc",
        "Plays local files at their raw unadjusted volume",
    ]
    DesktopReplayGainMode.TRACK -> DesktopStrings[
        "d_replaygain_track_desc",
        "Balances every local track to a consistent perceived loudness using REPLAYGAIN_TRACK_GAIN",
    ]
    DesktopReplayGainMode.ALBUM -> DesktopStrings[
        "d_replaygain_album_desc",
        "Preserves album dynamics across tracks using REPLAYGAIN_ALBUM_GAIN (falls back to track gain)",
    ]
}

internal fun jvmProfileLabel(profile: DesktopJvmMemoryProfile): String = when (profile) {
    DesktopJvmMemoryProfile.COMPACT -> DesktopStrings["d_jvm_profile_compact", "Compact (384 MB · G1GC)"]
    DesktopJvmMemoryProfile.BALANCED -> DesktopStrings["d_jvm_profile_balanced", "Balanced (512 MB · G1GC)"]
    DesktopJvmMemoryProfile.HIGH_CAPACITY -> DesktopStrings["d_jvm_profile_high", "High capacity (1024 MB · G1GC)"]
    DesktopJvmMemoryProfile.LOW_LATENCY -> DesktopStrings["d_jvm_profile_low_latency", "Low latency (768 MB · ZGC)"]
}

internal fun jvmProfileDetail(profile: DesktopJvmMemoryProfile): String = when (profile) {
    DesktopJvmMemoryProfile.COMPACT -> DesktopStrings[
        "d_jvm_profile_compact_desc",
        "Lowest RAM footprint (48–384 MB) with aggressive G1GC memory release every 5s",
    ]
    DesktopJvmMemoryProfile.BALANCED -> DesktopStrings[
        "d_jvm_profile_balanced_desc",
        "Recommended default (64–512 MB) with periodic G1GC heap shrinking",
    ]
    DesktopJvmMemoryProfile.HIGH_CAPACITY -> DesktopStrings[
        "d_jvm_profile_high_desc",
        "More headroom (128–1024 MB) for large local libraries, artwork caches, and Automix",
    ]
    DesktopJvmMemoryProfile.LOW_LATENCY -> DesktopStrings[
        "d_jvm_profile_low_latency_desc",
        "Uses ZGC (128–768 MB) for ultra-short garbage collection pauses during playback",
    ]
}

internal fun formatTimeText(ms: Long): String {
    val totalSeconds = (ms / 1_000L).coerceAtLeast(0L)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
