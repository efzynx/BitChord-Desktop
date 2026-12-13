package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Wraps scrollable lists and grids with platform scroll affordances (desktop overlay scrollbars
 * and alphabetical quick-jump scrubbers), while remaining a zero-overhead pass-through on mobile.
 */
interface VerticalScrollChrome {
    @Composable
    fun WrapList(
        state: LazyListState,
        modifier: Modifier = Modifier,
        contentPadding: PaddingValues = PaddingValues(0.dp),
        content: @Composable () -> Unit,
    )

    @Composable
    fun WrapGrid(
        state: LazyGridState,
        modifier: Modifier = Modifier,
        contentPadding: PaddingValues = PaddingValues(0.dp),
        content: @Composable () -> Unit,
    )

    @Composable
    fun WrapAlphabetGrid(
        state: LazyGridState,
        titles: List<String>,
        modifier: Modifier = Modifier,
        indexOffset: Int = 0,
        descending: Boolean = false,
        enabled: Boolean = true,
        contentPadding: PaddingValues = PaddingValues(0.dp),
        content: @Composable () -> Unit,
    )
}

private object NoVerticalScrollChrome : VerticalScrollChrome {
    @Composable
    override fun WrapList(
        state: LazyListState,
        modifier: Modifier,
        contentPadding: PaddingValues,
        content: @Composable () -> Unit,
    ) {
        Box(modifier) { content() }
    }

    @Composable
    override fun WrapGrid(
        state: LazyGridState,
        modifier: Modifier,
        contentPadding: PaddingValues,
        content: @Composable () -> Unit,
    ) {
        Box(modifier) { content() }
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
        Box(modifier) { content() }
    }
}

val LocalVerticalScrollChrome = staticCompositionLocalOf<VerticalScrollChrome> { NoVerticalScrollChrome }
