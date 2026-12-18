package com.music.bitchord.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.v2.ScrollbarAdapter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.components.VerticalScrollChrome
import java.text.Normalizer
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Single bucket inside the alphabetical quick-jump index. */
internal data class AlphabetIndexEntry(
    val letter: Char,
    val firstItemIndex: Int,
    val firstTitle: String,
)

/**
 * Pure index builder and lookup helper for A-Z quick-jump scrubbing across album grids,
 * artist directories, and sorted song lists.
 */
internal object DesktopAlphabetIndex {
    val ASCENDING_LETTERS: List<Char> = ('A'..'Z').toList() + '#'
    val DESCENDING_LETTERS: List<Char> = listOf('#') + ('Z' downTo 'A').toList()

    /**
     * Resolves the canonical bucket character (`'A'..'Z'` or `'#'`) for a title after folding
     * diacritics and skipping leading punctuation.
     */
    fun initialCharOf(title: String): Char {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return '#'
        val normalized = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
        for (i in 0 until normalized.length) {
            val ch = normalized[i]
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            if (!ch.isLetterOrDigit()) continue
            return when (ch) {
                in 'a'..'z' -> ch.uppercaseChar()
                in 'A'..'Z' -> ch
                else -> '#'
            }
        }
        return '#'
    }

    /**
     * Builds ordered index buckets mapping each present initial letter to the first matching
     * item's adapter position (`index + indexOffset`).
     */
    fun buildIndex(
        titles: List<String>,
        indexOffset: Int = 0,
        descending: Boolean = false,
    ): List<AlphabetIndexEntry> {
        if (titles.isEmpty()) return emptyList()
        val firstSeen = LinkedHashMap<Char, AlphabetIndexEntry>(32)
        titles.forEachIndexed { index, rawTitle ->
            val letter = initialCharOf(rawTitle)
            if (!firstSeen.containsKey(letter)) {
                firstSeen[letter] = AlphabetIndexEntry(
                    letter = letter,
                    firstItemIndex = index + indexOffset,
                    firstTitle = rawTitle.trim(),
                )
            }
        }
        val order = if (descending) DESCENDING_LETTERS else ASCENDING_LETTERS
        return order.mapNotNull { firstSeen[it] }
    }

    /**
     * Finds the exact bucket for [letter], or the nearest forward (then backward) bucket in
     * display order so scrubbing across sparse letters still moves smoothly.
     */
    fun nearestEntry(
        entries: List<AlphabetIndexEntry>,
        letter: Char,
        descending: Boolean = false,
    ): AlphabetIndexEntry? {
        if (entries.isEmpty()) return null
        entries.firstOrNull { it.letter == letter }?.let { return it }
        val order = if (descending) DESCENDING_LETTERS else ASCENDING_LETTERS
        val byLetter = entries.associateBy { it.letter }
        val startPos = order.indexOf(letter).takeIf { it >= 0 } ?: 0
        for (i in startPos until order.size) {
            byLetter[order[i]]?.let { return it }
        }
        for (i in (startPos - 1) downTo 0) {
            byLetter[order[i]]?.let { return it }
        }
        return entries.firstOrNull()
    }

    /** Returns which bucket corresponds to [firstVisibleItemIndex] during regular scrolling. */
    fun activeLetterForVisibleIndex(
        entries: List<AlphabetIndexEntry>,
        firstVisibleItemIndex: Int,
    ): Char? {
        if (entries.isEmpty()) return null
        val sortedByPos = entries.sortedBy { it.firstItemIndex }
        var current: AlphabetIndexEntry? = null
        for (entry in sortedByPos) {
            if (entry.firstItemIndex <= firstVisibleItemIndex) {
                current = entry
            } else {
                break
            }
        }
        return current?.letter ?: sortedByPos.first().letter
    }

    fun isEligibleForScrubber(titles: List<String>, minItems: Int = 12): Boolean {
        if (titles.size < minItems) return false
        val letters = HashSet<Char>(8)
        for (title in titles) {
            letters.add(initialCharOf(title))
            if (letters.size >= 2) return true
        }
        return false
    }

    fun isAlphabeticallyOrdered(titles: List<String>, descending: Boolean = false): Boolean {
        if (titles.size < 2) return true
        var orderedPairs = 0
        var totalPairs = 0
        var prevKey: String? = null
        for (raw in titles) {
            val key = sortComparableKey(raw)
            if (prevKey != null) {
                val cmp = prevKey.compareTo(key)
                val ok = if (descending) cmp >= 0 else cmp <= 0
                if (ok) orderedPairs++
                totalPairs++
            }
            prevKey = key
        }
        return totalPairs == 0 || orderedPairs.toFloat() / totalPairs >= 0.85f
    }

    private fun sortComparableKey(title: String): String {
        val folded = Normalizer.normalize(title.trim(), Normalizer.Form.NFD)
        val sb = StringBuilder(folded.length)
        for (i in 0 until folded.length) {
            val ch = folded[i]
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            if (ch.isLetterOrDigit()) sb.append(ch.lowercaseChar())
        }
        return sb.toString()
    }
}

@Composable
internal fun desktopScrollbarStyle(thickness: Dp = 7.dp): ScrollbarStyle {
    val isDark = DesktopIsDark
    val unhovered = if (isDark) Color.White.copy(alpha = 0.22f) else DesktopInk.copy(alpha = 0.22f)
    val hovered = if (isDark) Color.White.copy(alpha = 0.56f) else DesktopInk.copy(alpha = 0.54f)
    return remember(isDark, thickness) {
        ScrollbarStyle(
            minimalHeight = 36.dp,
            thickness = thickness,
            shape = RoundedCornerShape(50),
            hoverDurationMillis = 220,
            unhoverColor = unhovered,
            hoverColor = hovered,
        )
    }
}

@Composable
internal fun BoxScope.DesktopVerticalScrollbar(
    adapter: ScrollbarAdapter,
    canScroll: Boolean,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    endPadding: Dp = 2.dp,
    thickness: Dp = 5.dp,
) {
    if (!canScroll) return
    val topPad = (contentPadding.calculateTopPadding() + 6.dp).coerceAtLeast(6.dp)
    val bottomPad = (contentPadding.calculateBottomPadding() + 6.dp).coerceAtLeast(6.dp)
    VerticalScrollbar(
        adapter = adapter,
        style = desktopScrollbarStyle(thickness = thickness),
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .padding(top = topPad, bottom = bottomPad, end = endPadding),
    )
}

@Composable
internal fun BoxScope.DesktopVerticalScrollbar(
    state: LazyListState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    endPadding: Dp = 2.dp,
    thickness: Dp = 5.dp,
) {
    val canScroll by remember(state) {
        derivedStateOf { state.canScrollForward || state.canScrollBackward }
    }
    DesktopVerticalScrollbar(
        adapter = rememberScrollbarAdapter(state),
        canScroll = canScroll,
        contentPadding = contentPadding,
        endPadding = endPadding,
        thickness = thickness,
    )
}

@Composable
internal fun BoxScope.DesktopVerticalScrollbar(
    state: LazyGridState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    endPadding: Dp = 2.dp,
    thickness: Dp = 5.dp,
) {
    val canScroll by remember(state) {
        derivedStateOf { state.canScrollForward || state.canScrollBackward }
    }
    DesktopVerticalScrollbar(
        adapter = rememberScrollbarAdapter(state),
        canScroll = canScroll,
        contentPadding = contentPadding,
        endPadding = endPadding,
        thickness = thickness,
    )
}

@Composable
internal fun BoxScope.DesktopVerticalScrollbar(
    state: ScrollState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    endPadding: Dp = 2.dp,
    thickness: Dp = 5.dp,
) {
    val canScroll by remember(state) {
        derivedStateOf { state.maxValue > 0 }
    }
    DesktopVerticalScrollbar(
        adapter = rememberScrollbarAdapter(state),
        canScroll = canScroll,
        contentPadding = contentPadding,
        endPadding = endPadding,
        thickness = thickness,
    )
}

@Composable
internal fun DesktopScrollableListBox(
    state: LazyListState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    endPadding: Dp = 4.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier) {
        content()
        DesktopVerticalScrollbar(state = state, contentPadding = contentPadding, endPadding = endPadding)
    }
}

@Composable
internal fun DesktopScrollableGridBox(
    state: LazyGridState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    endPadding: Dp = 4.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier) {
        content()
        DesktopVerticalScrollbar(state = state, contentPadding = contentPadding, endPadding = endPadding)
    }
}

/**
 * Interactive A-Z vertical scrubber overlay for long alphabetically-ordered album/artist/song
 * grids and lists. Clicking or dragging vertically jumps directly to the matching bucket while
 * displaying a floating frosted-glass letter loupe.
 */
@Composable
internal fun BoxScope.DesktopAlphabetScrubber(
    titles: List<String>,
    firstVisibleItemIndex: Int,
    canScroll: Boolean,
    onJumpToItem: suspend (Int) -> Unit,
    modifier: Modifier = Modifier,
    indexOffset: Int = 0,
    descending: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    endPadding: Dp = 10.dp,
) {
    val eligible = remember(titles) { DesktopAlphabetIndex.isEligibleForScrubber(titles) }
    if (!eligible || !canScroll) return

    val entries = remember(titles, indexOffset, descending) {
        DesktopAlphabetIndex.buildIndex(titles, indexOffset = indexOffset, descending = descending)
    }
    if (entries.isEmpty()) return

    val presentLetters = remember(entries) { entries.mapTo(HashSet()) { it.letter } }
    val activeLetter = remember(entries, firstVisibleItemIndex) {
        DesktopAlphabetIndex.activeLetterForVisibleIndex(entries, firstVisibleItemIndex)
    }

    val scope = rememberCoroutineScope()
    val hoverInteraction = remember { MutableInteractionSource() }
    val hovered by hoverInteraction.collectIsHoveredAsState()
    var hoveredLetter by remember { mutableStateOf<Char?>(null) }
    var activeScrubEntry by remember { mutableStateOf<AlphabetIndexEntry?>(null) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubberHeightPx by remember { mutableStateOf(1) }
    var activePointerY by remember { mutableStateOf(0f) }

    val latestEntries by rememberUpdatedState(entries)
    val latestDescending by rememberUpdatedState(descending)
    val latestOnJumpToItem by rememberUpdatedState(onJumpToItem)

    val topPad = (contentPadding.calculateTopPadding() + 8.dp).coerceAtLeast(8.dp)
    val bottomPad = (contentPadding.calculateBottomPadding() + 8.dp).coerceAtLeast(8.dp)

    val capsuleAlpha by animateFloatAsState(
        targetValue = if (scrubbing || hovered) 1f else 0.78f,
        animationSpec = tween(durationMillis = 150),
        label = "alphabet-scrubber-alpha",
    )
    val capsuleWidth by animateDpAsState(
        targetValue = if (scrubbing || hovered) 28.dp else 24.dp,
        animationSpec = tween(durationMillis = 150),
        label = "alphabet-scrubber-width",
    )

    val isDark = DesktopIsDark
    val capsuleBg = when {
        scrubbing || hovered -> if (isDark) Color(0xFF17181D).copy(alpha = 0.88f) else Color.White.copy(alpha = 0.92f)
        else -> if (isDark) Color(0xFF0E0F13).copy(alpha = 0.44f) else Color.White.copy(alpha = 0.62f)
    }
    val capsuleBorder = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    val accentBadgeInk = if (DesktopAccent.luminance() > 0.60f) Color(0xFF0E0F12) else Color.White

    BoxWithConstraints(
        modifier = modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .padding(top = topPad, bottom = bottomPad, end = endPadding),
        contentAlignment = Alignment.CenterEnd,
    ) {
        val baseLetters = if (descending) DesktopAlphabetIndex.DESCENDING_LETTERS else DesktopAlphabetIndex.ASCENDING_LETTERS
        // Adaptively thin the visible letter strip if the window is short so labels never clip.
        val displayLetters = remember(maxHeight, baseLetters) {
            when {
                maxHeight >= 350.dp -> baseLetters
                maxHeight >= 220.dp -> baseLetters.filterIndexed { idx, _ -> idx % 2 == 0 || idx == baseLetters.lastIndex }
                else -> baseLetters.filterIndexed { idx, _ -> idx % 3 == 0 || idx == baseLetters.lastIndex }
            }
        }
        val trackHeight = remember(maxHeight) {
            (maxHeight - 4.dp).coerceIn(180.dp, 680.dp)
        }
        val latestDisplayLetters by rememberUpdatedState(displayLetters)
        val density = LocalDensity.current

        val focusedLetter = if (scrubbing || hovered) (hoveredLetter ?: activeLetter) else activeLetter
        val focusedIndex = displayLetters.indexOf(focusedLetter)

        fun letterForOffsetY(y: Float): Char {
            val h = scrubberHeightPx.coerceAtLeast(1).toFloat()
            val fraction = (y / h).coerceIn(0f, 0.9999f)
            val list = latestDisplayLetters
            val idx = (fraction * list.size).toInt().coerceIn(0, list.lastIndex)
            return list[idx]
        }

        fun jumpForOffsetY(y: Float) {
            activePointerY = y
            val letter = letterForOffsetY(y)
            hoveredLetter = letter
            val target = DesktopAlphabetIndex.nearestEntry(latestEntries, letter, descending = latestDescending)
            activeScrubEntry = target
            if (target != null) {
                scope.launch { latestOnJumpToItem(target.firstItemIndex) }
            }
        }

        Box(contentAlignment = Alignment.CenterEnd) {
            Column(
                modifier = Modifier
                    .alpha(capsuleAlpha)
                    .width(capsuleWidth)
                    .height(trackHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .background(capsuleBg)
                    .border(1.dp, capsuleBorder, RoundedCornerShape(14.dp))
                    .hoverable(hoverInteraction)
                    .onSizeChanged { scrubberHeightPx = it.height.coerceAtLeast(1) }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            scrubbing = true
                            jumpForOffsetY(down.position.y)
                            down.consume()
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break
                                if (!change.pressed) {
                                    break
                                }
                                jumpForOffsetY(change.position.y)
                                change.consume()
                            }
                            scrubbing = false
                            hoveredLetter = null
                            activeScrubEntry = null
                        }
                    }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (!scrubbing) {
                                    when (event.type) {
                                        PointerEventType.Move, PointerEventType.Enter -> {
                                            val pos = event.changes.firstOrNull()?.position
                                            if (pos != null) {
                                                activePointerY = pos.y
                                                hoveredLetter = letterForOffsetY(pos.y)
                                            }
                                        }
                                        PointerEventType.Exit -> hoveredLetter = null
                                        else -> Unit
                                    }
                                }
                            }
                        }
                    }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                displayLetters.forEachIndexed { idx, letter ->
                    val available = letter in presentLetters
                    val isCurrent = letter == activeLetter
                    val isHovered = letter == hoveredLetter
                    val isPrimaryActive = (isHovered && (scrubbing || hovered)) || (!hovered && !scrubbing && isCurrent)
                    val isNeighbor = (scrubbing || hovered) && focusedIndex >= 0 && kotlin.math.abs(idx - focusedIndex) == 1

                    val targetScale = when {
                        isHovered && (scrubbing || hovered) -> 1.24f
                        isCurrent -> 1.12f
                        isNeighbor -> 1.10f
                        else -> 1f
                    }
                    val slotScale by animateFloatAsState(
                        targetValue = targetScale,
                        animationSpec = tween(durationMillis = 120),
                        label = "alphabet-slot-scale",
                    )

                    val badgeModifier = when {
                        isHovered && (scrubbing || hovered) -> Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(DesktopAccent)
                        isCurrent -> Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(DesktopAccent.copy(alpha = 0.22f))
                            .border(1.dp, DesktopAccent.copy(alpha = 0.65f), CircleShape)
                        else -> Modifier.fillMaxWidth()
                    }
                    val inkColor = when {
                        isHovered && (scrubbing || hovered) -> accentBadgeInk
                        isCurrent -> DesktopAccent
                        isNeighbor -> DesktopInk
                        available -> DesktopInk.copy(alpha = 0.82f)
                        else -> DesktopSecondary.copy(alpha = 0.34f)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = badgeModifier.graphicsLayer {
                                scaleX = slotScale
                                scaleY = slotScale
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = letter.toString(),
                                fontSize = when {
                                    isHovered && (scrubbing || hovered) -> 13.5.sp
                                    isCurrent -> 12.5.sp
                                    else -> 10.sp
                                },
                                lineHeight = 14.sp,
                                fontWeight = if (isPrimaryActive || isCurrent) FontWeight.Bold else FontWeight.Medium,
                                color = inkColor,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            val loupeEntry = activeScrubEntry
            AnimatedVisibility(
                visible = scrubbing && loupeEntry != null,
                enter = fadeIn(animationSpec = tween(100)),
                exit = fadeOut(animationSpec = tween(140)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 36.dp)
                    .offset {
                        val halfLoupePx = with(density) { 26.dp.roundToPx() }
                        val maxY = (scrubberHeightPx - halfLoupePx * 2).coerceAtLeast(0)
                        IntOffset(0, (activePointerY.roundToInt() - halfLoupePx).coerceIn(0, maxY))
                    },
            ) {
                val entry = loupeEntry ?: return@AnimatedVisibility
                val loupeBg = if (isDark) Color(0xFF1B1C22).copy(alpha = 0.92f) else Color.White.copy(alpha = 0.95f)
                val loupeBorder = if (isDark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.12f)
                Row(
                    modifier = Modifier
                        .shadow(14.dp, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(loupeBg)
                        .border(1.dp, loupeBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .semantics { contentDescription = "${entry.letter}: ${entry.firstTitle}" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(DesktopAccent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = entry.letter.toString(),
                            color = DesktopAccent,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (entry.firstTitle.isNotBlank()) {
                        Text(
                            text = entry.firstTitle,
                            color = DesktopInk,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 180.dp),
                        )
                    }
                }
            }
        }
    }
}

internal fun extraTopScrollOffsetPx(
    headerClearancePx: Int,
    beforeContentPaddingPx: Int,
): Int = (headerClearancePx - beforeContentPaddingPx).coerceAtLeast(0)

internal fun firstVisibleItemIndexBelowOffset(
    visibleItems: List<Pair<Int, Int>>,
    fallbackIndex: Int,
): Int = visibleItems.firstOrNull { (_, bottomPx) -> bottomPx > 0 }?.first ?: fallbackIndex

@Composable
internal fun BoxScope.DesktopGridAlphabetScrubber(
    state: LazyGridState,
    titles: List<String>,
    indexOffset: Int = 0,
    descending: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    headerClearance: Dp = contentPadding.calculateTopPadding(),
) {
    val density = LocalDensity.current
    val clearancePx = with(density) { headerClearance.roundToPx() }
    val extraTopOffsetPx by remember(state, clearancePx) {
        derivedStateOf {
            extraTopScrollOffsetPx(
                headerClearancePx = clearancePx,
                beforeContentPaddingPx = state.layoutInfo.beforeContentPadding,
            )
        }
    }
    val latestExtraTopOffsetPx by rememberUpdatedState(extraTopOffsetPx)
    val canScroll by remember(state) {
        derivedStateOf { state.canScrollForward || state.canScrollBackward }
    }
    val firstVisibleIndex by remember(state, clearancePx) {
        derivedStateOf {
            val layout = state.layoutInfo
            val threshold = extraTopScrollOffsetPx(
                headerClearancePx = clearancePx,
                beforeContentPaddingPx = layout.beforeContentPadding,
            )
            firstVisibleItemIndexBelowOffset(
                visibleItems = layout.visibleItemsInfo.map { item ->
                    item.index to (item.offset.y + item.size.height - threshold)
                },
                fallbackIndex = state.firstVisibleItemIndex,
            )
        }
    }
    DesktopAlphabetScrubber(
        titles = titles,
        firstVisibleItemIndex = firstVisibleIndex,
        canScroll = canScroll,
        onJumpToItem = { targetIndex ->
            state.scrollToItem(
                index = targetIndex,
                scrollOffset = -latestExtraTopOffsetPx,
            )
        },
        indexOffset = indexOffset,
        descending = descending,
        contentPadding = contentPadding,
    )
}

@Composable
internal fun BoxScope.DesktopListAlphabetScrubber(
    state: LazyListState,
    titles: List<String>,
    indexOffset: Int = 0,
    descending: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    headerClearance: Dp = contentPadding.calculateTopPadding(),
) {
    val density = LocalDensity.current
    val clearancePx = with(density) { headerClearance.roundToPx() }
    val extraTopOffsetPx by remember(state, clearancePx) {
        derivedStateOf {
            extraTopScrollOffsetPx(
                headerClearancePx = clearancePx,
                beforeContentPaddingPx = state.layoutInfo.beforeContentPadding,
            )
        }
    }
    val latestExtraTopOffsetPx by rememberUpdatedState(extraTopOffsetPx)
    val canScroll by remember(state) {
        derivedStateOf { state.canScrollForward || state.canScrollBackward }
    }
    val firstVisibleIndex by remember(state, clearancePx) {
        derivedStateOf {
            val layout = state.layoutInfo
            val threshold = extraTopScrollOffsetPx(
                headerClearancePx = clearancePx,
                beforeContentPaddingPx = layout.beforeContentPadding,
            )
            firstVisibleItemIndexBelowOffset(
                visibleItems = layout.visibleItemsInfo.map { item ->
                    item.index to (item.offset + item.size - threshold)
                },
                fallbackIndex = state.firstVisibleItemIndex,
            )
        }
    }
    DesktopAlphabetScrubber(
        titles = titles,
        firstVisibleItemIndex = firstVisibleIndex,
        canScroll = canScroll,
        onJumpToItem = { targetIndex ->
            state.scrollToItem(
                index = targetIndex,
                scrollOffset = -latestExtraTopOffsetPx,
            )
        },
        indexOffset = indexOffset,
        descending = descending,
        contentPadding = contentPadding,
    )
}

/**
 * Desktop implementation of [VerticalScrollChrome] for sharedUi screens, overlaying a slim
 * mouse-draggable vertical scrollbar (and optional A-Z scrubber) above every list and grid.
 */
internal object DesktopVerticalScrollChrome : VerticalScrollChrome {
    @Composable
    override fun WrapList(
        state: LazyListState,
        modifier: Modifier,
        contentPadding: PaddingValues,
        content: @Composable () -> Unit,
    ) {
        DesktopScrollableListBox(
            state = state,
            modifier = modifier,
            contentPadding = contentPadding,
        ) {
            content()
        }
    }

    @Composable
    override fun WrapGrid(
        state: LazyGridState,
        modifier: Modifier,
        contentPadding: PaddingValues,
        content: @Composable () -> Unit,
    ) {
        DesktopScrollableGridBox(
            state = state,
            modifier = modifier,
            contentPadding = contentPadding,
        ) {
            content()
        }
    }

    @Composable
    override fun WrapAlphabetGrid(
        state: LazyGridState,
        titles: List<String>,
        modifier: Modifier,
        indexOffset: Int,
        descending: Boolean,
        enabled: Boolean,
        contentPadding: PaddingValues,
        content: @Composable () -> Unit,
    ) {
        val showScrubber = remember(titles, descending, enabled) {
            enabled &&
                DesktopAlphabetIndex.isEligibleForScrubber(titles) &&
                DesktopAlphabetIndex.isAlphabeticallyOrdered(titles, descending = descending)
        }
        Box(modifier) {
            content()
            DesktopVerticalScrollbar(state = state, contentPadding = contentPadding)
            if (showScrubber) {
                DesktopGridAlphabetScrubber(
                    state = state,
                    titles = titles,
                    indexOffset = indexOffset,
                    descending = descending,
                    contentPadding = contentPadding,
                )
            }
        }
    }
}
