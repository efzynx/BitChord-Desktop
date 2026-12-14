package com.music.bitchord.desktop

import androidx.compose.ui.window.WindowPlacement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Pure state machine driving floating, maximized, and borderless/native fullscreen placements.
 *
 * Extracted as an injectable controller so Windows native-fullscreen fallback and AWT placement
 * adoption edge cases can be verified directly in JVM tests.
 */
internal class DesktopWindowModeController(
    private val usesMaximizedForFullscreen: Boolean,
    private val supportsNativeFullscreen: () -> Boolean,
    private val applyNativeFullscreen: (Boolean) -> Boolean,
    private val onExitNativeFullscreen: () -> Unit,
) {
    private val _placement = MutableStateFlow(WindowPlacement.Floating)
    private val _fullScreen = MutableStateFlow(false)
    private val _maximized = MutableStateFlow(false)

    @Volatile
    private var nativeFullscreenManaged = false

    /** What the window's own `placement` is driven from. */
    val placement: StateFlow<WindowPlacement> = _placement

    /** Whether the player is filling the screen, for the controls that say so. */
    val fullScreen: StateFlow<Boolean> = _fullScreen

    /** Whether the window is maximized, for the caption button's own glyph. */
    val maximized: StateFlow<Boolean> = _maximized

    /**
     * The fallback placement requested when no native fullscreen bridge is active.
     *
     * Maximized on Windows/custom chrome, not Compose's Fullscreen: Compose routes Fullscreen
     * through Skiko's layer, which swaps the rendering surface and leaves the screen white on
     * Windows.
     */
    private val fillsScreen: WindowPlacement =
        if (usesMaximizedForFullscreen) WindowPlacement.Maximized else WindowPlacement.Fullscreen

    fun toggle() = setFullScreen(!_fullScreen.value)

    /**
     * Maximize or restore, which is what the caption button in the corner does and what
     * double-clicking the title bar has always done.
     */
    fun toggleMaximized() {
        if (nativeFullscreenManaged || (supportsNativeFullscreen() && _fullScreen.value)) {
            if (applyNativeFullscreen(false)) {
                onExitNativeFullscreen()
            }
            nativeFullscreenManaged = false
        }
        _fullScreen.value = false
        set(if (_placement.value == WindowPlacement.Maximized) WindowPlacement.Floating else WindowPlacement.Maximized)
    }

    /**
     * Leaves full screen, for the paths that can only mean "get me out" — closing the player, or
     * the window being put away to the tray.
     */
    fun exit() {
        if (_fullScreen.value) setFullScreen(false)
    }

    /** Takes the window's word for how it is sitting, rather than this object's. */
    fun adopt(placement: WindowPlacement) {
        // Switching to a borderless WS_POPUP window on Windows strips WS_MAXIMIZE so AWT briefly
        // reports Floating while native fullscreen is active; ignore that transition so the next
        // F11 press exits fullscreen instead of re-entering it.
        if (nativeFullscreenManaged && _fullScreen.value && placement == WindowPlacement.Floating) {
            return
        }
        if (placement == _placement.value) return
        if (placement == WindowPlacement.Floating) _fullScreen.value = false
        set(placement)
    }

    private fun setFullScreen(on: Boolean) {
        _fullScreen.value = on
        // On Windows the only thing that covers a taskbar told to stay on top is a native borderless
        // window raised above it; no Compose placement does, and true Fullscreen paints the screen
        // white. With that in place the window's placement is left as it was — it is the Win32 style
        // that changes, not the placement.
        if (supportsNativeFullscreen() && applyNativeFullscreen(on)) {
            nativeFullscreenManaged = on
            // The native window resets DWM's frame margin on the way out; the chosen material goes
            // back over it so the window is exactly as it was before fullscreen.
            if (!on) onExitNativeFullscreen()
            return
        }
        nativeFullscreenManaged = false
        set(if (on) fillsScreen else WindowPlacement.Floating)
    }

    private fun set(placement: WindowPlacement) {
        _placement.value = placement
        _maximized.value = placement == WindowPlacement.Maximized
    }
}

/** How the window is sitting on the screen: floating, maximized, or filling it. */
internal object DesktopWindowMode {

    private val controller = DesktopWindowModeController(
        usesMaximizedForFullscreen = DesktopPlatform.drawsOwnWindowFrame,
        supportsNativeFullscreen = { DesktopPlatform.isWindows },
        applyNativeFullscreen = DesktopWindowsFrame::setFullscreen,
        onExitNativeFullscreen = DesktopWindowBackdrop::apply,
    )

    /** What the window's own `placement` is driven from. */
    val placement: StateFlow<WindowPlacement> = controller.placement

    /** Whether the player is filling the screen, for the controls that say so. */
    val fullScreen: StateFlow<Boolean> = controller.fullScreen

    /** Whether the window is maximized, for the caption button's own glyph. */
    val maximized: StateFlow<Boolean> = controller.maximized

    fun toggle() = controller.toggle()

    fun toggleMaximized() = controller.toggleMaximized()

    fun exit() = controller.exit()

    fun adopt(placement: WindowPlacement) = controller.adopt(placement)
}
