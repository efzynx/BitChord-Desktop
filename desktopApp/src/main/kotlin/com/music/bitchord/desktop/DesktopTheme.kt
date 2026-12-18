package com.music.bitchord.desktop

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Semantic desktop theme palette mirroring mobile's `DarkColors` / `LightColors`.
 * Provided at the root via [LocalDesktopPalette] so both standard Material components and custom
 * frosted/Liquid Glass surfaces adapt cleanly across Light and Dark modes.
 */
@Immutable
internal data class DesktopPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val glass: Color,
    val glassStrong: Color,
    val barGlass: Color,
    val barEdge: Color,
    val accent: Color,
    val onAccent: Color,
    val ink: Color,
    val secondary: Color,
    val divider: Color,
    val cardFill: Color,
    val cardInsetFill: Color,
    val cardEdge: Color,
    val rowHover: Color,
    val scrim: Color,
    val settingsCardGlassBase: Color,
    val settingsCardSolid: Color,
    val liquidGlassTint: Color,
    val warningIcon: Color,
    val warningText: Color,
)

internal val DesktopDarkPalette = DesktopPalette(
    isDark = true,
    background = Color(0xFF202020),
    surface = Color(0xFF0D0D0F),
    surfaceRaised = Color(0xFF1C1C1E),
    glass = Color(0x661C1C1E),
    glassStrong = Color(0xCC0D0D0F),
    barGlass = Color(0xB324242A),
    barEdge = Color(0x26FFFFFF),
    accent = Color.White,
    onAccent = Color.Black,
    ink = Color.White,
    secondary = Color(0xFFA0A0A8),
    divider = Color(0xFF2C2C2E),
    cardFill = Color(0xFA1A1A1D),
    cardInsetFill = Color(0x18FFFFFF),
    cardEdge = Color(0x24FFFFFF),
    rowHover = Color(0x1AFFFFFF),
    scrim = Color(0xBA000000),
    settingsCardGlassBase = Color(0xFF141418),
    settingsCardSolid = Color(0xFF1C1C1E),
    liquidGlassTint = Color(0xFF141418),
    warningIcon = Color(0xFFFFCC80),
    warningText = Color(0xFFFFE0B2),
)

internal val DesktopLightPalette = DesktopPalette(
    isDark = false,
    background = Color.White,
    surface = Color(0xFFF8F8FA),
    surfaceRaised = Color(0xFFF1F2F6),
    glass = Color(0x5CEFF1F5),
    glassStrong = Color(0xD8FFFFFF),
    barGlass = Color(0x6EFFFFFF),
    barEdge = Color(0x18000000),
    accent = Color.Black,
    onAccent = Color.White,
    ink = Color(0xFF0A0A0C),
    secondary = Color(0xFF4C4C52),
    divider = Color(0xFFE5E5EA),
    cardFill = Color(0xEBFFFFFF),
    cardInsetFill = Color(0x10000000),
    cardEdge = Color(0x20000000),
    rowHover = Color(0x0A000000),
    scrim = Color(0x8A000000),
    settingsCardGlassBase = Color(0xFFFFFFFF),
    settingsCardSolid = Color(0xFFF2F2F7),
    liquidGlassTint = Color.White,
    warningIcon = Color(0xFFC45500),
    warningText = Color(0xFF7A3A00),
)

internal val LocalDesktopPalette = staticCompositionLocalOf { DesktopDarkPalette }

internal val LocalDesktopSeasonalTheme = staticCompositionLocalOf { ResolvedSeasonalTheme.NONE }

internal fun resolveDesktopPalette(
    isDark: Boolean,
    seasonal: ResolvedSeasonalTheme = ResolvedSeasonalTheme.NONE,
): DesktopPalette = when (seasonal) {
    ResolvedSeasonalTheme.NONE -> if (isDark) DesktopDarkPalette else DesktopLightPalette
    ResolvedSeasonalTheme.WINTER -> if (isDark) {
        DesktopDarkPalette.copy(
            background = Color(0xFF151C26),
            surface = Color(0xFF0C121B),
            surfaceRaised = Color(0xFF192230),
            glass = Color(0x6B182332),
            glassStrong = Color(0xD20D141F),
            barGlass = Color(0xB81C2838),
            barEdge = Color(0x3D8CE0FF),
            accent = Color(0xFF8EE2FF),
            onAccent = Color(0xFF071622),
            secondary = Color(0xFF9EB3C8),
            divider = Color(0xFF263344),
            cardFill = Color(0xFA141C27),
            cardEdge = Color(0x3393D8F8),
            rowHover = Color(0x1E8CE0FF),
            settingsCardGlassBase = Color(0xFF111924),
            settingsCardSolid = Color(0xFF182230),
            liquidGlassTint = Color(0xFF121C29),
        )
    } else {
        DesktopLightPalette.copy(
            background = Color(0xFFF4F9FF),
            surface = Color(0xFFECF4FD),
            surfaceRaised = Color(0xFFE1ECF9),
            glass = Color(0x66EAF4FF),
            glassStrong = Color(0xDEF6FAFF),
            barGlass = Color(0x7AEFF7FF),
            barEdge = Color(0x300284C7),
            accent = Color(0xFF0277BD),
            onAccent = Color.White,
            secondary = Color(0xFF42586E),
            divider = Color(0xFFD6E4F3),
            cardFill = Color(0xF0F7FBFF),
            cardEdge = Color(0x280284C7),
            rowHover = Color(0x0E0284C7),
            settingsCardGlassBase = Color(0xFFF8FBFF),
            settingsCardSolid = Color(0xFFEAF2FC),
            liquidGlassTint = Color(0xFFF4F9FF),
        )
    }
    ResolvedSeasonalTheme.CHRISTMAS -> if (isDark) {
        DesktopDarkPalette.copy(
            background = Color(0xFF141B17),
            surface = Color(0xFF0B110E),
            surfaceRaised = Color(0xFF1A241E),
            glass = Color(0x6B18231D),
            glassStrong = Color(0xD20C130F),
            barGlass = Color(0xB81D2721),
            barEdge = Color(0x45FCD34D),
            accent = Color(0xFFFF5259),
            onAccent = Color.White,
            secondary = Color(0xFFA7B7AC),
            divider = Color(0xFF28362D),
            cardFill = Color(0xFA141D18),
            cardEdge = Color(0x38FBBF24),
            rowHover = Color(0x1EFF5259),
            settingsCardGlassBase = Color(0xFF111A15),
            settingsCardSolid = Color(0xFF18231D),
            liquidGlassTint = Color(0xFF121C16),
        )
    } else {
        DesktopLightPalette.copy(
            background = Color(0xFFFFFBF7),
            surface = Color(0xFFFAF3EC),
            surfaceRaised = Color(0xFFF2E7DC),
            glass = Color(0x66FDF6EE),
            glassStrong = Color(0xDEFFFDF9),
            barGlass = Color(0x7AFFFAF4),
            barEdge = Color(0x33B91C1C),
            accent = Color(0xFFC62828),
            onAccent = Color.White,
            secondary = Color(0xFF5A4E49),
            divider = Color(0xFFE8D8CA),
            cardFill = Color(0xF0FFFDF9),
            cardEdge = Color(0x28B91C1C),
            rowHover = Color(0x0EC62828),
            settingsCardGlassBase = Color(0xFFFFFBF7),
            settingsCardSolid = Color(0xFFF7EEE4),
            liquidGlassTint = Color(0xFFFFFAF4),
        )
    }
}

internal fun resolveDarkTheme(mode: DesktopThemeMode, systemDark: Boolean): Boolean = when (mode) {
    DesktopThemeMode.SYSTEM -> systemDark
    DesktopThemeMode.LIGHT -> false
    DesktopThemeMode.DARK -> true
}

internal fun desktopColorSchemeFor(
    isDark: Boolean,
    seasonal: ResolvedSeasonalTheme = ResolvedSeasonalTheme.NONE,
): ColorScheme {
    val p = resolveDesktopPalette(isDark, seasonal)
    return if (p.isDark) {
        darkColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            primaryContainer = p.accent.copy(alpha = 0.18f),
            onPrimaryContainer = p.ink,
            background = p.background,
            onBackground = p.ink,
            surface = p.surface,
            onSurface = p.ink,
            surfaceVariant = p.surfaceRaised,
            onSurfaceVariant = p.secondary,
            outline = p.divider,
            outlineVariant = p.divider,
            surfaceTint = p.accent,
        )
    } else {
        lightColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            primaryContainer = p.accent.copy(alpha = 0.12f),
            onPrimaryContainer = p.ink,
            background = p.background,
            onBackground = p.ink,
            surface = p.surface,
            onSurface = p.ink,
            surfaceVariant = p.surfaceRaised,
            onSurfaceVariant = p.secondary,
            outline = p.divider,
            outlineVariant = p.divider,
            surfaceTint = p.accent,
        )
    }
}

internal val DesktopInk: Color
    @Composable get() = LocalDesktopPalette.current.ink

internal val DesktopOnAccent: Color
    @Composable get() = LocalDesktopPalette.current.onAccent

internal val DesktopIsDark: Boolean
    @Composable get() = LocalDesktopPalette.current.isDark
