package com.music.bitchord.desktop

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import java.lang.reflect.InvocationTargetException
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jetbrains.skia.Surface

class DesktopLyricsSkiaTest {

    @Test
    fun `sharedUi clipShiftedDown invokes Skia Matrix33 cleanly against desktopApp runtime`() {
        val surface = Surface.makeRasterN32Premul(32, 32)
        try {
            val clipMethod = Class.forName("com.music.bitchord.ui.player.PlayerPlatformUi_jvmKt")
                .declaredMethods
                .first { it.name.startsWith("clipShiftedDown") }
            clipMethod.isAccessible = true

            val drawScope = CanvasDrawScope()
            var drew = false
            drawScope.draw(
                density = Density(1f),
                layoutDirection = LayoutDirection.Ltr,
                canvas = surface.canvas.asComposeCanvas(),
                size = Size(32f, 32f),
            ) {
                val block: Function1<DrawScope, Unit> = {
                    drawRect(color = Color.White, size = Size(16f, 16f))
                    drew = true
                }
                try {
                    clipMethod.invoke(null, this, 0f, 0f, 32f, 32f, 0.35f, block)
                } catch (e: InvocationTargetException) {
                    throw e.targetException
                }
            }
            assertTrue(drew)
        } finally {
            surface.close()
        }
    }
}
