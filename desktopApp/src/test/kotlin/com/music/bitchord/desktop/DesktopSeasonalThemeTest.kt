package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.LocalUiAnimationsActive
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DesktopSeasonalThemeTest {

    @Test
    fun `auto seasonal mode enables winter only inside winter dates`() {
        assertEquals(
            ResolvedSeasonalTheme.WINTER,
            DesktopAppearanceSettings.resolveSeasonalTheme(
                DesktopSeasonalThemeMode.AUTO,
                LocalDate.of(2026, 12, 1),
            ),
        )
        assertEquals(
            ResolvedSeasonalTheme.WINTER,
            DesktopAppearanceSettings.resolveSeasonalTheme(
                DesktopSeasonalThemeMode.AUTO,
                LocalDate.of(2026, 12, 25),
            ),
        )
        assertEquals(
            ResolvedSeasonalTheme.WINTER,
            DesktopAppearanceSettings.resolveSeasonalTheme(
                DesktopSeasonalThemeMode.AUTO,
                LocalDate.of(2027, 1, 15),
            ),
        )
        assertEquals(
            ResolvedSeasonalTheme.WINTER,
            DesktopAppearanceSettings.resolveSeasonalTheme(
                DesktopSeasonalThemeMode.AUTO,
                LocalDate.of(2028, 2, 29),
            ),
        )
        assertEquals(
            ResolvedSeasonalTheme.NONE,
            DesktopAppearanceSettings.resolveSeasonalTheme(
                DesktopSeasonalThemeMode.AUTO,
                LocalDate.of(2026, 3, 1),
            ),
        )
        assertEquals(
            ResolvedSeasonalTheme.NONE,
            DesktopAppearanceSettings.resolveSeasonalTheme(
                DesktopSeasonalThemeMode.AUTO,
                LocalDate.of(2026, 7, 15),
            ),
        )
        assertEquals(
            ResolvedSeasonalTheme.NONE,
            DesktopAppearanceSettings.resolveSeasonalTheme(
                DesktopSeasonalThemeMode.AUTO,
                LocalDate.of(2026, 11, 30),
            ),
        )
    }

    @Test
    fun `manual seasonal modes override calendar dates cleanly`() {
        val midJuly = LocalDate.of(2026, 7, 15)
        val christmasDay = LocalDate.of(2026, 12, 25)

        assertEquals(
            ResolvedSeasonalTheme.WINTER,
            DesktopAppearanceSettings.resolveSeasonalTheme(DesktopSeasonalThemeMode.WINTER, midJuly),
        )
        assertEquals(
            ResolvedSeasonalTheme.CHRISTMAS,
            DesktopAppearanceSettings.resolveSeasonalTheme(DesktopSeasonalThemeMode.CHRISTMAS, midJuly),
        )
        assertEquals(
            ResolvedSeasonalTheme.NONE,
            DesktopAppearanceSettings.resolveSeasonalTheme(DesktopSeasonalThemeMode.OFF, christmasDay),
        )
    }

    @Test
    fun `snowfall presets scale particle counts strictly and palettes stay distinct`() {
        assertEquals(0, DesktopSeasonalParticles.particlesFor(DesktopSnowfallIntensity.OFF).size)
        val lightCount = DesktopSeasonalParticles.particlesFor(DesktopSnowfallIntensity.LIGHT).size
        val mediumCount = DesktopSeasonalParticles.particlesFor(DesktopSnowfallIntensity.MEDIUM).size
        val heavyCount = DesktopSeasonalParticles.particlesFor(DesktopSnowfallIntensity.HEAVY).size
        assertTrue(lightCount in 1 until mediumCount)
        assertTrue(mediumCount < heavyCount)

        assertEquals(DesktopDarkPalette, resolveDesktopPalette(isDark = true, seasonal = ResolvedSeasonalTheme.NONE))
        assertEquals(DesktopLightPalette, resolveDesktopPalette(isDark = false, seasonal = ResolvedSeasonalTheme.NONE))
        assertNotEquals(
            DesktopDarkPalette.accent,
            resolveDesktopPalette(isDark = true, seasonal = ResolvedSeasonalTheme.WINTER).accent,
        )
        assertNotEquals(
            DesktopDarkPalette.accent,
            resolveDesktopPalette(isDark = true, seasonal = ResolvedSeasonalTheme.CHRISTMAS).accent,
        )
    }

    @Test
    fun `seasonal preferences persist across changes and restore safely`() {
        val prevMode = DesktopAppearanceSettings.seasonalThemeMode.value
        val prevSnow = DesktopAppearanceSettings.snowfallIntensity.value
        val prevEffects = DesktopAppearanceSettings.seasonalVisualEffects.value
        try {
            DesktopAppearanceSettings.setSeasonalThemeMode(DesktopSeasonalThemeMode.CHRISTMAS)
            DesktopAppearanceSettings.setSnowfallIntensity(DesktopSnowfallIntensity.HEAVY)
            DesktopAppearanceSettings.setSeasonalVisualEffects(false)
            DesktopAppearanceSettings.setSeasonalFrostIntensity(1.65f)
            DesktopAppearanceSettings.setSeasonalFrostSpread(0.55f)
            DesktopAppearanceSettings.setSeasonalWinterOrnaments(1.85f)
            DesktopAppearanceSettings.setSeasonalChristmasOrnaments(1.50f)
            DesktopAppearanceSettings.setSeasonalChristmasGlow(0.60f)

            assertEquals(DesktopSeasonalThemeMode.CHRISTMAS, DesktopAppearanceSettings.seasonalThemeMode.value)
            assertEquals(DesktopSnowfallIntensity.HEAVY, DesktopAppearanceSettings.snowfallIntensity.value)
            assertFalse(DesktopAppearanceSettings.seasonalVisualEffects.value)
            assertEquals(1.65f, DesktopAppearanceSettings.seasonalFrostIntensity.value, 0.01f)
            assertEquals(0.55f, DesktopAppearanceSettings.seasonalFrostSpread.value, 0.01f)
            assertEquals(1.85f, DesktopAppearanceSettings.seasonalWinterOrnaments.value, 0.01f)
            assertEquals(1.50f, DesktopAppearanceSettings.seasonalChristmasOrnaments.value, 0.01f)
            assertEquals(0.60f, DesktopAppearanceSettings.seasonalChristmasGlow.value, 0.01f)

            DesktopAppearanceSettings.resetSeasonalAdvanced()
            assertEquals(DesktopAppearanceSettings.DEFAULT_SEASONAL_FROST_INTENSITY, DesktopAppearanceSettings.seasonalFrostIntensity.value, 0.01f)
            assertEquals(DesktopAppearanceSettings.DEFAULT_SEASONAL_FROST_SPREAD, DesktopAppearanceSettings.seasonalFrostSpread.value, 0.01f)
            assertEquals(DesktopAppearanceSettings.DEFAULT_SEASONAL_ORNAMENTS, DesktopAppearanceSettings.seasonalWinterOrnaments.value, 0.01f)
            assertEquals(DesktopAppearanceSettings.DEFAULT_SEASONAL_ORNAMENTS, DesktopAppearanceSettings.seasonalChristmasOrnaments.value, 0.01f)
            assertEquals(DesktopAppearanceSettings.DEFAULT_SEASONAL_CHRISTMAS_GLOW, DesktopAppearanceSettings.seasonalChristmasGlow.value, 0.01f)
        } finally {
            DesktopAppearanceSettings.setSeasonalThemeMode(prevMode)
            DesktopAppearanceSettings.setSnowfallIntensity(prevSnow)
            DesktopAppearanceSettings.setSeasonalVisualEffects(prevEffects)
            DesktopAppearanceSettings.resetSeasonalAdvanced()
        }
    }

    @Test
    fun `seasonal ambient layer, badge, and snowfall overlay render cleanly across modes`() {
        listOf(ResolvedSeasonalTheme.WINTER, ResolvedSeasonalTheme.CHRISTMAS).forEach { theme ->
            listOf(
                DesktopSnowfallIntensity.LIGHT,
                DesktopSnowfallIntensity.MEDIUM,
                DesktopSnowfallIntensity.HEAVY,
            ).forEach { snow ->
                val scene = ImageComposeScene(width = 640, height = 360) {
                    CompositionLocalProvider(
                        LocalDesktopPalette provides resolveDesktopPalette(isDark = true, seasonal = theme),
                        LocalDesktopSeasonalTheme provides theme,
                        LocalUiAnimationsActive provides false,
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            DesktopSeasonalAmbientLayer(theme = theme, isDark = true)
                            DesktopSeasonalAccentLine(theme = theme)
                            DesktopSeasonalBadge(theme = theme)
                            DesktopSnowfallOverlay(theme = theme, intensity = snow)
                        }
                    }
                }
                try {
                    val image = scene.render()
                    assertEquals(640, image.width)
                    assertEquals(360, image.height)
                } finally {
                    scene.close()
                }
            }
        }
    }

    @Test
    fun `freezing glass frost, christmas tree, garland, and default player seasonal overlays render cleanly`() {
        val pillShape = RoundedCornerShape(18.dp)
        listOf(ResolvedSeasonalTheme.WINTER, ResolvedSeasonalTheme.CHRISTMAS).forEach { theme ->
            listOf(true, false).forEach { isDark ->
                listOf(DesktopMainPlayerStyle.DEFAULT, DesktopMainPlayerStyle.TURNTABLE).forEach { playerStyle ->
                    val scene = ImageComposeScene(width = 1120, height = 720) {
                        CompositionLocalProvider(
                            LocalDesktopPalette provides resolveDesktopPalette(isDark = isDark, seasonal = theme),
                            LocalDesktopSeasonalTheme provides theme,
                            LocalUiAnimationsActive provides false,
                        ) {
                            ProvideDesktopSeasonalClock(theme = theme, visualEffects = true) {
                                Box(Modifier.fillMaxSize()) {
                                    DesktopPlayerSeasonalOverlay(
                                        theme = theme,
                                        intensity = DesktopSnowfallIntensity.MEDIUM,
                                        visualEffects = true,
                                        mainPlayerStyle = playerStyle,
                                        windowWidth = 1120.dp,
                                        windowHeight = 720.dp,
                                    )
                                    Box(
                                        Modifier
                                            .size(280.dp, 64.dp)
                                            .background(Color.Gray.copy(alpha = 0.25f), pillShape)
                                            .desktopSeasonalGlassFrost(pillShape, frostStrength = 1.32f),
                                    )
                                    DesktopSidebarSeasonalDecor(
                                        theme = theme,
                                        visualEffects = true,
                                        isDark = isDark,
                                        minimized = playerStyle == DesktopMainPlayerStyle.TURNTABLE,
                                        modifier = Modifier.size(240.dp, 540.dp),
                                    )
                                    DesktopWindowSeasonalDecor(
                                        theme = theme,
                                        intensity = DesktopSnowfallIntensity.LIGHT,
                                        visualEffects = true,
                                    )
                                    DesktopWinterOrnamentsOverlay(
                                        isDark = isDark,
                                        startClearDp = 64.dp,
                                    )
                                }
                            }
                        }
                    }
                    try {
                        val image = scene.render()
                        assertEquals(1120, image.width)
                        assertEquals(720, image.height)
                    } finally {
                        scene.close()
                    }
                }
            }
        }
    }
}
