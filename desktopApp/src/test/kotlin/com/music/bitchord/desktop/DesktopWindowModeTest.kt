package com.music.bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ImageInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopWindowModeTest {

    @Test
    fun `MAIN_WINDOW_TITLE matches desktop window branding`() {
        assertEquals("BitChord Desktop", MAIN_WINDOW_TITLE)
    }

    @Test
    fun `native fullscreen preserves fullScreen flag when Win32 strips WS_MAXIMIZE`() {
        val nativeStates = mutableListOf<Boolean>()
        var backdropReapplied = 0
        val controller = DesktopWindowModeController(
            usesMaximizedForFullscreen = true,
            supportsNativeFullscreen = { true },
            applyNativeFullscreen = { on ->
                nativeStates += on
                true
            },
            onExitNativeFullscreen = { backdropReapplied++ },
        )

        // Start maximized before pressing F11
        controller.adopt(WindowPlacement.Maximized)
        assertTrue(controller.maximized.value)
        assertFalse(controller.fullScreen.value)

        // Press F11: Win32 sets WS_POPUP (removing WS_MAXIMIZE), causing AWT to emit Floating
        controller.toggle()
        assertTrue(controller.fullScreen.value)
        assertEquals(listOf(true), nativeStates)

        controller.adopt(WindowPlacement.Floating)
        assertTrue(controller.fullScreen.value, "native fullscreen must stay active when AWT reports Floating")
        assertEquals(WindowPlacement.Maximized, controller.placement.value)

        // Second F11 exits native fullscreen and reapplies DWM backdrop
        controller.toggle()
        assertFalse(controller.fullScreen.value)
        assertEquals(listOf(true, false), nativeStates)
        assertEquals(1, backdropReapplied)
    }

    @Test
    fun `toggleMaximized exits native fullscreen and reapplies backdrop`() {
        val nativeStates = mutableListOf<Boolean>()
        var backdropReapplied = 0
        val controller = DesktopWindowModeController(
            usesMaximizedForFullscreen = true,
            supportsNativeFullscreen = { true },
            applyNativeFullscreen = { on ->
                nativeStates += on
                true
            },
            onExitNativeFullscreen = { backdropReapplied++ },
        )

        controller.toggle()
        assertTrue(controller.fullScreen.value)

        controller.toggleMaximized()
        assertFalse(controller.fullScreen.value)
        assertEquals(WindowPlacement.Maximized, controller.placement.value)
        assertEquals(listOf(true, false), nativeStates)
        assertEquals(1, backdropReapplied)
    }

    @Test
    fun `falls back to Maximized only when native fullscreen is unavailable`() {
        val controller = DesktopWindowModeController(
            usesMaximizedForFullscreen = true,
            supportsNativeFullscreen = { true },
            applyNativeFullscreen = { false },
            onExitNativeFullscreen = {},
        )

        controller.toggle()
        assertTrue(controller.fullScreen.value)
        assertEquals(WindowPlacement.Maximized, controller.placement.value)

        controller.exit()
        assertFalse(controller.fullScreen.value)
        assertEquals(WindowPlacement.Floating, controller.placement.value)
    }

    @Test
    fun `fullscreen disables Windows DWM backdrop and inline window caption controls`() {
        assertEquals(
            DesktopBackdrop.OFF,
            resolveEffectiveWindowBackdrop(DesktopBackdrop.MICA, fullScreen = true, isWindows = true),
        )
        assertEquals(
            DesktopBackdrop.MICA,
            resolveEffectiveWindowBackdrop(DesktopBackdrop.MICA, fullScreen = false, isWindows = true),
        )
        assertEquals(
            DesktopBackdrop.MICA,
            resolveEffectiveWindowBackdrop(DesktopBackdrop.MICA, fullScreen = true, isWindows = false),
        )

        assertTrue(resolveInlineCaptionEnabled(drawsOwnWindowFrame = true, titleBarEnabled = false, fullScreen = false))
        assertFalse(resolveInlineCaptionEnabled(drawsOwnWindowFrame = true, titleBarEnabled = false, fullScreen = true))
        assertFalse(resolveInlineCaptionEnabled(drawsOwnWindowFrame = true, titleBarEnabled = true, fullScreen = false))
        assertFalse(resolveInlineCaptionEnabled(drawsOwnWindowFrame = false, titleBarEnabled = false, fullScreen = false))
    }

    @Test
    fun `sidebar Liquid Glass edge luminance matches interior without dark seam`() {
        val prevLiquid = DesktopAppearanceSettings.liquidGlass.value
        val prevReduceBlur = DesktopAppearanceSettings.reduceDynamicBlur.value
        val prevPerf = DesktopAppearanceSettings.glassPerformance.value
        val prevLevel = DesktopAppearanceSettings.liquidGlassLevel.value
        DesktopAppearanceSettings.setLiquidGlass(true)
        DesktopAppearanceSettings.setReduceDynamicBlur(false)
        DesktopAppearanceSettings.setGlassPerformance(false)
        DesktopAppearanceSettings.setLiquidGlassLevel(DesktopLiquidGlassLevel.HIGH)
        fun sample(transparentBase: Boolean, withShadow: Boolean): List<Pair<Int, Int>> {
            val scene = ImageComposeScene(width = 600, height = 800) {
                val backdrop = rememberDesktopLayerBackdrop()
                val shape = RoundedCornerShape(20.dp)
                CompositionLocalProvider(LocalDesktopChromeBackdrop provides backdrop) {
                    Box(Modifier.fillMaxSize().background(if (transparentBase) Color(0xFF404040) else Color(0xFF141414))) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .desktopLayerBackdrop(backdrop, enabled = true),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .then(if (transparentBase) Modifier else Modifier.background(Color(0xFF141414)))
                                    .graphicsLayer { alpha = 0.70f }
                                    .background(Color(0xFF8B201C)),
                            )
                        }
                        Box(
                            Modifier
                                .width(230.dp)
                                .fillMaxHeight()
                                .padding(start = 10.dp, top = 8.dp, end = 4.dp, bottom = 10.dp)
                                .then(if (withShadow) Modifier.shadow(12.dp, shape) else Modifier)
                                .clip(shape)
                                .desktopLiquidGlass(
                                    shape = shape,
                                    backdrop = backdrop,
                                    tintAlpha = 0.42f,
                                    borderAlpha = 0.14f,
                                ),
                        )
                    }
                }
            }
            return try {
                scene.render(0L).close()
                val img = scene.render(16_000_000L)
                val bmp = Bitmap().apply { allocPixels(ImageInfo.makeN32Premul(600, 800)) }
                img.readPixels(bmp)
                img.close()
                (170..226 step 2).map { x ->
                    val argb = bmp.getColor(x, 400)
                    val r = (argb shr 16) and 0xFF
                    val g = (argb shr 8) and 0xFF
                    val b = argb and 0xFF
                    x to ((r + g + b) / 3)
                }.also { bmp.close() }
            } finally {
                scene.close()
            }
        }
        try {
            val opaque = sample(transparentBase = false, withShadow = true)
            val mica = sample(transparentBase = true, withShadow = false)
            // Ensure neither opaque fullscreen nor translucent Mica sidebar dips darker along its right refraction band.
            val opaqueInterior = opaque.first { it.first == 170 }.second
            val opaqueRightMin = opaque.filter { it.first in 176..220 }.minOf { it.second }
            assertTrue(opaqueInterior - opaqueRightMin <= 1, "Opaque sidebar darkened near right edge: $opaque")

            val micaInterior = mica.first { it.first == 170 }.second
            val micaRightMin = mica.filter { it.first in 176..220 }.minOf { it.second }
            assertTrue(micaInterior - micaRightMin <= 1, "Mica sidebar darkened near right edge: $mica")
        } finally {
            DesktopAppearanceSettings.setLiquidGlass(prevLiquid)
            DesktopAppearanceSettings.setReduceDynamicBlur(prevReduceBlur)
            DesktopAppearanceSettings.setGlassPerformance(prevPerf)
            DesktopAppearanceSettings.setLiquidGlassLevel(prevLevel)
        }
    }
}
