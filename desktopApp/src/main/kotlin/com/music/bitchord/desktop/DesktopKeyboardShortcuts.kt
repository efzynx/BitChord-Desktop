package com.music.bitchord.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * Window-level keyboard shortcut dispatcher so shortcuts keep working across child focus changes
 * and window-manager workspace/focus switches (e.g. Hyprland/XWayland), without depending on a
 * single root node retaining Compose focus.
 */
internal object DesktopKeyboardShortcuts {

    private val lock = Any()
    private val pressedKeys = HashSet<Long>()
    private val focusedTextTokens = HashSet<Any>()

    @Volatile
    private var mainHandler: ((KeyEvent, Boolean) -> Boolean)? = null

    fun setMainHandler(handler: ((KeyEvent, Boolean) -> Boolean)?) {
        mainHandler = handler
    }

    fun setTextInputFocused(token: Any, focused: Boolean) {
        synchronized(lock) {
            if (focused) {
                focusedTextTokens.add(token)
            } else {
                focusedTextTokens.remove(token)
            }
        }
    }

    fun isTextInputFocused(): Boolean = synchronized(lock) { focusedTextTokens.isNotEmpty() }

    /** Clears held-key and text-focus state when a window loses OS focus. */
    fun clearTransientState() {
        synchronized(lock) {
            pressedKeys.clear()
            focusedTextTokens.clear()
        }
    }

    /**
     * Records key-press state so KeyDown actions run immediately when modifiers are still held,
     * while preventing OS auto-repeat from spamming toggle shortcuts.
     */
    internal fun trackKeyEvent(event: KeyEvent): Boolean? = trackKeyCode(
        code = event.key.keyCode,
        isKeyDown = event.type == KeyEventType.KeyDown,
        isKeyUp = event.type == KeyEventType.KeyUp,
    )

    internal fun trackKeyCode(code: Long, isKeyDown: Boolean, isKeyUp: Boolean): Boolean? = when {
        isKeyDown -> synchronized(lock) {
            val isRepeat = !pressedKeys.add(code)
            isRepeat
        }
        isKeyUp -> {
            synchronized(lock) { pressedKeys.remove(code) }
            null
        }
        else -> null
    }

    fun dispatchMain(event: KeyEvent): Boolean {
        val isRepeat = trackKeyEvent(event) ?: return false
        val handler = mainHandler ?: return false
        return handler(event, isRepeat)
    }

    fun dispatchMiniPlayer(
        event: KeyEvent,
        onPlayPause: () -> Unit,
        onPrevious: () -> Unit,
        onNext: () -> Unit,
        onCloseMiniPlayer: () -> Unit,
    ): Boolean {
        val isRepeat = trackKeyEvent(event) ?: return false
        if (isRepeat) return false
        val isModifierPressed = event.isCtrlPressed || event.isMetaPressed
        return when {
            event.key == Key.MediaPlayPause || event.key == Key.Spacebar -> {
                onPlayPause()
                true
            }
            event.key == Key.MediaNext || (isModifierPressed && event.key == Key.DirectionRight) -> {
                onNext()
                true
            }
            event.key == Key.MediaPrevious || (isModifierPressed && event.key == Key.DirectionLeft) -> {
                onPrevious()
                true
            }
            event.key == Key.Escape ||
                (isModifierPressed && event.key == Key.W) ||
                (isModifierPressed && event.isShiftPressed && event.key == Key.M) -> {
                onCloseMiniPlayer()
                true
            }
            else -> false
        }
    }

    internal fun isBrowserBackKey(event: KeyEvent): Boolean {
        if (event.key == Key.Back || event.key == Key.NavigatePrevious) return true
        val awt = event.awtEventOrNull ?: return false
        return isWinBrowserBackKeyCodes(awt.keyCode, awt.extendedKeyCode)
    }

    internal fun isWinBrowserBackKeyCodes(keyCode: Int, extendedKeyCode: Int): Boolean =
        keyCode == WIN_VK_BROWSER_BACK || extendedKeyCode == WIN_VK_BROWSER_BACK

    private const val WIN_VK_BROWSER_BACK = 0xA6
}

/**
 * Tracks when a Compose text input holds focus so single-letter shortcuts (Space, M, F) yield to
 * typing regardless of which page or sidebar widget owns the text field.
 */
@Composable
internal fun Modifier.desktopTrackTextInput(): Modifier {
    val token = remember { Any() }
    DisposableEffect(token) {
        onDispose { DesktopKeyboardShortcuts.setTextInputFocused(token, false) }
    }
    return this.onFocusChanged { focusState ->
        DesktopKeyboardShortcuts.setTextInputFocused(token, focusState.isFocused)
    }
}
