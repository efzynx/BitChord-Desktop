package com.music.bitchord.desktop

import androidx.compose.ui.window.WindowPlacement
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
}
